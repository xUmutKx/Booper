package app.booper.engine

import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.data.Account
import app.booper.data.Network
import app.booper.data.Store
import app.booper.data.strings
import app.booper.ui.L
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class AiRow(val id: String, val title: String, val at: Long, val star: Boolean)
/** Icon names that older lists took along with a title. */
fun aiTitle(t: String) = t.replace(Regex("\\s*\\b(more_vert|more_horiz|push_pin)\\b\\s*"), " ").trim()
/** Something else of the side bar: project, gem or notebook (one writes there too), or a plain page. */
data class AiPlace(val kind: String, val title: String, val path: String, val id: String)
data class AiTurn(val id: String, val me: Boolean, val text: String, val images: List<String> = emptyList(), val files: List<String> = emptyList(), val waiting: Boolean = false, val failed: Boolean = false, val live: Boolean = false,
    /** What only the page itself can show: titles of canvases, quizzes and the like in this answer. */
    val cards: List<String> = emptyList())
class AiOption(val text: String, val pic: String = "", val mark: String = "", val why: String = "", val off: Boolean = false)
/** A question of the assistant with answers to choose from. */
class AiAsked(val q: String, val multi: Boolean, val options: List<AiOption>, val own: Boolean, val hint: String, val upload: Boolean)
class AiQuiz(val title: String, val step: String, val q: String, val options: List<AiOption>, val hint: String, val rest: String, val acts: List<String>)
data class AiChoice(val id: String, val name: String, val about: String, val on: Boolean)

/** What the page itself reported; [code] tells whether another try makes sense. */
class AiError(val code: String, text: String) : IOException(text)

/** ChatGPT or Gemini with the account that is signed in on its hidden page. The page does the asking, Booper only shows it. */
class PageAi private constructor(val accId: String) {
    companion object {
        private val all = ConcurrentHashMap<String, PageAi>()
        fun of(accId: String) = all.getOrPut(accId) { PageAi(accId) }
        fun drop(accId: String) { all.remove(accId); sp(accId).edit().clear().apply() }
        fun has(n: Network?) = n == Network.CHATGPT_WEB || n == Network.GEMINI_WEB
        private val waits = ConcurrentHashMap<Int, CompletableDeferred<JSONObject>>()
        private val count = AtomicInteger()
        private val bridge by lazy { Engine.asset("js/aibridge.js") }
        private fun sp(accId: String) = Engine.appContext().getSharedPreferences("pageai_$accId", 0)
        /** Called by the page, on its own thread. */
        fun hear(json: String) { val o = JSONObject(json); waits.remove(o.optInt("no"))?.complete(o) }

        /** The conversation behind a chat of the inbox. */
        fun path(id: String): String? = Regex("^/(?:u/\\d+/)?(?:c|app)/([\\w-]{8,})").find(id)?.groupValues?.get(1)
    }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val account: Account? get() = Store.account(accId)
    val gem get() = account?.network == Network.GEMINI_WEB
    val name get() = if (gem) "Gemini" else "ChatGPT"

    var rows by mutableStateOf(runCatching { rowsOf(JSONArray(Safe.unlock(sp(accId).getString("rows", "").orEmpty()))) }.getOrDefault(emptyList()))
    var more by mutableStateOf(false)
    var places by mutableStateOf<List<AiPlace>>(emptyList())
    var models by mutableStateOf<List<AiChoice>>(emptyList())
    var tools by mutableStateOf<List<String>>(emptyList())
    var busy by mutableStateOf(false)
    var problem by mutableStateOf("")

    /** The page shows one conversation at a time: whoever needs it waits here. */
    internal val page = Mutex()
    internal var holder: AiTalk? = null
    internal var following: Job? = null

    // ---------- asking the page
    private suspend fun js(code: String): String? {
        val acc = account ?: throw IOException(L("Account not connected"))
        val d = CompletableDeferred<String?>()
        Engine.eval(acc, code) { d.complete(it) }
        return withTimeoutOrNull(8000) { d.await() }?.takeIf { it != "null" }?.let { r -> runCatching { JSONTokener(r).nextValue() as? String }.getOrNull() ?: r }
    }
    /** Holds while the page is closed because Booper is out of sight. */
    internal suspend fun ready0() { Store.account(accId)?.let { Rest.until(it.network.id) } }
    internal suspend fun ready() {
        Store.account(accId)?.let { Rest.until(it.network.id) }
        val ok = withTimeoutOrNull(40_000) {
            while (js("(function(){if(window.__booperOld||!/^(chatgpt\\.com|gemini\\.google\\.com)$/.test(location.hostname)||!document.body||document.readyState==='loading'||!window.BooperNative)return '';if(!window.__bai){\n$bridge\n}return 'y'})()") != "y") delay(400)
            true
        }
        if (ok != true) throw if (account?.loggedIn == true) AiError("away", L("The page did not answer")) else AiError("signed out", L("Login required"))
    }
    /** Right away; empty when the page is just being loaded. */
    internal suspend fun now(code: String): String = js("window.__bai?String(__bai.$code):''").orEmpty()
    internal suspend fun call(name: String, args: JSONObject = JSONObject(), ms: Long = 30_000): Any? {
        ready()
        val no = count.incrementAndGet(); val d = CompletableDeferred<JSONObject>(); waits[no] = d
        try {
            if (now("run($no,${JSONObject.quote(name)},$args)") != "true") throw AiError("away", L("The page did not answer"))
            val o = withTimeoutOrNull(ms) { d.await() } ?: throw AiError("late", L("The page did not answer"))
            if (o.has("err")) throw o.optString("err").let { AiError(it, words(it)) }
            return o.opt("v")?.takeIf { it != JSONObject.NULL }
        } finally { waits.remove(no) }
    }
    internal suspend fun snap(n: Int): JSONObject? = now("snap($n)").takeIf { it.startsWith("{") }?.let { JSONObject(it) }

    /** Loads the page from scratch; what was on it is not asked any more. */
    internal suspend fun renew() {
        val acc = account ?: return
        holder = null
        js("window.__booperOld=1;''"); Engine.home(acc); delay(600)
    }

    /** What is said when the site wants to see a person first. */
    val human get() = L("%s wants to check that you are a person. Open its page, tick the box, then come back.").format(name)
    fun passed() { problem = ""; holder = null }
    private fun words(e: String) = when {
        e == "signed out" || e == "HTTP 401" -> L("Login required")
        e == "human" || e == "HTTP 403" -> human
        e == "no box" -> L("The page has no message box at the moment")
        e == "file not taken" -> L("The file was not taken")
        e == "no temporary chat" -> L("This account offers no temporary chat")
        e == "not sent" -> L("Not sent")
        e == "no menu" || e == "not in the list" -> L("Not possible on this page right now")
        e == "HTTP 429" -> L("Too many requests, try again later")
        e.startsWith("HTTP 5") -> L("%s has a problem of its own right now, try again later").format(name)
        e == "gone" -> L("%s no longer has this file").format(name)
        "Failed to fetch" in e || "NetworkError" in e -> L("No connection to the site")
        // the page's own programming errors help nobody
        Regex("undefined|null|not a function|Unexpected token|JSON|TypeError|SyntaxError").containsMatchIn(e) -> L("Did not work")
        else -> e
    }
    /** A file ChatGPT made, by the address the page's bridge gave it in the answer. */
    internal suspend fun made(address: String): ByteArray {
        val u = android.net.Uri.parse(address)
        val o = call("made", JSONObject().put("conv", u.getQueryParameter("c")).put("msg", u.getQueryParameter("m")).put("path", u.getQueryParameter("p")), 180_000) as? JSONObject ?: throw IOException(L("Did not work"))
        o.optString("data").substringAfter(',', "").takeIf { it.isNotEmpty() }?.let { return android.util.Base64.decode(it, android.util.Base64.DEFAULT) }
        // too large to hand over in one piece
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            val f = java.io.File(Engine.appContext().cacheDir, "made" + System.nanoTime())
            try { Signed.get(accId, o.optString("url"), f, "https://chatgpt.com/")?.takeIf { it.mime != "text/html" || u.getQueryParameter("p").orEmpty().endsWith("html") }?.file?.readBytes() ?: throw IOException(L("Download failed")) } finally { f.delete() }
        }
    }
    internal fun fail(e: Throwable) = e.message?.ifBlank { null } ?: L("Did not work")
    fun run(f: suspend () -> Unit): Job = scope.launch {
        busy = true
        try { f(); problem = "" } catch (e: CancellationException) { throw e } catch (e: Throwable) { problem = fail(e) } finally { busy = false }
    }

    // ---------- the side bar
    private fun rowsOf(a: JSONArray?): List<AiRow> = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map { AiRow(it.optString("id"), aiTitle(it.optString("title")), it.optLong("at"), it.optBoolean("star")) }.filter { it.id.isNotEmpty() }
    private fun keep() { val now = rows.take(100); scope.launch(Dispatchers.IO) { sp(accId).edit().putString("rows", Safe.lock(JSONArray(now.map { JSONObject().put("id", it.id).put("title", it.title).put("at", it.at).put("star", it.star) }).toString())).apply() } }

    private var loadedAt = -1_000_000L
    /** How long ago the list was asked for: coming back from a conversation does not ask again at once. */
    fun age() = android.os.SystemClock.elapsedRealtime() - loadedAt
    suspend fun load() = quietly({ it.message == human }) { loadNow(); loadedAt = android.os.SystemClock.elapsedRealtime() }
    private suspend fun loadNow() {
        val o = call("list") as? JSONObject ?: return
        val l = rowsOf(o.optJSONArray("rows"))
        // what was already loaded further down stays
        rows = if (l.isEmpty() && !o.optBoolean("more")) l else l.mapTo(HashSet()) { it.id }.let { ids -> l + rows.drop(l.size).filter { it.id !in ids } }
        more = o.optBoolean("more"); keep()
        if (places.isEmpty()) runCatching { loadPlaces() }
        val a = account
        if (a != null && !a.custom && !a.name.contains('@')) runCatching {
            val me = (call("me") as? JSONObject)?.optString("name").orEmpty()
            if (me.isNotBlank()) Store.account(accId)?.let { Store.updateAccount(it.copy(name = "$name · $me")) }
        }
    }
    private suspend fun loadPlaces() {
        val a = call("places") as? JSONArray ?: return
        places = (0 until a.length()).map { a.getJSONObject(it) }.map { AiPlace(it.optString("kind"), it.optString("title").replace(Regex("^(features|image_create|schedule|school|notebook|add_2|more_horiz)\\s+"), ""), it.optString("path"), it.optString("id")) }
    }
    suspend fun next() {
        if (!more) return
        val o = call("list", JSONObject().put("from", rows.size)) as? JSONObject ?: return
        val l = rowsOf(o.optJSONArray("rows")); val had = rows.size
        val known = rows.mapTo(HashSet()) { it.id }
        rows = rows + l.filter { known.add(it.id) }
        more = o.optBoolean("more") && rows.size > had; keep()
    }
    suspend fun find(q: String): List<AiRow> = rowsOf((call("find", JSONObject().put("q", q)) as? JSONObject)?.optJSONArray("rows"))
    /** The conversations of a project. */
    suspend fun inside(p: AiPlace): List<AiRow> = if (gem || p.id.isEmpty()) emptyList() else rowsOf((call("inside", JSONObject().put("id", p.id)) as? JSONObject)?.optJSONArray("rows"))
    suspend fun rename(r: AiRow, title: String) { call("rename", JSONObject().put("id", r.id).put("title", title)); rows = rows.map { if (it.id == r.id) it.copy(title = title) else it }; keep() }
    suspend fun delete(r: AiRow) { call("remove", JSONObject().put("id", r.id)); rows = rows.filter { it.id != r.id }; talks.remove(r.id); keep(); Store.removeChat("$accId|" + (if (gem) "/app/" else "/c/") + r.id) }
    fun link(id: String) = if (gem) "https://gemini.google.com/app/$id" else "https://chatgpt.com/c/$id"

    private fun choices(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map { AiChoice(it.optString("id"), it.optString("name"), it.optString("about"), it.optBoolean("on")) }
    internal suspend fun loadModels() { models = choices(call("models") as? JSONArray) }
    private val getting = ConcurrentHashMap.newKeySet<String>()
    /** Gemini's own pictures open only with the account's cookies: they are fetched with them and kept on the phone. */
    internal fun brought(src: String): String {
        val host = runCatching { android.net.Uri.parse(src).host }.getOrNull().orEmpty()
        if (!gem || !src.startsWith("https://") || !(host.endsWith("googleusercontent.com") || host.endsWith("usercontent.google.com"))) return src
        val name = "bm:gm" + Engine.hash(src) + ".bin"
        if (Engine.mediaFile(name) == null && getting.add(name)) scope.launch(Dispatchers.IO) {
            for (turn in 0 until 3) {
                val f = java.io.File(Engine.appContext().cacheDir, "sg" + name.drop(3))
                val got = runCatching { Signed.get(accId, src, f, "https://gemini.google.com/")?.takeIf { it.mime.startsWith("image/") }?.file?.readBytes() }.getOrNull()
                f.delete()
                if (got != null) { Engine.keepMedia(name.drop(3), got); break }
                delay(2_000)
            }
            getting.remove(name)
        }
        return name
    }
    internal suspend fun loadTools() { tools = (call("tools") as? JSONArray).strings() }

    private val talks = ConcurrentHashMap<String, AiTalk>()
    /** New ones by their screen: looking at a picture in between must not lose them. */
    private val begun = LinkedHashMap<Long, AiTalk>()
    /** The same conversation again while its answer is still being written. */
    fun talk(id: String, title: String, path: String, temp: Boolean, no: Long = 0): AiTalk = if (id.isEmpty()) begun.getOrPut(no) { AiTalk(this, "", title, path, temp) }.also { while (begun.size > 8) begun.remove(begun.keys.first()) } else talks.getOrPut(id) { AiTalk(this, id, title, path, temp) }
    internal fun atWork(): List<AiLive.Now> = (talks.values + synchronized(begun) { begun.values.toList() }).distinct().filter { (it.working || it.drawing) && !it.temp && it.id.isNotEmpty() && !(it.visible && Engine.front.value > 0) }
        .map { AiLive.Now(accId + "|" + it.address, it.title.ifBlank { name }, L("Writing…"), 0L) }
    /** The conversation of this address is on the screen; one just begun may not know its number yet. */
    internal fun onScreen(address: String): Boolean { val n = path(address)
        return (talks.values + synchronized(begun) { begun.values.toList() }).any { it.visible && (if (it.id.isEmpty()) it.working else it.id == n) } }
    internal fun keep(t: AiTalk) { if (t.id.isNotEmpty() && !t.temp) talks[t.id] = t }
}

/** One conversation. A [temp] one is not kept by the service and is gone when another one is opened. */
class AiTalk(val app: PageAi, id0: String, title0: String, private val path: String, val temp: Boolean) {
    var id by mutableStateOf(id0); private set
    var title by mutableStateOf(title0)
    var items by mutableStateOf<List<AiTurn>>(emptyList())
    var working by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var problem by mutableStateOf("")
    var model by mutableStateOf("")
    /** A tool of the page for the next message, such as making a picture. */
    var tool by mutableStateOf("")
    /** What the assistant asked with its last answer; empty once something was said to it. */
    var asks by mutableStateOf<List<AiAsked>>(emptyList()); private set
    /** The quiz that is open on Gemini's page. */
    var quiz by mutableStateOf<AiQuiz?>(null); private set
    /** ChatGPT still draws a picture, though it writes nothing any more. */
    var drawing by mutableStateOf(false); private set
    private var modelSet = ""
    private var opening: Job? = null
    /** Its screen is there. */
    private var shown = false
    internal val visible get() = shown
    internal val address get() = (if (app.gem) "/app/" else "/c/") + id
    val fresh get() = id.isEmpty() && items.isEmpty()

    private fun turns(o: JSONObject?): List<AiTurn> {
        val a = o?.optJSONArray("msgs") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map { AiTurn(it.optString("id"), it.optBoolean("me"), it.optString("text"), it.optJSONArray("images").strings().map(app::brought), it.optJSONArray("files").strings(), cards = it.optJSONArray("cards").strings()) }
            .filter { it.text.isNotBlank() || it.images.isNotEmpty() || it.files.isNotEmpty() }
    }

    /** Runs [f] while the page belongs to this conversation. An answer another one waits for goes on over there, only without being watched. */
    private suspend fun <T> own(f: suspend () -> T): T {
        if (app.holder !== this) app.following?.cancel()
        return app.page.withLock { val moved = app.holder !== this; if (moved) app.holder = this; f0(moved); f() }
    }
    /** Brings the page to this conversation. */
    private suspend fun f0(moved: Boolean) {
        if (moved && temp && items.isNotEmpty()) throw IOException(L("The temporary chat is over"))
        app.ready()
        // what has no address yet would be lost by going anywhere
        if (!moved && id.isEmpty() && (items.isNotEmpty() || temp && (app.gem || model == modelSet))) return
        try {
            val m = if (!app.gem && model != modelSet) model else ""
            fun q(s: String) = JSONObject.quote(s)
            val r = app.now("go(${q(id)},${q(path)},$temp,${q(m)})")
            if (r != "here") {
                delay(if (r == "loads") 500 else 200)
                val ok = withTimeoutOrNull(35_000) {
                    val from = System.currentTimeMillis(); var again = app.gem || id.isEmpty(); var afresh = false
                    while (true) {
                        app.ready(); val s = app.snap(0); if (s?.optBoolean("wall") == true) throw IOException(app.human); val waited = System.currentTimeMillis() - from
                        // an empty conversation, or a page drawn in a way the messages are not found in, is taken after a while
                        if (s != null && s.optBoolean("box") && (if (id.isNotEmpty()) s.optString("id") == id && (s.optInt("count") > 0 || waited > 12_000) else path.isNotEmpty() || s.optInt("count") == 0)) break
                        // a press on the side bar does not always move a page that is not on screen: it is loaded instead
                        if (!again && waited > (if (r == "turned") 3_000 else 8_000)) { again = true; app.now("go(${q(id)},${q(path)},$temp,${q(m)},true)") }
                        // the page itself can hang while it loads
                        if (app.gem && !afresh && waited > 14_000 && s?.optBoolean("box") != true) { afresh = true; app.now("go(${q(id)},${q(path)},$temp,${q(m)},true)") }
                        delay(350)
                    }
                    true
                }
                if (ok != true) throw IOException(app.snap(0)?.optString("note")?.ifBlank { null } ?: L("The conversation did not open")).let { AiError("unopened", it.message.orEmpty()) }
            }
            if (temp && app.gem) app.call("temp")
            modelSet = model
        } catch (e: Throwable) { app.holder = null; throw e }
    }

    fun open() {
        shown = true
        if (id.isNotEmpty()) Notifier.cancel(app.accId + "|" + address)
        if (opening?.isActive == true || working) return
        opening = app.scope.launch {
            loading = items.isEmpty() && id.isNotEmpty(); problem = ""
            try {
                if (id.isNotEmpty()) {
                    // as it was at the last visit, until the page has answered
                    if (items.isEmpty() && !temp) shelf().let { if (it.isNotEmpty()) { items = it; loading = false } }
                    read(true)
                    if (!temp && items.isNotEmpty()) keepShelf(items)
                    if (drawing) app.scope.launch { runCatching { drawn() } }
                }
                loading = false
                // the page goes there now, so that the first message does not have to wait
                if (!app.gem || id.isEmpty()) try { own { } }
                // the conversation is already there to read: that the hidden page did not follow is told only when something is sent
                catch (e: CancellationException) { throw e } catch (e: Throwable) { if (items.isEmpty()) throw e }
                if (app.models.isEmpty()) runCatching { own { app.loadModels() } }
                if (app.tools.isEmpty()) runCatching { own { app.loadTools() } }
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { problem = app.fail(e) } finally { loading = false }
        }
    }
    fun close() { shown = false; opening?.cancel(); app.keep(this); if (!temp && id.isNotEmpty() && !working && items.isNotEmpty()) { val l = items; app.scope.launch(kotlinx.coroutines.Dispatchers.IO) { keepShelf(l) } } }
    private suspend fun shelf(): List<AiTurn> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching {
        val a = org.json.JSONArray(TalkShelf.read(app.accId, "ai|$id").ifEmpty { "[]" })
        fun l(o: JSONObject, k: String) = o.optJSONArray(k)?.let { x -> (0 until x.length()).map { x.getString(it) } }.orEmpty()
        (0 until a.length()).map { a.getJSONObject(it) }.map { AiTurn(it.optString("id"), it.optBoolean("me"), it.optString("text"), l(it, "images"), l(it, "files"), cards = l(it, "cards")) }
    }.getOrDefault(emptyList()) }
    private suspend fun keepShelf(l: List<AiTurn>) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        TalkShelf.keep(app.accId, "ai|$id", org.json.JSONArray(l.filter { !it.failed && !it.waiting }.takeLast(200).map { JSONObject().put("id", it.id).put("me", it.me).put("text", it.text).put("images", org.json.JSONArray(it.images)).put("files", org.json.JSONArray(it.files)).put("cards", org.json.JSONArray(it.cards)) }).toString())
    }

    /** The account's own copy of the conversation. */
    private suspend fun ask(): JSONObject? = app.call("read", JSONObject().put("id", id).put("have", JSONArray(items.flatMap { it.images }.filter { it.startsWith("bm:") && Engine.mediaFile(it) != null })), 60_000) as? JSONObject
    private fun told(o: JSONObject) {
        drawing = o.optBoolean("making")
        val a = o.optJSONArray("asks")
        asks = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map { q -> val l = q.optJSONArray("options")
            AiAsked(q.optString("q"), q.optBoolean("multi"), (0 until (l?.length() ?: 0)).map { l!!.getJSONObject(it) }.map { AiOption(it.optString("t"), it.optString("img")) }, q.optBoolean("own"), q.optString("hint"), q.optBoolean("upload")) }
    }
    /** Pictures take minutes at times: the conversation is looked at again until they are there. */
    private suspend fun drawn() {
        val end = System.currentTimeMillis() + 12 * 60_000
        while (drawing && System.currentTimeMillis() < end) { Rest.answering(); delay(6_000); if (Engine.front.value <= 0) Engine.wakeWeb(60_000); read(false) }
        drawing = false
    }
    private fun quizOf(s: String): AiQuiz? = s.takeIf { it.startsWith("{") }?.let { JSONObject(it) }?.let { o -> val l = o.optJSONArray("opts")
        AiQuiz(o.optString("title"), o.optString("step"), o.optString("q"), (0 until (l?.length() ?: 0)).map { l!!.getJSONObject(it) }.map { AiOption(it.optString("t"), "", it.optString("s"), it.optString("why"), it.optBoolean("off")) }, o.optString("hint"), o.optString("rest"), o.optJSONArray("acts").strings()) }
    private fun quizDo(code: String) = app.scope.launch {
        loading = true
        try { own { app.now(code); delay(450); for (i in 0 until 6) { val q = quizOf(app.now("quiz()")); if (q != null) { quiz = q; if (q.options.isNotEmpty() || q.rest.isNotBlank()) break }; delay(400) } } }
        catch (e: CancellationException) { throw e } catch (e: Throwable) { problem = app.fail(e) } finally { loading = false }
    }
    fun quizPick(i: Int) = quizDo("quizPick($i)")
    fun quizAct(name: String) = quizDo("quizAct(${JSONObject.quote(name)})")
    fun closeQuiz() { quiz = null }
    /** Gemini draws pictures, cards and quizzes a moment after its last word. */
    private suspend fun late() {
        for (ms in listOf(1200L, 2500L, 4000L, 6000L, 9000L)) {
            delay(ms); if (app.holder !== this || halted || working) return
            val x = turns(app.snap(1)).lastOrNull()?.takeIf { !it.me } ?: return
            val now = items.lastOrNull() ?: return
            if (!now.me && (x.images.size > now.images.size || x.cards.size > now.cards.size)) items = items.dropLast(1) + x
            if (x.cards.isNotEmpty()) quizOf(app.now("quiz()"))?.let { quiz = it }
        }
    }
    private suspend fun read(first: Boolean) {
        if (!app.gem) {
            val o = runCatching { ask() }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            val l = turns(o); if (o != null) told(o)
            if (l.isNotEmpty()) { items = l; o!!.optString("title").let { if (it.isNotBlank()) title = it }; return }
        }
        own {
            var before = -1
            for (i in 0 until 12) { // the page brings a long conversation piece by piece
                val s = app.snap(300); val l = turns(s)
                if (l.isNotEmpty() && (l.size >= items.size || l.size == before)) items = l
                if (l.size == before && s?.optBoolean("busy") != true) break
                before = l.size; delay(if (first) 500 else 300)
            }
        }
        app.rows.firstOrNull { it.id == id }?.title?.let { title = it }
    }
    /** Gemini: messages further up. */
    fun older() = app.scope.launch {
        loading = true
        try { own { app.now("older()"); for (i in 0 until 10) { delay(500); val l = turns(app.snap(400)); if (l.size > items.size) { items = l; break } } } } catch (e: CancellationException) { throw e } catch (e: Throwable) { problem = app.fail(e) } finally { loading = false }
    }
    /** Brings the page to this conversation and opens the [n]th card of an answer on it; [n] below zero only goes to the answer. */
    fun showCard(turn: String, n: Int, then: () -> Unit) = app.scope.launch {
        loading = true
        var here = false
        try { own {
            for (i in 0 until 20) { if (app.now("card(${JSONObject.quote(turn)},$n)") == "true") break; delay(500) }
            // a quiz is drawn in Booper, everything else on the page
            if (app.gem && n >= 0) for (i in 0 until 8) { val q = quizOf(app.now("quiz()")); if (q != null && q.options.isNotEmpty()) { quiz = q; here = true; break }; delay(350) }
        } }
        catch (e: CancellationException) { throw e } catch (e: Throwable) { problem = app.fail(e) } finally { loading = false }
        if (!here) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { then() }
    }
    fun retryOpen() { problem = ""; if (id.isNotEmpty()) items = emptyList(); app.holder = null; opening?.cancel(); open() }

    fun useModel(c: AiChoice) {
        model = c.id; app.models = app.models.map { it.copy(on = it.id == c.id) }
        if (app.gem) app.scope.launch { try { own { app.call("model", JSONObject().put("id", c.id)) }; modelSet = model } catch (e: CancellationException) { throw e } catch (e: Throwable) { problem = app.fail(e) } }
    }

    fun send(text: String, files: List<ClaudeFile>): Boolean {
        if (working || (text.isBlank() && files.isEmpty())) return false
        opening?.cancel()
        AiSent.keep(app.accId, text, files)
        val mine = AiTurn("me" + System.nanoTime(), true, text, files = files.map { it.name }, waiting = true)
        val before = items.filter { !it.failed }; items = before + mine
        AiLive.poke(); working = true; problem = ""; halted = false; asks = emptyList(); quiz = null; drawing = false
        given = files; onWay = mine.id; upload = if (files.isEmpty()) -1f else 0f
        sending = app.scope.launch {
            var sent = false; var done = false
            val whole = files.sumOf { it.bytes.size.toLong() }.coerceAtLeast(1); var up = 0L
            val want = tool; tool = ""
            // Gemini: once as usual, then on a page loaded afresh, then past the page's message box
            suspend fun usual(second: Boolean) = own {
                val old = app.snap(1); val had = old?.optInt("mine") ?: 0; val last = turns(old).lastOrNull()?.id
                if (want.isNotEmpty()) app.call("tool", JSONObject().put("name", want))
                if (files.isNotEmpty()) {
                    app.now("clear()")
                    files.forEach { f ->
                        // in pieces: one long line of code would be too much for the page
                        Base64.encodeToString(f.bytes, Base64.NO_WRAP).chunked(600_000).forEachIndexed { i, s -> app.now("part($i,\"$s\")"); up += s.length * 3L / 4; upload = (up.toFloat() / whole).coerceAtMost(1f) }
                        app.now("file(${JSONObject.quote(f.name)},${JSONObject.quote(f.mime)})")
                    }
                }
                try { app.call("send", JSONObject().put("text", text), if (files.isEmpty()) 40_000 else 130_000) }
                // no word from the page, yet the message stands there: it went out
                catch (e: AiError) { if (second || e.code != "late" || (app.snap(0)?.optInt("mine") ?: 0) <= had) throw e }
                sent = true; onWay = ""; upload = -1f
                val said = before + mine.copy(waiting = false); items = said
                val job = app.scope.launch { follow(said, had, last) }
                app.following = job; job.join()
            }
            suspend fun past() = app.page.withLock {
                app.holder = null
                val o = app.call("direct", JSONObject().put("text", text).put("id", id), 150_000) as? JSONObject ?: throw IOException(L("Not sent"))
                sent = true; onWay = ""; id = o.optString("id")
                items = before + mine.copy(waiting = false) + AiTurn("a" + System.nanoTime(), false, o.optString("text"))
            }
            try {
                try { usual(false) } catch (e: AiError) {
                    // only what certainly did not leave is sent again
                    if (sent || halted || !app.gem || temp || e.code in setOf("signed out", "human", "late") || e.code.startsWith("HTTP")) throw e
                    app.renew()
                    try { usual(true) } catch (e2: AiError) {
                        if (sent || halted || e2.code == "late" || temp || path.isNotEmpty() || want.isNotEmpty() || files.isNotEmpty()) throw e
                        try { past() } catch (e3: AiError) { throw if (e3.code == "signed out") e3 else e }
                    }
                }
                if (id.isNotEmpty() && !temp && problem.isEmpty()) { app.keep(this@AiTalk); if (!app.gem) withTimeoutOrNull(12_000) { runCatching { read(false) }.onFailure { if (it is CancellationException) throw it } }
                    // the list is not waited for: the answer is there and the next message may be written
                    app.scope.launch { runCatching { app.load() }; app.rows.firstOrNull { it.id == id }?.let { title = it.title } } }
                if (drawing) drawn()
                if (app.gem && sent && !halted) app.scope.launch { runCatching { late() } }
                done = sent && problem.isEmpty() && !halted
            } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                problem = app.fail(e); if (!sent) items = before + mine.copy(waiting = false, failed = true)
            } finally { if (onWay == mine.id || onWay.isEmpty()) { working = false; onWay = ""; upload = -1f }; items = items.map { if (it.live) it.copy(live = false) else it } }
            if (done && id.isNotEmpty() && !temp && !(shown && Engine.front.value > 0)) items.lastOrNull()?.takeIf { !it.me }?.let { a ->
                Store.account(app.accId)?.let { Notifier.answer(it, address, title, a.text.ifBlank { if (a.images.isNotEmpty()) L("Photo") else "" }) }
            }
        }
        return true
    }
    private var sending: Job? = null
    private var given: List<ClaudeFile> = emptyList()
    /** The message that has not left yet. */
    var onWay by mutableStateOf(""); private set
    /** How much of its files the page has, 0 to 1; below zero without any. */
    var upload by mutableStateOf(-1f); private set
    /** Its files, when it had not left yet and is taken back; null when it is too late. */
    fun takeBack(x: AiTurn): List<ClaudeFile>? {
        if (x.id != onWay) return null
        sending?.cancel(); sending = null; onWay = ""; upload = -1f; working = false; items = items.filter { it.id != x.id }
        // the page still holds the words and the files: it is opened afresh for the next message
        app.holder = null
        return given
    }
    private suspend fun follow(said: List<AiTurn>, had: Int, last: String?) {
        var still = 0; var gone = 0; var asked = 0; val begun = System.currentTimeMillis()
        try {
            while (true) {
                delay(if (System.currentTimeMillis() - begun < 30_000) 350 else 700)
                // with Booper out of sight the page would be put to sleep in the middle of the answer
                Rest.answering(); app.ready0()
                if (Engine.front.value <= 0) Engine.wakeWeb(60_000)
                val s = app.snap(2)
                if (s == null) { if (++gone > 40) throw IOException(L("The page did not answer")); app.ready(); continue }
                gone = 0
                s.optString("id").let { if (it.isNotEmpty() && !temp) id = it }
                // the page can stay without the answer it was sent for: the account itself is asked then
                if (!app.gem && !temp && id.isNotEmpty() && !s.optBoolean("busy") && ++asked % 12 == 0) {
                    val o = runCatching { ask() }.onFailure { if (it is CancellationException) throw it }.getOrNull(); val l = turns(o)
                    // a question alone, or a picture that is only begun, is an answer too
                    if (o != null && l.count { it.me } >= said.count { it.me }) { told(o); if ((asks.isNotEmpty() || drawing) && l.lastOrNull()?.me != false) { items = l.ifEmpty { said }; return } }
                    val end = l.lastOrNull()
                    if (end != null && !end.me && end.id != last && l.count { it.me } >= said.count { it.me }) { items = l; return }
                }
                val a = turns(s).lastOrNull()?.takeIf { !it.me && (s.optInt("mine") > had || it.id != last) }
                if (a != null) items = said + a.copy(live = true)
                if (s.optBoolean("busy")) { still = 0; continue }
                still++
                if (a != null && still >= 4) return
                // nothing is written any more and nothing came: the page usually says why
                val note = s.optString("note")
                if (a == null && (still > 60 || (still > 12 && note.isNotBlank()))) throw IOException(note.ifBlank { L("No answer") })
            }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { problem = app.fail(e) }
    }
    /** Stopped by the user: that needs no notification. */
    private var halted = false
    fun stop() = app.scope.launch { halted = true; runCatching { app.now("stop()") } }
    fun again(x: AiTurn) { items = items.filter { it.id != x.id }; send(x.text, emptyList()) }
}
