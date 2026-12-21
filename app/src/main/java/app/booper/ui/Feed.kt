package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Explicit
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private data class FeedMedia(val url: String, val video: Boolean)
private data class FeedPost(val id: String, val user: String, val pic: String, val caption: String, val likes: Long, val ts: Long, val media: List<FeedMedia>, val net: Network = Network.INSTAGRAM, val extra: String = "", val link: String = "", val nsfw: Boolean = false)

/** Reddit cookies live in the account's own WebView profile (not the default cookie jar). Must run on the main thread. */
private fun redditCookieOf(accId: String): String = runCatching {
    val cm = if (app.booper.engine.Engine.multiProfile) runCatching { androidx.webkit.ProfileStore.getInstance().getOrCreateProfile("acc_$accId").cookieManager }.getOrNull() else null
    (cm ?: android.webkit.CookieManager.getInstance()).getCookie("https://www.reddit.com")
}.getOrNull().orEmpty()

private fun FeedPost.toJson() = JSONObject().put("id", id).put("user", user).put("pic", pic).put("caption", caption).put("likes", likes).put("ts", ts)
    .put("net", net.id).put("extra", extra).put("link", link).put("nsfw", nsfw)
    .put("media", org.json.JSONArray(media.map { JSONObject().put("url", it.url).put("video", it.video) }))
private fun feedPostFrom(o: JSONObject): FeedPost {
    val m = o.optJSONArray("media") ?: org.json.JSONArray()
    return FeedPost(o.optString("id"), o.optString("user"), o.optString("pic"), o.optString("caption"), o.optLong("likes"), o.optLong("ts"),
        (0 until m.length()).map { FeedMedia(m.getJSONObject(it).optString("url"), m.getJSONObject(it).optBoolean("video")) },
        Network.of(o.optString("net", "instagram")), o.optString("extra"), o.optString("link"), o.optBoolean("nsfw"))
}
/** Last loaded posts on disk: the feed opens instantly and still shows when there is no connection. */
private fun feedCache() = java.io.File(app.booper.engine.Engine.appContext().filesDir, "feed_cache.json")
private fun loadFeedCache(): List<FeedPost> = runCatching {
    val a = org.json.JSONArray(feedCache().readText()); (0 until a.length()).map { feedPostFrom(a.getJSONObject(it)) }
}.getOrDefault(emptyList())
private fun saveFeedCache(l: List<FeedPost>) = runCatching { feedCache().writeText(org.json.JSONArray(l.take(150).map { it.toJson() }).toString()) }

private fun unesc(u: String) = u.replace("&amp;", "&")

/** Home feed of the signed-in Reddit web session (newest first), read with the WebView's cookies. */
private fun redditPage(c: String, after: String): Pair<List<FeedPost>, String> {
    if (c.isBlank()) error("Reddit: " + L("Login required"))
    fun get(host: String): java.net.HttpURLConnection = (java.net.URL("https://$host/new.json?limit=30&raw_json=1" + if (after.isNotBlank()) "&after=$after" else "").openConnection() as java.net.HttpURLConnection).apply {
        connectTimeout = 12000; readTimeout = 15000; instanceFollowRedirects = true
        setRequestProperty("Cookie", c)
        setRequestProperty("User-Agent", app.booper.engine.Engine.MOBILE_UA)
        setRequestProperty("Accept", "application/json")
    }
    var cn = get("old.reddit.com")
    if (cn.responseCode != 200) cn = get("www.reddit.com")
    if (cn.responseCode != 200) error("Reddit " + cn.responseCode)
    val root = JSONObject(cn.inputStream.bufferedReader().readText()).getJSONObject("data")
    val ch = root.getJSONArray("children"); val out = ArrayList<FeedPost>()
    for (i in 0 until ch.length()) {
        val d = ch.getJSONObject(i).getJSONObject("data")
        val media = ArrayList<FeedMedia>()
        val rv = d.optJSONObject("secure_media")?.optJSONObject("reddit_video") ?: d.optJSONObject("media")?.optJSONObject("reddit_video")
        val gd = d.optJSONObject("gallery_data"); val mm = d.optJSONObject("media_metadata")
        if (rv != null) media.add(FeedMedia(rv.optString("fallback_url"), true))
        else if (gd != null && mm != null) {
            val its = gd.getJSONArray("items")
            for (k in 0 until its.length()) { val m = mm.optJSONObject(its.getJSONObject(k).optString("media_id")); val su = m?.optJSONObject("s")?.optString("u").orEmpty(); if (su.isNotBlank()) media.add(FeedMedia(unesc(su), false)) }
        } else {
            val url = d.optString("url")
            if (Regex("""\.(jpe?g|png|webp|gif)(\?.*)?$""", RegexOption.IGNORE_CASE).containsMatchIn(url)) media.add(FeedMedia(url, false))
            else d.optJSONObject("preview")?.optJSONArray("images")?.optJSONObject(0)?.optJSONObject("source")?.optString("url")?.takeIf { it.isNotBlank() }?.let { media.add(FeedMedia(unesc(it), false)) }
        }
        val body = d.optString("selftext")
        out.add(FeedPost(d.optString("name"), "r/" + d.optString("subreddit"), "", d.optString("title") + if (body.isNotBlank()) "\n\n" + body else "", d.optLong("score"), d.optLong("created_utc") * 1000,
            media, Network.REDDIT, "u/" + d.optString("author") + " · " + d.optInt("num_comments") + " 💬", "https://www.reddit.com" + d.optString("permalink"), d.optBoolean("over_18")))
    }
    return out to root.optString("after")
}

/** Social tab: Instagram posts of people you follow + your Reddit home feed, newest first. Stories stay on the inbox screen. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen() {
    val ig = Store.accounts.value.firstOrNull { it.enabled && it.network == Network.INSTAGRAM }
    val rd = Store.accounts.value.firstOrNull { it.enabled && it.network == Network.REDDIT }
    val posts = remember { mutableStateListOf<FeedPost>().apply { addAll(loadFeedCache()) } }
    var igNext by remember { mutableStateOf("") }
    var rdNext by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var src by remember { mutableStateOf("all") }
    val sp = remember { app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0) }
    var nsfw by remember { mutableStateOf(sp.getBoolean("feedNsfw", false)) }
    var igMore by remember { mutableStateOf(ig != null) }
    var rdMore by remember { mutableStateOf(rd != null) }
    suspend fun load(reset: Boolean) {
        if (loading || (ig == null && rd == null)) return
        loading = true; err = ""
        val fresh = ArrayList<FeedPost>()
        val errs = ArrayList<String>()
        if (ig != null && (reset || igMore)) withContext(Dispatchers.IO) { runCatching { JSONObject(Native.igFeed(ig.id, if (reset) "" else igNext)) } }.onSuccess { o ->
            val a = o.optJSONArray("posts")
            if (a != null) for (i in 0 until a.length()) {
                val p = a.getJSONObject(i); val m = p.getJSONArray("media")
                fresh.add(FeedPost(p.optString("id"), p.optString("user"), p.optString("pic"), p.optString("caption"), p.optLong("likes"), p.optLong("ts"),
                    (0 until m.length()).map { FeedMedia(m.getJSONObject(it).optString("url"), m.getJSONObject(it).optString("type") == "video") }, link = p.optString("link")))
            }
            igNext = o.optString("next"); igMore = igNext.isNotBlank()
        }.onFailure { errs.add("Instagram: " + (it.message ?: "")) }
        val rc = if (rd != null) redditCookieOf(rd.id) else ""
        if (rd != null && (reset || rdMore)) withContext(Dispatchers.IO) { runCatching { redditPage(rc, if (reset) "" else rdNext) } }.onSuccess { (l, n) ->
            fresh.addAll(l); rdNext = n; rdMore = n.isNotBlank()
        }.onFailure { errs.add(it.message ?: "Reddit") }
        // keep what we had (cache) when nothing new could be loaded, e.g. offline
        if (reset && fresh.isNotEmpty()) posts.clear()
        fresh.filter { f -> posts.none { it.id == f.id } }.let { posts.addAll(it) }
        val sorted = posts.sortedByDescending { it.ts }; posts.clear(); posts.addAll(sorted)
        if (fresh.isNotEmpty()) withContext(Dispatchers.IO) { saveFeedCache(sorted) }
        err = errs.joinToString("\n")
        loading = false
    }
    LaunchedEffect(ig?.id, rd?.id) { load(true) }
    val state = rememberLazyListState()
    LaunchedEffect(state, posts.size) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { if ((igMore || rdMore) && posts.isNotEmpty() && it >= posts.size - 2) load(false) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Social"), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
            // NSFW filter as an icon toggle
            IconButton({ nsfw = !nsfw; sp.edit().putBoolean("feedNsfw", nsfw).apply() }) {
                Icon(if (nsfw) Icons.Outlined.Explicit else Icons.Outlined.VisibilityOff, "NSFW", tint = if (nsfw) Color(0xFFFF4500) else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (ig == null && rd == null) Text(L("Add an Instagram or Reddit account to see posts here."), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (err.isNotBlank()) Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val subs = posts.filter { it.net == Network.REDDIT && (nsfw || !it.nsfw) }.groupingBy { it.user }.eachCount().entries.sortedByDescending { it.value }.take(8).map { it.key }
            val chips = buildList { add("all" to L("All")); if (ig != null) add("ig" to "Instagram"); if (rd != null) add("rd" to "Reddit"); subs.forEach { add("sub:$it" to it) } }
            chips.forEach { (k, name) -> FilterChip(src == k, { src = k }, { Text(name) }) }
        }
        val shown = posts.filter { p -> (nsfw || !p.nsfw) && when { src == "all" -> true; src == "ig" -> p.net == Network.INSTAGRAM; src == "rd" -> p.net == Network.REDDIT; else -> p.user == src.removePrefix("sub:") } }
        LazyColumn(Modifier.weight(1f), state = state) {
            itemsIndexed(shown, key = { _, p -> p.net.id + p.id }) { _, p -> PostCard(p) }
            if (loading) item { Text("…", Modifier.fillMaxWidth().padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (!loading && shown.isEmpty() && posts.isNotEmpty()) item { Text(L("No posts here"), Modifier.fillMaxWidth().padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PostCard(p: FeedPost) {
    val ctx0 = androidx.compose.ui.platform.LocalContext.current
    val open = { if (p.link.isNotBlank()) runCatching { ctx0.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(p.link))) } }
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Row(Modifier.clickable { open() }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.pic.isNotBlank()) AsyncImage(p.pic, null, Modifier.size(34.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            else NetTile(p.net, 34.dp)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(p.user, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.extra.isNotBlank()) Text(p.extra, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (p.ts > 0) Text(java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(p.ts)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val pager = rememberPagerState { p.media.size }
        if (p.media.isNotEmpty()) HorizontalPager(pager, Modifier.fillMaxWidth().aspectRatio(1f).background(Color.Black)) { i ->
            val m = p.media[i]
            Box(Modifier.fillMaxSize().clickable { if (m.video && p.link.isNotBlank()) open() else Nav.push(Screen.MediaView(m.url)) }, contentAlignment = Alignment.Center) {
                AsyncImage(m.url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                if (m.video) Box(Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }
        }
        if (p.media.size > 1) Text("${pager.currentPage + 1}/${p.media.size}", Modifier.padding(start = 12.dp, top = 6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val ctx = androidx.compose.ui.platform.LocalContext.current
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.likes != 0L) Text((if (p.net == Network.REDDIT) "▲ " else "♥ ") + p.likes, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) else Box(Modifier.weight(1f))
            if (p.link.isNotBlank()) Text(L("Share"), Modifier.clickable { ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, p.link), null)) }.padding(8.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
        }
        if (p.caption.isNotBlank()) Text(p.caption, Modifier.clickable { open() }.padding(horizontal = 12.dp), fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}
