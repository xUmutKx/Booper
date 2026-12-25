package app.booper.ui

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.ModeComment
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import app.booper.data.Extra
import app.booper.engine.Engine
import coil.compose.AsyncImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

private data class ForumLink(val title: String, val url: String, val sub: String, val group: String, val about: String, val pic: String, val label: String, val count: String, val pinned: Boolean, val below: List<Pair<String, String>>, val views: String = "")
/** A piece of a post: t text, h heading, q quote, c code, i picture, v video, s spoiler, l file or link, u link card. */
private class ForumBlock(val kind: String, val text: String, val by: String, val url: String, val full: String, val pic: String, val sub: String, val inner: List<ForumBlock>)
private class ForumPost(val by: String, val at: String, val pic: String, val role: String, val no: String, val likes: String, val best: Boolean, val blocks: List<ForumBlock>)
private class ForumPage(val title: String, val label: String, val kind: String, val cats: List<ForumLink>, val threads: List<ForumLink>, val posts: List<ForumPost>, val facts: List<Pair<String, String>>, val buttons: List<Pair<String, String>>,
    val next: String, val prev: String, val at: String, val icon: String, val check: Boolean) {
    val empty get() = cats.isEmpty() && threads.isEmpty() && posts.isEmpty()
    val born = System.currentTimeMillis()
    fun with(l: List<ForumLink>) = ForumPage(title, label, kind, cats, l, posts, facts, buttons, "", "", "", icon, check)
}

private val presets = listOf(
    "Technopat Sosyal" to "https://www.technopat.net/sosyal/", "DonanımHaber" to "https://forum.donanimhaber.com/", "ShiftDelete" to "https://forum.shiftdelete.net/",
    "Tamindir" to "https://forum.tamindir.com/", "Mobilism" to "https://forum.mobilism.org/", "Platinmods" to "https://platinmods.com/", "XDA" to "https://xdaforums.com/",
    "R10" to "https://www.r10.net/", "TurkMMO" to "https://forum.turkmmo.com/", "FrmTR" to "https://www.frmtr.com/",
)

private fun hostOf(url: String) = android.net.Uri.parse(url).host.orEmpty()
/** The software a forum runs on: known for the usual ones, remembered for the others after their first page. */
private fun kindOf(site: String): String { val h = hostOf(site); return when {
    h.endsWith("donanimhaber.com") -> "dh"
    h.endsWith("r10.net") -> "r10"
    h.endsWith("mobilism.org") -> "phpbb"
    h.endsWith("frmtr.com") -> "vb"
    listOf("xdaforums.com", "technopat.net", "shiftdelete.net", "tamindir.com", "platinmods.com", "turkmmo.com").any { h.endsWith(it) } -> "xf"
    else -> Extra.text("forumKind_$h")
} }
/** What a forum looks like here: its own colour and its own kind of rows (tree, table, cards, lines, faces). */
private fun colorOf(site: String): Color { val h = hostOf(site); return when {
    h.endsWith("donanimhaber.com") -> Color(0xFFFF7A1A); h.endsWith("r10.net") -> Color(0xFF4C9BE8); h.endsWith("mobilism.org") -> Color(0xFF8BC34A)
    h.endsWith("technopat.net") -> Color(0xFF35A7FF); h.endsWith("shiftdelete.net") -> Color(0xFFFF4D4D); h.endsWith("tamindir.com") -> Color(0xFF3DDC97)
    h.endsWith("platinmods.com") -> Color(0xFFB98CFF); h.endsWith("turkmmo.com") -> Color(0xFFFFC247); h.endsWith("frmtr.com") -> Color(0xFFFF6FA5)
    else -> Blue
} }
private fun styleOf(site: String) = when (kindOf(site)) { "dh" -> "tree"; "r10", "vb" -> "table"; "phpbb" -> "lines"; else -> if (hostOf(site).endsWith("platinmods.com")) "cards" else "faces" }
/** The lists a forum begins with, the one it opens on first; its boards are the last. */
private fun feedsOf(site: String): List<Pair<String, String>> {
    val b = site.trimEnd('/') + "/"
    return when (kindOf(site)) {
        "xf" -> listOf("Latest" to b + "whats-new/posts/", "Popular" to b + "whats-new/posts/#popular", "Boards" to site)
        "dh" -> listOf("Popular" to b + "trends", "Latest" to b + "son-mesajlar", "New topics" to b + "guncel-konular", "Boards" to site)
        "r10" -> listOf("Popular" to "$b?b=1#tab-populer", "Latest" to "$b?b=2#tab-sonCevaplanan", "New topics" to "$b?b=3#tab-sonAcilan", "Boards" to site)
        "phpbb" -> listOf("Latest" to b + "search.php?search_id=active_topics", "Boards" to site)
        "discourse" -> listOf("Latest" to b + "latest", "Popular" to b + "top?period=weekly", "Boards" to b + "categories")
        "vb" -> listOf("Latest" to b + "search.php?do=getdaily", "Boards" to site)
        else -> emptyList()
    }
}
/** "1.234", "2,5K" or "3B" as a number. */
private fun amount(s: String): Double {
    val k = when (s.trim().lastOrNull()?.uppercaseChar()) { 'K', 'B' -> 1000.0; 'M' -> 1_000_000.0; else -> 1.0 }
    val d = s.filter { it.isDigit() || it == '.' || it == ',' }
    return (if (k > 1) d.replace(',', '.').toDoubleOrNull() else d.replace(".", "").replace(",", "").toDoubleOrNull())?.times(k) ?: 0.0
}

private fun sites(): List<Pair<String, String>> = Extra.list("forums").mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.ifEmpty { presets }
/** The picture of each forum as its own page names it, by host; until it was opened once its usual address is tried. */
private fun siteIcon(url: String): String { val host = android.net.Uri.parse(url).host.orEmpty(); return Extra.text("forumIcon_$host").ifBlank { "https://$host/favicon.ico" } }
private fun keepIcon(url: String, icon: String) { val k = "forumIcon_" + android.net.Uri.parse(url).host.orEmpty(); if (icon.isNotBlank() && Extra.text(k) != icon) Extra.put(k, icon) }
private fun keepSites(l: List<Pair<String, String>>) = Extra.keep("forums", l.map { it.first + "\t" + it.second })

/** The forum is opened in a page nobody sees and read from there: its own sign-in and browser checks keep working. */
private object ForumReader {
    private var web: WebView? = null
    private val reader by lazy { Engine.asset("js/forum.js") }

    @SuppressLint("SetJavaScriptEnabled")
    fun page(): WebView = web ?: WebView(app.booper.engine.SafeContext(Engine.appContext())).also { w ->
        // the phone's password service offers the saved address and password on a sign-in form
        w.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
        w.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; userAgentString = Engine.MOBILE_UA; useWideViewPort = true; loadWithOverviewMode = true }
        w.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                if (web === view) web = null
                (view.parent as? ViewGroup)?.removeView(view); view.destroy(); return true
            }
        }
        w.webChromeClient = WebChromeClient()
        // a file the page hands over is fetched by the phone, signed in as the page is
        w.setDownloadListener { url, agent, disposition, mime, _ -> fetch(url, agent, disposition, mime) }
        val x = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY); val y = View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY)
        w.measure(x, y); w.layout(0, 0, 1080, 2200); w.onResume()
        web = w
    }

    private fun fetch(url: String, agent: String?, disposition: String?, mime: String?) {
        val ctx = Engine.appContext()
        val ok = url.startsWith("http") && runCatching {
            val name = android.webkit.URLUtil.guessFileName(url, disposition, mime)
            val r = android.app.DownloadManager.Request(android.net.Uri.parse(url)).setTitle(name).setMimeType(mime)
                .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name)
            android.webkit.CookieManager.getInstance().getCookie(url)?.let { r.addRequestHeader("Cookie", it) }
            agent?.let { r.addRequestHeader("User-Agent", it) }
            ctx.getSystemService(android.app.DownloadManager::class.java).enqueue(r)
            Toast.makeText(ctx, L("Downloading to Download: %s").format(name), Toast.LENGTH_LONG).show()
        }.isSuccess
        if (!ok) Toast.makeText(ctx, L("Download failed"), Toast.LENGTH_SHORT).show()
    }

    /** True once the page no longer asks for a password; what was typed goes into the forum's own form and nowhere else. */
    suspend fun signIn(url: String, user: String, password: String): Boolean = withContext(Dispatchers.Main) {
        Engine.wakeWeb(60_000)
        js("window.__booperOld=1"); page().loadUrl(url)
        val form = "document.querySelector('input[type=password]')"
        var there = false
        for (i in 0 until 30) { delay(500); if (js("window.__booperOld?'n':($form?'y':'n')") == "y") { there = true; break } }
        if (!there) return@withContext false
        val sent = js("(function(u,p){var w=$form;var f=w.form||document;" +
            "var n=f.querySelector('input[name=username],input[name=login],input[name=vb_login_username],input[type=email],input[type=text]');if(!n)return 'n';" +
            "n.value=u;w.value=p;[n,w].forEach(function(x){x.dispatchEvent(new Event('input',{bubbles:true}));x.dispatchEvent(new Event('change',{bubbles:true}))});" +
            "var k=f.querySelector('input[name=autologin],input[name=remember],input[name=cookieuser]');if(k)k.checked=true;" +
            "var b=f.querySelector('input[type=submit],button[type=submit],button:not([type])');window.__booperOld=1;if(b)b.click();else w.form.submit();return 'y'})(" +
            JSONObject.quote(user) + "," + JSONObject.quote(password) + ")") == "y"
        if (!sent) return@withContext false
        var out = false
        for (i in 0 until 30) {
            delay(600)
            if (js("document.readyState==='loading'?'l':($form?'f':'o')") == "o") { out = true; break }
        }
        android.webkit.CookieManager.getInstance().flush()
        out
    }

    private suspend fun js(code: String): String {
        val d = CompletableDeferred<String?>()
        page().evaluateJavascript(code) { d.complete(it) }
        return runCatching { JSONTokener(withTimeoutOrNull(8000) { d.await() }.orEmpty()).nextValue().toString() }.getOrNull().orEmpty()
    }

    /** Reads until the page holds something and has stopped growing; [shown]: what is on the screen is read, nothing is loaded. */
    suspend fun read(url: String, shown: Boolean = false): ForumPage? = withContext(Dispatchers.Main) {
        Engine.wakeWeb(60_000)
        val w = page()
        // an address with a tab behind it has to be a new one each time, or the page would only jump and not load
        val to = if ("#tab-" in url) url.replace(Regex("\\?b=\\d+"), "?b=" + System.currentTimeMillis()) else url.substringBefore('#')
        if (!shown) { js("window.__booperOld=1"); w.loadUrl(to, mapOf("Cache-Control" to "no-cache")) }
        var last: ForumPage? = null
        var same = ""
        for (i in 0 until 40) {
            delay(if (shown) 200 else 600)
            if (!shown && js("window.__booperOld||document.readyState==='loading'?'y':'n'") != "n") continue
            val raw = js(reader)
            val got = runCatching { parse(JSONObject(raw)) }.getOrNull() ?: continue
            last = got
            if (!got.empty && (raw == same || w.progress >= 100)) break
            // a browser check passes by itself in a few seconds, or wants the person: then the page is offered
            if ((got.check || w.progress >= 100) && got.empty && i > 14) break
            same = raw
        }
        last
    }

    /** Puts [words] into the search box of the page that is open and sends it. */
    suspend fun submit(words: String): Boolean = withContext(Dispatchers.Main) {
        val q = JSONObject.quote(words)
        js("window.__booperOld=1;(function(){var i=document.querySelector('form input[name=keywords],form input[name=q],form input[name=query],form input[type=search],form input[name=search]');" +
            "if(!i)return 'n';i.value=$q;var f=i.form;" +
            // the newest results first where the forum knows that order
            "if(i.name==='keywords'&&f.querySelector('[name=_xfToken]')){var o=document.createElement('input');o.type='hidden';o.name='o';o.value='date';f.appendChild(o)}" +
            "HTMLFormElement.prototype.submit.call(f);return 'y'})()") == "y"
    }

    suspend fun results(): ForumPage? = withContext(Dispatchers.Main) {
        for (i in 0 until 30) {
            delay(600)
            if (js("window.__booperOld||document.readyState==='loading'?'y':'n'") == "n") break
        }
        read("", shown = true)
    }

    /** The forum's own search; where it has none, or gives nothing away, a web search over that forum alone. */
    suspend fun search(site: String, words: String): ForumPage? {
        val base = site.trimEnd('/') + "/"; val q = android.net.Uri.encode(words)
        val own = when (kindOf(site)) {
            "dh" -> read("https://search.donanimhaber.com/?q=$q&token=-1&redirecttype=1")
            "phpbb" -> read(base + "search.php?keywords=$q&sr=topics&sf=titleonly&sk=t&sd=d")
            "discourse" -> read(base + "search?q=$q%20order%3Alatest")
            "r10" -> null
            else -> { read(site); if (submit(words)) results() else null }
        }
        if (own != null && (!own.empty || own.check)) return own
        return web(site, words)
    }
    suspend fun web(site: String, words: String): ForumPage? {
        val q = "site:" + hostOf(site).removePrefix("www.") + "%20" + android.net.Uri.encode(words)
        return read("https://www.google.com/search?q=$q")?.takeIf { it.threads.isNotEmpty() } ?: read("https://html.duckduckgo.com/html/?q=$q")
    }
    /** What is talked about most among the topics that are alive right now: a few pages, by the number of answers. */
    suspend fun popular(url: String): ForumPage? {
        val first = read(url) ?: return null
        val all = ArrayList(first.threads); var next = first.next
        for (i in 0 until 2) { if (next.isBlank()) break; val p = read(next) ?: break; all.addAll(p.threads); next = p.next }
        return first.with(all.distinctBy { it.url }.sortedByDescending { amount(it.count) })
    }

    private fun objects(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    private fun pairs(a: JSONArray?) = objects(a).map { it.optString("t") to it.optString("u") }
    private fun links(a: JSONArray?) = objects(a).map { ForumLink(it.optString("t"), it.optString("u"), it.optString("s"), it.optString("g"), it.optString("d"), it.optString("p"), it.optString("l"), it.optString("n"), it.optBoolean("pin"), pairs(it.optJSONArray("c")), it.optString("v")) }
    private fun blocks(a: JSONArray?): List<ForumBlock> = objects(a).map { ForumBlock(it.optString("k"), it.optString("v"), it.optString("by"), it.optString("u"), it.optString("f"), it.optString("p"), it.optString("s"), blocks(it.optJSONArray("b"))) }
    private fun parse(o: JSONObject): ForumPage {
        val posts = objects(o.optJSONArray("posts")).map { x -> ForumPost(x.optString("by"), x.optString("at"), x.optString("pic"), x.optString("role"), x.optString("no"), x.optString("likes"), x.optBoolean("best"), blocks(x.optJSONArray("b"))) }
        val f = o.optJSONArray("facts") ?: JSONArray()
        return ForumPage(o.optString("title"), o.optString("label"), o.optString("kind"), links(o.optJSONArray("cats")), links(o.optJSONArray("threads")), posts,
            (0 until f.length()).map { f.getJSONArray(it).let { p -> p.optString(0) to p.optString(1) } }, pairs(o.optJSONArray("buttons")),
            o.optString("next"), o.optString("prev"), o.optString("at"), o.optString("icon"), o.optBoolean("check"))
    }
}

/** Where the person is in the forums, kept while the app runs. */
private object ForumPlace {
    var site by mutableStateOf<Pair<String, String>?>(null)
    var path by mutableStateOf(listOf<String>())
    var search by mutableStateOf("")
    /** The search a result was opened from, and how deep that was: going back leads to its results. */
    var from = "" to 0
    /** The list chosen on the forum's first page; empty: the one it opens on. */
    var feed by mutableStateOf("")
    val pages = HashMap<String, ForumPage>()
    /** Where each page was scrolled to: back leads to the same place. */
    val scroll = HashMap<String, androidx.compose.foundation.lazy.grid.LazyGridState>()
}

/** The forums, on black whatever theme the app has. */
@Composable
fun ForumPane(modifier: Modifier = Modifier) = Amoled { ForumBody(modifier.background(Color.Black)) }

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun ForumBody(modifier: Modifier) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val site = ForumPlace.site
    if (site == null) { ForumSites(modifier); return }
    val words = ForumPlace.search
    val feeds = feedsOf(site.second)
    val home = ForumPlace.path.isEmpty()
    val url = ForumPlace.path.lastOrNull() ?: ForumPlace.feed.ifBlank { feeds.firstOrNull()?.second ?: site.second }
    val color = colorOf(site.second)
    val at = if (words.isEmpty()) url else "search:$words"
    var page by remember(at) { mutableStateOf(ForumPlace.pages[at]) }
    var busy by remember(at) { mutableStateOf(false) }
    var again by remember(at) { mutableIntStateOf(0) }
    var pulled by remember(at) { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    fun go(u: String) { if (ForumPlace.search.isNotEmpty()) ForumPlace.from = ForumPlace.search to ForumPlace.path.size; ForumPlace.search = ""; ForumPlace.path = ForumPlace.path + u }
    fun back() {
        when {
            show -> show = false
            ForumPlace.search.isNotEmpty() -> ForumPlace.search = ""
            ForumPlace.path.isNotEmpty() -> {
                ForumPlace.path = ForumPlace.path.dropLast(1)
                ForumPlace.from.let { (w, deep) -> if (w.isNotEmpty() && deep >= ForumPlace.path.size) { if (deep == ForumPlace.path.size) ForumPlace.search = w; ForumPlace.from = "" to 0 } }
            }
            else -> { ForumPlace.site = null; ForumPlace.feed = ""; ForumPlace.from = "" to 0; ForumPlace.pages.clear(); ForumPlace.scroll.clear() }
        }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    BackHandler { back() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun outside(u: String) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    var signing by remember(site.second) { mutableStateOf(false) }
    val login = (site.second.trimEnd('/') + "/").let { base -> when (kindOf(site.second)) { "phpbb" -> base + "ucp.php?mode=login"; "xf" -> base + "login/"; "vb" -> base + "login.php"; else -> site.second } }
    fun openPage(u: String) { ForumReader.page().loadUrl(u); show = true }
    if (signing) ForumSignIn(site.first, { signing = false }, { signing = false; openPage(login) }) { user, password ->
        val ok = ForumReader.signIn(login, user, password)
        signing = false
        if (ok) { Toast.makeText(ctx, L("Signed in"), Toast.LENGTH_SHORT).show(); ForumPlace.pages.clear(); show = false; again++ }
        // a check, a second step or a wrong word: the page itself says which
        else { show = true; Toast.makeText(ctx, L("Finish signing in on the page"), Toast.LENGTH_LONG).show() }
    }
    // a link into the same forum opens here, the others where links open
    fun follow(u: String) {
        // a sign-in page read as text has no boxes and no button: it gets Booper's own form
        if (Regex("""mode=login|/login(\.php|/|$|\?)""").containsMatchIn(u) && android.net.Uri.parse(u).host == android.net.Uri.parse(site.second).host) { signing = true; return }
        val to = android.net.Uri.parse(u); val here = android.net.Uri.parse(site.second)
        val file = Regex("""/(download|attachments?|eklenti)(/|$)|\.(zip|rar|apk|7z|exe|pdf)$""", RegexOption.IGNORE_CASE).containsMatchIn(to.path.orEmpty())
        // a file is asked for by the page itself: what it hands over lands in Download, a page in between stands open
        if (file) { ForumReader.page().loadUrl(u); show = true } else if (to.host == here.host) go(u) else outside(u)
    }
    LaunchedEffect(at, again, show) {
        // a first page is only good for a few minutes; the others stay as they were left
        val old = home && words.isEmpty() && System.currentTimeMillis() - (page?.born ?: 0L) > 3 * 60_000L
        if (show || (page != null && again == 0 && !old)) return@LaunchedEffect
        busy = true
        try {
            val got = if (words.isNotEmpty()) ForumReader.search(site.second, words) else if (url.endsWith("#popular")) ForumReader.popular(url) else ForumReader.read(url)
            if (got != null && !got.empty) {
                page = got; ForumPlace.pages[at] = got
                if (words.isEmpty()) keepIcon(site.second, got.icon)
                if (home && words.isEmpty() && kindOf(site.second).isEmpty() && got.kind.isNotEmpty()) Extra.put("forumKind_" + hostOf(site.second), got.kind)
            } else {
                val none = page?.empty != false
                if (none) page = got
                // a forum that keeps its newest topics to itself opens on its boards
                if (none && home && words.isEmpty() && ForumPlace.feed.isEmpty() && url != site.second) ForumPlace.feed = site.second
            }
        } finally { busy = false; pulled = false }
    }
    if (asking) ForumAsk(L("Search this forum"), listOf(L("Words")), { asking = false }) { ForumPlace.search = it[0]; asking = false }
    // folded posts of this page, by their place
    val folded = remember(at) { androidx.compose.runtime.mutableStateListOf<Int>() }
    val shut = remember(site.second) { androidx.compose.runtime.mutableStateListOf<String>().also { it.addAll(Extra.list((if (styleOf(site.second) == "tree") "forumOpen_" else "forumShut_") + Engine.hash(site.second))) } }
    // a tree is closed until a branch is opened, the others are open until they are folded
    val tree = styleOf(site.second) == "tree"
    fun shutNow(group: String) = (group in shut) != tree
    var pins by remember(at) { mutableStateOf(false) }
    fun fold(group: String) { if (!shut.remove(group)) shut.add(group); Extra.keep((if (styleOf(site.second) == "tree") "forumOpen_" else "forumShut_") + Engine.hash(site.second), shut.toList()) }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ back() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            ForumFace(siteIcon(site.second), site.first, 26, site.second)
            val inner = ForumPlace.path.isNotEmpty()
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(if (words.isNotEmpty()) words else page?.title?.takeIf { inner } ?: site.first, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val under = listOf(if (inner || words.isNotEmpty()) site.first else "", page?.label.orEmpty(), page?.at.orEmpty()).filter { it.isNotBlank() }.joinToString(" \u00b7 ")
                if (under.isNotBlank()) Text(under, fontSize = 11.sp, lineHeight = 14.sp, color = grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val many = page?.posts?.size ?: 0
            if (many > 1 && !show) IconButton({ if (folded.size >= many - 1) folded.clear() else { folded.clear(); folded.addAll(0 until many) } }, Modifier.size(42.dp)) {
                Icon(if (folded.size >= many - 1) Icons.Outlined.UnfoldMore else Icons.Outlined.UnfoldLess, L("Fold all")) }
            if (page?.posts.isNullOrEmpty()) ColumnsButton()
            IconButton({ asking = true }, Modifier.size(42.dp)) { Icon(Icons.Outlined.Search, L("Search")) }
            IconButton({ again++ }, Modifier.size(42.dp)) { Icon(Icons.Outlined.Refresh, L("Try again")) }
            IconButton({ signing = true }, Modifier.size(42.dp)) { Icon(Icons.AutoMirrored.Outlined.Login, L("Sign in")) }
            // signing in, writing and browser checks happen on the page itself
            IconButton({ if (show) { show = false; again++ } else show = true }, Modifier.size(42.dp)) { Icon(if (show) Icons.Outlined.Close else Icons.Outlined.Language, L("Open page")) }
        }
        if (show) {
            // on the screen the page borrows the screen's context: autofill and its lists need a window
            AndroidView({ c -> ForumReader.page().also { w -> (w.parent as? ViewGroup)?.removeView(w); (w.context as? android.content.MutableContextWrapper)?.baseContext = c } }, Modifier.weight(1f).fillMaxWidth(),
                onRelease = { w -> (w.context as? android.content.MutableContextWrapper)?.baseContext = Engine.appContext(); android.webkit.CookieManager.getInstance().flush() })
            return@Column
        }
        // every forum has its search on top of its first page
        if (home || words.isNotEmpty()) {
            var typed by remember(site.second, words) { mutableStateOf(words) }
            OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp), placeholder = { Text(L("Search this forum")) }, singleLine = true, shape = RoundedCornerShape(24.dp),
                leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(20.dp)) },
                trailingIcon = { if (typed.isNotEmpty()) IconButton({ typed = ""; ForumPlace.search = "" }) { Icon(Icons.Outlined.Close, L("Close"), Modifier.size(20.dp)) } },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { ForumPlace.search = typed.trim() }))
        }
        if (home && words.isEmpty() && feeds.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
            feeds.forEach { (name, u) ->
                Column(Modifier.clickable { ForumPlace.feed = u }.padding(horizontal = 12.dp).width(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(L(name), Modifier.padding(vertical = 10.dp), fontSize = 14.sp, fontWeight = if (u == url) FontWeight.Bold else FontWeight.Medium, color = if (u == url) color else grey, maxLines = 1)
                    Box(Modifier.fillMaxWidth().height(2.dp).clip(CircleShape).background(if (u == url) color else Color.Transparent))
                }
            }
        }
        val p = page
        if (busy && !pulled) Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp) }
        if (!busy && (p == null || p.empty)) Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (p?.check == true) L("The site wants to check the browser first") else L("Nothing could be read from this page"), color = grey)
            TextButton({ show = true }) { Text(L("Open page")) }
            // its own search wants something first: the web knows the forum too
            if (words.isNotEmpty()) TextButton({ scope.launch { busy = true; try { ForumReader.web(site.second, words)?.let { page = it; if (!it.empty) ForumPlace.pages[at] = it } } finally { busy = false } } }) { Text(L("Search the web instead")) }
        }
        if (p == null) return@Column
        val cats = p.cats
        val threads = p.threads.filter { !it.pinned }
        // what a moderator pinned years ago does not stand in front of today
        val pinned = p.threads.filter { it.pinned }
        val place = remember(at) { ForumPlace.scroll.getOrPut(at) { androidx.compose.foundation.lazy.grid.LazyGridState() } }
        androidx.compose.runtime.key(at) {
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(pulled && busy, { pulled = true; again++ }, Modifier.weight(1f).fillMaxWidth()) {
            val across = columns()
            val whole: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
            LazyVerticalGrid(GridCells.Fixed(across), Modifier.fillMaxSize(), state = place, contentPadding = PaddingValues(bottom = 90.dp)) {
                cats.groupBy { it.group }.forEach { (group, list) ->
                    val closed = group.isNotBlank() && shutNow(group)
                    if (group.isNotBlank()) item(span = whole, contentType = "group") { if (tree) TreeGroup(group, list.size, closed, color) { fold(group) } else ForumGroup(group, list.size, closed, color) { fold(group) } }
                    if (!closed) items(list, span = { GridItemSpan(if (tree) maxLineSpan else 1) }, contentType = { "board" }) { l -> if (tree) TreeBoard(l, l === list.last(), color) { go(it) } else BoardRow(l, { go(l.url) }) { go(it) } }
                }
                val style = styleOf(site.second)
                if (pinned.isNotEmpty()) {
                    item(span = whole, contentType = "group") { ForumGroup(L("Pinned"), pinned.size, !pins, color) { pins = !pins } }
                    if (pins) items(pinned, contentType = { "topic" }) { l -> TopicRow(l, style, color) { go(l.url) } }
                }
                val topics = L("Topics")
                val closed = cats.isNotEmpty() && topics in shut
                if ((cats.isNotEmpty() || pinned.isNotEmpty()) && threads.isNotEmpty()) item(span = whole, contentType = "group") { ForumGroup(topics, threads.size, closed, color) { fold(topics) } }
                if (!closed) items(threads, contentType = { "topic" }) { l -> TopicRow(l, style, color) { go(l.url) } }
                if (p.buttons.isNotEmpty()) item(span = whole) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        p.buttons.forEach { (t, u) -> OutlinedButton({ follow(u) }) { Text(t, color = Color.White) } }
                    }
                }
                if (p.facts.isNotEmpty()) item(span = whole) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) {
                        p.facts.forEach { (k, v) -> Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Text(k, Modifier.weight(1f), fontSize = 13.sp, color = grey); Text(v, fontSize = 13.sp) } }
                    }
                }
                items(p.posts.size, span = { GridItemSpan(maxLineSpan) }, contentType = { "post" }) { i -> ForumCard(p.posts[i], url, i in folded, { if (!folded.remove(i)) folded.add(i) }) { follow(it) } }
                if (p.prev.isNotEmpty() || p.next.isNotEmpty()) item(span = whole) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        // the pages of one topic take each other's place, so that back leaves the topic
                        fun turn(u: String) { ForumPlace.search = ""; ForumPlace.path = (if (ForumPlace.path.isEmpty()) emptyList() else ForumPlace.path.dropLast(1)) + u }
                        TextButton({ turn(p.prev) }, enabled = p.prev.isNotEmpty()) { Text(L("Previous page")) }
                        if (p.at.isNotBlank()) Text(p.at, Modifier.align(Alignment.CenterVertically), fontSize = 13.sp, color = grey)
                        TextButton({ turn(p.next) }, enabled = p.next.isNotEmpty()) { Text(L("Next page")) }
                    }
                }
            }
            }
        }
    }
}

private val Line = Color(0xFF242426)
private val Blue = Color(0xFF7FB2FF)

/** A picture asked for with what the page itself would send: those behind a sign-in or a browser check come too. */
@Composable
private fun forumImage(src: String, from: String): coil.request.ImageRequest {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return remember(src) { coil.request.ImageRequest.Builder(ctx).data(src).addHeader("User-Agent", Engine.MOBILE_UA).apply {
        // the sign-in goes back to where it came from and nowhere else
        if (android.net.Uri.parse(src).host == android.net.Uri.parse(from).host) { addHeader("Referer", from); android.webkit.CookieManager.getInstance().getCookie(src)?.let { addHeader("Cookie", it) } }
    }.build() }
}

/** A round picture; its first letter stands there until it comes, or when there is none. */
@Composable
private fun ForumFace(src: String, name: String, size: Int, from: String) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(Color.Black).border(1.dp, Line, CircleShape), contentAlignment = Alignment.Center) {
        var here by remember(src) { mutableStateOf(false) }
        if (!here) Text(name.trim().take(1).uppercase(), fontSize = (size * 0.42f).sp, lineHeight = (size * 0.5f).sp, fontWeight = FontWeight.Bold, color = nameColor(name))
        if (src.isNotBlank()) AsyncImage(forumImage(src, from), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onSuccess = { here = true })
    }
}

@Composable
private fun ForumGroup(name: String, count: Int, closed: Boolean, color: Color, turn: () -> Unit) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().clickable(onClick = turn).padding(start = 18.dp, end = 14.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(end = 8.dp).size(width = 3.dp, height = 14.dp).clip(CircleShape).background(color))
        Text(name, Modifier.weight(1f), color = grey, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        if (closed) Text(count.toString(), Modifier.padding(end = 6.dp), color = grey, fontSize = 12.sp)
        Icon(if (closed) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, null, Modifier.size(20.dp), tint = grey)
    }
}

@Composable
private fun BoardRow(l: ForumLink, open: () -> Unit, below: (String) -> Unit) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().clickable(onClick = open).padding(top = 10.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            ForumFace(l.pic, l.title, 38, l.url)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(l.title, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                if (l.sub.isNotBlank()) Text(l.sub, fontSize = 12.sp, lineHeight = 16.sp, color = grey, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (l.count.isNotBlank()) Text(l.count, fontSize = 11.sp, lineHeight = 15.sp, color = grey)
            }
        }
        if (l.below.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 66.dp, end = 16.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            l.below.forEach { (t, u) -> Text(t, Modifier.clip(CircleShape).border(1.dp, Line, CircleShape).clickable { below(u) }.padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1) }
        }
        Box(Modifier.fillMaxWidth().padding(start = 66.dp, top = 10.dp).height(1.dp).background(Line))
    }
}

/** A branch of the tree of boards. */
@Composable
private fun TreeGroup(name: String, count: Int, closed: Boolean, color: Color, turn: () -> Unit) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().clickable(onClick = turn)) {
        Row(Modifier.padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(20.dp).border(1.dp, color, RoundedCornerShape(5.dp)), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width = 10.dp, height = 1.6.dp).background(color))
                if (closed) Box(Modifier.size(width = 1.6.dp, height = 10.dp).background(color))
            }
            Text(name, Modifier.weight(1f).padding(horizontal = 12.dp), fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = if (closed) Color.White else color)
            Text(count.toString(), fontSize = 12.sp, color = grey)
        }
        if (closed) Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
    }
}

/** A leaf of it, hanging from the line of its branch; boards below it hang one step further in. */
@Composable
private fun TreeBoard(l: ForumLink, last: Boolean, color: Color, open: (String) -> Unit) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    @Composable fun leaf(title: String, sub: String, deep: Int, end: Boolean, u: String) =
        Row(Modifier.fillMaxWidth().clickable { open(u) }.height(androidx.compose.foundation.layout.IntrinsicSize.Min).padding(start = (21 + deep * 24).dp, end = 14.dp)) {
            Box(Modifier.width(20.dp).fillMaxHeight()) {
                Box(Modifier.width(1.dp).fillMaxHeight(if (end) 0.5f else 1f).background(color.copy(alpha = 0.45f)))
                Box(Modifier.align(Alignment.CenterStart).width(14.dp).height(1.dp).background(color.copy(alpha = 0.45f)))
            }
            Text(title, Modifier.weight(1f).padding(vertical = 9.dp), fontSize = if (deep == 0) 15.sp else 14.sp, lineHeight = 19.sp)
            if (sub.isNotBlank()) Text(sub, Modifier.align(Alignment.CenterVertically).padding(start = 10.dp).width(110.dp), fontSize = 11.sp, lineHeight = 14.sp, color = grey, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    Column {
        leaf(l.title, l.sub, 0, last && l.below.isEmpty(), l.url)
        l.below.forEachIndexed { i, (t, u) -> leaf(t, "", 1, i == l.below.lastIndex, u) }
    }
}

@Composable
private fun TopicRow(l: ForumLink, style: String, color: Color, open: () -> Unit) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val under = l.sub
    when (style) {
        // DonanimHaber: tight lines, the board as a tag, the number of answers in a coloured pill
        "tree" -> Row(Modifier.fillMaxWidth().clickable(onClick = open).height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().padding(vertical = 6.dp).background(if (l.pinned) grey else color))
            Column(Modifier.weight(1f)) {
                Row(Modifier.padding(start = 12.dp, end = 14.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.title, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (l.about.isNotBlank()) Text(l.about, fontSize = 12.sp, lineHeight = 16.sp, color = Color(0xFFC8C8CC), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (l.group.isNotBlank()) Text(l.group, Modifier.weight(1f, false).padding(end = 8.dp), fontSize = 11.sp, lineHeight = 14.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (under.isNotBlank()) Text(under, fontSize = 11.sp, lineHeight = 14.sp, color = grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (l.count.isNotBlank()) Text(l.count, Modifier.padding(start = 10.dp).border(1.dp, color, CircleShape).padding(horizontal = 9.dp, vertical = 3.dp), fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = color)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            }
        }
        // R10 and other vBulletin forums: a table, answers and views in a column of their own
        "table" -> Column(Modifier.fillMaxWidth().clickable(onClick = open)) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(58.dp).border(1.dp, Line, RoundedCornerShape(10.dp)).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(l.count.ifBlank { "0" }, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
                    Text(l.views.ifBlank { L("Replies") }, fontSize = 10.sp, lineHeight = 13.sp, color = grey, maxLines = 1)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    if (l.label.isNotBlank()) Text(l.label, fontSize = 11.sp, lineHeight = 14.sp, color = color, maxLines = 1)
                    Text(l.title, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (l.about.isNotBlank()) Text(l.about, fontSize = 12.sp, lineHeight = 16.sp, color = Color(0xFFC8C8CC), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOf(l.group, under).filter { it.isNotBlank() }.joinToString(" \u00b7 "), Modifier.padding(top = 2.dp), fontSize = 11.sp, lineHeight = 14.sp, color = grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        }
        // Platinmods: an app per card, its picture large
        "cards" -> Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, Line, RoundedCornerShape(16.dp)).clickable(onClick = open).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(62.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, Line, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                Text(l.title.take(1).uppercase(), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = color)
                if (l.pic.isNotBlank()) AsyncImage(forumImage(l.pic, l.url), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                if (l.label.isNotBlank()) Text(l.label, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(l.title, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(listOf(under, l.count.let { if (it.isBlank()) "" else it + " " + L("Replies").lowercase() }).filter { it.isNotBlank() }.joinToString(" \u00b7 "), Modifier.padding(top = 2.dp), fontSize = 11.sp, lineHeight = 14.sp, color = grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // phpBB, such as Mobilism: a plain list of releases
        "lines" -> Column(Modifier.fillMaxWidth().clickable(onClick = open)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (l.pinned) grey else color))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(l.title, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (l.about.isNotBlank()) Text(l.about, fontSize = 12.sp, lineHeight = 16.sp, color = Color(0xFFC8C8CC), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (under.isNotBlank()) Text(under, fontSize = 12.sp, lineHeight = 15.sp, color = grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (l.count.isNotBlank()) Text(l.count, fontSize = 12.sp, color = grey)
            }
            Box(Modifier.fillMaxWidth().padding(start = 35.dp).height(1.dp).background(Line))
        }
        else -> FaceTopic(l, color, open)
    }
}

@Composable
private fun FaceTopic(l: ForumLink, color: Color, open: () -> Unit) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().clickable(onClick = open).padding(top = 10.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            ForumFace(l.pic, l.sub.ifBlank { l.title }, 38, l.url)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (l.label.isNotBlank()) Text(l.label, Modifier.padding(bottom = 3.dp).border(1.dp, color, CircleShape).padding(horizontal = 8.dp, vertical = 1.dp), fontSize = 10.sp, lineHeight = 13.sp, color = color, maxLines = 1)
                Text(l.title, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (l.about.isNotBlank()) Text(l.about, fontSize = 12.sp, lineHeight = 16.sp, color = Color(0xFFC8C8CC), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (l.sub.isNotBlank()) Text(l.sub, fontSize = 12.sp, lineHeight = 16.sp, color = grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (l.pinned) Icon(Icons.Outlined.PushPin, L("Pinned"), Modifier.padding(end = 6.dp).size(15.dp), tint = grey)
            if (l.count.isNotBlank()) { Icon(Icons.Outlined.ModeComment, null, Modifier.size(14.dp), tint = grey); Text(l.count, Modifier.padding(start = 4.dp), fontSize = 12.sp, color = grey) }
        }
        Box(Modifier.fillMaxWidth().padding(start = 66.dp, top = 10.dp).height(1.dp).background(Line))
    }
}

/** One post on black: a tap on its head folds it down to the name and its first words. */
@Composable
private fun ForumCard(p: ForumPost, from: String, closed: Boolean, turn: () -> Unit, follow: (String) -> Unit) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = turn).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.by.isNotBlank()) ForumFace(p.pic, p.by, 38, from)
            Column(Modifier.weight(1f).padding(horizontal = if (p.by.isNotBlank()) 10.dp else 0.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (p.by.isNotBlank()) Text(p.by, Modifier.weight(1f, false), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = nameColor(p.by), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (p.best) Text(L("Solution"), Modifier.padding(start = 8.dp).border(1.dp, Color(0xFF16C47F), CircleShape).padding(horizontal = 8.dp, vertical = 1.dp), fontSize = 10.sp, lineHeight = 13.sp, color = Color(0xFF16C47F))
                }
                val under = if (closed) p.blocks.firstOrNull { it.kind == "t" || it.kind == "h" }?.text.orEmpty().replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1").replace("**", "") else listOf(p.role, p.at).filter { it.isNotBlank() }.joinToString(" \u00b7 ")
                if (under.isNotBlank()) Text(under, fontSize = 11.sp, lineHeight = 15.sp, color = grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (p.no.isNotBlank()) Text(p.no, fontSize = 11.sp, color = grey)
            Icon(if (closed) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, null, Modifier.padding(start = 6.dp).size(20.dp), tint = grey)
        }
        if (!closed) {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) { ForumBlocks(p.blocks, from, follow) }
            }
            if (p.likes.isNotBlank()) Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.ThumbUp, null, Modifier.size(14.dp), tint = grey)
                Text(p.likes, Modifier.padding(start = 6.dp), fontSize = 11.sp, lineHeight = 14.sp, color = grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else Box(Modifier.height(10.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
    }
}

@Composable
private fun ForumBlocks(blocks: List<ForumBlock>, from: String, follow: (String) -> Unit) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val tap by androidx.compose.runtime.rememberUpdatedState(follow)
    // the pictures of a post are turned through in the viewer
    val pics = remember(blocks) { blocks.filter { it.kind == "i" }.map { GalleryItem(it.full.ifBlank { it.url }, false, link = from) } }
    blocks.forEach { b ->
        when (b.kind) {
            "t" -> Text(remember(b) { markdownInline(b.text, Blue) { tap(it) } }, Modifier.padding(bottom = 7.dp), fontSize = 15.sp, lineHeight = 21.sp, color = Color.White)
            "h" -> Text(remember(b) { markdownInline(b.text, Blue) { tap(it) } }, Modifier.padding(top = 6.dp, bottom = 6.dp), fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            "q" -> {
                var open by remember(b) { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min).clip(RoundedCornerShape(10.dp)).border(1.dp, Line, RoundedCornerShape(10.dp)).clickable { open = !open }) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(nameColor(b.by.ifBlank { "?" })))
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                        if (b.by.isNotBlank()) Text(b.by, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = nameColor(b.by))
                        if (b.text.isNotBlank()) Text(b.text, fontSize = 13.sp, lineHeight = 18.sp, color = grey, maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            "c" -> Text(b.text, Modifier.padding(bottom = 8.dp).fillMaxWidth().border(1.dp, Line, RoundedCornerShape(10.dp)).horizontalScroll(rememberScrollState()).padding(10.dp), fontSize = 12.sp, lineHeight = 17.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, color = Color(0xFFE8B49F), softWrap = false)
            "i" -> AsyncImage(forumImage(b.url, from), null, Modifier.padding(bottom = 8.dp).fillMaxWidth().heightIn(min = 60.dp, max = 480.dp).clip(RoundedCornerShape(12.dp))
                .clickable { Nav.push(Screen.Gallery(pics, pics.indexOfFirst { it.src == b.full.ifBlank { b.url } }.coerceAtLeast(0))) }, contentScale = ContentScale.Fit)
            "v" -> Box(Modifier.padding(bottom = 8.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color.Black).border(1.dp, Line, RoundedCornerShape(12.dp))
                .clickable { if ("youtube.com" in b.url) tap(b.url) else Nav.push(Screen.Gallery(listOf(GalleryItem(b.pic + "#v=" + b.url, true, link = from)), 0)) }, contentAlignment = Alignment.Center) {
                if (b.pic.isNotBlank()) AsyncImage(b.pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.PlayArrow, L("Play"), Modifier.size(34.dp), tint = Color.White) }
            }
            "s" -> {
                var open by remember(b) { mutableStateOf(false) }
                Column(Modifier.padding(bottom = 8.dp).fillMaxWidth().border(1.dp, Line, RoundedCornerShape(10.dp))) {
                    Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(b.text.ifBlank { "Spoiler" }, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(18.dp), tint = grey)
                    }
                    if (open) Column(Modifier.padding(horizontal = 10.dp)) { ForumBlocks(b.inner, from, follow) }
                }
            }
            "l", "u" -> Row(Modifier.padding(bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Line, RoundedCornerShape(10.dp)).clickable { tap(b.url) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (b.pic.isNotBlank()) AsyncImage(forumImage(b.pic, from), null, Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                else Icon(Icons.Outlined.Link, null, Modifier.size(20.dp), tint = grey)
                Column(Modifier.padding(start = 10.dp)) {
                    Text(b.text.ifBlank { b.url }, fontSize = 13.sp, lineHeight = 17.sp, color = Blue, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (b.sub.isNotBlank()) Text(b.sub, fontSize = 12.sp, lineHeight = 16.sp, color = grey, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Held sideways the lists stand in two columns, or three; upright in one. */
@Composable
private fun columns(): Int = androidx.compose.ui.platform.LocalConfiguration.current.let { if (it.screenWidthDp <= it.screenHeightDp) 1 else { if (Extra.flag("forum_three")) 3 else 2 } }

@Composable
private fun ColumnsButton() {
    val n = columns()
    if (n > 1) IconButton({ Extra.set("forum_three", n == 2) }, Modifier.size(42.dp)) { Icon(if (n == 2) Icons.Outlined.ViewColumn else Icons.Outlined.ViewAgenda, L("Columns")) }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ForumSites(modifier: Modifier) {
    var adding by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<Pair<String, String>?>(null) }
    val list = sites()
    if (adding) ForumAsk(L("Add a forum"), listOf(L("Name"), L("Address")), { adding = false }) { (name, address) ->
        val url = (if ("://" in address) address.trim() else "https://" + address.trim()).replace("http://", "https://")
        keepSites(list.filterNot { it.second == url } + (name.trim().ifBlank { android.net.Uri.parse(url).host.orEmpty() } to url))
        adding = false
    }
    remove?.let { s ->
        AlertDialog({ remove = null }, title = { Text(s.first) }, text = { Text(L("Remove this forum from the list?")) },
            confirmButton = { TextButton({ keepSites(list - s); remove = null }) { Text(L("Remove")) } }, dismissButton = { TextButton({ remove = null }) { Text(L("Cancel")) } })
    }
    Column(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(L("Forums"), Modifier.weight(1f).padding(start = 18.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            ColumnsButton()
            IconButton({ adding = true }) { Icon(Icons.Outlined.Add, L("Add a forum")) }
        }
        val rest = more.filter { m -> list.none { hostOf(it.second) == hostOf(m.second) } }
        val across = columns()
        LazyVerticalGrid(GridCells.Fixed(across), contentPadding = PaddingValues(bottom = 90.dp)) {
            items(list) { s ->
                Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = { remove = s }) { ForumPlace.path = emptyList(); ForumPlace.search = ""; ForumPlace.feed = ""; ForumPlace.site = s }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ForumFace(siteIcon(s.second), s.first, 44, s.second)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(s.first, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(android.net.Uri.parse(s.second).host.orEmpty(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (rest.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text(L("Add more"), Modifier.padding(start = 18.dp, top = 16.dp, bottom = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(rest) { m ->
                Row(Modifier.fillMaxWidth().clickable { keepSites(list + m) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ForumFace(siteIcon(m.second), m.first, 34, m.second)
                    Text(m.first, Modifier.weight(1f).padding(start = 14.dp), fontSize = 15.sp)
                    Icon(Icons.Outlined.Add, L("Add a forum"), Modifier.size(20.dp))
                }
            }
        }
    }
}

/** Name and password for a forum, typed into Booper's own boxes and handed to the forum's form; nothing of it is kept. */
@Composable
private fun ForumSignIn(title: String, close: () -> Unit, page: () -> Unit, enter: suspend (String, String) -> Unit) {
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var seen by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun go() { if (!busy && user.isNotBlank() && password.isNotEmpty()) { busy = true; scope.launch { enter(user.trim(), password) } } }
    AlertDialog({ if (!busy) close() }, containerColor = Color.Black, title = { Text(title) }, text = {
        Column {
            OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), label = { Text(L("User name or e-mail")) }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email, imeAction = androidx.compose.ui.text.input.ImeAction.Next))
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(L("Password")) }, singleLine = true,
                visualTransformation = if (seen) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                trailingIcon = { TextButton({ seen = !seen }) { Text(if (seen) L("Hide") else L("Show")) } },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, imeAction = androidx.compose.ui.text.input.ImeAction.Go),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { go() }))
            TextButton(page, enabled = !busy) { Text(L("Open the sign-in page instead")) }
            if (busy) Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp) }
        }
    }, confirmButton = { TextButton({ go() }, enabled = !busy && user.isNotBlank() && password.isNotEmpty()) { Text(L("Sign in")) } },
        dismissButton = { TextButton(close, enabled = !busy) { Text(L("Cancel")) } })
}

/** Forums worth a tap to add. */
private val more = listOf(
    "XDA" to "https://xdaforums.com/", "TechPowerUp" to "https://www.techpowerup.com/forums/", "MacRumors" to "https://forums.macrumors.com/",
    "Home Assistant" to "https://community.home-assistant.io/", "Kadınlar Kulübü" to "https://www.kadinlarkulubu.com/",
)

@Composable
private fun ForumAsk(title: String, fields: List<String>, close: () -> Unit, done: (List<String>) -> Unit) {
    var values by remember { mutableStateOf(List(fields.size) { "" }) }
    AlertDialog(close, title = { Text(title) }, text = {
        Column { fields.forEachIndexed { i, f -> OutlinedTextField(values[i], { v -> values = values.toMutableList().also { it[i] = v } }, Modifier.padding(top = 6.dp), label = { Text(f) }, singleLine = true) } }
    }, confirmButton = { TextButton({ done(values) }, enabled = values.last().isNotBlank()) { Text(L("OK")) } }, dismissButton = { TextButton(close) { Text(L("Cancel")) } })
}
