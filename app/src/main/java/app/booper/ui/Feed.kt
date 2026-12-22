package app.booper.ui

import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ModeComment
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.foundation.border
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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

internal data class FeedMedia(val url: String, val video: Boolean)
internal data class FeedPost(val id: String, val user: String, val pic: String, val caption: String, val likes: Long, val ts: Long, val media: List<FeedMedia>, val net: Network = Network.INSTAGRAM, val extra: String = "", val link: String = "", val nsfw: Boolean = false, val flair: String = "", val spoiler: Boolean = false, val site: String = "", val joined: Boolean = false, val suggested: Boolean = false)

/** Social tab: posts of the people you follow (Instagram), loaded on demand, nothing is marked as seen. */
private fun redditAcc() = Store.accounts.value.firstOrNull { it.enabled && it.network == Network.REDDIT }?.id
/** Cookies of the signed-in Reddit account; every account has a web profile of its own. */
private fun redditJar() = redditAcc()?.let { app.booper.engine.Engine.cookies(it) } ?: android.webkit.CookieManager.getInstance()
private suspend fun redditCookie() = withContext(Dispatchers.Main) { runCatching { redditJar().getCookie("https://www.reddit.com") }.getOrNull().orEmpty() }

private fun unesc(u: String) = u.replace("&amp;", "&")

/** Home feed of the signed-in Reddit web session (newest first), read with the WebView's cookies. */
private fun rsp() = app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0)
private var rToken = "" ; private var rTokenUntil = 0L

private fun rp(k: String) = app.booper.engine.Safe.unlock(rsp().getString(k, "").orEmpty())
private fun redditAgent() = rp("redditAgent").ifBlank { "android:app.booper:1.0" + rp("redditUser").let { if (it.isBlank()) "" else " (by /u/$it)" } }
private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

/** POST to Reddit's token endpoint with the app's client id (the secret is empty for "installed app" keys). */
private fun redditGrant(form: String): JSONObject {
    val cn = (java.net.URL("https://www.reddit.com/api/v1/access_token").openConnection() as java.net.HttpURLConnection).apply {
        requestMethod = "POST"; doOutput = true; connectTimeout = 12000; readTimeout = 15000
        setRequestProperty("Authorization", "Basic " + android.util.Base64.encodeToString("${rp("redditId")}:${rp("redditSecret")}".toByteArray(), android.util.Base64.NO_WRAP))
        setRequestProperty("User-Agent", redditAgent())
        setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
    }
    cn.outputStream.use { it.write(form.toByteArray()) }
    val txt = (if (cn.responseCode == 200) cn.inputStream else cn.errorStream)?.bufferedReader()?.readText().orEmpty()
    val o = runCatching { JSONObject(txt) }.getOrElse { error("Reddit " + cn.responseCode) }
    if (o.optString("access_token").isBlank()) error("Reddit: " + o.optString("error", "login failed"))
    rToken = o.getString("access_token"); rTokenUntil = System.currentTimeMillis() + (o.optLong("expires_in", 3600) - 120) * 1000
    return o
}

/** Official API token: from a browser sign-in (refresh token) or a "script" app with username and password. */
private fun redditToken(): String? {
    if (rp("redditId").isBlank()) return null
    val refresh = rp("redditRefresh"); val u = rp("redditUser"); val pw = rp("redditPass")
    if (refresh.isBlank() && (u.isBlank() || pw.isBlank() || rp("redditSecret").isBlank())) return null
    if (rToken.isNotBlank() && System.currentTimeMillis() < rTokenUntil) return rToken
    redditGrant(if (refresh.isNotBlank()) "grant_type=refresh_token&refresh_token=${enc(refresh)}" else "grant_type=password&username=${enc(u)}&password=${enc(pw)}")
    return rToken
}

private const val PAGE_TEXT = "(document.querySelector('pre') || document.body || {}).innerText || ''"

/** Blocks a person on Reddit itself, with the signed-in page or the API. */
internal suspend fun redditBlock(name: String): Boolean {
    if (!Regex("[A-Za-z0-9_-]{2,30}").matches(name)) return true // nobody can have this name: nothing to do on Reddit
    fun good(t: String) = runCatching { JSONObject(t).optInt("status") }.getOrDefault(0).let { it in 200..299 || it == 404 }
    if ("reddit_session" in redditCookie()) {
        val js = """(function(){try{var h=JSON.parse($PAGE_TEXT).data.modhash;var x=new XMLHttpRequest();x.open('POST','/api/block_user',false);
x.setRequestHeader('Content-Type','application/x-www-form-urlencoded');x.setRequestHeader('X-Modhash',h);x.send('name=$name&api_type=json&uh='+encodeURIComponent(h));
return JSON.stringify({status:/USER_REQUIRED/.test(x.responseText)?403:x.status});}catch(e){return JSON.stringify({status:0});}})()"""
        if (runCatching { good(webJson("https://old.reddit.com/api/me.json", js)) }.getOrDefault(false)) return true
    }
    return withContext(Dispatchers.IO) { runCatching {
        val tok = redditToken() ?: return@runCatching false
        val cn = (java.net.URL("https://oauth.reddit.com/api/block_user").openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 12000; readTimeout = 15000
            setRequestProperty("Authorization", "bearer $tok"); setRequestProperty("User-Agent", redditAgent()); setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        cn.outputStream.use { it.write("name=$name&api_type=json".toByteArray()) }
        cn.responseCode in 200..299
    }.getOrDefault(false) }
}

/** The JSON page as a hidden WebView sees it, so the signed-in browser session (mature content included) is used. */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
private suspend fun webJson(url: String, script: String = PAGE_TEXT): String = withContext(Dispatchers.Main) {
    redditJar().setCookie("https://old.reddit.com", "over18=1; Domain=.reddit.com; Path=/")
    val w = android.webkit.WebView(app.booper.engine.Engine.appContext())
    redditAcc()?.let { app.booper.engine.Engine.useProfile(w, it) }
    try {
        kotlinx.coroutines.withTimeout(20000) {
            val done = kotlinx.coroutines.CompletableDeferred<String>()
            w.settings.javaScriptEnabled = true
            w.settings.userAgentString = app.booper.engine.Engine.DESKTOP_UA
            w.webViewClient = object : android.webkit.WebViewClient() {
                override fun onPageFinished(v: android.webkit.WebView, u: String) {
                    v.evaluateJavascript(script) { r ->
                        val t = runCatching { org.json.JSONTokener(r).nextValue() as? String }.getOrNull().orEmpty().trim()
                        if (t.startsWith("{") || t.startsWith("[")) done.complete(t)
                    }
                }
            }
            w.loadUrl(url)
            done.await()
        }
    } finally { w.destroy() }
}

/** One Reddit JSON page: the web session first when there is one (it shows what the site shows), else the official API. */
private suspend fun redditGet(path: String): String {
    val session = "reddit_session" in redditCookie()
    // an answer without data is a refusal: then the API gets its chance
    if (session) runCatching { val t = webJson("https://old.reddit.com/$path"); if (t.startsWith("[") || "\"data\"" in t) return t }
    return withContext(Dispatchers.IO) {
        val tok = redditToken()
        val c = redditCookie()
        val u = java.net.URL(if (tok != null) "https://oauth.reddit.com/" + path.replace(".json", "") else "https://old.reddit.com/$path")
        val cn = (u.openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 12000; readTimeout = 15000
            if (tok != null) { setRequestProperty("Authorization", "bearer $tok"); setRequestProperty("User-Agent", redditAgent()) }
            else { setRequestProperty("Cookie", "$c; over18=1"); setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; SM-S911B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36") }
            setRequestProperty("Accept", "application/json")
        }
        if (cn.responseCode != 200) error("Reddit " + cn.responseCode + if (tok == null) " – " + L("set a Reddit API key (gear icon)") else "")
        cn.inputStream.bufferedReader().readText()
    }
}

/** One page of the home feed, of a subreddit ("r/name") or of a search, in the chosen order. */
private suspend fun redditPage(after: String, sort: String, query: String): Pair<List<FeedPost>, String> {
    if (redditCookie().isBlank() && withContext(Dispatchers.IO) { redditToken() } == null) return emptyList<FeedPost>() to ""
    val word = query.trim().removePrefix("/")
    val path = when {
        word.isBlank() -> "$sort.json?"
        word.startsWith("u/", true) -> "user/" + enc(word.substring(2).trim('/')) + "/submitted.json?sort=" + (if (sort == "best" || sort == "rising") "new" else sort) + "&"
        word.startsWith("r/", true) -> "r/" + enc(word.substring(2).trim('/')) + "/" + (if (sort == "best") "hot" else sort) + ".json?"
        else -> "search.json?q=" + enc(word) + "&sort=" + (if (sort == "best") "relevance" else sort) + "&"
    }
    val q = path + "limit=100&raw_json=1&sr_detail=true&include_over_18=on" + (if (sort == "top") "&t=day" else "") + if (after.isNotBlank()) "&after=$after" else ""
    val root = JSONObject(redditGet(q)).getJSONObject("data")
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
        val sr = d.optJSONObject("sr_detail")
        val icon = unesc(sr?.optString("community_icon")?.takeIf { it.startsWith("http") } ?: sr?.optString("icon_img").orEmpty())
        out.add(FeedPost(d.optString("name"), "r/" + d.optString("subreddit"), icon, d.optString("title") + if (body.isNotBlank()) "\n\n" + body else "", d.optLong("score"), d.optLong("created_utc") * 1000,
            media, Network.REDDIT, "u/" + d.optString("author"), "https://www.reddit.com" + d.optString("permalink"), d.optBoolean("over_18"),
            d.optString("link_flair_text").takeIf { it != "null" }.orEmpty(), d.optBoolean("spoiler"), site = d.optString("url").lowercase(), joined = sr?.optBoolean("user_is_subscriber") == true))
    }
    return out to root.optString("after")
}

/** What the Social tab has loaded; it lives outside the screen so opening a picture and coming back keeps everything. */
private object FeedCache {
    val posts = androidx.compose.runtime.mutableStateListOf<FeedPost>()
    val hiddenSeen = androidx.compose.runtime.mutableStateListOf<String>()
    val revealed = androidx.compose.runtime.mutableStateListOf<String>()
    val igNext = mutableStateOf("")
    val rdNext = mutableStateOf("")
    val igMore = mutableStateOf(true)
    val rdMore = mutableStateOf(true)
    val src = mutableStateOf(rp("feedSrc"))
    val typed = mutableStateOf("")
    val query = mutableStateOf("")
    val searching = mutableStateOf(false)
    val list = androidx.compose.foundation.lazy.LazyListState()
    /** Accounts, order and search the posts were loaded for. */
    var loadedFor = ""
    /** Where the suggestions go on. */
    var sgNext = ""
}

/** Social tab: Instagram posts of people you follow + your Reddit home feed, newest first. Stories stay on the inbox screen. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen() {
    val ig = Store.accounts.value.firstOrNull { it.enabled && it.network == Network.INSTAGRAM }
    val rd = Store.accounts.value.firstOrNull { it.enabled && it.network == Network.REDDIT }
    val posts = FeedCache.posts
    var igNext by FeedCache.igNext
    var rdNext by FeedCache.rdNext
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var picked by FeedCache.src
    // one network at a time; tapping the chosen one again shows both together
    val src = when { rd == null -> "ig"; ig == null -> "rd"; picked == "rd" || picked == "all" -> picked; else -> "ig" }
    fun pick(k: String) { picked = k; rsp().edit().putString("feedSrc", k).apply() }
    var sort by remember { mutableStateOf(rp("redditSort").ifBlank { "best" }) }
    var typed by FeedCache.typed
    var query by FeedCache.query
    var searching by FeedCache.searching
    var refreshing by remember { mutableStateOf(false) }
    var turn by remember { mutableStateOf(0) }
    var redditDlg by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val sp = remember { app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0) }
    val hiddenSeen = FeedCache.hiddenSeen
    var nsfw by remember { mutableStateOf(sp.getBoolean("feedNsfw", true)) }
    // posts from subreddits you do not follow, mixed in like on Reddit's own home page
    var suggest by remember { mutableStateOf(sp.getBoolean("feedSuggest", true)) }
    var spoilers by remember { mutableStateOf(sp.getBoolean("feedSpoilers", false)) }
    var blur by remember { mutableStateOf(sp.getBoolean("feedBlur", true)) }
    val revealed = FeedCache.revealed
    fun covered(p: FeedPost) = ((blur && p.nsfw) || (!spoilers && p.spoiler)) && p.id !in revealed
    var igMore by FeedCache.igMore
    var rdMore by FeedCache.rdMore
    suspend fun load(reset: Boolean) {
        if ((loading && !reset) || (ig == null && rd == null)) return
        // a new order or search replaces a load that is still running
        if (reset) turn++
        val mine = turn
        loading = true; err = ""
        try {
        val fresh = ArrayList<FeedPost>()
        val fromReddit = ArrayList<FeedPost>()
        val errs = ArrayList<String>()
        if (ig != null && (if (reset) query.isBlank() else igMore && src != "rd" && query.isBlank())) withContext(Dispatchers.IO) { runCatching { JSONObject(Native.igFeed(ig.id, if (reset) "" else igNext)) } }.onSuccess { o ->
            val a = o.optJSONArray("posts")
            if (a != null) for (i in 0 until a.length()) {
                val p = a.getJSONObject(i); val m = p.getJSONArray("media")
                fresh.add(FeedPost(p.optString("id"), p.optString("user"), p.optString("pic"), p.optString("caption"), p.optLong("likes"), p.optLong("ts"),
                    (0 until m.length()).map { FeedMedia(m.getJSONObject(it).optString("url"), m.getJSONObject(it).optString("type") == "video") }, link = p.optString("link")))
            }
            igNext = o.optString("next"); igMore = igNext.isNotBlank()
        }.onFailure { errs.add("Instagram: " + (it.message ?: "")) }
        if (rd != null && (reset || (rdMore && src != "ig"))) runCatching { redditPage(if (reset) "" else rdNext, sort, query) }.onSuccess { (l, n) ->
            fromReddit.addAll(l); rdNext = n; rdMore = n.isNotBlank()
        }.onFailure { errs.add(it.message ?: "Reddit") }
        if (rd != null && suggest && query.isBlank() && fromReddit.isNotEmpty()) runCatching { redditPage(if (reset) "" else FeedCache.sgNext, "hot", if (nsfw) "r/all" else "r/popular") }.onSuccess { (l, n) ->
            FeedCache.sgNext = n
            val extra = l.filter { !it.joined && fromReddit.none { h -> h.id == it.id } }.shuffled().take(fromReddit.size / 4 + 1).map { it.copy(suggested = true) }
            // one after every fourth post of your own feed
            extra.forEachIndexed { i, p -> fromReddit.add(minOf(fromReddit.size, 4 + i * 5), p) }
        }
        // the screen was left while loading: keep what is already shown
        kotlinx.coroutines.yield()
        if (mine != turn) return
        if (reset) {
            posts.clear(); hiddenSeen.clear()
            // what was already seen is only left out of the home feed, a search or subreddit shows everything
            if (query.isBlank()) hiddenSeen.addAll(sp.getStringSet("feedSeen", emptySet()).orEmpty())
        }
        // "new" goes by time; the other orders keep Reddit's ranking, with Instagram posts in between
        val older = fresh.sortedByDescending { it.ts }
        val page = if (sort == "new") (older + fromReddit).sortedByDescending { it.ts }
            else (0 until maxOf(older.size, fromReddit.size)).flatMap { listOfNotNull(fromReddit.getOrNull(it), older.getOrNull(it)) }
        posts.addAll(page.filter { f -> posts.none { it.id == f.id } })
        err = errs.joinToString("\n")
        FeedCache.loadedFor = "${ig?.id}|${rd?.id}|$sort|$query"
        } finally { if (mine == turn) { loading = false; refreshing = false } }
    }
    fun more() = (igMore && src != "rd" && query.isBlank()) || (rdMore && src != "ig")
    fun fits(p: FeedPost) = (nsfw || !p.nsfw) && (suggest || !p.suggested) && !RedditFilter.hides(p) && when { src == "all" -> true; src == "ig" -> p.net == Network.INSTAGRAM; else -> p.net == Network.REDDIT }
    LaunchedEffect(ig?.id, rd?.id, sort, query) { if (FeedCache.posts.isEmpty() || FeedCache.loadedFor != "${ig?.id}|${rd?.id}|$sort|$query") load(true) }
    val seen = remember { sp.getStringSet("feedSeen", emptySet()).orEmpty().toMutableSet() }
    fun markSeen(id: String) { if (seen.add(id)) { if (seen.size > 3000) { val keep = seen.toList().takeLast(2000); seen.clear(); seen.addAll(keep) }; sp.edit().putStringSet("feedSeen", HashSet(seen)).apply() } }
    val state = FeedCache.list
    // near the end of the list pages are fetched until there is something new to show: a page may hold only seen or filtered posts
    LaunchedEffect(state, ig?.id, rd?.id, query, src, nsfw, sort) {
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to state.layoutInfo.totalItemsCount }.collect { (at, total) ->
            if (at < total - 8) return@collect
            fun count() = posts.count { it.id !in hiddenSeen && fits(it) }
            val enough = count() + 12
            var failed = 0
            while (more() && count() < enough && failed < 3) {
                if (loading) { kotlinx.coroutines.delay(150); continue }
                load(false)
                if (err.isNotBlank()) { failed++; kotlinx.coroutines.delay(2000L * failed) } else { failed = 0; kotlinx.coroutines.delay(300) }
            }
        }
    }
    LaunchedEffect(rd?.id) { if (rd != null) RedditFilter.flush() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Social"), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
            if (rd != null || ig != null) IconButton({
                searching = !searching
                if (!searching) { typed = ""; query = "" } else scope.launch { FeedCache.list.scrollToItem(0) }
            }) { Icon(if (searching) Icons.Outlined.Close else Icons.Outlined.Search, L("Search")) }
            IconButton({ redditDlg = true }) { Icon(Icons.Outlined.Settings, null) }
        }
        if (redditDlg) RedditKeyDialog { redditDlg = false; if (it) { rToken = ""; scope.launch { load(true) } } }
        if (ig == null && rd == null) Text(L("Add an Instagram or Reddit account to see posts here."), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (err.isNotBlank()) Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ig != null && rd != null) listOf("ig" to Network.INSTAGRAM, "rd" to Network.REDDIT).forEach { (k, n) ->
                FilterChip(src == k || src == "all", { if (k == "ig" && query.isNotBlank()) { query = ""; typed = "" }; pick(if (src == k) "all" else k) }, { NetBadge(n, Modifier, 22.dp) })
            }
            FilterChip(nsfw, { nsfw = !nsfw; sp.edit().putBoolean("feedNsfw", nsfw).apply() }, { Icon(Icons.Outlined.NoAdultContent, "NSFW", Modifier.size(20.dp)) })
            if (rd != null) FilterChip(blur, { blur = !blur; revealed.clear(); sp.edit().putBoolean("feedBlur", blur).apply() }, { Icon(Icons.Outlined.BlurOn, L("Blur"), Modifier.size(20.dp)) })
            if (rd != null) FilterChip(spoilers, { spoilers = !spoilers; revealed.clear(); sp.edit().putBoolean("feedSpoilers", spoilers).apply() }, { Text(L("Spoiler")) })
            if (rd != null && src != "ig") FilterChip(suggest, { suggest = !suggest; sp.edit().putBoolean("feedSuggest", suggest).apply(); if (suggest) scope.launch { load(true) } }, { Text(L("Suggestions")) })
            // Reddit's order, folded into one chip
            if (rd != null && src != "ig") Box {
                var menu by remember { mutableStateOf(false) }
                val orders = listOf("best" to "Best", "hot" to "Hot", "new" to "New", "top" to "Top", "rising" to "Rising")
                FilterChip(false, { menu = true }, { Text(orders.firstOrNull { it.first == sort }?.second ?: "Best") },
                    trailingIcon = { Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(18.dp)) })
                androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                    orders.forEach { (k, name) -> androidx.compose.material3.DropdownMenuItem(text = { Text(name) }, onClick = { menu = false; sort = k; rsp().edit().putString("redditSort", k).apply() }) }
                }
            }
        }
        // what is typed looks for accounts on Instagram and for subreddits, people and posts on Reddit, whichever is chosen above
        val goTo = { q: String -> query = q; typed = q; if (q.isNotBlank() && src == "ig") pick("rd") }
        if (searching || query.isNotBlank()) {
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { if (query.isBlank()) runCatching { focus.requestFocus() } }
            androidx.compose.material3.OutlinedTextField(typed, { typed = it; if (it.isBlank()) query = "" }, Modifier.fillMaxWidth().padding(horizontal = 12.dp).focusRequester(focus), singleLine = true, shape = CircleShape,
                placeholder = { Text(if (src == "ig") L("Search Instagram accounts") else L("Search, or r/subreddit")) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { if (src != "ig") goTo(typed.trim()) }))
            if (typed.isNotBlank() && typed.trim() != query) {
                SearchResults(typed.trim(), if (src != "rd") ig?.id else null, src != "ig" && rd != null, Modifier.weight(1f), goTo)
                return@Column
            }
        }
        val fitting = posts.filter { fits(it) }
        val unseen = fitting.filter { it.id !in hiddenSeen }
        // when there is nothing new left the seen ones follow, so the list never ends up empty
        val shown = if (more() || loading) unseen else unseen + fitting.filter { it.id in hiddenSeen }
        // the pictures of the posts below are fetched before they are scrolled to
        val ahead by androidx.compose.runtime.rememberUpdatedState(shown)
        val ctx = androidx.compose.ui.platform.LocalContext.current
        LaunchedEffect(state) {
            snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to ahead.size }.collect { (at, _) ->
                ahead.drop((at - 2).coerceAtLeast(0)).take(6).flatMap { it.media }.map { it.url.substringBefore("#v=") }.filter { it.startsWith("http") }
                    .forEach { coil.Coil.imageLoader(ctx).enqueue(coil.request.ImageRequest.Builder(ctx).data(it).build()) }
            }
        }
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(refreshing, { refreshing = true; scope.launch { load(true) } }, Modifier.weight(1f)) {
        LazyColumn(Modifier.fillMaxSize().vScrollbar(state), state = state) {
            // stories belong to Instagram and WhatsApp, so they step aside on the Reddit filters
            if ((src == "all" || src == "ig") && query.isBlank()) item(key = "stories") { StoriesRow() }
            itemsIndexed(shown, key = { _, p -> p.id }) { at, p ->
                if (at == unseen.size) Text(L("You have seen these before"), Modifier.fillMaxWidth().padding(16.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.runtime.DisposableEffect(p.id) { onDispose { markSeen(p.id) } }
                PostCard(p, covered(p), { revealed.add(p.id) }, { sub -> goTo(sub) }) { url ->
                    // swiping in the viewer goes on through every photo and video of the posts below
                    val all = shown.filterNot { covered(it) }.flatMap { x -> x.media.map { GalleryItem(it.url, it.video, link = x.link) } }
                    Nav.push(Screen.Gallery(all, all.indexOfFirst { it.src == url }.coerceAtLeast(0)))
                }
            }
            if (loading) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp) } }
        }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun PostCard(p: FeedPost, covered: Boolean, reveal: () -> Unit, openSub: (String) -> Unit, whole: Boolean = false, onOpen: (String) -> Unit) {
    var comments by remember { mutableStateOf(false) }
    if (comments) RedditComments(p.link) { comments = false }
    var sharing by remember { mutableStateOf<GalleryItem?>(null) }
    sharing?.let { ShareMediaDialog(it) { sharing = null } }
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.pic.isNotBlank()) AsyncImage(p.pic, null, Modifier.size(34.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            else if (p.net == Network.REDDIT) Box(Modifier.size(34.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape), contentAlignment = Alignment.Center) {
                Text(p.user.removePrefix("r/").take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
            } else NetTile(p.net, 34.dp)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(p.user, Modifier.clickable { if (p.net == Network.REDDIT) openSub(p.user) else igAcc()?.let { Nav.push(Screen.IgProfile(it, p.user)) } }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.extra.isNotBlank()) Text(p.extra, if (p.net == Network.REDDIT) Modifier.clickable { openSub(p.extra) } else Modifier, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (p.suggested) Text(L("Suggested"), Modifier.padding(end = 8.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (p.net == Network.REDDIT && p.nsfw) RedditBlockButton(p)
            if (p.ts > 0) Text(java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(p.ts)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val caption = @Composable {
            if (p.caption.isNotBlank()) Text(if (p.net == Network.REDDIT) redditText(p.caption, MaterialTheme.colorScheme.primary) else androidx.compose.ui.text.AnnotatedString(p.caption.replace(Regex("\\n\\s*\\n"), "\n")), Modifier.padding(horizontal = 12.dp), fontSize = 14.sp,
                maxLines = if (whole) Int.MAX_VALUE else if (p.net == Network.REDDIT) 3 else 4, overflow = TextOverflow.Ellipsis)
        }
        if (p.media.isEmpty()) caption()
        val pager = rememberPagerState { p.media.size }
        // the frame takes the shape of the first picture (very tall ones are limited), so there are no black bars
        var ratio by remember(p.id) { mutableStateOf(mediaRatios[p.id] ?: 1f) }
        // the pictures turn only on a clearly sideways swipe, so scrolling down the list does not move them
        val base = androidx.compose.ui.platform.LocalViewConfiguration.current
        val firm = remember(base) { object : androidx.compose.ui.platform.ViewConfiguration by base { override val touchSlop: Float get() = base.touchSlop * 4f } }
        if (p.media.isNotEmpty()) androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalViewConfiguration provides firm) { HorizontalPager(pager, Modifier.fillMaxWidth().aspectRatio(ratio).background(Color.Black)) { i ->
            val m = p.media[i]
            Box(Modifier.fillMaxSize().clickable { if (covered) reveal() else onOpen(m.url) }, contentAlignment = Alignment.Center) {
                // system blur needs Android 12; older phones get a plain black cover
                if (!covered || android.os.Build.VERSION.SDK_INT >= 31) AsyncImage(m.url.substringBefore("#v="), null, Modifier.fillMaxSize().then(if (covered) Modifier.blur(60.dp) else Modifier), contentScale = ContentScale.Fit, onSuccess = { st ->
                    val d = st.result.drawable
                    if (i == 0 && d.intrinsicWidth > 0 && d.intrinsicHeight > 0) { ratio = (d.intrinsicWidth.toFloat() / d.intrinsicHeight).coerceIn(0.66f, 1.91f); mediaRatios[p.id] = ratio }
                })
                if (covered) Text(if (p.nsfw) "NSFW" else "Spoiler", Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 16.dp, vertical = 8.dp), color = Color.White, fontWeight = FontWeight.SemiBold)
                else if (m.video) Box(Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }
        } }
        if (p.media.size > 1) Text("${pager.currentPage + 1}/${p.media.size}", Modifier.padding(start = 12.dp, top = 6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(horizontal = 12.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.net == Network.INSTAGRAM && p.likes != 0L) Text(p.likes.toString() + " likes", Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) else Box(Modifier.weight(1f))
            val m = p.media.getOrNull(pager.currentPage)
            if (p.net == Network.REDDIT) IconButton({ comments = true }) { Icon(Icons.Outlined.ModeComment, L("Comments"), Modifier.size(22.dp)) }
            if (m != null || p.link.isNotBlank()) IconButton({ sharing = GalleryItem(m?.url.orEmpty(), m?.video == true, link = p.link) }) { Icon(Icons.Outlined.Share, L("Share"), Modifier.size(22.dp)) }
        }
        if (p.media.isNotEmpty()) caption()
        if (p.flair.isNotBlank()) Text(p.flair, Modifier.padding(start = 12.dp, top = 6.dp).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp), fontSize = 12.sp, maxLines = 1)
    }
}

/** Height of each post's picture as seen once, so a post keeps its size when scrolled back to. */
private val mediaRatios = HashMap<String, Float>()

private class RComment(val depth: Int, val author: String, val body: String, val op: Boolean, val mod: Boolean)

private fun readComments(list: org.json.JSONArray, depth: Int, out: MutableList<RComment>) {
    for (i in 0 until list.length()) {
        val o = list.getJSONObject(i)
        if (o.optString("kind") != "t1") continue
        val d = o.getJSONObject("data")
        out.add(RComment(depth, d.optString("author"), d.optString("body"), d.optBoolean("is_submitter"), d.optString("distinguished") == "moderator"))
        d.optJSONObject("replies")?.optJSONObject("data")?.optJSONArray("children")?.let { readComments(it, depth + 1, out) }
    }
}

/** Comments of a post, read only. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun RedditComments(link: String, close: () -> Unit) {
    var list by remember(link) { mutableStateOf<List<RComment>?>(null) }
    var err by remember(link) { mutableStateOf("") }
    LaunchedEffect(link) {
        runCatching {
            val path = link.substringAfter("reddit.com/").trimEnd('/') + ".json?raw_json=1&limit=150&depth=6"
            val children = org.json.JSONArray(redditGet(path)).getJSONObject(1).getJSONObject("data").getJSONArray("children")
            ArrayList<RComment>().also { readComments(children, 0, it) }
        }.onSuccess { list = it }.onFailure { err = it.message ?: "Reddit"; list = emptyList() }
    }
    androidx.compose.material3.ModalBottomSheet(close, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val l = list
        if (l == null) Text("…", Modifier.fillMaxWidth().padding(30.dp))
        else if (l.isEmpty()) Text(err.ifBlank { L("No comments") }, Modifier.fillMaxWidth().padding(30.dp))
        else androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth()) {
            items(l.size) { i ->
                val c = l[i]
                Column(Modifier.fillMaxWidth().padding(start = (14 + minOf(c.depth, 5) * 14).dp, end = 14.dp, top = 6.dp, bottom = 6.dp)) {
                    // every person has a colour of their own
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val col = nameColor(c.author)
                        Box(Modifier.size(20.dp).clip(CircleShape).background(col), contentAlignment = Alignment.Center) { Text(c.author.take(1).uppercase(), color = Color.White, fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold) }
                        Text(c.author, Modifier.padding(start = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = col)
                        if (c.op || c.mod) Text(if (c.mod) "MOD" else "OP", Modifier.padding(start = 6.dp).border(1.dp, col, CircleShape).padding(horizontal = 6.dp), fontSize = 10.sp, lineHeight = 14.sp, color = col)
                    }
                    Text(redditText(c.body, MaterialTheme.colorScheme.primary), Modifier.padding(top = 2.dp), fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun RedditKeyDialog(done: (Boolean) -> Unit) {
    val p = rsp()
    var id by remember { mutableStateOf(rp("redditId")) }
    var sec by remember { mutableStateOf(rp("redditSecret")) }
    var uri by remember { mutableStateOf(rp("redditRedirect").ifBlank { "http://localhost" }) }
    var agent by remember { mutableStateOf(rp("redditAgent")) }
    var user by remember { mutableStateOf(rp("redditUser")) }
    var pw by remember { mutableStateOf(rp("redditPass")) }
    var web by remember { mutableStateOf(false) }
    fun save() {
        val changed = id.trim() != rp("redditId") || uri.trim() != rp("redditRedirect")
        p.edit().putString("redditId", id.trim()).putString("redditSecret", app.booper.engine.Safe.lock(sec.trim())).putString("redditRedirect", uri.trim())
            .putString("redditAgent", agent.trim()).putString("redditUser", user.trim()).putString("redditPass", app.booper.engine.Safe.lock(pw))
            .apply { if (changed) remove("redditRefresh") }.apply()
    }
    if (web) RedditLogin { ok -> web = false; if (ok) done(true) }
    androidx.compose.material3.AlertDialog(onDismissRequest = { done(false) }, title = { Text("Reddit API") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(L("Enter your app's client id, redirect URI and user agent, then sign in. With a \"script\" app the secret, username and password are enough."), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                @Composable fun field(v: String, label: String, hidden: Boolean = false, set: (String) -> Unit) =
                    androidx.compose.material3.OutlinedTextField(v, set, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        visualTransformation = if (hidden) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)
                field(id, "OAuth Client ID") { id = it }
                field(uri, "Redirect URI") { uri = it }
                field(agent, "User Agent") { agent = it }
                field(sec, L("Secret (optional)")) { sec = it }
                field(user, L("Reddit username")) { user = it }
                field(pw, L("Reddit password"), true) { pw = it }
                androidx.compose.material3.OutlinedButton({ save(); web = true }, Modifier.fillMaxWidth().padding(top = 10.dp), enabled = id.isNotBlank() && uri.isNotBlank()) {
                    Text(if (rp("redditRefresh").isBlank()) L("Sign in with Reddit") else L("Signed in · sign in again"))
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton({ save(); done(true) }) { Text(L("Save")) } },
        dismissButton = { androidx.compose.material3.TextButton({ done(false) }) { Text(L("Cancel")) } })
}

/** Reddit's own sign-in page; the redirect back carries the code that is traded for a long-lived token. */
@Composable
private fun RedditLogin(done: (Boolean) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val redirect = rp("redditRedirect")
    val state = remember { java.util.UUID.randomUUID().toString() }
    val url = "https://www.reddit.com/api/v1/authorize.compact?client_id=${enc(rp("redditId"))}&response_type=code&state=$state" +
        "&redirect_uri=${enc(redirect)}&duration=permanent&scope=${enc("identity read history mysubreddits")}"
    androidx.compose.ui.window.Dialog({ done(false) }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        androidx.compose.ui.viewinterop.AndroidView(factory = { c ->
            android.webkit.WebView(c).also { w ->
                w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true
                var used = false
                fun take(u: android.net.Uri): Boolean {
                    if (!u.toString().startsWith(redirect)) return false
                    if (used) return true
                    used = true
                    val code = u.getQueryParameter("code")
                    if (code == null || u.getQueryParameter("state") != state) { done(false); return true }
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching {
                            val o = redditGrant("grant_type=authorization_code&code=${enc(code)}&redirect_uri=${enc(redirect)}")
                            rsp().edit().putString("redditRefresh", app.booper.engine.Safe.lock(o.getString("refresh_token"))).apply()
                        } }
                        r.onFailure { android.widget.Toast.makeText(ctx, it.message, android.widget.Toast.LENGTH_LONG).show() }
                        done(r.isSuccess)
                    }
                    return true
                }
                w.webViewClient = object : android.webkit.WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: android.webkit.WebView, r: android.webkit.WebResourceRequest) = take(r.url)
                    override fun onPageStarted(v: android.webkit.WebView, u: String, f: android.graphics.Bitmap?) { if (take(android.net.Uri.parse(u))) v.stopLoading() }
                }
                w.loadUrl(url)
            }
        }, onRelease = { it.destroy() }, modifier = Modifier.fillMaxSize().statusBarsPadding())
    }
}

/** Reddit's markdown as styled text: bold, italics, struck out, links, headings, quotes and rules. */
private val redditMark = Regex("""(?<!\\)\[([^\]]+)\]\(([^)\s]+)[^)]*\)|(?<!\\)\*\*(.+?)\*\*|(?<!\\)\*([^*\n]+)\*|~~(.+?)~~|(https?://[^\s)\]]+)""")
private val redditEscape = Regex("""\\([\\*_~\[\]()#>.!^+-])""")

@Composable
internal fun redditText(raw: String, link: Color): androidx.compose.ui.text.AnnotatedString = remember(raw, link) {
    val text = raw.trim().lines().map { l ->
        val t = l.trim()
        when {
            t.matches(Regex("""([-_*]\s?){3,}""")) -> "\u2014\u2014\u2014"
            t.matches(Regex("""#{1,6}\s+.+""")) -> "**" + t.trimStart('#').trim().replace("**", "") + "**"
            t.startsWith(">") -> "\u2502 " + t.trimStart('>', '!', ' ')
            t.matches(Regex("""[-*+]\s+.+""")) -> "\u2022 " + t.drop(1).trim()
            t == "&#x200B;" -> ""
            else -> l.trimEnd()
        }
    }.joinToString("\n").replace(Regex("\n{2,}"), "\n")
    androidx.compose.ui.text.buildAnnotatedString { mark(text, link) }
}

private fun androidx.compose.ui.text.AnnotatedString.Builder.mark(t: String, link: Color) {
    fun plain(x: String) = append(redditEscape.replace(x) { it.groupValues[1] })
    fun url(u: String, label: () -> Unit) {
        val full = if (u.startsWith("/")) "https://www.reddit.com$u" else u
        withLink(androidx.compose.ui.text.LinkAnnotation.Url(full, androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = link, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)))) { label() }
    }
    var at = 0
    for (m in redditMark.findAll(t)) {
        plain(t.substring(at, m.range.first))
        val g = m.groupValues
        when {
            g[2].isNotEmpty() -> url(g[2]) { plain(g[1].replace("**", "")) }
            g[3].isNotEmpty() -> withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)) { mark(g[3], link) }
            g[4].isNotEmpty() -> withStyle(androidx.compose.ui.text.SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) { mark(g[4], link) }
            g[5].isNotEmpty() -> withStyle(androidx.compose.ui.text.SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)) { mark(g[5], link) }
            else -> url(g[6]) { append(g[6]) }
        }
        at = m.range.last + 1
    }
    plain(t.substring(at))
}

internal class RedditHit(val name: String, val icon: String, val about: String, val nsfw: Boolean, val joined: Boolean)

/** Subreddits (or people) that match what is typed, with their pictures. */
internal suspend fun redditFind(q: String, people: Boolean): List<RedditHit> {
    val word = q.removePrefix("/").removePrefix("r/").removePrefix("u/").trim()
    val ch = JSONObject(redditGet((if (people) "users" else "subreddits") + "/search.json?q=" + enc(word) + "&limit=" + (if (people) 5 else 12) + "&raw_json=1&include_over_18=on"))
        .getJSONObject("data").getJSONArray("children")
    return (0 until ch.length()).map { ch.getJSONObject(it).getJSONObject("data") }.map { d ->
        val icon = unesc(listOf("community_icon", "icon_img", "snoovatar_img").map { d.optString(it) }.firstOrNull { it.startsWith("http") }.orEmpty())
        if (people) RedditHit("u/" + d.optString("name"), icon, "", d.optJSONObject("subreddit")?.optBoolean("over_18") == true, false)
        else RedditHit("r/" + d.optString("display_name"), icon, shortNumber(d.optLong("subscribers")) + " " + L("members"), d.optBoolean("over18"), d.optBoolean("user_is_subscriber"))
    }.filter { it.name.length > 2 }
}
