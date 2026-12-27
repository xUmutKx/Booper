package app.booper.engine

import android.annotation.SuppressLint
import android.content.MutableContextWrapper
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import app.booper.ui.L
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

data class NbBook(val id: String, val title: String)
data class NbMsg(val me: Boolean, val text: String)
data class NbSource(val title: String, val on: Boolean, val busy: Boolean = false)
data class NbMade(val title: String, val about: String)

/** Gemini Notebook with the Google account of a Gemini sign-in: its page runs unseen, is read and pressed, and is shown when there is no other way. */
class Notebook private constructor(val accId: String) {
    companion object {
        private val all = ArrayList<Notebook>()
        /** The page for a notebook. One that still uploads is left alone: another page is opened beside it. */
        fun of(accId: String, id: String): Notebook = all.firstOrNull { it.accId == accId && it.uploading && it.at == id && id.isNotEmpty() }
            ?: all.firstOrNull { it.accId == accId && !it.uploading } ?: Notebook(accId).also { all += it }
        fun closeAll() { all.filter { !it.uploading }.forEach { it.close(); all.remove(it) } }
        /** Files are going up somewhere: Booper stays awake for them. */
        val busy get() = all.any { it.uploading }
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private const val HOME = "https://notebook.google.com/"
        private val script by lazy { Engine.asset("js/notebook.js") }
    }
    var books by mutableStateOf<List<NbBook>>(emptyList())
    var title by mutableStateOf("")
    var summary by mutableStateOf("")
    var msgs by mutableStateOf<List<NbMsg>>(emptyList())
    var sources by mutableStateOf<List<NbSource>>(emptyList())
    var makes by mutableStateOf<List<String>>(emptyList())
    var made by mutableStateOf<List<NbMade>>(emptyList())
    var signedOut by mutableStateOf(false)
    var loaded by mutableStateOf(false)
    var working by mutableStateOf(false)
    /** The notebook that the page is at; empty for the list. */
    var at = ""; private set
    /** Set by the screen that shows the page, for its file picker. */
    var chooser: ((ValueCallback<Array<Uri>>) -> Unit)? = null

    /** Names of the files that are going up. */
    var files by mutableStateOf<List<String>>(emptyList()); private set
    val uploading get() = files.isNotEmpty()
    /** 0 to 1; below zero while the page tells nothing, 1 once Google has them and reads them. */
    var progress by mutableStateOf(-1f); private set
    private var size = 0L
    private var upFrom = 0L
    private var rowsBefore = 0
    /** Set while a screen shows this page. */
    var seen = 0

    /** The files the page was given. From here on it is looked at until they are up, whatever screen is open. */
    fun given(l: List<Uri>) {
        if (l.isEmpty()) return
        val c = Engine.appContext().contentResolver
        val got = l.map { u -> runCatching { c.query(u, null, null, null, null)?.use { q -> if (!q.moveToFirst()) null else {
            val n = q.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME); val s = q.getColumnIndex(android.provider.OpenableColumns.SIZE)
            (if (n >= 0) q.getString(n) else null).orEmpty() to (if (s >= 0 && !q.isNull(s)) q.getLong(s) else 0L) } } }.getOrNull() ?: (u.lastPathSegment.orEmpty().substringAfterLast('/') to 0L) }
        val on = uploading
        if (!on) { size = 0; rowsBefore = sources.size; upFrom = System.currentTimeMillis(); progress = -1f }
        size += got.sumOf { it.second }; files = files + got.map { it.first.ifBlank { L("File") } }
        if (!on) scope.launch { runCatching { js("resetUp()") }; follow() }
    }
    private suspend fun follow() {
        var begun = false; var quiet = 0; var name = ""
        try {
            while (web != null) {
                delay(1000)
                Rest.answering(); Engine.wakeWeb(60_000)
                val o = js("up()").takeIf { it.startsWith("{") }?.let { JSONObject(it) }
                if (o == null) { if (++quiet > 60) break; continue }
                name = title
                val active = o.optInt("active"); val rows = o.optInt("busy"); val total = maxOf(size, o.optLong("total")); val sent = o.optLong("sent")
                if (active > 0 || rows > 0 || sent > 0) begun = true
                progress = if (active == 0 && begun && rows > 0) 1f else if (sent > 0 && total > 0) (sent.toFloat() / total).coerceIn(0f, 1f) else -1f
                Notifier.uploading(accId, files, progress, name)
                quiet = if (active > 0 || rows > 0) 0 else quiet + 1
                // done once nothing moves for a while; what never began was not taken by the page
                if (quiet >= (if (begun) 5 else 45) || System.currentTimeMillis() - upFrom > 3 * 3_600_000L) break
            }
        } finally {
            val done = files; files = emptyList(); progress = -1f
            Notifier.uploaded(accId, done, begun, name, seen > 0 && Engine.front.value > 0)
            if (seen <= 0 && all.contains(this)) { close(); all.remove(this) }
        }
    }

    private var web: WebView? = null
    private var still = 0

    @SuppressLint("SetJavaScriptEnabled")
    fun view(): WebView = web ?: WebView(SafeContext(Engine.appContext())).also { w ->
        Engine.useProfile(w, accId)
        w.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; userAgentString = Engine.MOBILE_UA; useWideViewPort = true; mediaPlaybackRequiresUserGesture = false }
        w.webViewClient = WebViewClient()
        w.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean { val c = chooser ?: return false; c(cb); return true }
        }
        // what Studio made and the page offers comes to the phone
        with(app.booper.ui.PageSaves) { w.saves(accId, HOME) }
        web = w
        offscreen()
        w.loadUrl(HOME)
    }

    /** A page lays nothing out without a size: a phone's, while no screen shows it. */
    fun offscreen() {
        val w = web ?: return
        (w.parent as? ViewGroup)?.removeView(w)
        (w.context as? MutableContextWrapper)?.baseContext = Engine.appContext()
        val d = Engine.appContext().resources.displayMetrics.density
        w.measure(View.MeasureSpec.makeMeasureSpec((412 * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((900 * d).toInt(), View.MeasureSpec.EXACTLY))
        w.layout(0, 0, (412 * d).toInt(), (900 * d).toInt())
        w.onResume()
    }

    fun go(id: String) {
        val w = view()
        if (at == id && w.url != null) return
        at = id; loaded = false; title = ""; summary = ""; msgs = emptyList(); sources = emptyList(); makes = emptyList(); made = emptyList(); working = false
        w.loadUrl(if (id.isEmpty()) HOME else HOME + "notebook/" + id)
    }

    private suspend fun js(code: String): String {
        val d = CompletableDeferred<String?>()
        view().evaluateJavascript("(function(){if(location.hostname!=='notebook.google.com')return location.hostname;\n$script\nreturn String(__bnb.$code)})()") { d.complete(it) }
        return runCatching { JSONTokener(withTimeoutOrNull(8000) { d.await() }.orEmpty()).nextValue() as? String }.getOrNull().orEmpty()
    }

    /** One look at the page. */
    suspend fun read() {
        Engine.wakeWeb(60_000)
        val r = js("snap()")
        if (!r.startsWith("{")) { signedOut = r.startsWith("accounts.google"); return }
        signedOut = false
        val o = JSONObject(r)
        fun <T> list(k: String, f: (JSONObject) -> T): List<T> = (o.optJSONArray(k) ?: JSONArray()).let { a -> (0 until a.length()).map { f(a.getJSONObject(it)) } }
        if (at.isEmpty()) {
            val l = list("books") { NbBook(it.optString("id"), it.optString("title")) }
            if (l.isNotEmpty()) { books = l; loaded = true }
            // a notebook that was just made: the page has moved on to it
            return
        }
        title = o.optString("title"); summary = o.optString("summary")
        val l = list("msgs") { NbMsg(it.optBoolean("me"), it.optString("text")) }
        if (working) { still = if (l == msgs && l.lastOrNull()?.me == false) still + 1 else 0; if (still >= 5) working = false }
        msgs = l
        sources = list("sources") { NbSource(it.optString("title"), it.optBoolean("on"), it.optBoolean("busy")) }
        makes = o.optJSONArray("makes").let { a -> (0 until (a?.length() ?: 0)).map { a!!.getString(it) } }
        made = list("made") { NbMade(it.optString("title"), it.optString("about")) }
        loaded = loaded || o.optBoolean("box")
    }

    /** The notebook the page went to by itself, after "new notebook". */
    suspend fun moved(): String? = Regex("/notebook/([\\w-]{8,})").find(view().url.orEmpty())?.groupValues?.get(1)
    suspend fun create() = js("create()") == "true"
    suspend fun toggle(i: Int) = js("toggle($i)") == "true"
    suspend fun addSource() { js("tab('source')"); js("addSource()") }
    suspend fun make(label: String) { js("tab('studio')"); js("make(${JSONObject.quote(label)})") }
    /** Presses the page's own download of what Studio made; false when it has none in its list. */
    suspend fun save(i: Int): Boolean {
        js("tab('studio')")
        if (js("menu($i)") != "true") return false
        for (k in 0 until 8) {
            delay(300)
            when (js("download()")) { "yes" -> { delay(700); js("download(true)"); return true }; "no" -> { js("shut()"); return false } }
        }
        js("shut()"); return false
    }
    suspend fun open(i: Int) { js("tab('studio')"); js("open($i)") }
    suspend fun send(text: String): Boolean {
        js("tab('chat')")
        if (js("type(${JSONObject.quote(text)})") != "true") return false
        for (i in 0 until 10) { delay(250); if (js("send()") == "true") { working = true; still = 0; return true } }
        return false
    }
    fun close() { val w = web ?: return; web = null; (w.parent as? ViewGroup)?.removeView(w); w.destroy() }
}
