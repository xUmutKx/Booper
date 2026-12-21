package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explicit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private data class FeedMedia(val url: String, val video: Boolean)
private data class FeedPost(val id: String, val user: String, val pic: String, val caption: String, val likes: Long, val ts: Long, val media: List<FeedMedia>,
                            val net: Network = Network.INSTAGRAM, val extra: String = "", val link: String = "", val nsfw: Boolean = false,
                            val author: String = "", val comments: Long = 0, val liker: String = "", val likerPic: String = "", val title: String = "")

private val GREY = Color(0xFF9A9A9F)
private val DIM = Color(0xFF1C1C1E)

/** Reddit cookies live in the account's own WebView profile (not the default cookie jar). Must run on the main thread. */
private fun redditCookieOf(accId: String): String = runCatching {
    val cm = if (app.booper.engine.Engine.multiProfile) runCatching { androidx.webkit.ProfileStore.getInstance().getOrCreateProfile("acc_$accId").cookieManager }.getOrNull() else null
    (cm ?: android.webkit.CookieManager.getInstance()).getCookie("https://www.reddit.com")
}.getOrNull().orEmpty()

private fun FeedPost.toJson() = JSONObject().put("id", id).put("user", user).put("pic", pic).put("caption", caption).put("likes", likes).put("ts", ts)
    .put("net", net.id).put("extra", extra).put("link", link).put("nsfw", nsfw).put("author", author).put("comments", comments)
    .put("liker", liker).put("likerPic", likerPic).put("title", title)
    .put("media", org.json.JSONArray(media.map { JSONObject().put("url", it.url).put("video", it.video) }))
private fun feedPostFrom(o: JSONObject): FeedPost {
    val m = o.optJSONArray("media") ?: org.json.JSONArray()
    return FeedPost(o.optString("id"), o.optString("user"), o.optString("pic"), o.optString("caption"), o.optLong("likes"), o.optLong("ts"),
        (0 until m.length()).map { FeedMedia(m.getJSONObject(it).optString("url"), m.getJSONObject(it).optBoolean("video")) },
        Network.of(o.optString("net", "instagram")), o.optString("extra"), o.optString("link"), o.optBoolean("nsfw"),
        o.optString("author"), o.optLong("comments"), o.optString("liker"), o.optString("likerPic"), o.optString("title"))
}
/** Last loaded posts on disk: the feed opens instantly and still shows when there is no connection. */
private fun feedCache() = java.io.File(app.booper.engine.Engine.appContext().filesDir, "feed_cache.json")
private fun loadFeedCache(): List<FeedPost> = runCatching {
    val a = org.json.JSONArray(feedCache().readText()); (0 until a.length()).map { feedPostFrom(a.getJSONObject(it)) }
}.getOrDefault(emptyList())
private fun saveFeedCache(l: List<FeedPost>) = runCatching { feedCache().writeText(org.json.JSONArray(l.take(200).map { it.toJson() }).toString()) }

/** Posts saved with the bookmark button (kept on the phone). */
private fun savedFile() = java.io.File(app.booper.engine.Engine.appContext().filesDir, "feed_saved.json")
private fun loadSaved(): List<FeedPost> = runCatching { val a = org.json.JSONArray(savedFile().readText()); (0 until a.length()).map { feedPostFrom(a.getJSONObject(it)) } }.getOrDefault(emptyList())
private fun storeSaved(l: List<FeedPost>) = runCatching { savedFile().writeText(org.json.JSONArray(l.map { it.toJson() }).toString()) }

private fun unesc(u: String) = u.replace("&amp;", "&")

/** "9 hours ago" style time. */
private fun ago(ts: Long): String {
    if (ts <= 0) return ""
    val s = (System.currentTimeMillis() - ts) / 1000
    val tr = isTurkish()
    return when {
        s < 60 -> if (tr) "şimdi" else "just now"
        s < 3600 -> (s / 60).let { if (tr) "$it dakika önce" else "$it minute${if (it == 1L) "" else "s"} ago" }
        s < 86400 -> (s / 3600).let { if (tr) "$it saat önce" else "$it hour${if (it == 1L) "" else "s"} ago" }
        s < 7 * 86400 -> (s / 86400).let { if (tr) "$it gün önce" else "$it day${if (it == 1L) "" else "s"} ago" }
        else -> java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(ts))
    }
}
private fun shortAgo(ts: Long): String {
    if (ts <= 0) return ""
    val s = (System.currentTimeMillis() - ts) / 1000
    return when { s < 3600 -> "${s / 60}m"; s < 86400 -> "${s / 3600}h"; s < 30 * 86400 -> "${s / 86400}d"; else -> "${s / (30 * 86400)}mo" }
}
private fun compact(n: Long) = when { n >= 1_000_000 -> "%.1fM".format(n / 1e6); n >= 10_000 -> "${n / 1000}k"; n >= 1000 -> "%.1fk".format(n / 1e3); else -> n.toString() }

/**
 * One page of Reddit with the WebView session's cookies.
 * [path] is "" (home feed), "r/pics+aww" (subreddit or multireddit), "user/x/m/name" (custom feed) or "search:<query>".
 */
private suspend fun redditPage(c: String, path: String, after: String, accId: String?): Pair<List<FeedPost>, String> {
    val rel = when {
        path.startsWith("search:") -> "search.json?sort=new&q=" + java.net.URLEncoder.encode(path.removePrefix("search:"), "UTF-8") + "&"
        path.isBlank() -> "new.json?"
        else -> path.trim('/') + "/new.json?"
    }
    fun get(host: String): java.net.HttpURLConnection = (java.net.URL("https://$host/$rel" + "limit=30&raw_json=1" + if (after.isNotBlank()) "&after=$after" else "").openConnection() as java.net.HttpURLConnection).apply {
        connectTimeout = 12000; readTimeout = 15000; instanceFollowRedirects = true
        if (c.isNotBlank()) setRequestProperty("Cookie", c)
        setRequestProperty("User-Agent", app.booper.engine.Engine.MOBILE_UA)
        setRequestProperty("Accept", "application/json")
    }
    if (c.isBlank() && path.isBlank() && accId == null) error("Reddit: " + L("Login required"))
    val q = rel + "limit=30&raw_json=1" + if (after.isNotBlank()) "&after=$after" else ""
    // plain HTTP first; Reddit often answers 403 to anything that isn't a browser, then read it through a hidden browser with the same login
    val text = runCatching {
        var cn = get("old.reddit.com")
        if (cn.responseCode != 200) cn = get("www.reddit.com")
        if (cn.responseCode == 200) cn.inputStream.bufferedReader().readText() else null
    }.getOrNull() ?: kotlinx.coroutines.withContext(Dispatchers.Main) { app.booper.engine.Engine.webGet(accId, "https://www.reddit.com/$q") }
        ?.takeIf { it.trimStart().startsWith("{") } ?: error("Reddit: " + L("could not load (blocked)"))
    val root = JSONObject(text).getJSONObject("data")
    val ch = root.getJSONArray("children"); val out = ArrayList<FeedPost>()
    for (i in 0 until ch.length()) {
        val d = ch.getJSONObject(i).getJSONObject("data")
        val media = ArrayList<FeedMedia>()
        val rv = d.optJSONObject("secure_media")?.optJSONObject("reddit_video") ?: d.optJSONObject("media")?.optJSONObject("reddit_video")
        val gd = d.optJSONObject("gallery_data"); val mm = d.optJSONObject("media_metadata")
        val preview = d.optJSONObject("preview")?.optJSONArray("images")?.optJSONObject(0)?.optJSONObject("source")?.optString("url")?.takeIf { it.isNotBlank() }?.let(::unesc)
        if (rv != null) media.add(FeedMedia(rv.optString("fallback_url"), true))
        else if (gd != null && mm != null) {
            val its = gd.getJSONArray("items")
            for (k in 0 until its.length()) { val m = mm.optJSONObject(its.getJSONObject(k).optString("media_id")); val su = m?.optJSONObject("s")?.let { it.optString("u").ifBlank { it.optString("gif") } }.orEmpty(); if (su.isNotBlank()) media.add(FeedMedia(unesc(su), false)) }
        } else {
            val url = d.optString("url")
            if (Regex("""\.(jpe?g|png|webp|gif)(\?.*)?$""", RegexOption.IGNORE_CASE).containsMatchIn(url)) media.add(FeedMedia(url, false))
            else if (preview != null) media.add(FeedMedia(preview, false))
        }
        out.add(FeedPost(d.optString("name"), "r/" + d.optString("subreddit"), "", d.optString("selftext"), d.optLong("score"), d.optLong("created_utc") * 1000,
            media, Network.REDDIT, d.optString("link_flair_text"), "https://www.reddit.com" + d.optString("permalink"), d.optBoolean("over_18"),
            author = "u/" + d.optString("author"), comments = d.optLong("num_comments"), title = d.optString("title")))
    }
    return out to root.optString("after")
}

/**
 * Social: stories on top (Instagram, WhatsApp statuses), then Instagram posts of people you follow and Reddit
 * (home, subreddits, multireddits, search), newest first. AMOLED black, nothing is marked as seen or liked.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen() {
    val ig = Store.accounts.value.firstOrNull { it.enabled && it.network == Network.INSTAGRAM }
    val rd = Store.accounts.value.firstOrNull { it.enabled && it.network == Network.REDDIT }
    val sp = remember { app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0) }
    val posts = remember { mutableStateListOf<FeedPost>().apply { addAll(loadFeedCache()) } }
    val saved = remember { mutableStateListOf<FeedPost>().apply { addAll(loadSaved()) } }
    var igNext by remember { mutableStateOf("") }
    var rdNext by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var src by remember { mutableStateOf("all") }
    var nsfw by remember { mutableStateOf(sp.getBoolean("feedNsfw", false)) }
    var blocked by remember { mutableStateOf(sp.getStringSet("feedBlocked", emptySet())?.toSet() ?: emptySet()) }
    var subs by remember { mutableStateOf(sp.getStringSet("feedSubs", emptySet())?.toSet() ?: emptySet()) }
    var igMore by remember { mutableStateOf(ig != null) }
    var rdMore by remember { mutableStateOf(rd != null) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var addSub by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<FeedPost?>(null) }
    var srcIds by remember { mutableStateOf(setOf<String>()) }   // posts that belong to the opened subreddit / multireddit / search
    val scope = rememberCoroutineScope()
    // the Reddit source behind the selected chip ("" = home feed)
    val rdPath = when { src.startsWith("search:") -> src; src.startsWith("rsub:") -> src.removePrefix("rsub:").let { if (it.startsWith("user/") || it.startsWith("r/")) it else "r/$it" }; else -> "" }
    val needIg = src == "all" || src == "ig"
    val needRd = src == "all" || src == "rd" || rdPath.isNotBlank()

    suspend fun load(reset: Boolean) {
        if (loading || (ig == null && rd == null && rdPath.isBlank())) return
        loading = true; err = ""
        val fresh = ArrayList<FeedPost>()
        val errs = ArrayList<String>()
        if (ig != null && needIg && (reset || igMore)) withContext(Dispatchers.IO) { runCatching { JSONObject(Native.igFeed(ig.id, if (reset) "" else igNext)) } }.onSuccess { o ->
            val a = o.optJSONArray("posts")
            if (a != null) for (i in 0 until a.length()) {
                val p = a.getJSONObject(i); val m = p.getJSONArray("media")
                fresh.add(FeedPost(p.optString("id"), p.optString("user"), p.optString("pic"), p.optString("caption"), p.optLong("likes"), p.optLong("ts"),
                    (0 until m.length()).map { FeedMedia(m.getJSONObject(it).optString("url"), m.getJSONObject(it).optString("type") == "video") },
                    link = p.optString("link"), comments = p.optLong("comments"), liker = p.optString("liker"), likerPic = p.optString("likerPic")))
            }
            igNext = o.optString("next"); igMore = igNext.isNotBlank()
        }.onFailure { errs.add("Instagram: " + (it.message ?: "")) }
        val rc = if (rd != null) redditCookieOf(rd.id) else ""
        if ((rd != null || rdPath.isNotBlank()) && needRd && (reset || rdMore)) withContext(Dispatchers.IO) { runCatching { redditPage(rc, rdPath, if (reset) "" else rdNext, rd?.id) } }.onSuccess { (l, n) ->
            fresh.addAll(l); rdNext = n; rdMore = n.isNotBlank()
        }.onFailure { errs.add(it.message ?: "Reddit") }
        // keep what we had (cache) when nothing new could be loaded, e.g. offline
        if (reset && fresh.isNotEmpty() && rdPath.isBlank()) posts.removeAll { p -> (p.net == Network.INSTAGRAM && fresh.any { it.net == Network.INSTAGRAM }) || (p.net == Network.REDDIT && fresh.any { it.net == Network.REDDIT }) }
        if (rdPath.isNotBlank()) { val ids = fresh.filter { it.net == Network.REDDIT }.map { it.id }; srcIds = if (reset) ids.toSet() else srcIds + ids }
        fresh.filter { f -> posts.none { it.id == f.id } }.let { posts.addAll(it) }
        val sorted = posts.sortedByDescending { it.ts }; posts.clear(); posts.addAll(sorted)
        if (fresh.isNotEmpty() && rdPath.isBlank()) withContext(Dispatchers.IO) { saveFeedCache(sorted) }
        err = errs.joinToString("\n")
        loading = false
    }
    LaunchedEffect(ig?.id, rd?.id, src) { srcIds = emptySet(); rdNext = ""; igNext = ""; rdMore = rd != null || rdPath.isNotBlank(); igMore = ig != null; if (src != "saved") load(true) }
    val state = rememberLazyListState()
    LaunchedEffect(state, posts.size, src) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { if (src != "saved" && (igMore || rdMore) && posts.isNotEmpty() && it >= posts.size - 2) load(false) }
    }
    fun isBlocked(p: FeedPost) = p.user in blocked || (p.author.isNotBlank() && p.author in blocked)
    val shown = (if (src == "saved") saved.toList() else posts.toList()).filter { p ->
        (nsfw || !p.nsfw) && !isBlocked(p) && when {
            src == "all" || src == "saved" -> true
            src == "ig" -> p.net == Network.INSTAGRAM
            src == "rd" -> p.net == Network.REDDIT
            src.startsWith("sub:") -> p.user == src.removePrefix("sub:")
            src.startsWith("rsub:") || src.startsWith("search:") -> p.id in srcIds
            else -> true
        }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        // top bar: no title, just back, the sources, search and the NSFW toggle
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (searching) { searching = false; query = "" } else Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = Color.White) }
            if (searching) {
                TextField(query, { query = it }, Modifier.weight(1f), placeholder = { Text(L("Search Reddit"), color = GREY) }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { if (query.isNotBlank()) src = "search:" + query.trim() }),
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Black, unfocusedContainerColor = Color.Black, focusedTextColor = Color.White, unfocusedTextColor = Color.White))
            } else Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val seen = posts.filter { it.net == Network.REDDIT && (nsfw || !it.nsfw) }.groupingBy { it.user }.eachCount().entries.sortedByDescending { it.value }.take(6).map { it.key }
                val chips = buildList {
                    add("all" to L("All")); if (ig != null) add("ig" to "Instagram"); if (rd != null) add("rd" to "Reddit")
                    subs.sorted().forEach { add("rsub:$it" to (if (it.startsWith("user/")) it.substringAfterLast('/') else "r/$it")) }
                    seen.filter { s -> subs.none { "r/$it".equals(s, true) } }.forEach { add("sub:$it" to it) }
                    if (saved.isNotEmpty()) add("saved" to L("Saved"))
                    if (src.startsWith("search:")) add(src to "🔍 " + src.removePrefix("search:"))
                    if (src.startsWith("rsub:") && src.removePrefix("rsub:") !in subs) add(src to "r/" + src.removePrefix("rsub:"))
                }
                chips.forEach { (k, name) ->
                    FilterChip(src == k, { src = k }, { Text(name, fontSize = 13.sp) }, colors = FilterChipDefaults.filterChipColors(containerColor = Color.Black, labelColor = Color.White, selectedContainerColor = DIM, selectedLabelColor = Color.White))
                }
                IconButton({ addSub = true }, Modifier.size(36.dp)) { Icon(Icons.Outlined.Add, L("Add subreddit"), tint = GREY) }
            }
            IconButton({ searching = !searching }) { Icon(if (searching) Icons.Outlined.Close else Icons.Outlined.Search, null, tint = Color.White) }
            IconButton({ nsfw = !nsfw; sp.edit().putBoolean("feedNsfw", nsfw).apply() }) {
                Icon(if (nsfw) Icons.Outlined.Explicit else Icons.Outlined.VisibilityOff, "NSFW", tint = if (nsfw) Color(0xFFFF4500) else GREY)
            }
        }
        if (ig == null && rd == null) Text(L("Add an Instagram or Reddit account to see posts here."), Modifier.padding(20.dp), color = GREY)
        if (err.isNotBlank()) Text(err, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Color(0xFFFF6B6B), fontSize = 13.sp)
        LazyColumn(Modifier.weight(1f), state = state) {
            if (src == "all" && !searching) item(key = "stories") { StoriesRow(inSocial = true) }
            itemsIndexed(shown, key = { _, p -> p.net.id + p.id }) { _, p ->
                val isSaved = saved.any { it.id == p.id }
                val toggleSave: () -> Unit = { if (isSaved) saved.removeAll { it.id == p.id } else saved.add(0, p); storeSaved(saved.toList()) }
                if (p.net == Network.REDDIT) RedditCard(p, { src = "rsub:" + p.user.removePrefix("r/") }, { menuFor = p }, isSaved, toggleSave)
                else InstaCard(p, { menuFor = p }, isSaved, toggleSave)
            }
            if (loading) item { Text("…", Modifier.fillMaxWidth().padding(20.dp), color = GREY) }
            if (!loading && shown.isEmpty() && (posts.isNotEmpty() || src != "all")) item { Text(L("No posts here"), Modifier.fillMaxWidth().padding(20.dp), color = GREY) }
        }
    }
    if (addSub) {
        var v by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { addSub = false }, containerColor = DIM, title = { Text(L("Add subreddit"), color = Color.White) }, text = {
            Column {
                Text(L("A subreddit (pics), a multireddit (pics+aww+earthporn) or a custom feed (user/name/m/feed)."), color = GREY, fontSize = 13.sp)
                TextField(v, { v = it }, singleLine = true, placeholder = { Text("pics+aww") })
            }
        }, confirmButton = { TextButton({
            val n = v.trim().removePrefix("https://www.reddit.com/").removePrefix("/").removePrefix("r/").trim('/')
            if (n.isNotBlank()) { subs = subs + n; sp.edit().putStringSet("feedSubs", subs).apply(); src = "rsub:$n" }
            addSub = false
        }) { Text(L("Add")) } }, dismissButton = { TextButton({ addSub = false }) { Text(L("Cancel")) } })
    }
    menuFor?.let { p ->
        val who = listOf(p.user) + (if (p.author.isNotBlank()) listOf(p.author) else emptyList())
        AlertDialog(onDismissRequest = { menuFor = null }, containerColor = DIM, confirmButton = { TextButton({ menuFor = null }) { Text(L("Close")) } }, text = {
            Column {
                who.forEach { w ->
                    val on = w in blocked
                    Text((if (on) L("Show posts from") else L("Hide posts from")) + " " + w, Modifier.fillMaxWidth().clickable {
                        blocked = if (on) blocked - w else blocked + w; sp.edit().putStringSet("feedBlocked", blocked).apply(); menuFor = null
                    }.padding(vertical = 14.dp), color = Color.White, fontSize = 16.sp)
                }
                if (src.startsWith("rsub:")) Text(L("Remove this feed"), Modifier.fillMaxWidth().clickable {
                    subs = subs - src.removePrefix("rsub:"); sp.edit().putStringSet("feedSubs", subs).apply(); src = "all"; menuFor = null
                }.padding(vertical = 14.dp), color = Color(0xFFFF6B6B), fontSize = 16.sp)
            }
        })
    }
}

private fun openLink(ctx: android.content.Context, url: String) { if (url.isNotBlank()) runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) } }
private fun shareLink(ctx: android.content.Context, url: String) = runCatching {
    ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, url), null))
}

/** Swipeable media with page dots (Instagram carousel). */
@Composable
private fun MediaPager(p: FeedPost, ratio: Float, onOpen: (FeedMedia) -> Unit) {
    val pager = rememberPagerState { p.media.size }
    Column {
        HorizontalPager(pager, Modifier.fillMaxWidth().aspectRatio(ratio).background(Color.Black)) { i ->
            val m = p.media[i]
            Box(Modifier.fillMaxSize().clickable { onOpen(m) }, contentAlignment = Alignment.Center) {
                AsyncImage(m.url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                if (m.video) Box(Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }
        }
        if (p.media.size > 1) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
            repeat(p.media.size.coerceAtMost(12)) { i ->
                Box(Modifier.padding(horizontal = 2.dp).size(6.dp).clip(CircleShape).background(if (i == pager.currentPage) Color(0xFF3897F0) else Color(0xFF55555A)))
            }
        }
    }
}

/** Instagram post laid out like the app: header, carousel, ♡ 💬 … 🔖, "Liked by", caption with "more", time. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun InstaCard(p: FeedPost, onMenu: () -> Unit, saved: Boolean, onSave: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var more by remember(p.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Row(Modifier.fillMaxWidth().combinedClickable(onClick = { openLink(ctx, "https://www.instagram.com/${p.user}/") }, onLongClick = onMenu)
            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.pic.isNotBlank()) AsyncImage(p.pic, null, Modifier.size(34.dp).clip(CircleShape), contentScale = ContentScale.Crop) else NetTile(p.net, 34.dp)
            Text(p.user, Modifier.padding(start = 10.dp).weight(1f), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("⋯", Modifier.clickable { onMenu() }.padding(horizontal = 8.dp), color = Color.White, fontSize = 20.sp)
        }
        if (p.media.isNotEmpty()) MediaPager(p, 0.8f) { m -> if (m.video) Player.open(m.url) else Nav.push(Screen.MediaView(m.url)) }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ openLink(ctx, p.link) }) { Icon(Icons.Outlined.FavoriteBorder, null, tint = Color.White, modifier = Modifier.size(27.dp)) }
            if (p.likes > 0) Text(compact(p.likes), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            IconButton({ openLink(ctx, p.link) }) { Icon(Icons.Outlined.ChatBubbleOutline, null, tint = Color.White, modifier = Modifier.size(25.dp)) }
            if (p.comments > 0) Text(compact(p.comments), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            IconButton({ if (p.link.isNotBlank()) shareLink(ctx, p.link) }) { Icon(Icons.Outlined.Share, null, tint = Color.White, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.weight(1f))
            IconButton(onSave) { Icon(if (saved) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, null, tint = Color.White, modifier = Modifier.size(27.dp)) }
        }
        if (p.liker.isNotBlank() && p.likes > 1) Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.likerPic.isNotBlank()) AsyncImage(p.likerPic, null, Modifier.size(20.dp).clip(CircleShape).border(1.dp, Color.Black, CircleShape), contentScale = ContentScale.Crop)
            Text(buildAnnotatedString {
                append(if (isTurkish()) "" else "Liked by ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(p.liker) }
                append(if (isTurkish()) " ve " else " and ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(compact(p.likes - 1) + if (isTurkish()) " diğer kişi" else " others") }
                if (isTurkish()) append(" beğendi")
            }, Modifier.padding(start = 6.dp), color = Color.White, fontSize = 14.sp)
        } else if (p.likes > 0) Text(compact(p.likes) + if (isTurkish()) " beğenme" else " likes", Modifier.padding(horizontal = 14.dp), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        if (p.caption.isNotBlank()) Text(buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(p.user) }
            append(" ")
            if (more || p.caption.length <= 90) append(p.caption) else { append(p.caption.take(80).trimEnd() + "... "); withStyle(SpanStyle(color = GREY)) { append(if (isTurkish()) "devamı" else "more") } }
        }, Modifier.fillMaxWidth().clickable { more = !more }.padding(horizontal = 14.dp, vertical = 4.dp), color = Color.White, fontSize = 14.sp, maxLines = if (more) 60 else 3, overflow = TextOverflow.Ellipsis)
        if (p.comments > 0) Text(if (isTurkish()) "${p.comments} yorumun tümünü gör" else "View all ${p.comments} comments", Modifier.clickable { openLink(ctx, p.link) }.padding(horizontal = 14.dp, vertical = 2.dp), color = GREY, fontSize = 14.sp)
        Text(ago(p.ts), Modifier.padding(horizontal = 14.dp, vertical = 2.dp), color = GREY, fontSize = 12.sp)
    }
}

/** Reddit post in the compact Boost style: r/sub · u/author · 5h, bold title, media, ▲ score · 💬 comments. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun RedditCard(p: FeedPost, onSub: () -> Unit, onMenu: () -> Unit, saved: Boolean, onSave: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var open by remember(p.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().combinedClickable(onClick = { if (p.caption.isNotBlank() && p.media.isEmpty()) open = !open else openLink(ctx, p.link) }, onLongClick = onMenu)
        .padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.user, Modifier.clickable { onSub() }, color = Color(0xFFFF8B60), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(" · " + p.author + " · " + shortAgo(p.ts), color = GREY, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (p.nsfw) Text("NSFW", Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFFFF4500)).padding(horizontal = 4.dp), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Text(p.title.ifBlank { p.caption.take(140) }, Modifier.padding(top = 4.dp), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp)
        if (p.extra.isNotBlank()) Text(p.extra, Modifier.padding(top = 4.dp).clip(RoundedCornerShape(6.dp)).background(DIM).padding(horizontal = 6.dp, vertical = 1.dp), color = GREY, fontSize = 11.sp)
        if (p.caption.isNotBlank()) Text(p.caption, Modifier.padding(top = 6.dp), color = Color(0xFFD0D0D4), fontSize = 14.sp, maxLines = if (open) 200 else 3, overflow = TextOverflow.Ellipsis)
        if (p.media.isNotEmpty()) Box(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(10.dp))) {
            MediaPager(p, if (p.media.size > 1) 1f else 1.25f) { m -> if (m.video) Player.open(m.url) else Nav.push(Screen.MediaView(m.url)) }
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ArrowUpward, null, tint = GREY, modifier = Modifier.size(18.dp))
            Text(compact(p.likes), Modifier.padding(start = 3.dp, end = 16.dp), color = GREY, fontSize = 13.sp)
            Icon(Icons.Outlined.ChatBubbleOutline, null, tint = GREY, modifier = Modifier.size(17.dp))
            Text(compact(p.comments), Modifier.padding(start = 4.dp), color = GREY, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            IconButton(onSave, Modifier.size(34.dp)) { Icon(if (saved) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, null, tint = GREY, modifier = Modifier.size(20.dp)) }
            IconButton({ shareLink(ctx, p.link) }, Modifier.size(34.dp)) { Icon(Icons.Outlined.Share, null, tint = GREY, modifier = Modifier.size(19.dp)) }
        }
    }
    Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0xFF0B0B0C)))
}
