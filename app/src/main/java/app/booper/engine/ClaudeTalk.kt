package app.booper.engine

import kotlinx.coroutines.sync.withLock
import app.booper.data.Extra
import app.booper.data.Store
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.ui.L
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlinx.coroutines.withTimeoutOrNull
import android.util.Base64

data class ClaudeStep(val id: String, val tool: String, val title: String, val input: String = "", val output: String = "", val done: Boolean = false, val failed: Boolean = false,
                      val file: String = "", val plus: Int = 0, val minus: Int = 0, val diff: List<String> = emptyList())
data class ClaudeTodo(val text: String, val state: String)
/** A command without what only prepares it: values set first and changes of folder. */
internal fun plainCommand(c: String): String {
    var t = c.trim()
    val first = Regex("^(?:(?:export\\s+)?[A-Za-z_]\\w*=(?:\"[^\"]*\"|'[^']*'|[^\\s;&]*)|cd\\s+[^\\s;&]+|set\\s+-\\S+)\\s*(?:;|&&|\\n|\\s|$)\\s*")
    while (true) { val m = first.find(t) ?: break; t = t.substring(m.range.last + 1).trim() }
    return t.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(140)
}
/** An agent or a command that is running now; [doing]: its latest step. */
data class ClaudeRunning(val id: String, val agent: Boolean, val title: String, val doing: String, val since: Long, val kind: String = "", val steps: List<String> = emptyList())
data class ClaudeQuestion(val text: String, val head: String, val options: List<ClaudeOption>, val many: Boolean)

/** Claude's safety filters stopped an answer. [at] tells one from the next, [to] is the model the session itself offers, [ask] its open question. */
data class ClaudeFlag(val at: String, val to: String = "", val ask: String = "")

sealed class ClaudeItem { abstract val id: String
    /** [sent]: Claude's server has taken it, Claude has not picked it up yet. [data]: the attached files that are at hand. */
    data class Said(override val id: String, val text: String, val files: List<String>, val at: Long, val waiting: Boolean = false, val failed: Boolean = false, val sent: Boolean = false, val data: List<ClaudeFile> = emptyList()) : ClaudeItem()
    data class Answer(override val id: String, val text: String, val at: Long, val live: Boolean = false) : ClaudeItem()
    data class Thought(override val id: String, val text: String, val live: Boolean = false) : ClaudeItem()
    data class Work(override val id: String, val steps: List<ClaudeStep>) : ClaudeItem()
    /** A page or document that was made (an artifact); [kind]: html, svg, md or the name of a language. */
    data class Doc(override val id: String, val title: String, val kind: String, val body: String) : ClaudeItem()
    /** Pictures a step brought back: what Claude looked at. */
    data class Seen(override val id: String, val files: List<ClaudeFile>) : ClaudeItem()
    /** A file Claude handed over; [file]: its number on the server, or in a chat its path ("/mnt/…") in Claude's own workspace. */
    data class Sent(override val id: String, val name: String, val file: String) : ClaudeItem()
    /** A page that was published for the person. */
    data class Page(override val id: String, val url: String) : ClaudeItem()
    /** Work Duet does aside, with a conversation of its own. */
    data class Task(override val id: String, val task: DuetTask) : ClaudeItem()
    data class Decide(override val id: String, val ask: DuetAsk) : ClaudeItem()
    data class React(override val id: String, val msg: String, val list: List<DuetReaction>) : ClaudeItem()
    data class Note(override val id: String, val text: String, val bad: Boolean = false) : ClaudeItem()
    /** Claude waits for a yes or no. [raw] is the request as it came. */
    data class Ask(override val id: String, val tool: String, val title: String, val about: String, val raw: JSONObject) : ClaudeItem()
    data class Choose(override val id: String, val questions: List<ClaudeQuestion>, val raw: JSONObject) : ClaudeItem()
}

/** Files that are shown where they stand. */
internal fun isPicture(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "avif")
private val SENT = Regex("(?m)^\\s*(.+?)\\s*(?:→|->)\\s*file_uuid:\\s*([0-9a-fA-F-]{36})")
private val PAGE = Regex("https://claude\\.ai/(?:code/)?artifacts?/[A-Za-z0-9_-]{8,}")
/** What a finished step handed to the person: files, or the address of a published page. */
internal fun claudeGiven(id: String, tool: String, said: String): List<ClaudeItem> = when {
    tool.endsWith("SendUserFile") || tool.endsWith("present_files") -> SENT.findAll(said).map { ClaudeItem.Sent("$id-${it.groupValues[2]}", it.groupValues[1].substringAfterLast('/'), it.groupValues[2]) }.toList()
    tool.contains("publish") || tool.endsWith("edit_version") || tool.endsWith("Artifact") -> listOfNotNull(PAGE.find(said)?.let { ClaudeItem.Page("$id-page", it.value) })
    else -> emptyList()
}

private val LEFT = Regex("computer://(/mnt/[^)\\s\"'>\\]]+)")
/** The files a chat hands over: they stand in the answer of the step as resources with a path, or only in what the step was asked. */
private fun chatFiles(id: String, tool: String, input: JSONObject?, r: JSONObject?): List<ClaudeItem.Sent> {
    fun one(path: String, name: String) = ClaudeItem.Sent("$id-$path", name.ifBlank { path.substringAfterLast('/') }, path)
    val got = (r?.opt("content") as? JSONArray).objects().filter { it.str("type") == "local_resource" }.mapNotNull { x ->
        val path = x.str("file_path"); if (path.isBlank()) null else one(path, x.str("name").let { n -> val ext = path.substringAfterLast('/').substringAfterLast('.', ""); if (n.isBlank() || ext.isNotEmpty() && !n.endsWith(".$ext", true)) "" else n }) }
    if (got.isNotEmpty() || !tool.endsWith("present_files") || r?.optBoolean("is_error") == true) return got.distinctBy { it.file }
    val asked = input?.optJSONArray("filepaths") ?: return emptyList()
    return (0 until asked.length()).map { asked.optString(it) }.filter { it.startsWith("/") }.distinct().map { one(it, "") }
}

/** The artifact or file a tool call writes, when it is one to open. */
fun claudeDoc(id: String, tool: String, i: JSONObject): ClaudeItem.Doc? {
    val path = i.str("path").ifBlank { i.str("file_path") }
    val body = when (tool) { "artifacts" -> i.str("content"); "create_file" -> i.str("file_text"); "Write" -> i.str("content"); "show_widget" -> i.str("widget_code"); else -> "" }
    if (body.isBlank()) return null
    val type = i.str("type"); val ext = path.substringAfterLast('.', "").lowercase()
    val kind = when {
        tool == "show_widget" -> if (body.trimStart().startsWith("<svg")) "svg" else "html"
        "html" in type || ext == "html" || ext == "htm" -> "html"
        "svg" in type || ext == "svg" -> "svg"
        "markdown" in type || ext == "md" -> "md"
        else -> i.str("language").ifBlank { ext }
    }
    // a Code session writes files all the time: only what reads as a page or a text gets a card there
    if (tool == "Write" && kind !in listOf("html", "svg", "md")) return null
    return ClaudeItem.Doc("doc-$id", i.str("title").ifBlank { path.substringAfterLast('/') }.ifBlank { "Artifact" }, kind, body)
}

/** What a tool call is about, in one line, with the changed lines of an edit. */
fun claudeStep(id: String, name: String, i: JSONObject): ClaudeStep {
    val path = i.str("file_path").ifBlank { i.str("notebook_path") }.ifBlank { i.str("path") }
    val short = path.split('/').filter { it.isNotEmpty() }.takeLast(2).joinToString("/")
    fun change(a: String, b: String): Triple<Int, Int, List<String>> {
        val x = if (a.isEmpty()) emptyList() else a.split('\n'); val y = if (b.isEmpty()) emptyList() else b.split('\n')
        var s = 0; while (s < x.size && s < y.size && x[s] == y[s]) s++
        var e = 0; while (e < x.size - s && e < y.size - s && x[x.size - 1 - e] == y[y.size - 1 - e]) e++
        val gone = x.subList(s, x.size - e); val came = y.subList(s, y.size - e)
        return Triple(came.size, gone.size, (x.subList(maxOf(0, s - 2), s).map { " $it" } + gone.map { "-$it" } + came.map { "+$it" } + x.subList(x.size - e, minOf(x.size, x.size - e + 2)).map { " $it" }).take(400))
    }
    return when (name) {
        "Edit", "Write", "MultiEdit" -> {
            val edits = i.optJSONArray("edits").objects()
            val c = if (name == "Write") listOf(change("", i.str("content"))) else if (edits.isNotEmpty()) edits.map { change(it.str("old_string"), it.str("new_string")) } else listOf(change(i.str("old_string"), i.str("new_string")))
            ClaudeStep(id, name, short, file = path, plus = c.sumOf { it.first }, minus = c.sumOf { it.second }, diff = c.flatMap { it.third })
        }
        "Bash" -> ClaudeStep(id, name, i.str("description").ifBlank { i.str("command").lineSequence().first().take(140) }, input = i.str("command"))
        "Read" -> ClaudeStep(id, name, short, file = path)
        "TodoWrite" -> ClaudeStep(id, name, L("Updated the plan"))
        else -> {
            val main = listOf("description", "query", "pattern", "url", "prompt", "title", "command", "skill").firstNotNullOfOrNull { k -> i.str(k).takeIf { it.isNotBlank() } } ?: short
            ClaudeStep(id, name, main.lineSequence().first().take(140), input = if (i.length() > 0) i.toString(2).take(6000) else "", file = path)
        }
    }
}

/** One open conversation: a chat, a Code session or Duet. */
class ClaudeTalk(val app: ClaudeApp, id0: String, val kind: String, org0: String = "", val temp: Boolean = false) {
    var id by mutableStateOf(id0); private set
    @Volatile var org = org0
    var title by mutableStateOf("")
    /** The project a new chat is started in. */
    var project = ""
    var items by mutableStateOf<List<ClaudeItem>>(emptyList())
    var working by mutableStateOf(false)
    /** What it is doing now, for the line under the conversation. */
    var doing by mutableStateOf("")
    var since by mutableLongStateOf(0L)
    var problem by mutableStateOf("")
    var loading by mutableStateOf(true)
    var older by mutableStateOf(false)
    var todos by mutableStateOf<List<ClaudeTodo>>(emptyList())
    var running by mutableStateOf<List<ClaudeRunning>>(emptyList())
    var model by mutableStateOf("")
    /** The last answer was stopped by the safety filters and nothing was done about it yet. */
    var flagged by mutableStateOf<ClaudeFlag?>(null)
        private set
    /** Those the user has dealt with: they are not shown again with the next look at the history. */
    private val unflagged = HashSet<String>()
    private fun flag(f: ClaudeFlag?) { flagged = f?.takeIf { it.at !in unflagged } }

    /** Which model to go on with: the one the session names, else the next simpler one of those there are. */
    fun lower(): ClaudeModel? {
        val all = app.models[if (kind == "chat") "chat" else "code"].orEmpty().filter { !it.off }
        flagged?.to?.takeIf { it.isNotEmpty() }?.let { t -> return all.firstOrNull { it.id == t } ?: ClaudeModel(t, t, "", false, false, emptyList(), emptyList()) }
        val now = model.ifEmpty { app.model[if (kind == "chat") "chat" else "code"].orEmpty() }
        fun rank(m: String) = listOf("haiku", "sonnet", "opus").indexOfFirst { it in m.lowercase() }.let { if (it < 0) 3 else it }
        return all.filter { it.id != now && rank(it.id) < rank(now) }.maxByOrNull { rank(it.id) }
    }

    /** Asks the last message once more, with [to]. Only this conversation changes its model. False when it has to be written again. */
    fun again(to: String): Boolean {
        val f = flagged ?: return false
        val s = items.lastOrNull { it is ClaudeItem.Said && !(it as ClaudeItem.Said).waiting } as? ClaudeItem.Said
        unflagged += f.at; flagged = null
        model = to
        if (s == null || s.files.size > s.data.size) { if (kind == "code" && id.isNotEmpty()) act { close(f); control("set_model") { put("model", to) } }; return false }
        if (kind == "chat") {
            rewound = parents[s.id].orEmpty().ifEmpty { ClaudeApp.ROOT }; silent = true
            items = items.takeWhile { it.id != s.id }; send(s.text, s.data)
        } else act { close(f); control("set_model") { put("model", to) }; send(s.text, s.data) }
        return true
    }
    /** The session's own question is closed without an answer, so that it does not go on waiting for one. */
    private suspend fun close(f: ClaudeFlag) {
        if (f.ask.isEmpty()) return
        synchronized(answered) { answered += f.ask }
        post(JSONObject().put("type", "control_response").put("uuid", UUID.randomUUID().toString()).put("session_id", cse())
            .put("response", JSONObject().put("subtype", "success").put("request_id", f.ask).put("response", JSONObject().put("behavior", "cancelled"))))
    }
    var effort by mutableStateOf("")
    var permission by mutableStateOf("")
    var used by mutableLongStateOf(0L)
    /** The commands the session itself knows, without their stroke. */
    var slashes by mutableStateOf<List<String>>(emptyList())
        private set
    /** How much fits before the earlier messages are summarized; [whole]: what the model itself could take. */
    var room by mutableLongStateOf(0L)
    var whole by mutableLongStateOf(0L)
    /** A long window is not used up: the session summarizes well before its end. Where, it tells itself, or shows by doing it. */
    private fun fits(max: Long) {
        whole = max
        // a full number is easier to read than the exact place: 366k is shown as 400k
        val at = Extra.text("ctx_" + model.substringBefore('[')).toLongOrNull()?.let { (it + 99_999) / 100_000 * 100_000 } ?: if (max >= 900_000) 400_000L else full(max)
        // already beyond that: this one is set to go on
        room = if (max <= 0) max else if (at in 1 until max && used <= at + at / 20) at else full(max)
    }
    /** The server itself may tell 376.6k: the same full number there. */
    private fun full(n: Long) = if (n in 210_000L..899_999L) (n + 99_999) / 100_000 * 100_000 else n
    private fun summarizedAt(n: Long) { if (n >= 100_000) { Extra.put("ctx_" + model.substringBefore('['), n.toString()); if (whole > 0) fits(whole) } }
    private var askedFull = ""; private var sumAt = 0L
    /** Asks a session at work how far it goes; a sleeping one is not woken for that. */
    private fun askFull() {
        if (kind != "code" || !working || askedFull == "$id|$model" || id.isEmpty()) return
        askedFull = "$id|$model"
        scope.launch { runCatching {
            val rid = UUID.randomUUID().toString(); val done = kotlinx.coroutines.CompletableDeferred<JSONObject>(); replies[rid] = done
            try {
                post(JSONObject().put("type", "control_request").put("request_id", rid).put("uuid", UUID.randomUUID().toString()).put("request", JSONObject().put("subtype", "get_context_usage")))
                val o = withTimeoutOrNull(60_000) { done.await() }?.optJSONObject("response") ?: return@runCatching
                fun n(vararg k: String) = k.firstNotNullOfOrNull { o.optLong(it).takeIf { v -> v > 0 } } ?: 0L
                val max = n("rawMaxTokens", "raw_max_tokens", "maxTokens", "max_tokens")
                if (o.optBoolean("isAutoCompactEnabled", true)) summarizedAt(n("autoCompactThreshold", "auto_compact_threshold"))
                if (max > 0) { n("totalTokens", "total_tokens").let { if (it > 0) used = it }; fits(max); roomTold = true }
            } finally { replies.remove(rid) }
        } }
    }
    var branch by mutableStateOf("")
    var repo by mutableStateOf("")
    var tokensIn by mutableLongStateOf(0L)
    var tokensOut by mutableLongStateOf(0L)
    /** Tokens written since the last message was sent from here; 0 until one was. */
    var spent by mutableLongStateOf(0L)
    private var spentFrom = -1L

    private val scope get() = app.scope
    private var follow: Job? = null
    private var answer: Job? = null
    /** The message whose files are still going up: until they are, nothing has reached Claude and it can be taken back. */
    var uploading by mutableStateOf("")
        private set
    /** The files of the message on its way that are up, of how many; empty with one file. */
    var uploaded by mutableStateOf("")
        private set
    private var going: Job? = null
    private var goingId = ""
    /** Nothing was answered to it yet: it can come back into the box. */
    fun canTakeBack(s: ClaudeItem.Said) = s.waiting && !s.failed && !s.sent && (kind == "chat" && answer?.isActive == true || kind == "duet" && s.id == goingId && uploading == s.id || kind == "code" && s.id == goingId && going?.isActive == true && (s.id != "me" || id.isEmpty()))
    fun takeBack(s: ClaudeItem.Said): Boolean {
        if (!canTakeBack(s)) return false
        if (kind == "chat") {
            val out = working
            answer?.cancel(); answer = null
            // it may stand on the server already: what follows is hung where it was hung
            if (out && id.isNotEmpty()) { halted = true; if (rewound == null) rewound = leaf.ifEmpty { ClaudeApp.ROOT }; silent = true; act { runCatching { app.ask("POST", "/api/organizations/$org/chat_conversations/$id/stop_response", JSONObject(), org) } } }
            working = false; doing = ""
        } else { going?.cancel(); going = null; goingId = ""; synchronized(waiting) { waiting.remove(s.id) } }
        uploading = ""; uploaded = ""; items = items.filter { it.id != s.id }
        return true
    }

    // ---------- back to an earlier message
    /** The next message of a chat is hung here instead of at its end; what came after is out of sight until then. */
    var rewound by mutableStateOf<String?>(null)
        private set
    /** It only holds back a message that was cancelled: nothing to tell about. */
    var silent by mutableStateOf(false)
        private set
    var rewinding by mutableStateOf(false)
        private set
    private val parents = HashMap<String, String>()
    fun canRewind(s: ClaudeItem.Said) = !temp && !s.waiting && !s.failed && !rewinding && id.isNotEmpty() && (kind == "code" || kind == "chat" && !working && s.id in parents)
    /** Everything from [s] on goes; [back] gets the message itself. */
    fun rewind(s: ClaudeItem.Said, back: (ClaudeItem.Said) -> Unit) {
        if (!canRewind(s)) return
        if (kind == "chat") {
            rewound = parents[s.id].orEmpty().ifEmpty { ClaudeApp.ROOT }; silent = false
            items = items.takeWhile { it.id != s.id }; back(s); return
        }
        rewinding = true
        act { try {
            val rid = UUID.randomUUID().toString(); val done = kotlinx.coroutines.CompletableDeferred<JSONObject>()
            replies[rid] = done; aims[rid] = s.id
            val last = items.lastOrNull { it is ClaudeItem.Said && !(it as ClaudeItem.Said).waiting }?.id ?: s.id
            post(JSONObject().put("type", "control_request").put("request_id", rid).put("uuid", UUID.randomUUID().toString()).put("request", JSONObject().put("subtype", "rewind_conversation")
                .put("target_message_uuid", s.id).put("interrupt_if_running", true).put("last_seen_user_message_uuid", last)
                // said to have failed here, it must not happen later all the same
                .put("expires_at", java.time.Instant.now().plusSeconds(50).truncatedTo(java.time.temporal.ChronoUnit.MILLIS).toString())))
            val r = withTimeoutOrNull(55_000) { done.await() }.also { replies.remove(rid) } ?: throw ClaudeApp.Failed(0, L("The session did not answer; nothing was rewound"))
            val o = r.optJSONObject("response")
            if (r.str("subtype") != "success" || o?.optBoolean("rewound") != true) throw ClaudeApp.Failed(0, L("It cannot be rewound to this message") + (o.str("error").ifBlank { r.str("error") }).let { if (it.isBlank()) "" else ": $it" })
            draw(); back(s)
        } finally { rewinding = false } }
    }
    fun unwind() { rewound = null; act { loadChat() } }
    private val replies = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<JSONObject>>()
    private val aims = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** Stretches of a session that were rewound: from this message until that moment. */
    private class Cut(val from: String, val at: Long, val to: Long)
    private var cuts: List<Cut>? = null
    private fun cutBox() = Engine.appContext().getSharedPreferences("booper_clcut", 0)
    private fun cut(list: List<JSONObject>): List<JSONObject> {
        val known = cuts ?: runCatching { JSONArray(cutBox().getString(bare(), "[]")) }.getOrDefault(JSONArray()).objects().map { Cut(it.str("from"), it.optLong("at"), it.optLong("to")) }.also { cuts = it }
        val asked = HashMap<String, String>(aims)
        list.forEach { p -> if (p.str("type") == "control_request") p.optJSONObject("request")?.let { if (it.str("subtype") == "rewind_conversation") asked[p.str("request_id")] = it.str("target_message_uuid") } }
        val more = list.mapNotNull { p ->
            if (p.str("type") != "control_response") return@mapNotNull null
            val r = p.optJSONObject("response"); val o = r?.optJSONObject("response") ?: return@mapNotNull null
            if (!o.optBoolean("rewound")) return@mapNotNull null
            val from = o.str("targetMessageUuid").ifBlank { asked[r.str("request_id")].orEmpty() }; val to = p.optLong("_at")
            if (from.isEmpty() || known.any { it.from == from && it.to == to }) return@mapNotNull null
            val at = list.firstOrNull { it.str("uuid") == from }?.optLong("_at") ?: return@mapNotNull null
            Cut(from, at, if (to > 0) to else System.currentTimeMillis())
        }
        val l = known + more
        if (more.isNotEmpty()) { cuts = l; cutBox().edit().putString(bare(), JSONArray(l.takeLast(30).map { JSONObject().put("from", it.from).put("at", it.at).put("to", it.to) }).toString()).apply() }
        if (l.isEmpty()) return list
        return list.filter { p -> val t = p.optLong("_at"); l.none { p.str("uuid") == it.from || t > 0 && it.at > 0 && t >= it.at && t <= it.to } }
    }
    private val surface = if (kind == "chat") "chat" else "code"

    /** Its screen is there. */
    private var shown = false
    val visible get() = shown
    /** Its events are being listened to, so that it tells of its end by itself. */
    val listening get() = follow?.isActive == true
    internal val address get() = "/$kind/" + if (kind == "code") "session_" + id.removePrefix("cse_").removePrefix("session_") else id
    private var watch: Job? = null
    @Volatile private var halted = false
    private var told = ""
    /** The page is kept running while an answer is written, also with Booper out of sight. */
    private fun awake() { AiLive.poke(); if (watch?.isActive != true) watch = scope.launch { while (isActive && working) { Rest.answering(); if (Engine.front.value <= 0) Engine.wakeWeb(60_000); delay(20_000) } } }
    /** It stopped working: whoever is not looking hears of it, also when it waits for a yes. */
    private fun ended() {
        val last = items.lastOrNull { it is ClaudeItem.Answer || it is ClaudeItem.Ask || it is ClaudeItem.Choose }
        val text = when (last) { is ClaudeItem.Answer -> last.text; is ClaudeItem.Ask -> L("Claude asks for permission") + ": " + last.title; is ClaudeItem.Choose -> last.questions.firstOrNull()?.text.orEmpty(); else -> null }
        val seen = shown && Engine.front.value > 0
        if (kind == "code" && last != null && id.isNotEmpty() && !ClaudeWatch.tell(app.accId, id, last.id)) { if (!shown) { follow?.cancel(); follow = null }; return }
        if (text != null && !halted && !temp && kind != "duet" && id.isNotEmpty() && last?.id != told && !seen) Store.account(app.accId)?.let { told = last?.id.orEmpty(); Notifier.answer(it, address, title, text) }
        if (!shown) { follow?.cancel(); follow = null }
    }

    fun open() {
        shown = true
        if (id.isNotEmpty() && kind != "duet") Notifier.cancel(app.accId + "|" + address)
        if (follow?.isActive == true) return
        if (id.isEmpty()) { loading = false; app.run { }; return }
        chatAt = 0; same = 0
        follow = scope.launch {
            restore()
            if (!Net.on && items.isEmpty()) problem = L("You're offline")
            var wait = 1500L; var bad = 0L
            while (isActive) {
                try {
                    app.start(); if (org.isEmpty()) org = app.org
                    when (kind) { "code" -> followCode(); "duet" -> followDuet(); else -> {
                        // the whole conversation comes over each time it is read: only with somebody looking, and only when it changed
                        if (!loading) Engine.front.first { it > 0 }
                        if (answer?.isActive != true) freshChat(); problem = ""; loading = false
                        // a message without its answer yet: it was written elsewhere and is being answered
                        delay(if (working || unanswered()) 4_000L else if (same < 4) 6_000L else 12_000L) } }
                    wait = 1500L; bad = 0L
                } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                    if (fine) { fine = false; bad = 0L; wait = 1500L }
                    if (bad == 0L) bad = System.currentTimeMillis()
                    // a moment's noise is not shown: only what still fails after a while, or will not change
                    val long = System.currentTimeMillis() - bad
                    if (!app.lasting(e) && long > 12_000) runCatching { app.renew() }
                    if (app.lasting(e) || long > 60_000) { loading = false; problem = e.message.orEmpty() } else wait = 1500L
                    if (e is ClaudeApp.Failed && e.code in setOf(401, 403, 404)) { delay(30_000) } else { delay(wait); wait = minOf(wait * 2, 30_000) }
                }
            }
        }
    }
    /** An answer that is being written goes on; only the listening stops. */
    fun close() {
        shown = false
        if (kind == "code" && fine) scope.launch { runCatching { keepCode() } }
        val f = follow ?: return
        if (kind != "code" || !working && synchronized(waiting) { waiting.values.none { !it.failed } }) { f.cancel(); follow = null; return }
        // a session at work is listened to a while longer, so that its end can be told
        scope.launch { delay(30 * 60_000L); if (!shown && follow === f) { f.cancel(); follow = null } }
    }
    /** The conversation was read since the last failure. */
    private var fine = false
    /** Claude no longer takes messages for this chat from here: it was moved to its new form. */
    var moved by mutableStateOf(false)
    /** Why writing it into claude.ai's own box did not work either; empty when that was not tried or it did work. */
    var pageWhy by mutableStateOf("")
        private set
    fun hideMoved() { moved = false; problem = ""; pageWhy = "" }
    /** A message written while Claude answers: it goes out as soon as the answer has been stopped. */
    var held by mutableStateOf<String?>(null)
        private set
    /** A message Claude did not take, on its way back into the box it was written in. */
    var unsent by mutableStateOf<ClaudeItem.Said?>(null)
    /** Takes the failed message out of the conversation: its words and files stand in the box again. */
    fun givenBack(s: ClaudeItem.Said) { unsent = null; items = items.filter { it.id != s.id } }
    private var cutting: Job? = null
    /** The server has begun to answer what was sent last. */
    @Volatile private var reached = false
    private fun fail(e: Throwable) { problem = e.message ?: L("Did not work"); if ("new Claude experience" in problem) moved = true }
    private fun act(f: suspend () -> Unit) = scope.launch { try { app.start(); f() } catch (e: CancellationException) { throw e } catch (e: Throwable) { fail(e) } }

    // ---------- chats
    @Volatile private var leaf = ""
    private var spoken: List<ClaudeItem> = emptyList()

    private fun blocks(mid: String, content: List<JSONObject>, at: Long, live: Boolean): List<ClaudeItem> {
        val out = ArrayList<ClaudeItem>(); val steps = ArrayList<ClaudeStep>()
        fun flush() { if (steps.isNotEmpty()) { out += ClaudeItem.Work("$mid-w${out.size}", steps.toList()); steps.clear() } }
        val results = content.filter { it.str("type") == "tool_result" }.associateBy { it.str("tool_use_id") }
        content.forEachIndexed { n, b ->
            val last = live && n == content.lastIndex
            when (b.str("type")) {
                "text" -> if (b.str("text").isNotBlank()) { flush(); out += ClaudeItem.Answer("$mid-$n", b.str("text").trim(), at, last) }
                "thinking" -> { val t = b.str("thinking").ifBlank { b.optJSONArray("summaries").objects().joinToString("\n") { it.str("summary") } }; if (t.isNotBlank() || last) { flush(); out += ClaudeItem.Thought("$mid-$n", t.trim(), last) } }
                "tool_use" -> {
                    val r = results[b.str("id")]
                    var s = claudeStep(b.str("id").ifBlank { "$mid-$n" }, b.str("integration_name").ifBlank { b.str("name") }, b.optJSONObject("input") ?: JSONObject())
                    if (b.str("message").isNotBlank()) s = s.copy(title = b.str("message"))
                    val wants = r == null && b.optJSONArray("approval_options").let { it != null && it.length() > 0 } && synchronized(answered) { s.id !in answered }
                    if (wants) { flush(); out += ClaudeItem.Ask(s.id, s.tool, s.title, s.input, b); return@forEachIndexed }
                    claudeDoc(s.id, b.str("name"), b.optJSONObject("input") ?: JSONObject())?.let { d -> flush(); out += d }
                    steps += if (r == null) s.copy(done = !live) else s.copy(done = true, failed = r.optBoolean("is_error"), output = said(r.opt("content")).take(8000))
                    seen(s.id, r).takeIf { it.isNotEmpty() }?.let { flush(); out += ClaudeItem.Seen("${s.id}-seen", it) }
                    val given = (if (r != null) claudeGiven(s.id, b.str("name"), said(r.opt("content"))) else emptyList()).ifEmpty { if (r != null || !live) chatFiles(s.id, b.str("name"), b.optJSONObject("input"), r) else emptyList() }
                    if (given.isNotEmpty()) { flush(); out += given }
                }
            }
        }
        flush()
        // a file that is only linked in the words gets its card as well
        if (!live) {
            val there = out.mapNotNull { (it as? ClaudeItem.Sent)?.file }.toSet()
            out += content.filter { it.str("type") == "text" }.flatMap { b -> LEFT.findAll(b.str("text")).map { android.net.Uri.decode(it.groupValues[1]) }.toList() }.distinct().filter { it !in there }.map { ClaudeItem.Sent("$mid-$it", it.substringAfterLast('/'), it) }
        }
        return out
    }

    /** When the chat was last changed, as the account said, when it was read for that, and how often nothing was new since. */
    private var chatMark = ""; private var chatAt = 0L; private var same = 0
    /** The project it belongs to: its chats may be missing from the list of all, whatever happened in them. */
    private var belongs = ""
    /** The last message has no answer yet; after a while without anything new it is taken that none comes. */
    private fun unanswered() = same < 30 && (items.lastOrNull() as? ClaudeItem.Said)?.failed == false
    private suspend fun freshChat() {
        val m = if (temp || org.isEmpty() || id.isEmpty()) "" else app.changed(id, org, chatMark, belongs); val now = System.currentTimeMillis()
        if (chatAt > 0 && (if (m.isNotEmpty()) isoTime(m) == isoTime(chatMark) else now - chatAt < 45_000) && !unanswered()) { same++; return }
        val had = leaf; loadChat(m = m); if (leaf != had) same = 0 else same++
    }
    // a long chat takes many times its size in memory while it is read: the same one is not read twice at once
    private val reading = kotlinx.coroutines.sync.Mutex()
    private suspend fun loadChat(mine: Boolean = false, m: String = "") = reading.withLock {
        var c: JSONObject? = null; var err: Throwable? = null
        for (o in app.orgsFor(org)) try { c = app.ask("GET", "/api/organizations/$o/chat_conversations/$id?tree=True&rendering_mode=messages&render_all_tools=true", org = o); org = o; break } catch (e: ClaudeApp.Failed) { err = e; if (e.code != 404 && e.code != 403) throw e }
        val o = c ?: throw (err ?: ClaudeApp.Failed(0, L("No answer")))
        val was = leaf
        TalkShelf.pack(app.accId, o)
        showChat(o, mine)
        // the chat says itself when it was changed: what was just read, after a message of one's own too, is not fetched a second time
        val mark = m.ifEmpty { o.str("updated_at") }; val news = mark != chatMark
        chatMark = mark; chatAt = System.currentTimeMillis(); belongs = o.str("project_uuid")
        if (stale || was != leaf || news) { stale = false; o.put("_mark", mark); if (!temp) scope.launch { TalkShelf.keep(app.accId, "chat|$id", o.toString()) } }
    }
    /** What stands here is from the last visit; the page has not been asked yet. */
    @Volatile private var stale = false
    private fun restore() {
        if (id.isEmpty() || temp || items.isNotEmpty()) return
        runCatching {
            if (kind == "chat") { val t = TalkShelf.read(app.accId, "chat|$id"); if (t.isNotEmpty()) { val o = JSONObject(t); if (!TalkShelf.complete(app.accId, o)) return; showChat(o, false); stale = true
                if (items.isNotEmpty()) belongs = o.str("project_uuid") } }
            else if (kind == "code") {
                val t = TalkShelf.read(app.accId, "code|" + bare()); if (t.isEmpty()) return
                val o = JSONObject(t); TalkShelf.pack(app.accId, o); if (!TalkShelf.complete(app.accId, o)) return
                if (title.isEmpty()) title = o.str("title"); if (model.isEmpty()) model = o.str("model"); if (used == 0L) { used = o.optLong("used"); room = o.optLong("room") }
                val l = o.optJSONArray("events").objects().associateBy { it.str("_k") }.filterKeys { it.isNotEmpty() }
                synchronized(events) { if (events.isNotEmpty()) return; events.putAll(l); old = l }
                // from where on something new can come: without it the line would tell the whole session again
                seq = maxOf(seq, o.optLong("seq")); newest = maxOf(newest, l.values.maxOfOrNull { it.optLong("_at") } ?: 0L); readFor = o.optLong("seen")
                next = o.str("next"); older = o.optBoolean("older", true)
                draw()
                // whether it is at work now is not known yet
                working = false; doing = ""
            }
            else if (kind == "duet") {
                val t = TalkShelf.read(app.accId, "duet|$id"); if (t.isEmpty()) return
                val o = JSONObject(t); if (title.isEmpty()) title = o.str("title"); if (org.isEmpty()) org = o.str("org")
                synchronized(posts) { if (posts.isNotEmpty()) return; o.optJSONArray("posts").objects().forEach { posts[it.str("id")] = it } }
                showPosts(Duet.of(app, roomId, org), false); working = false; doing = ""
            }
        }
    }
    /** The events that came from the last visit, until the newest page was read. */
    private var old: Map<String, JSONObject> = emptyMap()
    private var keptAs = ""
    private fun keepCode() {
        if (id.isEmpty() || temp) return
        val l = synchronized(events) { events.entries.map { it.key to it.value } }.sortedByDescending { it.second.optLong("_n") }
        val room0 = this.room; val at = "$seq|${l.size}|$readFor|$title"; if (at == keptAs) return
        var room = 6_000_000; val a = ArrayList<String>()
        for ((k, p) in l) { val s = JSONObject(p, p.keys().asSequence().toList().toTypedArray()).put("_k", k).toString(); room -= s.length; if (room < 0 || a.size >= 400) break; a += s }
        val all = a.size == l.size
        val head = JSONObject().put("title", title).put("model", model).put("used", used).put("room", room0).put("seq", seq).put("seen", readFor)
            .put("next", if (all) next else "").put("older", older || !all).toString().dropLast(1)
        TalkShelf.keep(app.accId, "code|" + bare(), head + ",\"events\":[" + a.joinToString(",") + "]}"); keptAs = at
    }

    private fun showChat(o: JSONObject, mine: Boolean) {
        title = o.str("name"); if (o.str("model").isNotEmpty() && model.isEmpty()) model = o.str("model")
        val all = o.optJSONArray("chat_messages").objects(); val by = all.associateBy { it.str("uuid") }
        val line = ArrayList<JSONObject>(); var m = by[rewound ?: o.str("current_leaf_message_uuid")]
        parents.clear(); all.forEach { parents[it.str("uuid")] = it.str("parent_message_uuid") }
        while (m != null && m !in line) { line.add(0, m); m = by[m.str("parent_message_uuid")] }
        val list = line.ifEmpty { if (rewound == null) all else emptyList() }
        if (!mine && answer?.isActive == true) return
        leaf = list.lastOrNull().str("uuid").ifEmpty { if (rewound == null) "" else ClaudeApp.ROOT }
        spoken = list.flatMap { x ->
            val at = isoTime(x.str("created_at")); val cont = x.optJSONArray("content").objects()
            if (x.str("sender") == "human") listOf(ClaudeItem.Said(x.str("uuid"), cont.filter { it.str("type") == "text" }.joinToString("\n") { it.str("text") }.ifBlank { x.str("text") }.trim(),
                (x.optJSONArray("attachments").objects() + x.optJSONArray("files").objects()).map { it.str("file_name") }.filter { it.isNotEmpty() }.distinct(), at,
                data = (x.optJSONArray("attachments").objects() + x.optJSONArray("files").objects()).let { l -> l.mapNotNull { local[it.str("file_name")] }.ifEmpty { AiSent.of(app.accId, cont.filter { it.str("type") == "text" }.joinToString("\n") { it.str("text") }.ifBlank { x.str("text") }, l.map { it.str("file_name") }.filter { it.isNotEmpty() }.distinct()) }.distinct() }))
            else blocks(x.str("uuid"), cont, at, false)
        }
        items = spoken + items.filter { it is ClaudeItem.Said && it.failed }; working = false; doing = ""
        flag(list.lastOrNull()?.takeIf { it.str("stop_reason") == "refusal" }?.let { ClaudeFlag(it.str("uuid")) })
    }

    /** Stops the answer, keeps what it has said, and sends [text] after it. Nothing that was written goes away. */
    private fun cutIn(text: String, files: List<ClaudeFile>) {
        held = text.ifBlank { files.joinToString(", ") { it.name } }
        cutting = scope.launch { try {
            val a = answer; val first = items.lastOrNull { it is ClaudeItem.Said && it.waiting } as? ClaudeItem.Said
            // what is on its way arrives first, or there is nothing to continue
            withTimeoutOrNull(90_000) { while (a?.isActive == true && !reached) delay(200) }
            if (a?.isActive == true) {
                halted = true
                runCatching { app.ask("POST", "/api/organizations/$org/chat_conversations/$id/stop_response", JSONObject(), org) }
                if (withTimeoutOrNull(8_000) { a.join() } == null) { a.cancel(); a.join() }
            }
            answer = null; working = false; doing = ""
            runCatching { loadChat() }
            var words = text; var with = files
            // stopped before a word of an answer: there is nothing to hang it under, so the two go as one message
            val last = items.lastOrNull() as? ClaudeItem.Said
            if (last != null && !last.failed && last.id in parents && last.files.size <= last.data.size) {
                rewound = parents[last.id].orEmpty().ifEmpty { ClaudeApp.ROOT }; silent = true
                items = items.filter { it.id != last.id }; words = (last.text + "\n\n" + text).trim(); with = last.data + files
            } else if (!reached && first != null && items.none { it is ClaudeItem.Said && it.text == first.text.trim() }) {
                words = (first.text + "\n\n" + text).trim(); with = first.data + files
            }
            held = null
            sendChat(words, with)
        } finally { held = null } }
    }

    private fun sendChat(text: String, files: List<ClaudeFile>) {
        files.forEach { local[it.name] = it }
        AiSent.keep(app.accId, text, files)
        val mine = ClaudeItem.Said("me" + System.nanoTime(), text, files.map { it.name }, System.currentTimeMillis(), true, data = files)
        items = items + mine
        flagged = null; reached = false; pageWhy = ""
        answer = scope.launch {
            var begun = false; var good = false; var stopped = ""
            try {
                app.start(); if (org.isEmpty()) org = app.org
                val fresh = id.isEmpty(); if (fresh) id = app.newChat(temp, project, org)
                // shown from the last visit: the message must follow what was said since, wherever that was
                if (stale && !fresh) {
                    val o = app.ask("GET", "/api/organizations/$org/chat_conversations/$id?tree=True&rendering_mode=messages", org = org)
                    o.str("current_leaf_message_uuid").let { if (it.isNotEmpty() && rewound == null) leaf = it }; stale = false
                }
                val att = JSONArray(); val up = JSONArray()
                if (files.isNotEmpty()) uploading = mine.id
                files.forEach { f -> if (isText(f)) att.put(JSONObject().put("file_name", f.name).put("file_type", f.mime).put("file_size", f.bytes.size).put("extracted_content", String(f.bytes))) else up.put(app.upload(id, org, f)); if (files.size > 1) uploaded = "${files.indexOf(f) + 1}/${files.size}" }
                uploading = ""; uploaded = ""
                val b = JSONObject().put("prompt", text).put("parent_message_uuid", rewound ?: leaf.ifEmpty { ClaudeApp.ROOT }).put("timezone", app.zone()).put("rendering_mode", "messages").put("attachments", att).put("files", up)
                    .put("tools", JSONArray().put(JSONObject().put("type", "web_search_v0").put("name", "web_search")))
                model.ifEmpty { app.model["chat"].orEmpty() }.let { if (it.isNotEmpty()) b.put("model", it) }
                val t = app.thinking(); t.keys().forEach { b.put(it, t.get(it)) }
                working = true; since = System.currentTimeMillis(); doing = L("Thinking…"); problem = ""; halted = false; awake()
                val content = ArrayList<JSONObject>(); val parts = HashMap<Int, StringBuilder>()
                val before = items.filter { it.id != mine.id } + mine.copy(waiting = false); var drawn = 0L
                fun draw(force: Boolean) { val now = System.currentTimeMillis(); if (force || now - drawn > (if (shown && Engine.front.value > 0) 110 else 3_000)) { drawn = now; items = before + synchronized(content) { blocks("live", content, now, true) }; begun = true } }
                // turned away by a busy server before anything came: asked again for a while, without a word
                val asked = System.currentTimeMillis()
                while (true) try {
                app.stream("POST", "/api/organizations/$org/chat_conversations/$id/completion", b, org) { d ->
                    val e = JSONObject(d); val n = e.optInt("index", -1)
                    when (e.str("type")) {
                        "message_start" -> { begun = true; reached = true; rewound = null; stopped = e.optJSONObject("message").str("uuid") }
                        "message_delta" -> if (e.optJSONObject("delta").str("stop_reason") == "refusal") stopped = "!" + stopped
                        "content_block_start" -> { val c = e.optJSONObject("content_block") ?: JSONObject(); synchronized(content) { while (content.size <= n) content += JSONObject(); content[n] = c }
                            doing = when (c.str("type")) { "thinking" -> L("Thinking…"); "tool_use" -> c.str("message").ifBlank { c.str("integration_name").ifBlank { c.str("name") } }; "text" -> L("Writing…"); else -> doing }; draw(true) }
                        "content_block_delta" -> synchronized(content) { content.getOrNull(n) }?.let { c ->
                            val x = e.optJSONObject("delta")
                            when (x.str("type")) {
                                "text_delta" -> synchronized(content) { c.put("text", parts.getOrPut(n) { StringBuilder(c.str("text")) }.append(x.str("text")).toString()) }
                                "thinking_delta" -> synchronized(content) { c.put("thinking", parts.getOrPut(n) { StringBuilder(c.str("thinking")) }.append(x.str("thinking")).toString()) }
                                "thinking_summary_delta" -> x?.optJSONObject("summary").str("summary").let { if (it.isNotBlank()) doing = it }
                                "input_json_delta" -> parts.getOrPut(n) { StringBuilder() }.append(x.str("partial_json"))
                                "tool_use_block_update_delta" -> { if (x.str("message").isNotBlank()) { doing = x.str("message"); synchronized(content) { c.put("message", x.str("message")) } }; listOf("approval_key", "approval_options").forEach { k -> x?.opt(k)?.let { v -> synchronized(content) { c.put(k, v) } } } }
                            }
                            draw(false)
                        }
                        "content_block_stop" -> { synchronized(content) { content.getOrNull(n)?.let { c -> if (c.str("type") == "tool_use") parts[n]?.let { p -> runCatching { c.put("input", JSONObject(p.toString())) } } } }; draw(true) }
                        "error" -> throwLater = e.optJSONObject("error").str("message").ifBlank { L("Did not work") }
                    }
                }
                    break
                } catch (e: ClaudeApp.Failed) {
                    if (begun || e.code !in 500..599 || System.currentTimeMillis() - asked > 18_000) throw e
                    delay(3000)
                }
                draw(true)
                throwLater?.let { throwLater = null; throw ClaudeApp.Failed(0, it) }
                if (fresh && !temp) runCatching { app.ask("POST", "/api/organizations/$org/chat_conversations/$id/title", JSONObject().put("message_content", text).put("recent_titles", JSONArray()), org).str("title").let { if (it.isNotBlank()) title = it } }
                if (!temp) runCatching { app.loadChats() }
                good = true
            } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                // refused from outside: the same message is written into claude.ai's own box
                val refused = e is ClaudeApp.Failed && (e.code in 400..499 && e.code != 401 && e.code != 429 || "new Claude experience" in e.message.orEmpty())
                if (!begun && refused && rewound == null && id.isNotEmpty() && !temp && onPage(text, files)) { good = true; begun = true; problem = ""; moved = false }
                else {
                    fail(e); if (!begun) items = items.map { if (it.id == mine.id) mine.copy(waiting = false, failed = true) else it }
                    // refused: kept for this chat on the phone, also when it is closed by now
                    if (!begun && refused && !temp && id.isNotEmpty()) {
                        val key = "cl|${app.accId}|$kind|" + id
                        if (AiDrafts.text(key).isEmpty() && AiDrafts.files(key).isEmpty()) { AiDrafts.setText(key, text); AiDrafts.setFiles(key, files) }
                        unsent = mine.copy(waiting = false, failed = true)
                    }
                }
            } finally { working = false; doing = ""; if (uploading == mine.id) uploading = "" }
            answer = null
            if (begun) { rewound = null; runCatching { loadChat() } }
            // the history does not always say why it stopped
            if (stopped.startsWith("!") && flagged == null) flag(ClaudeFlag(stopped.drop(1).ifEmpty { mine.id }))
            if (good) ended()
            if (follow?.isActive != true) return@launch
        }
    }
    /** Writes the message and its files into claude.ai's own box and sends it there; the page does the uploading. */
    private suspend fun typeOnPage(path: String, text: String, files: List<ClaudeFile>, way: Int = 0): Boolean {
        fun q(s: String) = JSONObject.quote(s)
        Engine.openPage(app.accId, path)
        delay(2000)
        if (withTimeoutOrNull(30_000) { while (app.page("at(${q(path)})") != "y") delay(500); true } != true) { pageWhy = L("the chat did not open there") + " " + app.page("where()"); return false }
        delay(1200)
        for ((i, f) in files.withIndex()) {
            if (app.page("begin($i,${q(f.name)},${q(f.mime)})") != "y") { pageWhy = L("a file could not be handed over"); return false }
            var at = 0
            while (at < f.bytes.size) {
                val n = minOf(786_432, f.bytes.size - at)
                if (app.page("add($i,'${Base64.encodeToString(f.bytes, at, n, Base64.NO_WRAP)}')") != "y") { pageWhy = L("a file could not be handed over"); return false }
                at += n
            }
        }
        if (app.page("write(${q(text)},${files.size},$way)") != "y") { pageWhy = L("the text could not be written into its box"); return false }
        // files go up first: the button waits for them
        for (i in 0 until if (files.isEmpty()) 12 else 150) {
            delay(1000)
            val pressed = app.page("press($way)") == "y"
            delay(700)
            val left = if (text.isBlank()) "" else app.page("left()")
            // the box may be gone once it is sent
            if (if (text.isBlank()) pressed else left == "y" || pressed && left == "gone") return true
        }
        pageWhy = L("its send button did not take it")
        return false
    }
    /** Sends through claude.ai's own screen and follows the answer by reading the chat. False when it did not go. */
    private suspend fun onPage(text: String, files: List<ClaudeFile>): Boolean {
        try {
            working = true; doing = L("Sending through Claude's page…")
            if (!typeOnPage("/chat/$id", text, files)) {
                // did it go after all? sending it a second time would write it twice
                runCatching { loadChat(true) }.onFailure { if (it is CancellationException) throw it }
                if (items.none { it is ClaudeItem.Said && !it.failed && !it.waiting && it.text == text.trim() && text.isNotBlank() }) {
                    // once more on a page loaded anew, the words pasted in and the button touched as by a finger
                    if (!typeOnPage("/chat/$id", text, files, 1)) return false
                }
            }
            reached = true; doing = L("Thinking…")
            var last = ""; var same = 0
            for (i in 0 until 100) {
                delay(3000)
                runCatching { loadChat(true) }.onFailure { if (it is CancellationException) throw it }
                working = true
                // an answer that stayed as it is through two looks is finished
                val ours = items.indexOfLast { it is ClaudeItem.Said && !it.failed && (text.isBlank() || it.text == text.trim()) }
                val now = items.lastOrNull()?.takeIf { ours >= 0 && it !is ClaudeItem.Said }?.toString().orEmpty()
                same = if (now.isNotEmpty() && now == last) same + 1 else 0; last = now
                if (same >= 2) break
            }
            return true
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { return false }
    }
    @Volatile private var throwLater: String? = null
    /** What a Code message can hold itself: pictures, and text of a modest size. Anything else would arrive as noise, or not at all. */
    private fun carried(f: ClaudeFile) = f.mime.startsWith("image/") || isText(f) && f.bytes.size <= 400_000
    private fun isText(f: ClaudeFile) = f.mime.startsWith("text/") || f.mime in setOf("application/json", "application/xml", "application/javascript") || f.name.substringAfterLast('.').lowercase() in setOf("kt", "java", "go", "py", "js", "ts", "md", "csv", "yml", "yaml", "toml", "sh", "c", "cpp", "h", "rs", "gradle")

    // ---------- Code
    private val events = LinkedHashMap<String, JSONObject>()
    private var seq = 0L
    private var next = ""
    private val live = StringBuilder()
    private var liveKind = ""
    private var liveTask = ""
    @Volatile private var drawnAt = 0L
    private val answered = HashSet<String>()
    private val waiting = LinkedHashMap<String, ClaudeItem.Said>()
    private val caps = "foreground_v1,sable_curlew_v1"

    // ---------- what was written here
    /** Messages sent from this phone. The history does not always give them back: one written while Claude works comes hidden, or not at all. */
    private val mine = LinkedHashMap<String, ClaudeItem.Said>()
    private var mineRead = false
    private fun box() = Engine.appContext().getSharedPreferences("booper_clsent", 0)
    private fun bare() = app.accId + "|" + id.removePrefix("cse_").removePrefix("session_")
    private fun readMine() {
        if (mineRead || id.isEmpty()) return
        mineRead = true
        val a = runCatching { JSONArray(Safe.unlock(box().getString(bare(), "").orEmpty())) }.getOrNull().objects()
        synchronized(mine) { a.forEach { o -> mine.getOrPut(o.str("id")) { ClaudeItem.Said(o.str("id"), o.str("text"), o.optJSONArray("files").strings(), o.optLong("at")) } } }
    }
    private fun keepMine(s: ClaudeItem.Said) {
        val l = synchronized(mine) { mine[s.id] = s.copy(waiting = false, sent = false, failed = false); while (mine.size > 40) mine.remove(mine.keys.first()); mine.values.toList() }
        if (id.isEmpty()) return
        val e = box().edit(); val all = box().all.keys
        // only the sessions of late are worth keeping
        if (all.size > 60 && bare() !in all) e.remove(all.first())
        e.putString(bare(), Safe.lock(JSONArray(l.map { JSONObject().put("id", it.id).put("text", it.text.take(20_000)).put("files", JSONArray(it.files)).put("at", it.at) }).toString())).apply()
    }
    private val worded = HashMap<String, String>()
    /** A slash command is kept as marked-up text: shown as it was typed, and not at all when it only set the model or the effort. */
    private fun commands(t: String): String {
        val name = COMMAND.find(t)?.groupValues?.get(1)?.trim() ?: return t
        if (name.trimStart('/') in setOf("model", "effort", "config", "permissions")) return ""
        val more = ARGS.find(t)?.groupValues?.get(1)?.trim().orEmpty()
        return "/" + name.trimStart('/') + if (more.isEmpty()) "" else " $more"
    }
    /** The words of an event that is a message of the user, null for one that is not to be seen. */
    private fun words(p: JSONObject): String? {
        val c = p.optJSONObject("message")?.opt("content"); val b = (c as? JSONArray).objects()
        if (c !is String && b.none { it.str("type") == "text" || it.str("type") == "image" }) return null
        val raw = worded.getOrPut(p.str("uuid")) {
            val t = if (c is String) c else b.filter { it.str("type") == "text" && !FILE.containsMatchIn(it.str("text")) }.joinToString("\n") { it.str("text") }
            // written while Claude was at work: the harness wraps it up as a notice
            commands((BETWEEN.find(t)?.groupValues?.get(1) ?: t).replace(HIDDEN, "")).trim()
        }
        if ((p.optBoolean("isMeta") || p.optBoolean("isSynthetic") || p.optBoolean("isVisibleInTranscriptOnly"))) return null
        return if (raw.isEmpty() && b.none { it.str("type") == "image" } && p.optJSONArray("file_attachments").objects().isEmpty() && b.none { FILE.containsMatchIn(it.str("text")) }) null else raw
    }
    /** The events with my own messages in their place, also those the history leaves out. */
    private fun whole(l: List<JSONObject>): List<JSONObject> {
        val sent = synchronized(mine) { mine.values.toList() } + synchronized(waiting) { waiting.values.filter { it.sent } }
        if (sent.isEmpty()) return l
        val said = l.filter { it.str("type") == "user" }.mapNotNull { p -> words(p)?.let { Triple(p.str("uuid"), it, p.optLong("_at")) } }.toMutableList()
        val first = l.firstOrNull { it.optLong("_at") > 0 }?.optLong("_at") ?: 0L
        val more = ArrayList<JSONObject>(); val hidden = HashSet<String>()
        for (m in sent.distinctBy { it.id }) {
            val there = said.firstOrNull { it.first == m.id } ?: said.firstOrNull { it.second == m.text.trim() && m.text.isNotBlank() && kotlin.math.abs(it.third - m.at) < 15 * 60_000 }
            if (there != null) { said.remove(there); synchronized(waiting) { waiting.remove(m.id) }; continue }
            val echo = l.firstOrNull { it.str("uuid") == m.id }
            // not picked up yet: it stands at the end until then
            if (echo == null && synchronized(waiting) { m.id in waiting } && l.none { it.str("type") == "result" && it.optLong("_at") > m.at + 2000 }) continue
            synchronized(waiting) { waiting.remove(m.id) }
            if (older && m.at < first) continue
            if (echo != null) hidden += m.id
            synchronized(attached) { attached[m.id] = m.data }
            more += JSONObject().put("type", "user").put("uuid", m.id).put("_at", m.at).put("_n", echo?.optLong("_n") ?: l.lastOrNull { it.optLong("_at") in 1..m.at }?.optLong("_n") ?: 0L)
                .put("file_attachments", JSONArray(m.files.map { JSONObject().put("file_name", it) })).put("message", JSONObject().put("content", m.text))
        }
        return if (more.isEmpty()) l else (l.filter { it.str("uuid") !in hidden } + more).sortedBy { it.optLong("_n") }
    }

    private fun take(e: JSONObject): Boolean {
        val p = e.optJSONObject("payload") ?: e
        val n = e.optLong("sequence_num"); if (n > seq) seq = n
        if (p.str("type") == "stream_event") return writing(p)
        if (p.str("type") == "control_response") p.optJSONObject("response")?.let { r -> replies.remove(r.str("request_id"))?.complete(r) }
        val key = p.str("uuid").ifBlank { e.str("event_id") }.ifBlank { p.str("request_id") }.ifBlank { return false }
        val at = isoTime(e.str("created_at")).takeIf { it > 0 } ?: isoTime(p.str("timestamp"))
        if (at > 0) p.put("_at", at); if (at > newest) newest = at
        p.put("_n", if (n > 0) n else Long.MAX_VALUE)
        TalkShelf.pack(app.accId, p)
        synchronized(events) { events[key] = p }
        if (p.str("type") == "assistant" || p.str("type") == "result") { live.setLength(0); liveKind = "" }
        return true
    }
    /** Words as they are being written. */
    private fun writing(p: JSONObject): Boolean {
        if (p.str("parent_tool_use_id").isNotEmpty()) return false
        val ev = p.optJSONObject("event") ?: return false
        when (ev.str("type")) {
            "message_start" -> { live.setLength(0); liveKind = "" }
            "content_block_start" -> { live.setLength(0); liveKind = ev.optJSONObject("content_block").str("type") }
            "content_block_delta" -> { val d = ev.optJSONObject("delta"); if (d.str("type") == "text_delta" || d.str("text").isNotEmpty()) { liveKind = "text"; live.append(d.str("text")) } else { mute = true; return false } }
            else -> return false
        }
        return System.currentTimeMillis() - drawnAt > (if (shown && Engine.front.value > 0) 110 else 5_000)
    }
    /** What came changes nothing that is shown. */
    @Volatile private var mute = false
    /** Only the words being written have grown: the answer at the end is changed, the rest is not worked out again. False: all has to be drawn. */
    @Synchronized private fun grow(): Boolean {
        val l = items; val at = l.indexOfLast { it.id == "live" }
        if (at < 0 || live.isEmpty() || liveKind != "text") return false
        drawnAt = System.currentTimeMillis()
        items = l.toMutableList().also { it[at] = ClaudeItem.Answer("live", live.toString(), drawnAt, true) }
        return true
    }

    /** The session itself told how full it is. */
    private var roomTold = false
    /** Without that it is read from the newest answer: what went in and what came out of it stand in the conversation. */
    private fun measure() {
        if (roomTold) return
        val l = synchronized(events) { events.values.toList() }.sortedByDescending { it.optLong("_n") }
        l.firstOrNull { it.str("type") == "assistant" && it.str("parent_tool_use_id").isEmpty() && it.optJSONObject("message")?.optJSONObject("usage") != null }?.optJSONObject("message")?.optJSONObject("usage")?.let { u ->
            val n = listOf("input_tokens", "cache_read_input_tokens", "cache_creation_input_tokens", "output_tokens").sumOf { u.optLong(it) }
            if (n > 0) used = n
        }
        l.firstNotNullOfOrNull { e -> e.optJSONObject("modelUsage")?.let { m -> m.keys().asSequence().maxOfOrNull { m.optJSONObject(it)?.optLong("contextWindow") ?: 0L } }?.takeIf { it > 0 } }?.let { fits(it) }
    }

    private suspend fun page(cursor: String, limit: Int = 100): Boolean {
        val r = app.ask("GET", "/v1/code/sessions/${cse()}/events?limit=$limit&sort_order=desc" + (if (cursor.isEmpty()) "" else "&cursor=" + java.net.URLEncoder.encode(cursor, "UTF-8")), org = org, caps = caps)
        val l = r.optJSONArray("data").objects()
        l.forEach { take(it) }; if (cursor.isEmpty()) measure(); next = r.str("next_cursor"); older = next.isNotEmpty(); return l.isNotEmpty()
    }
    private fun cse() = if (id.startsWith("session_")) "cse_" + id.removePrefix("session_") else id

    private suspend fun about() {
        val r = app.ask("GET", "/v1/code/sessions/${cse()}", org = org, caps = "foreground_v1"); val s = r.optJSONObject("session") ?: r
        title = s.str("title"); val c = s.optJSONObject("config")
        if (c.str("model").isNotEmpty() && model.isEmpty()) model = c.str("model")
        if (effort.isEmpty()) effort = c.str("effort_level"); if (permission.isEmpty()) permission = c.str("permission_mode")
        repo = c?.optJSONArray("sources").objects().firstOrNull().str("url").trimEnd('/').removeSuffix(".git").split('/').takeLast(2).joinToString("/")
        val x = s.optJSONObject("external_metadata")
        x?.optJSONObject("context_usage")?.let { used = it.optLong("used_tokens"); fits(it.optLong("max_tokens")); roomTold = room > 0 }
        askFull()
        x?.optJSONObject("usage")?.let { tokensIn = it.optLong("input_tokens") + it.optLong("cache_read_tokens") + it.optLong("cache_write_tokens"); tokensOut = it.optLong("output_tokens"); if (spentFrom >= 0) spent = (tokensOut - spentFrom).coerceAtLeast(0) }
        branch = x?.optJSONObject("current_branches")?.let { b -> b.keys().asSequence().map { b.str(it) }.firstOrNull { it.isNotEmpty() } } ?: c?.optJSONArray("outcomes").objects().firstOrNull()?.optJSONObject("git_info")?.optJSONArray("branches").strings().firstOrNull().orEmpty()
        val list = x?.opt("task_list").let { (it as? JSONObject)?.optJSONArray("items") ?: it as? JSONArray }.objects().map { ClaudeTodo(it.str("content"), it.str("status").lowercase()) }
        if (list.isNotEmpty()) todos = list
        liveTask = x.str("task_summary").takeIf { !it.startsWith("{") }.orEmpty()
        lastEvent = isoTime(s.str("last_event_at").ifBlank { s.str("updated_at") })
        serverSays = s.str("status_bucket").lowercase().ifBlank { null }
    }
    private var serverSays: String? = null

    private suspend fun followCode() {
        // after a break only the newest page is read again; what is known stays
        val told = runCatching { about() }.onFailure { if (it is CancellationException || it is ClaudeApp.Failed && it.code == 404) throw it }.isSuccess
        // nothing has happened since the last visit, or since the line broke off: nothing is read again
        if (told && seq > 0 && lastEvent > 0 && (lastEvent <= newest + 1_500 || lastEvent == readFor) && (read || old.isNotEmpty())) { read = true; old = emptyMap() }
        else { catchUp(); if (told) readFor = lastEvent; readAt = System.currentTimeMillis() }
        draw(); loading = false; problem = ""; fine = true; asked = System.currentTimeMillis()
        scope.launch { runCatching { keepCode() } }
        // the stream alone falls behind now and then (it can stall without ending): the session is asked when its last event was,
        // which is little to read; the events themselves, with all pictures in them, only when some are missing here.
        // words held back by the drawing limit are drawn a moment later
        val watch = scope.launch {
            launch { while (isActive) {
                val near = shown && Engine.front.value > 0; delay(if (near) 1_000 else 10_000)
                val sent = synchronized(waiting) { waiting.isNotEmpty() }; val busy = working || sent
                if (!near && !busy) continue
                val now = System.currentTimeMillis(); val live = now - heardAt < 20_000
                if (now - asked < (if (!near) 60_000 else if (live) 30_000 else if (sent) 4_000 else if (working) 12_000 else 30_000)) continue
                asked = now
                runCatching {
                    if (!near) Engine.wakeWeb(30_000)
                    about()
                    if (!live && (lastEvent > newest + 1_500 && lastEvent != readFor || busy && now - readAt > 60_000)) { readFor = lastEvent; readAt = now; catchUp() }
                    draw(); problem = ""; fine = true
                }.onFailure { if (it is CancellationException) throw it }
            } }
            while (isActive) {
                // out of sight nobody sees the words come: they are drawn now and then only
                delay(if (shown && Engine.front.value > 0) 250 else 5_000)
                if (late) { late = false; if (!grow()) draw() }
            }
        }
        val began = System.currentTimeMillis()
        try {
            try {
                app.stream("GET", "/v1/code/sessions/${cse()}/events/stream?from_sequence_num=$seq", null, org, caps) { d ->
                    heardAt = System.currentTimeMillis()
                    val e = JSONObject(d); val p = e.optJSONObject("payload") ?: e; mute = false
                    if (take(e)) { if (p.str("type") != "stream_event" || !grow()) draw() } else if (!mute) late = true
                }
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { if (app.lasting(e)) throw e }
            // a line that ends at once is not opened again every second; meanwhile the watch above goes on
            brief = if (System.currentTimeMillis() - began < 20_000) minOf(brief + 1, 6) else 0
            if (!Net.on) { Net.until(); brief = 0 }
            delay(if (brief == 0) 800L else minOf(1_000L shl brief, 60_000L))
        } finally { watch.cancel() }
    }
    /** When something last came over the stream, when the session was last asked, and how often in a row its stream ended at once. */
    @Volatile private var heardAt = 0L
    @Volatile private var asked = 0L
    private var brief = 0
    /** The time of the session's last event as it says itself, that of the newest one here, and what was last read for it. */
    private var lastEvent = 0L; @Volatile private var newest = 0L; private var readFor = 0L; private var readAt = 0L
    private var read = false
    /** Of the events asked for none was known: there may be more in between. */
    private var gap = false
    /** Brings what is missing here. Events carry whole pictures, so what is known already is not read again. */
    private suspend fun catchUp() {
        if (read || old.isNotEmpty()) {
            // what was known before this look: the first few, just taken in, say nothing about what lies below them
            val had = synchronized(events) { events.keys.toHashSet() }
            latest(4, had); if (gap) latest(12, had); if (gap) latest(40, had)
            // it reaches down to what is known: nothing is missing in between
            if (!gap) { old = emptyMap(); read = true; return }
            // more than that is new: what was known goes too where the newest page does not reach down to it
            if (read) old = synchronized(events) { HashMap(events) }
        }
        page("")
        // more may have happened than one page holds: what is from the last visit and not on it would leave a hole
        if (old.isNotEmpty()) { synchronized(events) { events.entries.removeAll { old[it.key] === it.value } }; old = emptyMap() }
        read = true
    }

    @Volatile private var late = false
    /** Events that have not arrived over the stream; true when there were any. */
    private suspend fun latest(limit: Int, had: Set<String>): Boolean {
        val r = app.ask("GET", "/v1/code/sessions/${cse()}/events?limit=$limit&sort_order=desc", org = org, caps = caps)
        var news = false; var met = 0; var known = 0
        r.optJSONArray("data").objects().asReversed().forEach { e ->
            val p = e.optJSONObject("payload") ?: e
            val key = p.str("uuid").ifBlank { e.str("event_id") }.ifBlank { p.str("request_id") }
            e.optLong("sequence_num").let { if (it > seq) seq = it }
            if (key.isNotEmpty() && p.str("type") != "stream_event") { met++; if (key in had) known++ }
            // only what is not known: an old answer read again would wipe the words being written now
            if (key.isNotEmpty() && p.str("type") != "stream_event" && synchronized(events) { key !in events }) news = take(e) || news
        }
        gap = met > 0 && known == 0
        if (news) measure()
        return news
    }

    fun more() { if (!older || loading) return; loading = true; act { try { if (kind == "code") { val from = next; try { page(from) } catch (e: ClaudeApp.Failed) { if (from.isEmpty() || e.code !in 400..499) throw e; page("") }; draw() } else if (kind == "duet") timeline(next) } finally { loading = false } } }

    /** Read once per step: the list is redrawn often, and a picture is long to decode. */
    private val pictures = HashMap<String, List<ClaudeFile>>()
    @Synchronized private fun seen(id: String, result: JSONObject?): List<ClaudeFile> {
        if (result == null) return emptyList()
        return pictures.getOrPut(id) {
            (result.opt("content") as? JSONArray).objects().filter { it.str("type") == "image" }.mapIndexedNotNull { n, x ->
                val from = x.optJSONObject("source") ?: return@mapIndexedNotNull null
                val data = TalkShelf.picture(app.accId, from); if (data.isEmpty()) return@mapIndexedNotNull null
                val mime = from.str("media_type").ifBlank { "image/png" }
                runCatching { ClaudeFile(L("Photo") + " ${n + 1}." + mime.substringAfter('/'), mime, android.util.Base64.decode(data, android.util.Base64.DEFAULT)) }.getOrNull()
            }
        }
    }

    private fun said(c: Any?): String = when (c) {
        is String -> c
        is JSONArray -> c.objects().joinToString("\n") { if (it.str("type") == "text") it.str("text") else if (it.str("title").isNotEmpty()) it.str("title") + " " + it.str("url") else if (it.str("type") == "image") L("Photo") else "" }.trim()
        else -> ""
    }

    @Synchronized private fun draw() {
        drawnAt = System.currentTimeMillis(); readMine()
        val list = cut(whole(synchronized(events) { events.values.toList() }.sortedBy { it.optLong("_n") }))
        val out = ArrayList<ClaudeItem>(); val steps = LinkedHashMap<String, ClaudeStep>(); var group = ""
        fun flush() { if (steps.isNotEmpty()) { out += ClaudeItem.Work(group, steps.values.toList()); steps.clear() } }
        val results = HashMap<String, JSONObject>()
        list.forEach { p -> if (p.str("type") == "user") p.optJSONObject("message")?.optJSONArray("content").objects().forEach { if (it.str("type") == "tool_result") results[it.str("tool_use_id")] = it } }
        val closed = HashSet<String>(synchronized(answered) { answered.toSet() })
        list.forEach { p -> when (p.str("type")) { "control_response" -> closed += p.optJSONObject("response").str("request_id"); "control_cancel_request" -> closed += p.str("request_id") } }
        var on = false; var from = 0L; var todo: List<ClaudeTodo>? = null
        var stop: ClaudeFlag? = null
        list.forEach { p ->
            val at = p.optLong("_at"); val uuid = p.str("uuid")
            if (p.str("parent_tool_use_id").isNotEmpty() && p.str("type") != "control_request") return@forEach
            when (p.str("type")) {
                "user" -> {
                    val t = words(p) ?: return@forEach
                    val b = (p.optJSONObject("message")?.opt("content") as? JSONArray).objects()
                    val here = synchronized(attached) { attached.getOrPut(uuid) { attachments(b) } }
                    val files = ((p.optJSONArray("file_attachments").objects() + p.optJSONArray("staged_files").objects()).map { it.str("file_name").ifBlank { it.str("filename") } }.filter { it.isNotEmpty() } + here.map { it.name }).distinct()
                    if (t.isEmpty() && files.isEmpty()) return@forEach
                    flush(); if (!on) from = at; on = true
                    stop = null
                    out += if (t.startsWith("[Request interrupted")) ClaudeItem.Note(uuid, L("Stopped")).also { on = false } else ClaudeItem.Said(uuid, t, files, at, data = here)
                }
                "assistant" -> {
                    if (!on) { on = true; from = at }
                    if (p.optJSONObject("message").str("stop_reason") == "refusal" && stop?.ask.isNullOrEmpty()) stop = ClaudeFlag(uuid, stop?.to.orEmpty())
                    val c = p.optJSONObject("message")?.opt("content")
                    val b = if (c is String) listOf(JSONObject().put("type", "text").put("text", c)) else (c as? JSONArray).objects()
                    b.forEachIndexed { n, x -> when (x.str("type")) {
                        "text" -> if (x.str("text").isNotBlank()) { flush(); out += if (p.optBoolean("isApiErrorMessage")) ClaudeItem.Note("$uuid$n", x.str("text"), true) else ClaudeItem.Answer("$uuid$n", x.str("text").trim(), at) }
                        "thinking" -> if (x.str("thinking").isNotBlank()) { flush(); out += ClaudeItem.Thought("$uuid$n", x.str("thinking").trim()) }
                        "tool_use" -> {
                            val i = x.optJSONObject("input") ?: JSONObject(); val name = x.str("name")
                            if (name == "TodoWrite") todo = i.optJSONArray("todos").objects().map { ClaudeTodo(it.str("content"), it.str("status")) }
                            if (steps.isEmpty()) group = "$uuid$n"
                            val r = results[x.str("id")]; val s = made.getOrPut(x.str("id")) { claudeStep(x.str("id"), name.substringAfterLast("__"), i) }
                            steps[s.id] = if (r == null) s else s.copy(done = true, failed = r.optBoolean("is_error"), output = said(r.opt("content")).take(8000))
                            claudeDoc(s.id, name, i)?.let { d -> flush(); out += d }
                            seen(s.id, r).takeIf { it.isNotEmpty() }?.let { flush(); out += ClaudeItem.Seen("${s.id}-seen", it) }
                            if (r != null) claudeGiven(s.id, name, said(r.opt("content"))).takeIf { it.isNotEmpty() }?.let { flush(); out += it }
                        }
                    } }
                }
                "result" -> {
                    flush(); on = false
                    if (p.optBoolean("is_error") || p.str("subtype").startsWith("error")) {
                        val why = p.str("result").ifBlank { p.optJSONArray("errors").strings().joinToString("\n") }.ifBlank { L("Did not work") }
                        (out.lastOrNull() as? ClaudeItem.Answer)?.let { if (it.text == why.trim()) out.removeAt(out.lastIndex) }
                        out += ClaudeItem.Note(uuid, localTimes(why), true)
                    }
                }
                "system" -> when (p.str("subtype")) {
                    "compact_boundary" -> { p.optJSONObject("compact_metadata")?.let { if (it.str("trigger") == "auto") it.optLong("pre_tokens").let { n -> if (n != sumAt) { sumAt = n; summarizedAt(n) } } }; flush(); out += ClaudeItem.Note(uuid, L("Earlier messages were summarized")) }
                    "status" -> liveStatus = p.str("status")
                    "model_refusal_no_fallback" -> if (stop?.ask.isNullOrEmpty()) stop = ClaudeFlag(uuid)
                    // the session went on with another model by itself: only said
                    "model_refusal_fallback" -> { stop = null; flush(); out += ClaudeItem.Note(uuid, L("The safety filters stopped this; it went on with %s").format(p.str("fallback_model"))) }
                    "init" -> { if (p.str("model").isNotEmpty() && model.isEmpty()) model = p.str("model"); p.optJSONArray("slash_commands").strings().map { it.trimStart('/') }.let { if (it.isNotEmpty() && it != slashes) slashes = it } }
                }
                "control_request" -> {
                    val r = p.optJSONObject("request") ?: return@forEach; val rid = p.str("request_id")
                    if (r.str("subtype") == "request_user_dialog" && r.str("dialog_kind") == "refusal_fallback_prompt" && rid !in closed) stop = ClaudeFlag(rid, r.optJSONObject("payload").str("fallbackModel"), rid)
                    if (r.str("subtype") != "can_use_tool" || rid in closed || r.str("tool_use_id") in results) return@forEach
                    flush(); val i = r.optJSONObject("input") ?: JSONObject()
                    out += if (r.str("tool_name") == "AskUserQuestion") ClaudeItem.Choose(rid, i.optJSONArray("questions").objects().map { q -> ClaudeQuestion(q.str("question"), q.str("header"), q.optJSONArray("options").objects().map { ClaudeOption(it.str("label"), it.str("label"), it.str("description")) }, q.optBoolean("multiSelect")) }, r)
                    else { val s = claudeStep(rid, r.str("tool_name").substringAfterLast("__"), i)
                        ClaudeItem.Ask(rid, r.str("display_name").ifBlank { s.tool }, r.str("title").ifBlank { r.str("description") }.ifBlank { s.title }, if (r.str("tool_name") == "ExitPlanMode") i.str("plan") else s.input.ifBlank { s.diff.joinToString("\n") }, r) }
                }
            }
        }
        val now = steps.values.lastOrNull { !it.done }
        flush()
        if (live.isNotEmpty() && liveKind == "text") { out += ClaudeItem.Answer("live", live.toString(), System.currentTimeMillis(), true); on = true }
        out += synchronized(waiting) { waiting.values.toList() }
        val asks = out.any { it is ClaudeItem.Ask || it is ClaudeItem.Choose }
        // the events say it first; the server knows better when a run was cut off
        val quiet = System.currentTimeMillis() - (list.lastOrNull()?.optLong("_at") ?: 0L) > 40_000
        val was = working
        working = !asks && (if (quiet && serverSays != null) serverSays == "working" else on)
        since = from.takeIf { it > 0 } ?: since
        doing = if (!working) "" else when { live.isNotEmpty() -> L("Writing…"); now != null -> now.tool + "  " + now.title; liveStatus == "compacting" -> L("Summarizing earlier messages…"); liveTask.isNotBlank() -> liveTask; else -> L("Thinking…") }
        todo?.let { todos = it }
        running = atWork(list, results, working)
        items = out
        flag(stop)
        if (working) { if (!was) halted = false; awake() } else if (was) scope.launch { delay(2500); if (!working) ended() }
    }
    private var liveStatus = ""

    /** Agents still waited for, and what was sent to the background and has not reported back. */
    private fun atWork(list: List<JSONObject>, results: Map<String, JSONObject>, working: Boolean): List<ClaudeRunning> {
        val at = LinkedHashMap<String, ClaudeRunning>()
        val byTask = HashMap<String, String>()
        // when each was last heard of
        val heard = HashMap<String, Long>()
        // what a call was said to be for: better to read than the command itself
        val named = HashMap<String, Pair<String, String>>()
        fun step(of: String, doing: String) { if (doing.isNotBlank()) at[of]?.let { at[of] = it.copy(doing = doing, steps = if (it.steps.lastOrNull() == doing) it.steps else (it.steps + doing).takeLast(30)) } }
        list.forEach { p ->
            val parent = p.str("parent_tool_use_id")
            when (p.str("type")) {
                "assistant" -> (p.optJSONObject("message")?.opt("content") as? JSONArray).objects().filter { it.str("type") == "tool_use" }.forEach { x ->
                    val i = x.optJSONObject("input") ?: JSONObject(); val name = x.str("name"); val id = x.str("id")
                    named[id] = i.str("description").ifBlank { plainCommand(i.str("command")) } to i.str("subagent_type")
                    if (parent.isNotEmpty()) heard[parent] = p.optLong("_at")
                    if (name in setOf("TaskStop", "KillShell", "KillBash")) i.str("task_id").ifBlank { i.str("shell_id") }.let { t -> at.remove(byTask[t] ?: t) }
                    if (parent.isNotEmpty()) step(parent, claudeStep(id, name.substringAfterLast("__"), i).let { it.tool + "  " + it.title })
                    // one that is waited for runs exactly as long as its answer is missing
                    else if ((name == "Task" || name == "Agent") && working && results[id] == null)
                        at[id] = ClaudeRunning(id, true, i.str("description").ifBlank { i.str("prompt").take(100) }, "", p.optLong("_at"), i.str("subagent_type"))
                }
                "system" -> {
                    val task = p.str("task_id"); if (task.isEmpty()) return@forEach
                    val of = p.str("tool_use_id").ifBlank { byTask[task] ?: task }; heard[of] = p.optLong("_at")
                    when (p.str("subtype")) {
                        "task_started" -> { byTask[task] = of; val had = at[of]; val call = named[of]
                            at[of] = ClaudeRunning(of, p.str("task_type").contains("agent") || had?.agent == true, call?.first.orEmpty().ifBlank { plainCommand(p.str("description")) }, had?.doing.orEmpty(), had?.since?.takeIf { it > 0 } ?: p.optLong("_at"), call?.second.orEmpty(), had?.steps.orEmpty()) }
                        "task_progress" -> step(of, listOf(p.str("last_tool_name"), p.str("description")).filter { it.isNotBlank() }.joinToString("  "))
                        "task_updated" -> if (p.optJSONObject("patch").str("status") in setOf("completed", "failed", "killed", "stopped")) at.remove(of)
                        "task_notification" -> at.remove(of)
                    }
                }
            }
        }
        // the end of one is not always told, for example when the session's machine was put away: without a sign for long it is taken as over
        val now = System.currentTimeMillis(); val long = if (working) 2 * 3600_000L else 30 * 60_000L
        return at.values.filter { r -> maxOf(r.since, heard[r.id] ?: 0L).let { it <= 0 || now - it < long } }
    }
    /** A call never changes: what it is about is worked out once, not with every word that comes. */
    private val made = HashMap<String, ClaudeStep>()
    /** Files sent from this phone, to show them again when the history only names them. */
    private val local = HashMap<String, ClaudeFile>()
    private val attached = HashMap<String, List<ClaudeFile>>()
    private fun attachments(b: List<JSONObject>): List<ClaudeFile> {
        var n = 0
        return b.mapNotNull { x ->
            when (x.str("type")) {
                "image" -> x.optJSONObject("source")?.let { s -> runCatching { ClaudeFile(L("Photo") + " ${++n}." + s.str("media_type").substringAfter('/'), s.str("media_type"), android.util.Base64.decode(TalkShelf.picture(app.accId, s), android.util.Base64.DEFAULT)) }.getOrNull() }?.takeIf { it.bytes.isNotEmpty() }
                "text" -> FILE.find(x.str("text"))?.let { m -> ClaudeFile(m.groupValues[1], "text/plain", x.str("text").substring(m.range.last + 1).toByteArray()) }
                else -> null
            }
        }
    }

    private suspend fun post(vararg p: JSONObject) {
        app.ask("POST", "/v1/code/sessions/${cse()}/events", JSONObject().put("session_id", cse()).put("events", JSONArray(p.map { JSONObject().put("payload", it) })), org)
    }
    private suspend fun control(sub: String, more: JSONObject.() -> Unit = {}) =
        UUID.randomUUID().toString().also { post(JSONObject().put("type", "control_request").put("request_id", it).put("uuid", UUID.randomUUID().toString()).put("request", JSONObject().put("subtype", sub).apply(more))) }

    fun useModel(m: String) { model = m; app.pick(surface, m); if (kind == "code" && id.isNotEmpty()) act { control("set_model") { put("model", m) } } }
    fun useEffort(e: String) { effort = e; app.pickEffort(surface, e); if (kind == "code" && id.isNotEmpty()) act { control("apply_flag_settings") { put("settings", JSONObject().put("effortLevel", e.ifEmpty { JSONObject.NULL })) } } }
    fun usePermission(m: String) { permission = m; app.pickPermission(m); if (kind == "code" && id.isNotEmpty()) act { control("set_permission_mode") { put("mode", m) } } }

    fun allow(a: ClaudeItem.Ask, yes: Boolean, always: Boolean = false, why: String = "") = if (kind == "chat") {
        synchronized(answered) { answered += a.id }; items = items.filter { it.id != a.id }
        act { app.ask("POST", "/api/organizations/$org/chat_conversations/$id/tool_approval", JSONObject().put("tool_use_id", a.id).put("is_approved", yes).apply { a.raw.str("approval_key").let { if (it.isNotEmpty()) put("approval_key", it) } }, org) }
    } else reply(a.id, a.raw, JSONObject().put("behavior", if (yes) "allow" else "deny").apply {
        if (yes) { put("updatedInput", a.raw.optJSONObject("input") ?: JSONObject()); if (always) a.raw.optJSONArray("permission_suggestions")?.let { put("updatedPermissions", it) } } else put("message", why.ifBlank { "The user does not want to proceed with this tool use." })
    })
    fun choose(c: ClaudeItem.Choose, answers: Map<String, String>) = reply(c.id, c.raw, JSONObject().put("behavior", "allow").put("updatedInput", JSONObject((c.raw.optJSONObject("input") ?: JSONObject()).toString()).put("answers", JSONObject(answers))))
    private fun reply(rid: String, raw: JSONObject, r: JSONObject) {
        synchronized(answered) { answered += rid }; draw()
        act {
            try { post(JSONObject().put("type", "control_response").put("uuid", UUID.randomUUID().toString()).put("session_id", cse()).put("response", JSONObject().put("subtype", "success").put("request_id", rid).put("response", r.put("toolUseID", raw.str("tool_use_id"))))) }
            // not taken: the question comes back, so that nobody believes it was answered
            catch (e: Throwable) { synchronized(answered) { answered -= rid }; draw(); throw e }
        }
    }

    fun stop() {
        halted = true
        if (kind == "chat") { val a = answer; val said = (items.lastOrNull() as? ClaudeItem.Said)?.takeIf { it.waiting }
            act { if (id.isNotEmpty()) runCatching { app.ask("POST", "/api/organizations/$org/chat_conversations/$id/stop_response", JSONObject(), org) }; delay(600); a?.cancel(); working = false; doing = "" ; runCatching { loadChat() }
                // not on the server yet: it stays here, to be sent again
                if (said != null && items.none { it is ClaudeItem.Said && it.text == said.text.trim() }) items = items + said.copy(waiting = false, failed = true) } }
        else if (kind == "code") act { control("interrupt") }
    }

    /** False when it cannot go out now, so that the text stays where it was typed. */
    fun send(text: String, files: List<ClaudeFile> = emptyList(), env: String = "", at: ClaudeRepo? = null, onBranch: String = "", over: Boolean = false): Boolean {
        problem = ""; AiLive.poke()
        when (kind) {
            "chat" -> { if (cutting?.isActive == true) return false
                if (answer?.isActive == true) { if (!over) return false; cutIn(text, files) }
                else { if (id in app.away) app.putAway(id, false); sendChat(text, files) } }
            "duet" -> sendDuet(text, files)
            else -> if (id.isEmpty()) {
                if (loading) return false
                loading = true
                items = listOf(ClaudeItem.Said("me", text, files.map { it.name }, System.currentTimeMillis(), true, data = files))
                val first = ClaudeItem.Said("me-" + UUID.randomUUID(), text, files.map { it.name }, System.currentTimeMillis(), data = files)
                goingId = "me"
                going = act { try { id = app.newSession(text.ifBlank { files.joinToString(", ") { it.name } }, files.filter { carried(it) }, env, at, onBranch); org = app.org; if (!files.all { carried(it) }) post(withFiles("", files.filter { !carried(it) })); keepMine(first); ClaudeWatch.poke(); open(); runCatching { app.loadSessions() } } catch (e: Throwable) { items = items.map { if (it is ClaudeItem.Said) it.copy(waiting = false, failed = true) else it }; throw e } finally { loading = false } }
            } else {
                val big = files.filter { !carried(it) }
                spentFrom = tokensOut; spent = 0
                val e = app.userEvent(text.ifBlank { big.joinToString(", ") { it.name } }, files - big.toSet(), cse()); val u = e.str("uuid")
                val said = ClaudeItem.Said(u, text, files.map { it.name }, System.currentTimeMillis(), true, data = files)
                synchronized(waiting) { waiting[u] = said }
                // on the screen with the tap, whatever the conversation is busy with
                items = items + said
                goingId = u
                going = act { try {
                    if (big.isNotEmpty()) { uploading = u; try { attach(e, big) } finally { uploading = ""; uploaded = "" } }
                    val me = ClaudeRow(cse(), "code", title.ifBlank { L("New session") }, "", System.currentTimeMillis(), "", false, model, org)
                    if (app.isShelved(id)) app.wakeSession(me)
                    // refused: an archived session nobody here knew of takes it once it is back
                    try { post(e) } catch (x: ClaudeApp.Failed) { if (x.code !in 400..499 || x.code == 401 || x.code == 429 || !app.wakeSession(me)) throw x; post(e) }
                    keepMine(said); ClaudeWatch.poke()
                    synchronized(waiting) { waiting[u]?.let { waiting[u] = it.copy(sent = true) } }; draw()
                    delay(2000); runCatching { about() }; draw()
                } catch (x: Throwable) { synchronized(waiting) { waiting[u]?.let { waiting[u] = it.copy(waiting = false, failed = true) } }; draw(); throw x } }
            }
        }
        return true
    }
    /** Uploads what a message cannot hold itself and names it in the message [e]. */
    private suspend fun attach(e: JSONObject, big: List<ClaudeFile>) = big.forEach { f ->
        val (kind, what) = app.sessionFile(cse(), org, f)
        e.put(kind, (e.optJSONArray(kind) ?: JSONArray()).put(what))
        if (big.size > 1) uploaded = "${big.indexOf(f) + 1}/${big.size}"
    }
    private suspend fun withFiles(text: String, big: List<ClaudeFile>) = app.userEvent(text.ifBlank { big.joinToString(", ") { it.name } }, emptyList(), cse()).also { attach(it, big) }
    /** A reply from outside the screen (the notification): the conversation is read first, true when Claude's server took it. */
    suspend fun reply(text: String): Boolean = runCatching {
        app.start(); if (org.isEmpty()) org = app.org
        // a chat that was not read yet would take the message as the start of a new branch
        if (kind == "chat" && items.isEmpty()) { loadChat(); loading = false }
        val before = items.map { it.id }.toSet()
        if (!send(text, over = true)) return@runCatching false
        kotlinx.coroutines.withTimeoutOrNull(25_000L) {
            while (true) {
                val mine = items.lastOrNull { it is ClaudeItem.Said && it.id !in before } as? ClaudeItem.Said
                if (mine != null && mine.failed) return@withTimeoutOrNull false
                if (mine != null && (mine.sent || !mine.waiting)) return@withTimeoutOrNull true
                delay(300)
            }
            @Suppress("UNREACHABLE_CODE") false
        } ?: false
    }.getOrDefault(false)
    fun retry(s: ClaudeItem.Said) { synchronized(waiting) { waiting.remove(s.id) }; items = items.filter { it.id != s.id }; send(s.text, s.data) }

    // ---------- Duet and projects
    private val posts = LinkedHashMap<String, JSONObject>()
    /** A task of Duet is written "conversation#task". */
    private val roomId get() = id.substringBefore('#')
    private val task get() = id.substringAfter('#', "")
    /** Code sessions the shown task works in. */
    var workers by mutableStateOf<List<DuetWorker>>(emptyList())
        private set
    private suspend fun timeline(cursor: String = "") {
        var got: JSONObject? = null; var err: Throwable? = null
        val path = "/v1/code/channels/$roomId/" + if (task.isEmpty()) "timeline?limit=50" else "threads/$task?limit=50&newest_first=true"
        for (o in app.orgsFor(org)) try { got = app.room("GET", path + (if (cursor.isEmpty()) "" else "&cursor=" + java.net.URLEncoder.encode(cursor, "UTF-8")), org = o); org = o; break }
            catch (e: ClaudeApp.Failed) { err = e; if (e.code !in 400..404) throw e }
        val r = got ?: throw (err ?: ClaudeApp.Failed(0, L("No answer")))
        if (task.isEmpty()) r.optJSONObject("channel").str("name").let { if (it.isNotBlank()) title = it }
        val room = Duet.of(app, roomId, org)
        // the task's first message is not always among its replies
        val root = if (task.isEmpty()) null else room.root(task)
        synchronized(posts) { root?.let { posts.putIfAbsent(task, it) }; r.optJSONArray("data").objects().forEach { posts[it.str("id")] = it } }
        if (cursor.isNotEmpty() || next.isEmpty()) next = r.str("next_cursor"); older = next.isNotEmpty()
        showPosts(room); keepPosts()
        // tasks a notice only names by their number
        if (task.isEmpty()) scope.launch { runCatching { val l = synchronized(posts) { posts.values.mapNotNull { m -> duetNotice(m)?.str("thread_root_id")?.takeIf { it.isNotEmpty() } } }.distinct(); if (room.meet(l.takeLast(12))) showPosts(room, false) } }
    }
    private fun keepPosts() {
        if (id.isEmpty()) return
        val l = synchronized(posts) { posts.values.sortedByDescending { isoTime(it.str("created_at")) } }.take(120); val name = title
        scope.launch { runCatching { TalkShelf.keep(app.accId, "duet|$id", JSONObject().put("title", name).put("org", org).put("posts", JSONArray(l)).toString()) } }
    }
    private fun showPosts(room: Duet, fresh: Boolean = true) {
        val l = synchronized(posts) { posts.values.sortedBy { isoTime(it.str("created_at")) } }
        if (task.isNotEmpty()) l.firstOrNull { it.str("id") == task }?.let { title = duetTask(it).title; workers = duetWorkers(it) }
        val busy = l.flatMap { it.optJSONArray("bound_sessions").objects() }.lastOrNull { it.str("status_bucket").equals("working", true) || it.str("status").contains("running", true) }
        working = busy != null; doing = busy?.let { it.str("current_step").ifBlank { it.str("title") } }.orEmpty().ifBlank { if (working) L("Working…") else "" }
        // the same task is not shown twice in a row
        var cardFor = ""
        items = l.flatMap { m ->
            val t = m.str("body").trim(); val at = isoTime(m.str("created_at")); val mid = m.str("id")
            val given = m.optJSONArray("attachments").objects().filter { it.str("filename").isNotEmpty() }
            val person = m.str("author_account_id").isNotEmpty() && m.str("author_agent_id").isEmpty() && m.str("author_session_id").isEmpty()
            val out = ArrayList<ClaudeItem>()
            // what the server itself put in between is written for apps, not for people
            val told = if (person) null else duetNotice(m)
            if (told != null) {
                val to = told.str("thread_root_id")
                if (to.isNotEmpty()) { if (task.isEmpty() && !told.optBoolean("retracted") && to != cardFor) { cardFor = to; out += ClaudeItem.Task("$mid-task", room.task(to)) } }
                else duetNoticeText(told).let { if (it.isNotEmpty()) out += ClaudeItem.Note(mid, it, told.str("kind") == "error" && !told.optBoolean("resolved")) }
            }
            else if (person) { if (t.isNotEmpty() || given.isNotEmpty()) { val pics = given.filter { isPicture(it.str("filename")) && it.str("file_id").isNotEmpty() }
                out += ClaudeItem.Said(mid, t, (given - pics.toSet()).map { it.str("filename") }, at)
                pics.forEach { out += ClaudeItem.Sent("$mid-" + it.str("file_id"), it.str("filename"), "/v1/code/channels/$roomId/attachments/${it.str("file_id")}/content") } } }
            else {
                if (t.isNotEmpty()) out += ClaudeItem.Answer(mid, t, at)
                given.forEach { f -> f.str("file_id").let { if (it.isNotEmpty()) out += ClaudeItem.Sent("$mid-$it", f.str("filename"), "/v1/code/channels/$roomId/attachments/$it/content") } }
            }
            m.optJSONArray("attached_outputs").objects().map(::duetThing).forEach { x -> if (x.href.isNotEmpty()) out += ClaudeItem.Page("$mid-${x.id}", x.href) else if (x.id.isNotEmpty()) out += ClaudeItem.Sent("$mid-${x.id}", x.name, "/v1/code/channels/$roomId/attached_outputs/${x.id}") }
            val asked = duetAsk(m)
            if (asked != null) out += ClaudeItem.Decide("$mid-ask", asked) else if (t.isEmpty() && !person && told == null) duetCard(m).let { if (it.isNotEmpty()) out += ClaudeItem.Answer("$mid-card", it, at) }
            duetReactions(m).let { if (it.isNotEmpty()) out += ClaudeItem.React("$mid-r", mid, it) }
            if (task.isEmpty() && told == null && isDuetTask(m)) { cardFor = mid; room.know(m); val x = duetTask(m)
                // without a name of its own its title is the message right above: that is not written twice
                val named = m.str("display_name").isNotBlank() || x.workers.any { it.title.isNotBlank() } || t.isEmpty()
                if (named) out += ClaudeItem.Task("$mid-task", x)
                else if (x.replies > 0 || x.workers.isNotEmpty() || x.status !in setOf("", "idle")) out += ClaudeItem.Task("$mid-task", x.copy(title = L("Open this task"))) }
            out
        }.also { drawnDuet = it } + synchronized(waiting) { waiting.values.toList() } + liveWords()
        if (fresh && shown && Engine.front.value > 0) l.lastOrNull()?.str("id")?.takeIf { it != readTo }?.let { last -> readTo = last
            scope.launch { runCatching { app.ask("POST", "/v1/code/channels/$roomId/mark_read", JSONObject().apply { if (task.isNotEmpty()) put("thread_id", task).put("last_read_message_id", last) }, org) } } }
    }
    private var readTo = ""
    private var drawnDuet: List<ClaudeItem> = emptyList()
    /** What Duet is writing at this moment, by session; gone with the message it becomes. */
    private val writes = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun liveWords() = writes.filterValues { it.isNotBlank() }.map { (k, v) -> ClaudeItem.Answer("live-$k", v, System.currentTimeMillis(), true) }
    /** True when the event only told of the writing or working going on, so that nothing has to be read anew. */
    private fun heardDuet(d: String): Boolean {
        val e = duetEvent(d) ?: return false
        // the main conversation's words belong to no task
        if (e.str("thread_root_id") != task) return true
        val who = e.str("session_id")
        if (e.has("text")) { writes[who] = e.str("text"); working = true; doing = L("Writing…"); if (since == 0L) since = System.currentTimeMillis() }
        else if (e.optBoolean("working")) { if (!working) { working = true; since = System.currentTimeMillis() }; doing = e.str("reason").replace('_', ' ').replaceFirstChar(Char::uppercase).takeIf { it.contains(' ') }.orEmpty().ifEmpty { L("Working…") } }
        else { working = false; doing = ""; since = 0L; return false }
        AiLive.poke()
        items = drawnDuet + synchronized(waiting) { waiting.values.toList() } + liveWords()
        return true
    }
    private suspend fun followDuet() {
        if (fine) Engine.front.first { it > 0 }
        timeline(); loading = false; problem = ""; fine = true
        var due: Job? = null; val began = System.currentTimeMillis(); var read = began
        try { app.stream("GET", "/v1/code/channels/$roomId/messages/stream", null, org, "channel_rows_v1") { d -> if (!heardDuet(d)) { due?.cancel(); due = scope.launch { delay((read + 5_000 - System.currentTimeMillis()).coerceAtLeast(300)); Engine.front.first { it > 0 }; read = System.currentTimeMillis(); writes.clear(); runCatching { timeline() } } } } }
        catch (e: CancellationException) { throw e } catch (e: Throwable) { delay(5000) }
        // a line that ends at once is not opened again every second
        writes.clear(); brief = if (System.currentTimeMillis() - began < 15_000) minOf(brief + 1, 4) else 0; delay(if (brief == 0) 1_500L else 4_000L shl brief)
    }
    private fun sendDuet(text: String, files: List<ClaudeFile>) {
        val u = UUID.randomUUID().toString()
        val said = ClaudeItem.Said(u, text, files.map { it.name }, System.currentTimeMillis(), true, data = files)
        synchronized(waiting) { waiting[u] = said }; items = items + said
        goingId = u
        going = act {
            try {
                if (org.isEmpty()) { app.start(); org = app.org }
                // whether an answer also stands in the main conversation is only said of an answer: elsewhere the server refuses the word
                val b = JSONObject().put("body", text.ifBlank { files.joinToString(", ") { it.name } }).put("client_message_id", u).put("sender_timezone", app.zone())
                app.duetShape()?.let { s -> s.keys().forEach { k -> if (k == "client_message_id") b.put(k, s.str(k) + u) else if (k != "broadcast_to_timeline" || task.isNotEmpty()) b.put(k, s.get(k)) } }
                if (task.isNotEmpty()) b.put("reply_to_message_id", task)
                if (files.isNotEmpty()) {
                    uploading = u
                    try { b.put("attachments", app.roomFiles(roomId, org, files) { n -> if (files.size > 1) uploaded = "$n/${files.size}" }) } finally { uploading = ""; uploaded = "" }
                }
                val to = "/v1/code/channels/$roomId/messages"
                try { app.room("POST", to, b, org) } catch (e: ClaudeApp.Failed) {
                    if (e.code != 400 && e.code != 422) throw e
                    // refused, so not sent: once more with nothing but what has to be there; the first refusal is the one that is told
                    try { app.ask("POST", to, JSONObject(b.toString()).apply { listOf("sender_timezone", "broadcast_to_timeline").forEach(::remove) }, org) } catch (e2: ClaudeApp.Failed) {
                        // at last through Duet's own page, out of sight; it takes words for the main conversation only
                        if (e2.code != 400 && e2.code != 422 || task.isNotEmpty() || files.isNotEmpty() || text.isBlank() || !app.duetWrite(roomId, text)) throw if (e2.code == 400 || e2.code == 422) e else e2
                    }
                }
                synchronized(waiting) { waiting.remove(u) }; timeline()
            }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { synchronized(waiting) { waiting[u]?.let { waiting[u] = it.copy(waiting = false, failed = true) } }; items = items.map { if (it.id == u && it is ClaudeItem.Said) it.copy(waiting = false, failed = true) else it }; throw e }
        }
    }

    /** Every file this conversation changed, with the lines, newest state last. */
    fun changes(): List<ClaudeStep> = items.filterIsInstance<ClaudeItem.Work>().flatMap { it.steps }.filter { it.diff.isNotEmpty() && !it.failed }.groupBy { it.file }.map { (f, l) ->
        l.last().copy(plus = l.sumOf { it.plus }, minus = l.sumOf { it.minus }, diff = l.flatMapIndexed { i, s -> (if (i > 0) listOf("@@") else emptyList()) + s.diff }, file = f) }

    private fun localTimes(t: String) = UTC.replace(t) { m ->
        val c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        c.set(java.util.Calendar.HOUR_OF_DAY, m.groupValues[1].toInt() % 12 + if (m.groupValues[3] == "pm") 12 else 0); c.set(java.util.Calendar.MINUTE, m.groupValues[2].toIntOrNull() ?: 0)
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(c.time)
    }

    companion object { private val BETWEEN = Regex("^<system-reminder>\\s*The user sent (?:a new|the following) message[^\\n]*\\n([\\s\\S]*?)(?:\\n\\s*\\nIMPORTANT:[\\s\\S]*)?</system-reminder>\\s*$"); private val UTC = Regex("(\\d{1,2})(?::(\\d\\d))?(am|pm) \\(UTC\\)"); private val FILE = Regex("^File ([^\n]{1,200}):\n\n"); private val HIDDEN = Regex("<(system-reminder|task-notification|local-command-caveat|local-command-stdout|local-command-stderr)[\\s\\S]*?</\\1>"); private val COMMAND = Regex("<command-name>([\\s\\S]*?)</command-name>"); private val ARGS = Regex("<command-args>([\\s\\S]*?)</command-args>") }
}
