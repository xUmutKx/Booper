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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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

private data class ForumLink(val title: String, val url: String, val sub: String, val group: String, val about: String, val pic: String, val label: String, val count: String, val pinned: Boolean, val below: List<Pair<String, String>>)
/** A piece of a post: t text, h heading, q quote, c code, i picture, v video, s spoiler, l file or link, u link card. */
private class ForumBlock(val kind: String, val text: String, val by: String, val url: String, val full: String, val pic: String, val sub: String, val inner: List<ForumBlock>)
private class ForumPost(val by: String, val at: String, val pic: String, val role: String, val no: String, val likes: String, val best: Boolean, val blocks: List<ForumBlock>)
private class ForumPage(val title: String, val label: String, val kind: String, val cats: List<ForumLink>, val threads: List<ForumLink>, val posts: List<ForumPost>, val facts: List<Pair<String, String>>, val buttons: List<Pair<String, String>>,
    val next: String, val prev: String, val at: String, val icon: String, val check: Boolean) {
    val empty get() = cats.isEmpty() && threads.isEmpty() && posts.isEmpty()
}

private val presets = listOf(
    "Technopat Sosyal" to "https://www.technopat.net/sosyal/", "DonanımHaber" to "https://forum.donanimhaber.com/", "ShiftDelete" to "https://forum.shiftdelete.net/",
    "Tamindir" to "https://forum.tamindir.com/", "Mobilism" to "https://forum.mobilism.org/", "Platinmods" to "https://platinmods.com/",
    "R10" to "https://www.r10.net/", "TurkMMO" to "https://forum.turkmmo.com/", "FrmTR" to "https://www.frmtr.com/",
)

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
    fun page(): WebView = web ?: WebView(Engine.appContext()).also { w ->
        w.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; userAgentString = Engine.MOBILE_UA; useWideViewPort = true; loadWithOverviewMode = true }
        w.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                if (web === view) web = null
                (view.parent as? ViewGroup)?.removeView(view); view.destroy(); return true
            }
        }
        w.webChromeClient = WebChromeClient()
        val x = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY); val y = View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY)
        w.measure(x, y); w.layout(0, 0, 1080, 2200); w.onResume()
        web = w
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
        if (!shown) { js("window.__booperOld=1"); w.loadUrl(url) }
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
            "if(!i)return 'n';i.value=$q;var f=i.form;if(f.requestSubmit)f.requestSubmit();else f.submit();return 'y'})()") == "y"
    }

    suspend fun results(): ForumPage? = withContext(Dispatchers.Main) {
        for (i in 0 until 30) {
            delay(600)
            if (js("window.__booperOld||document.readyState==='loading'?'y':'n'") == "n") break
        }
        read("", shown = true)
    }

    private fun objects(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    private fun pairs(a: JSONArray?) = objects(a).map { it.optString("t") to it.optString("u") }
    private fun links(a: JSONArray?) = objects(a).map { ForumLink(it.optString("t"), it.optString("u"), it.optString("s"), it.optString("g"), it.optString("d"), it.optString("p"), it.optString("l"), it.optString("n"), it.optBoolean("pin"), pairs(it.optJSONArray("c"))) }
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
    val pages = HashMap<String, ForumPage>()
    /** Where each page was scrolled to: back leads to the same place. */
    val scroll = HashMap<String, androidx.compose.foundation.lazy.LazyListState>()
}

/** The forums, on black whatever theme the app has. */
@Composable
fun ForumPane(modifier: Modifier = Modifier) = Amoled { ForumBody(modifier.background(Color.Black)) }

@Composable
private fun ForumBody(modifier: Modifier) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val site = ForumPlace.site
    if (site == null) { ForumSites(modifier); return }
    val words = ForumPlace.search
    val url = ForumPlace.path.lastOrNull() ?: site.second
    val at = if (words.isEmpty()) url else "search:$words"
    var page by remember(at) { mutableStateOf(ForumPlace.pages[at]) }
    var busy by remember(at) { mutableStateOf(false) }
    var again by remember(at) { mutableIntStateOf(0) }
    var filter by remember(at) { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    fun go(u: String) { ForumPlace.search = ""; ForumPlace.path = ForumPlace.path + u }
    fun back() {
        when {
            show -> show = false
            ForumPlace.search.isNotEmpty() -> ForumPlace.search = ""
            ForumPlace.path.isNotEmpty() -> ForumPlace.path = ForumPlace.path.dropLast(1)
            else -> { ForumPlace.site = null; ForumPlace.pages.clear(); ForumPlace.scroll.clear() }
        }
    }
    BackHandler { back() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun outside(u: String) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    // a link into the same forum opens here, the others where links open
    fun follow(u: String) {
        val to = android.net.Uri.parse(u); val here = android.net.Uri.parse(site.second)
        val file = Regex("""/(download|attachments?|eklenti)(/|$)|\.(zip|rar|apk|7z|exe|pdf)$""", RegexOption.IGNORE_CASE).containsMatchIn(to.path.orEmpty())
        if (to.host == here.host && !file) go(u) else outside(u)
    }
    LaunchedEffect(at, again, show) {
        if (show || (page != null && again == 0)) return@LaunchedEffect
        busy = true
        val got = if (words.isEmpty()) ForumReader.read(url) else {
            val base = site.second.trimEnd('/') + "/"
            val kind = ForumPlace.pages[site.second]?.kind.orEmpty()
            when (kind) {
                "phpbb" -> ForumReader.read(base + "search.php?keywords=" + android.net.Uri.encode(words))
                "discourse" -> ForumReader.read(base + "search?q=" + android.net.Uri.encode(words))
                else -> {
                    ForumReader.read(if (kind == "xf") base + "search/?type=post" else base)
                    if (ForumReader.submit(words)) ForumReader.results() else null
                }
            }
        }
        busy = false
        page = got
        if (got != null && !got.empty) { ForumPlace.pages[at] = got; keepIcon(site.second, got.icon) }
    }
    if (asking) ForumAsk(L("Search this forum"), listOf(L("Words")), { asking = false }) { ForumPlace.search = it[0]; asking = false }
    // folded posts of this page, by their place
    val folded = remember(at) { androidx.compose.runtime.mutableStateListOf<Int>() }
    val shut = remember(site.second) { androidx.compose.runtime.mutableStateListOf<String>().also { it.addAll(Extra.list("forumShut_" + Engine.hash(site.second))) } }
    fun fold(group: String) { if (!shut.remove(group)) shut.add(group); Extra.keep("forumShut_" + Engine.hash(site.second), shut.toList()) }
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
            IconButton({ asking = true }, Modifier.size(42.dp)) { Icon(Icons.Outlined.Search, L("Search")) }
            IconButton({ again++ }, Modifier.size(42.dp)) { Icon(Icons.Outlined.Refresh, L("Try again")) }
            // signing in, writing and browser checks happen on the page itself
            IconButton({ if (show) { show = false; again++ } else show = true }, Modifier.size(42.dp)) { Icon(if (show) Icons.Outlined.Close else Icons.Outlined.Language, L("Open page")) }
        }
        if (show) {
            AndroidView({ ForumReader.page().also { w -> (w.parent as? ViewGroup)?.removeView(w) } }, Modifier.weight(1f).fillMaxWidth())
            return@Column
        }
        val p = page
        if (busy) Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp) }
        if (!busy && (p == null || p.empty)) Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (p?.check == true) L("The site wants to check the browser first") else L("Nothing could be read from this page"), color = grey)
            TextButton({ show = true }) { Text(L("Open page")) }
        }
        if (p == null) return@Column
        if (p.posts.isEmpty() && p.cats.size + p.threads.size > 8) OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp), placeholder = { Text(L("Filter this list")) }, singleLine = true, shape = RoundedCornerShape(24.dp), leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(20.dp)) })
        fun fits(l: ForumLink) = filter.isBlank() || l.title.contains(filter.trim(), true) || l.sub.contains(filter.trim(), true) || l.group.contains(filter.trim(), true)
        val cats = p.cats.filter { fits(it) }
        val threads = p.threads.filter { fits(it) }
        val place = remember(at) { ForumPlace.scroll.getOrPut(at) { androidx.compose.foundation.lazy.LazyListState() } }
        androidx.compose.runtime.key(at) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = place, contentPadding = PaddingValues(bottom = 90.dp)) {
                cats.groupBy { it.group }.forEach { (group, list) ->
                    // what is searched for is shown, folded or not
                    val closed = group.isNotBlank() && group in shut && filter.isBlank()
                    if (group.isNotBlank()) item(contentType = "group") { ForumGroup(group, list.size, closed) { fold(group) } }
                    if (!closed) items(list, contentType = { "board" }) { l -> BoardRow(l, { go(l.url) }) { go(it) } }
                }
                val topics = L("Topics")
                val closed = cats.isNotEmpty() && topics in shut && filter.isBlank()
                if (cats.isNotEmpty() && threads.isNotEmpty()) item(contentType = "group") { ForumGroup(topics, threads.size, closed) { fold(topics) } }
                if (!closed) items(threads, contentType = { "topic" }) { l -> TopicRow(l) { go(l.url) } }
                if (p.buttons.isNotEmpty()) item {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        p.buttons.forEach { (t, u) -> OutlinedButton({ follow(u) }) { Text(t, color = Color.White) } }
                    }
                }
                if (p.facts.isNotEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) {
                        p.facts.forEach { (k, v) -> Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Text(k, Modifier.weight(1f), fontSize = 13.sp, color = grey); Text(v, fontSize = 13.sp) } }
                    }
                }
                items(p.posts.size, contentType = { "post" }) { i -> ForumCard(p.posts[i], url, i in folded, { if (!folded.remove(i)) folded.add(i) }) { follow(it) } }
                if (p.prev.isNotEmpty() || p.next.isNotEmpty()) item {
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
private fun ForumGroup(name: String, count: Int, closed: Boolean, turn: () -> Unit) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().clickable(onClick = turn).padding(start = 18.dp, end = 14.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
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

@Composable
private fun TopicRow(l: ForumLink, open: () -> Unit) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().clickable(onClick = open).padding(top = 10.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            ForumFace(l.pic, l.sub.ifBlank { l.title }, 38, l.url)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (l.label.isNotBlank()) Text(l.label, Modifier.padding(bottom = 3.dp).border(1.dp, Color(0xFF16C47F), CircleShape).padding(horizontal = 8.dp, vertical = 1.dp), fontSize = 10.sp, lineHeight = 13.sp, color = Color(0xFF16C47F), maxLines = 1)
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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ForumSites(modifier: Modifier) {
    var adding by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<Pair<String, String>?>(null) }
    var filter by remember { mutableStateOf("") }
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
            OutlinedTextField(filter, { filter = it }, Modifier.weight(1f).padding(start = 14.dp), placeholder = { Text(L("Filter this list")) }, singleLine = true, shape = RoundedCornerShape(24.dp))
            IconButton({ adding = true }) { Icon(Icons.Outlined.Add, L("Add a forum")) }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 90.dp)) {
            items(list.filter { filter.isBlank() || it.first.contains(filter.trim(), true) || it.second.contains(filter.trim(), true) }) { s ->
                Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = { remove = s }) { ForumPlace.path = emptyList(); ForumPlace.search = ""; ForumPlace.site = s }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ForumFace(siteIcon(s.second), s.first, 44, s.second)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(s.first, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(android.net.Uri.parse(s.second).host.orEmpty(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ForumAsk(title: String, fields: List<String>, close: () -> Unit, done: (List<String>) -> Unit) {
    var values by remember { mutableStateOf(List(fields.size) { "" }) }
    AlertDialog(close, title = { Text(title) }, text = {
        Column { fields.forEachIndexed { i, f -> OutlinedTextField(values[i], { v -> values = values.toMutableList().also { it[i] = v } }, Modifier.padding(top = 6.dp), label = { Text(f) }, singleLine = true) } }
    }, confirmButton = { TextButton({ done(values) }, enabled = values.last().isNotBlank()) { Text(L("OK")) } }, dismissButton = { TextButton(close) { Text(L("Cancel")) } })
}
