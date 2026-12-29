package app.booper.ui

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.data.Extra
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k)
private fun JSONArray?.all(): List<JSONObject> = (0 until (this?.length() ?: 0)).mapNotNull { this!!.optJSONObject(it) }

/** Wikipedia by its open interface. An article's id is its language and its title: "tr:Kalp". */
internal object Wiki {
    val languages = listOf("tr" to "Türkçe", "en" to "English", "de" to "Deutsch", "fr" to "Français", "es" to "Español", "it" to "Italiano", "ru" to "Русский", "ar" to "العربية", "az" to "Azərbaycanca")
    var lang: String get() = Extra.text("wk_lang").ifBlank { if (isTurkish()) "tr" else "en" }; set(v) = Extra.put("wk_lang", v)
    private val title = Regex("^([a-z-]{2,12})(?:\\.m)?\\.wikipedia\\.org$")
    fun link(id: String) = "https://" + id.substringBefore(':') + ".wikipedia.org/wiki/" + android.net.Uri.encode(id.substringAfter(':').replace(' ', '_'), ",:()'")
    /** The article an address leads to; null for everything that is none. */
    fun idOf(url: String): String? {
        val u = android.net.Uri.parse(url); val l = title.find(u.host.orEmpty().lowercase())?.groupValues?.get(1) ?: return null
        if (l == "www") return null
        val p = u.path.orEmpty(); if (!p.startsWith("/wiki/") || p.length < 7) return null
        return l + ":" + p.substring(6).replace('_', ' ')
    }
    private val line = kotlinx.coroutines.sync.Mutex()
    @Volatile private var closedUntil = 0L
    private const val HOUR = 3600_000L
    /** One question at a time and under Booper's own name, as Wikipedia asks of apps; when it wants a pause, it gets one. */
    class Busy : Exception(L("Wikipedia asks for a short pause. Try again in a minute."))
    /** The article as its site shows it, in its own dark look: that is open when the interface for apps wants a pause. */
    fun pageOf(id: String) = link(id).replaceFirst(".wikipedia.org", ".m.wikipedia.org") + "?minervanightmode=1"
    /** [patient]: how many seconds a pause may last before it is given up. */
    private suspend fun fetch(url: String, patient: Long): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { line.withLock {
        var got: String? = null; var n = 0
        while (got == null) {
            (closedUntil - System.currentTimeMillis()).let { if (it > patient * 1000) throw Busy(); if (it > 0) kotlinx.coroutines.delay(it) }
            val cn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            try {
                cn.connectTimeout = 12_000; cn.readTimeout = 20_000
                cn.setRequestProperty("User-Agent", app.booper.engine.Engine.OWN_UA); cn.setRequestProperty("Accept", "application/json")
                val code = cn.responseCode
                if (code in 200..299) got = cn.inputStream.bufferedReader().use { it.readText() }
                else if (code == 429 || code == 503) {
                    val wait = (cn.getHeaderField("Retry-After")?.trim()?.toLongOrNull() ?: 0L).coerceAtLeast(2L shl n)
                    closedUntil = System.currentTimeMillis() + wait.coerceAtMost(120) * 1000
                    if (++n > 3) throw Busy()
                } else error("HTTP $code")
            } finally { cn.disconnect() }
        }
        got!!
    } }
    /** What was asked not longer than [fresh] ago is not asked again; what is older still serves when Wikipedia does not answer. */
    private suspend fun ask(l: String, path: String, fresh: Long = 0, patient: Long = 60): JSONObject {
        val url = "https://$l.wikipedia.org/$path"; if (fresh <= 0) return JSONObject(fetch(url, patient))
        val f = java.io.File(java.io.File(app.booper.engine.Engine.appContext().cacheDir, "wiki").apply { mkdirs() }, app.booper.engine.Engine.hash(url).toString())
        suspend fun had() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { JSONObject(f.readText()) }.getOrNull() }
        if (System.currentTimeMillis() - f.lastModified() < fresh) had()?.let { return it }
        return try {
            val t = fetch(url, patient); val o = JSONObject(t)
            if (!o.has("error")) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching {
                f.parentFile?.listFiles()?.let { all -> if (all.size > 150) all.sortedBy { it.lastModified() }.take(50).forEach { it.delete() } }
                f.writeText(t)
            } }
            o
        } catch (e: CancellationException) { throw e } catch (e: Exception) { had() ?: throw e }
    }
    private fun q(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    /** A picture about as wide as the screen; the small ones the lists name are blurred there. */
    private fun pic(small: JSONObject?, whole: JSONObject?): List<FeedMedia> {
        val s = small?.str("source").orEmpty().ifBlank { return emptyList() }
        return listOf(FeedMedia(if ((whole?.optInt("width") ?: 0) > 960) s.replace(Regex("/\\d+px-"), "/960px-") else s, false))
    }
    private fun summary(l: String, o: JSONObject): Post? {
        val t = o.optJSONObject("titles")?.str("normalized").orEmpty().ifBlank { o.str("title").replace('_', ' ') }; if (t.isBlank()) return null
        return Post("wk", "$l:$t", t, "", "", listOf(o.str("description"), o.str("extract")).filter { it.isNotBlank() }.joinToString("\n"), 0, pic(o.optJSONObject("thumbnail"), o.optJSONObject("originalimage")), link("$l:$t"), likes = o.optLong("views"))
    }
    private fun found(l: String, o: JSONObject) = o.optJSONObject("query")?.optJSONArray("pages").all().sortedBy { it.optInt("index") }.map { p -> val t = p.str("title")
        Post("wk", "$l:$t", t, "", "", p.str("extract").trim(), 0, pic(p.optJSONObject("thumbnail"), null), link("$l:$t")) }
    private const val PROPS = "&prop=extracts%7Cpageimages&exintro=1&explaintext=1&exlimit=max&piprop=thumbnail&pilimit=max&pithumbsize=960"

    suspend fun page(tab: String, word: String, after: String): Pair<List<Post>, String> {
        val l = lang
        if (word.isNotBlank()) {
            val from = after.toIntOrNull() ?: 0
            val o = ask(l, "w/api.php?action=query&format=json&formatversion=2&generator=search&gsrnamespace=0&gsrlimit=20&gsroffset=$from&gsrsearch=" + q(word) + PROPS, 6 * HOUR)
            return found(l, o) to (o.optJSONObject("continue")?.optInt("gsroffset")?.takeIf { it > 0 }?.toString().orEmpty())
        }
        if (tab == "random") return found(l, ask(l, "w/api.php?action=query&format=json&formatversion=2&generator=random&grnnamespace=0&grnlimit=20$PROPS")) to "more"
        // the day's page: what it recommends, what is read most, and what happened on this day in other years
        val back = after.toIntOrNull() ?: 0
        val d = java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(back.toLong())
        val o = ask(l, "api/rest_v1/feed/featured/%d/%02d/%02d".format(java.util.Locale.ROOT, d.year, d.monthValue, d.dayOfMonth), if (back == 0) 2 * HOUR else 72 * HOUR)
        val out = ArrayList<Post>()
        o.optJSONObject("tfa")?.let { summary(l, it)?.let(out::add) }
        o.optJSONArray("news").all().forEach { n -> n.optJSONArray("links").all().firstOrNull()?.let { summary(l, it) }?.let(out::add) }
        o.optJSONObject("mostread")?.optJSONArray("articles").all().take(25).forEach { x -> summary(l, x)?.let(out::add) }
        o.optJSONArray("onthisday").all().forEach { e -> e.optJSONArray("pages").all().firstOrNull()?.let { summary(l, it) }?.let { p ->
            out += Post(p.src, p.id, p.name, "", "", (e.str("year") + ": " + e.str("text")).trim(':', ' ') + "\n" + p.text, 0, p.media, p.link) } }
        return out.distinctBy { it.id } to if (back < 30) "${back + 1}" else ""
    }

    private val sets = Regex("\\s(?:srcset|loading|decoding)=\"[^\"]*\"")
    private val source = Regex("<img[^>]*?\\ssrc=\"([^\"]+)\"")
    /** The body of an article as the site writes it. */
    suspend fun body(id: String, patient: Long = 60): String {
        val o = ask(id.substringBefore(':'), "w/api.php?action=parse&format=json&formatversion=2&prop=text&redirects=1&disableeditsection=1&disabletoc=1&page=" + q(id.substringAfter(':')), 24 * HOUR, patient)
        o.optJSONObject("error")?.let { error(it.str("info").ifBlank { "Wikipedia" }) }
        return o.getJSONObject("parse").getString("text").replace(sets, "").replace("src=\"//", "src=\"https://")
    }
    fun pictures(body: String): List<String> = source.findAll(body).map { it.groupValues[1].replace("&amp;", "&") }.filter { it.startsWith("https://") }.distinct().toList()
    /** White on black, whatever colours its tables bring along. */
    fun dressed(id: String, body: String) = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head><body><h1>" + android.text.TextUtils.htmlEncode(id.substringAfter(':')) + "</h1>" + body +
        "<style>*{background-color:transparent!important;color:inherit!important;border-color:#333!important;max-width:100%!important;box-sizing:border-box}html,body{background:#000!important;color:#eee!important;margin:0}" +
        "body{padding:4px 16px 60px;font:17px/1.6 sans-serif;overflow-wrap:break-word}a,a *{color:#7fb2ff!important;text-decoration:none}h1{font-size:29px;line-height:1.2;margin:10px 0 14px}h2{font-size:23px;border-bottom:1px solid #333;padding-bottom:4px;margin-top:30px}h3{font-size:19px}" +
        "img{height:auto}img.mwe-math-fallback-image-inline,img.mwe-math-fallback-image-display{filter:invert(1)}table{display:block;overflow-x:auto;width:auto!important;float:none!important;margin:12px 0!important;font-size:15px;border-collapse:collapse}td,th{border:1px solid #2a2a2a;padding:5px 8px;text-align:left}" +
        "figure,.thumb,.thumbinner{float:none!important;width:auto!important;margin:14px 0!important;text-align:center}figcaption,.thumbcaption{color:#9a9aa0!important;font-size:14px}.mwe-math-mathml-a11y,.noprint,.mw-editsection,.navbox,.metadata,.ambox{display:none!important}.mw-references-wrap,.reflist,.references{font-size:14px}</style></body></html>"
}

/** An article in a list: its picture, name and first lines. */
@Composable
internal fun WikiCard(p: Post) {
    val kept = Shelf.saved(p.link)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF0C0C0C)).border(1.dp, Color(0xFF232323), RoundedCornerShape(20.dp)).clickable { Nav.push(Screen.PostPage("wk", p.id)) }) {
        p.media.firstOrNull()?.let { AsyncImage(it.url, null, Modifier.fillMaxWidth().height(190.dp).background(Color(0xFF161616)), contentScale = ContentScale.Crop, alignment = androidx.compose.ui.BiasAlignment(0f, -0.4f)) }
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(p.name, Modifier.weight(1f), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            IconButton({ if (kept) Shelf.unsave(p.link) else Shelf.save(Shelf.Take("wk", null, p)) }) { Icon(if (kept) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, L("Save"), Modifier.size(21.dp), tint = Color.White) }
        }
        if (p.text.isNotBlank()) Text(p.text, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), color = Color(0xFFC4C4C8), fontSize = 14.5.sp, lineHeight = 20.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
    }
}

/** One article; what was kept on the phone is there without a connection, pictures included. */
@Composable
internal fun WikiScreen(id: String) {
    val ctx = LocalContext.current; val link = remember(id) { Wiki.link(id) }
    var body by remember(id) { mutableStateOf<String?>(null) }; var page by remember(id) { mutableStateOf(false) }; var err by remember(id) { mutableStateOf("") }; var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, tick) {
        err = ""; Shelf.ready()
        val had = Shelf.article(link); if (had != null) body = had
        else try { body = Wiki.body(id, 3) } catch (e: CancellationException) { throw e } catch (e: Wiki.Busy) { page = true } catch (e: java.io.IOException) { err = L("No connection to the site") } catch (e: Exception) { err = e.message ?: "Error" }
    }
    Amoled { Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
            Text(id.substringAfter(':'), Modifier.weight(1f), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val kept = Shelf.saved(link)
            IconButton({ if (kept) Shelf.unsave(link) else Shelf.save(Shelf.Take("wk", null, Post("wk", id, id.substringAfter(':'), "", "", body?.let { b -> androidx.core.text.HtmlCompat.fromHtml(b.substringAfter("<p>", "").substringBefore("</p>"), 0).toString().take(400) }.orEmpty(), 0, body?.let { Wiki.pictures(it) }.orEmpty().filter { ".svg" !in it }.take(1).map { FeedMedia(it, false) }, link))) }) {
                Icon(if (kept) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, L("Save"), tint = Color.White) }
            IconButton({ shareLink(ctx, link) }) { Icon(Icons.Outlined.Share, L("Share"), tint = Color.White) }
        }
        val b = body
        if (b != null || page) AndroidView({ c -> WebView(c).apply {
            setBackgroundColor(android.graphics.Color.BLACK); settings.javaScriptEnabled = false; settings.builtInZoomControls = true; settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                    val f = Shelf.fileOf(link, r.url.toString()) ?: return null
                    return runCatching { WebResourceResponse(if (".svg" in r.url.toString().substringAfterLast('/') && ".png" !in r.url.toString() || "/render/svg/" in r.url.toString()) "image/svg+xml" else f.inputStream().buffered().use { java.net.URLConnection.guessContentTypeFromStream(it) } ?: "image/jpeg", null, f.inputStream()) }.getOrNull()
                }
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                    val u = r.url.toString(); val to = Wiki.idOf(u)
                    if (to != null && to == id && r.url.fragment != null) return false
                    if (to != null && Regex("\\.(jpe?g|png|gif|svg|webp|tiff?)$", RegexOption.IGNORE_CASE).containsMatchIn(to)) Nav.push(Screen.Gallery(listOf(GalleryItem("https://commons.wikimedia.org/wiki/Special:FilePath/" + android.net.Uri.encode(to.substringAfter(':').substringAfter(':')) + "?width=1280", false, link = u)), 0))
                    else if (to != null) Nav.push(Screen.PostPage("wk", to))
                    else runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, r.url)) }
                    return true
                }
            }
            if (b != null) loadDataWithBaseURL(link, Wiki.dressed(id, b), "text/html", "utf-8", null)
            else { settings.userAgentString = app.booper.engine.Engine.OWN_UA; loadUrl(Wiki.pageOf(id)) }
        } }, Modifier.weight(1f).fillMaxWidth(), onRelease = { it.destroy() })
        else Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (err.isBlank()) CircularProgressIndicator(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp)
            else Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(err, color = Color(0xFFFFB4B4)); TextButton({ tick++ }) { Text(L("Try again"), color = Color.White) } }
        }
    } }
}
