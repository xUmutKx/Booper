package app.booper.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.ui.L
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** A Code session that works on a task. */
data class DuetWorker(val id: String, val title: String, val step: String, val working: Boolean, val done: Int, val of: Int)
/** [status]: needs_input, failed, working, idle, resolved or archived, "" when it was not told. */
data class DuetTask(val id: String, val title: String, val last: String, val status: String, val at: Long, val unread: Boolean, val replies: Int, val workers: List<DuetWorker>)
/** A page or file Duet made: a page has an address, a file a [path] or only its [id]. */
data class DuetThing(val id: String, val name: String, val kind: String, val href: String, val path: String, val size: Long, val at: Long)
/** A question Duet put on a card. [picked]: the answer given, -1 while there is none or it was written; [closed] once it needs none any more. */
data class DuetAsk(val msg: String, val question: String, val about: String, val options: List<ClaudeOption>, val write: Boolean, val skip: Boolean, val picked: Int, val said: String, val closed: Boolean)
data class DuetReaction(val emoji: String, val sign: String, val count: Int, val mine: Boolean)
data class DuetFile(val path: String, val folder: Boolean, val size: Long, val at: Long) { val name get() = path.trimEnd('/').substringAfterLast('/') }

private fun plain(s: String) = s.lineSequence().map { it.trim().trimStart('#', '>', '-', '*', ' ').replace("**", "").replace("`", "") }.firstOrNull { it.isNotBlank() }.orEmpty()
/** The state's name, however the server writes it. */
internal fun duetStatus(s: String) = s.lowercase().substringAfterLast("status_").let { if (it == "blocked" || it == "needs_you" || it == "requires_action") "needs_input" else if (it == "completed" || it == "done") "resolved" else if (it.endsWith("unspecified")) "" else it }
internal fun duetWorkers(m: JSONObject) = m.optJSONArray("bound_sessions").objects().filter { it.str("id").isNotEmpty() }.map { DuetWorker(it.str("id"), it.str("title"), it.str("current_step"), it.str("status_bucket").equals("working", true) || it.str("status").contains("running", true), it.optInt("steps_completed"), it.optInt("steps_total")) }
/** A message of the conversation that began a task, not one that belongs to another task. */
internal fun isDuetTask(m: JSONObject) = m.str("thread_root_id").let { it.isEmpty() || it == m.str("id") } && (m.str("thread_status").isNotEmpty() || m.optJSONArray("bound_sessions").objects().isNotEmpty() || m.optInt("reply_count") > 0)
internal fun duetTask(m: JSONObject, status: String = ""): DuetTask {
    val w = duetWorkers(m); val id = m.str("id")
    val last = m.opt("thread_preview").let { if (it is JSONObject) it.str("text").ifBlank { it.str("body") } else m.str("thread_preview") }.ifBlank { m.optJSONArray("replies").objects().lastOrNull().str("body") }
    val state = duetStatus(m.str("thread_status")).ifEmpty { duetStatus(status) }.ifEmpty { if (m.str("resolved_at").isNotEmpty()) "resolved" else if (w.any { it.working }) "working" else "" }
    return DuetTask(id, m.str("display_name").ifBlank { w.firstOrNull { it.title.isNotBlank() }?.title.orEmpty() }.ifBlank { plain(m.str("body")).take(140) }.ifBlank { L("Task") }, w.firstOrNull { it.working && it.step.isNotBlank() }?.step ?: plain(last).take(200), state,
        isoTime(m.str("last_reply_at").ifBlank { m.str("created_at") }), m.optBoolean("has_unread"), m.optInt("reply_count"), w)
}
/** The objects inside [x], itself first. */
private fun inside(x: Any?, deep: Int = 0): Sequence<JSONObject> = sequence {
    if (deep > 6) return@sequence
    val v = if (x is String && x.length < 100_000 && x.trimStart().startsWith("{")) runCatching { JSONObject(x) }.getOrNull() else x
    when (v) {
        is JSONObject -> { yield(v); for (k in v.keys()) v.opt(k).let { if (it is JSONObject || it is JSONArray) yieldAll(inside(it, deep + 1)) } }
        is JSONArray -> for (i in 0 until v.length()) yieldAll(inside(v.opt(i), deep + 1))
    }
}
internal fun duetAsk(m: JSONObject): DuetAsk? {
    val q = inside(m.optJSONArray("cards")).firstOrNull { it.str("question").isNotBlank() && it.optJSONArray("options").objects().any { o -> o.str("label").isNotBlank() } } ?: return null
    val best = q.opt("recommended").let { if (it is Number) it.toInt() else -1 }
    val l = q.optJSONArray("options").objects().mapIndexed { i, o -> ClaudeOption("$i", o.str("label"), o.str("consequence").ifBlank { o.str("description") }, i == best || o.optBoolean("recommended")) }.filter { it.name.isNotBlank() }
    val st = m.optJSONObject("decision_state"); val kind = st.str("type").lowercase(); val at = if (st == null || st.isNull("option_index")) -1 else st.optInt("option_index", -1)
    val said = st.str("text")
    return DuetAsk(m.str("id"), q.str("question"), q.str("context").ifBlank { q.str("lead") }, l, q.optBoolean("takes_answer_text", true), q.optBoolean("takes_skip"), at, said, at >= 0 || said.isNotEmpty() || kind.isNotEmpty() && kind !in setOf("open", "pending", "undecided", "waiting"))
}
/** A card that is no question and has no words beside it: what it is called, so that it is not passed over. */
internal fun duetCard(m: JSONObject): String = inside(m.optJSONArray("cards")).firstNotNullOfOrNull { c -> listOf("title", "card_title", "question", "text", "body").firstNotNullOfOrNull { k -> (c.opt(k) as? String)?.takeIf { it.isNotBlank() } } }.orEmpty()
internal fun duetReactions(m: JSONObject) = m.optJSONArray("reactions").objects().filter { it.str("emoji").isNotEmpty() && it.optInt("count") > 0 }.map { DuetReaction(it.str("emoji"), it.str("glyph").ifBlank { it.str("emoji") }, it.optInt("count"), it.optBoolean("viewer_reacted")) }
/** What an event of the stream is about, without its wrapping. */
internal fun duetEvent(d: String): JSONObject? { val o = runCatching { JSONObject(d) }.getOrNull() ?: return null
    // a whole message is read with the conversation
    if (inside(o).any { it.has("body") }) return null
    return inside(o).firstOrNull { it.has("session_id") && it.has("at") && (it.opt("text") is String || it.opt("working") is Boolean) && !it.has("body") } }
internal fun duetThing(x: JSONObject): DuetThing {
    val slug = x.str("frame_slug"); val name = x.str("filename").ifBlank { x.str("path").substringAfterLast('/') }
    val href = x.str("href").let { if (it.startsWith("/")) "https://claude.ai$it" else it }.ifBlank { if (slug.isNotEmpty()) "https://claude.ai/artifact/$slug" else "" }
    return DuetThing(x.str("id"), name.ifBlank { L("Untitled") }, x.str("file_kind").ifBlank { x.str("kind") }.lowercase(), href.takeIf { it.startsWith("https://") }.orEmpty(), x.str("path"), x.optLong("size_bytes"), isoTime(x.str("created_at")))
}

/** What stands around a conversation of Duet: its tasks, what it made, its files and its model. */
class Duet private constructor(val app: ClaudeApp, val id: String, private val org0: String) {
    private val org get() = org0.ifEmpty { app.org }
    private val base get() = "/v1/code/channels/$id"
    var tasks by mutableStateOf<List<DuetTask>>(emptyList()); private set
    /** Where the next page of a state begins; the key "" is the list without states. */
    var more by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var things by mutableStateOf<List<DuetThing>>(emptyList()); private set
    var moreThings by mutableStateOf(""); private set
    /** The files of each folder that was opened; the first is "". */
    var files by mutableStateOf<Map<String, List<DuetFile>>>(emptyMap()); private set
    var model by mutableStateOf(""); private set
    /** What was asked for already, so that an empty list can say so. */
    var asked by mutableStateOf(emptySet<String>()); private set
    private val roots = ConcurrentHashMap<String, JSONObject>()
    fun root(task: String) = roots[task]
    fun know(m: JSONObject) { roots[m.str("id")] = m }

    private fun take(l: List<JSONObject>, status: String) = l.filter { it.str("id").isNotEmpty() }.map { know(it); duetTask(it, status) }
    /** The answer is one list, or one per state. */
    private fun read(r: JSONObject): Pair<List<DuetTask>, Map<String, String>> {
        val out = ArrayList<DuetTask>(); val on = HashMap<String, String>()
        r.keys().forEach { k -> val a = r.opt(k) as? JSONArray ?: return@forEach
            val l = a.objects()
            if (l.any { it.opt("data") is JSONArray || it.has("count") && it.has("status") }) l.forEach { s -> out += take(s.optJSONArray("data").objects(), s.str("status")); s.str("next_cursor").let { if (it.isNotEmpty()) on[duetStatus(s.str("status"))] = it } }
            else if (k == "data" || k == "threads") out += take(l, "")
        }
        r.str("next_cursor").let { if (it.isNotEmpty()) on[""] = it }
        return out to on
    }
    private fun sorted(l: List<DuetTask>) = l.distinctBy { it.id }.sortedByDescending { it.at }
    suspend fun loadTasks() {
        val (l, on) = read(app.ask("GET", "$base/threads?limit=30", org = org, caps = "channel_rows_v1"))
        // pages that were turned to stay
        val had = tasks.filter { o -> l.none { it.id == o.id } }.takeIf { asked.contains("more") }.orEmpty()
        tasks = sorted(l + had); if (had.isEmpty()) more = on; asked = asked + "tasks"
    }
    suspend fun moreTasks(state: String) {
        val from = more[state] ?: return
        val (l, on) = read(app.ask("GET", "$base/threads?limit=30&cursor=" + java.net.URLEncoder.encode(from, "UTF-8") + (if (state.isEmpty()) "" else "&status=$state"), org = org, caps = "channel_rows_v1"))
        tasks = sorted(tasks + l.map { if (it.status.isEmpty()) it.copy(status = state) else it }); asked = asked + "more"
        more = (more - state) + listOfNotNull((on[state] ?: on[""])?.let { state to it })
    }
    suspend fun resolve(t: DuetTask, done: Boolean) { app.ask("PATCH", "$base/threads/${t.id}", JSONObject().put("resolved", done), org); tasks = tasks.map { if (it.id == t.id) it.copy(status = if (done) "resolved" else "idle") else it }; runCatching { loadTasks() } }
    /** Out of the way until so many days have passed. */
    suspend fun remind(t: DuetTask, days: Int) { app.ask("PATCH", "$base/threads/${t.id}", JSONObject().put("remind_in_days", days), org); runCatching { loadTasks() } }
    suspend fun answer(a: DuetAsk, option: Int = -1, text: String = "") { app.ask("POST", "$base/decisions/${a.msg}/choose", JSONObject().apply { if (option >= 0) put("option_index", option) else if (text.isNotBlank()) put("answer_text", text.trim()) else put("skip", true) }, org) }
    suspend fun react(msg: String, r: DuetReaction) { if (r.mine) app.ask("DELETE", "$base/messages/$msg/reactions/" + java.net.URLEncoder.encode(r.emoji, "UTF-8").replace("+", "%20"), null, org) else app.ask("POST", "$base/messages/$msg/reactions", JSONObject().put("emoji", r.emoji), org) }
    suspend fun rename(t: DuetTask, name: String) { app.ask("PATCH", "$base/threads/${t.id}", JSONObject().put("display_name", name), org); tasks = tasks.map { if (it.id == t.id) it.copy(title = name) else it } }

    suspend fun loadThings(next: Boolean = false) {
        val r = app.ask("GET", "$base/artifacts?limit=50" + if (next && moreThings.isNotEmpty()) "&cursor=" + java.net.URLEncoder.encode(moreThings, "UTF-8") else "", org = org)
        val l = (r.optJSONArray("data") ?: r.optJSONArray("artifacts") ?: r.optJSONArray("items")).objects().map(::duetThing)
        if (next || things.size <= l.size || l.isEmpty()) moreThings = r.str("next_cursor")
        things = (if (next) things + l else l + things.filter { o -> asked.contains("things") && things.size > l.size && l.none { it.id == o.id } }).distinctBy { it.id.ifEmpty { it.href + it.path } }; asked = asked + "things"
    }
    suspend fun loadFiles(folder: String = "") {
        val out = ArrayList<DuetFile>(); var cursor = ""
        for (i in 0 until 5) {
            val r = app.ask("POST", "$base/files:list", JSONObject().put("path", folder).put("limit", 200).apply { if (cursor.isNotEmpty()) put("cursor", cursor) }, org)
            r.optJSONArray("entries").objects().forEach { out += DuetFile(it.str("path"), it.optBoolean("is_directory"), it.optLong("size_bytes"), isoTime(it.str("created_at"))) }
            cursor = r.str("cursor"); if (cursor.isEmpty()) break
        }
        files = files + (folder to out.filter { it.path.trim('/') != folder.trim('/') }.distinctBy { it.path }.sortedWith(compareByDescending<DuetFile> { it.folder }.thenByDescending { it.at }.thenBy { it.name.lowercase() })); asked = asked + "files"
    }
    suspend fun bytes(path: String) = app.file("$base/files:open", of = org, body = JSONObject().put("path", path))
    suspend fun bytes(t: DuetThing) = if (t.path.isNotEmpty()) runCatching { bytes(t.path) }.getOrElse { if (it is kotlinx.coroutines.CancellationException || t.id.isEmpty()) throw it; made(t.id) } else made(t.id)
    private suspend fun made(thing: String) = app.file("$base/attached_outputs/$thing", of = org)

    suspend fun loadConfig() { app.ask("GET", "$base/config", org = org).let { it.optJSONObject("config") ?: it }.let { c -> model = c.str("channel_session_model").ifBlank { c.str("default_model") } } }
    /** For the conversation and the tasks it starts. */
    suspend fun pickModel(m: String) { app.ask("PATCH", "$base/config", JSONObject().put("channel_session_model", m).put("default_model", m), org); model = m }

    companion object {
        private val all = ConcurrentHashMap<String, Duet>()
        fun of(app: ClaudeApp, id: String, org: String) = all.getOrPut(app.accId + "|" + id) { Duet(app, id, org) }
    }
}
