package app.booper.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.util.Base64
import android.webkit.WebView
import android.webkit.WebViewClient
import app.booper.engine.Engine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Reddit's own website in a page out of sight, read into the shape of its listings: no API and no key, also signed out. It
 * shows what the site shows to this person, nothing beyond that. The page is let go of after a few idle minutes.
 */
internal object RedditWeb {
    private const val SITE = "https://www.reddit.com"
    private const val MARK = "web_"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val gate = Mutex()
    private var web: WebView? = null
    private var whose: String? = null
    private var idle: Job? = null
    private val script by lazy { Engine.appContext().assets.open("js/redditpage.js").bufferedReader().use { it.readText() } }

    @Volatile private var readAt = 0L
    private var lostAt: WebView? = null
    /** Why the site could not be reached the last time; empty when it was. */
    @Volatile var lost = ""
        private set
    /** The site is what answers at the moment: it is asked for less at once than an API. */
    val inUse get() = System.currentTimeMillis() - readAt < 600_000

    private const val GUEST = "reddit_guest"
    /** Until when the account is not asked, because Reddit gave it nothing (it wants to know its age, mostly); and whose account that is. */
    private var guestUntil by androidx.compose.runtime.mutableStateOf(0L)
    private var guestFor: String? = null
    /** The site is read as somebody signed out at the moment: what it shows everybody, nothing for adults. */
    val asGuest get() = guestUntil > System.currentTimeMillis() && guestFor == redditAcc()
    /** Reddit said that it wants the age of this account. */
    var aged by androidx.compose.runtime.mutableStateOf(false)
        private set

    private class Ask(val url: String, val what: String)
    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    /** The page that holds what a listing address asks for; null when there is none. */
    private fun page(path: String): Ask? {
        val at = path.substringBefore('?').trim('/')
        val q = path.substringAfter('?', "").split('&').filter { '=' in it }.associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        val after = q["after"].orEmpty()
        if (after.startsWith(MARK)) return Ask(String(Base64.decode(after.removePrefix(MARK), Base64.URL_SAFE)), "list")
        // a place in a list of the API means nothing to the site
        if (after.isNotEmpty()) return null
        val sort = q["sort"].orEmpty(); val t = q["t"].orEmpty()
        val times = if (t.isEmpty()) "" else "&t=$t"
        Regex("""(?:r/[^/]+/)?comments/(\w+)(?:/.*)?""").matchEntire(at.removeSuffix(".json"))?.let { return Ask("/comments/${it.groupValues[1]}/", "talk") }
        Regex("""r/([^/]+)/search\.json""").matchEntire(at)?.let { return Ask("/r/${it.groupValues[1]}/search/?q=${enc(q["q"].orEmpty())}&type=posts&sort=$sort$times", "find") }
        if (at == "search.json") return Ask("/search/?q=${enc(q["q"].orEmpty())}&type=posts&sort=$sort$times", "find")
        Regex("""user/([^/]+)/submitted\.json""").matchEntire(at)?.let { return Ask("/user/${it.groupValues[1]}/submitted/?sort=$sort$times", "list") }
        Regex("""r/([^/]+)/(best|hot|new|top|rising|controversial)\.json""").matchEntire(at)?.let { m ->
            return Ask(m.groupValues[1].split('+').joinToString("\n") { "/r/$it/${m.groupValues[2]}/" + if (t.isEmpty()) "" else "?t=$t" }, "list")
        }
        return null
    }
    /** The site can be asked for this. */
    fun knows(path: String) = page(path) != null
    /** A place that only the site understands. */
    fun only(path: String) = "after=$MARK" in path

    private suspend fun js(w: WebView, code: String): String {
        val d = CompletableDeferred<String>()
        w.evaluateJavascript(code) { d.complete(it.orEmpty()) }
        val r = withTimeoutOrNull(5000) { d.await() }.orEmpty()
        return if (r.startsWith("\"")) org.json.JSONTokener(r).nextValue() as? String ?: "" else r
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private fun make(acc: String?) = WebView(Engine.appContext()).apply {
        val own = acc?.let { Engine.useProfile(this, it) }
        // without a profile of its own a guest would be the signed-in account again
        if (acc == GUEST && own != true) { destroy(); error("No guest profile") }
        settings.javaScriptEnabled = true; settings.domStorageEnabled = true
        settings.userAgentString = Engine.DESKTOP_UA; settings.blockNetworkImage = true; settings.mediaPlaybackRequiresUserGesture = true
        webViewClient = object : WebViewClient() {
            override fun onReceivedError(v: WebView, r: android.webkit.WebResourceRequest, e: android.webkit.WebResourceError) { if (r.isForMainFrame) { lost = webTrouble(e.errorCode); lostAt = v } }
            override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { if (web === v) web = null; v.destroy(); return true }
        }
    }
    /** Reddit's "blocked by network security" page: waiting for the site behind it is no use. */
    private suspend fun shut(w: WebView): Boolean {
        if (js(w, "document.readyState!='loading'&&/blocked by network security|network policy/i.test((document.body||{}).innerText||'')?1:0") != "1") return false
        blocked = true; lost = L("Reddit blocks this connection. Another network, or signing in to Reddit again, usually helps."); lostAt = w; return true
    }
    @Volatile private var blocked = false
    /** The page that asks for the age stands where the posts would be. */
    private suspend fun askedAge(w: WebView): Boolean {
        if (js(w, "document.readyState!='loading'&&!document.querySelector('shreddit-post')&&(/age[-_]?(verif|assur|check|gate)/i.test(location.href)||/(verify|confirm|check|estimate) your age|age verification|how old are you|yaşını(zı)? (doğrula|onayla)|yaş doğrulama/i.test((document.body||{}).innerText||''))?1:0") != "1") return false
        aged = true; return true
    }
    /** An address that has no page of its own, asked from inside the site; null when it is refused there too. */
    suspend fun raw(path: String): String? = if (asGuest) null else withContext(Dispatchers.Main) {
        idle?.cancel()
        try {
            val w = open(redditAcc()) ?: return@withContext null
            val key = "r" + System.nanoTime()
            js(w, "(function(){window.__raw=window.__raw||{};fetch('/'+${JSONObject.quote(path)},{credentials:'include',headers:{Accept:'application/json'}}).then(function(r){return r.ok?r.text():'E'}).then(function(t){__raw['$key']=t},function(){__raw['$key']='E'})})();1")
            withTimeoutOrNull(12_000) {
                var r = ""
                while (r.isEmpty() && web === w) { delay(200); r = js(w, "(function(){var t=window.__raw&&__raw['$key']||'';if(t)delete __raw['$key'];return t})()") }
                r.takeIf { "\"data\"" in it }
            }
        } finally { idle?.cancel(); idle = scope.launch { delay(180_000); web?.destroy(); web = null } }
    }
    /** Waits until the site itself stands there: it may look at the browser first and then load once more. */
    private suspend fun stands(w: WebView): Boolean = withTimeoutOrNull(20_000) {
        while (lostAt !== w && !shut(w) && js(w, "location.host=='www.reddit.com'&&!!document.querySelector('shreddit-app,shreddit-post')&&document.readyState!='loading'?1:0") != "1") { if (askedAge(w)) return@withTimeoutOrNull false; delay(300) }
        if (lostAt === w) { lostAt = null; false } else { lost = ""; blocked = false; true }
    } == true

    private suspend fun open(acc: String?): WebView? = gate.withLock {
        web?.takeIf { whose == acc }?.let { return@withLock it }
        web?.destroy(); web = null
        val w = make(acc); web = w; whose = acc
        w.loadUrl("$SITE/r/popular/")
        if (stands(w)) w else { if (web === w) { web = null; w.destroy() }; null }
    }

    /** Lets go of the page: its connections may be those of a network that is gone. */
    fun drop() { guestUntil = 0; aged = false; blocked = false; scope.launch { web?.destroy(); web = null; lost = "" } }

    suspend fun get(path: String): String? {
        val ask = page(path) ?: return null
        val acc = redditAcc()
        val signed = acc != null && "reddit_session" in runCatching { Engine.cookies(acc).getCookie(SITE) }.getOrNull().orEmpty()
        return withContext(Dispatchers.Main) {
            idle?.cancel()
            try {
                val own = if (signed && asGuest) null else from(ask, acc)
                val first = "after=" !in path && ask.what == "list"
                if (!signed || blocked || (own != null && !(first && bare(own)))) own
                // the account gets nothing: what everybody can see without one
                else guest(ask)?.also { if (!asGuest) { guestFor = acc; guestUntil = System.currentTimeMillis() + (if (aged) 30 else 5) * 60_000L } } ?: own
            } finally {
                idle?.cancel(); idle = scope.launch { delay(180_000); web?.destroy(); web = null }
            }
        }?.let(::mark)?.also { readAt = System.currentTimeMillis() }
    }
    private suspend fun from(ask: Ask, acc: String?): String? =
        (if (ask.what == "find") find(ask.url, acc) else read(ask, acc)).also { if (it == null && ask.what != "find" && whose == acc) { web?.destroy(); web = null } }
    private fun bare(t: String) = runCatching { JSONObject(t).getJSONObject("data").getJSONArray("children").length() == 0 }.getOrDefault(false)
    /** The same page for somebody signed out. What is marked for adults is left out here, whatever the site does. Null when nothing is left. */
    private suspend fun guest(ask: Ask): String? {
        val t = try { from(ask, GUEST) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null } ?: return null
        fun adult(x: JSONObject?) = x?.optJSONObject("data")?.optBoolean("over_18") == true
        return runCatching {
            if (t.startsWith("[")) return t.takeIf { !adult(org.json.JSONArray(t).getJSONObject(0).getJSONObject("data").getJSONArray("children").optJSONObject(0)) }
            val o = JSONObject(t); val d = o.getJSONObject("data"); val l = d.getJSONArray("children")
            val fine = (0 until l.length()).map { l.getJSONObject(it) }.filter { !adult(it) }
            if (fine.isEmpty()) null else { d.put("children", org.json.JSONArray(fine)); o.toString() }
        }.getOrNull()
    }

    private suspend fun read(ask: Ask, acc: String?): String? {
        val w = open(acc) ?: return null
        val key = java.util.UUID.randomUUID().toString()
        js(w, script + "\n1")
        if (js(w, "window.__booperReddit?__booperReddit.ask('$key',${JSONObject.quote(ask.url)},'${ask.what}'):0") != "1") return null
        return withTimeoutOrNull(25_000) {
            var r = ""
            while (r.isEmpty() && web === w) { delay(200); r = js(w, "window.__booperReddit?__booperReddit.take('$key'):'E0'") }
            r.takeIf { it.startsWith("{") || it.startsWith("[") }
        }
    }

    /** A search is a page of its own: the site does not answer it in any other way. */
    private suspend fun find(url: String, acc: String?): String? {
        val w = make(acc)
        try {
            w.loadUrl(SITE + url)
            if (!stands(w)) return null
            js(w, script + "\n1")
            return withTimeoutOrNull(8_000) {
                var r = ""
                while (r.isEmpty()) { delay(300); r = js(w, "window.__booperReddit?__booperReddit.here():''") }
                r.takeIf { it.startsWith("{") }
            } ?: "{\"data\":{\"children\":[]}}"
        } finally { w.destroy() }
    }

    private fun mark(t: String): String {
        if (!t.startsWith("{")) return t
        val o = JSONObject(t); val d = o.optJSONObject("data") ?: return t
        val next = if (d.isNull("after")) "" else d.optString("after")
        if (next.isEmpty()) return t
        d.put("after", MARK + Base64.encodeToString(next.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
        return o.toString()
    }
}
