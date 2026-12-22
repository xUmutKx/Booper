package app.booper.data

import app.booper.engine.Safe
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Single source of truth. Everything is local; nothing leaves the device except to the networks themselves. */
object Store {
    private lateinit var dir: File
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null

    val accounts = MutableStateFlow<List<Account>>(emptyList())
    val chats = MutableStateFlow<Map<String, List<Chat>>>(emptyMap())        // accountId -> chats
    val messages = MutableStateFlow<Map<String, List<Message>>>(emptyMap())   // chatKey -> messages
    val meta = MutableStateFlow<Map<String, ChatMeta>>(emptyMap())            // chatKey -> meta
    val labels = MutableStateFlow<List<Label>>(emptyList())
    val scheduled = MutableStateFlow<List<Scheduled>>(emptyList())
    val status = MutableStateFlow<Map<String, String>>(emptyMap())            // accountId -> status text

    fun init(c: Context) {
        dir = File(c.filesDir, "store").apply { mkdirs() }
        runCatching {
            read("accounts")?.let { a -> accounts.value = (0 until a.length()).map { Account.from(a.getJSONObject(it)) } }
        }
        runCatching {
            readObj("meta")?.let { o -> meta.value = o.keys().asSequence().associateWith { ChatMeta.from(o.getJSONObject(it)) } }
        }
        runCatching {
            read("labels")?.let { a -> labels.value = (0 until a.length()).map { a.getJSONObject(it) }.map { Label(it.getString("id"), it.getString("n"), it.getLong("c")) } }
        }
        runCatching { read("scheduled")?.let { a -> scheduled.value = (0 until a.length()).map { Scheduled.from(a.getJSONObject(it)) } } }
        runCatching {
            readObj("chats")?.let { o ->
                chats.value = o.keys().asSequence().associateWith { acc ->
                    val a = o.getJSONArray(acc)
                    (0 until a.length()).map { chatFrom(acc, a.getJSONObject(it)) }
                }
            }
        }
        runCatching {
            readObj("messages")?.let { o ->
                messages.value = o.keys().asSequence().associateWith { k -> msgsFrom(o.getJSONArray(k)) }
            }
        }
        // the key could not be opened this time: nothing was read, so nothing may be concluded or written
        if (Safe.locked) return
        // files from before the encryption are written again, encrypted
        if (dir.listFiles().orEmpty().any { it.name.endsWith(".json") && !Safe.isSealed(it) }) save()
        val flags = c.getSharedPreferences("booper", 0)
        if (!flags.getBoolean("discordNative", false)) {
            // Discord was a web page before: its accounts sign in once more, and the page's chats have other ids
            val old = accounts.value.filter { it.network == Network.DISCORD }.map { it.id }.toSet()
            if (old.isNotEmpty()) {
                accounts.value = accounts.value.map { if (it.id in old) it.copy(loggedIn = false) else it }
                chats.value = chats.value - old
                messages.value = messages.value.filterKeys { it.substringBefore('|') !in old }
                save()
            }
            flags.edit().putBoolean("discordNative", true).apply()
        }
        if (!flags.getBoolean("lowpMuted", false)) {
            meta.value = meta.value.mapValues { (_, m) -> if (m.lowPriority) m.copy(muted = true) else m }
            flags.edit().putBoolean("lowpMuted", true).apply()
            save()
        }
        if (!flags.getBoolean("groupGalleryOff", false)) {
            // media visibility goes off in every group once; it can be turned on again per group
            meta.value = meta.value.mapValues { (k, m) -> if (m.gallery && isCrowd(k)) m.copy(gallery = false) else m }
            flags.edit().putBoolean("groupGalleryOff", true).apply()
            save()
        }
        if (!flags.getBoolean("remerged", false)) {
            // links inside a single account were made automatically by the old rule: drop them, autoMerge redoes the right ones
            val old = meta.value.entries.filter { it.value.link.isNotBlank() }.groupBy { it.value.link }
                .filterValues { g -> g.map { it.key.substringBefore('|') }.distinct().size == 1 }.keys
            meta.value = meta.value.mapValues { (_, m) -> m.copy(noMerge = false, link = if (m.link in old) "" else m.link) }
            flags.edit().putBoolean("remerged", true).apply()
            save()
        }
    }

    // ---------- accounts
    fun removeChat(key: String) {
        val acc = key.substringBefore('|')
        chats.value[acc]?.let { l -> chats.value = chats.value + (acc to l.filterNot { it.key == key }) }
        messages.value = messages.value - key; save()
    }
    fun addChat(c: Chat) { chats.value = chats.value + (c.accountId to (listOf(c) + chats.value[c.accountId].orEmpty())); save() }

    fun addAccount(net: Network): Account {
        val n = accounts.value.count { it.network == net }
        val a = Account(UUID.randomUUID().toString().take(8), net, if (n == 0) net.title else "${net.title} ${n + 1}")
        accounts.value = accounts.value + a; save(); return a
    }
    fun updateAccount(a: Account) { accounts.value = accounts.value.map { if (it.id == a.id) a else it }; save() }
    fun removeAccount(id: String) {
        accounts.value = accounts.value.filterNot { it.id == id }
        chats.value = chats.value - id
        messages.value = messages.value.filterKeys { !it.startsWith("$id|") }
        save()
    }
    fun account(id: String) = accounts.value.firstOrNull { it.id == id }

    // ---------- chats/messages (from engine)
    fun setChats(accountId: String, list: List<Chat>) { chats.value = chats.value + (accountId to list.map { it.copy(unread = sinceCleared(it.key, it.unread)) }); save() }

    // Archiving reads a chat here only, the server keeps counting the old messages: remember how many were put away
    private fun clearedPrefs() = app.booper.engine.Engine.appContext().getSharedPreferences("clearedUnread", 0)
    /** The server's unread count without what was already there when the chat was archived. */
    fun sinceCleared(key: String, server: Int): Int {
        val base = clearedPrefs().getInt(key, 0)
        if (base <= 0) return server
        // the server's count fell below it: the chat was read elsewhere, so it counts normally again
        if (server < base) { clearedPrefs().edit().remove(key).apply(); return server }
        return server - base
    }
    fun setMessages(key: String, list: List<Message>) {
        val old = messages.value[key].orEmpty()
        // merge: keep older history we already have, append/replace newer
        if (list.isEmpty()) return
        val idx = old.indexOfFirst { it.id == list.first().id }
        val merged = (if (idx >= 0) old.take(idx) + list else list).takeLast(1500)
        if (merged == old) return
        messages.value = messages.value + (key to merged); save()
    }
    /** Native core: union by id, ordered by timestamp. */
    fun mergeMessages(key: String, list: List<Message>) {
        val old = messages.value[key].orEmpty()
        val ids = list.map { it.id }.toHashSet()
        val had = old.filter { it.id in ids }.associateBy { it.id }
        val where = net(key)
        // a message that is fetched again keeps what is only known here: that it was deleted, and what it said before
        val fresh = list.map { n -> had[n.id]?.let { o ->
            val changed = (where == Network.INSTAGRAM || where == Network.TELEGRAM || where == Network.DISCORD) && rewritten(o, n.text)
            n.copy(deleted = o.deleted && where != Network.INSTAGRAM, edits = if (changed) o.edits + o.text else o.edits)
        } ?: n }
        val merged = (old.filterNot { it.id in ids } + fresh).sortedBy { it.ts }.takeLast(3000)
        messages.value = messages.value + (key to merged); save()
    }
    fun removeMessage(key: String, id: String) {
        val l = messages.value[key] ?: return
        messages.value = messages.value + (key to l.filterNot { it.id == id }); save()
    }
    fun editMessage(key: String, id: String, f: (Message) -> Message) {
        val l = messages.value[key] ?: return
        messages.value = messages.value + (key to l.map { if (it.id == id) f(it) else it }); save()
    }
    /** Whether [text] is a real edit; polls and live locations change by themselves. */
    private fun rewritten(o: Message, text: String) = !o.viewOnce && o.text.isNotBlank() && text.isNotBlank() && o.text.trim() != text.trim() &&
        app.booper.ui.pollOf(o.text) == null && app.booper.ui.placeOf(o.text) == null
    /** The chat that holds message [id]: [key] itself or another id of the same person. */
    private fun holder(key: String, id: String): String? = (listOf(key) + linked(key)).firstOrNull { k -> messages.value[k]?.any { it.id == id } == true }
    fun rewrite(key: String, id: String, text: String) {
        val k = holder(key, id) ?: return
        editMessage(k, id) { if (it.viewOnce) it else it.copy(text = text, edits = if (rewritten(it, text)) (it.edits + it.text).takeLast(20) else it.edits) }
    }
    private fun flags() = app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0)
    var keepDeleted: Boolean get() = flags().getBoolean("keepDeleted", true); set(v) { flags().edit().putBoolean("keepDeleted", v).apply() }
    /** Someone took a message back. What I deleted myself on another device goes away here as well. */
    fun revoked(key: String, id: String, mine: Boolean) {
        val k = holder(key, id) ?: return
        if (mine || !keepDeleted || app.booper.ui.isStoryChat(k.substringAfter('|'))) removeMessage(k, id)
        else editMessage(k, id) { it.copy(deleted = true) }
    }
    /** Telegram names only the message: its numbers are unique over all chats except channels. */
    fun revokedAnywhere(acc: String, ids: Set<String>) {
        messages.value.forEach { (k, l) ->
            if (k.startsWith("$acc|") && !k.startsWith("$acc|h")) l.filter { it.id in ids }.forEach { revoked(k, it.id, it.out) }
        }
    }
    // ---------- the latest reaction of each chat, for its inbox row
    class Reaction(val ts: Long, val msgId: String, val text: String)
    private fun reactionPrefs() = app.booper.engine.Engine.appContext().getSharedPreferences("reactions", 0)
    /** Read once from disk, then kept as screen state. */
    val reactions: androidx.compose.runtime.snapshots.SnapshotStateMap<String, Reaction> by lazy {
        androidx.compose.runtime.mutableStateMapOf<String, Reaction>().apply {
            reactionPrefs().all.forEach { (k, v) -> (v as? String)?.split('\u0001', limit = 3)?.takeIf { it.size == 3 }?.let { put(k, Reaction(it[0].toLongOrNull() ?: 0L, it[1], Safe.unlock(it[2]))) } }
        }
    }
    /** An empty [text] takes back the reaction on [msgId]. */
    fun setReaction(key: String, msgId: String, text: String, ts: Long) {
        val old = reactions[key]
        if (text.isEmpty()) {
            if (old?.msgId == msgId) { reactions.remove(key); reactionPrefs().edit().remove(key).apply() }
            return
        }
        // synced history must not put an old reaction over a newer one
        if (old != null && old.ts > ts) return
        reactions[key] = Reaction(ts, msgId, text)
        reactionPrefs().edit().putString(key, "$ts\u0001$msgId\u0001${Safe.lock(text)}").apply()
        if (ts > (messages.value[key]?.lastOrNull()?.ts ?: 0L)) setChatField(key) { if (ts > it.order) it.copy(order = ts, time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ts))) else it }
    }

    /** Native core: insert or update one chat; unread = -1 means "one more". */
    fun upsertChat(c: Chat, visible: Boolean) {
        val acc = c.accountId
        val list = chats.value[acc].orEmpty()
        val old = list.firstOrNull { it.id == c.id }
        val merged = if (old == null) c.copy(unread = if (c.unread < 0) (if (visible) 0 else 1) else sinceCleared(c.key, c.unread), title = c.title.ifBlank { c.id })
        else old.copy(
            title = c.title.ifBlank { old.title }, preview = c.preview.ifBlank { old.preview }, time = c.time.ifBlank { old.time },
            unread = when { visible -> 0; c.unread < 0 -> old.unread + 1; else -> sinceCleared(c.key, c.unread) },
            avatar = c.avatar ?: old.avatar, order = if (c.order > 0) c.order else old.order, group = c.group || old.group, mutedRemote = c.mutedRemote || old.mutedRemote
        )
        chats.value = chats.value + (acc to (listOf(merged) + list.filterNot { it.id == c.id })); save()
    }
    fun setChatField(key: String, f: (Chat) -> Chat) {
        val acc = key.substringBefore('|')
        chats.value[acc]?.let { l -> chats.value = chats.value + (acc to l.map { if (it.key == key) f(it) else it }); save() }
    }

    fun chat(key: String): Chat? {
        val acc = key.substringBefore('|')
        return chats.value[acc]?.firstOrNull { it.key == key }
    }

    // ---------- meta
    fun meta(key: String) = meta.value[key] ?: ChatMeta()
    /** Groups and channels, as opposed to one person. */
    fun isCrowd(key: String) = key.endsWith("@g.us") || key.endsWith("@newsletter") || chat(key)?.group == true
    fun editMeta(key: String, f: (ChatMeta) -> ChatMeta) {
        val old = meta(key); var new = f(old)
        // going to Low Priority mutes the chat, coming back unmutes it
        if (new.lowPriority != old.lowPriority) new = new.copy(muted = new.lowPriority)
        if (new.archived && !old.archived) new = new.copy(archivedAt = System.currentTimeMillis())
        meta.value = meta.value + (key to new); save()
        if (new.archived == old.archived) return
        // merged chats are one person: all of them go to the archive or come back together
        val all = linked(key)
        all.drop(1).forEach { k -> meta.value = meta.value + (k to meta(k).let { if (new.archived) it.copy(archived = true, archivedAt = new.archivedAt) else it.copy(archived = false) }) }
        save()
        // archiving reads the chat here only (nothing is sent to WhatsApp): the next message counts from 1
        if (new.archived) all.forEach { k ->
            chat(k)?.takeIf { it.unread > 0 }?.let { c -> clearedPrefs().edit().putInt(k, clearedPrefs().getInt(k, 0) + c.unread).apply() }
            setChatField(k) { it.copy(unread = 0) }
            runCatching { app.booper.engine.Notifier.cancel(k) }
        }
    }

    // ---------- merged chats (same person across networks)
    /** All chat keys merged with [key], [key] first; just [key] when not merged. */
    fun linked(key: String): List<String> {
        val l = meta(key).link; if (l.isBlank()) return listOf(key)
        return listOf(key) + meta.value.filter { (k, v) -> v.link == l && k != key }.keys.filter { chat(it) != null }
    }
    /** Primary chat of a merge group: the most recently active one. */
    fun primary(key: String): String = linked(key).maxByOrNull { chat(it)?.order ?: 0 } ?: key

    private fun net(key: String) = account(key.substringBefore('|'))?.network
    /** Of several chats on one network the phone-number one is written to, else the most recent. */
    private fun best(keys: List<String>): String =
        keys.maxWith(compareBy<String> { it.endsWith("@s.whatsapp.net") }.thenBy { chat(it)?.order ?: 0 })
    /** One send target per network of a merged person: several ids on the same network look like one chat. */
    fun channels(key: String): List<String> = linked(key).groupBy { net(it) }.values.map { best(it) }
    /** The chat to send through when [key] is opened. */
    fun sendTarget(key: String): String = linked(key).filter { net(it) == net(key) }.let { if (it.isEmpty()) key else best(it) }

    /** Puts [keys], and everything already merged with any of them, into one group. */
    private fun unify(m: Map<String, ChatMeta>, keys: Collection<String>): Map<String, ChatMeta> {
        val ids = keys.mapNotNull { m[it]?.link?.ifBlank { null } }.toSet()
        val id = ids.firstOrNull() ?: UUID.randomUUID().toString().take(8)
        val all = keys.toSet() + m.filterValues { it.link in ids }.keys
        // another id of a person in the vault goes there too
        val hide = all.any { m[it]?.hidden == true }
        if (all.all { m[it]?.link == id && (m[it]?.hidden == true) == hide }) return m
        return m + all.associateWith { (m[it] ?: ChatMeta()).copy(link = id, hidden = hide) }
    }
    fun merge(keys: Collection<String>) {
        if (keys.size < 2) return
        meta.value = unify(meta.value, keys); save()
    }
    /** Splits the networks of a merged person; ids of one network stay together. */
    fun unmerge(key: String) {
        if (meta(key).link.isBlank()) return
        var m = meta.value
        linked(key).groupBy { net(it) }.values.forEach { g ->
            val id = if (g.size > 1) UUID.randomUUID().toString().take(8) else ""
            g.forEach { k -> m = m + (k to (m[k] ?: ChatMeta()).copy(link = id, noMerge = true)) }
        }
        meta.value = m; save()
    }

    /** WhatsApp told us a LID chat id and a phone-number chat id are the same person; remembered and applied on every save. */
    private fun aliasPrefs() = app.booper.engine.Engine.appContext().getSharedPreferences("lidAlias", 0)
    fun addAlias(lidKey: String, pnKey: String) {
        aliasPrefs().edit().putString(lidKey, pnKey).apply()
        save()
    }

    private fun isPerson(c: Chat) = !c.group && !c.id.endsWith("@status") && c.id != "status@broadcast"
    private fun isNumber(t: String) = t.all { it.isDigit() || it in "+ -()" }
    /** Last ten digits of the chat's phone number, from a phone-number id or a number used as the title. */
    private fun phoneOf(c: Chat): String? {
        val d = when {
            c.id.endsWith("@s.whatsapp.net") -> c.id.substringBefore('@')
            c.title.isNotBlank() && isNumber(c.title) -> c.title
            else -> return null
        }.filter { it.isDigit() }
        return if (d.length >= 10 && !app.booper.engine.Contacts.isLid(d)) d.takeLast(10) else null
    }

    /** The same WhatsApp person on one account under two ids, or (optionally) on several networks: link them automatically. */
    private fun autoMerge() {
        // one WhatsApp account, same phone number or same saved name (phone-number id vs. hidden id): always one chat
        var m: Map<String, ChatMeta> = meta.value
        chats.value.forEach { (acc, l) ->
            if (account(acc)?.network != Network.WHATSAPP) return@forEach
            val groups = HashMap<String, MutableList<String>>()
            l.filter { isPerson(it) }.forEach { c ->
                val name = app.booper.engine.Contacts.name(meta(c.key).nick.ifBlank { c.title }).trim().lowercase()
                if (name.length >= 3 && !isNumber(name)) groups.getOrPut("n$name") { mutableListOf() }.add(c.key)
                phoneOf(c)?.let { groups.getOrPut("p$it") { mutableListOf() }.add(c.key) }
            }
            // a name shared by two different numbers may be two people: those are left apart
            groups.filter { (g, keys) -> keys.size > 1 && (g.startsWith("p") || keys.mapNotNull { k -> chat(k)?.let { phoneOf(it) } }.distinct().size <= 1) }
                .values.forEach { m = unify(m, it) }
        }
        runCatching {
            aliasPrefs().all.forEach { (lk, pk) ->
                if (pk is String && chat(lk) != null && chat(pk) != null) m = unify(m, listOf(lk, pk))
            }
        }
        if (m !== meta.value) meta.value = m
        if (!Prefs.v.autoMerge) return
        val byName = HashMap<String, MutableList<Chat>>()
        chats.value.values.forEach { l -> l.forEach { c ->
            val n = (meta(c.key).nick.ifBlank { c.title }).trim().lowercase()
            if (!c.group && n.length >= 3 && !n.all { it.isDigit() || it == '+' || it == ' ' } && !c.id.endsWith("@status") && c.id != "status@broadcast" && !meta(c.key).noMerge)
                byName.getOrPut(n) { mutableListOf() }.add(c)
        } }
        for ((_, l) in byName) {
            if (l.map { it.accountId }.distinct().size < 2) continue
            m = unify(m, l.map { it.key })
        }
        if (m !== meta.value) meta.value = m
    }

    fun addLabel(name: String, color: Long): Label {
        val l = Label(UUID.randomUUID().toString().take(6), name, color); labels.value = labels.value + l; save(); return l
    }
    fun removeLabel(id: String) {
        labels.value = labels.value.filterNot { it.id == id }
        meta.value = meta.value.mapValues { (_, m) -> m.copy(labels = m.labels - id) }; save()
    }

    fun schedule(s: Scheduled) { scheduled.value = scheduled.value + s; save() }
    fun unschedule(id: String) { scheduled.value = scheduled.value.filterNot { it.id == id }; save() }

    fun setStatus(acc: String, s: String) { status.value = status.value + (acc to s) }

    // ---------- persistence
    private fun save() {
        saveJob?.cancel()
        saveJob = io.launch {
            delay(1500)
            runCatching { autoMerge() }
            write("accounts", JSONArray(accounts.value.map { it.toJson() }))
            write("meta", JSONObject().apply { meta.value.forEach { (k, v) -> put(k, v.toJson()) } })
            write("labels", JSONArray(labels.value.map { JSONObject().put("id", it.id).put("n", it.name).put("c", it.color) }))
            write("scheduled", JSONArray(scheduled.value.map { it.toJson() }))
            write("chats", JSONObject().apply { chats.value.forEach { (k, v) -> put(k, JSONArray(v.map(::chatJson))) } })
            write("messages", JSONObject().apply { messages.value.forEach { (k, v) -> put(k, JSONArray(v.takeLast(300).map(::msgJson))) } })
        }
    }

    fun clearCache() { messages.value = emptyMap(); save() }
    fun storeBytes() = dir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun write(name: String, any: Any) = runCatching { if (!Safe.locked) Safe.write(File(dir, "$name.json"), any.toString()) }
    private fun read(name: String): JSONArray? = File(dir, "$name.json").takeIf { it.exists() }?.let { JSONArray(Safe.read(it)) }
    private fun readObj(name: String): JSONObject? = File(dir, "$name.json").takeIf { it.exists() }?.let { JSONObject(Safe.read(it)) }

    fun chatJson(c: Chat) = JSONObject().put("id", c.id).put("t", c.title).put("p", c.preview).put("tm", c.time).put("u", c.unread)
        .put("av", c.avatar ?: "").put("m", c.mutedRemote).put("g", c.group).put("o", c.order)
    fun chatFrom(acc: String, o: JSONObject) = Chat(acc, o.getString("id"), o.optString("t"), o.optString("p"), o.optString("tm"),
        o.optInt("u"), o.optString("av").ifBlank { null }, o.optBoolean("m"), o.optBoolean("g"), o.optLong("o"))

    fun msgJson(m: Message) = JSONObject().put("id", m.id).put("out", m.out).put("text", m.text).put("time", m.time)
        .put("sender", m.sender).put("react", m.reactions).put("quote", m.quoted).put("date", m.date).put("ts", m.ts).put("seen", m.seen).put("dl", m.delivered).put("vo", m.viewOnce)
        .apply { if (m.deleted) put("del", true); if (m.edits.isNotEmpty()) put("ed", JSONArray(m.edits)); if (m.replyId.isNotEmpty()) put("rid", m.replyId); if (m.mention) put("me", true) }
        .put("media", JSONArray(m.media.map { JSONObject().put("type", it.type).put("src", it.src).put("local", it.local ?: "").put("w", it.w).put("h", it.h).put("dur", it.dur) }))
    fun msgsFrom(a: JSONArray): List<Message> = (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val med = o.optJSONArray("media")
        Message(
            o.optString("id"), o.optBoolean("out"), o.optString("text"), o.optString("time"), o.optString("sender"),
            if (med == null) emptyList() else (0 until med.length()).map { j ->
                val m = med.getJSONObject(j); Media(m.optString("type", "image"), m.optString("src"), m.optString("local").ifBlank { null }, m.optInt("w"), m.optInt("h"), m.optString("dur"))
            },
            o.optString("react"), o.optString("quote"), o.optString("date"), o.optLong("ts"), o.optBoolean("seen"), o.optBoolean("dl"), o.optBoolean("vo"), o.optBoolean("del"), o.optJSONArray("ed").strings(), o.optString("rid"), o.optBoolean("me")
        )
    }
}
