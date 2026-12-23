package app.booper.engine

import app.booper.data.Message
import app.booper.data.Store
import app.booper.data.strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A group that exists only on this phone: its [members] are private chats, on whatever networks they are. */
data class LocalGroup(val id: String, val name: String, val members: List<String>)
/** A message of the group with the chats it belongs to; what was sent to everyone is one message with all of them. */
class GroupLine(val msg: Message, val from: List<String>)

object LocalGroups {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    val all by lazy { MutableStateFlow(runCatching {
        val a = JSONArray(Safe.unlock(sp().getString("localGroups", "").orEmpty()).ifBlank { "[]" })
        (0 until a.length()).map { a.getJSONObject(it) }.map { LocalGroup(it.getString("id"), it.optString("name"), it.optJSONArray("members").strings()) }
    }.getOrDefault(emptyList())) }
    fun get(id: String) = all.value.firstOrNull { it.id == id }
    private fun keep() = sp().edit().putString("localGroups", Safe.lock(JSONArray(all.value.map { JSONObject().put("id", it.id).put("name", it.name).put("members", JSONArray(it.members)) }).toString())).apply()
    fun save(id: String, name: String, members: List<String>): String {
        val g = LocalGroup(id.ifEmpty { UUID.randomUUID().toString() }, name, members)
        all.value = if (all.value.any { it.id == g.id }) all.value.map { if (it.id == g.id) g else it } else all.value + g
        keep(); return g.id
    }
    fun remove(id: String) { all.value = all.value.filter { it.id != id }; keep() }

    /** The chats of all members as one conversation, oldest first. */
    fun lines(g: LocalGroup, messages: Map<String, List<Message>>, most: Int = 400): List<GroupLine> {
        val l = g.members.flatMap { k -> Store.linked(k).flatMap { x -> messages[x].orEmpty().map { it to k } } }.filter { it.first.ts > 0 }.distinctBy { it.second + it.first.id }.sortedBy { it.first.ts }.takeLast(most)
        val out = ArrayList<GroupLine>()
        for ((m, k) in l) {
            // the same words to several people within two minutes were one message to the group
            val i = if (!m.out) -1 else out.indexOfLast { o -> o.msg.out && k !in o.from && m.ts - o.msg.ts < 120_000 && o.msg.text == m.text && o.msg.media.map { it.type } == m.media.map { it.type } }
            if (i >= 0) out[i] = GroupLine(out[i].msg, out[i].from + k) else out += GroupLine(m, listOf(k))
        }
        return out
    }

    /** Everyone gets it in their own chat; nobody sees that others got it too. */
    fun send(to: List<String>, text: String, files: List<ClaudeFile>) = io.launch {
        to.forEachIndexed { i, k ->
            if (i > 0) delay(700)
            val key = Store.sendTarget(k)
            if (files.isEmpty()) Engine.send(key, text)
            else files.forEachIndexed { n, f -> Engine.sendFile(key, f.name, f.mime, f.bytes, if (n == 0) text else "") }
        }
    }
}
