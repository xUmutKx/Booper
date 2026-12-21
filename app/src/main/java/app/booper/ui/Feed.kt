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
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.NoAdultContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.Settings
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

/** Social tab: posts of the people you follow (Instagram), loaded on demand, nothing is marked as seen. */
private fun redditCookie() = runCatching { android.webkit.CookieManager.getInstance().getCookie("https://www.reddit.com") }.getOrNull().orEmpty()

private fun unesc(u: String) = u.replace("&amp;", "&")

/** Home feed of the signed-in Reddit web session (newest first), read with the WebView's cookies. */
private fun rsp() = app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0)
private var rToken = "" ; private var rTokenUntil = 0L

/** Own Reddit "script" app (id, secret, your username and password): the official API instead of the web session. */
private fun redditToken(): String? {
    val p = rsp(); val id = p.getString("redditId", "").orEmpty(); val sec = p.getString("redditSecret", "").orEmpty()
    val u = p.getString("redditUser", "").orEmpty(); val pw = p.getString("redditPass", "").orEmpty()
    if (id.isBlank() || u.isBlank() || pw.isBlank()) return null
    if (rToken.isNotBlank() && System.currentTimeMillis() < rTokenUntil) return rToken
    val cn = (java.net.URL("https://www.reddit.com/api/v1/access_token").openConnection() as java.net.HttpURLConnection).apply {
        requestMethod = "POST"; doOutput = true; connectTimeout = 12000; readTimeout = 15000
        setRequestProperty("Authorization", "Basic " + android.util.Base64.encodeToString("$id:$sec".toByteArray(), android.util.Base64.NO_WRAP))
        setRequestProperty("User-Agent", "android:app.booper:1.0 (by /u/$u)")
        setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
    }
    cn.outputStream.use { it.write("grant_type=password&username=${java.net.URLEncoder.encode(u, "UTF-8")}&password=${java.net.URLEncoder.encode(pw, "UTF-8")}".toByteArray()) }
    val txt = (if (cn.responseCode == 200) cn.inputStream else cn.errorStream).bufferedReader().readText()
    val o = JSONObject(txt)
    val t = o.optString("access_token")
    if (t.isBlank()) error("Reddit: " + o.optString("error", "login failed"))
    rToken = t; rTokenUntil = System.currentTimeMillis() + (o.optLong("expires_in", 3600) - 120) * 1000
    return t
}

/** Home feed (newest first): official API when an app key is set, otherwise the signed-in web session's cookies. */
private fun redditPage(after: String): Pair<List<FeedPost>, String> {
    val tok = redditToken()
    val c = redditCookie(); if (tok == null && c.isBlank()) return emptyList<FeedPost>() to ""
    val q = "new.json?limit=30&raw_json=1" + if (after.isNotBlank()) "&after=$after" else ""
    val u = java.net.URL(if (tok != null) "https://oauth.reddit.com/" + q.replace("new.json", "new") else "https://old.reddit.com/$q")
    val cn = (u.openConnection() as java.net.HttpURLConnection).apply {
        connectTimeout = 12000; readTimeout = 15000
        if (tok != null) { setRequestProperty("Authorization", "bearer $tok"); setRequestProperty("User-Agent", "android:app.booper:1.0") }
        else { setRequestProperty("Cookie", c); setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; SM-S911B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36") }
        setRequestProperty("Accept", "application/json")
    }
    if (cn.responseCode != 200) error("Reddit " + cn.responseCode + if (tok == null) " – " + L("set a Reddit API key (gear icon)") else "")
    val root = JSONObject(cn.inputStream.bufferedReader().readText()).getJSONObject("data")
    val ch = root.getJSONArray("children"); val out = ArrayList<FeedPost>()
    for (i in 0 until ch.length()) {
        val d = ch.getJSONObject(i).getJSONObject("data")
        val media = ArrayList<FeedMedia>()
        val rv = d.optJSONObject("secure_media")?.optJSONObject("reddit_video") ?: d.optJSONObject("media")?.optJSONObject("reddit_video")
        val gd = d.optJSONObject("gallery_data"); val mm = d.optJSONObject("media_metadata")
        if (rv != null) media.add(FeedMedia((d.optJSONObject("preview")?.optJSONArray("images")?.optJSONObject(0)?.optJSONObject("source")?.optString("url")?.let { unesc(it) } ?: "") + "#v=" + rv.optString("fallback_url"), true))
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
            media, Network.REDDIT, "u/" + d.optString("author") + " · " + d.optInt("num_comments") + " comments", "https://www.reddit.com" + d.optString("permalink"), d.optBoolean("over_18")))
    }
    return out to root.optString("after")
}

/** Social tab: Instagram posts of people you follow + your Reddit home feed, newest first. Stories stay on the inbox screen. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen() {
    val ig = Store.accounts.value.firstOrNull { it.enabled && it.network == Network.INSTAGRAM }
    val rd = Store.accounts.value.firstOrNull { it.enabled && it.network == Network.REDDIT }
    val posts = remember { mutableStateListOf<FeedPost>() }
    var igNext by remember { mutableStateOf("") }
    var rdNext by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var src by remember { mutableStateOf("all") }
    var redditDlg by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val sp = remember { app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0) }
    val hiddenSeen = remember { mutableStateListOf<String>() }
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
                    (0 until m.length()).map { FeedMedia(m.getJSONObject(it).optString("url"), m.getJSONObject(it).optString("type") == "video") }))
            }
            igNext = o.optString("next"); igMore = igNext.isNotBlank()
        }.onFailure { errs.add("Instagram: " + (it.message ?: "")) }
        if (rd != null && (reset || rdMore)) withContext(Dispatchers.IO) { runCatching { redditPage(if (reset) "" else rdNext) } }.onSuccess { (l, n) ->
            fresh.addAll(l); rdNext = n; rdMore = n.isNotBlank()
        }.onFailure { errs.add(it.message ?: "Reddit") }
        if (reset) { posts.clear(); hiddenSeen.clear(); hiddenSeen.addAll(sp.getStringSet("feedSeen", emptySet()).orEmpty()) }
        fresh.filter { f -> posts.none { it.id == f.id } }.let { posts.addAll(it) }
        val sorted = posts.sortedByDescending { it.ts }; posts.clear(); posts.addAll(sorted)
        err = errs.joinToString("\n")
        loading = false
    }
    LaunchedEffect(ig?.id, rd?.id) { load(true) }
    val seen = remember { sp.getStringSet("feedSeen", emptySet()).orEmpty().toMutableSet() }
    fun markSeen(id: String) { if (seen.add(id)) { if (seen.size > 3000) { val keep = seen.toList().takeLast(2000); seen.clear(); seen.addAll(keep) }; sp.edit().putStringSet("feedSeen", HashSet(seen)).apply() } }
    val state = rememberLazyListState()
    LaunchedEffect(state, posts.size) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { if ((igMore || rdMore) && posts.isNotEmpty() && it >= posts.size - 2) load(false) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Social"), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
            IconButton({ scope.launch { load(true) } }) { Icon(Icons.Outlined.Refresh, null) }
            IconButton({ redditDlg = true }) { Icon(Icons.Outlined.Settings, null) }
        }
        if (redditDlg) RedditKeyDialog { redditDlg = false; if (it) { rToken = ""; scope.launch { load(true) } } }
        if (ig == null && rd == null) Text(L("Add an Instagram or Reddit account to see posts here."), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (err.isNotBlank()) Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val subs = posts.filter { it.net == Network.REDDIT && (nsfw || !it.nsfw) }.groupingBy { it.user }.eachCount().entries.sortedByDescending { it.value }.take(8).map { it.key }
            val chips = buildList { add("all" to L("All")); if (ig != null) add("ig" to "Instagram"); if (rd != null) add("rd" to "Reddit"); subs.forEach { add("sub:$it" to it) } }
            chips.forEach { (k, name) -> FilterChip(src == k, { src = k }, { if (k == "rd") NetBadge(Network.REDDIT, Modifier, 22.dp) else Text(name) }) }
            FilterChip(nsfw, { nsfw = !nsfw; sp.edit().putBoolean("feedNsfw", nsfw).apply() }, { Icon(Icons.Outlined.NoAdultContent, "NSFW", Modifier.size(20.dp)) })
        }
        val shown = posts.filter { p -> (nsfw || !p.nsfw) && p.id !in hiddenSeen && when { src == "all" -> true; src == "ig" -> p.net == Network.INSTAGRAM; src == "rd" -> p.net == Network.REDDIT; else -> p.user == src.removePrefix("sub:") } }
        LazyColumn(Modifier.weight(1f).vScrollbar(state), state = state) {
            item(key = "stories") { StoriesRow() }
            itemsIndexed(shown, key = { _, p -> p.id }) { _, p ->
                androidx.compose.runtime.DisposableEffect(p.id) { onDispose { markSeen(p.id) } }
                PostCard(p)
            }
            if (loading) item { Text("…", Modifier.fillMaxWidth().padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PostCard(p: FeedPost) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.pic.isNotBlank()) AsyncImage(p.pic, null, Modifier.size(34.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            else NetTile(p.net, 34.dp)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(p.user, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.extra.isNotBlank()) Text(p.extra, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (p.ts > 0) Text(java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(p.ts)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val pager = rememberPagerState { p.media.size }
        val ctxf = androidx.compose.ui.platform.LocalContext.current
        if (p.media.isNotEmpty()) HorizontalPager(pager, Modifier.fillMaxWidth().aspectRatio(1f).background(Color.Black)) { i ->
            val m = p.media[i]
            Box(Modifier.fillMaxSize().clickable { if (m.video) openVideo(ctxf, m.url) else Nav.push(Screen.MediaView(m.url)) }, contentAlignment = Alignment.Center) {
                AsyncImage(m.url.substringBefore("#v="), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                if (m.video) Box(Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }
        }
        if (p.media.size > 1) Text("${pager.currentPage + 1}/${p.media.size}", Modifier.padding(start = 12.dp, top = 6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val ctx = androidx.compose.ui.platform.LocalContext.current
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.likes != 0L) Text(p.likes.toString() + (if (p.net == Network.REDDIT) " points" else " likes"), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) else Box(Modifier.weight(1f))
            if (p.link.isNotBlank()) Text(L("Share"), Modifier.clickable { ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, p.link), null)) }.padding(8.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
        }
        if (p.caption.isNotBlank()) Text(p.caption, Modifier.padding(horizontal = 12.dp), fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RedditKeyDialog(done: (Boolean) -> Unit) {
    val p = rsp()
    var id by remember { mutableStateOf(p.getString("redditId", "").orEmpty()) }
    var sec by remember { mutableStateOf(p.getString("redditSecret", "").orEmpty()) }
    var user by remember { mutableStateOf(p.getString("redditUser", "").orEmpty()) }
    var pw by remember { mutableStateOf(p.getString("redditPass", "").orEmpty()) }
    androidx.compose.material3.AlertDialog(onDismissRequest = { done(false) }, title = { Text("Reddit API") },
        text = {
            Column {
                Text(L("reddit.com/prefs/apps › create app › type \"script\" (redirect uri: http://localhost). The client id is under the app name."), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.material3.OutlinedTextField(id, { id = it }, label = { Text("Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                androidx.compose.material3.OutlinedTextField(sec, { sec = it }, label = { Text("Secret") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                androidx.compose.material3.OutlinedTextField(user, { user = it }, label = { Text(L("Reddit username")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                androidx.compose.material3.OutlinedTextField(pw, { pw = it }, label = { Text(L("Reddit password")) }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            }
        },
        confirmButton = { androidx.compose.material3.TextButton({ p.edit().putString("redditId", id.trim()).putString("redditSecret", sec.trim()).putString("redditUser", user.trim()).putString("redditPass", pw).apply(); done(true) }) { Text(L("Save")) } },
        dismissButton = { androidx.compose.material3.TextButton({ done(false) }) { Text(L("Cancel")) } })
}
