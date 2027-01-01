package app.booper.ui

import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.ui.res.vectorResource
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ModeComment
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.foundation.border
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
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
import app.booper.data.glyph
import app.booper.data.Store
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class FeedMedia(val url: String, val video: Boolean)
internal data class FeedPost(val id: String, val user: String, val pic: String, val caption: String, val likes: Long, val ts: Long, val media: List<FeedMedia>, val net: Network = Network.INSTAGRAM, val extra: String = "", val link: String = "", val nsfw: Boolean = false, val flair: String = "", val spoiler: Boolean = false, val site: String = "", val joined: Boolean = false, val suggested: Boolean = false, /** Its number on the own Lemmy server; 0 for the other networks. */ val lemmy: Long = 0,
    /** The little pictures of its flair: "code<tab>address" on each line. */ val marks: String = "") {
    /** The same thing posted in several Lemmy communities has one of these, though every post has its own id. */
    val twin: String = if (lemmy == 0L) "" else "lx" + app.booper.engine.Engine.hash(site.ifBlank { caption.take(300).lowercase() }).take(16)
}

/** Social tab: posts of the people you follow (Instagram), loaded on demand, nothing is marked as seen. */
/** The accounts of a network Social can show; the chosen one is kept, else it is the first. */
private fun socialAccs(n: Network) = Store.accounts.value.filter { it.enabled && it.network == n && (n != Network.DISCORD || it.loggedIn) }
private val picks = androidx.compose.runtime.mutableStateMapOf<Network, String>()
internal fun socialAcc(n: Network): app.booper.data.Account? = socialAccs(n).let { l -> val id = picks[n] ?: rsp().getString("socialAcc_" + n.id, "").orEmpty(); l.firstOrNull { it.id == id } ?: l.firstOrNull() }
private fun useSocial(n: Network, id: String) {
    rsp().edit().putString("socialAcc_" + n.id, id).apply()
    if (n == Network.REDDIT) { mySubs = null; joinedNow.clear() }
    picks[n] = id
}
private class SocialLine(val on: Boolean, val line: @Composable () -> Unit)
/** What Social can show, with the accounts of each: a tap goes there, plus signs in one more. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun SocialSheet(close: () -> Unit, open: () -> Unit) {
    var form by remember { mutableStateOf("") }
    fun show(page: String) {
        close()
        Places.enter("page:$page") {
            FeedCache.query.value = ""; FeedCache.typed.value = ""; FeedCache.searching.value = false
            FeedCache.src.value = page; rsp().edit().putString("feedSrc", page).apply(); app.booper.data.Extra.set("hide_$page", false); open()
        }
    }
    if (form == "gh") { val had = app.booper.engine.GitHub.accounts.size; app.booper.ui.GitAccounts { if (app.booper.engine.GitHub.on && had == 0) show("gh") else close() }; return }
    if (form == "lemmy") { LemmyDialog { Lemmy.shown = true; if (Lemmy.on) show("lm") else close() }; return }
    if (form == "bs") { BskyLogin { if (Bsky.me != null) { app.booper.data.Extra.set("page_bs", true); show("bs") } else close() }; return }
    val accounts by Store.accounts.collectAsState()
    val sheetScope = androidx.compose.runtime.rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun add(n: Network, page: String) {
        close(); FeedCache.src.value = page; rsp().edit().putString("feedSrc", page).apply()
        val a = Store.addAccount(n)
        if (n.kind == app.booper.data.Kind.WEB) app.booper.engine.Engine.ensure(a)
        app.booper.service.SyncService.start(ctx); Nav.push(Screen.Login(a.id, fresh = true))
    }
    // what a long press can take away: the page itself, or one account
    var drop by remember { mutableStateOf<Pair<String, List<Pair<String, () -> Unit>>>?>(null) }
    drop?.let { (name, l) -> androidx.compose.material3.AlertDialog({ drop = null }, containerColor = Color.Black, title = { Text(L("Remove") + ": " + name) }, confirmButton = { androidx.compose.material3.TextButton({ drop = null }) { Text(L("Cancel"), color = Color.White) } },
        text = { Column { l.forEach { (t, go) -> Text(t, Modifier.fillMaxWidth().clickable { drop = null; go() }.padding(vertical = 14.dp), fontSize = 16.sp, color = Color.White) } } }) }
    // without an account yet: sign in, or read what is open to everyone
    var ask by remember { mutableStateOf<Triple<String, () -> Unit, () -> Unit>?>(null) }
    ask?.let { (name, login, guest) -> androidx.compose.material3.AlertDialog({ ask = null }, containerColor = Color.Black, title = { Text(name) }, text = { Text(L("Sign in for your own feed, or go on without an account."), color = Color(0xFF9A9A9A)) },
        confirmButton = { androidx.compose.material3.TextButton({ ask = null; login() }) { Text(L("Sign in"), color = Color.White) } },
        dismissButton = { androidx.compose.material3.TextButton({ ask = null; guest() }) { Text(L("Go on without an account"), color = Color.White) } }) }
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Composable fun Line(icon: @Composable () -> Unit, name: String, users: List<Triple<String, Boolean, () -> Unit>>, takes: List<Pair<String, () -> Unit>> = emptyList(), tap: (() -> Unit)? = null, note: String = "", plus: (() -> Unit)?) {
        Row(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).combinedClickable(onLongClick = { if (takes.isNotEmpty()) drop = name to takes }) { (users.firstOrNull { it.second } ?: users.firstOrNull())?.third?.invoke() ?: (tap ?: plus)?.invoke() }.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).graphicsLayer { alpha = if (users.isEmpty()) 0.55f else 1f }, contentAlignment = Alignment.Center) { icon() }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(name, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                if (users.isEmpty()) Text(note.ifBlank { L("Tap to sign in") }, fontSize = 13.sp, color = Color(0xFF9A9A9A))
                else if (users.size == 1) Text(users[0].first, fontSize = 13.sp, color = Color(0xFF9A9A9A), maxLines = 1)
                else Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { users.forEach { (u, on, go) -> Pill(u, on, go) } }
            }
            if (plus != null) IconButton(plus) { Icon(Icons.Outlined.Add, L("Add account")) }
        }
    }
    @Composable fun Net(n: Network, page: String) {
        val l = accounts.filter { it.enabled && it.network == n }; val on = socialAcc(n)?.id
        // web accounts need a browser profile of their own each
        val more = l.isEmpty() || n.kind != app.booper.data.Kind.WEB || app.booper.engine.Engine.multiProfile
        Line({ NetBadge(n, size = 34.dp) }, n.title, l.map { a -> Triple(a.name, a.id == on, { if (n == Network.DISCORD && !a.loggedIn) { close(); Nav.push(Screen.Login(a.id)) } else { useSocial(n, a.id); show(page) } }) },
            if (l.isEmpty()) emptyList() else listOf(L("Remove from Social") to { app.booper.data.Extra.set("hide_$page", true) }) + l.map { a -> (L("Remove account") + ": " + a.name) to { app.booper.engine.Engine.logout(a.id); Store.removeAccount(a.id) } }, plus = if (more) ({ add(n, page) }) else null)
    }
    @Composable fun Mark(id: Int) = Icon(androidx.compose.ui.res.painterResource(id), null, Modifier.size(32.dp), tint = Color.White)
    Amoled {
        androidx.compose.material3.ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                Text(L("Social"), Modifier.padding(start = 8.dp, bottom = 6.dp), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                fun has(n: Network, page: String) = accounts.any { it.enabled && it.network == n } && !app.booper.data.Extra.flag("hide_$page")
                fun page(k: String) = app.booper.data.Extra.flag("page_$k")
                fun put(k: String) { app.booper.data.Extra.set("page_$k", true); show(k) }
                // a page that is open to everyone: who is signed in is chosen here, everyone else is asked once
                @Composable fun Open(k: String, name: String, users: List<Triple<String, Boolean, () -> Unit>>, outs: List<Pair<String, () -> Unit>>, login: () -> Unit) = Line({ Mark(postMark(k)) }, name, users,
                    if (!page(k)) emptyList() else listOf(L("Remove from Social") to { app.booper.data.Extra.set("page_$k", false) }) + outs, { if (page(k)) put(k) else ask = Triple(name, login, { put(k) }) }, L("Not signed in"), login)
                fun site(k: String) { app.booper.data.Extra.set("page_$k", true); close(); siteLogin(k) }
                val lines = listOf(
                SocialLine(has(Network.INSTAGRAM, "ig")) { Net(Network.INSTAGRAM, "ig") },
                SocialLine(if (accounts.any { it.enabled && it.network == Network.REDDIT }) has(Network.REDDIT, "rd") else page("rs")) {
                    if (accounts.any { it.enabled && it.network == Network.REDDIT }) Net(Network.REDDIT, "rd") else Open("rs", "Reddit", emptyList(), emptyList()) { add(Network.REDDIT, "rd") } },
                SocialLine(has(Network.DISCORD, "dc")) { Net(Network.DISCORD, "dc") },
                SocialLine(has(Network.TIKTOK, "tt") && rsp().getBoolean("socialTiktok", false)) {
                    if (rsp().getBoolean("socialTiktok", false) && accounts.any { it.enabled && it.network == Network.TIKTOK }) Net(Network.TIKTOK, "tt")
                    else Line({ NetBadge(Network.TIKTOK, size = 34.dp) }, "TikTok", emptyList(), tap = { rsp().edit().putBoolean("socialTiktok", true).apply(); if (accounts.any { it.enabled && it.network == Network.TIKTOK }) show("tt") else add(Network.TIKTOK, "tt") }, note = L("Off; a tap adds it"), plus = null) },
                SocialLine(Lemmy.shown) { Line({ Mark(app.booper.R.drawable.ic_net_lemmy) }, "Lemmy", Lemmy.accounts.map { a -> Triple(a.user, a.user == Lemmy.user, { if (a.stale) form = "lemmy" else { Lemmy.use(a.user); Lemmy.shown = true; show("lm") } }) },
                    if (Lemmy.shown) listOf(L("Remove from Social") to { Lemmy.shown = false }) else emptyList(), { if (Lemmy.shown) show("lm") else ask = Triple("Lemmy", { form = "lemmy" }, { Lemmy.shown = true; show("lm") }) }, Lemmy.guest) { form = "lemmy" } },
                SocialLine(page("bs")) { Open("bs", "Bluesky", Bsky.accounts.map { a -> Triple(a.name, a.did == Bsky.me?.did, { sheetScope.launch { Bsky.use(a); put("bs") }; Unit }) }, siteUsers("bs").map { (n, out) -> (L("Sign out") + ": " + n) to out }) { form = "bs" } },
                SocialLine(page("tw")) { val l = accounts.filter { it.enabled && it.network == Network.TWITTER }
                    Open("tw", "X", l.map { a -> Triple(a.name, a.id == socialAcc(Network.TWITTER)?.id, { useSocial(Network.TWITTER, a.id); put("tw") }) }, l.map { a -> (L("Remove account") + ": " + a.name) to { app.booper.engine.Engine.logout(a.id); Store.removeAccount(a.id) } }) { app.booper.data.Extra.set("page_tw", true); add(Network.TWITTER, "tw") } },
                SocialLine(page("tb")) { Open("tb", "Tumblr", siteUsers("tb").map { (n, _) -> Triple(n, true, { put("tb") }) }, siteUsers("tb").map { (_, out) -> L("Sign out") to out }) { site("tb") } },
                SocialLine(page("px")) { Open("px", "Pixiv", siteUsers("px").map { (n, _) -> Triple(n, true, { put("px") }) }, siteUsers("px").map { (_, out) -> L("Sign out") to out }) { site("px") } },
                SocialLine(page("wk")) { Line({ Mark(postMark("wk")) }, "Wikipedia", emptyList(), if (page("wk")) listOf(L("Remove from Social") to { app.booper.data.Extra.set("page_wk", false) }) else emptyList(), { put("wk") }, if (page("wk")) L("No account needed") else L("Off; a tap adds it"), null) },
                SocialLine(app.booper.engine.GitHub.on && !app.booper.data.Extra.flag("hide_gh")) { Line({ Mark(app.booper.R.drawable.ic_net_github) }, "GitHub", app.booper.engine.GitHub.accounts.map { a -> Triple(a.user, a.user == app.booper.engine.GitHub.me?.user, { app.booper.engine.GitHub.use(a.user); show("gh") }) },
                    if (app.booper.engine.GitHub.on) listOf(L("Remove from Social") to { app.booper.data.Extra.set("hide_gh", true) }) else emptyList()) { form = "gh" } })
                var more by remember { mutableStateOf(lines.none { it.on }) }
                lines.forEach { if (it.on) it.line() }
                Row(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).clickable { more = !more }.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(L("More networks"), Modifier.weight(1f), fontSize = 16.sp, color = Color(0xFF9A9A9A)); Icon(if (more) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = Color(0xFF9A9A9A)) }
                if (more) lines.forEach { if (!it.on) it.line() }
            }
        }
    }
}
/** One tap from one account to the other, where there are several. */
@Composable
private fun AccountChips(n: Network) {
    val l = socialAccs(n); if (l.size < 2) return
    val on = socialAcc(n)?.id
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { l.forEach { a -> Pill(a.name, a.id == on) { useSocial(n, a.id) } } }
}
internal fun redditAcc() = socialAcc(Network.REDDIT)?.id
/** Cookies of the signed-in Reddit account; every account has a web profile of its own. */
private fun redditJar() = redditAcc()?.let { app.booper.engine.Engine.cookies(it) } ?: android.webkit.CookieManager.getInstance()
private suspend fun redditCookie() = withContext(Dispatchers.Main) { runCatching { redditJar().getCookie("https://www.reddit.com") }.getOrNull().orEmpty() }

private fun unesc(u: String) = u.replace("&amp;", "&")

/** Home feed of the signed-in Reddit web session (newest first), read with the WebView's cookies. */
internal fun rsp() = app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0)
private var rToken = "" ; private var rTokenUntil = 0L

private fun rp(k: String) = app.booper.engine.Safe.unlock(rsp().getString(k, "").orEmpty())
private fun redditAgent() = rp("redditAgent").ifBlank { "android:app.booper:1.0" + rp("redditUser").let { if (it.isBlank()) "" else " (by /u/$it)" } }
private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
/** Over which time "Top" looks; [auto] when nothing was chosen. */
internal fun topSpan(auto: String) = rp("feedTop").ifBlank { auto }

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

/** Sends a form to Reddit as the signed-in person, with the page's sign-in or the API; true when Reddit accepted it. */
internal suspend fun redditPost(api: String, form: String, fine: (Int) -> Boolean = { it in 200..299 }): Boolean {
    fun good(t: String) = runCatching { JSONObject(t).optInt("status") }.getOrDefault(0).let(fine)
    if ("reddit_session" in redditCookie()) {
        val js = """(function(){try{var h=JSON.parse($PAGE_TEXT).data.modhash;var x=new XMLHttpRequest();x.open('POST','/api/$api',false);
x.setRequestHeader('Content-Type','application/x-www-form-urlencoded');x.setRequestHeader('X-Modhash',h);x.send('$form&api_type=json&uh='+encodeURIComponent(h));
return JSON.stringify({status:/USER_REQUIRED/.test(x.responseText)?403:x.status});}catch(e){return JSON.stringify({status:0});}})()"""
        if (runCatching { good(webJson("https://old.reddit.com/api/me.json", js)) }.getOrDefault(false)) return true
    }
    return withContext(Dispatchers.IO) { runCatching {
        val own = redditToken()
        val tok = own ?: webToken() ?: return@runCatching false
        val cn = (java.net.URL("https://oauth.reddit.com/api/$api").openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 12000; readTimeout = 15000
            setRequestProperty("Authorization", "bearer $tok"); setRequestProperty("User-Agent", if (own != null) redditAgent() else app.booper.engine.Engine.DESKTOP_UA); setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        cn.outputStream.use { it.write("$form&api_type=json".toByteArray()) }
        cn.responseCode in 200..299
    }.getOrDefault(false) }
}

/** Subreddits joined or left here since they were last read, so the buttons are right at once. */
internal val joinedNow = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
internal suspend fun redditJoin(sub: String, on: Boolean): Boolean {
    if (Lemmy.mine(sub)) return Lemmy.join(sub, on).also { if (it) joinedNow[sub.lowercase()] = on }
    val name = sub.removePrefix("r/")
    if (!Regex("[A-Za-z0-9_]{2,30}").matches(name)) return false
    val ok = redditPost("subscribe", "action=${if (on) "sub" else "unsub"}&sr_name=$name")
    if (ok) { joinedNow[name.lowercase()] = on; mySubs = null }
    return ok
}

/** Joins or leaves a subreddit. */
@Composable
internal fun JoinButton(sub: String, joined: Boolean) {
    val on = if (Lemmy.mine(sub) && !Lemmy.on) Lemmy.joined(sub) else joinedNow[sub.removePrefix("r/").lowercase()] ?: joined
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember(sub) { mutableStateOf(false) }
    Text(if (busy) "…" else if (on) L("Joined") else L("Join"), Modifier.padding(end = 8.dp).clip(CircleShape).background(if (on) Color.Black else Color.White).border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
        .clickable(enabled = !busy) { busy = true; scope.launch { if (!redditJoin(sub, !on)) Toast.makeText(app.booper.engine.Engine.appContext(), if (Lemmy.mine(sub)) L("Lemmy did not accept this") else L("Reddit did not accept this"), Toast.LENGTH_SHORT).show(); busy = false } }
        .padding(horizontal = 14.dp, vertical = 5.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) Color.White else Color.Black)
}

/** Blocks a person on Reddit itself, with the signed-in page or the API. */
internal suspend fun redditBlock(name: String): Boolean {
    if (!Regex("[A-Za-z0-9_-]{2,30}").matches(name)) return true // nobody can have this name: nothing to do on Reddit
    return redditPost("block_user", "name=$name") { it in 200..299 || it == 404 }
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

/** Reddit refused to answer without a browser until then. */
@Volatile private var plainOff = 0L
/** Counts up when the phone's connection becomes another one (Wi-Fi, mobile data, a VPN turned on or off): a refusal from before says nothing about it. */
internal val netTurn: kotlinx.coroutines.flow.StateFlow<Int> by lazy {
    val turn = kotlinx.coroutines.flow.MutableStateFlow(0)
    val cm = app.booper.engine.Engine.appContext().getSystemService(android.net.ConnectivityManager::class.java)
    runCatching { cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
        private var last: android.net.Network? = null
        override fun onAvailable(n: android.net.Network) { val other = last != null && last != n; last = n; if (other) { plainOff = 0L; RedditWeb.drop(); turn.value++ } }
    }) }
    turn
}
/**
 * A Reddit page asked for directly, with the cookies of the signed-in session: much lighter than a hidden browser page. Null
 * when Reddit wants a browser, and then it is not tried again for an hour.
 */
private suspend fun plain(path: String): String? {
    if (System.currentTimeMillis() < plainOff) return null
    val c = redditCookie()
    return withContext(Dispatchers.IO) {
        val r = runCatching {
            val cn = java.net.URL("https://old.reddit.com/$path").openConnection() as java.net.HttpURLConnection
            try {
                cn.connectTimeout = 8000; cn.readTimeout = 15000; cn.instanceFollowRedirects = false
                cn.setRequestProperty("Cookie", "$c; over18=1"); cn.setRequestProperty("User-Agent", app.booper.engine.Engine.DESKTOP_UA); cn.setRequestProperty("Accept", "application/json")
                val code = cn.responseCode
                code to if (code == 200) cn.inputStream.bufferedReader().readText() else ""
            } finally { cn.disconnect() }
        }.getOrNull() ?: return@withContext null
        val ok = r.first == 200 && r.second.trimStart().let { it.startsWith("[") || it.startsWith("{") } && "\"data\"" in r.second
        if (!ok && (r.first == 403 || r.first == 429 || r.first == 200)) plainOff = System.currentTimeMillis() + 600_000L
        r.second.takeIf { ok }
    }
}

/** When Reddit's own page was last opened just to get a new token. */
@Volatile private var tokenPageAt = 0L
private val tokenPage = kotlinx.coroutines.sync.Mutex()
/** The token Reddit's website keeps in the signed-in session and uses itself; null without a session. It runs for a day and the page renews it. */
private suspend fun webToken(): String? {
    fun read(c: String) = c.split(';').map { it.trim() }.firstOrNull { it.startsWith("token_v2=") }?.substringAfter('=')?.takeIf { t ->
        // the middle part says until when it is good
        val until = runCatching { JSONObject(String(android.util.Base64.decode(t.split('.')[1], android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP))).optDouble("exp") }.getOrDefault(0.0)
        until * 1000 > System.currentTimeMillis() + 60_000
    }
    val c = redditCookie()
    if ("reddit_session" !in c) return null
    read(c)?.let { return it }
    return tokenPage.withLock {
        read(redditCookie()) ?: run {
            if (System.currentTimeMillis() - tokenPageAt < 10 * 60_000L) return@run null
            tokenPageAt = System.currentTimeMillis()
            openReddit(12_000) { read(redditCookie()) }
        }
    }
}
/** Opens Reddit's website out of sight, as the signed-in session, until [ready] has what it wants or the time is up. */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
private suspend fun <T : Any> openReddit(ms: Long, ready: suspend (android.webkit.WebView) -> T?): T? = withContext(Dispatchers.Main) {
    val w = android.webkit.WebView(app.booper.engine.Engine.appContext())
    redditAcc()?.let { app.booper.engine.Engine.useProfile(w, it) }
    try {
        w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true
        w.settings.userAgentString = app.booper.engine.Engine.DESKTOP_UA
        w.webViewClient = android.webkit.WebViewClient()
        w.loadUrl("https://www.reddit.com/")
        kotlinx.coroutines.withTimeoutOrNull(ms) {
            var r: T? = null
            while (r == null) { kotlinx.coroutines.delay(500); r = ready(w) }
            r
        }
    } finally { w.destroy() }
}
/** The same page from Reddit's API, asked with the session's own token. Null when there is none or it is refused. */
private suspend fun bearer(path: String): String? {
    val tok = webToken() ?: return null
    return withContext(Dispatchers.IO) {
        runCatching {
            val to = if (path.startsWith("api/me.json")) "api/v1/me" else path.replaceFirst(".json", "")
            val cn = java.net.URL("https://oauth.reddit.com/$to").openConnection() as java.net.HttpURLConnection
            try {
                cn.connectTimeout = 8000; cn.readTimeout = 15000
                cn.setRequestProperty("Authorization", "Bearer $tok"); cn.setRequestProperty("User-Agent", app.booper.engine.Engine.DESKTOP_UA); cn.setRequestProperty("Accept", "application/json")
                if (cn.responseCode == 200) cn.inputStream.bufferedReader().readText() else null
            } finally { cn.disconnect() }
        }.getOrNull()?.takeIf { t -> t.trimStart().let { it.startsWith("[") || it.startsWith("{") } && ("\"data\"" in t || path.startsWith("api/me.json")) }
    }
}

/** Several Reddit JSON pages at once, asked by one signed-in page; null for the ones it did not get. */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
private suspend fun webJsons(paths: List<String>): List<String?> {
    if (paths.any { RedditWeb.only(it) }) return kotlinx.coroutines.coroutineScope { paths.map { p -> async { runCatching { redditGet(p) }.getOrNull() } }.map { it.await() } }
    val got = plain(paths.first()) ?: bearer(paths.first()) ?: return if (paths.all { RedditWeb.knows(it) }) {
        val l = kotlinx.coroutines.coroutineScope { paths.map { p -> async { RedditWeb.get(p) } }.map { it.await() } }
        if (l.any { it != null } || RedditWeb.lost.isNotEmpty()) l else webAll(paths)
    } else webAll(paths)
    val rest = kotlinx.coroutines.coroutineScope { paths.drop(1).map { p -> async { plain(p) ?: bearer(p) } }.map { it.await() } }
    val all = listOf<String?>(got) + rest
    val missing = paths.indices.filter { all[it] == null }
    if (missing.isEmpty()) return all
    val more = webAll(missing.map { paths[it] })
    return all.mapIndexed { i, t -> t ?: more[missing.indexOf(i)] }
}
@android.annotation.SuppressLint("SetJavaScriptEnabled")
private suspend fun webAll(paths: List<String>): List<String?> = withContext(Dispatchers.Main) {
    redditJar().setCookie("https://old.reddit.com", "over18=1; Domain=.reddit.com; Path=/")
    val w = android.webkit.WebView(app.booper.engine.Engine.appContext())
    redditAcc()?.let { app.booper.engine.Engine.useProfile(w, it) }
    val out = arrayOfNulls<String>(paths.size)
    try {
        kotlinx.coroutines.withTimeoutOrNull(25000) {
            val open = kotlinx.coroutines.CompletableDeferred<Unit>()
            w.settings.javaScriptEnabled = true
            w.settings.userAgentString = app.booper.engine.Engine.DESKTOP_UA
            w.webViewClient = object : android.webkit.WebViewClient() { override fun onPageFinished(v: android.webkit.WebView, u: String) { open.complete(Unit) } }
            w.loadUrl("https://old.reddit.com/api/me.json"); open.await()
            suspend fun js(code: String): String { val d = kotlinx.coroutines.CompletableDeferred<String>(); w.evaluateJavascript(code) { d.complete(it.orEmpty()) }; return d.await() }
            js("window.__r=[];" + org.json.JSONArray(paths) + ".forEach(function(p,i){fetch('/'+p,{credentials:'include'}).then(function(r){return r.ok?r.text():''}).then(function(t){__r[i]=t},function(){__r[i]=''})});1")
            val left = paths.indices.toMutableSet()
            while (left.isNotEmpty()) {
                kotlinx.coroutines.delay(150)
                val ready = org.json.JSONArray(js("(function(){var a=[];for(var i=0;i<${paths.size};i++)if(window.__r[i]!==undefined)a.push(i);return a})()"))
                for (k in 0 until ready.length()) { val i = ready.getInt(k); if (left.remove(i)) out[i] = (org.json.JSONTokener(js("window.__r[$i]")).nextValue() as? String)?.takeIf { "\"data\"" in it } }
            }
        }
    } finally { w.destroy() }
    out.toList()
}

/** There is somebody Reddit would know: a signed-in page, or an own key. */
internal suspend fun redditSigned() = "reddit_session" in redditCookie() || (rp("redditId").isNotBlank() && (rp("redditRefresh").isNotBlank() || rp("redditPass").isNotBlank()))
/** One Reddit JSON page: the web session first when there is one (it shows what the site shows), else the official API. */
internal suspend fun redditGet(path: String): String {
    val session = "reddit_session" in redditCookie()
    if (RedditWeb.only(path)) return RedditWeb.get(path) ?: error(L("Reddit did not answer"))
    // an answer without data is a refusal: then the API gets its chance
    if (session) (plain(path) ?: bearer(path))?.let { return it }
    // the site itself, out of sight: also signed out, and without any key
    if (RedditWeb.knows(path) && (session || rp("redditId").isBlank())) {
        RedditWeb.get(path)?.let { return it }
        if (!session || RedditWeb.lost.isNotEmpty()) error(RedditWeb.lost.ifEmpty { L("Reddit did not answer") })
    }
    // asked by the site's own page: Reddit refuses less there
    if (session && !RedditWeb.knows(path)) RedditWeb.raw(path)?.let { return it }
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
        if (session && (cn.responseCode == 403 || cn.responseCode == 429)) error(L("Reddit does not let Booper read this at the moment."))
        if (cn.responseCode != 200) error("Reddit " + cn.responseCode + if (tok == null) " – " + L("set a Reddit API key (gear icon)") else "")
        cn.inputStream.bufferedReader().readText()
    }
}

/** The subreddits the signed-in account has joined (name to "is NSFW"); asked once per account and app start. */
private var mySubs: Pair<String?, Map<String, Boolean>>? = null
private suspend fun redditSubs(): Map<String, Boolean> {
    val acc = redditAcc()
    mySubs?.let { if (it.first == acc) return it.second }
    // the account gets no answers at the moment: the list from before, without waiting for a refusal
    if (RedditWeb.asGuest) keptSubs().let { if (it.isNotEmpty()) return it else error(L("Your Reddit subreddits could not be read. Sign in to Reddit again.")) }
    val subs = LinkedHashMap<String, Boolean>()
    suspend fun read(mature: String) {
        var after = ""
        for (i in 0 until 8) {
            val data = JSONObject(redditGet("subreddits/mine/subscriber.json?limit=100&raw_json=1&include_over_18=$mature" + if (after.isBlank()) "" else "&after=$after")).getJSONObject("data")
            val ch = data.getJSONArray("children")
            for (k in 0 until ch.length()) ch.getJSONObject(k).getJSONObject("data").let { d -> d.optString("display_name").let { n -> if (n.isNotBlank() && !n.startsWith("u_")) subs[n.lowercase()] = d.optBoolean("over18") } }
            after = if (data.isNull("after")) "" else data.optString("after")
            if (after.isBlank()) break
        }
    }
    try {
        try { read("on") } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { if (subs.isEmpty()) read("off") }
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { if (subs.isEmpty()) keptSubs().ifEmpty { error(L("Your Reddit subreddits could not be read. Sign in to Reddit again.")) }.let { return it } }
    if (subs.isNotEmpty()) { mySubs = acc to subs; keepSubs(subs) }
    return subs
}

/**
 * One page of the home feed, of a subreddit ("r/name") or of a search, in the chosen order. When the joined subreddits bring
 * nothing or are used up, Reddit's popular posts go on, so the feed has no end.
 */
private suspend fun redditPage(after: String, sort: String, query: String, nsfwOnly: Boolean = false, from: HomeFeed? = null): Pair<List<FeedPost>, String> {
    suspend fun popular(at: String) = redditListed(at, if (sort == "best") "hot" else sort, "r/popular", false, null).let { (l, n) -> l to if (n.isBlank()) "" else "pop:$n" }
    if (sort == "old") return redditOldest(query)
    if (after.startsWith("pop:")) return popular(after.removePrefix("pop:"))
    val home = !nsfwOnly && query.isBlank()
    var why: Exception? = null
    val got = try { redditListed(after, sort, query, nsfwOnly, from) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { why = e; null }
    if (got != null && got.first.isNotEmpty()) return if (home && got.second.isEmpty()) got.first to "pop:" else got
    if (home) {
        val spare = try { popular("") } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
        if (spare != null && spare.first.isNotEmpty()) return spare
    }
    why?.let { throw it }
    return got!!
}

private suspend fun redditListed(after: String, order: String, query: String, nsfwOnly: Boolean, from: HomeFeed?): Pair<List<FeedPost>, String> {
    if (redditAcc() == null) return emptyList<FeedPost>() to ""
    // "top:week" says over which time the best are looked for
    val sort = order.substringBefore(':')
    val word = query.trim().removePrefix("/")
    // the home feed holds only what you joined; the NSFW one only the NSFW subreddits you joined, never a search across Reddit
    if (word.isBlank()) return (from ?: HomeFeed()).page(after.isBlank(), sort, nsfwOnly)
    val cursor = after
    val searchSort = if (sort == "best" || sort == "rising") "relevance" else sort
    // "r/name words" or "r/name flair:Text" looks inside one subreddit
    val name = if (word.startsWith("r/", true)) word.substring(2).substringBefore(' ').trim('/') else ""
    val find = if (name.isNotEmpty()) word.substringAfter(' ', "").trim() else ""
    // a flair and words can be asked for together
    val flair = if (find.startsWith("flair:")) find.removePrefix("flair:").substringBefore(BOTH).replace("\"", "") else ""
    val said = if (flair.isEmpty()) find else ("flair_name:\"" + flair + "\" " + find.substringAfter(BOTH, "")).trim()
    val path = when {
        word.startsWith("u/", true) -> "user/" + enc(word.substring(2).trim('/')) + "/submitted.json?sort=" + (if (sort == "best" || sort == "rising") "new" else sort) + "&"
        find.isNotEmpty() -> "r/" + enc(name) + "/search.json?restrict_sr=1&q=" + enc(said) + "&sort=" + searchSort + "&"
        // "rising" of one subreddit is only a handful of posts
        name.isNotEmpty() -> "r/" + enc(name) + "/" + (if (sort == "rising") "hot" else sort) + ".json?"
        else -> "search.json?q=" + enc(if (nsfwOnly) "$word nsfw:yes" else word) + "&sort=" + searchSort + "&"
    }
    // the best of one subreddit or search is taken from all time, a single day is often only one or two posts
    val q = path + "limit=100&raw_json=1&sr_detail=true&include_over_18=on" + (if (sort == "top") "&t=" + order.substringAfter(':', topSpan("all")) else "") + if (cursor.isNotBlank()) "&after=$cursor" else ""
    // where Reddit has no "best" for a subreddit, "hot" stands in
    val got = try { redditGet(q) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { if ("/best.json" !in q) throw e; redditGet(q.replace("/best.json", "/hot.json")) }
    return redditPosts(got)
}

/** One page of what the account has saved. */
internal suspend fun savedPage(src: String, after: String): Pair<List<FeedPost>, String> {
    if (src == "ig") {
        val acc = igAcc() ?: return emptyList<FeedPost>() to ""
        val o = withContext(Dispatchers.IO) { JSONObject(Native.igSaved(acc, after)) }
        val a = o.optJSONArray("posts") ?: org.json.JSONArray()
        return (0 until a.length()).map { igFeedPost(a.getJSONObject(it)) } to o.optString("next")
    }
    val me = rp("redditUser").ifBlank { JSONObject(redditGet("api/me.json")).let { it.optJSONObject("data") ?: it }.optString("name") }
    if (me.isBlank()) error(L("Sign in to Reddit again."))
    val o = JSONObject(redditGet("user/" + enc(me) + "/saved.json?limit=50&raw_json=1&sr_detail=true&include_over_18=on" + if (after.isBlank()) "" else "&after=$after"))
    val data = o.getJSONObject("data")
    // saved comments are in the same list and are not posts
    val ch = data.getJSONArray("children")
    val only = org.json.JSONArray()
    for (i in 0 until ch.length()) if (ch.getJSONObject(i).optString("kind") == "t3") only.put(ch.getJSONObject(i))
    data.put("children", only)
    return redditPosts(o.toString())
}

/** Saves a post on its own network, or takes it out again. */
private suspend fun savePost(p: FeedPost, on: Boolean): Boolean =
    if (p.net == Network.REDDIT) redditPost(if (on) "save" else "unsave", "id=" + p.id)
    else withContext(Dispatchers.IO) { val acc = igAcc(); acc != null && runCatching { Native.igSave(acc, p.id, on) }.isSuccess }

/** Reddit has no such order: the newest are read to the end of what it hands out (about a thousand) and turned round. */
private suspend fun redditOldest(query: String): Pair<List<FeedPost>, String> {
    val all = LinkedHashMap<String, FeedPost>(); var at = ""
    // the home page is asked from many subreddits at once: a few rounds of it are enough
    val home = if (query.isBlank()) HomeFeed() else null
    for (i in 0 until if (home != null) 8 else 40) {
        val (l, next) = redditListed(at, "new", query, false, home)
        val had = all.size
        l.forEach { all[it.id] = it }
        if (next.isBlank() || next == at || all.size == had) break
        at = next
    }
    return all.values.sortedBy { it.ts } to ""
}

/** Between a flair and the words looked for with it. */
private const val BOTH = "\u0001"

/** The order a subreddit opens with: where one is a member what was chosen there last, else (and the first time) the best of all time. */
private fun orderOf(name: String): String {
    val member = joinedNow[name] ?: (name in (mySubs?.second ?: keptSubs()))
    if (name.startsWith("c/")) return rsp().getString("subOrder:$name", null) ?: "hot"
    return (if (member) rsp().getString("subOrder:$name", null) else null) ?: "top:all"
}

/** A code that stands for a little picture, such as :DC1: or :a1:. */
private val flairCode = Regex(""":(?=[\w-]*[A-Za-z])[\w-]+:""")
/** With pictures the flair's own colour is kept as well ("#"): a dark picture cannot be seen on black. */
private fun flairMarks(rich: org.json.JSONArray?, color: String): String = flairPics(rich).let { if (it.isNotEmpty() && Regex("#[0-9A-Fa-f]{6}").matches(color)) "$it\n#\t$color" else it }
internal fun flairColor(marks: String): Color? = marks.lines().firstOrNull { it.startsWith("#\t") }?.let { runCatching { Color(android.graphics.Color.parseColor(it.substring(2))) }.getOrNull() }
private fun flairPics(rich: org.json.JSONArray?): String = if (rich == null) "" else (0 until rich.length()).mapNotNull { rich.optJSONObject(it) }
    .filter { it.optString("e") == "emoji" && it.optString("u").startsWith("http") }.joinToString("\n") { it.optString("a") + "\t" + unesc(it.optString("u")) }
/** A flair in pieces: words, and pictures (second is their address). A code nobody has a picture for is left out. */
private fun flairParts(text: String, marks: String): List<Pair<String, String?>> {
    val map = marks.lines().filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t') }
    val out = ArrayList<Pair<String, String?>>(); var at = 0
    fun words(s: String) { if (s.isNotBlank()) out.add(s.trim() to null) }
    flairCode.findAll(text).forEach { m -> words(text.substring(at, m.range.first)); map[m.value]?.let { out.add(m.value to it) }; at = m.range.last + 1 }
    words(text.substring(at))
    if (out.isEmpty()) words(text.replace(flairCode) { it.value.trim(':').replace('_', ' ') + " " })
    return out
}
/** Pictures that follow each other stand side by side without a gap: some subreddits write a word with them. */
@Composable
private fun FlairRow(parts: List<Pair<String, String?>>, modifier: Modifier = Modifier, on: Color? = null) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    parts.forEachIndexed { i, (t, pic) ->
        val gap = if (i > 0 && (pic == null || parts[i - 1].second == null)) 4.dp else 0.dp
        var gone by remember(pic) { mutableStateOf(false) }
        // as wide as it is: a picture may be a whole word
        if (pic != null && !gone) AsyncImage(pic, null, Modifier.padding(start = gap).height(16.dp).widthIn(min = 4.dp, max = 160.dp), contentScale = ContentScale.FillHeight, onError = { gone = true })
        // one that does not load is named by its code, unless words stand beside it
        else if (pic == null || parts.none { it.second == null }) Text(t.trim(':'), Modifier.padding(start = gap).weight(1f, fill = false), color = on?.let { if (it.luminance() > 0.5f) Color.Black else Color.White } ?: Color.White,
            fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A picture in a text: a sticker is drawn small. */
internal class TextPic(val url: String, val small: Boolean, val ratio: Float)
private val picCode = Regex("""!\[[^\]]*]\(([^)\s]+)[^)]*\)""")
private val picLink = Regex("""(?:\[[^\]]*]\()?(https://(?:preview|i)\.redd\.it/[\w-]+\.(?:jpe?g|png|gif|webp)[^\s)]*)\)?""")
/** Takes the pictures and stickers out of a text of Reddit: what is left of it, and them. */
private fun textPics(raw: String, meta: JSONObject?): Pair<String, List<TextPic>> {
    if ("](" !in raw && "redd.it/" !in raw) return raw to emptyList()
    val out = ArrayList<TextPic>()
    fun put(key: String): Boolean {
        val m = meta?.optJSONObject(key); val s = m?.optJSONObject("s")
        val url = unesc(s?.optString("u").orEmpty().ifBlank { s?.optString("gif").orEmpty() })
            .ifBlank { if (key.startsWith("giphy|")) "https://media.giphy.com/media/" + key.split('|')[1] + "/giphy.gif" else if (key.startsWith("http")) key else "" }
        if (url.isBlank()) return key.startsWith("emote|")
        if (out.none { it.url == url }) out.add(TextPic(url, key.startsWith("emote|"), s?.let { val x = it.optInt("x"); val y = it.optInt("y"); if (x > 0 && y > 0) x.toFloat() / y else 0f } ?: 0f))
        return true
    }
    var t = picCode.replace(raw) { if (put(it.groupValues[1])) "" else it.value }
    t = picLink.replace(t) { m ->
        val id = m.groupValues[1].substringAfter("redd.it/").substringBefore('.')
        if (meta?.optJSONObject(id) != null) put(id) else put(unesc(m.groupValues[1])); ""
    }
    return t.trim() to out
}

/** The posts of a Reddit listing and where it goes on. */
private fun redditPosts(json: String): Pair<List<FeedPost>, String> {
    val root = JSONObject(json).getJSONObject("data")
    val ch = root.getJSONArray("children"); val out = ArrayList<FeedPost>()
    for (i in 0 until ch.length()) {
        val d = ch.getJSONObject(i).getJSONObject("data")
        val media = ArrayList<FeedMedia>()
        val shot = d.optJSONObject("preview")?.optJSONArray("images")?.optJSONObject(0)?.optJSONObject("source")
        fun shape(x: Int, y: Int) { if (x > 0 && y > 0) mediaRatios.putIfAbsent(d.optString("name"), (x.toFloat() / y).coerceIn(0.66f, 1.91f)) }
        val (body, inText) = textPics(d.optString("selftext"), d.optJSONObject("media_metadata"))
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
        // the first picture decides the height: known before it is loaded, nothing jumps while scrolling
        if (gd != null && mm != null) mm.optJSONObject(gd.getJSONArray("items").optJSONObject(0)?.optString("media_id").orEmpty())?.optJSONObject("s")?.let { shape(it.optInt("x"), it.optInt("y")) }
        else if (inText.isNotEmpty() && d.optBoolean("is_self")) { media.clear(); inText.forEach { media.add(FeedMedia(it.url, false)) }; inText[0].ratio.let { if (it > 0) shape((it * 1000).toInt(), 1000) } }
        else if (shot != null) shape(shot.optInt("width"), shot.optInt("height"))
        else if (rv != null) shape(rv.optInt("width"), rv.optInt("height"))
        if (d.optBoolean("saved")) savedMarks[d.optString("name")] = true
        val sr = d.optJSONObject("sr_detail")
        val icon = unesc(sr?.optString("community_icon")?.takeIf { it.startsWith("http") } ?: sr?.optString("icon_img").orEmpty())
        out.add(FeedPost(d.optString("name"), "r/" + d.optString("subreddit"), icon, d.optString("title") + if (body.isNotBlank()) "\n\n" + body else "", d.optLong("score"), d.optLong("created_utc") * 1000,
            media, Network.REDDIT, "u/" + d.optString("author"), "https://www.reddit.com" + d.optString("permalink"), d.optBoolean("over_18"),
            d.optString("link_flair_text").takeIf { it != "null" }.orEmpty(), d.optBoolean("spoiler"), site = d.optString("url").lowercase(), joined = sr?.optBoolean("user_is_subscriber") == true, marks = flairMarks(d.optJSONArray("link_flair_richtext"), d.optString("link_flair_background_color"))))
    }
    val next = if (root.isNull("after")) "" else root.optString("after")
    return out to next
}

/**
 * The posts of the subreddits you joined. Reddit's own home page is mostly a few big ones, so yours are read in small
 * groups, several at a time, and taken in turns: every subreddit gets its place. When the newest are used up, the best of
 * the week, the month and the year follow.
 */
internal class HomeFeed {
    private class Part(val subs: List<String>, val after: String = "", val stage: Int = 0)
    private val queue = ArrayDeque<Part>()
    private val had = HashSet<String>()
    private var started = false
    /** Read already and not shown yet, by subreddit. */
    private val rest = LinkedHashMap<String, ArrayDeque<FeedPost>>()
    /** At most two of a subreddit on a page: what a big one has more of waits for the next page instead of filling this one. */
    private fun deal(): List<FeedPost> {
        val seen = if (app.booper.data.Prefs.v.feedHideSeen) SeenPosts.all() else emptySet()
        rest.values.forEach { l -> l.removeAll { it.id in seen } }
        val out = ArrayList<FeedPost>()
        repeat(2) { out.addAll(rest.values.mapNotNull { it.removeFirstOrNull() }.shuffled()) }
        rest.values.removeAll { it.isEmpty() }
        return out
    }
    suspend fun page(fresh: Boolean, sort: String, nsfwOnly: Boolean): Pair<List<FeedPost>, String> {
        val mine = redditSubs()
        if (fresh || !started) {
            queue.clear(); had.clear(); rest.clear(); started = true
            mine.filter { !nsfwOnly || it.value }.keys.shuffled().chunked(6).forEach { queue.add(Part(it)) }
        }
        // enough different ones wait already: nothing has to be asked
        if (sort != "new" && !fresh && rest.size >= 25) return deal() to "more"
        val now = (0 until minOf(if (RedditWeb.inUse) 4 else 6, queue.size)).map { queue.removeFirst() }
        if (now.isEmpty() && rest.isNotEmpty()) return deal().let { it to if (rest.isEmpty()) "" else "more" }
        if (now.isEmpty()) return emptyList<FeedPost>() to ""
        val stages = (listOf((if (sort == "best") "hot" else sort) to "day", "top" to "week", "top" to "month", "top" to "year") + if (sort == "top") listOf("top" to "all") else emptyList())
            .let { l -> val from = if (sort == "top") l.indexOfFirst { it.second == topSpan("day") }.coerceAtLeast(0) else 0; l.drop(from) }
        val paths = now.map { p -> val (order, t) = stages[p.stage]
            "r/" + p.subs.joinToString("+") + "/$order.json?limit=100&raw_json=1&sr_detail=true&include_over_18=on&t=$t" + if (p.after.isBlank()) "" else "&after=" + p.after }
        suspend fun ask(l: List<String>) = try { (if ("reddit_session" in redditCookie()) webJsons(l) else l.map { null }).mapIndexed { i, t -> t ?: runCatching { redditGet(l[i]) }.getOrNull() } }
            catch (e: kotlinx.coroutines.CancellationException) { queue.addAll(now); throw e }
        var got = ask(paths)
        // an account Reddit has not checked the age of still gets everything that is not mature
        if (!nsfwOnly && got.all { it == null }) got = ask(now.mapIndexed { i, p ->
            val plain = p.subs.filter { mine[it.lowercase()] != true }.ifEmpty { p.subs }
            paths[i].replace("r/" + p.subs.joinToString("+") + "/", "r/" + plain.joinToString("+") + "/").replace("include_over_18=on", "include_over_18=off") })
        if (got.all { it == null }) { now.reversed().forEach { queue.addFirst(it) }; error(RedditWeb.lost.ifEmpty { L("Reddit did not answer") }) }
        val lists = LinkedHashMap<String, MutableList<FeedPost>>()
        now.forEachIndexed { i, p ->
            val (posts, next) = got[i]?.let { t -> runCatching { redditPosts(t) }.getOrNull() } ?: (emptyList<FeedPost>() to "")
            posts.filter { it.user.removePrefix("r/").lowercase() in mine && had.add(it.id) }.forEach { lists.getOrPut(it.user) { ArrayList() }.add(it.copy(joined = true)) }
            if (next.isNotBlank()) queue.add(Part(p.subs, next, p.stage)) else if (p.stage < stages.lastIndex) queue.add(Part(p.subs, "", p.stage + 1))
        }
        if (sort == "new") return lists.values.flatten().sortedByDescending { it.ts } to if (queue.isEmpty()) "" else "more"
        lists.forEach { (r, l) -> rest.getOrPut(r) { ArrayDeque() }.addAll(l) }
        return deal() to if (queue.isEmpty() && rest.isEmpty()) "" else "more"
    }
}

/** One list of the Social tab (a network, an order, a subreddit, a search) with everything it has loaded. */
internal class FeedState(val name: String) {
    val posts = androidx.compose.runtime.mutableStateListOf<FeedPost>()
    /** Posts seen before this load: they are left out. */
    val hiddenSeen = mutableStateOf<Set<String>>(emptySet())
    val igNext = mutableStateOf(""); val igMore = mutableStateOf(true)
    val rdNext = mutableStateOf(""); val rdMore = mutableStateOf(true)
    val lmNext = mutableStateOf(""); val lmMore = mutableStateOf(true)
    val loading = mutableStateOf(false)
    val err = mutableStateOf("")
    var turn = 0
    /** Seen before and left out here: shown when asked for, once nothing new is left. */
    val spare = ArrayList<FeedPost>()
    /** Nothing new was found: it is not looked for again until then. */
    var restUntil = 0L
    val caught = mutableStateOf(false)
    val list = androidx.compose.foundation.lazy.LazyListState()
    /** When the first page came; 0 when there is nothing yet. */
    var at = 0L
    /** Where the suggestions go on. */
    var sgNext = ""
    val home = HomeFeed()
    /** Being filled without anybody waiting for it: no wheel is shown. */
    val quiet = mutableStateOf(false)
    /** When this list was left. */
    var leftAt = 0L
}
/** Loading goes on when the screen is left. */
internal val feedScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main.immediate)

/** What a list shows; the name also is the one it is kept under. */
private class FeedAsk(val src: String, val sort: String, val query: String, val nsfwOnly: Boolean, val suggest: Boolean, val mix: Boolean) {
    val ig = socialAcc(Network.INSTAGRAM)?.id
    val rd = redditAcc()
    val name = if (src == "ig") "ig|$ig" else "$src|${if (src == "lm") Lemmy.whose else rd.toString()}|$sort|$nsfwOnly|${query.trim().lowercase()}" + (if (sort == "top" && rp("feedTop").isNotBlank()) "|" + rp("feedTop") else "")
}

/**
 * Loads the first page ([reset]) or the next one into [cache]. [quiet]: what is on the screen stays where it is and the new
 * posts are put below it.
 */
private suspend fun fill(cache: FeedState, q: FeedAsk, reset: Boolean, quiet: Boolean = false) {
    val posts = cache.posts
    if ((cache.loading.value && (!reset || quiet)) || (q.ig == null && q.rd == null && q.src != "lm")) return
    // a new order or search replaces a load that is still running
    if (reset) cache.turn++
    val mine = cache.turn
    cache.loading.value = true; cache.quiet.value = quiet
    if (!quiet) cache.err.value = ""
    try {
        val fresh = ArrayList<FeedPost>()
        val fromReddit = ArrayList<FeedPost>()
        val errs = ArrayList<String>()
        val fromLemmy = ArrayList<FeedPost>()
        val word = q.query.trim().removePrefix("/")
        val hideSeen = app.booper.data.Prefs.v.feedHideSeen
        val wantIg = q.ig != null && q.src == "ig" && (reset || cache.igMore.value)
        val wantRd = q.rd != null && q.src == "rd" && (reset || cache.rdMore.value) && !Lemmy.mine(word)
        val wantLm = q.src == "lm" && (reset || cache.lmMore.value) && !word.startsWith("r/", true) && (!word.startsWith("u/", true) || Lemmy.mine(word))
        // everything is asked at the same time, so the page is there as soon as the slowest answer
        kotlinx.coroutines.coroutineScope {
            val igJob = if (wantIg) async(Dispatchers.IO) { runCatching { JSONObject(Native.igFeed(q.ig!!, if (reset) "" else cache.igNext.value)) } } else null
            val rdJob = if (wantRd) async { runCatching { redditPage(if (reset) "" else cache.rdNext.value, q.sort, q.query, q.nsfwOnly, cache.home) } } else null
            val lmJob = if (wantLm) async { runCatching { Lemmy.page(if (reset) "" else cache.lmNext.value, q.sort, word, q.nsfwOnly || q.mix || word.isNotBlank()) } } else null
            // a few posts from the rest of Reddit: of r/all, or of Reddit's NSFW search when only NSFW is shown
            val sgJob = if (wantRd && q.suggest && q.query.isBlank()) async { runCatching { redditPage(if (reset) "" else cache.sgNext, "hot", if (q.nsfwOnly) "nsfw:yes" else if (q.mix) "r/all" else "r/popular") } } else null
            igJob?.await()?.onSuccess { o ->
                val a = o.optJSONArray("posts")
                if (a != null) for (i in 0 until a.length()) fresh.add(igFeedPost(a.getJSONObject(i)))
                if (mine == cache.turn) { cache.igNext.value = o.optString("next"); cache.igMore.value = cache.igNext.value.isNotBlank() }
            }?.onFailure { errs.add("Instagram: " + (it.message ?: "")) }
            rdJob?.await()?.onSuccess { (l, n) ->
                fromReddit.addAll(l)
                if (mine == cache.turn) { cache.rdNext.value = n; cache.rdMore.value = n.isNotBlank() }
            }?.onFailure { errs.add(it.message ?: "Reddit"); if (reset && mine == cache.turn) { cache.rdNext.value = ""; cache.rdMore.value = true } }
            lmJob?.await()?.onSuccess { (l, n) ->
                fromLemmy.addAll(l)
                if (mine == cache.turn) { cache.lmNext.value = n; cache.lmMore.value = n.isNotBlank() }
            }?.onFailure { errs.add(it.message ?: "Lemmy") }
            if (reset && mine == cache.turn) { if (!wantRd) cache.rdMore.value = false; if (!wantLm) cache.lmMore.value = false; if (!wantIg) cache.igMore.value = false }
            sgJob?.await()?.onSuccess { (l, n) ->
                if (mine == cache.turn) cache.sgNext = n
                // three to five a page at most, counted on what of your own is new, so they never take over the feed
                val seen = if (hideSeen) SeenPosts.all() else emptySet()
                val room = (fromReddit.count { it.id !in seen } / 5 + 2).coerceAtMost(5)
                val extra = l.filter { !it.joined && it.id !in seen && fromReddit.none { h -> h.id == it.id } && (!q.nsfwOnly || it.nsfw) }.shuffled().take(room).map { it.copy(suggested = true) }
                extra.forEachIndexed { i, p -> fromReddit.add(minOf(fromReddit.size, 4 + i * 5), p) }
            }
        }
        // the account was changed while it was asked: this may be the other one's
        if (mine != cache.turn || (wantRd && q.rd != redditAcc())) return
        // nothing came: what is there stays
        if (reset && errs.isNotEmpty() && fresh.isEmpty() && fromReddit.isEmpty() && fromLemmy.isEmpty()) { if (!quiet || posts.isEmpty()) cache.err.value = errs.joinToString("\n"); return }
        // searching for words or a person shows everything, the feeds leave out what was seen
        val feed = q.query.isBlank() || word.startsWith("r/", true) || word.startsWith("c/", true)
        val old = if (hideSeen && feed) SeenPosts.all() else emptySet()
        if (reset && !quiet) { posts.clear(); cache.list.requestScrollToItem(0) }
        // an empty list has nothing on the screen yet: whatever was seen before stays away, however it is filled
        if (posts.isEmpty()) cache.hiddenSeen.value = old
        // "new" goes by time; the other orders keep each network's ranking and spread the two evenly
        val page = if (q.sort == "new") (fresh + fromReddit + fromLemmy).sortedByDescending { it.ts } else {
            fun spread(l: List<FeedPost>) = l.mapIndexed { i, p -> (i + 0.5f) / l.size to p }
            (spread(fromReddit) + spread(fromLemmy) + spread(fresh.sortedByDescending { it.ts })).sortedBy { it.first }.map { it.second }
        }
        val have = posts.mapTo(HashSet()) { it.id }
        // one that was seen meanwhile in another list or order does not come back in this one
        val twins = posts.mapNotNullTo(HashSet()) { it.twin.ifEmpty { null } }
        val new = page.filter { it.id !in old && (it.twin.isEmpty() || !feed || (it.twin !in old && twins.add(it.twin))) && have.add(it.id) }
        if (reset) { cache.restUntil = 0L; cache.caught.value = false; if (!quiet) cache.spare.clear() }
        if (cache.spare.size < 150) { val kept = cache.spare.mapTo(HashSet()) { it.id }; cache.spare.addAll(page.filter { it.id in old && it.id !in have && kept.add(it.id) }) }
        if (reset && quiet) {
            // right below what is on the screen, so nothing moves under the finger
            val on = cache.list.layoutInfo.visibleItemsInfo.mapNotNullTo(HashSet()) { it.key as? String }
            posts.addAll(posts.indexOfLast { it.id in on } + 1, new)
        } else posts.addAll(new)
        if (!quiet) cache.err.value = errs.joinToString("\n")
        if (reset || cache.at == 0L) cache.at = System.currentTimeMillis()
        if (q.query.isBlank()) FeedCache.save(cache)
    } finally { if (mine == cache.turn) { cache.loading.value = false; cache.quiet.value = false } }
}

/** How old a list may be before new posts are looked for. */
private const val FEED_AGE = 20 * 60_000L
private var warmedAt = 0L
/** Gets the lists of Social ready while the inbox is on the screen, so that opening it waits for nothing. Only for those who use it. */
internal fun warmFeeds() {
    val now = System.currentTimeMillis()
    if (now - warmedAt < FEED_AGE || !FeedCache.used()) return
    warmedAt = now
    feedScope.launch {
        kotlinx.coroutines.delay(5000)
        val s = app.booper.data.Prefs.v; val sp = rsp()
        listOf("ig", "rd", "lm").sortedByDescending { it == FeedCache.src.value }.forEach { src ->
            val q = FeedAsk(src, rp("redditSort").ifBlank { "best" }, "", src == "rd" && sp.getBoolean("feedNsfwOnly", false), sp.getBoolean("feedSuggest", true), s.feedNsfwMix)
            // a server nobody chose is not asked before its page is opened
            if (when (src) { "ig" -> q.ig == null; "lm" -> !Lemmy.shown || !(Lemmy.on || FeedCache.src.value == "lm"); else -> q.rd == null }) return@forEach
            val c = FeedCache.of(q.name)
            if (c.at == 0L) FeedCache.restore(c)
            app.booper.engine.Engine.front.first { it > 0 }
            if (now - c.at > FEED_AGE) runCatching { fill(c, q, reset = true, quiet = true) }
            val seen = if (s.feedHideSeen) SeenPosts.all() else emptySet()
            // enough for a good while, so the first look needs no loading at all
            for (i in 0 until 3) {
                if (c.err.value.isNotBlank() || c.posts.count { it.id !in seen } >= 40 || !(if (src == "ig") c.igMore.value else c.rdMore.value || c.lmMore.value)) break
                app.booper.engine.Engine.front.first { it > 0 }
                runCatching { fill(c, q, reset = false, quiet = true) }
            }
            val ctx = app.booper.engine.Engine.appContext()
            c.posts.asSequence().filter { it.id !in seen }.take(5).flatMap { it.media.take(1) }.map { it.url.substringBefore("#v=") }.filter { it.startsWith("http") }
                .forEach { coil.Coil.imageLoader(ctx).enqueue(coil.request.ImageRequest.Builder(ctx).data(it).build()) }
        }
    }
}
/** The lists stay outside the screen: going to another network and back, or to a picture, loads nothing again. */
internal object FeedCache {
    /** Counts the taps on Social while it is open: each leads to its first page. */
    val home = androidx.compose.runtime.mutableIntStateOf(0)
    val revealed = androidx.compose.runtime.mutableStateListOf<String>()
    /** When the screen was left last. */
    var leftAt = 0L
    val src = mutableStateOf(rp("feedSrc"))
    val typed = mutableStateOf("")
    val query = mutableStateOf("")
    val searching = mutableStateOf(false)
    private val lists = object : LinkedHashMap<String, FeedState>(16, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, FeedState>?) = size > 12 }
    internal fun of(name: String): FeedState = lists.getOrPut(name) { FeedState(name) }
    fun gone(id: String) = lists.values.forEach { f -> f.posts.removeAll { it.id == id } }
    fun used() = java.io.File(app.booper.engine.Engine.appContext().filesDir, "feed").list()?.isNotEmpty() == true
    /** The saved lists were deleted: the ones in memory begin again too. */
    fun forget() = feedScope.launch { lists.clear(); warmedAt = System.currentTimeMillis() }

    // the home lists also survive the end of the app: they are there at once at the next start
    private fun file(name: String) = java.io.File(java.io.File(app.booper.engine.Engine.appContext().filesDir, "feed").apply { mkdirs() }, app.booper.engine.Engine.hash(name))
    fun save(f: FeedState) {
        if (f.at == 0L) return
        val seen = if (app.booper.data.Prefs.v.feedHideSeen) SeenPosts.all() else emptySet()
        val keep = f.posts.filter { it.id !in seen }.take(250)
        val o = JSONObject().put("at", f.at).put("ig", f.igNext.value).put("igm", f.igMore.value).put("rdm", f.rdMore.value).put("lm", f.lmNext.value).put("lmm", f.lmMore.value)
            .put("posts", org.json.JSONArray(keep.map { p -> org.json.JSONArray(listOf(p.id, p.user, p.pic, p.caption, p.likes, p.ts, org.json.JSONArray(p.media.map { (if (it.video) "v" else "i") + it.url }), p.net.id, p.extra, p.link, p.nsfw, p.flair, p.spoiler, p.site, p.joined, p.suggested, p.lemmy, p.marks)) }))
        Thread { runCatching {
            val to = file(f.name)
            to.parentFile?.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 7 * 86_400_000L }?.forEach { it.delete() }
            to.writeText(app.booper.engine.Safe.lock(o.toString()))
        } }.start()
    }
    suspend fun restore(f: FeedState) {
        val o = withContext(Dispatchers.IO) { runCatching { JSONObject(app.booper.engine.Safe.unlock(file(f.name).readText())) }.getOrNull() } ?: return
        val l = runCatching { val a = o.getJSONArray("posts"); (0 until a.length()).map { a.getJSONArray(it) }.map { p ->
            val m = p.getJSONArray(6)
            FeedPost(p.getString(0), p.getString(1), p.getString(2), p.getString(3), p.getLong(4), p.getLong(5), (0 until m.length()).map { k -> m.getString(k).let { FeedMedia(it.drop(1), it[0] == 'v') } },
                Network.of(p.getString(7)), p.getString(8), p.getString(9), p.getBoolean(10), p.getString(11), p.getBoolean(12), p.getString(13), p.getBoolean(14), p.getBoolean(15), p.getLong(16), p.optString(17)) } }.getOrDefault(emptyList())
        if (f.at != 0L) return
        f.hiddenSeen.value = if (app.booper.data.Prefs.v.feedHideSeen) SeenPosts.all() else emptySet()
        if (l.isEmpty()) return
        f.posts.clear(); f.posts.addAll(l.distinctBy { it.id })
        f.igNext.value = o.optString("ig"); f.igMore.value = o.optBoolean("igm"); f.rdMore.value = o.optBoolean("rdm"); f.lmNext.value = o.optString("lm"); f.lmMore.value = o.optBoolean("lmm")
        f.at = o.optLong("at")
    }
}

/** Ids of the posts that were on the screen, the newest last; kept in a file of their own, the oldest fall out. */
private object SeenPosts {
    private const val MAX = 14000
    private fun sp() = app.booper.engine.Engine.appContext().getSharedPreferences("booper_seen", 0)
    private val ids: LinkedHashSet<String> by lazy {
        LinkedHashSet(sp().getString("ids", "").orEmpty().split('\n').filter { it.isNotEmpty() })
            .also { it.addAll(rsp().getStringSet("feedSeen", emptySet()).orEmpty()) }
    }
    fun all(): Set<String> = HashSet(ids)
    /** Liked or hidden by hand. */
    fun done(id: String) = add(listOf(id))
    private var saving: kotlinx.coroutines.Job? = null
    /** Thousands of numbers: written once the hand rests, never while the list moves. */
    private fun keep() {
        if (saving?.isActive == true) return
        saving = feedScope.launch {
            kotlinx.coroutines.delay(2500)
            val now = ids.toTypedArray()
            withContext(Dispatchers.IO) { sp().edit().putString("ids", now.joinToString("\n")).commit() }
            if (ids.size != now.size || ids.lastOrNull() != now.lastOrNull()) { saving = null; keep() }
        }
    }
    fun add(new: List<String>) {
        var changed = false
        new.forEach { if (ids.add(it)) changed = true }
        if (!changed) return
        val old = ids.iterator()
        while (ids.size > MAX && old.hasNext()) { old.next(); old.remove() }
        keep()
        if (rsp().contains("feedSeen")) rsp().edit().remove("feedSeen").apply()
    }
}

/** Social tab: Instagram posts of people you follow + your Reddit home feed, mixed. Stories stay on the inbox screen. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen() {
    val ig = socialAcc(Network.INSTAGRAM)
    val rd = socialAcc(Network.REDDIT)
    val s by app.booper.data.Prefs.s.collectAsState()
    val dc = socialAcc(Network.DISCORD)
    val talk = rd != null
    var picked by FeedCache.src
    var sort by remember { mutableStateOf(rp("redditSort").ifBlank { "best" }) }
    var typed by FeedCache.typed
    var query by FeedCache.query
    var searching by FeedCache.searching
    var refreshing by remember { mutableStateOf(false) }
    var savedOpen by remember { mutableStateOf(false) }
    var lemmyDlg by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    if (adding) SocialSheet({ adding = false }) {}
    var redditDlg by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val sp = remember { app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0) }
    var nsfwPicked by remember { mutableStateOf(sp.getBoolean("feedNsfwOnly", false)) }
    fun setNsfw(on: Boolean) { nsfwPicked = on; sp.edit().putBoolean("feedNsfwOnly", on).apply() }
    // one network at a time
    val tt = socialAcc(Network.TIKTOK)?.takeIf { sp.getBoolean("socialTiktok", false) }
    fun hid(k: String) = app.booper.data.Extra.flag("hide_$k")
    val pages = (listOfNotNull(if (ig != null) "ig" to Network.INSTAGRAM else null, if (talk) "rd" to Network.REDDIT else null, if (Lemmy.shown) "lm" to null else null, if (dc != null) "dc" to Network.DISCORD else null, if (app.booper.engine.GitHub.on) "gh" to null else null, if (tt != null) "tt" to Network.TIKTOK else null, "fo" to null) as List<Pair<String, Network?>>).filter { !hid(it.first) } + postNets.filter { app.booper.data.Extra.flag("page_" + it.first) && (it.first != "rs" || !talk) }.map { it.first to null }
    val src = pages.firstOrNull { it.first == picked }?.first ?: pages.firstOrNull()?.first ?: "ig"
    val nsfwOnly = nsfwPicked && src == "rd"
    val board = src == "rd" || src == "lm"
    // pages with a search and settings of their own
    val apart = src in setOf("dc", "gh", "fo") || postNets.any { it.first == src }
    fun pick(k: String) { picked = k; rsp().edit().putString("feedSrc", k).apply() }
    // posts from subreddits you do not follow, mixed in like on Reddit's own home page
    var suggest by remember { mutableStateOf(sp.getBoolean("feedSuggest", true)) }
    var igSuggest by remember { mutableStateOf(sp.getBoolean("igSuggest", false)) }
    var spoilers by remember { mutableStateOf(sp.getBoolean("feedSpoilers", false)) }
    var blur by remember { mutableStateOf(sp.getBoolean("feedBlur", true)) }
    val revealed = FeedCache.revealed
    fun covered(p: FeedPost) = ((blur && p.nsfw) || (!spoilers && p.spoiler)) && p.id !in revealed
    // which of the posts: all, with a picture, with a video, or only text
    var kind by remember { mutableStateOf(rp("feedKind")) }
    var top by remember { mutableStateOf(rp("feedTop")) }
    // an opened subreddit has an order of its own, and can be searched by words or by flair
    val inR = src == "rd" && query.trim().removePrefix("/").startsWith("r/", true)
    val inC = src == "lm" && query.trim().removePrefix("/").startsWith("c/", true)
    val inside = inR || inC
    val subName = if (inC) query.trim().removePrefix("/").lowercase() else if (inR) query.trim().removePrefix("/").substring(2).trim('/').lowercase() else ""
    var subSort by remember(subName) { mutableStateOf(orderOf(subName)) }
    var flairOn by remember(query) { mutableStateOf("") }
    var words by remember(query) { mutableStateOf("") }
    var seek by remember(query) { mutableStateOf("") }
    val find = if (flairOn.isBlank()) words else "flair:" + flairOn + if (words.isBlank()) "" else BOTH + words
    val ask = remember(src, ig?.id, rd?.id, Lemmy.whose, sort, subSort, find, top, nsfwOnly, query, suggest, s.feedNsfwMix) {
        FeedAsk(src, if (inside) subSort else sort, if (inside && find.isNotBlank()) query.trim() + " " + find else query, nsfwOnly, suggest, s.feedNsfwMix) }
    val key = ask.name
    val cache = remember(key) { FeedCache.of(key) }
    val posts = cache.posts
    val igMore by cache.igMore; val rdMore by cache.rdMore; val lmMore by cache.lmMore
    val loading by cache.loading
    val err by cache.err
    // it goes on when the screen is left, so the next visit finds it done
    suspend fun load(reset: Boolean, quiet: Boolean = false) {
        if (src == "dc" || src == "gh" || src == "tt" || src == "fo") return
        if (reset && refreshing) { mySubs = null; plainOff = 0L }
        val to = cache; val what = ask
        try { feedScope.async { fill(to, what, reset, quiet) }.await() } finally { if (reset && !quiet) refreshing = false }
    }
    fun more() = when (src) { "ig" -> igMore; "rd" -> rdMore && rd != null; "lm" -> lmMore; else -> false }
    // a person or a subreddit opened on purpose shows all it has; a person's page leaves nothing out, not even by the word filter
    val asked = query.trim().removePrefix("/")
    val person = asked.startsWith("u/", true)
    val sub = asked.startsWith("r/", true) || asked.startsWith("c/", true)
    val opened = person || sub
    fun fits(p: FeedPost) = (opened || if (nsfwOnly) p.nsfw else s.feedNsfwMix || !p.nsfw || (Lemmy.adult && Lemmy.mine(p.user))) && ((if (p.net == Network.INSTAGRAM) igSuggest else suggest) || !p.suggested) && (person || !RedditFilter.hides(p, opened)) && (opened || !board || !Places.closed(p.user)) &&
        when (src) { "ig" -> p.net == Network.INSTAGRAM; "rd" -> p.net == Network.REDDIT && p.lemmy == 0L; "lm" -> p.lemmy != 0L; else -> true } &&
        when (kind) { "pic" -> p.media.any { !it.video }; "video" -> p.media.any { it.video }; "text" -> p.media.isEmpty(); else -> true }
    fun visible(p: FeedPost) = p.id !in cache.hiddenSeen.value && (p.twin.isEmpty() || p.twin !in cache.hiddenSeen.value) && fits(p)
    LaunchedEffect(key) {
        if (src == "dc" || src == "gh" || src == "tt" || src == "fo") return@LaunchedEffect
        if (cache.at == 0L && query.isBlank()) FeedCache.restore(cache)
        // back after a while: what was seen is gone, the rest is there at once
        if (cache.leftAt > 0L && query.isBlank() && s.feedHideSeen && System.currentTimeMillis() - cache.leftAt > 20_000L) {
            cache.hiddenSeen.value = SeenPosts.all(); cache.list.requestScrollToItem(0)
        }
        if (posts.isEmpty()) load(true)
        // new ones are fetched without a wheel and wait below what is on the screen
        else if (System.currentTimeMillis() - cache.at > FEED_AGE) load(true, quiet = true)
        // it goes on like that for as long as the page is looked at, never while the app is away
        while (query.isBlank()) {
            kotlinx.coroutines.delay(60_000)
            app.booper.engine.Engine.front.first { it > 0 }
            if (!loading && System.currentTimeMillis() - cache.at > FEED_AGE) load(true, quiet = true)
        }
    }
    // the pictures of the next posts are there before the posts are
    LaunchedEffect(cache) {
        val ctx = app.booper.engine.Engine.appContext()
        val asked = HashSet<String>()
        snapshotFlow { (cache.list.layoutInfo.visibleItemsInfo.lastOrNull()?.key as? String) to posts.size }.collect { (last, _) ->
            val from = posts.indexOfFirst { it.id == last }
            if (from < 0) return@collect
            posts.asSequence().drop(from + 1).filter { visible(it) }.take(if (app.booper.engine.Native.freeNet()) 10 else 4).flatMap { it.media.take(1) }.map { it.url.substringBefore("#v=") }
                .filter { it.startsWith("http") && asked.add(it) }.toList().forEach { coil.Coil.imageLoader(ctx).enqueue(coil.request.ImageRequest.Builder(ctx).data(it)
                    // no larger than it is shown: a full-size picture of a camera stops the list for a moment
                    .size(coil.size.Size(coil.size.Dimension.Pixels(ctx.resources.displayMetrics.widthPixels), coil.size.Dimension.Undefined)).build()) }
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        if (FeedCache.leftAt > 0 && System.currentTimeMillis() - FeedCache.leftAt > 5 * 60_000L) Places.forget()
        onDispose { FeedCache.leftAt = System.currentTimeMillis() }
    }
    androidx.compose.runtime.DisposableEffect(cache) { onDispose {
        // a picture or the comments opened on top: the list is still being read and keeps its place
        val over = Screen.Feed in Nav.stack && Nav.top != Screen.Feed
        cache.leftAt = if (over) 0L else System.currentTimeMillis(); if (query.isBlank() || cache.name.endsWith("|")) FeedCache.save(cache) } }
    val state = cache.list
    // near the end of the list pages are fetched until there is something new to show: a page may hold only seen or filtered posts
    LaunchedEffect(state, key, src, suggest, s.feedNsfwMix, kind) {
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to state.layoutInfo.totalItemsCount }.collect { (at, total) ->
            // well before the end, so the end is not reached
            if (at < total - 40 || System.currentTimeMillis() < cache.restUntil) return@collect
            fun count() = posts.count { visible(it) }
            val enough = count() + 30
            var failed = 0
            // a feed that only repeats seen posts is given up after a while instead of being read to its end
            var dry = 0
            while (more() && count() < enough && failed < 3 && dry < (if (src == "ig") 4 else 8)) {
                if (loading) { kotlinx.coroutines.delay(150); continue }
                app.booper.engine.Engine.front.first { it > 0 }
                val before = count()
                load(false)
                if (err.isNotBlank()) { failed++; kotlinx.coroutines.delay(2000L * failed) } else { failed = 0; dry = if (count() > before) 0 else dry + 1; kotlinx.coroutines.delay(150) }
            }
            // without a pause the wheel's coming and going alone would begin it all over again, for ever
            if (failed >= 3) cache.restUntil = System.currentTimeMillis() + 60_000
            else if (count() < enough) { cache.restUntil = System.currentTimeMillis() + 5 * 60_000; cache.caught.value = true }
        }
    }
    // what is on the screen counts as seen; not while the scroll bar is flying past
    LaunchedEffect(state) {
        snapshotFlow {
            if (dragging) emptyList() else state.layoutInfo.let { info -> info.visibleItemsInfo.filter { it.offset < info.viewportEndOffset - 200 }.mapNotNull { (it.key as? String)?.takeIf { k -> k != "stories" } } }
        }.collect { on ->
            SeenPosts.add(if (src == "lm") on.toHashSet().let { h -> on + posts.filter { it.id in h }.map { it.twin }.filter { it.isNotEmpty() } } else on)
        }
    }
    // the page of Wikipedia is there once by itself; taken away, it stays away
    LaunchedEffect(Unit) { Shelf.ready(); if (!app.booper.data.Extra.flag("wk_new")) { app.booper.data.Extra.set("wk_new", true); app.booper.data.Extra.set("page_wk", true) } }
    LaunchedEffect(rd?.id) { if (rd != null) RedditFilter.flush() }
    LaunchedEffect(ig?.id, rd?.id) { while (true) { app.booper.engine.Engine.front.first { it > 0 }; SocialNews.load(); kotlinx.coroutines.delay(5 * 60_000L) } }
    val orange = androidx.compose.material3.FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFFFF4500), selectedLabelColor = Color.White, selectedLeadingIconColor = Color.White)
    androidx.activity.compose.BackHandler(searching || query.isNotBlank()) { typed = ""; query = ""; searching = false }
    // in an opened subreddit the search is left first, then the subreddit
    androidx.activity.compose.BackHandler(inside && find.isNotBlank()) { flairOn = ""; words = ""; seek = "" }
    val bar = sub && board && !savedOpen && (src == "lm" || !app.booper.data.Extra.flag("reddit_web"))
    // the page's own beginning; from there, its first post
    fun goHome() {
        val away = query.isNotBlank() || searching || savedOpen
        typed = ""; query = ""; searching = false; savedOpen = false
        if (src == "fo") forumsHome() else if (!away && src != "gh") scope.launch { cache.list.requestScrollToItem(0) }
    }
    val tapped = FeedCache.home.intValue
    var answered by remember { mutableStateOf(tapped) }
    // the rows at the top: another page, or going to the beginning, brings them back
    val tuck = remember { TopTuck() }
    LaunchedEffect(src, query, tapped, savedOpen) { tuck.out = true }
    LaunchedEffect(state) { snapshotFlow { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 }.collect { if (it) tuck.out = true } }
    LaunchedEffect(tapped) { if (tapped != answered) { answered = tapped; goHome() } }
    if (lemmyDlg) LemmyDialog { lemmyDlg = false }
    Amoled {
    Tabbed("feed") {
    androidx.compose.runtime.CompositionLocalProvider(LocalTuck provides tuck) {
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().nestedScroll(tuck)) {
        // an opened subreddit takes a single line, the rest of the screen belongs to its posts
        if (bar) SubBar(asked, posts.firstOrNull { it.user.equals(asked, true) }?.joined ?: (subName in keptSubs()), seek, { seek = it; if (it.isBlank()) words = "" }, { if (inside) words = it else if (it.isNotBlank()) { typed = it; query = it } },
            { typed = ""; query = ""; searching = true }, { typed = ""; query = ""; searching = false }, { settings = true })
        else Tucked(searching || pages.isEmpty()) { Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // moved sideways only when there is more than fits
            val along = rememberScrollState()
            Row(Modifier.weight(1f).horizontalScroll(along, enabled = along.maxValue in 1 until Int.MAX_VALUE)) {
            pages.forEach { (k, n) ->
                Box(Modifier.padding(end = 6.dp).size(44.dp).clip(CircleShape)
                    // held: the whole page gets a lock, or loses it
                    .combinedClickable(onLongClick = { Places.flip("page:$k") }) { if (src != k) Places.enter("page:$k") { query = ""; typed = ""; searching = false; pick(k) } else if (k == "rd" || k == "lm" || k == "ig") goHome() else FeedCache.home.intValue++ }, contentAlignment = Alignment.Center) {
                    val post = postNets.firstOrNull { it.first == k }?.second
                    val mark = if (post != null) postMark(k) else if (k == "lm") app.booper.R.drawable.ic_net_lemmy else n?.glyph ?: app.booper.R.drawable.ic_net_github
                    if (k == "fo") Icon(Icons.Outlined.Forum, L("Forums"), Modifier.size(26.dp).graphicsLayer { alpha = if (src == k) 1f else 0.45f }, tint = Color.White)
                    else Icon(androidx.compose.ui.res.painterResource(mark), post ?: if (k == "lm") "Lemmy" else n?.title ?: "GitHub", Modifier.size(26.dp).graphicsLayer { alpha = if (src == k) 1f else 0.45f }, tint = Color.White)
                    if (Places.locked("page:$k")) Icon(Icons.Outlined.Lock, L("Locked"), Modifier.align(Alignment.BottomEnd).padding(2.dp).size(14.dp).clip(CircleShape).background(Color.Black), tint = Color.White)
                }
            }
            Box(Modifier.size(44.dp).clip(CircleShape).clickable { adding = true }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Add, L("Add account"), Modifier.graphicsLayer { alpha = 0.7f }) }
            }
            if ((src == "ig" && ig != null) || (src == "rd" && rd != null)) IconButton({ savedOpen = !savedOpen }) { Icon(if (savedOpen) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, L("Bookmarks")) }
            if (board && (src == "lm" || !app.booper.data.Extra.flag("reddit_web"))) ShelfButton(src, if (src == "lm") "Lemmy" else "Reddit") { n ->
                fun new() = posts.filter { visible(it) && it.link.isNotBlank() && !Shelf.has(it.link) }
                var tries = 0
                while (new().size < n && more() && tries++ < 40) { if (loading) { kotlinx.coroutines.delay(300); continue }; load(false); if (err.isNotBlank()) break }
                new().take(n).map { Shelf.Take(src, it, null) } }
            if (!apart && (talk || ig != null || src == "lm")) IconButton({
                searching = !searching
                if (!searching) { typed = ""; query = "" } else scope.launch { cache.list.scrollToItem(0) }
            }) { Icon(if (searching) Icons.Outlined.Close else Icons.Outlined.Search, L("Search")) }
            val set = !apart
            // what happened on Instagram and Reddit; held, the settings of this page
            if (ig != null || rd != null) Box(Modifier.size(44.dp).clip(CircleShape).combinedClickable(onLongClickLabel = L("Settings"), onLongClick = { if (set) settings = true }) { Nav.push(Screen.SocialNews) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Notifications, L("Notifications"))
                if (SocialNews.fresh) Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp).size(8.dp).clip(CircleShape).background(Color.White))
            } else if (set) IconButton({ settings = true }) { Icon(Icons.Outlined.Settings, L("Settings")) }
        } }
        if (redditDlg) RedditKeyDialog { redditDlg = false; if (it) { rToken = ""; mySubs = null; scope.launch { load(true) } } }
        if (settings) FeedSettings({ settings = false }) {
            if (src == "ig") SwitchRow(Icons.Outlined.AutoAwesome, L("Suggested posts (Explore)"), null, igSuggest) { igSuggest = it; sp.edit().putBoolean("igSuggest", it).apply() }
            if (board) {
                if (src == "rd") SwitchRow(Icons.Outlined.NoAdultContent, L("Only NSFW"), L("Reddit shows only the NSFW subreddits you joined"), nsfwPicked) { revealed.clear(); setNsfw(it) }
                SwitchRow(Icons.Outlined.BlurOn, L("Blur NSFW"), null, blur) { blur = it; revealed.clear(); sp.edit().putBoolean("feedBlur", it).apply() }
                SwitchRow(Icons.Outlined.Visibility, L("Show spoilers"), null, spoilers) { spoilers = it; revealed.clear(); sp.edit().putBoolean("feedSpoilers", it).apply() }
                SwitchRow(Icons.Outlined.NoAdultContent, L("NSFW in the normal feed"), null, s.feedNsfwMix) { v -> app.booper.data.Prefs.update { it.copy(feedNsfwMix = v) } }
                if (src == "rd") SwitchRow(Icons.Outlined.AutoAwesome, L("Suggested posts"), null, suggest) { suggest = it; sp.edit().putBoolean("feedSuggest", it).apply(); if (it) scope.launch { load(true) } }
            }
            if (sub) MenuRow(if (Places.locked(asked)) Icons.Outlined.Lock else Icons.Outlined.LockOpen, (if (Places.locked(asked)) L("Unlock") else L("Lock")) + " " + asked) { settings = false; Places.flip(asked) }
            Header(L("Kind of posts"))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("" to L("All"), "pic" to L("Photos"), "video" to L("Videos"), "text" to L("Only text")).forEach { (k, name) ->
                    if (k != "text" || board) FilterChip(kind == k, { kind = k; rsp().edit().putString("feedKind", k).apply() }, { Text(name) }, colors = orange)
                }
            }
            SwitchRow(Icons.Outlined.VisibilityOff, L("Don't show seen posts again"), null, s.feedHideSeen) { v -> app.booper.data.Prefs.update { it.copy(feedHideSeen = v) }; cache.hiddenSeen.value = if (v) SeenPosts.all() else emptySet() }
            if (board) {
                MenuRow(Icons.Outlined.Block, L("Reddit filter"), sub = L("Blocked words and people; opens with your lock")) { settings = false; Nav.auth(L("Reddit filter")) { Nav.push(Screen.RedditFilter) } }
            }
            if (src == "lm") {
                Header("Lemmy")
                SwitchRow(Icons.Outlined.NoAdultContent, L("Show NSFW"), L("Also without an account; most of it stands under New"), Lemmy.adult) { v -> Lemmy.adult = v; revealed.clear(); scope.launch { Lemmy.tellAdult(v) } }
                SwitchRow(Icons.Outlined.Public, L("Server behind the names"), "c/name@server", Lemmy.servers) { Lemmy.servers = it }
                // several accounts: one tap changes between them
                if (Lemmy.accounts.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Lemmy.accounts.sortedBy { it.user }.forEach { a -> FilterChip(a.user == Lemmy.user, { Lemmy.use(a.user) }, { Text(a.user) }, colors = orange) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Subscribed" to L("My communities"), "All" to L("Everything"), "Local" to L("Only this server")).forEach { (k, name) -> if (k != "Subscribed" || Lemmy.on || Lemmy.local.isNotEmpty()) FilterChip(Lemmy.view == k, { Lemmy.view = k }, { Text(name) }, colors = orange) }
                }
                if (!Lemmy.on) {
                    var own by remember { mutableStateOf("") }
                    Text(L("Server read without an account"), Modifier.padding(start = 26.dp, top = 8.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf(Lemmy.guest) + (Lemmy.known - Lemmy.guest)).forEach { h -> FilterChip(h == Lemmy.guest, { Lemmy.guest = h }, { Text(h) }, colors = orange) }
                    }
                    val typedHost = Lemmy.serverOf(own, "")
                    androidx.compose.material3.OutlinedTextField(own, { own = it.trim() }, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), singleLine = true, shape = CircleShape, placeholder = { Text(L("Another server")) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled = false, keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (typedHost.isNotBlank()) { Lemmy.guest = typedHost; own = "" } }))
                }
                MenuRow(androidx.compose.ui.graphics.vector.ImageVector.vectorResource(app.booper.R.drawable.ic_net_lemmy), if (Lemmy.on) L("Accounts") else L("Sign in or create an account"), sub = Lemmy.user.ifBlank { L("Not needed for reading") }) { settings = false; lemmyDlg = true }
            }
            if (board || src == "ig") SwitchRow(androidx.compose.ui.graphics.vector.ImageVector.vectorResource(app.booper.R.drawable.ic_net_lemmy), L("Lemmy page in Social"), null, Lemmy.shown) { Lemmy.shown = it }
            if (src == "rd") {
            MenuRow(Icons.Outlined.Key, "Reddit API") { settings = false; redditDlg = true }
            SwitchRow(Icons.Outlined.Public, L("Reddit as a web page"), L("Works without an account; the source is chosen at the top of it"), app.booper.data.Extra.flag("reddit_web")) { app.booper.data.Extra.set("reddit_web", it) }
            MenuRow(Icons.Outlined.Public, L("My subreddits and other viewers")) { settings = false; Nav.push(Screen.Look()) }
            }
        }
        if (pages.isEmpty()) Text(L("Add an Instagram or Reddit account to see posts here."), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        // a locked page that was the last one open shows nothing until it is unlocked
        if (Places.closed("page:$src")) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { androidx.compose.material3.OutlinedButton({ Places.enter("page:$src") {} }) { Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp)); Text(L("Open"), Modifier.padding(start = 8.dp)) } }
            return@Column
        }
        if (src == "gh") { androidx.compose.runtime.key(tapped) { GitPane(Modifier.weight(1f)) }; return@Column }
        if (postNets.any { it.first == src }) { androidx.compose.runtime.key(src) { PostsPane(src, tapped, Modifier.weight(1f)) { pick(pages.firstOrNull { it.first != src }?.first ?: "fo") } }; return@Column }
        if (src == "fo") { ForumPane(Modifier.weight(1f)); return@Column }
        if (savedOpen && ((src == "ig" && ig != null) || (src == "rd" && rd != null))) {
            androidx.activity.compose.BackHandler { savedOpen = false }
            androidx.compose.runtime.key(src) { SavedPane(src, { sub -> savedOpen = false; query = sub; typed = sub }, Modifier.weight(1f)) }
            return@Column
        }
        // the posts as a page: with an account or without, from the source that is chosen there
        if (src == "rd" && app.booper.data.Extra.flag("reddit_web")) { LookPane(if (query.isBlank()) "" else "r/" + query.removePrefix("/").removePrefix("r/"), Modifier.weight(1f).fillMaxWidth(), null); return@Column }
        if (src == "tt" && tt != null) { AccountChips(Network.TIKTOK); androidx.compose.runtime.key(tt.id, tapped) { TikTokPane(tt.id, Modifier.weight(1f)) }; return@Column }
        if (src == "dc" && dc != null) { AccountChips(Network.DISCORD); androidx.compose.runtime.key(dc.id, tapped) { DiscordPane(dc.id, Modifier.weight(1f)) }; return@Column }
        if (query.isBlank() && !searching && src != "lm") Tucked { AccountChips(if (src == "ig") Network.INSTAGRAM else Network.REDDIT) }
        if (err.isNotBlank()) Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        // over another connection a list that failed is asked for again by itself
        val net by netTurn.collectAsState()
        var netWas by remember { mutableStateOf(net) }
        LaunchedEffect(net) { if (net != netWas) { netWas = net; if (board && (err.isNotBlank() || posts.isEmpty())) { kotlinx.coroutines.delay(1500); load(true) } } }
        if (src == "rd" && RedditWeb.asGuest && posts.isNotEmpty() && query.isBlank()) Tucked {
            var page by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(L(if (RedditWeb.aged) "Reddit wants to verify the age of this account. Until then you see the normal posts, as without an account." else "Reddit gives this account nothing right now. You see the normal posts, as without an account."),
                    Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.material3.TextButton({ page = true }) { Text(L("Open Reddit's page")) }
            }
            if (page) RedditPage(false) { page = false; plainOff = 0L; RedditWeb.drop(); scope.launch { load(true) } }
        }
        if (src == "rd" && redditAcc() != null && !loading && (err.isNotBlank() || posts.isEmpty())) {
            var page by remember { mutableStateOf(false) }
            var signIn by remember { mutableStateOf(false) }
            Column(Modifier.padding(horizontal = 16.dp)) {
                var out by remember { mutableStateOf(false) }
                LaunchedEffect(page, err) { out = "reddit_session" !in redditCookie() }
                Text(if (out) L("You are signed out of Reddit, that is why there are no posts.") else L("If Reddit asks for your age you can choose not now on its page; posts that are not mature are shown here without it."), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (out) androidx.compose.material3.Button({ signIn = true; page = true }) { Text(L("Sign in to Reddit")) }
                androidx.compose.material3.TextButton({ signIn = false; page = true }) { Text(L("Open Reddit's page")) }
                androidx.compose.material3.TextButton({ app.booper.data.Extra.set("reddit_web", true) }) { Text(L("Read as a web page, also without an account")) }
            }
            if (page) RedditPage(signIn) { page = false; plainOff = 0L; RedditWeb.drop(); scope.launch { load(true) } }
        }
        // Reddit gave no list: its page stands in, so that there is something to read
        if (src == "rd" && !searching && !loading && posts.isEmpty() && err.isNotBlank() && query.trim().removePrefix("/").let { it.isEmpty() || it.startsWith("r/", true) || it.startsWith("u/", true) }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(L("Reddit's own page, until the list comes again"), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.material3.TextButton({ scope.launch { load(true) } }) { Text(L("Try again")) }
            }
            androidx.compose.runtime.key(query) { LookPane(query.trim().removePrefix("/").substringBefore(' ').let { if (it.startsWith("u/", true)) "user/" + it.substring(2) else it }, Modifier.weight(1f).fillMaxWidth(), null) }
            return@Column
        }
        // what is typed looks for accounts on Instagram and for subreddits, people and posts on Reddit, whichever is chosen above
        val goTo = { q: String -> val open = { query = q; typed = q; if (q.isNotBlank()) { val w = q.trim().removePrefix("/"); if (Lemmy.mine(w)) { if (src != "lm") { Lemmy.shown = true; pick("lm") } } else if (talk && (src == "ig" || (src == "lm" && w.startsWith("r/", true)))) pick("rd") } }
            // a locked subreddit or community asks for the lock
            if (Places.closed(q.trim().removePrefix("/"))) Places.enter(q.trim().removePrefix("/")) { open() } else open() }
        if (!bar && (searching || query.isNotBlank())) {
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { if (query.isBlank()) runCatching { focus.requestFocus() } }
            androidx.compose.material3.OutlinedTextField(typed, { typed = it; if (it.isBlank()) query = "" }, Modifier.fillMaxWidth().padding(horizontal = 12.dp).focusRequester(focus), singleLine = true, shape = CircleShape,
                placeholder = { Text(if (src == "ig") L("Search Instagram accounts") else if (src == "lm") L("Search, or c/community") else L("Search, or r/subreddit")) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { if (src != "ig") goTo(typed.trim()) }))
            if (typed.isNotBlank() && typed.trim() != query) {
                SearchResults(typed.trim(), if (src == "ig") ig?.id else null, src == "rd" && rd != null, src == "lm", Modifier.weight(1f).navigationBarsPadding(), goTo)
                return@Column
            }
        }
        // pinned people stand in front
        val shown = posts.filter { visible(it) }.let { l -> if (query.isBlank()) l.sortedByDescending { isPinnedPerson(it.user) } else l }
        if (bar) Tucked { SubTools(asked, inside, posts, subSort, { subSort = it; rsp().edit().putString("subOrder:$subName", it).apply() }, flairOn) { flairOn = it } }
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(refreshing, { refreshing = true; scope.launch { load(true) } }, Modifier.weight(1f)) {
        LazyColumn(Modifier.fillMaxSize(), state = state) {
            // stories belong to Instagram and WhatsApp, so they step aside on the Reddit filters
            // Instagram and WhatsApp stories; without an Instagram account the WhatsApp ones are still there
            if (board && query.isBlank()) item(key = "order") {
                FeedOrder(sort, top, { sort = it; rsp().edit().putString("redditSort", it).apply() }) { top = it; rsp().edit().putString("feedTop", it).apply() }
            }
            if ((src == "ig" || ig == null) && !nsfwOnly && query.isBlank()) item(key = "stories") { Column { StoriesRow(instagram = src == "ig" && ig != null) } }
            itemsIndexed(shown, key = { _, p -> p.id }, contentType = { _, p -> p.media.size.coerceAtMost(2) + if (p.net == Network.REDDIT) 10 else 0 }) { _, p ->
                PostCard(p, covered(p), { revealed.add(p.id) }, { sub -> goTo(sub) }, hide = { SeenPosts.add(listOf(p.id, p.twin).filter { it.isNotEmpty() }); cache.hiddenSeen.value += p.id },
                    onFlair = if (inR) { x: String -> flairOn = x } else null) { url ->
                    // the viewer holds this post's own photos and videos
                    val all = p.media.map { GalleryItem(it.url, it.video, link = p.link) }
                    Nav.push(Screen.Gallery(all, all.indexOfFirst { it.src == url }.coerceAtLeast(0)))
                }
            }
            if (src == "rd" && !loading && shown.isEmpty()) item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.TextButton({ Nav.push(Screen.Look(query.trim().removePrefix("/").takeIf { it.startsWith("r/", true) }.orEmpty())) }) { Text(L("Show Reddit's own page")) }
                }
            }
            if (loading && (!cache.quiet.value || shown.isEmpty())) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { WaitRing(Modifier.size(26.dp), strokeWidth = 2.dp) } }
            else if (cache.caught.value) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(L("There are no new posts at the moment"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (cache.spare.any { fits(it) }) androidx.compose.material3.TextButton({
                        val have = posts.mapTo(HashSet()) { it.id }; val back = cache.spare.filter { have.add(it.id) }; cache.hiddenSeen.value -= back.mapTo(HashSet()) { it.twin }
                        cache.spare.clear(); cache.hiddenSeen.value -= back.mapTo(HashSet()) { it.id }; posts.addAll(back); cache.caught.value = false
                    }) { Text(L("Show the ones already seen")) }
                    androidx.compose.material3.TextButton({ refreshing = true; scope.launch { load(true) } }) { Text(L("Look again")) }
                }
            }
            else if (shown.isEmpty() && err.isBlank() && pages.isNotEmpty()) item {
                Text(if (nsfwOnly && posts.isEmpty()) L("No NSFW posts from your subreddits. Join some, and switch mature content on in your Reddit account.") else if (query.isNotBlank()) L("Nothing here") else L("No new posts. Pull down to try again."),
                    Modifier.fillMaxWidth().padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ScrollThumb(state, Modifier.align(Alignment.CenterEnd)) { dragging = it }
        val deep by remember(state) { androidx.compose.runtime.derivedStateOf { state.firstVisibleItemIndex > 3 } }
        if (deep) Box(Modifier.align(Alignment.BottomEnd).padding(end = 24.dp, bottom = 16.dp).size(46.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            .clickable { scope.launch { if (state.firstVisibleItemIndex > 8) state.scrollToItem(8); state.animateScrollToItem(0) } }, contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.ArrowUpward, L("Back to the top"), Modifier.size(22.dp), tint = Color.White)
        }
        }
    }
    }
    }
    }
}

/** Pure black behind the posts and the comments, whatever theme the rest of the app has. */
@Composable
internal fun Amoled(content: @Composable () -> Unit) {
    val now = MaterialTheme.colorScheme
    val dark = if (now.background.luminance() < 0.5f) now else androidx.compose.material3.darkColorScheme()
    MaterialTheme(colorScheme = dark.copy(background = Color.Black, surface = Color.Black), typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White, content = content)
    }
}

private val spans = listOf("all" to "All time", "year" to "This year", "month" to "This month", "week" to "This week", "day" to "Today")

/** One chosen thing on a chip; a tap opens the others below it. */
@Composable
private fun FoldChip(now: String, all: List<Pair<String, String>>, off: String = "", pick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        LowChip(false, { open = true }) {
            Text(all.firstOrNull { it.first == now }?.second?.let { L(it) } ?: off, color = Color.White, fontSize = 13.sp)
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(16.dp), tint = Color.White)
        }
        androidx.compose.material3.DropdownMenu(open, { open = false }, containerColor = Color.Black, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))) {
            all.forEach { (k, n) -> DropdownMenuItem({ Text(L(n), color = if (k == now) Color(0xFFFF4500) else Color.White) }, { open = false; pick(k) }) }
        }
    }
}
private val orders = listOf("best" to "Best", "hot" to "Hot", "new" to "New", "top" to "Top", "rising" to "Rising", "old" to "Oldest")

/** The order of the whole page, at its top: which one, and over which time. A time belongs to "Top" and chooses it. */
@Composable
private fun FeedOrder(order: String, span: String, pickOrder: (String) -> Unit, pickSpan: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        FoldChip(order, orders, pick = pickOrder)
        FoldChip(if (order == "top") span else "-", listOf("" to "Automatic") + spans.asReversed(), L("Time span")) { pickSpan(it); if (order != "top") pickOrder("top") }
    }
}

/** Under the line of an opened subreddit, in one row: its order and its flairs. "Top" pressed again asks over which time. */
@Composable
private fun SubTools(sub: String, sorts: Boolean, posts: List<FeedPost>, order: String, pickOrder: (String) -> Unit, flair: String, pick: (String) -> Unit) {
    val name = sub.substring(2).trim('/')
    val flairs = remember(sub) { androidx.compose.runtime.mutableStateListOf<String>() }
    val marks = remember(sub) { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    // a flair may be made of nothing that can be seen
    fun add(l: List<String>) { l.forEach { x -> if (x !in flairs && x.any { c -> !c.isWhitespace() && c.category != CharCategory.FORMAT }) flairs.add(x) } }
    // the subreddit's own list where Reddit hands it out, and whatever the posts carry
    if (sorts && sub.startsWith("r/", true)) LaunchedEffect(sub) {
        runCatching { val a = org.json.JSONArray(redditGet("r/" + enc(name) + "/api/link_flair_v2.json?raw_json=1")); (0 until a.length()).map { a.getJSONObject(it) }.let { l ->
            l.forEach { o -> flairMarks(o.optJSONArray("richtext"), o.optString("background_color")).let { if (it.isNotBlank()) marks[o.optString("text").trim()] = it } }; add(l.map { it.optString("text").trim() }) } }
    }
    LaunchedEffect(sub, posts.size) { posts.filter { it.user.equals(sub, true) }.let { l -> l.forEach { if (it.marks.isNotBlank()) marks[it.flair.trim()] = it.marks }; add(l.map { it.flair.trim() }) } }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val now = order.substringBefore(':'); val span = order.substringAfter(':', "all")
        if (sorts) {
            FoldChip(now, orders.filter { it.first != "rising" }) { pickOrder(if (it == "top") "top:all" else it) }
            FoldChip(if (now == "top") span else "-", spans.asReversed(), L("Time span")) { pickOrder("top:$it") }
        }
        // the chosen one stands in front, wherever it was chosen
        (listOf(flair).filter { it.isNotBlank() } + flairs.filter { it != flair }).forEach { x ->
            androidx.compose.runtime.key(x) { LowChip(x == flair, { pick(if (x == flair) "" else x) }, flairColor(marks[x].orEmpty())) {
                FlairRow(flairParts(x, marks[x].orEmpty()), on = flairColor(marks[x].orEmpty()).takeIf { x != flair })
                if (x == flair) Icon(Icons.Outlined.Close, null, Modifier.padding(start = 4.dp).size(14.dp), tint = Color.White)
            } }
        }
    }
}

/** The options that are not switched often, behind the gear. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun FeedSettings(close: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    androidx.compose.material3.ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // a part of the screen stays free above it; the rest is reached by scrolling inside
        val most = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.62f).dp
        Column(Modifier.fillMaxWidth().heightIn(max = most).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp), content = content)
    }
}

/** A scroll bar at the right edge that shows only while it is held; dragging it flies through the list. */
@Composable
private fun ScrollThumb(state: androidx.compose.foundation.lazy.LazyListState, modifier: Modifier, held: (Boolean) -> Unit) {
    var on by remember { mutableStateOf(false) }
    val alpha by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.tween(if (on) 60 else 700), label = "thumb")
    val tell by androidx.compose.runtime.rememberUpdatedState(held)
    Box(modifier.width(20.dp).fillMaxHeight().navigationBarsPadding().pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume(); on = true; tell(true)
            try {
                drag(down.id) { c ->
                    c.consume()
                    val total = state.layoutInfo.totalItemsCount
                    val bar = 64.dp.toPx()
                    if (total > 1 && size.height > bar) state.requestScrollToItem((((c.position.y - bar / 2) / (size.height - bar)).coerceIn(0f, 1f) * (total - 1)).toInt())
                }
            } finally { on = false; tell(false) }
        }
    }.drawBehind {
        val total = state.layoutInfo.totalItemsCount
        if (alpha > 0f && total > 1) {
            val bar = 64.dp.toPx(); val w = 6.dp.toPx()
            val y = (size.height - bar) * (state.firstVisibleItemIndex.toFloat() / (total - 1))
            drawRoundRect(Color.White.copy(alpha = 0.7f * alpha), androidx.compose.ui.geometry.Offset(size.width - w - 2.dp.toPx(), y), androidx.compose.ui.geometry.Size(w, bar), androidx.compose.ui.geometry.CornerRadius(w / 2, w / 2))
        }
    })
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun PostCard(p: FeedPost, covered: Boolean, reveal: () -> Unit, openSub: (String) -> Unit, whole: Boolean = false, hide: (() -> Unit)? = null, onFlair: ((String) -> Unit)? = null, onOpen: (String) -> Unit) {
    var talking by remember { mutableStateOf(false) }
    if (talking) IgCommentSheet(p.id) { talking = false }
    val likes = androidx.compose.runtime.rememberCoroutineScope()
    var comments by remember { mutableStateOf(false) }
    if (comments) RedditComments(p.link, p.lemmy) { comments = false }
    var sharing by remember { mutableStateOf<GalleryItem?>(null) }
    sharing?.let { ShareMediaDialog(it) { sharing = null } }
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.pic.isNotBlank()) AsyncImage(p.pic, null, Modifier.size(34.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            else if (p.net == Network.REDDIT) Box(Modifier.size(34.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape), contentAlignment = Alignment.Center) {
                Text(p.user.removePrefix("r/").removePrefix("c/").take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
            } else NetTile(p.net, 34.dp)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                // held: the person is pinned to the front, or let go again
                Text(Lemmy.shownName(p.user), Modifier.combinedClickable(onLongClick = { pinPost(p.user) }) { if (p.net == Network.REDDIT) openSub(p.user) else igAcc()?.let { Nav.push(Screen.IgProfile(it, p.user)) } }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.extra.isNotBlank()) Text(Lemmy.shownName(p.extra), if (p.net == Network.REDDIT) Modifier.clickable { openSub(p.extra) } else Modifier, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (p.lemmy != 0L) Icon(androidx.compose.ui.res.painterResource(app.booper.R.drawable.ic_net_lemmy), "Lemmy", Modifier.padding(end = 8.dp).size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            if (p.ts > 0) Text(stamp(p.ts), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box {
                var menu by remember { mutableStateOf(false) }
                var word by remember { mutableStateOf(false) }
                var away by remember { mutableStateOf(false) }
                val own = if (p.net == Network.INSTAGRAM) ownIg(p.user) else null
                if (away && own != null) DeleteAsk(L("Delete this post?"), { away = false }) {
                    away = false
                    feedScope.launch {
                        withContext(Dispatchers.IO) { runCatching { Native.igDelete(own, p.id) } }
                            .onSuccess { cacheGone(p.id); igForget(p.id); Toast.makeText(app.booper.engine.Engine.appContext(), L("Deleted"), Toast.LENGTH_SHORT).show() }
                            .onFailure { Toast.makeText(app.booper.engine.Engine.appContext(), it.message, Toast.LENGTH_LONG).show() }
                    }
                }
                if (word) RedditWordDialog { word = false }
                val ctx = androidx.compose.ui.platform.LocalContext.current
                IconButton({ menu = true }, Modifier.size(34.dp)) { Icon(Icons.Outlined.MoreVert, L("More"), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                androidx.compose.material3.DropdownMenu(menu, { menu = false }, containerColor = Color.Black, border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF333333))) {
                    @Composable fun entry(icon: androidx.compose.ui.graphics.vector.ImageVector, t: String, f: () -> Unit) = androidx.compose.material3.DropdownMenuItem({ Text(t) }, { menu = false; f() }, leadingIcon = { Icon(icon, null, Modifier.size(21.dp)) })
                    if (hide != null) entry(Icons.Outlined.VisibilityOff, L("Hide this post")) { hide() }
                    if (own != null) entry(Icons.Outlined.Delete, L("Delete")) { away = true }
                    entry(Icons.Outlined.PushPin, (if (isPinnedPerson(p.user)) L("Unpin") else L("Pin")) + " " + Lemmy.shownName(p.user)) { pinPost(p.user) }
                    if (p.net == Network.REDDIT && p.nsfw) RedditBlockEntries(p, { menu = false }) { word = true }
                    if (p.link.isNotBlank()) {
                        entry(Icons.Outlined.Link, L("Copy link")) { ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("link", app.booper.engine.Clean.url(p.link))) }
                        entry(Icons.Outlined.OpenInBrowser, L("Open in browser")) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(app.booper.engine.Clean.url(p.link))).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                    }
                }
            }
        }
        // Reddit and Lemmy: title first and bold, then the flair, the picture and only then the text
        val talk = p.net == Network.REDDIT
        val text = if (talk) p.caption.substringAfter("\n\n", "") else p.caption
        // a tap on the words opens all of them right here, another one folds them again
        var full by androidx.compose.runtime.saveable.rememberSaveable(p.id) { mutableStateOf(false) }
        val caption = @Composable {
            if (text.isNotBlank()) Text(if (talk) redditText(if (whole || full) text else text.take(600), MaterialTheme.colorScheme.primary) else androidx.compose.ui.text.AnnotatedString(text.replace(Regex("\\n\\s*\\n"), "\n")),
                Modifier.fillMaxWidth().then(if (whole) Modifier else Modifier.clickable { full = !full }).padding(horizontal = 12.dp, vertical = 4.dp), fontSize = 14.sp,
                maxLines = if (whole || full) Int.MAX_VALUE else if (talk) 3 else 4, overflow = TextOverflow.Ellipsis)
        }
        if (talk) {
            val title = p.caption.substringBefore("\n\n")
            // the flair stands right after the last word of the title and only goes to a new line when there is no room
            val flair = remember(p.flair, p.marks) { flairParts(p.flair, p.marks) }
            val measure = androidx.compose.ui.text.rememberTextMeasurer()
            val wide = with(androidx.compose.ui.platform.LocalDensity.current) {
                if (flair.isEmpty()) 0.sp else remember(flair) { flair.map { (t, pic) -> if (pic != null) 16.dp else measure.measure(t, androidx.compose.ui.text.TextStyle(fontSize = 12.sp), maxLines = 1).size.width.toDp() + 1.dp }
                    .fold(20.dp) { a, b -> a + b } + (4 * flair.zipWithNext().count { (a, b) -> a.second == null || b.second == null }).dp }.coerceAtMost(240.dp).toSp()
            }
            val line = androidx.compose.ui.text.buildAnnotatedString {
                append(title)
                if (flair.isNotEmpty()) { if (title.isNotBlank()) append(' '); appendInlineContent("flair", p.flair) }
            }
            val chip = if (flair.isEmpty()) emptyMap() else mapOf("flair" to androidx.compose.foundation.text.InlineTextContent(
                androidx.compose.ui.text.Placeholder(wide, 20.sp, androidx.compose.ui.text.PlaceholderVerticalAlign.TextCenter)) {
                Box(Modifier.fillMaxSize().clip(CircleShape).then(if (onFlair != null) Modifier.clickable { onFlair(p.flair.trim()) } else Modifier)
                    .background(flairColor(p.marks) ?: Color.Transparent).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape), contentAlignment = Alignment.Center) {
                    FlairRow(flair, Modifier.padding(horizontal = 9.dp), flairColor(p.marks))
                }
            })
            if (line.isNotEmpty()) Text(line, Modifier.fillMaxWidth().then(if (whole) Modifier else Modifier.clickable { full = !full }).padding(start = 12.dp, end = 12.dp, bottom = 6.dp), fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold,
                maxLines = if (whole || full) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis, inlineContent = chip)
        }
        if (p.media.isEmpty()) caption()
        val pager = rememberPagerState { p.media.size }
        // the frame takes the shape of the first picture (very tall ones are limited), so there are no black bars
        var ratio by remember(p.id) { mutableStateOf(mediaRatios[p.id] ?: 1f) }
        // the pictures turn only on a clearly sideways swipe, so scrolling down the list does not move them
        val base = androidx.compose.ui.platform.LocalViewConfiguration.current
        val firm = remember(base) { object : androidx.compose.ui.platform.ViewConfiguration by base { override val touchSlop: Float get() = base.touchSlop * 6f } }
        // the first stretch of a touch decides: anything but a flat, sideways swipe belongs to the list
        var held by remember(p.id) { mutableStateOf(false) }
        if (p.media.isNotEmpty()) Box {
        val shot = @Composable { i: Int ->
            val m = p.media[i]
            Box(Modifier.fillMaxSize().clickable { if (covered) reveal() else onOpen(m.url) }, contentAlignment = Alignment.Center) {
                // system blur needs Android 12; older phones get a plain black cover
                if (!covered || android.os.Build.VERSION.SDK_INT >= 31) AsyncImage(m.url.substringBefore("#v="), null, Modifier.fillMaxSize().pinchLift(m.url.substringBefore("#v="), !covered).then(if (covered) Modifier.blur(60.dp) else Modifier), contentScale = ContentScale.Fit, onSuccess = { st ->
                    val d = st.result.drawable
                    if (i == 0 && d.intrinsicWidth > 0 && d.intrinsicHeight > 0) { ratio = (d.intrinsicWidth.toFloat() / d.intrinsicHeight).coerceIn(0.66f, 1.91f); mediaRatios[p.id] = ratio }
                })
                if (covered) Text(if (p.nsfw) "NSFW" else "Spoiler", Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 16.dp, vertical = 8.dp), color = Color.White, fontWeight = FontWeight.SemiBold)
                else if (m.video) Box(Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }
        }
        // one picture needs nothing to turn: a lighter card, a smoother list
        if (p.media.size == 1) Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(Color.Black)) { shot(0) }
        else androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalViewConfiguration provides firm) { HorizontalPager(pager, Modifier.fillMaxWidth().aspectRatio(ratio).background(Color.Black).pointerInput(p.id) {
            awaitPointerEventScope { while (true) {
                val down = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                held = false
                while (true) {
                    val c = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    val d = c.position - down.position; val x = kotlin.math.abs(d.x); val y = kotlin.math.abs(d.y)
                    // the list moves under the finger, so what went down once stays down
                    if (y > base.touchSlop && x < y * 3f && !pager.isScrollInProgress) held = true
                }
            } }
        }, userScrollEnabled = !held) { i -> shot(i) } }
        if (p.media.size > 1) Text("${pager.currentPage + 1}/${p.media.size}", Modifier.align(Alignment.TopEnd).padding(10.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 10.dp, vertical = 3.dp), color = Color.White, fontSize = 12.sp)
        }
        Row(Modifier.padding(horizontal = 12.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            // below zero: the person hides how many there are, only some of the people are told
            var likers by remember(p.id) { mutableStateOf(false) }
            if (p.net == Network.INSTAGRAM && p.likes != 0L) Box(Modifier.weight(1f)) { Text(if (p.likes < 0) L("Liked by…") else "%,d ".format(p.likes) + L("likes"), Modifier.clip(CircleShape).clickable { likers = true }.padding(vertical = 8.dp, horizontal = 2.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) } else Box(Modifier.weight(1f))
            if (likers) igAcc()?.let { acc -> FollowSheet(acc, p.id, "likers") { likers = false } }
            val m = p.media.getOrNull(pager.currentPage)
            if (p.net == Network.INSTAGRAM) {
                val liked = igLiked[p.id] == true
                IconButton({
                    val acc = igAcc() ?: return@IconButton
                    igLiked[p.id] = !liked
                    if (!liked) SeenPosts.done(p.id)
                    likes.launch {
                        withContext(Dispatchers.IO) { runCatching { Native.igLike(acc, p.id, !liked) } }
                            .onFailure { igLiked[p.id] = liked; Toast.makeText(app.booper.engine.Engine.appContext(), it.message, Toast.LENGTH_SHORT).show() }
                    }
                }) { Icon(if (liked) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, L("Like"), Modifier.size(22.dp), tint = if (liked) Color(0xFFFF3B5C) else Color.White) }
                IconButton({ talking = true }) { Icon(Icons.Outlined.ModeComment, L("Comments"), Modifier.size(22.dp)) }
            }
            if (p.net == Network.REDDIT) IconButton({ comments = true }) { Icon(Icons.Outlined.ModeComment, L("Comments"), Modifier.size(22.dp)) }
            if (p.net == Network.INSTAGRAM || p.net == Network.REDDIT) {
                // Reddit's and Lemmy's posts are also kept on the phone; Reddit's go into the account as well
                val local = p.net == Network.REDDIT && p.link.isNotBlank(); val site = p.net == Network.INSTAGRAM || (p.lemmy == 0L && p.id.startsWith("t3_"))
                val kept = (site && savedMarks[p.id] == true) || (local && Shelf.saved(p.link))
                if (local || site) IconButton({
                    if (local) { if (kept) Shelf.unsave(p.link) else Shelf.save(Shelf.Take(if (p.lemmy != 0L) "lm" else "rd", p, null)) }
                    Toast.makeText(app.booper.engine.Engine.appContext(), if (kept) L("Removed from saved") else L("Saved"), Toast.LENGTH_SHORT).show()
                    if (site) { savedMarks[p.id] = !kept
                        likes.launch { if (!runCatching { savePost(p, !kept) }.getOrDefault(false)) { savedMarks[p.id] = kept && !local; Toast.makeText(app.booper.engine.Engine.appContext(), if (local && !kept) L("Saved on this phone only") else L("Could not save"), Toast.LENGTH_SHORT).show() } } }
                }) { Icon(if (kept) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, L("Bookmarks"), Modifier.size(22.dp)) }
            }
            if (m != null || p.link.isNotBlank()) IconButton({ sharing = GalleryItem(m?.url.orEmpty(), m?.video == true, link = p.link) }) { Icon(Icons.Outlined.Share, L("Share"), Modifier.size(22.dp)) }
        }
        if (p.media.isNotEmpty()) caption()
        if (!talk && p.flair.isNotBlank()) Text(p.flair, Modifier.padding(start = 12.dp, top = 6.dp).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp), fontSize = 12.sp, maxLines = 1)
    }
}

/** Asks before something of the own is taken down for good. */
@Composable
internal fun DeleteAsk(title: String, close: () -> Unit, yes: () -> Unit) = androidx.compose.material3.AlertDialog(close, containerColor = Color.Black, title = { Text(title) },
    text = { Text(L("This cannot be undone.")) },
    confirmButton = { androidx.compose.material3.TextButton(yes) { Text(L("Delete"), color = Color(0xFFFF453A)) } }, dismissButton = { androidx.compose.material3.TextButton(close) { Text(L("Cancel")) } })

/** A post that was deleted disappears from every list at once. */
private fun cacheGone(id: String) = FeedCache.gone(id)

/** Hearts on Instagram posts, by post id. */
internal val igLiked = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()

private fun pinPost(who: String) {
    togglePinnedPerson(who)
    Toast.makeText(app.booper.engine.Engine.appContext(), if (isPinnedPerson(who)) L("Pinned") else L("Unpinned"), Toast.LENGTH_SHORT).show()
}

/** The comments of an Instagram post, and a field to write one. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun IgCommentSheet(post: String, close: () -> Unit) {
    val acc = igAcc() ?: return
    var list by remember(post) { mutableStateOf<List<Pair<String, String>>?>(null) }
    var err by remember(post) { mutableStateOf("") }
    var typed by remember(post) { mutableStateOf("") }
    var round by remember(post) { mutableStateOf(0) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(post, round) {
        withContext(Dispatchers.IO) { runCatching { val a = org.json.JSONArray(Native.igComments(acc, post)); (0 until a.length()).map { a.getJSONObject(it).let { o -> o.optString("user") to o.optString("text") } } } }
            .onSuccess { list = it }.onFailure { err = it.message ?: "Instagram"; if (list == null) list = emptyList() }
    }
    Amoled {
    androidx.compose.material3.ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val most = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.62f).dp
        val l = list
        if (l == null) Text("…", Modifier.fillMaxWidth().padding(30.dp))
        else if (l.isEmpty()) Text(err.ifBlank { L("No comments") }, Modifier.fillMaxWidth().padding(30.dp))
        else androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = most)) {
            items(l.size) { i ->
                val (user, text) = l[i]
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Text(user, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = nameColor(user))
                    Text(text, Modifier.padding(top = 2.dp), fontSize = 14.sp)
                }
            }
        }
        fun send() {
            val t = typed.trim(); if (t.isEmpty()) return
            typed = ""
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { Native.igComment(acc, post, t) } }
                    .onSuccess { round++ }.onFailure { typed = t; Toast.makeText(app.booper.engine.Engine.appContext(), it.message, Toast.LENGTH_SHORT).show() }
            }
        }
        Row(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.OutlinedTextField(typed, { typed = it }, Modifier.weight(1f), maxLines = 4, shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp), placeholder = { Text(L("Add a comment")) })
            IconButton({ send() }, enabled = typed.isNotBlank()) { Icon(Icons.AutoMirrored.Outlined.Send, L("Send")) }
        }
    }
    }
}

/** Height of each post's picture as seen once, so a post keeps its size when scrolled back to. */
private val mediaRatios = java.util.concurrent.ConcurrentHashMap<String, Float>()

internal class RComment(val depth: Int, val author: String, val body: String, val op: Boolean, val mod: Boolean, val pics: List<TextPic> = emptyList())

private fun readComments(list: org.json.JSONArray, depth: Int, out: MutableList<RComment>) {
    for (i in 0 until list.length()) {
        val o = list.getJSONObject(i)
        if (o.optString("kind") != "t1") continue
        val d = o.getJSONObject("data")
        val (body, pics) = textPics(d.optString("body"), d.optJSONObject("media_metadata"))
        out.add(RComment(depth, d.optString("author"), body, d.optBoolean("is_submitter"), d.optString("distinguished") == "moderator", pics))
        d.optJSONObject("replies")?.optJSONObject("data")?.optJSONArray("children")?.let { readComments(it, depth + 1, out) }
    }
}

/** What is written under a post of Reddit, or of Lemmy where it has a number there. */
internal suspend fun redditTalk(link: String, lemmy: Long): List<RComment> {
    if (lemmy != 0L) return Lemmy.comments(lemmy)
    val path = link.substringAfter("reddit.com/").trimEnd('/') + ".json?raw_json=1&limit=150&depth=6"
    val children = org.json.JSONArray(redditGet(path)).getJSONObject(1).getJSONObject("data").getJSONArray("children")
    return ArrayList<RComment>().also { readComments(children, 0, it) }
}

/** Comments of a post, read only. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun RedditComments(link: String, lemmy: Long = 0, close: () -> Unit) {
    var list by remember(link) { mutableStateOf<List<RComment>?>(null) }
    var err by remember(link) { mutableStateOf("") }
    // folded comments, by their place in the list
    val folded = remember(link) { androidx.compose.runtime.mutableStateListOf<Int>() }
    LaunchedEffect(link) {
        // what was kept is there at once, and stays when nothing newer can be had
        val kept = Shelf.comments(link); if (kept != null) list = kept
        runCatching { redditTalk(link, lemmy) }.onSuccess { list = it }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; if (kept == null) { err = it.message ?: "Reddit"; list = emptyList() } }
    }
    Amoled {
    androidx.compose.material3.ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val l = list
        if (l == null) Text("…", Modifier.fillMaxWidth().padding(30.dp))
        else if (l.isEmpty()) Text(err.ifBlank { L("No comments") }, Modifier.fillMaxWidth().padding(30.dp))
        // the top of the screen stays free above the comments
        else androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.78f).dp)) {
            // what is under a folded comment is left out
            val shown = ArrayList<Int>()
            var under = Int.MAX_VALUE
            l.forEachIndexed { i, c -> if (c.depth <= under) { shown.add(i); under = if (i in folded) c.depth else Int.MAX_VALUE } }
            items(shown.size, key = { shown[it] }) { at ->
                val i = shown[at]
                val c = l[i]
                val closed = i in folded
                Column(Modifier.fillMaxWidth().clickable { if (closed) folded.remove(i) else folded.add(i) }.padding(start = (14 + minOf(c.depth, 5) * 14).dp, end = 14.dp, top = 6.dp, bottom = 6.dp)) {
                    // every person has a colour of their own
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val col = nameColor(c.author)
                        Box(Modifier.size(20.dp).clip(CircleShape).background(col), contentAlignment = Alignment.Center) { Text(c.author.take(1).uppercase(), color = Color.White, fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold) }
                        Text(c.author, Modifier.padding(start = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = col)
                        if (c.op || c.mod) Text(if (c.mod) "MOD" else "OP", Modifier.padding(start = 6.dp).border(1.dp, col, CircleShape).padding(horizontal = 6.dp), fontSize = 10.sp, lineHeight = 14.sp, color = col)
                        if (closed) {
                            var n = 0
                            while (i + n + 1 < l.size && l[i + n + 1].depth > c.depth) n++
                            Text("+" + (n + 1), Modifier.padding(start = 8.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (!closed && c.body.isNotBlank()) Text(redditText(c.body, MaterialTheme.colorScheme.primary), Modifier.padding(top = 2.dp), fontSize = 14.sp)
                    if (!closed && c.pics.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        c.pics.forEach { x ->
                            if (x.small) AsyncImage(x.url, null, Modifier.size(56.dp), contentScale = ContentScale.Fit)
                            else AsyncImage(x.url, null, Modifier.height(200.dp).then(if (x.ratio > 0) Modifier.aspectRatio(x.ratio.coerceIn(0.4f, 1.5f), matchHeightConstraintsFirst = true) else Modifier.fillMaxWidth())
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).clickable { close(); Nav.push(Screen.Gallery(listOf(GalleryItem(x.url, false, link = link)), 0)) }, contentScale = ContentScale.Fit, alignment = Alignment.CenterStart)
                        }
                    }
                }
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

/** Reddit as the site shows it to the signed-in account. */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
private fun RedditPage(signIn: Boolean, done: () -> Unit) = androidx.compose.ui.window.Dialog(done, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        androidx.compose.material3.TextButton(done) { Text(L("Done")) }
        androidx.compose.ui.viewinterop.AndroidView(factory = { c -> android.webkit.WebView(c).also { w ->
            redditAcc()?.let { app.booper.engine.Engine.useProfile(w, it) }
            w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true
            // Reddit and Google turn away a page that says it is inside an app
            w.settings.userAgentString = app.booper.engine.Engine.MOBILE_UA; redditJar().setAcceptThirdPartyCookies(w, true)
            w.holdLinks()
            w.webViewClient = object : android.webkit.WebViewClient() { override fun onReceivedError(v: android.webkit.WebView, r: android.webkit.WebResourceRequest, e: android.webkit.WebResourceError) = v.trouble(r, e)
                override fun shouldOverrideUrlLoading(v: android.webkit.WebView, r: android.webkit.WebResourceRequest) = !r.url.toString().startsWith("http") }
            w.loadUrl(if (signIn) "https://www.reddit.com/login/" else "https://www.reddit.com/")
        } }, onRelease = { redditJar().flush(); it.destroy() }, modifier = Modifier.fillMaxSize())
    }
}

/** Reddit's own sign-in page; the redirect back carries the code that is traded for a long-lived token. */
@Composable
private fun RedditLogin(done: (Boolean) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val redirect = rp("redditRedirect")
    val state = remember { java.util.UUID.randomUUID().toString() }
    val url = "https://www.reddit.com/api/v1/authorize.compact?client_id=${enc(rp("redditId"))}&response_type=code&state=$state" +
        "&redirect_uri=${enc(redirect)}&duration=permanent&scope=${enc("identity read history mysubreddits subscribe")}"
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
                        r.onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_LONG).show() }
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
