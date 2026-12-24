package app.booper.ui

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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

private data class ForumLink(val title: String, val url: String, val sub: String, val group: String)
private data class ForumPost(val by: String, val at: String, val text: String, val pictures: List<String>)
private data class ForumPage(val title: String, val kind: String, val cats: List<ForumLink>, val threads: List<ForumLink>, val posts: List<ForumPost>, val next: String, val prev: String, val check: Boolean) {
    val empty get() = cats.isEmpty() && threads.isEmpty() && posts.isEmpty()
}

private val presets = listOf(
    "Technopat Sosyal" to "https://www.technopat.net/sosyal/", "DonanımHaber" to "https://forum.donanimhaber.com/", "ShiftDelete" to "https://forum.shiftdelete.net/",
    "Tamindir" to "https://forum.tamindir.com/", "Mobilism" to "https://forum.mobilism.org/", "Platinmods" to "https://platinmods.com/",
    "R10" to "https://www.r10.net/", "TurkMMO" to "https://forum.turkmmo.com/", "FrmTR" to "https://www.frmtr.com/",
)

private fun sites(): List<Pair<String, String>> = Extra.list("forums").mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.ifEmpty { presets }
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

    private fun links(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }.map { ForumLink(it.optString("t"), it.optString("u"), it.optString("s"), it.optString("g")) }
    private fun parse(o: JSONObject): ForumPage {
        val p = o.optJSONArray("posts") ?: JSONArray()
        val posts = (0 until p.length()).map { p.getJSONObject(it) }.map { x ->
            val i = x.optJSONArray("img") ?: JSONArray()
            ForumPost(x.optString("by"), x.optString("at"), x.optString("text"), (0 until i.length()).map { i.getString(it) })
        }
        return ForumPage(o.optString("title"), o.optString("kind"), links(o.optJSONArray("cats") ?: JSONArray()), links(o.optJSONArray("threads") ?: JSONArray()), posts,
            o.optString("next"), o.optString("prev"), o.optBoolean("check"))
    }
}

/** Where the person is in the forums, kept while the app runs. */
private object ForumPlace {
    var site by mutableStateOf<Pair<String, String>?>(null)
    var path by mutableStateOf(listOf<String>())
    var search by mutableStateOf("")
    val pages = HashMap<String, ForumPage>()
}

@Composable
fun ForumPane(modifier: Modifier = Modifier) {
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
            else -> { ForumPlace.site = null; ForumPlace.pages.clear() }
        }
    }
    BackHandler { back() }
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
        if (got != null && !got.empty) ForumPlace.pages[at] = got
    }
    if (asking) ForumAsk(L("Search this forum"), listOf(L("Words")), { asking = false }) { ForumPlace.search = it[0]; asking = false }
    Column(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ back() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            Text(if (words.isNotEmpty()) words else page?.title?.takeIf { ForumPlace.path.isNotEmpty() } ?: site.first, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
            IconButton({ asking = true }) { Icon(Icons.Outlined.Search, L("Search")) }
            IconButton({ again++ }) { Icon(Icons.Outlined.Refresh, L("Try again")) }
            // signing in, writing and browser checks happen on the page itself
            IconButton({ if (show) { show = false; again++ } else show = true }) { Icon(if (show) Icons.Outlined.Close else Icons.Outlined.Language, L("Open page")) }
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
        if (p.posts.isEmpty() && p.cats.size + p.threads.size > 8) OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp), placeholder = { Text(L("Filter this list")) }, singleLine = true, shape = RoundedCornerShape(24.dp))
        fun fits(l: ForumLink) = filter.isBlank() || l.title.contains(filter.trim(), true) || l.sub.contains(filter.trim(), true) || l.group.contains(filter.trim(), true)
        val cats = p.cats.filter { fits(it) }
        val threads = p.threads.filter { fits(it) }
        androidx.compose.runtime.key(at) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 90.dp)) {
                cats.groupBy { it.group }.forEach { (group, list) ->
                    if (group.isNotBlank()) item { Text(group, Modifier.padding(start = 18.dp, top = 14.dp, bottom = 2.dp), color = grey, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    items(list) { l -> ForumRow(l) { go(l.url) } }
                }
                if (cats.isNotEmpty() && threads.isNotEmpty()) item { Text(L("Topics"), Modifier.padding(start = 18.dp, top = 14.dp, bottom = 2.dp), color = grey, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                items(threads) { l -> ForumRow(l) { go(l.url) } }
                items(p.posts) { post -> ForumCard(post, url) }
                if (p.prev.isNotEmpty() || p.next.isNotEmpty()) item {
                    Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        // the pages of one topic take each other's place, so that back leaves the topic
                        fun turn(u: String) { ForumPlace.search = ""; ForumPlace.path = (if (ForumPlace.path.isEmpty()) emptyList() else ForumPlace.path.dropLast(1)) + u }
                        TextButton({ turn(p.prev) }, enabled = p.prev.isNotEmpty()) { Text(L("Previous page")) }
                        TextButton({ turn(p.next) }, enabled = p.next.isNotEmpty()) { Text(L("Next page")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ForumRow(l: ForumLink, open: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 18.dp, vertical = 10.dp)) {
        Text(l.title, fontSize = 15.sp)
        if (l.sub.isNotBlank()) Text(l.sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

@Composable
private fun ForumCard(p: ForumPost, from: String) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF141416)).padding(14.dp)) {
        Text(p.by, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        if (p.at.isNotBlank()) Text(p.at, fontSize = 11.sp, color = grey)
        androidx.compose.foundation.text.selection.SelectionContainer {
            Column {
                // quoted lines stand apart from the answer
                p.text.split('\n').filter { it.isNotBlank() }.forEach { line ->
                    val quoted = line.startsWith("> ")
                    Text(remember(line) { markdownInline(line.removePrefix("> "), Color(0xFF7FB2FF)) }, Modifier.padding(top = 6.dp).padding(start = if (quoted) 12.dp else 0.dp), fontSize = if (quoted) 13.sp else 15.sp, color = if (quoted) grey else Color.White)
                }
            }
        }
        p.pictures.forEach { src ->
            // asked with what the page itself would send: pictures behind a sign-in or a browser check come too
            val request = remember(src) { coil.request.ImageRequest.Builder(ctx).data(src).addHeader("Referer", from).addHeader("User-Agent", Engine.MOBILE_UA)
                .apply { android.webkit.CookieManager.getInstance().getCookie(src)?.let { addHeader("Cookie", it) } }.build() }
            AsyncImage(request, null, Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(max = 480.dp).clip(RoundedCornerShape(12.dp)).clickable { Nav.push(Screen.MediaView(src)) }, contentScale = ContentScale.Fit)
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
                Column(Modifier.fillMaxWidth().combinedClickable(onLongClick = { remove = s }) { ForumPlace.path = emptyList(); ForumPlace.search = ""; ForumPlace.site = s }.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Text(s.first, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(android.net.Uri.parse(s.second).host.orEmpty(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
