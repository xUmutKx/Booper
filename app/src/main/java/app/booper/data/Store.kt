package app.booper.data

import kotlinx.coroutines.flow.update
import app.booper.engine.Safe
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
                messages.value = o.keys().asSequence().associateWith { k -> Timeline.withoutLocalTwins(msgsFrom(o.getJSONArray(k))) }
            }
        }
        loadStars()
        runCatching { replay() }
        runCatching { aliasPrefs().all.forEach { (l, p) -> if (p is String) app.booper.engine.Contacts.learn(l, p) } }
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
        repairUnread()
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
        messages.value = messages.value - key; save(); app.booper.engine.Past.drop(key)
    }
    fun addChat(c: Chat) { chats.value = chats.value + (c.accountId to (listOf(c) + chats.value[c.accountId].orEmpty())); save() }

    fun addAccount(net: Network): Account {
        val n = accounts.value.count { it.network == net }
        val a = Account(UUID.randomUUID().toString().take(8), net, if (n == 0) net.title else "${net.title} ${n + 1}")
        accounts.value = accounts.value + a; Extra.put("acc_at_${a.id}", System.currentTimeMillis()); save(); return a
    }
    fun updateAccount(a: Account) { accounts.value = accounts.value.map { if (it.id == a.id) a else it }; save() }
    fun removeAccount(id: String) {
        account(id)?.let { a -> Extra.keep("gone_accounts", (Extra.list("gone_accounts") + "$id|${a.network.id}|${System.currentTimeMillis()}").takeLast(40)) }
        accounts.value = accounts.value.filterNot { it.id == id }
        chats.value = chats.value - id
        messages.value = messages.value.filterKeys { !it.startsWith("$id|") }
        save(); app.booper.engine.Past.drop("$id|")
    }
    /** Nothing was chosen for this chat by hand. */
    private fun plain(m: ChatMeta) = m.copy(link = "", noMerge = false, lastSeenMsg = "", markedUnread = false) == ChatMeta()
    /** An account that was taken out and added again has a new number of its own here: pinned, archived, Low Priority and all
     *  else that was chosen for its chats goes over to them. */
    @Synchronized fun adopt(acc: String) {
        val a = account(acc) ?: return
        val live = accounts.value.map { it.id }.toSet()
        val left = meta.value.filterKeys { '|' in it && it.substringBefore('|') !in live }
        if (left.isEmpty()) return
        val gone = Extra.list("gone_accounts").map { it.split('|') }.filter { it.size == 3 }.associate { it[0] to (it[1] to (it[2].toLongOrNull() ?: 0L)) }
        val from = Extra.long("acc_at_$acc"); val only = accounts.value.count { it.network == a.network } == 1
        val wa = listOf("@s.whatsapp.net", "@g.us", "@lid", "@newsletter")
        val mine = left.entries.filter { (k, m) -> !plain(m) && (gone[k.substringBefore('|')]?.let { it.first == a.network.id && from >= it.second }
            ?: (only && a.network == Network.WHATSAPP && wa.any { k.endsWith(it) })) }
        if (mine.isEmpty()) return
        val alias = aliasPrefs()
        // the hidden id of a person may have become their number
        val by = HashMap<String, MutableList<Map.Entry<String, ChatMeta>>>()
        mine.forEach { e -> setOf(e.key.substringAfter('|'), alias.getString(e.key, null)?.substringAfter('|') ?: "").filter { it.isNotEmpty() }.forEach { by.getOrPut(it) { ArrayList() } += e } }
        var now = meta.value
        chats.value[acc].orEmpty().forEach { c ->
            val l = by[c.id] ?: return@forEach; val own = now[c.key] ?: ChatMeta()
            if (!plain(own)) return@forEach
            val best = l.maxWith(compareBy<Map.Entry<String, ChatMeta>> { gone[it.key.substringBefore('|')]?.second ?: 0L }.thenBy { it.value.pinned || it.value.archived || it.value.lowPriority })
            now = now - l.map { it.key }.toSet() + (c.key to best.value.copy(link = own.link.ifBlank { best.value.link }, lastSeenMsg = own.lastSeenMsg, markedUnread = own.markedUnread))
        }
        if (now != meta.value) { meta.value = now; save() }
    }
    fun account(id: String) = accounts.value.firstOrNull { it.id == id }

    // ---------- chats/messages (from engine)
    /** A chat list as a web page shows it: its unread numbers are the page's own. */
    fun setChats(accountId: String, list: List<Chat>) { val l = list.map { it.copy(unread = unreadOf(it.key, it.unread, 0L)) }; change { it + (accountId to l) }; adopt(accountId) }
    /** Changes the list in place; the unread numbers in it are ours already. */
    fun editChats(accountId: String, f: (List<Chat>) -> List<Chat>) { change { it + (accountId to f(it[accountId].orEmpty())) } }
    /** Nothing is written, and nobody is told, where all is as it was. */
    private fun change(f: (Map<String, List<Chat>>) -> Map<String, List<Chat>>) { val was = chats.value; chats.update(f); if (chats.value !== was) save() }

    // ---------- what was read here
    // Networks keep counting messages that were read only here (archived, incognito) and send old numbers again after a
    // reconnect. So it is remembered up to when a chat was read, and how many of the network's unread ones are old.
    private class Mark(val ts: Long, val base: Int)
    private val marks = java.util.concurrent.ConcurrentHashMap<String, Mark>()
    private fun markPrefs() = app.booper.engine.Engine.appContext().getSharedPreferences("readMarks", 0)
    private fun mark(key: String): Mark = marks.getOrPut(key) {
        val p = markPrefs().getString(key, null)?.split('|')
        if (p != null) Mark(p[0].toLongOrNull() ?: 0L, p.getOrNull(1)?.toIntOrNull() ?: 0)
        // from before: only the number was kept
        else Mark(meta(key).archivedAt, app.booper.engine.Engine.appContext().getSharedPreferences("clearedUnread", 0).getInt(key, 0))
    }
    private fun setMark(key: String, ts: Long, base: Int) { marks[key] = Mark(ts, base); markPrefs().edit().putString(key, "$ts|$base").apply() }

    /** How many are really unread when the network says [server]; [last] is the time of the chat's newest message, 0 when unknown. */
    fun unreadOf(key: String, server: Int, last: Long): Int {
        val m = mark(key)
        if (server <= 0) { if (m.base > 0) setMark(key, m.ts, 0); return 0 }
        val known = last > 1_000_000_000_000L
        if (known && m.ts > 0 && last <= m.ts) { if (m.base > 0 && m.base != server) setMark(key, m.ts, server); return 0 }
        if (m.base <= 0) return server
        // the number fell below the old ones: the chat was read on another device, so it counts normally again
        if (server < m.base) { setMark(key, m.ts, 0); return server }
        return (server - m.base).coerceAtLeast(if (known) 1 else 0)
    }
    /** [keys] were read here. [told]: the network hears about it as well. */
    fun markSeen(keys: List<String>, told: Boolean) = keys.forEach { k ->
        val c = chat(k); val m = mark(k)
        val ts = maxOf(m.ts, c?.order?.takeIf { it > 1_000_000_000_000L } ?: 0L, messages.value[k]?.lastOrNull()?.ts ?: 0L)
        val base = if (told) 0 else m.base + (c?.unread ?: 0).coerceAtLeast(0)
        if (ts != m.ts || base != m.base) setMark(k, ts, base)
        if (c != null && c.unread != 0) setChatField(k) { it.copy(unread = 0) }
    }
    /** Up to when the person was read here. */
    fun readUntil(key: String): Long = sameNet(key).maxOfOrNull { mark(it).ts } ?: 0L
    /** The message is here already: networks deliver again what came just before the app was closed. */
    fun knows(key: String, id: String): Boolean = (listOf(key) + sameNet(key)).any { k -> messages.value[k]?.any { it.id == id } == true }
    /** All ids of a person on the network of [key]. */
    fun sameNet(key: String): List<String> = linked(key).filter { net(it) == net(key) }
    /** Read (or answered) on another device up to [ts]; [ids] are the messages that were read, [left] how many still wait (-1: count them). */
    fun readElsewhere(key: String, ts: Long, ids: Set<String> = emptySet(), left: Int = -1): Int {
        val keys = sameNet(key)
        val all = keys.flatMap { messages.value[it].orEmpty() }
        val to = all.filter { it.id in ids }.maxOfOrNull { it.ts } ?: if (ts > 0) ts else if (left == 0) (all.maxOfOrNull { it.ts } ?: 0L) else 0L
        val rest = if (left >= 0) left else all.filter { !it.out && it.ts > to }.distinctBy { it.id }.size
        keys.forEach { k ->
            val m = mark(k)
            if (to > m.ts || m.base > 0) setMark(k, maxOf(m.ts, to), 0)
            chat(k)?.let { c -> if (c.unread > rest) setChatField(k) { it.copy(unread = minOf(it.unread, rest)) } }
        }
        if (rest == 0) linked(key).forEach { k -> if (meta(k).markedUnread) editMeta(k) { it.copy(markedUnread = false) } }
        return rest
    }
    /**
     * At every start: the file may be older than what was read (the app was closed before it was written), the read marks are not.
     * After my own last message, too, only what came later can be unread.
     */
    private fun repairUnread() {
        chats.value = chats.value.mapValues { (_, l) -> l.map { c ->
            if (c.unread <= 0) return@map c
            if (c.order > 1_000_000_000_000L && c.order <= mark(c.key).ts) return@map c.copy(unread = 0)
            val all = sameNet(c.key).flatMap { messages.value[it].orEmpty() }
            val mine = all.filter { it.out }.maxOfOrNull { it.ts } ?: return@map c
            c.copy(unread = minOf(c.unread, all.filter { !it.out && it.ts > mine }.distinctBy { it.id }.size))
        } }
    }
    // ---------- messages deleted on this phone only: the network still has them and hands them out again with every fetch
    private val erased by lazy { java.util.concurrent.ConcurrentHashMap.newKeySet<String>().apply { addAll(flags().getString("erasedMsgs", "").orEmpty().split(',').filter { it.isNotEmpty() }) } }
    private fun marks(key: String, m: Message) = listOfNotNull(app.booper.engine.Engine.hash("$key|${m.id}"),
        // read off a page, an id may only be a place in the list ("h…"): long words are told by themselves
        if (m.id.startsWith("h") && m.text.length >= 40) app.booper.engine.Engine.hash("$key|${m.out}|${m.text}") else null)
    private fun kept(key: String, l: List<Message>) = if (erased.isEmpty()) l else l.filterNot { m -> marks(key, m).any { it in erased } }
    /** Takes a message away here for good, whoever wrote it. */
    @Synchronized fun erase(key: String, id: String) {
        val m = messages.value[key]?.firstOrNull { it.id == id } ?: Message(id, false, "")
        val all = (flags().getString("erasedMsgs", "").orEmpty().split(',').filter { it.isNotEmpty() } + marks(key, m)).takeLast(5000)
        erased.addAll(marks(key, m)); flags().edit().putString("erasedMsgs", all.joinToString(",")).apply()
        removeMessage(key, id)
    }
    fun setMessages(key: String, got: List<Message>) {
        val list = kept(key, got)
        val old = messages.value[key].orEmpty()
        // merge: keep older history we already have, append/replace newer
        if (list.isEmpty()) return
        val idx = old.indexOfFirst { it.id == list.first().id }
        val merged = (if (idx >= 0) old.take(idx) + list else list).takeLast(1500)
        if (merged == old) return
        messages.value = messages.value + (key to merged); save()
    }
    /** Native core: union by id, ordered by timestamp. */
    fun mergeMessages(key: String, got: List<Message>) {
        val list = kept(key, got); if (list.isEmpty() && got.isNotEmpty()) return
        // every update of a live location is the same message in a new place: the places are kept as its way
        list.forEach { if (it.text.startsWith("Location Live")) app.booper.engine.Trail.add(it.id, it.text) }
        val old = messages.value[key].orEmpty()
        val ids = list.map { it.id }.toHashSet()
        val had = old.filter { it.id in ids }.associateBy { it.id }
        val where = net(key)
        // a message that is fetched again keeps what is only known here: that it was deleted, and what it said before
        val fresh = list.map { n -> had[n.id]?.let { o ->
            // WhatsApp announces a view-once message again without what is in it: what came already stays
            if (n.text == "vo:pending" && (o.media.isNotEmpty() || o.text.startsWith("vo:text:"))) return@let o
            val changed = (where == Network.INSTAGRAM || where == Network.TELEGRAM || where == Network.DISCORD || where == Network.SIGNAL) && rewritten(o, n.text)
            // sent again or fetched again: it was written when it was first seen, never later
            (if (o.ts in 1 until n.ts) n.copy(ts = o.ts, time = o.time, date = o.date) else n).copy(deleted = o.deleted && where != Network.INSTAGRAM, edits = if (changed) o.edits + o.text else o.edits, seen = n.seen || o.seen, delivered = n.delivered || o.delivered, heard = maxOf(n.heard, o.heard), fwd = maxOf(n.fwd, o.fwd), fwdFrom = n.fwdFrom.ifEmpty { o.fwdFrom })
                .let { x -> // WhatsApp and Signal tell reactions one by one, not with the message
                    val r = if (where == Network.WHATSAPP || where == Network.SIGNAL) x.reactions.ifBlank { o.reactions } else x.reactions
                    x.copy(reactions = r, reactors = x.reactors.ifEmpty { if (r == o.reactions) o.reactors else emptyList() }) }
        } ?: n }
        val merged = Timeline.withoutLocalTwins((old.filterNot { it.id in ids } + fresh).sortedBy { it.ts }).takeLast(3000)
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
        if (text.startsWith("Location Live")) app.booper.engine.Trail.add(id, text)
        editMessage(k, id) { if (it.viewOnce) it else it.copy(text = text, edits = if (rewritten(it, text)) (it.edits + it.text).takeLast(20) else it.edits) }
    }
    private fun flags() = app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0)
    /** The place where a photo or video was made is taken out before it is sent. */
    var hidePlace: Boolean get() = flags().getBoolean("hidePlace", true); set(v) { flags().edit().putBoolean("hidePlace", v).apply() }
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
    fun upsertChat(c: Chat, visible: Boolean, counted: Boolean = false) {
        val acc = c.accountId
        chats.update { all ->
            val list = all[acc].orEmpty()
            val old = list.firstOrNull { it.id == c.id }
            val n = when { visible -> 0; counted -> old?.unread ?: 0; c.unread < 0 -> (old?.unread ?: 0) + 1; else -> unreadOf(c.key, c.unread, c.order) }
            // one that came late: counted, but what was said after it stays the last word
            val late = old != null && c.unread < 0 && c.order > 0 && c.order < old.order
            val merged = if (late) old!!.copy(unread = n, avatar = c.avatar ?: old.avatar)
            else if (old == null) c.copy(unread = n, title = c.title.ifBlank { c.id })
            else old.copy(
                title = c.title.ifBlank { old.title }, preview = c.preview.ifBlank { old.preview }, time = c.time.ifBlank { old.time }, unread = n,
                avatar = c.avatar ?: old.avatar, order = if (c.order > 0) c.order else old.order, group = c.group || old.group, mutedRemote = c.mutedRemote || old.mutedRemote
            )
            all + (acc to (listOf(merged) + list.filterNot { it.id == c.id }))
        }
        save()
    }
    fun setChatField(key: String, f: (Chat) -> Chat) {
        val acc = key.substringBefore('|')
        change { all -> all[acc]?.let { l -> all + (acc to l.map { if (it.key == key) f(it) else it }) } ?: all }
    }

    fun chat(key: String): Chat? {
        val acc = key.substringBefore('|')
        val l = chats.value[acc] ?: return null
        val known = found[acc]?.takeIf { it.first === l } ?: (l to HashMap<String, Chat>(l.size * 2).also { m -> l.forEach { c -> if (c.key !in m) m[c.key] = c } }).also { found[acc] = it }
        return known.second[key]
    }
    /** The chats of an account by key, for as long as its list is the same one: rows ask for them all the time. */
    private val found = java.util.concurrent.ConcurrentHashMap<String, Pair<List<Chat>, Map<String, Chat>>>()

    // ---------- meta
    fun meta(key: String) = meta.value[key] ?: ChatMeta()
    /** Groups and channels, as opposed to one person. */
    fun isCrowd(key: String) = key.endsWith("@g.us") || key.endsWith("@newsletter") || chat(key)?.group == true
    @Synchronized fun editMeta(key: String, f: (ChatMeta) -> ChatMeta) {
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
        if (new.archived) { markSeen(all, told = false); all.forEach { k -> runCatching { app.booper.engine.Notifier.cancel(k) } } }
    }

    // ---------- bookmarked messages, kept whole: a chat keeps only its newest messages on the phone
    class Star(val key: String, val msg: Message, val at: Long)
    val stars = MutableStateFlow<List<Star>>(emptyList())
    fun star(key: String, m: Message) {
        val on = stars.value.none { it.msg.id == m.id }
        val at = holder(key, m.id) ?: key
        keepStar(at, m, on)
        app.booper.engine.Native.star(at, m.id, m.out, on)
    }
    /** A star that was set or taken away on the phone or another device. */
    fun starred(key: String, id: String, on: Boolean) {
        val at = holder(key, id) ?: return
        val m = messages.value[at]?.firstOrNull { it.id == id } ?: return
        if (on != stars.value.any { it.msg.id == id }) keepStar(at, m, on)
    }
    private fun keepStar(key: String, m: Message, on: Boolean) {
        val where = stars.value.filter { it.msg.id == m.id }.map { it.key } + key
        stars.update { l -> if (on) l + Star(key, m, System.currentTimeMillis()) else l.filterNot { it.msg.id == m.id } }
        where.distinct().forEach { k -> editMeta(k) { it.copy(bookmarks = if (on) it.bookmarks + m.id else it.bookmarks - m.id) } }
    }
    private fun loadStars() {
        runCatching {
            read("stars")?.let { a -> stars.value = (0 until a.length()).map { i -> a.getJSONObject(i).let { o -> Star(o.getString("k"), msgsFrom(JSONArray().put(o.getJSONObject("m"))).first(), o.optLong("at")) } } }
        }
        // bookmarks from before there was a list
        val have = stars.value.map { it.key to it.msg.id }.toHashSet()
        val more = meta.value.flatMap { (k, m) -> m.bookmarks.filter { (k to it) !in have }.mapNotNull { id -> linked(k).firstNotNullOfOrNull { x -> messages.value[x]?.firstOrNull { it.id == id } }?.let { Star(k, it, it.ts) } } }
        if (more.isNotEmpty()) stars.value = stars.value + more
    }

    // ---------- merged chats (same person across networks)
    @Volatile private var groups: Pair<Map<String, ChatMeta>, Map<String, List<String>>> = emptyMap<String, ChatMeta>() to emptyMap()
    /** All chat keys merged with [key], [key] first; just [key] when not merged. */
    fun linked(key: String): List<String> {
        val l = meta(key).link; if (l.isBlank()) return listOf(key)
        val now = meta.value
        val g = groups.takeIf { it.first === now } ?: (now to now.entries.filter { it.value.link.isNotBlank() }.groupBy({ it.value.link }, { it.key })).also { groups = it }
        return listOf(key) + g.second[l].orEmpty().filter { it != key && chat(it) != null }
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
        // and one that was put to Low Priority stays there, under its new ids too
        val low = all.any { m[it]?.lowPriority == true }
        if (all.all { m[it]?.link == id && (m[it]?.hidden == true) == hide && (m[it]?.lowPriority == true) == low }) return m
        return m + all.associateWith { k -> (m[k] ?: ChatMeta()).let { x -> x.copy(link = id, hidden = hide, lowPriority = low, muted = x.muted || low, archived = x.archived && !low) } }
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
        if (aliasPrefs().getString(lidKey, null) != pnKey) {
            // the first time the two are known as one: what was chosen for the one holds for the other
            val a = meta(lidKey); val b = meta(pnKey)
            if (!plain(a) && plain(b)) meta.value = meta.value + (pnKey to a.copy(link = b.link.ifBlank { a.link }))
        }
        aliasPrefs().edit().putString(lidKey, pnKey).apply()
        app.booper.engine.Contacts.learn(lidKey, pnKey)
        save()
    }

    private fun isPerson(c: Chat) = !c.group && !c.id.endsWith("@newsletter") && !c.id.endsWith("@status") && c.id != "status@broadcast"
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
    fun renameLabel(id: String, name: String) { labels.value = labels.value.map { if (it.id == id) it.copy(name = name) else it }; save() }
    fun removeLabel(id: String) {
        labels.value = labels.value.filterNot { it.id == id }
        meta.value = meta.value.mapValues { (_, m) -> m.copy(labels = m.labels - id) }; save()
    }

    fun schedule(s: Scheduled) { scheduled.value = scheduled.value + s; save() }
    fun unschedule(id: String) { scheduled.value = scheduled.value.filterNot { it.id == id }; save() }

    fun setStatus(acc: String, s: String) { status.value = status.value + (acc to s) }

    // ---------- persistence
    private val dirty = java.util.concurrent.atomic.AtomicBoolean(false)
    /** Written 1.5 s after the first change. More changes do not put it off: while a lot comes in it would never be written. */
    private fun save() {
        if (dirty.getAndSet(true)) return
        io.launch { delay(1500); if (dirty.getAndSet(false)) writeAll() }
    }
    /** The app goes to the background and may be closed there: write now. */
    fun flush() { if (dirty.getAndSet(false) || messages.value !== written) io.launch { writeAll(true) } }
    /** The messages as they stand in the file, and when that was written. */
    @Volatile private var written: Any? = null
    private var writtenAt = 0L
    private val waits = java.util.concurrent.atomic.AtomicBoolean(false)
    // ---------- messages that must not be lost
    // The store is written a moment after a change. If the app dies in that moment the message is gone for good: the network
    // does not send it twice. So each one is put into a small file of its own at once, emptied when the store is written.
    private val log = Any()
    fun journal(key: String, m: Message) = synchronized(log) {
        runCatching { if (!Safe.locked) File(dir, "journal.txt").appendText(Safe.lock(JSONObject().put("k", key).put("m", msgJson(m)).toString()) + "\n") }
        Unit
    }
    /** At start: what the last run could not write any more. */
    private fun replay() {
        if (Safe.locked) return
        var any = false
        for (name in listOf("journal.old", "journal.txt")) File(dir, name).takeIf { it.exists() }?.readLines()?.forEach { line ->
            runCatching {
                val o = JSONObject(Safe.unlock(line))
                val key = o.getString("k")
                val m = msgsFrom(JSONArray().put(o.getJSONObject("m"))).first()
                val had = messages.value[key].orEmpty().any { it.id == m.id }
                if (had) return@runCatching
                mergeMessages(key, listOf(m))
                any = true
                val acc = key.substringBefore('|'); val id = key.substringAfter('|')
                val list = chats.value[acc].orEmpty()
                val old = list.firstOrNull { it.id == id }
                if (old == null || m.ts >= old.order) {
                    val preview = m.text.ifBlank { m.media.firstOrNull()?.type.orEmpty() }.take(120)
                    val c = (old ?: Chat(acc, id, m.sender.ifBlank { id.substringBefore('@') })).copy(preview = preview, time = m.time, order = m.ts, unread = (old?.unread ?: 0) + if (m.out) 0 else 1)
                    chats.value = chats.value + (acc to (listOf(c) + list.filterNot { it.id == id }))
                }
            }
        }
        if (any) save()
    }

    @Synchronized private fun writeAll(atOnce: Boolean = false) {
        runCatching { autoMerge() }
        runCatching { app.booper.engine.Tally.count(messages.value) }
        write("accounts", JSONArray(accounts.value.map { it.toJson() }))
        write("meta", JSONObject().apply { meta.value.forEach { (k, v) -> put(k, v.toJson()) } })
        write("stars", JSONArray(stars.value.map { JSONObject().put("k", it.key).put("m", msgJson(it.msg)).put("at", it.at) }))
        write("labels", JSONArray(labels.value.map { JSONObject().put("id", it.id).put("n", it.name).put("c", it.color) }))
        write("scheduled", JSONArray(scheduled.value.map { it.toJson() }))
        write("chats", JSONObject().apply { chats.value.forEach { (k, v) -> put(k, JSONArray(v.map(::chatJson))) } })
        // the messages are by far the largest part: written only when they changed, and not more than every ten seconds.
        // What arrived meanwhile is in the journal.
        if (messages.value === written) return
        val wait = 10_000L - (android.os.SystemClock.elapsedRealtime() - writtenAt)
        if (atOnce || wait <= 0) writeMessages()
        else if (!waits.getAndSet(true)) io.launch { delay(wait); waits.set(false); writeMessages() }
    }

    @Synchronized private fun writeMessages() {
        val all = messages.value
        if (all === written || Safe.locked) return
        // what comes in while this writes goes into a new file
        val now = File(dir, "journal.txt"); val before = File(dir, "journal.old")
        synchronized(log) { if (now.exists()) runCatching { if (before.exists()) { before.appendText(now.readText()); now.delete() } else now.renameTo(before) } }
        // message by message into bytes: all of it as one tree and one string took several times its size and ran the phone out of memory
        val ok = runCatching {
            val bytes = java.io.ByteArrayOutputStream(maxOf(65_536, File(dir, "messages.json").length().toInt() + 65_536))
            bytes.writer().use { w ->
                w.write("{")
                var first = true
                all.forEach { (k, v) ->
                    if (!first) w.write(",")
                    first = false
                    w.write(JSONObject.quote(k)); w.write(":[")
                    v.takeLast(300).forEachIndexed { i, m -> if (i > 0) w.write(","); w.write(msgJson(m).toString()) }
                    w.write("]")
                }
                w.write("}")
            }
            Safe.write(File(dir, "messages.json"), bytes.toByteArray())
        }
        writtenAt = android.os.SystemClock.elapsedRealtime()
        if (ok.isSuccess) { written = all; before.delete() }
    }

    fun clearCache() { messages.value = emptyMap(); save(); app.booper.engine.Past.drop("") }
    fun storeBytes() = dir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun write(name: String, any: Any) = runCatching { if (!Safe.locked) Safe.write(File(dir, "$name.json"), any.toString()) }
    private fun read(name: String): JSONArray? = File(dir, "$name.json").takeIf { it.exists() }?.let { JSONArray(Safe.read(it)) }
    private fun readObj(name: String): JSONObject? = File(dir, "$name.json").takeIf { it.exists() }?.let { JSONObject(Safe.read(it)) }

    fun chatJson(c: Chat) = JSONObject().put("id", c.id).put("t", c.title).put("p", c.preview).put("tm", c.time).put("u", c.unread)
        .put("av", c.avatar ?: "").put("m", c.mutedRemote).put("g", c.group).put("o", c.order).apply { if (c.readOnly) put("ro", true) }
    fun chatFrom(acc: String, o: JSONObject) = Chat(acc, o.getString("id"), o.optString("t"), o.optString("p"), o.optString("tm"),
        o.optInt("u"), o.optString("av").ifBlank { null }, o.optBoolean("m"), o.optBoolean("g"), o.optLong("o"), o.optBoolean("ro"))

    fun msgJson(m: Message) = JSONObject().put("id", m.id).put("out", m.out).put("text", m.text).put("time", m.time)
        .put("sender", m.sender).put("react", m.reactions).put("quote", m.quoted).put("date", m.date).put("ts", m.ts).put("seen", m.seen).put("dl", m.delivered).put("vo", m.viewOnce)
        .apply { if (m.deleted) put("del", true); if (m.edits.isNotEmpty()) put("ed", JSONArray(m.edits)); if (m.replyId.isNotEmpty()) put("rid", m.replyId); if (m.mention) put("me", true); if (m.fwd > 0) put("fw", m.fwd); if (m.fwdFrom.isNotEmpty()) put("ff", m.fwdFrom); if (m.heard > 0) put("hd", m.heard)
            if (m.reactors.isNotEmpty()) put("rw", JSONArray(m.reactors.map { JSONObject().put("e", it.emoji).put("w", it.who).put("m", it.mine) })) }
        .put("media", JSONArray(m.media.map { JSONObject().put("type", it.type).put("src", it.src).put("local", it.local ?: "").put("w", it.w).put("h", it.h).put("dur", it.dur) }))
    fun msgsFrom(a: JSONArray): List<Message> = (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val med = o.optJSONArray("media")
        Message(
            o.optString("id"), o.optBoolean("out"), o.optString("text"), o.optString("time"), o.optString("sender"),
            if (med == null) emptyList() else (0 until med.length()).map { j ->
                val m = med.getJSONObject(j); Media(m.optString("type", "image"), m.optString("src"), m.optString("local").ifBlank { null }, m.optInt("w"), m.optInt("h"), m.optString("dur"))
            },
            o.optString("react"), o.optString("quote"), o.optString("date"), o.optLong("ts"), o.optBoolean("seen"), o.optBoolean("dl"), o.optBoolean("vo"), o.optBoolean("del"), o.optJSONArray("ed").strings(), o.optString("rid"), o.optBoolean("me"), o.optInt("fw"), o.optString("ff"), o.optLong("hd"),
            o.optJSONArray("rw")?.let { l -> (0 until l.length()).map { k -> l.getJSONObject(k).let { Reactor(it.optString("e"), it.optString("w"), it.optBoolean("m")) } } }.orEmpty()
        )
    }
}
