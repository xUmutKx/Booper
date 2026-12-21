package app.booper.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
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
    fun setChats(accountId: String, list: List<Chat>) { chats.value = chats.value + (accountId to list); save() }
    fun setMessages(key: String, list: List<Message>) {
        val old = messages.value[key].orEmpty()
        // merge: keep older history we already have, append/replace newer
        if (list.isEmpty()) return
        val idx = old.indexOfFirst { it.id == list.first().id }
        val merged = (if (idx >= 0) old.take(idx) + list else list).takeLast(6000)
        if (merged == old) return
        messages.value = messages.value + (key to merged); save()
    }
    /** Native core: union by id, ordered by timestamp. */
    fun mergeMessages(key: String, list: List<Message>) {
        val old = messages.value[key].orEmpty()
        val ids = list.map { it.id }.toHashSet()
        val merged = (old.filterNot { it.id in ids } + list).sortedBy { it.ts }.takeLast(6000)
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
    /** Native core: insert or update one chat; unread = -1 means "one more". */
    fun upsertChat(c: Chat, visible: Boolean) {
        val acc = c.accountId
        val list = chats.value[acc].orEmpty()
        val old = list.firstOrNull { it.id == c.id }
        val merged = if (old == null) c.copy(unread = if (c.unread < 0) (if (visible) 0 else 1) else c.unread, title = c.title.ifBlank { c.id })
        else old.copy(
            title = c.title.ifBlank { old.title }, preview = c.preview.ifBlank { old.preview }, time = c.time.ifBlank { old.time },
            unread = when { visible -> 0; c.unread < 0 -> old.unread + 1; else -> c.unread },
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
    fun editMeta(key: String, f: (ChatMeta) -> ChatMeta) { meta.value = meta.value + (key to f(meta(key))); save() }

    // ---------- merged chats (same person across networks)
    /** All chat keys merged with [key], [key] first; just [key] when not merged. */
    fun linked(key: String): List<String> {
        val l = meta(key).link; if (l.isBlank()) return listOf(key)
        return listOf(key) + meta.value.filter { (k, v) -> v.link == l && k != key }.keys.filter { chat(it) != null }
    }
    /** Primary chat of a merge group: the most recently active one. */
    fun primary(key: String): String = linked(key).maxByOrNull { chat(it)?.order ?: 0 } ?: key
    fun merge(keys: Collection<String>) {
        if (keys.size < 2) return
        val id = keys.firstNotNullOfOrNull { meta(it).link.ifBlank { null } } ?: UUID.randomUUID().toString().take(8)
        meta.value = meta.value + keys.associateWith { meta(it).copy(link = id) }; save()
    }
    fun unmerge(key: String) {
        val l = meta(key).link; if (l.isBlank()) return
        val rest = meta.value.filter { (k, v) -> v.link == l && k != key }.keys
        meta.value = meta.value + (key to meta(key).copy(link = "", noMerge = true)) +
            (if (rest.size == 1) rest.associateWith { meta(it).copy(link = "", noMerge = true) } else emptyMap()); save()
    }

    /** Same person on several networks (identical saved name, direct chats): link them automatically. */
    private fun autoMerge() {
        val byName = HashMap<String, MutableList<Chat>>()
        chats.value.values.forEach { l -> l.forEach { c ->
            val n = (meta(c.key).nick.ifBlank { c.title }).trim().lowercase()
            if (!c.group && n.length >= 3 && !n.all { it.isDigit() || it == '+' || it == ' ' } && !c.id.endsWith("@status") && c.id != "status@broadcast" && !meta(c.key).noMerge)
                byName.getOrPut(n) { mutableListOf() }.add(c)
        } }
        // only the link ids change here, applied atomically onto the newest meta: writing back a whole
        // snapshot from this background job used to undo pins/unpins made meanwhile
        val snap = meta.value
        val links = HashMap<String, String>()
        for ((_, l) in byName) {
            if (l.map { it.accountId }.distinct().size < 2) continue
            val one = l.sortedByDescending { it.order }.distinctBy { it.accountId }
            if (one.size < 2) continue
            val id = one.firstNotNullOfOrNull { (links[it.key] ?: snap[it.key]?.link)?.ifBlank { null } } ?: UUID.randomUUID().toString().take(8)
            one.forEach { c -> if ((snap[c.key]?.link ?: "") != id) links[c.key] = id }
        }
        if (links.isEmpty()) return
        meta.update { cur -> cur + links.mapValues { (k, id) -> (cur[k] ?: ChatMeta()).let { if (it.noMerge) it else it.copy(link = id) } } }
    }

    /** WhatsApp showed a contact under its hidden LID: fold that chat into the phone-number chat. */
    fun foldChat(from: String, into: String) {
        if (from == into) return
        val acc = from.substringBefore('|')
        val src = chat(from) ?: run { messages.value[from]?.let { mergeMessages(into, it); messages.value = messages.value - from }; return }
        val dst = chat(into)
        val l = chats.value[acc].orEmpty().filterNot { it.key == from }
        chats.value = chats.value + (acc to if (dst == null) l + src.copy(id = into.substringAfter('|')) else l.map {
            if (it.key == into) it.copy(unread = it.unread + src.unread.coerceAtLeast(0), avatar = it.avatar ?: src.avatar,
                order = maxOf(it.order, src.order), preview = if (src.order > it.order) src.preview else it.preview, time = if (src.order > it.order) src.time else it.time) else it })
        messages.value[from]?.let { ms -> val old = messages.value[into].orEmpty(); val ids = ms.map { it.id }.toHashSet()
            messages.value = messages.value - from + (into to (old.filterNot { it.id in ids } + ms).sortedBy { it.ts }) }
        meta.value[from]?.let { fm -> meta.update { cur -> cur - from + (into to (cur[into] ?: fm).let { d -> d.copy(pinned = d.pinned || fm.pinned, archived = d.archived && fm.archived, nick = d.nick.ifBlank { fm.nick }) }) } }
        save()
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
            write("messages", JSONObject().apply { messages.value.forEach { (k, v) -> put(k, JSONArray(v.takeLast(1500).map(::msgJson))) } })
        }
    }

    fun clearCache() { messages.value = emptyMap(); save() }
    fun storeBytes() = dir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun write(name: String, any: Any) = runCatching {
        val f = File(dir, "$name.json.tmp"); f.writeText(any.toString()); f.renameTo(File(dir, "$name.json"))
    }
    private fun read(name: String): JSONArray? = File(dir, "$name.json").takeIf { it.exists() }?.let { JSONArray(it.readText()) }
    private fun readObj(name: String): JSONObject? = File(dir, "$name.json").takeIf { it.exists() }?.let { JSONObject(it.readText()) }

    fun chatJson(c: Chat) = JSONObject().put("id", c.id).put("t", c.title).put("p", c.preview).put("tm", c.time).put("u", c.unread)
        .put("av", c.avatar ?: "").put("m", c.mutedRemote).put("g", c.group).put("o", c.order)
    fun chatFrom(acc: String, o: JSONObject) = Chat(acc, o.getString("id"), o.optString("t"), o.optString("p"), o.optString("tm"),
        o.optInt("u"), o.optString("av").ifBlank { null }, o.optBoolean("m"), o.optBoolean("g"), o.optLong("o"))

    fun msgJson(m: Message) = JSONObject().put("id", m.id).put("out", m.out).put("text", m.text).put("time", m.time)
        .put("sender", m.sender).put("react", m.reactions).put("quote", m.quoted).put("date", m.date).put("ts", m.ts).put("seen", m.seen).put("dl", m.delivered)
        .put("qf", m.quoteFrom).put("qi", m.quoteId).put("fl", m.failed).put("vo", m.viewOnce)
        .put("media", JSONArray(m.media.map { JSONObject().put("type", it.type).put("src", it.src).put("local", it.local ?: "").put("w", it.w).put("h", it.h).put("dur", it.dur).put("url", it.url).put("vid", it.video) }))
    fun msgsFrom(a: JSONArray): List<Message> = (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val med = o.optJSONArray("media")
        Message(
            o.optString("id"), o.optBoolean("out"), o.optString("text"), o.optString("time"), o.optString("sender"),
            if (med == null) emptyList() else (0 until med.length()).map { j ->
                val m = med.getJSONObject(j); Media(m.optString("type", "image"), m.optString("src"), m.optString("local").ifBlank { null }, m.optInt("w"), m.optInt("h"), m.optString("dur"), m.optString("url"), m.optString("vid"))
            },
            o.optString("react"), o.optString("quote"), o.optString("date"), o.optLong("ts"), o.optBoolean("seen"), o.optBoolean("dl"),
            o.optString("qf"), o.optString("qi"), o.optString("fl").let { if (it == "sending") "" else it }, o.optBoolean("vo")
        )
    }
}
