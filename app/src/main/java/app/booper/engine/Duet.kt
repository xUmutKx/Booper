package app.booper.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.ui.L
import kotlinx.coroutines.launch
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

/** Links by their names only: [name](address). */
private val named = Regex("!?\\[([^\\]\\n]+)]\\([^)\\s]*\\)?")
private fun plain(s: String) = s.replace(named, "$1").lineSequence().map { it.trim().trimStart('#', '>', '-', '*', ' ').replace("**", "").replace("`", "") }.firstOrNull { it.isNotBlank() }.orEmpty()
/** The state's name, however the server writes it. */
internal fun duetStatus(s: String) = s.lowercase().substringAfterLast("status_").let { if (it == "blocked" || it == "needs_you" || it == "requires_action") "needs_input" else if (it == "completed" || it == "done") "resolved" else if (it.endsWith("unspecified")) "" else it }
internal fun duetWorkers(m: JSONObject) = m.optJSONArray("bound_sessions").objects().filter { it.str("id").isNotEmpty() }.map { DuetWorker(it.str("id"), it.str("title"), it.str("current_step"), it.str("status_bucket").equals("working", true) || it.str("status").contains("running", true), it.optInt("steps_completed"), it.optInt("steps_total")) }
/** What the server wrote for the apps: a kind and its fields in place of words. */
internal fun duetNotice(m: JSONObject): JSONObject? { val b = m.str("body").trim(); if (!b.startsWith("{") || !b.endsWith("}")) return null; return runCatching { JSONObject(b) }.getOrNull()?.takeIf { it.str("kind").isNotEmpty() } }
/** The words of a notice that are meant for people. */
internal fun duetNoticeText(n: JSONObject): String = if (n.str("kind") in setOf("attached_outputs_updated", "setup_turn", "skipped", "thread_started", "message_routed")) "" else listOf("text", "card_text", "title", "card_title").firstNotNullOfOrNull { n.str(it).takeIf(String::isNotBlank) }
    ?: if (n.str("kind") == "error" && !n.optBoolean("resolved")) n.str("code").replace('_', ' ').replaceFirstChar(Char::uppercase) else ""
/** A message of the conversation that began a task, not one that belongs to another task. */
internal fun isDuetTask(m: JSONObject) = m.str("thread_root_id").let { it.isEmpty() || it == m.str("id") } && (m.str("thread_status").isNotEmpty() || m.optJSONArray("bound_sessions").objects().isNotEmpty() || m.optInt("reply_count") > 0)
internal fun duetTask(m: JSONObject, status: String = ""): DuetTask {
    val w = duetWorkers(m); val id = m.str("id")
    val last = m.opt("thread_preview").let { if (it is JSONObject) it.str("text").ifBlank { it.str("body") } else m.str("thread_preview") }.ifBlank { m.optJSONArray("replies").objects().lastOrNull().str("body") }
    val state = duetStatus(m.str("thread_status")).ifEmpty { duetStatus(status) }.let { if ((it == "idle" || it.isEmpty()) && w.any { x -> x.working }) "working" else it }.ifEmpty { if (m.str("resolved_at").isNotEmpty()) "resolved" else if (w.any { it.working }) "working" else "" }
    return DuetTask(id, m.str("display_name").replace(named, "$1").ifBlank { w.firstOrNull { it.title.isNotBlank() }?.title.orEmpty() }.ifBlank { if (duetNotice(m) != null) "" else plain(m.str("body")).take(140) }.ifBlank { L("Task") }, w.firstOrNull { it.working && it.step.isNotBlank() }?.step ?: plain(last).take(200), state,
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
    /** The task that began with this message, as far as it is known. */
    fun task(root: String): DuetTask = roots[root]?.let { duetTask(it, tasks.firstOrNull { t -> t.id == root }?.status.orEmpty()) } ?: tasks.firstOrNull { it.id == root } ?: DuetTask(root, L("Task"), "", "", 0, false, 0, emptyList())
    private val met = ConcurrentHashMap.newKeySet<String>()
    /** Reads the beginnings of tasks not seen so far; true when one was found. */
    suspend fun meet(l: List<String>): Boolean {
        var new = false
        for (t in l) if (!roots.containsKey(t) && met.add(t)) try {
            app.room("GET", "$base/threads/$t", org = org).let { r -> (listOfNotNull(r.optJSONObject("root"), r.optJSONObject("message")) + r.optJSONArray("data").objects()).firstOrNull { it.str("id") == t } }?.let { know(it); new = true }
        } catch (e: ClaudeApp.Failed) { if (e.code == 0 || e.code >= 500) met.remove(t) }
        return new
    }

    private fun take(l: List<JSONObject>, status: String) = l.filter { it.str("id").isNotEmpty() }.map { know(it); duetTask(it, status) }
    /** The answer is one list, or one per state. */
    private fun read(r: JSONObject): Pair<List<DuetTask>, Map<String, String>> {
        val out = ArrayList<DuetTask>(); val on = HashMap<String, String>()
        // one list, a list of states, or states by their names: whatever holds messages counts
        fun walk(o: JSONObject, state: String, deep: Int) {
            val here = o.str("status").ifEmpty { state }
            o.str("next_cursor").let { if (it.isNotEmpty()) on[duetStatus(here)] = it }
            for (k in o.keys()) when (val v = o.opt(k)) {
                is JSONArray -> { val l = v.objects(); val m = l.filter { it.has("body") || it.has("thread_status") || it.has("thread_preview") }
                    out += take(m, here); if (deep < 4) (l - m.toSet()).forEach { walk(it, here, deep + 1) } }
                is JSONObject -> if (deep < 4) walk(v, if (duetStatus(k) in setOf("needs_input", "failed", "working", "idle", "resolved", "archived")) k else here, deep + 1)
            }
        }
        walk(r, "", 0)
        return out to on
    }
    private fun sorted(l: List<DuetTask>) = l.distinctBy { it.id }.sortedByDescending { it.at }
    /** The task an address inside of Duet means (aibo://task/…); it may name it by another number than its message's. */
    fun named(at: String): String? { val n = at.substringAfter("://task/", "").substringBefore('?').trim('/'); if (n.isEmpty()) return null
        return n.takeIf { roots.containsKey(it) } ?: roots.entries.firstOrNull { (_, m) -> (m.keys().asSequence().any { k -> k != "body" && m.opt(k) == n }) }?.key ?: roots.entries.firstOrNull { (_, m) -> n in m.str("body") && isDuetTask(m) }?.key }
    private var dryUntil = 0L; private var dryWhy: ClaudeApp.Failed? = null
    private var paged = 0L; private var fromPage: List<DuetTask> = emptyList()
    /** All tasks; where the server refuses the question as such, state by state, and at last out of the conversation itself. */
    private suspend fun list(): Pair<List<DuetTask>, Map<String, String>> {
        // an answer without a single task is not believed at once either
        var why: ClaudeApp.Failed? = null; var empty = false; var some = false
        // all these ways gave nothing a moment ago: they are not gone through again each time
        if (System.currentTimeMillis() < dryUntil) why = dryWhy else {
        try { read(app.room("GET", "$base/threads", org = org)).let { if (it.first.isNotEmpty()) return it }; empty = true } catch (e: ClaudeApp.Failed) { if (e.code != 400 && e.code != 404 && e.code != 422) throw e; why = e }
        try { read(app.ask("GET", "$base/threads", null, org)).let { if (it.first.isNotEmpty()) return it }; empty = true } catch (e: ClaudeApp.Failed) { if (e.code == 0 || e.code >= 500) throw e }
        val out = ArrayList<DuetTask>(); val on = HashMap<String, String>()
        for (s in listOf("needs_input", "failed", "working", "idle", "resolved")) try {
            val (l, m) = read(app.room("GET", "$base/threads?status=$s", org = org)); some = true
            out += l.map { if (it.status.isEmpty()) it.copy(status = s) else it }; (m[s] ?: m[""])?.let { on[s] = it }
        } catch (e: ClaudeApp.Failed) { if (e.code == 0 || e.code >= 500) throw e; if (!some) break }
        if (out.isNotEmpty()) return out to on
        dryUntil = System.currentTimeMillis() + 3 * 60_000L; dryWhy = if (empty || some) null else why
        }
        // what Duet's own page is told, looked at out of sight
        if (System.currentTimeMillis() - paged > (if (fromPage.isEmpty()) 30 else 5) * 60_000L) { paged = System.currentTimeMillis(); app.duetTasks(id).map { read(it) }.filter { it.first.isNotEmpty() }.let { l -> if (l.isNotEmpty()) { fromPage = l.flatMap { it.first }.distinctBy { it.id }; return fromPage to l.last().second } } }
        else if (fromPage.isNotEmpty()) return fromPage to more
        val l = try { app.room("GET", "$base/timeline?thread_roots_only=true", org = org).optJSONArray("data").objects() } catch (e: ClaudeApp.Failed) { emptyList() }
        // tasks the conversation showed count as well
        val seen = (take(l.filter { isDuetTask(it) && duetNotice(it) == null }, "") + roots.values.filter { isDuetTask(it) && duetNotice(it) == null }.map { duetTask(it) }).distinctBy { it.id }
        if (seen.isEmpty() && !empty && !some) why?.let { throw it }
        return seen to emptyMap()
    }
    suspend fun loadTasks() {
        val (l, on) = list()
        // pages that were turned to stay
        val had = tasks.filter { o -> l.none { it.id == o.id } }.takeIf { asked.contains("more") }.orEmpty()
        tasks = sorted(l + had); if (had.isEmpty()) more = on; asked = asked + "tasks"; keep()
    }
    suspend fun moreTasks(state: String) {
        val from = more[state] ?: return
        val (l, on) = read(app.room("GET", "$base/threads?cursor=" + java.net.URLEncoder.encode(from, "UTF-8") + (if (state.isEmpty()) "" else "&status=$state"), org = org))
        tasks = sorted(tasks + l.map { if (it.status.isEmpty()) it.copy(status = state) else it }); asked = asked + "more"
        more = (more - state) + listOfNotNull((on[state] ?: on[""])?.let { state to it })
    }
    suspend fun resolve(t: DuetTask, done: Boolean) { app.room("PATCH", "$base/threads/${t.id}", JSONObject().put("resolved", done), org); tasks = tasks.map { if (it.id == t.id) it.copy(status = if (done) "resolved" else "idle") else it }; runCatching { loadTasks() } }
    /** Out of the way until so many days have passed. */
    suspend fun remind(t: DuetTask, days: Int) { app.room("PATCH", "$base/threads/${t.id}", JSONObject().put("remind_in_days", days), org); runCatching { loadTasks() } }
    suspend fun answer(a: DuetAsk, option: Int = -1, text: String = "") { app.room("POST", "$base/decisions/${a.msg}/choose", JSONObject().apply { if (option >= 0) put("option_index", option) else if (text.isNotBlank()) put("answer_text", text.trim()) else put("skip", true) }, org) }
    suspend fun react(msg: String, r: DuetReaction) { if (r.mine) app.room("DELETE", "$base/messages/$msg/reactions/" + java.net.URLEncoder.encode(r.emoji, "UTF-8").replace("+", "%20"), null, org) else app.room("POST", "$base/messages/$msg/reactions", JSONObject().put("emoji", r.emoji), org) }
    suspend fun rename(t: DuetTask, name: String) { app.room("PATCH", "$base/threads/${t.id}", JSONObject().put("display_name", name), org); tasks = tasks.map { if (it.id == t.id) it.copy(title = name) else it } }

    suspend fun loadThings(next: Boolean = false) {
        val r = app.room("GET", "$base/artifacts" + if (next && moreThings.isNotEmpty()) "?cursor=" + java.net.URLEncoder.encode(moreThings, "UTF-8") else "", org = org)
        val l = (r.optJSONArray("data") ?: r.optJSONArray("artifacts") ?: r.optJSONArray("items")).objects().map(::duetThing)
        if (next || things.size <= l.size || l.isEmpty()) moreThings = r.str("next_cursor")
        things = (if (next) things + l else l + things.filter { o -> asked.contains("things") && things.size > l.size && l.none { it.id == o.id } }).distinctBy { it.id.ifEmpty { it.href + it.path } }; asked = asked + "things"; keep()
    }
    suspend fun loadFiles(folder: String = "") {
        val out = ArrayList<DuetFile>(); var cursor = ""
        for (i in 0 until 5) {
            val r = app.room("POST", "$base/files:list", JSONObject().put("path", folder).apply { if (cursor.isNotEmpty()) put("cursor", cursor) }, org)
            r.optJSONArray("entries").objects().forEach { out += DuetFile(it.str("path"), it.optBoolean("is_directory"), it.optLong("size_bytes"), isoTime(it.str("created_at"))) }
            cursor = r.str("cursor"); if (cursor.isEmpty()) break
        }
        files = files + (folder to out.filter { it.path.trim('/') != folder.trim('/') }.distinctBy { it.path }.sortedWith(compareByDescending<DuetFile> { it.folder }.thenByDescending { it.at }.thenBy { it.name.lowercase() })); asked = asked + "files"; keep()
    }
    suspend fun bytes(path: String) = app.file("$base/files:open", of = org, body = JSONObject().put("path", path))
    suspend fun bytes(t: DuetThing) = if (t.path.isNotEmpty()) runCatching { bytes(t.path) }.getOrElse { if (it is kotlinx.coroutines.CancellationException || t.id.isEmpty()) throw it; made(t.id) } else made(t.id)
    private suspend fun made(thing: String) = app.file("$base/attached_outputs/$thing", of = org)

    suspend fun loadConfig() { app.room("GET", "$base/config", org = org).let { it.optJSONObject("config") ?: it }.let { c -> model = c.str("channel_session_model").ifBlank { c.str("default_model") } } }
    /** For the conversation and the tasks it starts. */
    suspend fun pickModel(m: String) { app.room("PATCH", "$base/config", JSONObject().put("channel_session_model", m).put("default_model", m), org); model = m }

    /** The lists as they were at the last visit stand there at once; only then is Claude asked. */
    private fun keep() { val t = tasks; val th = things; val f = files[""].orEmpty()
        app.scope.launch { runCatching { TalkShelf.keep(app.accId, "duetside|$id", JSONObject()
            .put("tasks", JSONArray(t.take(120).map { x -> JSONObject().put("s", x.status).put("m", roots[x.id] ?: JSONObject().put("id", x.id).put("display_name", x.title)) }))
            .put("things", JSONArray(th.take(150).map { x -> JSONObject().put("id", x.id).put("n", x.name).put("k", x.kind).put("h", x.href).put("p", x.path).put("s", x.size).put("a", x.at) }))
            .put("files", JSONArray(f.take(300).map { x -> JSONObject().put("p", x.path).put("d", x.folder).put("s", x.size).put("a", x.at) })).toString()) } } }
    private fun restore() = runCatching {
        val o = JSONObject(TalkShelf.read(app.accId, "duetside|$id").ifEmpty { return@runCatching })
        val t = o.optJSONArray("tasks").objects().mapNotNull { x -> x.optJSONObject("m")?.let { m -> roots.putIfAbsent(m.str("id"), m); duetTask(m, x.str("s")).copy(status = x.str("s")) } }
        if ("tasks" !in asked && tasks.isEmpty()) tasks = sorted(t)
        if ("things" !in asked && things.isEmpty()) things = o.optJSONArray("things").objects().map { DuetThing(it.str("id"), it.str("n"), it.str("k"), it.str("h"), it.str("p"), it.optLong("s"), it.optLong("a")) }
        if ("files" !in asked && files.isEmpty()) files = o.optJSONArray("files").objects().map { DuetFile(it.str("p"), it.optBoolean("d"), it.optLong("s"), it.optLong("a")) }.let { if (it.isEmpty()) emptyMap() else mapOf("" to it) }
    }
    init { app.scope.launch { restore() } }

    companion object {
        private val all = ConcurrentHashMap<String, Duet>()
        fun of(app: ClaudeApp, id: String, org: String) = all.getOrPut(app.accId + "|" + id) { Duet(app, id, org) }
    }
}
