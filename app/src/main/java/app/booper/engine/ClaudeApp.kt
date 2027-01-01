package app.booper.engine

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import org.json.JSONTokener
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.data.Store
import app.booper.ui.L
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.OffsetDateTime
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }
/** optString writes "null" for a null. */
fun JSONObject?.str(k: String): String = if (this == null || isNull(k)) "" else optString(k)
fun isoTime(s: String): Long = runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrDefault(0L)

data class ClaudeOption(val id: String, val name: String, val about: String = "", val best: Boolean = false)
data class ClaudeModel(val id: String, val name: String, val about: String, val more: Boolean, val off: Boolean, val efforts: List<ClaudeOption>, val modes: List<ClaudeOption>)
data class ClaudeProject(val id: String, val name: String, val about: String, val org: String)
data class ClaudeRow(val id: String, val kind: String, val title: String, val sub: String, val at: Long, val state: String = "", val unread: Boolean = false, val model: String = "", val org: String = "", val star: Boolean = false, val repo: String = "")
data class ClaudeLimit(val name: String, val percent: Int, val resets: Long, val hot: Boolean)
data class ClaudeRepo(val owner: String, val name: String, val branch: String, val url: String) { val full get() = "$owner/$name" }

/** Chats, Code sessions and Duet of a claude.ai account, asked the way Claude's own app asks for them. */
class ClaudeApp private constructor(val accId: String) {
    companion object {
        private val all = ConcurrentHashMap<String, ClaudeApp>()
        fun of(accId: String) = all.getOrPut(accId) { ClaudeApp(accId) }
        private class Wait(val done: CompletableDeferred<Pair<Int, String>>, val data: ((String) -> Unit)?) { @Volatile var up: ((Float) -> Unit)? = null }
        private val waits = ConcurrentHashMap<String, Wait>()
        private val bridge by lazy { Engine.asset("js/claudebridge.js") }

        /** True while something is asked or listened to. */
        fun busy() = waits.isNotEmpty() || ups.get() > 0
        /** Files on their way to Claude right now, of all accounts: Booper stays awake and their page stays open until they are up. */
        private val ups = java.util.concurrent.atomic.AtomicInteger()
        val sendingFiles get() = ups.get() > 0
        /** Its page was closed: what still waits for an answer of it will not get one. */
        fun dropped() { waits.keys.toList().forEach { k -> waits.remove(k)?.done?.complete(0 to L("No answer")) } }

        /** Called by the page, on its own thread. */
        fun hear(json: String) {
            val o = JSONObject(json); val w = waits[o.optString("id")] ?: return
            if (o.has("up")) { w.up?.invoke(o.optDouble("up").toFloat()); return }
            o.optJSONArray("data").strings().forEach { d -> runCatching { w.data?.invoke(d) } }
            if (o.has("end")) { waits.remove(o.optString("id")); w.done.complete(o.optInt("status") to o.optString("body")) }
        }
        private const val DUET = "(function(){if(location.pathname.indexOf('/duet')!==0)return '[]';var o={},g=(/(?:^|; )lastActiveOrg=([^;]+)/.exec(document.cookie)||[])[1]||'';" +
            "function add(i,n){if(!o[i])o[i]={id:i,name:'',org:g};if(n)o[i].name=n}" +
            "[].forEach.call(document.querySelectorAll('[data-rail-room-id],a[href*=\"/duet/chan_\"]'),function(e){var i=e.getAttribute('data-rail-room-id')||(/chan_[0-9A-Za-z]+/.exec(e.getAttribute('href'))||[])[0];" +
            "if(i)add(i,(e.getAttribute('aria-label')||e.innerText||'').split('\\n')[0].replace(/ channel$/,'').trim())});" +
            "performance.getEntriesByType('resource').forEach(function(r){var m=/\\/channels\\/(chan_[0-9A-Za-z]+)/.exec(r.name);if(m)add(m[1],'')});" +
            "return JSON.stringify(Object.keys(o).map(function(k){return o[k]}))})()"
        private const val UNSENT = "unsent"
        val HUMAN get() = L("%s wants to check that you are a person. Open its page, tick the box, then come back.").format("Claude")
        const val ROOT = "00000000-0000-4000-8000-000000000000"
        // The saved limit reset has no address of its own that is known: the usage page's button is looked for and pressed.
        private const val FIND = "var re=/^(reset for free|reset (my |your )?(usage|limits?|usage limits?)( now| for free)?|use (my |your )?(free |one-time )?(limit )?reset( now)?|reset now)$/i;" +
            "function words(e){return ((e.innerText||e.getAttribute('aria-label')||'')+'').replace(/\\s+/g,' ').trim()}" +
            "function buttons(r){return [].filter.call(r.querySelectorAll('button,[role=\"button\"]'),function(e){return !e.disabled})}" +
            "var b=buttons(document).filter(function(e){return re.test(words(e))});"
        private const val LOOK = "(function(){$FIND if(b.length)return 'yes';return document.querySelector('[role=\"progressbar\"],progress,meter')?'page':'wait'})()"
        private const val PRESS = "(function(){$FIND if(!b.length)return 'gone';b[0].click();return 'pressed'})()"
        private const val AGREE = "(function(){$FIND var d=document.querySelector('[role=\"dialog\"],[role=\"alertdialog\"]');if(!d)return 'none';" +
            "var y=buttons(d).filter(function(e){var t=words(e);return re.test(t)||/^(reset|confirm|yes, reset|reset usage|reset limits?)$/i.test(t)});if(!y.length)return 'none';y[y.length-1].click();return 'agreed'})()"
    }

    class Failed(val code: Int, msg: String) : IOException(msg)

    private val sp = Engine.appContext().getSharedPreferences("claude_$accId", 0)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile var org = ""
    @Volatile private var orgs: List<String> = emptyList()
    @Volatile var me = ""

    var models by mutableStateOf<Map<String, List<ClaudeModel>>>(emptyMap())
    var model by mutableStateOf(mapOf("chat" to sp.getString("m_chat", "").orEmpty(), "code" to sp.getString("m_code", "").orEmpty()))
    var effort by mutableStateOf(mapOf("chat" to sp.getString("e_chat", "").orEmpty(), "code" to sp.getString("e_code", "").orEmpty()))
    var mode by mutableStateOf(sp.getString("mode", "").orEmpty())
    var permission by mutableStateOf(sp.getString("perm", "").orEmpty())
    var chats by mutableStateOf<List<ClaudeRow>>(emptyList())
    var sessions by mutableStateOf<List<ClaudeRow>>(emptyList())
    var spaces by mutableStateOf<List<ClaudeRow>>(emptyList())
    /** Code sessions that are archived, and chats or Duet rooms put away on this phone. */
    var shelved by mutableStateOf<List<ClaudeRow>>(emptyList())
        private set
    var away by mutableStateOf(sp.getStringSet("away", emptySet()).orEmpty().toSet())
        private set
    fun putAway(id: String, gone: Boolean) { away = if (gone) away + id else away - id; sp.edit().putStringSet("away", away).apply() }
    var limits by mutableStateOf<List<ClaudeLimit>>(emptyList())
    /** When a used-up limit is there again; 0 when none is used up. */
    val fullUntil get() = limits.filter { it.percent >= 100 && it.resets > System.currentTimeMillis() }.maxOfOrNull { it.resets } ?: 0L
    var credits by mutableStateOf("")
    /** Credits that were given as a present, the soonest to end first; [duetSpent]: what a Duet conversation has used so far. */
    var gifts by mutableStateOf<List<ClaudeGift>>(emptyList())
    var duetSpent by mutableStateOf<Pair<Long, Int>?>(null)
    var environments by mutableStateOf<List<ClaudeOption>>(emptyList())
    var repos by mutableStateOf<List<ClaudeRepo>>(emptyList())
    var problem by mutableStateOf("")
    var busy by mutableStateOf(false)

    fun pick(surface: String, id: String) { model = model + (surface to id); sp.edit().putString("m_$surface", id).apply(); if (effort[surface].orEmpty() !in find(surface, id)?.efforts.orEmpty().map { it.id }) pickEffort(surface, "") }
    fun pickEffort(surface: String, id: String) { effort = effort + (surface to id); sp.edit().putString("e_$surface", id).apply() }
    fun pickMode(id: String) { mode = id; sp.edit().putString("mode", id).apply() }
    fun pickPermission(id: String) { permission = id; sp.edit().putString("perm", id).apply() }
    fun find(surface: String, id: String) = models[surface].orEmpty().firstOrNull { it.id == id }
    fun modelName(surface: String, id: String) = find(surface, id)?.name ?: id.removePrefix("claude-").split('-').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }.replace(Regex("(\\d) (\\d)"), "$1.$2")

    // ---------- asking
    private suspend fun ready() {
        Rest.until(Rest.CLAUDE)
        val acc = Store.account(accId) ?: throw Failed(0, L("Account not connected"))
        // nearly always it is there already: the whole of it is not read anew for every question
        val quick = CompletableDeferred<String?>()
        Engine.eval(acc, "location.host==='claude.ai'&&document.body&&window.BooperNative&&window.__booperAsk&&__booperAsk.ver===6?'y':''") { quick.complete(it) }
        if (withTimeoutOrNull(3000) { quick.await() } == "\"y\"") return
        var tries = 0
        val ok = withTimeoutOrNull(40_000) {
            while (true) {
                if (++tries == 30) Engine.reload(accId)
                val d = CompletableDeferred<String?>()
                Engine.eval(acc, "(function(){if(location.host!=='claude.ai'||!document.body||!window.BooperNative)return '';\n$bridge\nreturn 'y'})()") { d.complete(it) }
                if (withTimeoutOrNull(6000) { d.await() } == "\"y\"") break
                delay(500)
            }
            true
        }
        if (ok != true) throw Failed(0, L("Claude's page did not answer"))
    }

    /** One step on claude.ai's own screen (claudebridge.js); what it answered, empty when it could not be asked. */
    suspend fun page(code: String): String {
        ready()
        val acc = Store.account(accId) ?: return ""
        val d = CompletableDeferred<String?>()
        Engine.eval(acc, "window.__booperPage?String(__booperPage.$code):''") { d.complete(it) }
        return withTimeoutOrNull(8000) { d.await() }?.trim('"').orEmpty()
    }

    private val own = ClaudeLine(accId)
    /** claude.ai answers Booper itself here: no page is open for it. */
    val direct get() = own.open
    /** Looks in a row that nothing came of. */
    @Volatile private var silent = 0
    @Volatile private var renewed = 0L
    /** The hidden page may be alive and yet not answer any more: it is loaded anew then, unless something else still comes through it. */
    internal suspend fun renew() {
        // a file on its way would be lost with the page
        if (sendingFiles || waits.isNotEmpty() && ++silent < 3) return
        silent = 0
        // no connection is no fault of the page
        if (!Net.on) { Net.until(); return }
        val now = android.os.SystemClock.elapsedRealtime()
        // loading it is several MB
        if (renewed > 0 && now - renewed < 60_000) return
        renewed = now
        dropped()
        Engine.reload(accId)
        delay(3000)
    }
    private suspend fun raw(method: String, path: String, body: JSONObject?, org: String, caps: String, file: JSONObject?, data: ((String) -> Unit)?, up: ((Float) -> Unit)? = null): Pair<Int, String> {
        var r = once(method, path, body, org, caps, file, data, up)
        if (r.first != 0) { silent = 0; return r }
        // what never left the phone, and what only reads, is asked again on a fresh page; what changes something is not sent twice
        val unsent = r.second == UNSENT
        if (data == null && file == null) { renew(); if (unsent || method == "GET") r = once(method, path, body, org, caps, file, data) }
        return if (r.first == 0) 0 to L("No answer") else r
    }
    private suspend fun once(method: String, path: String, body: JSONObject?, org: String, caps: String, file: JSONObject?, data: ((String) -> Unit)?, up: ((Float) -> Unit)? = null): Pair<Int, String> {
        val h = JSONObject()
        if (path.startsWith("/v1/")) { codeHeads(org).let { c -> c.keys().forEach { h.put(it, c.get(it)) } }; if (caps.isNotEmpty()) h.put("anthropic-client-capabilities", caps) }
        // a conversation of Duet is asked as its own page was seen to ask; which organization stays as it is
        if ("/code/channels/" in path) learnt("heads")?.let { l -> l.keys().forEach { k -> if (k != "x-organization-uuid") h.put(k, l.str(k)) } }
        body?.let { b -> if (b.has("events") || b.has("prompt")) DataUse.detail("sent", b.toString().length.toLong()) }
        if (file == null) { Rest.until(Rest.CLAUDE); own.ask(method, path, h, body?.toString(), data)?.let { return it } }
        ready()
        val acc = Store.account(accId) ?: throw Failed(0, L("Account not connected"))
        val id = UUID.randomUUID().toString()
        val w = Wait(CompletableDeferred(), data?.let { f -> { d: String -> DataUse.detail("live", d.length.toLong()); f(d) } }); w.up = up; waits[id] = w
        fun q(s: String) = JSONObject.quote(s)
        Engine.eval(acc, "window.__booperAsk?(__booperAsk.ask(${q(id)},${q(method)},${q(path)},$h,${if (body == null) "null" else q(body.toString())},${data != null},${file ?: "null"}),'y'):''") { r -> if (r != "\"y\"") { waits.remove(id); w.done.complete(0 to UNSENT) } }
        try {
            return if (data != null) w.done.await() else withTimeoutOrNull(if (file != null) 60 * 60_000L else if (method == "GET") 30_000L else 60_000L) { w.done.await() }?.also { r -> DataUse.detail(DataUse.claudeKind(path), r.second.length.toLong().let { n -> if ("\"base64\"" in r.second) n * 3 / 4 else n / 4 }) }?.also { if (it.first in setOf(403, 503) && it.second.trimStart().startsWith("<")) Engine.wholePage(accId) } ?: (0 to L("No answer"))
        } finally {
            if (waits.remove(id) != null) Engine.eval(acc, "window.__booperAsk&&__booperAsk.stop(${q(id)})") {}
        }
    }

    // ---------- speech typing
    private var mic: kotlinx.coroutines.Job? = null
    /** True while the microphone is on. */
    var hearing by mutableStateOf(false)
        private set
    private var byHand = false
    /** The last time nothing but silence came: Android keeps the microphone from Booper, though it seems to be on. */
    @Volatile var deaf = false
        private set
    private var unwanted = false
    /** [drop]: what is still on its way is no longer wanted, the message has gone. */
    fun stopHearing(drop: Boolean = false) { wanted = false; if (drop) { saidAt = ""; said = "" }; byHand = true; enough = true; if (drop) { unwanted = true; mic?.cancel(); mic = null }; hearing = false }
    @Volatile private var enough = false
    private var round = 0

    /** What has been spoken into the box of [saidAt], with what stood there before; the box follows it, also after something covered the screen. */
    var said by mutableStateOf("")
        private set
    var saidAt by mutableStateOf("")
        private set
    /** What stands in that box now: speaking on after a pause continues from there. */
    @Volatile var typed = ""
    private var wanted = false
    /** Speaks into the box until it is stopped by hand or the message goes: when Claude's side ends the listening after a pause, it begins again. */
    fun dictate(place: String, lang: String, before: String, keep: (String) -> Unit, failed: () -> Unit) {
        if (hearing) return
        wanted = true; saidAt = place; typed = before; val t0 = android.os.SystemClock.elapsedRealtime()
        hear(lang, { x -> if (saidAt == place) { said = if (before.isEmpty()) x else "$before $x"; keep(said) } }) { ok ->
            val long = android.os.SystemClock.elapsedRealtime() - t0
            // nothing at all said for as long as the microphone may be open: it was forgotten
            if (wanted && (ok || long in 5_000..1_100_000)) scope.launch {
                Engine.front.first { it > 0 } // out of sight Android gives no sound
                if (wanted && !hearing && saidAt == place) dictate(place, lang, typed.trimEnd(), keep, failed)
            } else { val asked = wanted; wanted = false; if (saidAt == place) { saidAt = ""; said = "" }; if (asked && !ok) failed() }
        }
    }

    /**
     * Listens and writes down what is said with Claude's own speech typing: [heard] gets everything said so far,
     * [ended] whether anything could be done at all.
     */
    @android.annotation.SuppressLint("MissingPermission")
    fun hear(lang: String, heard: (String) -> Unit, ended: (ok: Boolean) -> Unit) {
        if (hearing) return
        mic?.cancel()
        hearing = true; deaf = false; byHand = false; unwanted = false; enough = false; val me = ++round
        mic = scope.launch {
            var done = ""; var part = ""; var loose = ""; var spoke = false; var fine = false
            val id = UUID.randomUUID().toString()
            val w = Wait(CompletableDeferred()) { d ->
                val e = runCatching { JSONObject(d) }.getOrNull() ?: return@Wait
                when (e.optString("type")) {
                    "TranscriptText", "transcript_text" -> {
                        val x = e.optString("data").ifEmpty { e.optString("text") }
                        // a new sentence begun without the old one being ended: the old one is kept, not written over
                        if (part.isNotBlank() && x.isNotBlank() && x.length < part.length && firstWord(x) != firstWord(part)) done = (done + " " + part).trim()
                        part = x; spoke = true
                    }
                    // words that may still change: the whole sentence so far, or only what came after the settled part
                    "TranscriptInterim", "transcript_interim" -> { val x = e.optString("data").ifEmpty { e.optString("text") }; loose = if (x.startsWith(part)) x.drop(part.length) else x; spoke = true }
                    "TranscriptEndpoint", "transcript_endpoint" -> { done = (done + " " + part.ifEmpty { loose }).trim(); part = "" }
                    else -> return@Wait
                }
                if (!e.optString("type").endsWith("nterim")) loose = ""
                val all = (done + " " + part + " " + loose).trim().replace("  ", " ")
                android.os.Handler(android.os.Looper.getMainLooper()).post { if (!unwanted && round == me) heard(all) }
            }
            var acc: app.booper.data.Account? = null
            var record: android.media.AudioRecord? = null
            val heardNow = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.UNLIMITED)
            var mouth: kotlinx.coroutines.Job? = null
            try {
                val rate = 16000; val piece = rate / 10 * 2
                val min = android.media.AudioRecord.getMinBufferSize(rate, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT)
                val r = android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, maxOf(min, piece * 4))
                record = r
                // the microphone opens at once; what is said while the page is still loading waits its turn
                r.startRecording()
                if (r.recordingState != android.media.AudioRecord.RECORDSTATE_RECORDING) { deaf = true; w.done.complete(0 to ""); return@launch }
                // twenty minutes at most: a forgotten microphone does not stay open
                val until = System.currentTimeMillis() + 1_200_000
                mouth = launch(kotlinx.coroutines.Dispatchers.IO) {
                    val buf = ByteArray(piece); var silent = 0
                    while (isActive && !enough && me == round && !w.done.isCompleted && System.currentTimeMillis() < until) {
                        val n = r.read(buf, 0, buf.size)
                        if (n <= 0) break
                        // a real microphone always has some noise; three seconds of nothing at all means that it is blocked
                        if (silent >= 0) { if ((0 until n).any { buf[it].toInt() != 0 }) silent = -1 else if (++silent >= 30) { deaf = true; w.done.complete(0 to ""); break } }
                        // all of it goes, quiet too: leaving that out cut low voices and the ends of words
                        heardNow.send(Base64.encodeToString(buf, 0, n, Base64.NO_WRAP)); DataUse.detail("voice", n.toLong())
                    }
                    heardNow.close()
                }
                ready()
                acc = Store.account(accId) ?: return@launch
                waits[id] = w
                Engine.eval(acc, "window.__booperVoice&&__booperVoice.start(${JSONObject.quote(id)},${JSONObject.quote(lang)})") {}
                for (part64 in heardNow) {
                    if (w.done.isCompleted) break
                    Engine.eval(acc, "window.__booperVoice&&__booperVoice.feed('$part64')") {}
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // stopped by hand
            } catch (e: Throwable) {
                android.util.Log.w("Booper", "voice", e)
            } finally {
                // the reader has to be gone before the microphone is given back
                runCatching { record?.stop() }
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { mouth?.cancelAndJoin() }
                record?.release()
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.Main) {
                    acc?.let { Engine.eval(it, "window.__booperVoice&&__booperVoice.stop()") {} }
                    val end = withTimeoutOrNull(5000) { w.done.await() }
                    waits.remove(id)
                    // a connection that ends by itself without a word is a failure too: the phone's own typing takes over
                    fine = (byHand || spoke) && !deaf
                    // another one may have begun meanwhile
                    if (round == me) { hearing = false; ended(fine) }
                }
            }
        }
    }

    private fun firstWord(s: String) = s.trim().substringBefore(' ').lowercase().filter { it.isLetterOrDigit() }
    private fun codeHeads(org: String) = JSONObject().put("anthropic-version", "2023-06-01").put("anthropic-beta", "ccr-byoc-2025-07-29").put("anthropic-client-feature", "ccr").put("x-organization-uuid", org)
    /** The bytes of a file Claude handed over. */
    suspend fun file(uuid: String, chat: String = "", of: String = "", body: JSONObject? = null): ByteArray {
        ready()
        val acc = Store.account(accId) ?: throw Failed(0, L("Account not connected"))
        if (org.isEmpty()) start()
        val own = uuid.startsWith("/v1/")
        val at = if (own) uuid else "/api/organizations/${of.ifEmpty { org }}/" + if (uuid.startsWith("/")) "conversations/$chat/wiggle/download-file?path=" + java.net.URLEncoder.encode(uuid, "UTF-8").replace("+", "%20") else "files/$uuid/contents"
        val id = UUID.randomUUID().toString(); val got = java.io.ByteArrayOutputStream()
        val w = Wait(CompletableDeferred()) { d -> Base64.decode(d, Base64.DEFAULT).let { got.write(it); DataUse.detail("files", it.size.toLong()) } }; waits[id] = w
        Engine.eval(acc, "window.__booperAsk&&__booperAsk.file(${JSONObject.quote(id)},${JSONObject.quote(at)},${if (own) codeHeads(of.ifEmpty { org }).toString() else "null"},${body?.let { JSONObject.quote(it.toString()) } ?: "null"})") {}
        val r = try { withTimeoutOrNull(120_000) { w.done.await() } ?: (0 to "") } finally { waits.remove(id) }
        if (r.first !in 200..299) throw Failed(r.first, L("Did not work") + " (" + r.first + ")")
        return got.toByteArray()
    }

    // ---------- the browser Claude works in
    private fun cse(s: String) = if (s.startsWith("session_")) "cse_" + s.removePrefix("session_") else s
    /** The browser windows a session has open now. */
    suspend fun windows(session: String, org: String): List<ClaudeWindow> =
        ask("GET", "/v1/code/sessions/${cse(session)}/browser-windows", null, org).optJSONArray("windows").objects().map { ClaudeWindow(session, it.str("name"), it.str("host").ifBlank { it.str("site") }) }
    /** Shows a window until its line ends; [seen] gets each picture and the address of the page. Only looks, it never takes the browser over. */
    suspend fun watch(w: ClaudeWindow, org: String, width: Int, seen: suspend (ByteArray, String) -> Unit) {
        val of = org.ifEmpty { this.org }
        val token = ask("POST", "/v1/code/sessions/${cse(w.session)}/browser-stream", JSONObject().put("drive", false).apply { if (w.name.isNotEmpty() && w.name != "main") put("window", w.name) }, of).str("token")
        // it goes into the line's own header, where only plain signs may stand
        if (!Regex("[!-+\\--~]{1,8192}").matches(token)) throw Failed(0, L("The browser shows no picture right now"))
        val acc = Store.account(accId) ?: throw Failed(0, L("Account not connected"))
        val id = UUID.randomUUID().toString()
        // a slow phone shows the newest picture and leaves out those before it
        val news = kotlinx.coroutines.channels.Channel<ByteArray>(kotlinx.coroutines.channels.Channel.CONFLATED)
        val wait = Wait(CompletableDeferred()) { d -> DataUse.detail("browser", d.length * 3L / 4); if (d.startsWith("b")) news.trySend(Base64.decode(d.substring(1), Base64.DEFAULT)) }
        waits[id] = wait; wait.done.invokeOnCompletion { news.close() }
        fun q(s: String) = JSONObject.quote(s)
        Engine.eval(acc, "window.__booperAsk&&__booperAsk.watch?(__booperAsk.watch(${q(id)},${q(of)},${q(token)},$width),'y'):''") { r -> if (r != "\"y\"") { waits.remove(id); wait.done.complete(0 to "") } }
        try { for (b in news) browserPicture(b)?.let { (jpeg, url) -> seen(jpeg, url) } }
        finally { if (waits.remove(id) != null) Engine.eval(acc, "window.__booperAsk&&__booperAsk.stop(${q(id)})") {} }
    }

    /** A refusal that asking again will not change. */
    fun lasting(e: Throwable) = e is Failed && e.code in 400..499 && e.code != 408

    private fun check(r: Pair<Int, String>): String {
        if (r.first in 200..299) return r.second
        val e = runCatching { JSONObject(r.second) }.getOrNull()
        val m = e?.optJSONObject("error").str("message").ifBlank { e.str("message") }
        // which field was refused, where the server says so
        val more = if (r.first == 400 || r.first == 422) (e?.optJSONObject("error") ?: e)?.let { x -> listOf("details", "errors").firstNotNullOfOrNull { k -> x.opt(k)?.takeIf { it is JSONArray && it.length() > 0 || it is JSONObject && !it.has("error_visibility") } } }?.toString()?.take(200).orEmpty() else ""
        throw Failed(r.first, when {
            // a used-up limit comes as a piece of data, not as words
            r.first == 429 && "exceeded_limit" in r.second -> L("The usage limit is used up")
            m.isNotBlank() -> if (more.isEmpty()) m else "$m · $more"
            // a page instead of an answer: the site wants to see a person, which only the person can show it
            r.first in setOf(403, 503) && r.second.trimStart().startsWith("<") -> HUMAN
            r.first == 401 || r.first == 403 -> L("Claude wants you to sign in again")
            r.first == 0 -> L("No answer")
            else -> "HTTP ${r.first}"
        })
    }
    suspend fun ask(method: String, path: String, body: JSONObject? = null, org: String = this.org, caps: String = ""): JSONObject {
        // only reading is tried again by itself; what changes something is asked once
        val t = (if (method != "GET") check(raw(method, path, body, org, caps, null, null)) else quietly(::lasting) { check(raw(method, path, body, org, caps, null, null)) }).trim()
        return if (t.startsWith("[")) JSONObject().put("data", JSONArray(t)) else if (t.startsWith("{")) JSONObject(t) else JSONObject()
    }
    /** A question about a Duet conversation. A page size the server does not take is left out; what it still refuses is named. */
    suspend fun room(method: String, path: String, body: JSONObject? = null, org: String = this.org): JSONObject {
        suspend fun go(p: String, b: JSONObject?) = ask(method, p, b, org, "channel_rows_v1")
        fun bad(e: Failed) = e.code == 400 || e.code == 422
        fun named(e: Failed) = if (bad(e)) Failed(e.code, (e.message ?: "HTTP ${e.code}") + " (" + path.substringBefore('?').substringAfter("/channels/").split('/').drop(1).filter { !it.contains('_') || it == "mark_read" }.joinToString("/").ifEmpty { "channels" } + ")") else e
        try { return go(path, body) } catch (e: Failed) {
            val less = path.replace(Regex("(?<=[?&])limit=\\d+&?"), "").trimEnd('?', '&')
            val b = if (body?.has("limit") == true && path.endsWith(":list")) JSONObject(body.toString()).apply { remove("limit") } else body
            if (!bad(e) || less == path && b === body) throw named(e)
            try { return go(less, b) } catch (e2: Failed) { throw named(e2) }
        }
    }
    /** Returns when the stream has ended; cancelling the caller ends it. */
    suspend fun stream(method: String, path: String, body: JSONObject? = null, org: String = this.org, caps: String = "", data: (String) -> Unit) { check(raw(method, path, body, org, caps, null, data)) }
    /** How much of each file is up, 0 to 1, by its bytes. */
    val going = androidx.compose.runtime.mutableStateMapOf<ByteArray, Float>()
    private suspend fun send(path: String, name: String, mime: String, bytes: ByteArray, org: String, params: String = "", auth: String = ""): JSONObject = lasting(name, bytes) { sendNow(path, name, mime, bytes, org, params, auth) }
    /** Keeps the phone, the service and the page going while a file goes up, whatever is on the screen; tells of it in a notification once Booper is left. */
    private suspend fun <T> lasting(name: String, bytes: ByteArray, f: suspend () -> T): T = kotlinx.coroutines.coroutineScope {
        val c = Engine.appContext(); val lock = c.getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "booper:upload").apply { setReferenceCounted(false) }
        ups.incrementAndGet(); DataUse.detail("sent", bytes.size.toLong())
        app.booper.service.SyncService.start(c)
        val keep = launch { var told = false
            try { while (true) {
                runCatching { lock.acquire(60_000L) }
                Rest.answering()
                if (Engine.front.value <= 0) { Engine.wakeWeb(60_000); Notifier.uploading(accId, listOf(name), (going[bytes] ?: 0f).coerceAtMost(0.99f), "Claude"); told = true }
                else if (told) { Notifier.uploadGone(accId); told = false }
                delay(1500)
            } } finally { if (told) Notifier.uploadGone(accId) }
        }
        try { f() } finally {
            keep.cancel(); runCatching { if (lock.isHeld) lock.release() }
            if (ups.decrementAndGet() == 0 && (!app.booper.data.Prefs.v.backgroundSync && Native.sharing.isEmpty() && !AiQueue.busy || Rest.noService()) && Engine.front.value <= 0) {
                // what the files belong to still has to be sent
                scope.launch { delay(30_000); if (!sendingFiles && Engine.front.value <= 0) app.booper.service.SyncService.stop(c) }
            }
        }
    }
    private suspend fun sendNow(path: String, name: String, mime: String, bytes: ByteArray, org: String, params: String, auth: String): JSONObject {
        ready()
        val acc = Store.account(accId) ?: throw Failed(0, L("Account not connected"))
        val key = UUID.randomUUID().toString(); var at = 0
        if (going.values.all { it >= 1f }) going.clear()
        going[bytes] = 0f
        while (at < bytes.size) {
            val n = minOf(786_432, bytes.size - at); val d = CompletableDeferred<String?>()
            Engine.eval(acc, "window.__booperAsk?(__booperAsk.put('$key','${Base64.encodeToString(bytes, at, n, Base64.NO_WRAP)}'),'y'):''") { d.complete(it) }
            if (withTimeoutOrNull(20_000) { d.await() } != "\"y\"") throw Failed(0, L("Claude's page did not answer"))
            at += n; going[bytes] = 0.1f * at / bytes.size
        }
        val f = JSONObject().put("key", key).put("name", name).put("mime", mime.ifBlank { "application/octet-stream" })
        if (params.isNotEmpty()) f.put("params", params); if (auth.isNotEmpty()) f.put("auth", auth)
        val t = check(raw("POST", path, null, org, "", f, null) { going[bytes] = 0.1f + 0.89f * it.coerceIn(0f, 1f) }).trim()
        going[bytes] = 1f
        return if (t.startsWith("{")) JSONObject(t) else JSONObject()
    }

    /** Gives files to a Duet conversation; what its message names them by. */
    suspend fun roomFiles(room: String, org: String, l: List<ClaudeFile>, step: (Int) -> Unit): JSONArray {
        val out = JSONArray(); if (l.isEmpty()) return out
        val g = ask("POST", "/v1/code/channels/$room/files:beginUpload", JSONObject().put("count", l.size), org)
        val fs = g.str("filesystem_id"); val jwt = g.str("filestore_jwt"); val to = g.optJSONArray("upload_paths").strings(); val most = g.optLong("max_bytes")
        if (fs.isEmpty() || jwt.isEmpty() || to.size < l.size) throw Failed(0, L("Duet did not take the file"))
        l.forEachIndexed { i, f ->
            if (most > 0 && f.bytes.size > most) throw Failed(0, f.name + ": " + L("Too large for Duet"))
            val mime = f.mime.substringBefore(';').ifBlank { "application/octet-stream" }
            send("/v1/filestore/fs/createFile", f.name, mime, f.bytes, org, JSONObject().put("filesystem_id", fs).put("path", to[i]).put("media_type", mime).toString(), jwt)
            out.put(JSONObject().put("file_id", "").put("filename", f.name).put("mime_type", mime).put("size_bytes", f.bytes.size).put("staged_upload_path", to[i])); step(i + 1)
        }
        return out
    }

    /**
     * Gives a file to a coding session and says how its message names it: as an ordinary attachment, which lands on the machine
     * the session runs on. The session's own storage only comes after that: many machines do not have it at hand, and then
     * Claude is left with nothing but the file's name.
     */
    suspend fun sessionFile(session: String, org: String, f: ClaudeFile): Pair<String, JSONObject> {
        val name = f.name.replace(Regex("[^\\p{L}\\p{N}._ ()-]"), "_").takeLast(120).ifBlank { "file" }
        val mime = f.mime.substringBefore(';').ifBlank { "application/octet-stream" }
        var why: Throwable? = null
        // a kind of file that is turned away goes once more as plain bytes
        for (kind in listOf(mime, "application/octet-stream").distinct()) try {
            val id = send("/api/$org/upload", name, kind, f.bytes, org).let { it.str("file_uuid").ifBlank { it.str("uuid") } }
            if (id.isNotEmpty()) return "file_attachments" to JSONObject().put("file_uuid", id).put("file_name", name)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { why = e; if ((e as? Failed)?.code !in 400..499) break }
        try {
            val g = ask("POST", "/v1/code/sessions/$session/files/uploads", JSONObject(), org)
            val fs = g.str("filesystem_id"); val jwt = g.str("filestore_jwt"); val dir = g.str("upload_dir").trimEnd('/'); val mount = g.str("mount_dir").trimEnd('/')
            if (fs.isNotEmpty() && jwt.isNotEmpty() && dir.startsWith("/") && (mount == "/uploads" || mount.startsWith("/uploads/"))) {
                send("/v1/filestore/fs/createFile", name, mime, f.bytes, org, JSONObject().put("filesystem_id", fs).put("path", "$dir/$name").put("media_type", mime).toString(), jwt)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { app.booper.ui.Toast.makeText(Engine.appContext(), L("%s went into the session's storage; Claude may only see its name").format(name), app.booper.ui.Toast.LENGTH_LONG).show() }
                return "staged_files" to JSONObject().put("file_name", name).put("mount_path", "$mount/$name").put("size_bytes", f.bytes.size)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) {
            throw Failed((e as? Failed)?.code ?: 0, listOfNotNull(why?.message, e.message).distinct().joinToString(" · "))
        }
        throw why ?: Failed(0, L("Not sent"))
    }

    // ---------- the account
    suspend fun start() {
        if (org.isNotEmpty()) return
        // known from the last time: nothing waits for it, and it is looked up again beside the first questions
        val had = sp.getString("orgs", "").orEmpty().split(',').filter { it.isNotEmpty() }
        if (had.isNotEmpty()) {
            orgs = had.drop(1); org = had.first()
            scope.launch { runCatching { lookUp() } }
            return
        }
        lookUp()
    }
    private suspend fun lookUp() {
        val l = ask("GET", "/api/organizations", org = "").optJSONArray("data").objects()
        val chat = l.filter { "chat" in it.optJSONArray("capabilities").strings() }.ifEmpty { l }
        if (chat.isEmpty()) throw Failed(401, L("Claude wants you to sign in again"))
        orgs = chat.map { it.str("uuid") }
        val was = Store.account(accId)?.let { a -> val d = CompletableDeferred<String?>(); Engine.eval(a, "(/(?:^|; )lastActiveOrg=([^;]+)/.exec(document.cookie)||[])[1]||''") { d.complete(it) }; withTimeoutOrNull(4000) { d.await() }?.trim('"') }.orEmpty()
        org = was.takeIf { it in orgs } ?: orgs.first()
        sp.edit().putString("orgs", (listOf(org) + orgs).joinToString(",")).apply()
        runCatching { settings() }
    }

    private suspend fun settings() {
        val o = ask("GET", "/api/bootstrap/$org/app_start?growthbook_format=sdk&include_system_prompts=false&model_selector_surfaces=chat&model_selector_surfaces=code")
        me = o.optJSONObject("account").str("uuid")
        // "Account 2" says nothing about whose it is: the name on the account takes its place, one chosen here stays
        val who = o.optJSONObject("account").let { a -> a.str("display_name").ifBlank { a.str("full_name") }.ifBlank { a.str("email_address").substringBefore('@') } }
        val mine = Store.account(accId)
        if (who.isNotBlank() && mine != null && !mine.custom && !mine.name.endsWith("· $who")) Store.updateAccount(mine.copy(name = "Claude · $who"))
        fun options(a: JSONArray?) = a.objects().map { ClaudeOption(it.str("id"), it.str("name").ifBlank { it.str("id") }, it.str("description"), it.optBoolean("recommended")) }
        val m = HashMap<String, List<ClaudeModel>>()
        o.optJSONArray("model_selector_config").objects().forEach { c ->
            m[c.str("id")] = c.optJSONArray("models").objects().map { x ->
                val t = x.optJSONObject("thinking")
                ClaudeModel(x.str("id"), x.str("name").ifBlank { x.str("id") }, x.str("description"), x.str("section").let { it.isNotEmpty() && it != "main" }, x.optBoolean("disabled"), options(t?.optJSONArray("effort_options")), options(t?.optJSONArray("mode_options")))
            }.filter { it.id.isNotEmpty() }
        }
        if (m.isNotEmpty()) models = m
        // what was chosen in Claude's own apps, unless something was chosen here
        o.optJSONArray("model_selector_state").objects().forEach { s ->
            val k = s.str("id"); if (k != "chat" && k != "code") return@forEach
            if (model[k].isNullOrEmpty()) model = model + (k to s.str("model"))
            val t = s.optJSONObject("thinking")
            if (effort[k].isNullOrEmpty() && model[k] == s.str("model")) effort = effort + (k to t.str("effort"))
            if (k == "chat" && mode.isEmpty()) mode = t.str("mode")
        }
    }

    /** Runs [f] and keeps what went wrong for the screen. */
    fun run(f: suspend () -> Unit): Job = scope.launch {
        busy = true
        if (!Net.on) problem = L("You're offline")
        try { start(); f(); problem = "" } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { problem = e.message ?: L("Did not work") } finally { busy = false }
    }

    /**
     * When a chat was last changed. One that is not among the newest was not touched since the oldest of them: then [known], the time
     * it was last read for, still holds. Empty when it can not be told.
     */
    internal suspend fun changed(id: String, org: String, known: String, project: String = ""): String = try {
        if (project.isNotEmpty()) ask("GET", "/api/organizations/$org/projects/$project/conversations", org = org).optJSONArray("data").objects().firstOrNull { it.str("uuid") == id }.str("updated_at") else {
        val l = ask("GET", "/api/organizations/$org/chat_conversations?limit=15", org = org).optJSONArray("data").objects()
        l.firstOrNull { it.str("uuid") == id }.str("updated_at").ifEmpty { if (known.isNotEmpty() && l.size >= 15 && l.all { isoTime(it.str("updated_at")) > isoTime(known) }) known else "" } }
    } catch (e: Failed) { if (e.code in 400..499) "" else throw e }
    suspend fun loadChats() {
        val out = ArrayList<ClaudeRow>(); var err: Throwable? = null
        for (o in listOf(org) + (orgs - org)) try {
            ask("GET", "/api/organizations/$o/chat_conversations?limit=80", org = o).optJSONArray("data").objects().filter { !it.optBoolean("is_temporary") }.forEach { c ->
                out += ClaudeRow(c.str("uuid"), "chat", c.str("name").ifBlank { L("New chat") }, "", isoTime(c.str("updated_at")), if (c.str("live_status").isNotEmpty() && c.str("live_status") != "idle") "working" else "", c.optBoolean("unread"), c.str("model"), o, c.optBoolean("is_starred"))
            }
        } catch (e: Failed) { err = e }
        if (out.isEmpty()) err?.let { throw it }
        chats = out.distinctBy { it.id }.sortedByDescending { it.at }; shelve("chat", chats)
    }

    private fun row(s: JSONObject): ClaudeRow {
        val x = s.optJSONObject("external_metadata"); val sum = x?.optJSONObject("post_turn_summary") ?: s.optJSONObject("post_turn_summary")
        val task = x.str("task_summary").ifBlank { s.str("task_summary") }.takeIf { !it.startsWith("{") }.orEmpty()
        val full = s.optJSONObject("config")?.optJSONArray("sources").objects().firstOrNull().str("url").trimEnd('/').removeSuffix(".git").split('/').takeLast(2).joinToString("/")
        val repo = full.substringAfterLast('/')
        val state = s.str("status_bucket").ifBlank { if (s.str("worker_status").contains("processing", true) || s.str("worker_status").contains("running", true)) "working" else "" }.lowercase()
        val what = if (state == "working") task else sum.str("needs_action").ifBlank { sum.str("recent_action") }.ifBlank { task }
        return ClaudeRow(s.str("id"), "code", s.str("title").ifBlank { L("New session") }, listOf(repo, what).filter { it.isNotBlank() }.joinToString(" · "), isoTime(s.str("last_event_at").ifBlank { s.str("updated_at") }), state, s.optBoolean("unread"), s.optJSONObject("config").str("model"), org, repo = full)
    }
    /** [few]: only the newest are asked for, the others stay as they are known. */
    suspend fun loadSessions(few: Boolean = false) {
        // the list also carries what was archived: that stays out, as does what was archived from here
        val all = ask("GET", "/v1/code/sessions?limit=" + (if (few && sessions.isNotEmpty()) 20 else 80)).optJSONArray("data").objects(); val part = few && sessions.isNotEmpty()
        // brought back on the web or another phone: what the account says counts more than what was noted here, except right after archiving
        val back = all.filter { s -> s.str("archived_at").isEmpty() && listOf("status", "session_status").map { s.str(it) }.filter { it.isNotEmpty() }.let { l -> l.isNotEmpty() && l.none { it.contains("archived", true) } } &&
            System.currentTimeMillis() - (putAt[bare(s.str("id"))] ?: 0L) > 120_000L }.mapTo(HashSet()) { bare(it.str("id")) }
        val noted = sp.getStringSet("archived", emptySet()).orEmpty(); val gone = noted.filterTo(HashSet()) { bare(it) !in back }
        if (gone.size != noted.size) sp.edit().putStringSet("archived", gone).apply()
        val (put, open) = all
            .partition { s -> s.str("id") in gone || s.str("archived_at").isNotEmpty() || listOf("status", "session_status", "status_bucket").any { s.str(it).equals("archived", true) } }
        val told = all.mapTo(HashSet()) { bare(it.str("id")) }
        fun rest(l: List<ClaudeRow>) = if (part) l.filter { bare(it.id) !in told } else emptyList()
        sessions = (open.map(::row) + rest(sessions)).sortedByDescending { it.at }; shelve("code", sessions)
        shelved = (put.map(::row) + rest(shelved)).sortedByDescending { it.at }
    }
    private val putAt = ConcurrentHashMap<String, Long>()
    private fun bare(id: String) = id.removePrefix("cse_").removePrefix("session_")
    /** The session is open here, or still listened to. */
    fun listening(id: String) = talks.values.any { it.kind == "code" && bare(it.id) == bare(id) && it.listening }
    /** The conversation of this address is on the screen. */
    internal fun onScreen(address: String) = talks.values.any { it.visible && it.id.isNotEmpty() && address.endsWith(bare(it.id)) }
    fun looking(id: String) = talks.values.any { it.kind == "code" && bare(it.id) == bare(id) && it.visible }
    /** The last thing Claude said or asked in a session: its id and the words. Null while the last word is the user's. */
    suspend fun lastWords(id: String): Pair<String, String>? = lastWords(id, 3) ?: lastWords(id, 12) ?: lastWords(id, 40)
    private suspend fun lastWords(id: String, limit: Int): Pair<String, String>? {
        val l = ask("GET", "/v1/code/sessions/cse_${bare(id)}/events?limit=$limit&sort_order=desc", caps = "foreground_v1,sable_curlew_v1").optJSONArray("data").objects().map { it.optJSONObject("payload") ?: it }
        val closed = l.filter { it.str("type") == "control_response" }.map { it.optJSONObject("response").str("request_id") }
        for (p in l) {
            if (p.str("type") == "control_request" && p.str("request_id") !in closed) p.optJSONObject("request")?.takeIf { it.str("subtype") == "can_use_tool" }?.let { r ->
                val q = r.optJSONObject("input")?.optJSONArray("questions").objects().firstOrNull().str("question")
                return p.str("request_id") to q.ifBlank { L("Claude asks for permission") + ": " + r.str("title").ifBlank { r.str("description") }.ifBlank { r.str("tool_name") } }
            }
            if (p.str("parent_tool_use_id").isNotEmpty() || p.str("type") != "assistant") continue
            val c = p.optJSONObject("message")?.opt("content")
            val b = if (c is String) listOf(JSONObject().put("type", "text").put("text", c)) else (c as? JSONArray).objects()
            val n = b.indexOfLast { it.str("type") == "text" && it.str("text").isNotBlank() }
            if (n >= 0) return p.str("uuid") + n to b[n].str("text").trim()
        }
        return null
    }

    @Volatile private var duetLooked = 0L
    @Volatile private var duetRooms: List<ClaudeRow> = emptyList()
    suspend fun loadSpaces() {
        val found = LinkedHashMap<String, ClaudeRow>(); var err: Throwable? = null
        // the rooms may belong to another of the account's organizations, and Duet's own conversation is not always among the joined ones
        for (o in (listOf(org) + orgs).filter { it.isNotEmpty() }.distinct()) for (scope in listOf("scope=joined&", "")) try {
            val r = ask("GET", "/v1/code/channels?${scope}include_members=false&limit=50", org = o)
            (r.optJSONArray("data") ?: r.optJSONArray("channels") ?: r.optJSONArray("items")).objects().filter { it.str("id").isNotEmpty() && it.str("archived_at").isEmpty() }.forEach { c ->
                found.getOrPut(c.str("id")) { ClaudeRow(c.str("id"), "duet", c.str("name").ifBlank { "Claude Duet" }, c.str("topic"), isoTime(c.str("last_message_at").ifBlank { c.str("updated_at") }), if (c.optBoolean("has_working_session")) "working" else "", c.optBoolean("has_unread"), org = o) }
            }
        } catch (e: Failed) { err = e }
        // a whole page has to be opened for that: what it said is kept, and it is not opened again and again for nothing
        if (found.isEmpty()) {
            if (System.currentTimeMillis() - duetLooked > 30 * 60_000L) { duetLooked = System.currentTimeMillis(); duetPage().let { if (it.isNotEmpty()) duetRooms = it } }
            duetRooms.forEach { found[it.id] = it }
        }
        // Duet also works in sessions of its own, such as its inbox: they open here like any session
        runCatching { loadSessions() }
        sessions.filter { it.title.contains("duet", true) }.forEach { found[it.id] = it }
        if (found.isEmpty()) err?.let { throw it }
        spaces = found.values.sortedWith(compareByDescending<ClaudeRow> { it.title.contains("duet", true) }.thenByDescending { it.at })
    }
    // ---------- Duet's own page as a second way
    private fun learnt(what: String) = runCatching { JSONObject(app.booper.data.Extra.text("duet_${what}_$accId")) }.getOrNull()
    /** How Duet's page itself asked and was answered: from then on Booper asks the same way. */
    private fun learn(o: JSONObject) {
        o.optJSONObject("heads")?.takeIf { it.length() > 0 }?.let { app.booper.data.Extra.put("duet_heads_$accId", it.toString()) }
        o.optJSONObject("shape")?.let { s -> val keep = JSONObject()
            // only what says nothing about the message itself
            s.keys().forEach { k -> val v = s.opt(k); if (v is Boolean && !k.startsWith("only_") && k != "awaited_on_voice_call" || k == "sender_timezone") keep.put(k, v) }
            s.str("client_message_id").let { keep.put("client_message_id", if (Regex("[0-9a-fA-F-]{36}").matches(it)) "" else it.replace(Regex("[0-9a-fA-F-]{36}$"), "").takeIf { p -> p != it }.orEmpty()) }
            app.booper.data.Extra.put("duet_shape_$accId", keep.toString()) }
    }
    /** The fields of a message as the page sends them; null while it was not seen sending. */
    internal fun duetShape() = learnt("shape")
    private val pageOnce = kotlinx.coroutines.sync.Mutex()
    /** The tasks as Duet's page was told them; empty when it was told nothing. */
    internal suspend fun duetTasks(room: String): List<JSONObject> = pageOnce.withLock {
        val out = ArrayList<JSONObject>()
        runCatching { Engine.aside(accId, "https://claude.ai/duet/$room", Engine.asset("js/duetpage.js")) { js -> withTimeoutOrNull(30_000) {
            var calm = 0
            while (calm < 3) { delay(1000); val s = js("window.__duet?__duet.state():''")?.takeIf { it.startsWith("{") }?.let { JSONObject(it) } ?: continue; if (s.optInt("threads") > 0) { calm++; learn(s) } }
            js("__duet.list()")?.let { JSONArray(it) }.objects().let { out += it }
        } } }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        out
    }
    /** Writes a message into the box of Duet's page and sends it there. True once it is out, false when it certainly is not. */
    internal suspend fun duetWrite(room: String, text: String): Boolean = pageOnce.withLock {
        var pressed = false; var out = false; var refused = false
        runCatching { Engine.aside(accId, "https://claude.ai/duet/$room", Engine.asset("js/duetpage.js")) { js ->
            if (withTimeoutOrNull(35_000) { while (js("window.__duet?__duet.ready():''") != "y") delay(500); delay(700); true } != true) return@aside
            // the page may have put an unsent draft of its own there: only exactly this text goes out
            if (js("__duet.write(${JSONObject.quote(text)})") != "y") return@aside
            delay(300); pressed = true; js("__duet.press()")
            for (i in 0 until 60) {
                delay(350); val s = js("__duet.state()")?.let { JSONObject(it) } ?: continue
                val r = s.optJSONObject("sent")
                if (r != null) { if (r.optInt("status") in 200..299) { out = true; learn(s) } else if (r.optInt("status") >= 400) refused = true; if (out || refused) break }
            }
        } }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        // pressed and heard nothing of it: it may be out, a second one would be worse than looking
        if (pressed && !out && !refused) throw Failed(0, L("Duet's page did not say whether the message went out. Look before you send it again."))
        out
    }
    /** Duet's own page knows its rooms: from its side bar, and from what it asked Claude for. Opening it starts nothing. */
    private suspend fun duetPage(): List<ClaudeRow> {
        val out = LinkedHashMap<String, ClaudeRow>(); var calm = 0
        runCatching { Engine.aside(accId, "https://claude.ai/duet") { js -> withTimeoutOrNull(25_000) {
            while (calm < 3) {
                delay(1000)
                val t = js(DUET) ?: continue
                val a = runCatching { JSONArray(t) }.getOrNull().objects(); val had = out.size
                a.forEach { o -> val id = o.str("id"); if (id.isNotEmpty() && (id !in out || out.getValue(id).title == "Claude Duet")) out[id] = ClaudeRow(id, "duet", o.str("name").ifBlank { "Claude Duet" }, "", 0, org = o.str("org").ifBlank { org }) }
                calm = if (out.isNotEmpty() && out.size == had) calm + 1 else 0
            }
        } } }
        return out.values.toList()
    }

    /** [room]: also what this Duet conversation has used; [from]: the organization it belongs to. */
    suspend fun loadUsage(room: String = "", from: String = "") {
        val of = from.ifEmpty { org }
        val u = ask("GET", "/api/organizations/$of/usage?skip_spend=1", null, of)
        fun at(o: JSONObject, k: String) = isoTime(o.str(k))
        var l = u.optJSONArray("limits").objects().map { x ->
            val s = x.optJSONObject("scope")
            val n = when (x.str("kind").lowercase()) { "session" -> L("Current session"); "weekly_all" -> L("All models") + " · " + L("weekly"); else -> (s?.optJSONObject("model").str("display_name").ifBlank { s?.optJSONObject("surface").str("display_name") }.ifBlank { L("Other") }) + " · " + L("weekly") }
            ClaudeLimit(n, x.optDouble("percent", 0.0).toInt(), at(x, "resets_at"), x.str("severity").lowercase().let { it == "warning" || it == "critical" })
        }
        // the older form of the same answer
        if (l.isEmpty()) l = listOf("five_hour" to L("Current session"), "seven_day" to L("All models") + " · " + L("weekly"), "seven_day_opus" to "Opus · " + L("weekly"), "seven_day_sonnet" to "Sonnet · " + L("weekly")).mapNotNull { (k, n) ->
            u.optJSONObject(k)?.let { ClaudeLimit(n, it.optDouble("utilization", 0.0).toInt(), at(it, "resets_at"), it.optDouble("utilization", 0.0) >= 80) } }
        limits = l
        try {
            val c = ask("GET", "/api/organizations/$of/prepaid/credits", null, of)
            fun live(k: String) = c.optJSONArray(k).objects().filter { isoTime(it.str("expires_at")).let { t -> t == 0L || t > System.currentTimeMillis() } }
            credits = live("tranches").groupBy { it.str("currency") }.map { (cur, t) -> "%.2f %s".format(t.sumOf { it.optLong("remaining_amount_minor_units") } / 100.0, cur.uppercase()) }.joinToString(" + ")
            gifts = live("promo_tranches").map { ClaudeGift(it.optLong("remaining_amount_minor_units"), it.optLong("granted_amount_minor_units"), it.str("currency").uppercase(), isoTime(it.str("expires_at"))) }.filter { it.left > 0 || it.given > 0 }.sortedBy { if (it.ends == 0L) Long.MAX_VALUE else it.ends }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { }
        if (room.isNotEmpty()) try {
            val t = ask("GET", "/v1/code/channels/$room/usage?top_limit=1", null, of)
            duetSpent = (t.optJSONObject("totals")?.optLong("total_tokens") ?: 0L) to t.optInt("session_count")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { }
    }

    /** "" not asked, "looking", "yes" one is waiting, "no", "unknown" the page could not be read, "using". */
    var reset by mutableStateOf("")
        private set
    private var resetSeen = 0L
    private val usagePage = "https://claude.ai/settings/usage"

    @Volatile private var lookingReset = false
    suspend fun lookReset(again: Boolean = false) {
        if (lookingReset || reset == "using") return
        // what was found is kept over restarts: an answer holds for a day, and for an hour while a limit is used up
        if (resetSeen == 0L) app.booper.data.Extra.text("reset_$accId").split('|').takeIf { it.size == 2 }?.let { (what, at) -> reset = what; resetSeen = at.toLongOrNull() ?: 0L }
        if (!again && reset.isNotEmpty() && System.currentTimeMillis() - resetSeen < if (reset != "yes" && limits.any { it.percent >= 100 }) 3_600_000 else 24 * 3_600_000) return
        // an answer that is there stays on the screen meanwhile
        lookingReset = true
        if (reset.isEmpty()) reset = "looking"
        // never left turning: the page gets half a minute, then it can be tried again with a tap
        val now = try { withTimeoutOrNull(30_000L) {
            Engine.aside(accId, usagePage) { js ->
                var seen = 0; var found = ""
                for (i in 0 until 30) {
                    delay(1000)
                    when (js(LOOK)) { "yes" -> { found = "yes" }; "page" -> seen++ }
                    // the button may come a little after the meters
                    if (found == "yes" || seen >= 6) break
                }
                found.ifEmpty { if (seen > 0) "no" else "unknown" }
            }
        } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { null } finally { lookingReset = false; if (reset == "looking") reset = "unknown" }
        // a page that could not be read does not take back what was known
        if (now != null && now != "unknown" || reset != "yes") reset = now ?: "unknown"
        resetSeen = System.currentTimeMillis()
        app.booper.data.Extra.put("reset_$accId", "$reset|$resetSeen")
    }

    /** Uses the saved reset; true when the page no longer offers it afterwards. */
    suspend fun useReset(): Boolean {
        reset = "using"
        val done = runCatching { withTimeoutOrNull(60_000L) {
            Engine.aside(accId, usagePage) { js ->
                var pressed = false
                for (i in 0 until 30) { delay(1000); if (js(PRESS) == "pressed") { pressed = true; break } }
                if (!pressed) return@aside false
                for (i in 0 until 8) { delay(700); if (js(AGREE) == "agreed") break }
                delay(4000)
                js(LOOK) != "yes"
            }
        } }.getOrNull() == true
        reset = ""; runCatching { loadUsage() }; lookReset(true)
        return done && reset != "yes"
    }

    // ---------- projects
    var projects by mutableStateOf<List<ClaudeProject>>(emptyList())
        private set
    var showProjects by mutableStateOf(sp.getBoolean("projects", false))
        private set
    /** The project whose sheet is up. */
    var opened by mutableStateOf<ClaudeProject?>(null)
    fun offerProjects(on: Boolean) { showProjects = on; sp.edit().putBoolean("projects", on).apply() }
    suspend fun loadProjects() {
        val out = ArrayList<Pair<Long, ClaudeProject>>(); var err: Throwable? = null
        for (o in listOf(org) + (orgs - org)) try {
            ask("GET", "/api/organizations/$o/projects", org = o).optJSONArray("data").objects().filter { it.str("archived_at").isEmpty() }
                .forEach { out += isoTime(it.str("updated_at")) to ClaudeProject(it.str("uuid"), it.str("name"), it.str("description"), o) }
        } catch (e: Failed) { err = e }
        if (out.isEmpty()) err?.let { throw it }
        projects = out.sortedByDescending { it.first }.map { it.second }.distinctBy { it.id }
    }
    suspend fun instructions(p: ClaudeProject): String = ask("GET", "/api/organizations/${p.org}/projects/${p.id}", org = p.org).str("prompt_template")
    suspend fun saveProject(p: ClaudeProject, name: String, about: String, rules: String) {
        ask("PUT", "/api/organizations/${p.org}/projects/${p.id}", JSONObject().put("name", name).put("description", about).put("prompt_template", rules), p.org)
    }
    suspend fun projectChats(p: ClaudeProject): List<ClaudeRow> = ask("GET", "/api/organizations/${p.org}/projects/${p.id}/conversations", org = p.org).optJSONArray("data").objects()
        .map { c -> ClaudeRow(c.str("uuid"), "chat", c.str("name").ifBlank { L("New chat") }, "", isoTime(c.str("updated_at")), "", false, org = p.org) }.sortedByDescending { it.at }

    suspend fun loadPlaces() {
        environments = ask("GET", "/v1/environment_providers/private/organizations/$org/environments").optJSONArray("environments").objects()
            .filter { it.optBoolean("can_start_sessions", true) && it.str("state").let { s -> s.isEmpty() || s.equals("active", true) } }
            .map { ClaudeOption(it.str("environment_id"), it.str("name"), it.str("kind"), it.optBoolean("is_ccr_default")) }.sortedByDescending { it.best }
        repos = ask("GET", "/api/organizations/$org/code/repos/all?page=1&per_page=100&sort=full_name&skip_status=true&paging=auto").optJSONArray("repos").objects().mapNotNull { r ->
            val x = r.optJSONObject("repo") ?: r
            val owner = x.optJSONObject("owner").str("login"); if (owner.isEmpty()) return@mapNotNull null
            ClaudeRepo(owner, x.str("name"), x.str("default_branch"), x.str("sourceUrl").ifBlank { "https://github.com/$owner/${x.str("name")}" })
        }
    }
    suspend fun branches(r: ClaudeRepo): List<String> = ask("GET", "/api/github/organizations/$org/github/${r.owner}/${r.name}/branches").let { o ->
        val a = o.optJSONArray("branches") ?: o.optJSONArray("data"); a.objects().map { it.str("name") }.ifEmpty { a.strings() }.filter { it.isNotBlank() && !it.startsWith("{") } }

    fun thinking() = JSONObject().apply { effort["chat"].orEmpty().let { if (it.isNotEmpty()) put("effort", it) }; if (mode.isNotEmpty()) put("thinking_mode", mode) }

    /** Makes a chat and returns its id. */
    suspend fun newChat(temp: Boolean = false, project: String = "", at: String = org): String {
        val id = UUID.randomUUID().toString()
        val b = JSONObject().put("uuid", id).put("name", "").put("include_conversation_preferences", true)
        // incognito: Claude keeps it out of the history and out of its memory
        if (temp) b.put("is_temporary", true)
        model["chat"].orEmpty().let { if (it.isNotEmpty()) b.put("model", it) }
        if (project.isNotEmpty()) b.put("project_uuid", project)
        ask("POST", "/api/organizations/$at/chat_conversations", b, at)
        return id
    }

    suspend fun newSession(text: String, pics: List<ClaudeFile>, env: String, repo: ClaudeRepo?, branch: String): String {
        val c = JSONObject().put("sources", JSONArray()).put("outcomes", JSONArray())
        if (repo != null) {
            c.getJSONArray("sources").put(JSONObject().put("type", "git_repository").put("url", repo.url).apply { if (branch.isNotBlank()) put("revision", branch) })
            val name = "claude/" + text.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(28).trim('-').ifBlank { "booper" } + "-" + UUID.randomUUID().toString().take(5)
            c.getJSONArray("outcomes").put(JSONObject().put("type", "git_repository").put("git_info", JSONObject().put("type", "github").put("repo", repo.full).put("branches", JSONArray().put(name))))
        }
        model["code"].orEmpty().let { if (it.isNotEmpty()) c.put("model", it) }
        effort["code"].orEmpty().let { if (it.isNotEmpty()) c.put("effort_level", it) }
        if (permission.isNotEmpty()) c.put("permission_mode", permission)
        val b = JSONObject().put("title", text.lineSequence().first().take(60).ifBlank { L("New session") }).put("title_generated", true).put("environment_id", env).put("config", c)
            .put("events", JSONArray().put(JSONObject().put("payload", userEvent(text, pics, ""))))
        val o = ask("POST", "/v1/code/sessions", b)
        return (o.optJSONObject("session") ?: o).str("id").ifBlank { throw Failed(0, L("Did not work")) }
    }

    fun userEvent(text: String, pics: List<ClaudeFile>, session: String): JSONObject {
        val content: Any = if (pics.isEmpty()) text else JSONArray().apply {
            pics.forEach { p ->
                if (p.mime.startsWith("image/")) put(JSONObject().put("type", "image").put("source", JSONObject().put("type", "base64").put("media_type", p.mime).put("data", Base64.encodeToString(p.bytes, Base64.NO_WRAP))))
                else put(JSONObject().put("type", "text").put("text", "File ${p.name}:\n\n" + String(p.bytes)))
            }
            if (text.isNotBlank()) put(JSONObject().put("type", "text").put("text", text))
        }
        return JSONObject().put("type", "user").put("uuid", UUID.randomUUID().toString()).put("session_id", session).put("parent_tool_use_id", JSONObject.NULL).put("message", JSONObject().put("role", "user").put("content", content))
    }

    suspend fun upload(chat: String, org: String, f: ClaudeFile): String =
        send("/api/organizations/$org/conversations/$chat/wiggle/upload-file", f.name, f.mime, f.bytes, org).let { it.str("file_uuid").ifBlank { it.str("uuid") }.ifBlank { it.optJSONObject("file").str("file_uuid") } }.ifBlank { throw Failed(0, L("Not sent")) }

    suspend fun rename(r: ClaudeRow, title: String) {
        if (r.kind == "code") ask("PUT", "/v1/code/sessions/${r.id}", JSONObject().put("title", title)) else ask("PUT", "/api/organizations/${r.org}/chat_conversations/${r.id}", JSONObject().put("name", title), r.org)
        chats = chats.map { if (it.id == r.id) it.copy(title = title) else it }; sessions = sessions.map { if (it.id == r.id) it.copy(title = title) else it }
    }
    suspend fun delete(r: ClaudeRow) {
        if (r.kind == "code") ask("DELETE", "/v1/code/sessions/${r.id}") else ask("DELETE", "/api/organizations/${r.org}/chat_conversations/${r.id}", null, r.org)
        chats = chats.filter { it.id != r.id }; sessions = sessions.filter { it.id != r.id }; shelve("chat", chats); shelve("code", sessions)
    }
    suspend fun archive(r: ClaudeRow) {
        // the list names a session "cse_…", a screen opened from elsewhere may name it "session_…"
        val id = if (r.id.startsWith("session_")) "cse_" + r.id.removePrefix("session_") else r.id
        ask("POST", "/v1/code/sessions/$id/archive", JSONObject()); putAt[bare(id)] = System.currentTimeMillis()
        sp.edit().putStringSet("archived", sp.getStringSet("archived", emptySet()).orEmpty() + id + r.id).apply()
        sessions = sessions.filter { it.id != r.id && it.id != id }
        shelved = listOf(r) + shelved.filter { it.id != r.id && it.id != id }
    }
    suspend fun unarchive(r: ClaudeRow) {
        val id = if (r.id.startsWith("session_")) "cse_" + r.id.removePrefix("session_") else r.id
        try { ask("POST", "/v1/code/sessions/$id/unarchive", JSONObject()) }
        catch (e: Failed) {
            // "from active to active": it is back already, only the note on this phone was old. Else the other address of the same session
            if (!Regex("from\\s+\"?active\"?\\s+to\\s+\"?active").containsMatchIn(e.message.orEmpty())) runCatching { ask("POST", "/v1/sessions/session_" + bare(id) + "/unarchive", JSONObject()) }.getOrElse { throw e }
        }
        putAt.remove(bare(id))
        val names = sp.getStringSet("archived", emptySet()).orEmpty()
        sp.edit().putStringSet("archived", names.filter { bare(it) != bare(id) }.toSet()).apply()
        shelved = shelved.filter { bare(it.id) != bare(id) }
        if (sessions.none { bare(it.id) == bare(id) }) sessions = listOf(r) + sessions
        runCatching { loadSessions() }
    }
    fun isShelved(id: String) = shelved.any { bare(it.id) == bare(id) } || sp.getStringSet("archived", emptySet()).orEmpty().any { bare(it) == bare(id) }
    /** What is written into an archived session brings it back first. */
    suspend fun wakeSession(r: ClaudeRow): Boolean = runCatching { unarchive(r) }.isSuccess
    private val talks = ConcurrentHashMap<String, ClaudeTalk>()

    // ---------- the lists as they were the last time: shown at once, and asked for anew behind them
    private val written = ConcurrentHashMap<String, Int>()
    private fun shelve(what: String, l: List<ClaudeRow>) {
        val few = l.take(120); if (written.put(what, few.hashCode()) == few.hashCode()) return
        scope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { TalkShelf.keep(accId, "list|$what", JSONArray(few.map { r -> JSONObject().put("id", r.id).put("kind", r.kind).put("title", r.title).put("sub", r.sub).put("at", r.at)
            .put("unread", r.unread).put("model", r.model).put("org", r.org).put("star", r.star).put("repo", r.repo) }).toString()) } }
    }
    private fun shelfOf(what: String): List<ClaudeRow> = runCatching { JSONArray(TalkShelf.read(accId, "list|$what").ifEmpty { "[]" }).objects().map { o ->
        // whether one is at work now is not known yet
        ClaudeRow(o.str("id"), o.str("kind"), o.str("title"), o.str("sub"), o.optLong("at"), "", o.optBoolean("unread"), o.str("model"), o.str("org"), o.optBoolean("star"), o.str("repo")) } }.getOrDefault(emptyList())
    init { scope.launch {
        val (c, s) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { shelfOf("chat") to shelfOf("code") }
        if (chats.isEmpty()) chats = c
        if (sessions.isEmpty()) sessions = s
    } }
    /** New ones by their screen: looking at a picture in between must not lose them. */
    private val begun = LinkedHashMap<Long, ClaudeTalk>()
    /** The same conversation again while its answer is still being written. */
    fun talk(id: String, kind: String, org: String, temp: Boolean = false, no: Long = 0): ClaudeTalk = if (id.isEmpty()) begun.getOrPut(no) { ClaudeTalk(this, "", kind, org, temp) }.also { while (begun.size > 8) begun.remove(begun.keys.first()) }
        else "$kind|$id".let { k -> usedAt[k] = android.os.SystemClock.uptimeMillis(); talks[k] ?: ClaudeTalk(this, id, kind, org).let { talks.putIfAbsent(k, it) ?: it }.also { trim() } }
    fun keep(t: ClaudeTalk) { if (t.id.isNotEmpty() && !t.temp) { val k = "${t.kind}|${t.id}"; usedAt[k] = android.os.SystemClock.uptimeMillis(); talks[k] = t; trim() } }
    private val usedAt = ConcurrentHashMap<String, Long>()
    /**
     * Every conversation that was ever opened stayed in memory with all its pictures, files and the events of its sessions: swiping through
     * a few dozen filled the whole 512 MB. Only the last few are held; one that comes back is read again from what was kept on the phone.
     */
    private fun trim() {
        // with memory running short only what is on the screen or at work stays
        val r = Runtime.getRuntime(); val keep = if (r.totalMemory() - r.freeMemory() > r.maxMemory() * 6 / 10) 1 else KEEP
        if (talks.size <= keep) return
        talks.entries.filter { (_, t) -> !t.visible && !t.working && !t.listening }.sortedBy { usedAt[it.key] ?: 0L }.take(talks.size - keep)
            .forEach { (k, t) -> if (talks.remove(k, t)) usedAt.remove(k) }
    }
    private val KEEP = 8
    /** Conversations being worked on that are not in front of somebody's eyes. */
    internal fun atWork(): List<AiLive.Now> {
        val t = (talks.values + synchronized(begun) { begun.values.toList() }).distinct().filter { it.working && !it.temp && it.id.isNotEmpty() && (it.kind == "chat" || it.listening) }
        val open = t.map { bare(it.id) }.toSet()
        return t.filter { !(it.visible && Engine.front.value > 0) }.map { AiLive.Now(accId + "|" + it.address, it.title.ifBlank { if (it.kind == "duet") "Claude Duet" else "Claude" }, it.doing, it.since) } +
            sessions.filter { it.state == "working" && bare(it.id) !in open && !(looking(it.id) && Engine.front.value > 0) }.map { AiLive.Now(accId + "|/code/session_" + bare(it.id), it.title, "", 0L) }
    }
    fun orgsFor(first: String) = (listOf(first, org) + orgs).filter { it.isNotEmpty() }.distinct()
    fun zone(): String = TimeZone.getDefault().id
}

class ClaudeFile(val name: String, val mime: String, val bytes: ByteArray)

/** A window of the browser Claude works in, in the session [session]. */
data class ClaudeWindow(val session: String, val name: String, val host: String)

/** The fields of a message in the protobuf form; those of one number keep the last. */
private fun protoFields(b: ByteArray): Map<Int, ByteArray>? {
    val out = HashMap<Int, ByteArray>(); var i = 0
    fun num(): Long { var r = 0L; var s = 0; while (true) { if (i >= b.size || s > 63) throw IndexOutOfBoundsException(); val x = b[i++].toInt(); r = r or ((x and 127).toLong() shl s); if (x >= 0) return r; s += 7 } }
    return try {
        while (i < b.size) { val k = num(); val n = (k ushr 3).toInt()
            when ((k and 7).toInt()) { 0 -> num(); 1 -> i += 8; 5 -> i += 4
                2 -> { val l = num(); if (l < 0 || l > b.size - i) return null; out[n] = b.copyOfRange(i, i + l.toInt()); i += l.toInt() }
                else -> return null } }
        out
    } catch (e: IndexOutOfBoundsException) { null }
}
/** The picture in what the browser's line brought, and the page's address. */
internal fun browserPicture(b: ByteArray): Pair<ByteArray, String>? {
    val f = protoFields(b)?.get(2)?.let(::protoFields) ?: return null
    val pic = f[1]?.takeIf { it.isNotEmpty() } ?: return null
    return pic to listOf(5, 4).map { f[it]?.toString(Charsets.UTF_8).orEmpty() }.let { l -> l.firstOrNull { it.startsWith("http") } ?: l.last() }
}

/** Credits given as a present, in hundredths of [money]. */
data class ClaudeGift(val left: Long, val given: Long, val money: String, val ends: Long)
