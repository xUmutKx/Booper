package app.booper.data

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
    }

    // ---------- accounts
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
        val merged = (if (idx >= 0) old.take(idx) + list else list).takeLast(1500)
        if (merged == old) return
        messages.value = messages.value + (key to merged); save()
    }
    fun chat(key: String): Chat? {
        val acc = key.substringBefore('|')
        return chats.value[acc]?.firstOrNull { it.key == key }
    }

    // ---------- meta
    fun meta(key: String) = meta.value[key] ?: ChatMeta()
    fun editMeta(key: String, f: (ChatMeta) -> ChatMeta) { meta.value = meta.value + (key to f(meta(key))); save() }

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
        .put("sender", m.sender).put("react", m.reactions).put("quote", m.quoted)
        .put("media", JSONArray(m.media.map { JSONObject().put("type", it.type).put("src", it.src).put("local", it.local ?: "").put("w", it.w).put("h", it.h) }))
    fun msgsFrom(a: JSONArray): List<Message> = (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val med = o.optJSONArray("media")
        Message(
            o.optString("id"), o.optBoolean("out"), o.optString("text"), o.optString("time"), o.optString("sender"),
            if (med == null) emptyList() else (0 until med.length()).map { j ->
                val m = med.getJSONObject(j); Media(m.optString("type", "image"), m.optString("src"), m.optString("local").ifBlank { null }, m.optInt("w"), m.optInt("h"))
            },
            o.optString("react"), o.optString("quote")
        )
    }
}
