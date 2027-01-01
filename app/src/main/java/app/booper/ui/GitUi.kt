package app.booper.ui

import androidx.compose.material3.TextButton
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.R
import app.booper.engine.Engine
import app.booper.engine.GitError
import app.booper.engine.GitHub
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val Dim = Color(0xFF9A9A9E)
private val Line = Color(0xFF262629)
private val Green = Color(0xFF3FB950)
private val Red = Color(0xFFF85149)
private val Yellow = Color(0xFFD29922)
private val Purple = Color(0xFFA371F7)
private val Blue = Color(0xFF7FB2FF)

private fun list(a: JSONArray?): List<JSONObject> = (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }
/** A missing text is null in the answers, which must not become the word "null". */
private fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k)
private fun ago(iso: String): String = runCatching { java.time.Instant.parse(iso).toEpochMilli() }.getOrNull()?.let { stamp(it) }.orEmpty()
private fun count(n: Int) = if (n >= 1000) String.format(java.util.Locale.US, "%.1fk", n / 1000.0) else "$n"
private fun toast(t: String?) = Toast.makeText(Engine.appContext(), t ?: "Error", Toast.LENGTH_LONG).show()
private fun CoroutineScope.act(done: () -> Unit = {}, f: suspend () -> Unit) = launch { try { f(); done() } catch (e: CancellationException) { throw e } catch (e: Exception) { toast(e.message) } }

/** One answer of GitHub: what is known shows at once, the new one follows, and again every [every] seconds while the app is on the screen. */
private class GitData(val path: String) { var text by mutableStateOf(GitHub.known(path)); var err by mutableStateOf(""); var code = 0
    val obj by derivedStateOf { text?.let { runCatching { JSONObject(it) }.getOrNull() } }
    val arr by derivedStateOf { text?.let { runCatching { JSONArray(it) }.getOrNull() } } }
@Composable
private fun gitData(path: String, tick: Int = 0, every: (GitData) -> Int = { 0 }): GitData {
    val d = remember(path) { GitData(path) }
    LaunchedEffect(d, tick) {
        while (d.path.isNotEmpty()) {
            Engine.front.first { it > 0 }
            try { d.text = GitHub.get(d.path); d.err = "" } catch (e: CancellationException) { throw e } catch (e: Exception) { d.err = e.message ?: "Error"; d.code = (e as? GitError)?.code ?: 0 }
            val s = every(d); if (s <= 0) break
            delay(s * 1000L)
        }
    }
    return d
}

@Composable private fun Wheel() = Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { WaitRing(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp) }
@Composable private fun Note(t: String, red: Boolean = false) = Text(t, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp), color = if (red) Red else Dim, fontSize = 14.sp)
private fun LazyListScope.status(d: GitData, empty: Boolean) = item { if (d.err.isNotBlank()) Note(d.err, true) else if (d.text == null) Wheel() else if (empty) Note(L("Nothing here")) }

@Composable
private fun Entry(icon: @Composable () -> Unit, title: String, sub: String, bold: Boolean = false, end: @Composable () -> Unit = {}, click: (() -> Unit)?) =
    Row(Modifier.fillMaxWidth().clickable(enabled = click != null) { click?.invoke() }.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { icon() }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
            if (sub.isNotBlank()) Text(sub, color = Dim, fontSize = 13.sp)
        }
        end()
    }
@Composable private fun Face(url: String, size: Int = 36) = coil.compose.AsyncImage(url, null, Modifier.size(size.dp).clip(CircleShape).background(Color(0xFF1A1A1A)))
@Composable private fun Mark(i: ImageVector, c: Color = Dim) = Icon(i, null, Modifier.size(22.dp), tint = c)

@Composable
private fun Page(title: String, sub: String = "", actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = Amoled {
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                if (sub.isNotBlank()) Text(sub, fontSize = 13.sp, color = Dim)
            }
            actions()
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalLink provides gitLink) { content() }
    }
}
/** A link of a text on these pages: to GitHub's own pages inside Booper, anywhere else in the browser. */
internal val gitLink: (String) -> Unit = { u -> if (!gitOpen(u)) runCatching { Engine.appContext().startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
@Composable private fun Chips(all: List<Pair<String, String>>, on: String, pick: (String) -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { all.forEach { (k, n) -> Pill(n, on == k) { pick(k) } } }

private fun issueIcon(o: JSONObject): Pair<ImageVector, Color> {
    val pr = o.optJSONObject("pull_request"); val open = o.str("state") == "open"
    return when {
        pr != null && (pr.str("merged_at").isNotBlank() || o.str("merged_at").isNotBlank()) -> Icons.AutoMirrored.Outlined.CallMerge to Purple
        pr != null -> Icons.AutoMirrored.Outlined.CallMerge to if (!open) Red else if (o.optBoolean("draft")) Dim else Green
        else -> (if (open) Icons.Outlined.Adjust else Icons.Outlined.CheckCircle) to if (open) Green else Purple
    }
}
@Composable
private fun IssueRow(o: JSONObject, repo: String, showRepo: Boolean) {
    val (i, c) = issueIcon(o); val n = o.optInt("number")
    Entry({ Mark(i, c) }, o.str("title"), (if (showRepo) "$repo " else "") + "#$n · " + o.optJSONObject("user")?.str("login").orEmpty() + " · " + ago(o.str("updated_at")), end = {
        if (o.optInt("comments") > 0) Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.AutoMirrored.Outlined.Chat, null, Modifier.size(15.dp), tint = Dim); Text(" ${o.optInt("comments")}", color = Dim, fontSize = 13.sp) }
    }) { Nav.push(Screen.GitTalk(repo, n)) }
}

/** The GitHub page of Social. */
@Composable
internal fun GitPane(modifier: Modifier) {
    var tab by rememberSaveable { mutableStateOf("home") }
    var typed by rememberSaveable { mutableStateOf("") }
    var find by rememberSaveable { mutableStateOf("") }
    var people by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val me = GitHub.me ?: return
    val scope = rememberCoroutineScope()
    var asking by rememberSaveable { mutableStateOf(false) }
    BackHandler(asking || find.isNotBlank()) { find = ""; typed = ""; asking = false }
    Column(modifier.fillMaxWidth()) {
        if (asking || find.isNotBlank()) {
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { if (find.isBlank()) runCatching { focus.requestFocus() } }
            OutlinedTextField(typed, { typed = it; if (it.isBlank()) find = "" }, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp).focusRequester(focus), singleLine = true, shape = CircleShape, placeholder = { Text(L("Search GitHub")) },
                leadingIcon = { Icon(Icons.Outlined.Search, null) }, trailingIcon = { IconButton({ typed = ""; find = ""; asking = false }) { Icon(Icons.Outlined.Close, L("Close")) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { find = typed.trim() }))
        } else Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Chips(listOf("home" to L("Overview"), "repos" to L("Repositories"), "bell" to L("Notifications"), "mine" to L("Issues & pull requests"), "star" to L("Starred")), tab) { tab = it } }
            IconButton({ asking = true }, Modifier.size(42.dp)) { Icon(Icons.Outlined.Search, L("Search GitHub")) }
            Box(Modifier.clip(CircleShape).clickable { people = true }) { Face(me.pic, 32) }
        }
        key(me.user) {
            when {
                find.isNotBlank() -> RepoList("search/repositories?per_page=40&q=" + GitHub.ref(find), tick)
                tab == "home" -> Overview(tick) { tab = it }
                tab == "repos" -> RepoList("user/repos?sort=pushed&per_page=100", tick)
                tab == "star" -> RepoList("user/starred?per_page=100", tick)
                tab == "mine" -> {
                    val d = gitData("issues?filter=all&state=open&sort=updated&per_page=100", tick); val l = remember(d.arr) { list(d.arr) }
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(l, key = { it.optLong("id") }) { IssueRow(it, it.optJSONObject("repository")?.str("full_name").orEmpty(), true) }
                        status(d, l.isEmpty())
                    }
                }
                else -> {
                    val d = gitData("notifications?all=true&per_page=50", tick) { 60 }; val l = remember(d.arr) { list(d.arr) }
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(l, key = { it.str("id") }) { o -> NoteRow(o) { tick++ } }
                        status(d, l.isEmpty())
                    }
                }
            }
        }
    }
    if (people) GitAccounts { people = false }
}

@Composable
private fun RepoRow(o: JSONObject) = Entry({ Face(o.optJSONObject("owner")?.str("avatar_url").orEmpty()) }, o.str("full_name"),
    listOf(o.str("description"), listOf(o.str("language"), ago(o.str("pushed_at"))).filter { it.isNotBlank() }.joinToString(" · ")).filter { it.isNotBlank() }.joinToString("\n"), end = {
        if (o.optBoolean("private")) Icon(Icons.Outlined.Lock, null, Modifier.padding(end = 8.dp).size(15.dp), tint = Dim)
        if (o.optInt("stargazers_count") > 0) { Icon(Icons.Outlined.StarBorder, null, Modifier.size(15.dp), tint = Dim); Text(" " + count(o.optInt("stargazers_count")), color = Dim, fontSize = 13.sp) }
    }) { GitPlace.forget(o.str("full_name")); Nav.push(Screen.GitRepo(o.str("full_name"))) }

@Composable
private fun NoteRow(o: JSONObject, seen: () -> Unit) {
    val scope = rememberCoroutineScope()
    val s = o.optJSONObject("subject") ?: JSONObject(); val repo = o.optJSONObject("repository")?.str("full_name").orEmpty(); val kind = s.str("type")
    Entry({ Mark(when (kind) { "Issue" -> Icons.Outlined.Adjust; "PullRequest" -> Icons.AutoMirrored.Outlined.CallMerge; "Release" -> Icons.Outlined.NewReleases; "CheckSuite" -> Icons.Outlined.Build; else -> Icons.Outlined.Notifications }, if (o.optBoolean("unread")) Color.White else Dim) },
        s.str("title"), repo + " · " + ago(o.str("updated_at")), o.optBoolean("unread")) {
        if (o.optBoolean("unread")) scope.act(seen) { GitHub.send("PATCH", "notifications/threads/" + o.str("id")) }
        val n = s.str("url").substringAfterLast('/').toIntOrNull()
        Nav.push(if ((kind == "Issue" || kind == "PullRequest") && n != null) Screen.GitTalk(repo, n) else Screen.GitRepo(repo, when (kind) { "CheckSuite" -> "builds"; "Release" -> "releases"; else -> "code" }))
    }
}

/** What is being built right now in any repository, and under it each list folded away, seven of it when opened. */
@Composable
private fun Overview(tick: Int, all: (String) -> Unit) {
    // GitHub has no one address for this: the repositories pushed to last are asked one by one
    val recent = gitData("user/repos?sort=pushed&per_page=12", tick)
    val names = remember(recent.text) { list(recent.arr).map { it.str("full_name") } }
    fun at(repo: String) = "repos/$repo/actions/runs?per_page=10"
    fun busy(repo: String, t: String) = runCatching { list(JSONObject(t).optJSONArray("workflow_runs")).filter { it.str("status") != "completed" }.map { repo to it } }.getOrDefault(emptyList())
    // what was known the last time stands there at once
    val before = remember { names.mapNotNull { n -> GitHub.known(at(n))?.let { n to it } } }
    val running = remember { mutableStateListOf<Pair<String, JSONObject>>().apply { addAll(before.flatMap { (n, t) -> busy(n, t) }) } }
    var looked by remember { mutableStateOf(before.isNotEmpty()) }
    LaunchedEffect(names, tick) {
        while (names.isNotEmpty()) {
            Engine.front.first { it > 0 }
            // all at the same time; one that did not change costs nothing of the limit
            val found = kotlinx.coroutines.coroutineScope { names.map { n -> async { try { busy(n, GitHub.get(at(n))) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() } } }.map { it.await() }.flatten() }
            running.clear(); running.addAll(found); looked = true
            delay(if (found.isEmpty()) 60_000L else 20_000L)
        }
    }
    var open by rememberSaveable { mutableStateOf("") }
    val d = gitData(when (open) { "repos" -> "user/repos?sort=pushed&per_page=100"; "bell" -> "notifications?all=true&per_page=50"; "mine" -> "issues?filter=all&state=open&sort=updated&per_page=100"; "star" -> "user/starred?per_page=100"; else -> "" }, tick)
    val l = remember(d.text) { list(d.arr) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { Text(L("Running now"), Modifier.padding(start = 18.dp, top = 8.dp, bottom = 4.dp), color = Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        if (running.isEmpty()) item { if (!looked && recent.err.isBlank()) Wheel() else Note(recent.err.ifBlank { L("Nothing is being built") }, recent.err.isNotBlank()) }
        items(running, key = { "run" + it.second.optLong("id") }) { (repo, r) ->
            Entry({ RunIcon(r) }, r.str("display_title"), "$repo · ${r.str("name")} #${r.optInt("run_number")} · ${ago(r.str("created_at"))}") { Nav.push(Screen.GitRun(repo, r.optLong("id"))) }
        }
        listOf("repos" to L("Repositories"), "bell" to L("Notifications"), "mine" to L("Issues & pull requests"), "star" to L("Starred")).forEach { (k, name) ->
            item(key = "head$k") { Row(Modifier.fillMaxWidth().clickable { open = if (open == k) "" else k }.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Icon(if (open == k) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = Dim)
            } }
            if (open == k) {
                items(l.take(7), key = { k + it.str("id") }) { o -> when (k) {
                    "bell" -> NoteRow(o) { }
                    "mine" -> IssueRow(o, o.optJSONObject("repository")?.str("full_name").orEmpty(), true)
                    else -> RepoRow(o)
                } }
                status(d, l.isEmpty())
                if (l.size > 7) item(key = "all$k") { TextButton({ all(k) }, Modifier.padding(start = 8.dp)) { Text(L("Show all"), color = Color.White) } }
            }
        }
    }
}

@Composable
private fun RepoList(path: String, tick: Int) {
    val d = gitData(path, tick)
    val l = remember(d.text) { list(d.arr ?: d.obj?.optJSONArray("items")).distinctBy { it.str("full_name") } }
    // a hundred at a time; more come when the end is near
    val more = remember(path) { mutableStateListOf<JSONObject>() }
    var page by remember(path) { mutableIntStateOf(1) }
    var end by remember(path) { mutableStateOf(false) }
    val state = rememberLazyListState()
    LaunchedEffect(path, l.size) {
        if (l.size < 100) return@LaunchedEffect
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) > state.layoutInfo.totalItemsCount - 30 }.collect { near ->
            if (near && !end) runCatching { list(JSONArray(GitHub.get("$path&page=${page + 1}"))) }.onSuccess { n -> page++; if (n.size < 100) end = true; val have = (l + more).mapTo(HashSet()) { it.str("full_name") }; more.addAll(n.filter { have.add(it.str("full_name")) }) }.onFailure { if (it is CancellationException) throw it }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state) {
        items(l + more, key = { it.str("full_name") }) { RepoRow(it) }
        status(d, l.isEmpty())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GitAccounts(close: () -> Unit) {
    var add by remember { mutableStateOf(!GitHub.on) }
    if (add) { GitSignIn { if (GitHub.on) add = false; close() }; return }
    ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            GitHub.accounts.forEach { a ->
                Entry({ Face(a.pic) }, a.user, "", end = {
                    if (a === GitHub.me) Icon(Icons.Outlined.Check, null)
                    IconButton({ GitHub.remove(a.user); if (!GitHub.on) close() }) { Icon(Icons.AutoMirrored.Outlined.Logout, L("Sign out"), tint = Dim) }
                }) { GitHub.use(a.user); close() }
            }
            Entry({ Mark(Icons.Outlined.Add, Color.White) }, L("Add another account"), "") { add = true }
            var tell by remember { mutableStateOf(app.booper.engine.GitWatch.notify) }
            Entry({ Mark(Icons.Outlined.Notifications, Color.White) }, L("Notifications"), L("Releases, issues and builds of what you watch; GitHub's mail then stays quiet"), end = {
                androidx.compose.material3.Switch(tell, { tell = it; app.booper.engine.GitWatch.notify = it })
            }) { tell = !tell; app.booper.engine.GitWatch.notify = tell }
            if (tell) {
                val g = app.booper.engine.GitWatch
                val names = mapOf("mention" to L("Mentions of you"), "issue" to "Issues", "pr" to "Pull requests", "release" to L("Releases"), "build" to L("Builds"), "follow" to L("Followed runs"), "other" to L("Other"))
                g.kinds.forEach { k ->
                    val m = g.mode(k)
                    Entry({ Mark(if (m == g.OFF) Icons.Outlined.NotificationsOff else Icons.Outlined.Notifications, if (m == g.RING) Color.White else Dim) }, names[k].orEmpty(), "",
                        end = { Text(if (m == g.RING) L("Notify") else if (m == g.QUIET) L("Quiet") else L("Off"), color = Dim, fontSize = 14.sp) }) { g.setMode(k, (m + 2) % 3) }
                }
                g.followed.forEach { f ->
                    val p = f.split('|', limit = 3)
                    if (p.size == 3) Entry({ Mark(Icons.Outlined.Visibility, Color.White) }, p[2], p[0], end = { Text(L("Stop following"), color = Dim, fontSize = 13.sp) }) { g.follow(p[0], p[1].toLong(), p[2], false) }
                }
                val ctx = LocalContext.current
                Entry({ Mark(Icons.Outlined.Mail, Color.White) }, L("GitHub's e-mail settings"), L("Switch its mail off there; only GitHub can")) {
                    runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/settings/notifications"))) }
                }
            }
        }
    }
}

/** GitHub's own page makes the token: signing in and pressing its green button is all there is to do. */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GitSignIn(close: () -> Unit) = androidx.compose.ui.window.Dialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    WholeScreen()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<android.webkit.WebView?>(null) }
    var web by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    fun take(t: String) {
        if (busy) return
        busy = true; err = ""
        scope.launch {
            try { GitHub.signIn(t); runCatching { Engine.cookies("github").removeAllCookies(null) }; close() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { err = if ((e as? GitError)?.code == 401) L("GitHub does not know this token") else e.message ?: "Error"; web = false }
            busy = false
        }
    }
    LaunchedEffect(web) {
        while (web && !busy) {
            delay(1000)
            val u = android.net.Uri.parse(page?.url.orEmpty())
            // only where GitHub shows a new token
            if (u.host == "github.com" && u.path.orEmpty().startsWith("/settings/tokens")) page?.evaluateJavascript("(function(){var e=document.querySelector('#new-oauth-token');var t=(e?e.textContent||e.value:'')||'';var m=t.match(/gh[pousr]_[A-Za-z0-9_]{30,}/);return m?m[0]:''})()") { r -> r.trim('"').takeIf { it.startsWith("gh") }?.let { take(it) } }
        }
    }
    BackHandler { if (web && page?.canGoBack() == true) page?.goBack() else if (web) web = false else close() }
    Amoled { Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (web) web = false else close() }) { Icon(Icons.Outlined.Close, L("Close")) }
            Text(if (web) L("Sign in, then press \"Generate token\" at the bottom. Booper goes on by itself.") else "GitHub", Modifier.weight(1f), fontSize = if (web) 14.sp else 20.sp)
        }
        if (busy) Wheel()
        else if (web) AndroidView({ c -> android.webkit.WebView(c).also { w ->
            Engine.useProfile(w, "github"); page = w
            w.settings.apply { javaScriptEnabled = true; domStorageEnabled = true }
            w.webViewClient = android.webkit.WebViewClient(); w.webChromeClient = android.webkit.WebChromeClient()
            w.loadUrl(GitHub.NEW_TOKEN)
        } }, Modifier.fillMaxSize(), onRelease = { page = null; it.destroy() })
        else Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(R.drawable.ic_net_github), null, Modifier.size(54.dp), tint = Color.White)
            Text(L("Your repositories, issues as chats, builds, downloads and commits, in Social."), color = Dim, fontSize = 15.sp)
            Button({ web = true }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(Color.White, Color.Black)) { Text(L("Sign in with GitHub"), Modifier.padding(6.dp)) }
            Text(L("Or paste a token (repo, workflow, notifications, read:user)"), Modifier.padding(top = 14.dp), color = Dim, fontSize = 14.sp)
            OutlinedTextField(token, { token = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Token") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            if (err.isNotBlank()) Text(err, color = Red)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({ take(token) }, enabled = token.length > 20) { Text(L("Connect")) }
                TextButton({ runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(GitHub.NEW_TOKEN))) } }) { Text(L("Make one in the browser")) }
            }
        }
    } }
}

/** Where one is in a repository, kept while the app runs: a file that is closed again leads back to its folder. */
/** An address of a repository on GitHub, opened on Booper's own pages; false when it is none of them. */
internal fun gitOpen(url: String): Boolean {
    val u = android.net.Uri.parse(url); if (!GitHub.on || u.host?.removePrefix("www.") != "github.com") return false
    val p = u.pathSegments
    if (p.size < 2 || p[0] in listOf("about", "apps", "collections", "features", "login", "marketplace", "orgs", "settings", "sponsors", "topics")) return false
    val repo = p[0] + "/" + p[1].removeSuffix(".git"); val kind = p.getOrNull(2); val rest = p.getOrNull(3)
    Nav.push(when (kind) {
        null, "tree" -> Screen.GitRepo(repo)
        "releases" -> Screen.GitRepo(repo, "releases")
        "issues", "pull", "pulls" -> rest?.toIntOrNull()?.let { Screen.GitTalk(repo, it) } ?: Screen.GitRepo(repo, if (kind == "issues") "issues" else "pulls")
        "actions" -> (if (rest == "runs") p.getOrNull(4)?.toLongOrNull() else null)?.let { Screen.GitRun(repo, it) } ?: Screen.GitRepo(repo, "builds")
        "commits" -> Screen.GitRepo(repo, "commits")
        // two branches side by side: where a pull request is made. Of another's copy of the repository, or of single versions, GitHub's own page is shown
        "compare" -> {
            val two = p.drop(3).joinToString("/"); val base = if ("..." in two) two.substringBefore("...") else ""; val head = two.substringAfter("...")
            if (head.isBlank() || ".." in head || ':' in two) return false
            Screen.GitJoin(repo, base, head)
        }
        "commit" -> if (rest == null) return false else Screen.GitDiff(repo, "commits/$rest", rest.take(7))
        "blob" -> if (rest == null || p.size < 5) return false else Screen.GitFile(repo, p.drop(4).joinToString("/"), rest, false)
        else -> return false
    })
    return true
}

private class GitPlace {
    val tab = mutableStateOf(""); val branch = mutableStateOf(""); val at = mutableStateOf(""); val words = mutableStateOf(""); val all = mutableStateOf(false)
    val sort = mutableStateOf("name")
    val dates = HashMap<String, Map<String, String>>()
    val lists = HashMap<String, androidx.compose.foundation.lazy.LazyListState>()
    fun list(k: String) = lists.getOrPut(k) { androidx.compose.foundation.lazy.LazyListState() }
    companion object {
        private val places = HashMap<String, GitPlace>()
        fun of(repo: String) = places.getOrPut(repo.lowercase()) { GitPlace() }
        fun forget(repo: String) { places.remove(repo.lowercase()) }
    }
}

@Composable
internal fun GitRepoScreen(repo: String, start: String) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val place = remember(repo) { GitPlace.of(repo).also { if (it.tab.value.isEmpty()) it.tab.value = start } }
    var tab by place.tab
    var tick by remember { mutableIntStateOf(0) }
    val info = gitData("repos/$repo", tick)
    val o = info.obj
    var star by remember { mutableStateOf<Boolean?>(null) }
    var branch by place.branch
    var branches by remember { mutableStateOf(false) }
    val ref = branch.ifBlank { o?.str("default_branch").orEmpty() }
    val push = o?.optJSONObject("permissions")?.optBoolean("push") == true
    LaunchedEffect(repo) { runCatching { star = GitHub.yes("user/starred/$repo") } }
    Page(repo.substringAfter('/'), repo.substringBefore('/') + (if (o?.optBoolean("private") == true) " · " + L("Private") else ""), {
        TextButton({ val on = star != true; star = on; scope.launch { runCatching { GitHub.send(if (on) "PUT" else "DELETE", "user/starred/$repo") }.onFailure { star = !on; toast(it.message) }.onSuccess { tick++ } } }, enabled = star != null) {
            Icon(if (star == true) Icons.Outlined.Star else Icons.Outlined.StarBorder, L("Star"), tint = if (star == true) Color(0xFFFFC107) else Color.White); Text(" " + count(o?.optInt("stargazers_count") ?: 0), color = Color.White)
        }
        IconButton({ tick++ }) { Icon(Icons.Outlined.Refresh, L("Refresh")) }
        IconButton({ runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/$repo"))) } }) { Icon(Icons.Outlined.OpenInBrowser, L("Open in browser")) }
    }) {
        Chips(listOf("code" to L("Code"), "issues" to "Issues", "pulls" to "Pull requests", "builds" to L("Builds"), "releases" to L("Releases"), "commits" to "Commits"), tab) { tab = it }
        if (o == null) { if (info.err.isNotBlank()) Note(info.err, true) else Wheel(); return@Page }
        val pickRef: @Composable () -> Unit = { Row(Modifier.padding(start = 14.dp, bottom = 4.dp).clip(CircleShape).border(1.dp, Line, CircleShape).clickable { branches = true }.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AccountTree, null, Modifier.size(16.dp)); Text(ref, Modifier.padding(horizontal = 8.dp).widthIn(max = 260.dp), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Outlined.ExpandMore, null, Modifier.size(16.dp))
        } }
        key(tab) { when (tab) {
            "code" -> if (ref.isNotBlank()) Files(repo, place, ref, push, o.str("description"), tick, pickRef, { tab = "releases" }) { tick++ }
            "issues", "pulls" -> Issues(repo, tab == "pulls", tick)
            "builds" -> Builds(repo, o.str("default_branch"), push, tick)
            "releases" -> Releases(repo, tick)
            else -> {
                val d = gitData("repos/$repo/commits?per_page=60&sha=" + GitHub.ref(ref), tick); val l = remember(d.arr) { list(d.arr) }
                LazyColumn(Modifier.fillMaxSize()) {
                    item(key = "branch") { pickRef() }
                    items(l, key = { it.str("sha") }) { c ->
                        val m = c.optJSONObject("commit") ?: JSONObject(); val by = m.optJSONObject("author")
                        Entry({ Face(c.optJSONObject("author")?.str("avatar_url").orEmpty()) }, m.str("message").lineSequence().first(), by?.str("name").orEmpty() + " · " + ago(by?.str("date").orEmpty()) + " · " + c.str("sha").take(7)) { Nav.push(Screen.GitDiff(repo, "commits/" + c.str("sha"), m.str("message").lineSequence().first())) }
                    }
                    status(d, l.isEmpty())
                }
            }
        } }
    }
    if (branches) PickBranch(repo, ref, { branches = false }) { branch = it; place.at.value = ""; place.words.value = "" }
}

@Composable
private fun PickBranch(repo: String, now: String, close: () -> Unit, pick: (String) -> Unit) = AlertDialog(close, { TextButton(close) { Text(L("Close")) } }, containerColor = Color.Black, title = { Text(L("Branch")) }, text = {
    val d = gitData("repos/$repo/branches?per_page=100"); val l = remember(d.arr) { list(d.arr).map { it.str("name") } }
    LazyColumn {
        items(l) { b -> Row(Modifier.fillMaxWidth().clickable { pick(b); close() }.padding(vertical = 12.dp)) { Text(b, Modifier.weight(1f), fontWeight = if (b == now) FontWeight.Bold else FontWeight.Normal); if (b == now) Icon(Icons.Outlined.Check, null) } }
        status(d, l.isEmpty())
    }
})

/** The folders of a branch; the readme below the first one. */
@Composable
private fun Files(repo: String, place: GitPlace, ref: String, push: Boolean, about: String, tick: Int, pickRef: @Composable () -> Unit, releases: () -> Unit, changed: () -> Unit) {
    var at by place.at
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var up by remember { mutableStateOf<List<Pair<String, android.net.Uri>>?>(null) }
    var add by remember { mutableStateOf(false) }
    var fresh by remember { mutableStateOf(false) }
    var dirAsk by remember { mutableStateOf(false) }
    var words by place.words
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { l -> if (l.isNotEmpty()) up = l.map { fileName(ctx, it) to it } }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u -> if (u != null) scope.launch {
        val l = withContext(Dispatchers.IO) { runCatching { filesUnder(ctx, u) }.getOrDefault(emptyList()) }
        if (l.isEmpty()) toast(L("Nothing here")) else if (l.size > 500) toast(L("Too many files for one go")) else up = l
    } }
    BackHandler(at.isNotEmpty()) { at = at.substringBeforeLast('/', "") }
    BackHandler(words.isNotEmpty()) { words = "" }
    val d = gitData("repos/$repo/contents/" + GitHub.enc(at) + "?ref=" + GitHub.ref(ref), tick)
    var sort by place.sort
    var dates by remember(ref, at) { mutableStateOf(place.dates["$ref/$at"].orEmpty()) }
    LaunchedEffect(ref, at, d.text) {
        val paths = list(d.arr).map { it.str("path") }
        if (paths.isNotEmpty()) try { dates = GitHub.changed(repo, ref, paths).also { place.dates["$ref/$at"] = it } } catch (e: CancellationException) { throw e } catch (e: Exception) { }
    }
    val l = remember(d.arr, sort, dates) {
        val byName = list(d.arr).sortedWith(compareBy({ it.str("type") != "dir" }, { it.str("name").lowercase() }))
        // the newest and the biggest come first
        when (sort) {
            "date" -> byName.sortedByDescending { dates[it.str("path")].orEmpty() }
            "size" -> byName.sortedWith(compareBy<JSONObject> { it.str("type") != "dir" }.thenByDescending { it.optLong("size") })
            else -> byName
        }
    }
    val latest = gitData(if (at.isEmpty()) "repos/$repo/releases/latest" else "", tick).obj?.takeIf { it.str("tag_name").isNotEmpty() }
    val readme = l.firstOrNull { it.str("name").equals("readme.md", true) }
    // every path of the branch, asked for once something is searched
    var asked by remember(ref) { mutableStateOf(words.isNotEmpty()) }
    val tree = gitData(if (asked) "repos/$repo/git/trees/" + GitHub.ref(ref) + "?recursive=1" else "", tick)
    val paths = remember(tree.text) { list(tree.obj?.optJSONArray("tree")).map { it.str("path") to (it.str("type") == "tree") } }
    val hits = remember(paths, words) {
        val q = words.trim().trim('/').lowercase(); val w = q.split(' ').filter { it.isNotEmpty() }
        if (w.isEmpty()) emptyList() else paths.filter { (p, _) -> p.lowercase().let { x -> w.all { it in x } } }
            .sortedWith(compareBy({ (p, _) -> val x = p.lowercase(); val n = x.substringAfterLast('/'); if (x == q || n == q) 0 else if (x.startsWith(q)) 1 else if (n.startsWith(q)) 2 else if (q in n) 3 else 4 }, { it.first.length })).take(80)
    }
    val bar: @Composable () -> Unit = {
        Row(Modifier.padding(start = 14.dp, end = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(words, { words = it; if (it.isNotEmpty()) asked = true }, Modifier.weight(1f), placeholder = { Text(L("Search files and folders")) }, singleLine = true, shape = CircleShape,
                leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(20.dp)) }, trailingIcon = { if (words.isNotEmpty()) IconButton({ words = "" }) { Icon(Icons.Outlined.Close, L("Close"), Modifier.size(20.dp)) } })
            if (push) Box {
                IconButton({ add = true }) { Icon(Icons.Outlined.Add, L("Add")) }
                DropdownMenu(add, { add = false }, containerColor = Color(0xFF141416)) {
                    DropdownMenuItem({ Text(L("New file")) }, { add = false; fresh = true }, leadingIcon = { Icon(Icons.Outlined.NoteAdd, null) })
                    DropdownMenuItem({ Text(L("New folder")) }, { add = false; dirAsk = true }, leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, null) })
                    DropdownMenuItem({ Text(L("Upload files")) }, { add = false; runCatching { pick.launch("*/*") } }, leadingIcon = { Icon(Icons.Outlined.UploadFile, null) })
                    DropdownMenuItem({ Text(L("Upload a folder")) }, { add = false; runCatching { folder.launch(null) } }, leadingIcon = { Icon(Icons.Outlined.DriveFolderUpload, null) })
                }
            }
        }
    }
    fun openFile(p: String) = Nav.push(Screen.GitFile(repo, p, ref, push))
    // a long listing in front of a readme shows its beginning only
    val short = readme != null && l.size > 8 && !place.all.value
    val seen = if (short) l.take(7) else l
    key(at) { LazyColumn(Modifier.fillMaxSize(), place.list("$ref/$at")) {
        item(key = "branch") { pickRef() }
        item(key = "search") { bar() }
        if (words.isNotBlank()) {
        items(hits, key = { "h/" + it.first }) { (p, dir) ->
            Entry({ Mark(if (dir) Icons.Outlined.Folder else Icons.Outlined.Description, if (dir) Blue else Dim) }, p.substringAfterLast('/'), p.substringBeforeLast('/', "")) { if (dir) { at = p; words = "" } else openFile(p) }
        }
        if (tree.obj?.optBoolean("truncated") == true) item { Note(L("This repository is so big that GitHub lists only a part of it.")) }
        status(tree, hits.isEmpty())
        } else {
        if (at.isEmpty() && about.isNotBlank()) item { Text(about, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), fontSize = 15.sp, color = Color(0xFFD0D0D4)) }
        latest?.let { r -> item(key = "latest") { Entry({ Mark(Icons.Outlined.NewReleases, Green) }, L("Releases"), r.str("name").ifBlank { r.str("tag_name") } + " · " + ago(r.str("published_at")), click = releases) } }
        if (l.size > 1) item(key = "sort") { Chips(listOf("name" to L("Name"), "date" to L("Last change"), "size" to L("Size")), sort) { sort = it } }
        if (at.isNotEmpty()) item { Entry({ Mark(Icons.Outlined.ArrowUpward) }, "..", at) { at = at.substringBeforeLast('/', "") } }
        items(seen, key = { "f/" + it.str("path") }) { f ->
            val dir = f.str("type") == "dir"
            Entry({ Mark(if (dir) Icons.Outlined.Folder else Icons.Outlined.Description, if (dir) Blue else Dim) }, f.str("name"), if (dir) "" else bytes(f.optLong("size")), end = { Text(ago(dates[f.str("path")].orEmpty()), color = Dim, fontSize = 12.sp) }) { if (dir) at = f.str("path") else openFile(f.str("path")) }
        }
        if (readme != null && l.size > 8) item(key = "more") { Row(Modifier.fillMaxWidth().clickable { place.all.value = !place.all.value }.padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(if (short) L("Show all") + " (" + l.size + ")" else L("Show less"), color = Blue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold); Icon(if (short) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, null, Modifier.padding(start = 4.dp).size(18.dp), tint = Blue)
        } }
        // an empty repository answers that nothing was found
        if (d.code == 404 && at.isEmpty() && d.text == null) item { Note(L("Nothing here")) } else status(d, l.isEmpty())
        readme?.let { r -> item(key = "readme") { Column(Modifier.padding(10.dp).fillMaxWidth().border(1.dp, Line, RoundedCornerShape(12.dp))) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.MenuBook, null, Modifier.size(16.dp), tint = Dim); Text(r.str("name"), Modifier.padding(start = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            GitPage(repo, r.str("path"), ref, push, tick)
        } } }
        }
    } }
    if (dirAsk) { var name by remember { mutableStateOf("") }
        // Git knows folders only by the files in them
        Commit(L("New folder"), ref, "Add folder", { dirAsk = false }, { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(L("Name")) }) }) { msg ->
            val n = name.trim().trim('/'); if (n.isEmpty()) error(L("Name"))
            GitHub.commit(repo, (if (at.isEmpty()) "" else "$at/") + n + "/.gitkeep", ByteArray(0), msg, ref, "")
            dirAsk = false; toast(L("Pushed")); changed()
        } }
    if (fresh) { var name by remember { mutableStateOf("") }
        AlertDialog({ fresh = false }, { TextButton({ fresh = false; Nav.push(Screen.GitFile(repo, (if (at.isEmpty()) "" else "$at/") + name.trim().trim('/'), ref, true, true)) }, enabled = name.isNotBlank()) { Text(L("Next")) } }, containerColor = Color.Black, title = { Text(L("New file")) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(L("Name")) }) }) }
    up?.let { files ->
        var name by remember(files) { mutableStateOf(files.first().first) }
        var done by remember(files) { mutableIntStateOf(0) }
        val one = files.size == 1
        Commit(L("Upload from phone"), ref, "Add " + if (one) name else files.first().first.substringBefore('/', "").ifBlank { "${files.size} files" }, { up = null }, {
            if (one) OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(L("Name")) })
            else Text(if (done > 0) "$done / ${files.size}" else files.take(6).joinToString("\n") { it.first } + if (files.size > 6) "\n+${files.size - 6}" else "", color = Dim, fontSize = 13.sp)
        }) { msg ->
            val dir = if (at.isEmpty()) "" else "$at/"; var sum = 0L
            val all = withContext(Dispatchers.IO) { files.map { (n, u) ->
                val b = ctx.contentResolver.openInputStream(u)!!.use { it.readBytes() }; sum += b.size
                if (b.size > 40_000_000 || sum > 120_000_000) error(L("This file is too big"))
                dir + (if (one) name.trim().trim('/') else n) to b
            } }
            if (one) GitHub.commit(repo, all[0].first, all[0].second, msg, ref, l.firstOrNull { it.str("path") == all[0].first }?.str("sha").orEmpty())
            else GitHub.commitAll(repo, all, msg, ref) { n -> scope.launch { done = n } }
            up = null; toast(L("Pushed")); changed()
        }
    }
}

private fun fileName(ctx: android.content.Context, u: android.net.Uri): String = runCatching { ctx.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull()?.replace('/', '_') ?: "file"
/** Everything in a folder of the phone, by its path from that folder on. */
private fun filesUnder(ctx: android.content.Context, root: android.net.Uri): List<Pair<String, android.net.Uri>> {
    val out = ArrayList<Pair<String, android.net.Uri>>()
    val kinds = arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME, android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE)
    fun walk(id: String, path: String, deep: Int) {
        if (deep > 20 || out.size > 500) return
        ctx.contentResolver.query(android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(root, id), kinds, null, null, null)?.use { c -> while (c.moveToNext()) {
            val name = c.getString(1)?.replace('/', '_') ?: continue
            if (c.getString(2) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) { if (name != ".git") walk(c.getString(0), "$path$name/", deep + 1) }
            else out += path + name to android.provider.DocumentsContract.buildDocumentUriUsingTree(root, c.getString(0))
        } }
    }
    val top = android.provider.DocumentsContract.getTreeDocumentId(root)
    val name = ctx.contentResolver.query(android.provider.DocumentsContract.buildDocumentUriUsingTree(root, top), arrayOf(kinds[1]), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "folder"
    walk(top, name.replace('/', '_') + "/", 0)
    return out
}

/** A readme drawn by GitHub itself, on black. Scripts stay off; pictures of the repository are fetched with the account's own right to see them. */
@Composable
private fun GitPage(repo: String, path: String, ref: String, push: Boolean, tick: Int, modifier: Modifier = Modifier) {
    val url = "repos/$repo/contents/" + GitHub.enc(path) + "?ref=" + GitHub.ref(ref)
    var html by remember(url) { mutableStateOf(GitHub.known("html $url")) }
    var err by remember(url) { mutableStateOf("") }
    LaunchedEffect(url, tick) { try { html = GitHub.html(url); err = "" } catch (e: CancellationException) { throw e } catch (e: Exception) { if (html == null) err = e.message ?: "Error" } }
    val h = html ?: run { if (err.isNotBlank()) Note(err, true) else Wheel(); return }
    val base = "https://github.com/$repo/blob/" + GitHub.enc(ref) + "/" + path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else GitHub.enc(it) + "/" }
    AndroidView({ c -> android.webkit.WebView(c).apply {
        setBackgroundColor(android.graphics.Color.BLACK); isVerticalScrollBarEnabled = false; overScrollMode = android.view.View.OVER_SCROLL_NEVER
        settings.javaScriptEnabled = false; settings.allowFileAccess = false; settings.allowContentAccess = false; settings.textZoom = 100
        webViewClient = object : android.webkit.WebViewClient() {
            private val own = Regex("^https://github\\.com/" + Regex.escape(repo) + "/(?:blob|raw)/(.+)$", RegexOption.IGNORE_CASE)
            override fun shouldInterceptRequest(view: android.webkit.WebView, q: android.webkit.WebResourceRequest): android.webkit.WebResourceResponse? {
                if (q.isForMainFrame) return null
                val tail = own.find(q.url.toString())?.groupValues?.get(1) ?: return null
                val (kind, data) = GitHub.picture(repo, tail) ?: return null
                return android.webkit.WebResourceResponse(kind, null, data)
            }
            override fun shouldOverrideUrlLoading(view: android.webkit.WebView, q: android.webkit.WebResourceRequest): Boolean {
                val to = q.url.toString(); val file = own.find(to)?.groupValues?.get(1)?.substringBefore('#')?.removePrefix(GitHub.enc(ref) + "/")
                if (to.startsWith(base + "#")) return true
                if (file != null && file.substringAfterLast('/').contains('.')) Nav.push(Screen.GitFile(repo, android.net.Uri.decode(file), ref, push))
                else if (!gitOpen(to)) runCatching { c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, q.url).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                return true
            }
        }
    } }, modifier.fillMaxWidth(), update = { w -> if (w.tag != h) { w.tag = h; w.loadDataWithBaseURL(base, PAGE_HEAD + h + "</body></html>", "text/html", "utf-8", null) } }, onRelease = { it.destroy() })
}
/** GitHub's own look for texts, in its dark colours. */
private const val PAGE_HEAD = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="color-scheme" content="dark"><style>
html,body{margin:0;background:#000}body{padding:16px;color:#f0f6fc;font:16px/1.5 -apple-system,Roboto,"Noto Sans",Helvetica,Arial,sans-serif;word-wrap:break-word;overflow-x:hidden}
.markdown-body>*:first-child{margin-top:0!important}.markdown-body>*:last-child{margin-bottom:0!important}
a{color:#4493f8;text-decoration:none}b,strong{font-weight:600}img{max-width:100%;box-sizing:content-box;vertical-align:middle}
p,blockquote,ul,ol,dl,table,pre,details{margin:0 0 16px}h1,h2,h3,h4,h5,h6{margin:24px 0 16px;font-weight:600;line-height:1.25}
h1{font-size:2em;padding-bottom:.3em;border-bottom:1px solid #3d444db3}h2{font-size:1.5em;padding-bottom:.3em;border-bottom:1px solid #3d444db3}h3{font-size:1.25em}h4{font-size:1em}h5{font-size:.875em}h6{font-size:.85em;color:#9198a1}
.markdown-heading{position:relative}.markdown-heading .anchor,svg.octicon-link{display:none}hr{height:.25em;padding:0;margin:24px 0;background:#3d444d;border:0}
ul,ol{padding-left:2em}ul ul,ul ol,ol ol,ol ul{margin:0}li+li{margin-top:.25em}li>p{margin-top:16px}.contains-task-list{list-style:none;padding-left:1.2em}
blockquote{padding:0 1em;color:#9198a1;border-left:.25em solid #3d444d}sub,sup{font-size:75%;line-height:0}
code,tt,samp{padding:.2em .4em;font:85% ui-monospace,"Roboto Mono",monospace;background:#656c7633;border-radius:6px;white-space:break-spaces}
pre{padding:16px;overflow:auto;font:85%/1.45 ui-monospace,"Roboto Mono",monospace;background:#0d1117;border:1px solid #242424;border-radius:6px}pre code{padding:0;font-size:100%;background:none;white-space:pre}
kbd{padding:4px 5px;font:11px monospace;background:#151b23;border:1px solid #3d444d;border-radius:6px}
table{display:block;width:max-content;max-width:100%;overflow:auto;border-spacing:0;border-collapse:collapse}th,td{padding:6px 13px;border:1px solid #3d444d}th{font-weight:600}tr:nth-child(2n){background:#0d1117}
summary{cursor:pointer}.markdown-alert{padding:.5em 1em;margin-bottom:16px;border-left:.25em solid #3d444d}.markdown-alert>:last-child{margin-bottom:0}.markdown-alert-title{display:flex;align-items:center;font-weight:500}.markdown-alert svg{fill:currentColor;margin-right:8px}
.markdown-alert-note{border-color:#1f6feb}.markdown-alert-tip{border-color:#238636}.markdown-alert-important{border-color:#8957e5}.markdown-alert-warning{border-color:#9e6a03}.markdown-alert-caution{border-color:#da3633}
.pl-c,.pl-c span{color:#9198a1}.pl-k{color:#ff7b72}.pl-s,.pl-pds{color:#a5d6ff}.pl-c1,.pl-s .pl-v{color:#79c0ff}.pl-en{color:#d2a8ff}.pl-smi{color:#f0f6fc}.pl-v{color:#ffa657}.pl-ent{color:#7ee787}
.zeroclipboard-container,clipboard-copy{display:none}
</style></head><body>"""

@Composable
private fun Commit(title: String, branch: String, start: String, close: () -> Unit, more: @Composable () -> Unit = {}, go: suspend (String) -> Unit) {
    var msg by remember { mutableStateOf(start) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog({ if (!busy) close() }, { TextButton({ busy = true; scope.launch { try { go(msg.trim()) } catch (e: CancellationException) { throw e } catch (e: Exception) { toast(e.message) } finally { busy = false } } }, enabled = !busy && msg.isNotBlank()) { Text(if (busy) L("Working…") else "Push") } },
        dismissButton = { TextButton(close, enabled = !busy) { Text(L("Cancel")) } }, containerColor = Color.Black, title = { Text(title) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { more(); OutlinedTextField(msg, { msg = it }, label = { Text(L("Commit message")) }); Text("→ $branch", color = Dim, fontSize = 13.sp) } })
}

@Composable
internal fun GitFileScreen(repo: String, path: String, ref: String, push: Boolean, fresh: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val name = path.substringAfterLast('/')
    var sha by remember { mutableStateOf("") }
    var text by remember { mutableStateOf<String?>(if (fresh) "" else null) }
    var draft by remember { mutableStateOf<String?>(if (fresh) "" else null) }
    var other by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var save by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val url = "repos/$repo/contents/" + GitHub.enc(path) + "?ref=" + GitHub.ref(ref)
    LaunchedEffect(tick) {
        if (fresh && tick == 0) return@LaunchedEffect
        try {
            val o = JSONObject(GitHub.get(url)); sha = o.str("sha")
            val b = withContext(Dispatchers.Default) { if (o.str("encoding") == "base64") android.util.Base64.decode(o.str("content"), android.util.Base64.DEFAULT) else null }
            if (b == null || b.size > 400_000 || b.any { it == 0.toByte() }) other = true else text = String(b)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.message ?: "Error" }
    }
    val dirty = draft != null && draft != text
    BackHandler(draft != null) { if (dirty) leave = true else if (fresh) Nav.pop() else draft = null }
    Page(name, path, {
        if (draft != null) TextButton({ save = true }, enabled = dirty || (fresh && tick == 0)) { Text("Push") }
        else {
            if (push && text != null) IconButton({ draft = text }) { Icon(Icons.Outlined.Edit, L("Edit")) }
            // the listing of its folder knows the file by its content's number, however big it is
            if (sha.isNotBlank()) IconButton({ scope.act { openFile(ctx, rawFile(repo, path, ref, name), name) } }) { Icon(Icons.Outlined.OpenInNew, L("Open")) }
        }
    }) {
        val t = text; val e = draft
        when {
            e != null -> BasicTextField(e, { draft = it }, Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), textStyle = TextStyle(Color(0xFFE4E4E4), 13.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 19.sp), cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
            err.isNotBlank() -> Note(err, true)
            other -> Note(L("This file can not be shown here; open it with the button above."))
            t == null -> Wheel()
            name.endsWith(".md", true) -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { GitPage(repo, path, ref, push, tick) }
            else -> { val lines = remember(t) { t.lines() }
                androidx.compose.foundation.text.selection.SelectionContainer(Modifier.fillMaxSize()) { LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) { items(lines.size) { i -> Row {
                    androidx.compose.foundation.text.selection.DisableSelection { Text("${i + 1}", Modifier.width(38.dp), color = Color(0xFF55555A), fontSize = 12.sp, fontFamily = FontFamily.Monospace, lineHeight = 18.sp) }
                    Text(lines[i], color = Color(0xFFE4E4E4), fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 18.sp)
                } } } } }
        }
    }
    if (save) Commit(name, ref, (if (sha.isBlank()) "Add " else "Update ") + name, { save = false }) { msg ->
        val now = draft.orEmpty(); GitHub.commit(repo, path, now.toByteArray(), msg, ref, sha)
        save = false; text = now; draft = null; tick++; toast(L("Pushed"))
    }
    if (leave) AlertDialog({ leave = false }, { TextButton({ leave = false; draft = null; if (text.isNullOrEmpty() && sha.isBlank()) Nav.pop() }) { Text(L("Discard")) } }, dismissButton = { TextButton({ leave = false }) { Text(L("Cancel")) } }, containerColor = Color.Black, title = { Text(L("Discard the changes?")) })
}
/** Big files come through their blob, which has no size limit worth naming. */
private suspend fun rawFile(repo: String, path: String, ref: String, name: String): java.io.File {
    val o = JSONObject(GitHub.get("repos/$repo/contents/" + GitHub.enc(path) + "?ref=" + GitHub.ref(ref)))
    val b = if (o.str("encoding") == "base64") o.str("content") else JSONObject(GitHub.get("repos/$repo/git/blobs/" + o.str("sha"))).str("content")
    return withContext(Dispatchers.IO) { java.io.File(GitHub.dir(), name.trimStart('.').ifBlank { "file" }).apply { writeBytes(android.util.Base64.decode(b, android.util.Base64.DEFAULT)) } }
}

@Composable
private fun Issues(repo: String, pulls: Boolean, tick: Int) {
    var state by rememberSaveable { mutableStateOf("open") }
    var new by remember { mutableStateOf(false) }
    // GitHub counts pull requests among the issues
    val d = gitData(if (pulls) "repos/$repo/pulls?state=$state&sort=updated&direction=desc&per_page=100" else "repos/$repo/issues?state=$state&sort=updated&per_page=100", tick)
    val l = remember(d.arr) { list(d.arr).filter { pulls || !it.has("pull_request") }.onEach { if (pulls && !it.has("pull_request")) it.put("pull_request", JSONObject()) } }
    Box(Modifier.fillMaxSize()) {
        Column {
            Chips(listOf("open" to L("Open now"), "closed" to L("Closed")), state) { state = it }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 90.dp)) { items(l, key = { it.optLong("id") }) { IssueRow(it, repo, false) }; status(d, l.isEmpty()) }
        }
        if (!pulls) FloatingActionButton({ new = true }, Modifier.align(Alignment.BottomEnd).padding(18.dp), containerColor = Color.White, contentColor = Color.Black) { Icon(Icons.Outlined.Add, L("New issue")) }
    }
    if (new) {
        var title by remember { mutableStateOf("") }; var body by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; val scope = rememberCoroutineScope()
        AlertDialog({ if (!busy) new = false }, { TextButton({ busy = true; scope.launch {
            runCatching { JSONObject(GitHub.send("POST", "repos/$repo/issues", JSONObject().put("title", title.trim()).put("body", body))) }.onSuccess { new = false; Nav.push(Screen.GitTalk(repo, it.optInt("number"))) }.onFailure { toast(it.message) }; busy = false
        } }, enabled = title.isNotBlank() && !busy) { Text(L("Send")) } }, dismissButton = { TextButton({ new = false }) { Text(L("Cancel")) } }, containerColor = Color.Black, title = { Text(L("New issue")) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedTextField(title, { title = it }, label = { Text(L("Title")) }); OutlinedTextField(body, { body = it }, label = { Text(L("Message")) }, minLines = 4) } })
    }
}

/** What a branch brings, and one button that takes it over: the pull request is made if there is none, merged, and the build that follows is shown. */
@Composable
internal fun GitJoinScreen(repo: String, base: String, head: String) {
    val home = gitData("repos/$repo"); val push = home.obj?.optJSONObject("permissions")?.optBoolean("push") == true
    val into = base.ifEmpty { home.obj?.str("default_branch").orEmpty() }
    var busy by remember { mutableStateOf("") }
    val tip = gitData("repos/$repo/commits/" + GitHub.ref(head)) { if (busy.isEmpty()) 20 else 60 }
    val sha = tip.obj?.str("sha").orEmpty()
    // exactly the version shown is taken over, not one pushed since
    val d = gitData(if (sha.isEmpty() || into.isEmpty()) "" else "repos/$repo/compare/" + GitHub.ref(into) + "..." + sha)
    val commits = remember(d.obj) { list(d.obj?.optJSONArray("commits")).asReversed() }; val files = remember(d.obj) { list(d.obj?.optJSONArray("files")) }
    val ahead = d.obj?.optInt("ahead_by") ?: 0
    fun approve() { val seen = sha; busy = L("Opening the pull request…")
        // goes on when this screen is left: half of it would be a request nobody merges
        feedScope.launch {
        try {
            val there = list(JSONArray(GitHub.get("repos/$repo/pulls?state=open&base=" + GitHub.ref(into) + "&head=" + GitHub.ref(repo.substringBefore('/') + ":" + head)))).firstOrNull()
            val title = commits.firstOrNull()?.optJSONObject("commit")?.str("message").orEmpty().lineSequence().firstOrNull().orEmpty().take(200).ifBlank { head }
            val made = there ?: JSONObject(GitHub.send("POST", "repos/$repo/pulls", JSONObject().put("title", title).put("head", head).put("base", into)))
            val n = made.optInt("number")
            busy = L("Merging…")
            val done = mergePull(repo, n, seen)
            busy = L("Waiting for the build…")
            var run = 0L; var look = 0
            while (run == 0L && look++ < 12) { delay(2000); run = runCatching { list(JSONObject(GitHub.get("repos/$repo/actions/runs?per_page=5&head_sha=$done")).optJSONArray("workflow_runs")).firstOrNull()?.optLong("id") ?: 0L }.getOrDefault(0L) }
            toast(L("Merged"))
            // left meanwhile: whatever is open now stays
            if ((Nav.stack.lastOrNull() as? Screen.GitJoin)?.head == head) Nav.replace(if (run > 0) Screen.GitRun(repo, run, true) else Screen.GitTalk(repo, n))
        } catch (e: CancellationException) { throw e } catch (e: Exception) { toast(e.message) } finally { busy = "" }
    } }
    Page("$head → ${into.ifEmpty { "…" }}", repo) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (d.obj != null) {
                item { Text(if (ahead == 0) L("Nothing new in it: everything is there already.") else "$ahead " + L("changes") + " · ${files.size}${if (files.size >= 300) "+" else ""} " + L("files") + " · +${files.sumOf { it.optInt("additions") }} −${files.sumOf { it.optInt("deletions") }}",
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = Dim, fontSize = 14.sp) }
                items(commits, key = { it.str("sha") }) { c -> val m = c.optJSONObject("commit")
                    Entry({ Mark(Icons.Outlined.Commit) }, m?.str("message").orEmpty().lineSequence().firstOrNull().orEmpty(), c.str("sha").take(7) + " · " + ago(m?.optJSONObject("author")?.str("date").orEmpty())) { Nav.push(Screen.GitDiff(repo, "commits/" + c.str("sha"), c.str("sha").take(7))) } }
                if (files.isNotEmpty()) { item { Header(L("Changed files")) }
                    items(files, key = { "f" + it.str("filename") }) { f -> Entry({ Mark(Icons.Outlined.Description) }, f.str("filename"), "+${f.optInt("additions")} −${f.optInt("deletions")}") { Nav.push(Screen.GitDiff(repo, "compare/" + GitHub.ref(into) + "..." + sha, "$head → $into")) } } }
            } else item { val e = listOf(home, tip, d).firstOrNull { it.err.isNotBlank() }; if (e != null) Note(e.err, true) else Wheel() }
        }
        if (home.obj != null && !push) Note(L("This GitHub account may not merge here."))
        val can = push && ahead > 0 && busy.isEmpty()
        if (push && ahead > 0) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(L("Goes into %s. A build or release that runs there starts by itself.").format(into), Modifier.padding(bottom = 8.dp), color = Dim, fontSize = 13.sp)
            Box(Modifier.fillMaxWidth().clip(CircleShape).background(if (can) Color.White else Color(0xFF26272B)).clickable(enabled = can) { approve() }.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                Text(busy.ifEmpty { L("Approve and merge") }, color = if (can) Color.Black else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
    }
}

/** Merges a pull request, a draft is made ready first. Only the version [seen], not one pushed since. Gives back the new version of the branch it went into. */
private suspend fun mergePull(repo: String, n: Int, seen: String): String {
    var o = JSONObject(GitHub.get("repos/$repo/pulls/$n"))
    if (o.optBoolean("merged")) return o.str("merge_commit_sha")
    if (o.optBoolean("draft")) {
        val r = JSONObject(GitHub.send("POST", "graphql", JSONObject().put("query", "mutation(\$i:ID!){markPullRequestReadyForReview(input:{pullRequestId:\$i}){pullRequest{isDraft}}}").put("variables", JSONObject().put("i", o.str("node_id")))))
        r.optJSONArray("errors")?.optJSONObject(0)?.let { throw java.io.IOException(it.str("message").ifBlank { L("It is still a draft.") }) }
        o = JSONObject(GitHub.get("repos/$repo/pulls/$n"))
    }
    // GitHub first works out whether it fits, which takes it a moment
    var look = 0
    while (o.isNull("mergeable") && look++ < 15) { delay(1000); o = JSONObject(GitHub.get("repos/$repo/pulls/$n")) }
    if (o.str("mergeable_state") == "dirty") throw java.io.IOException(L("It has conflicts, GitHub will refuse."))
    // a repository may allow only some of the ways
    val home = JSONObject(GitHub.get("repos/$repo"))
    val way = if (home.optBoolean("allow_merge_commit", true)) "merge" else if (home.optBoolean("allow_squash_merge")) "squash" else "rebase"
    return JSONObject(GitHub.send("PUT", "repos/$repo/pulls/$n/merge", JSONObject().put("merge_method", way).put("sha", seen))).str("sha")
}

/** The button that merges, after one question. It goes on when the screen is left. */
@Composable
private fun MergeButton(repo: String, n: Int, pull: JSONObject, modifier: Modifier = Modifier, merged: () -> Unit) {
    var ask by remember { mutableStateOf(false) }; var busy by remember(repo, n) { mutableStateOf(false) }
    val into = pull.optJSONObject("base")?.str("ref").orEmpty(); val seen = pull.optJSONObject("head")?.str("sha").orEmpty()
    Box(modifier.clip(CircleShape).background(if (busy) Color(0xFF26272B) else Color.White).clickable(enabled = !busy && seen.isNotEmpty()) { ask = true }.padding(horizontal = 18.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
        Text(if (busy) L("Merging…") else L("Merge"), color = if (busy) Color.White else Color.Black, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
    if (ask) AlertDialog({ ask = false }, { TextButton({ ask = false; busy = true
        feedScope.launch { try { mergePull(repo, n, seen); toast(L("Merged")); merged() } catch (e: CancellationException) { throw e } catch (e: Exception) { toast(e.message) } finally { busy = false } }
    }) { Text(L("Merge")) } }, dismissButton = { TextButton({ ask = false }) { Text(L("Cancel")) } }, containerColor = Color.Black, title = { Text(L("Merge this pull request?")) },
        text = { Text("$repo #$n\n" + pull.str("title") + "\n\n" + L("Goes into %s. A build or release that runs there starts by itself.").format(into), color = Dim) })
}

private val pullLink = Regex("""https://(?:www\.)?github\.com/([\w.-]+/[\w.-]+)/pull/(\d+)""")
/** Under an answer that names pull requests: each with its state and, while it is open, the button that merges it. */
@Composable
internal fun PullCards(text: String) {
    if (!GitHub.on) return
    val l = remember(text) { pullLink.findAll(text).mapNotNull { m -> m.groupValues[2].toIntOrNull()?.let { m.groupValues[1] to it } }.distinct().take(3).toList() }
    l.forEach { (repo, n) -> androidx.compose.runtime.key(repo, n) {
        var tick by remember { mutableIntStateOf(0) }
        val d = gitData("repos/$repo/pulls/$n", tick) { if (it.obj?.str("state") == "open") 30 else 0 }
        d.obj?.let { o ->
            val open = o.str("state") == "open"; val merged = o.optBoolean("merged")
            val push = if (open) gitData("repos/$repo").obj?.optJSONObject("permissions")?.optBoolean("push") == true else false
            Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black).border(1.dp, Line, RoundedCornerShape(18.dp)).clickable { Nav.push(Screen.GitTalk(repo, n)) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Outlined.CallMerge, null, Modifier.size(22.dp), tint = if (merged) Purple else if (open) Green else Red)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(o.str("title"), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("#$n · " + (if (merged) L("Merged") else if (!open) L("Closed") else if (o.str("mergeable_state") == "dirty") L("Has conflicts") else L("Open now")) + " · +${o.optInt("additions")} −${o.optInt("deletions")}", color = Dim, fontSize = 13.sp)
                }
                if (open && push) MergeButton(repo, n, o) { tick++ }
            }
        }
    } }
}

/** An issue or a pull request as a chat. */
@Composable
internal fun GitTalkScreen(repo: String, n: Int) {
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val d = gitData("repos/$repo/issues/$n", tick) { 20 }
    val o = d.obj
    val pr = o?.has("pull_request") == true
    LaunchedEffect(d.text) { if (o != null) app.booper.engine.Notifier.gitGone(repo, n) }
    val more = gitData(if (pr) "repos/$repo/pulls/$n" else "", tick)
    val total = o?.optInt("comments") ?: 0
    // the newest hundred first, older ones when asked for
    var from by remember { mutableIntStateOf(0) }
    val last = maxOf(1, (total + 99) / 100)
    val shown = remember { mutableStateMapOf<Int, List<JSONObject>>() }
    var err by remember { mutableStateOf("") }
    LaunchedEffect(o?.str("updated_at"), from, tick) {
        if (o == null) return@LaunchedEffect
        val first = if (from == 0) last else from
        for (p in first..last) try { if (p >= last - 1 || p !in shown) shown[p] = list(JSONArray(GitHub.get("repos/$repo/issues/$n/comments?per_page=100&page=$p"))) } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.message ?: "Error" }
    }
    val talk = shown.toSortedMap().values.flatten().distinctBy { it.optLong("id") }
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var merge by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    var seen by remember { mutableIntStateOf(0) }
    LaunchedEffect(talk.size) { if (talk.size > seen && (seen == 0 || !state.canScrollForward)) state.scrollToItem(talk.size + 3); seen = talk.size }
    val open = o?.str("state") == "open"
    val push = gitData("repos/$repo").obj?.optJSONObject("permissions")?.optBoolean("push") == true
    val mine = o?.optJSONObject("user")?.str("login") == GitHub.me?.user
    var review by remember { mutableStateOf(false) }
    if (review) {
        var said by remember { mutableStateOf("") }
        fun send(event: String) { review = false; scope.act({ tick++; toast(L("Sent")) }) { GitHub.send("POST", "repos/$repo/pulls/$n/reviews", JSONObject().put("event", event).put("body", said)) } }
        AlertDialog({ review = false }, {
            Row {
                TextButton({ send("APPROVE") }) { Text(L("Approve")) }
                TextButton({ send("REQUEST_CHANGES") }, enabled = said.isNotBlank()) { Text(L("Ask for changes")) }
                TextButton({ send("COMMENT") }, enabled = said.isNotBlank()) { Text(L("Comment")) }
            }
        }, containerColor = Color.Black, title = { Text(L("Review")) }, text = { OutlinedTextField(said, { said = it }, label = { Text(L("Message")) }, minLines = 3) })
    }
    Page(o?.str("title") ?: "#$n", "$repo #$n", {
        if (pr) IconButton({ Nav.push(Screen.GitDiff(repo, "pulls/$n/files?per_page=100", "#$n")) }) { Icon(Icons.Outlined.Difference, L("Changed files")) }
        if (pr && open && !mine) TextButton({ review = true }) { Text(L("Review")) }
        if (pr && open && push && !o!!.optBoolean("draft")) IconButton({ merge = true }) { Icon(Icons.AutoMirrored.Outlined.CallMerge, "Merge", tint = Green) }
        if (o != null) Box {
            var menu by remember { mutableStateOf(false) }
            // what is written in the field below goes along as the last word
            fun turn(state: String, why: String) { menu = false; scope.act({ tick++ }) {
                if (text.isNotBlank()) { GitHub.send("POST", "repos/$repo/issues/$n/comments", JSONObject().put("body", text)); text = "" }
                GitHub.send("PATCH", "repos/$repo/issues/$n", JSONObject().put("state", state).apply { if (!pr && why.isNotEmpty()) put("state_reason", why) })
            } }
            IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, L("More")) }
            DropdownMenu(menu, { menu = false }, containerColor = Color(0xFF141416)) {
                val said = if (text.isBlank()) "" else " " + L("(with your comment)")
                if ((push || mine) && !(pr && more.obj?.optBoolean("merged") == true)) {
                    if (!open) DropdownMenuItem({ Text(L("Reopen") + said) }, { turn("open", "") }, leadingIcon = { Icon(Icons.Outlined.Refresh, null, tint = Green) })
                    else if (pr) DropdownMenuItem({ Text(L("Close without merging") + said) }, { turn("closed", "") }, leadingIcon = { Icon(Icons.Outlined.Cancel, null, tint = Red) })
                    else {
                        DropdownMenuItem({ Text(L("Close: done") + said) }, { turn("closed", "completed") }, leadingIcon = { Icon(Icons.Outlined.CheckCircle, null, tint = Green) })
                        DropdownMenuItem({ Text(L("Close: will not be done") + said) }, { turn("closed", "not_planned") }, leadingIcon = { Icon(Icons.Outlined.RemoveCircleOutline, null, tint = Dim) })
                        DropdownMenuItem({ Text(L("Close: a duplicate") + said) }, { turn("closed", "duplicate") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, tint = Dim) })
                    }
                }
                DropdownMenuItem({ Text(L("Copy the whole conversation")) }, { menu = false
                    copyText((listOf(o.str("title") + " ($repo #$n)") + (listOf(o) + talk).map { c -> c.optJSONObject("user")?.str("login").orEmpty() + ":\n" + c.str("body").trim() }).joinToString("\n\n")) }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) })
                DropdownMenuItem({ Text(L("Copy link")) }, { menu = false; copyText(o.str("html_url")) }, leadingIcon = { Icon(Icons.Outlined.Link, null) })
            }
        }
    }) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (o == null) item { if (d.err.isNotBlank()) Note(d.err, true) else Wheel() }
            else {
                item { val (i, c) = issueIcon(o.apply { more.obj?.let { put("merged_at", it.str("merged_at")) } })
                    Row(verticalAlignment = Alignment.CenterVertically) { Mark(i, c); Text(" " + (if (more.obj?.optBoolean("merged") == true) L("Merged") else if (open) L("Open now") else L("Closed")) + (more.obj?.let { " · ${it.optJSONObject("head")?.str("ref")} → ${it.optJSONObject("base")?.str("ref")} · +${it.optInt("additions")} −${it.optInt("deletions")}" } ?: ""), color = Dim, fontSize = 13.sp) } }
                item { Bubble(o) }
                item { val first = shown.keys.minOrNull() ?: 1; if (first > 1) TextButton({ from = first - 1 }) { Text(L("Earlier messages")) } }
                items(talk, key = { it.optLong("id") }) { Bubble(it) }
                if (err.isNotBlank()) item { Note(err, true) }
            }
        }
        val from0 = more.obj?.optJSONObject("head"); val to0 = more.obj?.optJSONObject("base")
        if (pr && open && push && more.obj != null) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (from0?.optJSONObject("repo")?.str("full_name").equals(repo, true)) Box(Modifier.weight(1f).clip(CircleShape).border(1.dp, Color(0xFF333336), CircleShape)
                .clickable { Nav.push(Screen.GitJoin(repo, to0?.str("ref").orEmpty(), from0?.str("ref").orEmpty())) }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) { Text(L("Look first"), color = Color.White, fontWeight = FontWeight.SemiBold) }
            MergeButton(repo, n, more.obj!!, Modifier.weight(1f)) { tick++ }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.Bottom) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text(L("Message")) }, shape = RoundedCornerShape(26.dp), maxLines = 6)
            IconButton({ busy = true; scope.launch {
                runCatching { JSONObject(GitHub.send("POST", "repos/$repo/issues/$n/comments", JSONObject().put("body", text))) }.onSuccess { c -> text = ""; shown[last] = shown[last].orEmpty() + c; tick++ }.onFailure { toast(it.message) }; busy = false
            } }, Modifier.padding(start = 8.dp, bottom = 4.dp).clip(CircleShape).background(if (text.isBlank() || busy) Color.Black else Color.White).border(1.dp, if (text.isBlank() || busy) Color(0xFF333336) else Color.White, CircleShape), enabled = text.isNotBlank() && !busy) { Icon(Icons.AutoMirrored.Outlined.Send, L("Send"), tint = if (text.isBlank() || busy) Dim else Color.Black) }
        }
    }
    if (merge) AlertDialog({ merge = false }, {}, containerColor = Color.Black, title = { Text(L("Merge this pull request?")) }, text = { Column {
        val m = more.obj
        Text("${m?.optJSONObject("head")?.str("ref")} → ${m?.optJSONObject("base")?.str("ref")}", color = Dim)
        if (m?.str("mergeable_state") == "dirty") Text(L("It has conflicts, GitHub will refuse."), color = Red)
        listOf("squash" to L("As one commit"), "merge" to L("With all commits"), "rebase" to "Rebase").forEach { (k, name) ->
            // the version that was looked at, not one pushed since
            TextButton({ merge = false; scope.act({ tick++; toast(L("Merged")) }) { GitHub.send("PUT", "repos/$repo/pulls/$n/merge", JSONObject().put("merge_method", k).put("sha", m?.optJSONObject("head")?.str("sha").orEmpty())) } }, enabled = m != null) { Text(name) }
        }
    } }, dismissButton = { TextButton({ merge = false }) { Text(L("Cancel")) } })
}
@Composable
private fun Bubble(o: JSONObject) {
    val by = o.optJSONObject("user"); val me = by?.str("login") == GitHub.me?.user
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (me) Arrangement.End else Arrangement.Start) {
        if (!me) { Face(by?.str("avatar_url").orEmpty(), 30); Spacer(Modifier.width(8.dp)) }
        Column(Modifier.weight(1f, false).widthIn(max = 330.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black).border(1.dp, if (me) Color(0xFF2F5F96) else Color(0xFF333336), RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (!me) Text(by?.str("login").orEmpty(), color = nameColor(by?.str("login").orEmpty()), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            val t = o.str("body").replace(Regex("(?s)<!--.*?-->"), "").trim()
            if (t.isBlank()) Text(L("No text"), color = Dim) else androidx.compose.foundation.text.selection.SelectionContainer { CompositionLocalProvider(LocalWhole provides true) { MarkdownText(remember(t) { githubText(t, o.optString("html_url").removePrefix("https://github.com/").split('/').take(2).joinToString("/"), "") }, 15f) } }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (t.isNotBlank()) Row(Modifier.clip(CircleShape).clickable { copyText(t) }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(15.dp), tint = Dim); Text(L("Copy all"), Modifier.padding(start = 6.dp), color = Dim, fontSize = 12.sp)
                }
                Spacer(Modifier.width(12.dp))
                Text(ago(o.str("created_at")), color = Dim, fontSize = 11.sp)
            }
        }
    }
}
private fun copyText(t: String) {
    Engine.appContext().getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("", t))
    toast(L("Copied"))
}

@Composable
internal fun GitDiffScreen(repo: String, what: String, title: String) = Page(title, repo) {
    val d = gitData("repos/$repo/$what"); val l = remember(d.text) { list(d.arr ?: d.obj?.optJSONArray("files")) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items(l, key = { it.str("filename") }) { f -> Column {
            Text(f.str("filename"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold); Text("+${f.optInt("additions")} −${f.optInt("deletions")}", Modifier.padding(bottom = 6.dp), color = Dim, fontSize = 12.sp)
            if (f.str("patch").isNotBlank()) DiffView(f.str("patch").lines())
        } }
        status(d, l.isEmpty())
    }
}

private fun runMark(o: JSONObject): Pair<ImageVector, Color> = when {
    o.str("status") != "completed" -> Icons.Outlined.Pending to Yellow
    o.str("conclusion") == "success" -> Icons.Outlined.CheckCircle to Green
    o.str("conclusion") in setOf("skipped", "cancelled", "neutral") -> Icons.Outlined.RemoveCircleOutline to Dim
    else -> Icons.Outlined.Cancel to Red
}
@Composable private fun RunIcon(o: JSONObject) { val (i, c) = runMark(o); if (o.str("status") == "in_progress") WaitRing(Modifier.size(20.dp), color = c, strokeWidth = 2.dp) else Mark(i, c) }

@Composable
private fun Builds(repo: String, main: String, push: Boolean, tick0: Int) {
    var tick by remember { mutableIntStateOf(0) }
    var start by remember { mutableStateOf(false) }
    val d = gitData("repos/$repo/actions/runs?per_page=40", tick + tick0) { g -> if (list(g.obj?.optJSONArray("workflow_runs")).any { it.str("status") != "completed" }) 8 else 30 }
    val l = remember(d.obj) { list(d.obj?.optJSONArray("workflow_runs")) }
    Column {
        if (push) Button({ start = true }, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), colors = ButtonDefaults.buttonColors(Color.White, Color.Black)) { Icon(Icons.Outlined.PlayArrow, null); Text(L("Start a build"), Modifier.padding(6.dp)) }
        LazyColumn(Modifier.fillMaxSize()) {
            items(l, key = { it.optLong("id") }) { r -> Entry({ RunIcon(r) }, r.str("display_title"), "${r.str("name")} #${r.optInt("run_number")} · ${r.str("head_branch")} · ${ago(r.str("created_at"))}") { Nav.push(Screen.GitRun(repo, r.optLong("id"))) } }
            status(d, l.isEmpty())
        }
    }
    if (start) StartBuild(repo, main, { start = false }) { start = false; tick++ }
}

@Composable
private fun StartBuild(repo: String, main: String, close: () -> Unit, done: () -> Unit) {
    val d = gitData("repos/$repo/actions/workflows?per_page=100"); val all = remember(d.obj) { list(d.obj?.optJSONArray("workflows")).filter { it.str("state") == "active" && it.str("path").startsWith(".github/") } }
    var ref by remember { mutableStateOf(main) }
    var which by remember { mutableStateOf<JSONObject?>(null) }
    var asks by remember { mutableStateOf<List<GitHub.Input>?>(null) }
    var why by remember { mutableStateOf("") }
    val say = remember { mutableStateMapOf<String, String>() }
    var branch by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(all) { if (which == null && all.size == 1) which = all[0] }
    LaunchedEffect(which, ref) {
        val w = which ?: return@LaunchedEffect
        asks = null; why = ""; say.clear()
        try {
            val o = JSONObject(GitHub.get("repos/$repo/contents/" + GitHub.enc(w.str("path")) + "?ref=" + GitHub.ref(ref)))
            asks = GitHub.inputs(String(android.util.Base64.decode(o.str("content"), android.util.Base64.DEFAULT)))
            if (asks == null) why = L("This one has no workflow_dispatch, so it can not be started by hand.")
            asks?.forEach { say[it.name] = it.start }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { why = if ((e as? GitError)?.code == 404) L("It does not exist on this branch.") else e.message ?: "Error" }
    }
    AlertDialog({ if (!busy) close() }, {
        TextButton({ busy = true; scope.launch {
            try {
                GitHub.send("POST", "repos/$repo/actions/workflows/${which!!.optLong("id")}/dispatches", JSONObject().put("ref", ref).put("inputs", JSONObject(say.filterValues { it.isNotEmpty() })))
                // it takes GitHub a moment to list it
                delay(2500); toast(L("Build started")); done()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { toast(e.message) } finally { busy = false }
        } }, enabled = asks != null && !busy && asks!!.none { it.must && say[it.name].isNullOrBlank() }) { Text(if (busy) L("Working…") else L("Start")) }
    }, dismissButton = { TextButton(close) { Text(L("Cancel")) } }, containerColor = Color.Black, title = { Text(L("Start a build")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (d.err.isNotBlank()) Note(d.err, true) else if (d.text == null) Wheel() else if (all.isEmpty()) Note(L("This repository has no workflows."))
            all.forEach { w -> Row(Modifier.fillMaxWidth().clickable { which = w }, verticalAlignment = Alignment.CenterVertically) { RadioButton(which?.optLong("id") == w.optLong("id"), { which = w }); Text(w.str("name")) } }
            Row(Modifier.clip(CircleShape).border(1.dp, Line, CircleShape).clickable { branch = true }.padding(horizontal = 14.dp, vertical = 8.dp)) { Icon(Icons.Outlined.AccountTree, null, Modifier.size(18.dp)); Text(ref, Modifier.padding(start = 8.dp)) }
            asks?.forEach { i ->
                if (i.options.isEmpty()) OutlinedTextField(say[i.name].orEmpty(), { say[i.name] = it }, Modifier.fillMaxWidth(), label = { Text(i.about.ifBlank { i.name } + if (i.must) " *" else "") })
                else { Text(i.about.ifBlank { i.name }, color = Dim, fontSize = 13.sp); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { i.options.forEach { o -> Pill(o, say[i.name] == o) { say[i.name] = o } } } }
            }
            if (why.isNotBlank()) Text(why, color = Red, fontSize = 13.sp)
        }
    })
    if (branch) PickBranch(repo, ref, { branch = false }) { ref = it }
}

/** Runs whose APK was already fetched because their notification was tapped. */
private val fetched = HashSet<Long>()

@Composable
internal fun GitRunScreen(repo: String, id: Long, get: Boolean = false) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val d = gitData("repos/$repo/actions/runs/$id", tick) { if (it.obj?.str("status") != "completed") 6 else 0 }
    val run = d.obj; val live = run != null && run.str("status") != "completed"
    val jobs = gitData("repos/$repo/actions/runs/$id/jobs?per_page=100", tick + if (live) 0 else 1000) { if (live) 6 else 0 }
    val left = gitData("repos/$repo/actions/runs/$id/artifacts?per_page=100", tick + if (live) 0 else 1000)
    val push = gitData("repos/$repo").obj?.optJSONObject("permissions")?.optBoolean("push") == true
    var closed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(setOf<Long>()) }
    var files by remember { mutableStateOf<List<java.io.File>?>(null) }
    val load = remember { mutableStateMapOf<Long, Int>() }
    Page(run?.str("display_title") ?: "…", run?.let { "${it.str("name")} #${it.optInt("run_number")} · ${it.str("head_branch")}" }.orEmpty(), {
        if (push && live) TextButton({ scope.act({ toast(L("Stopping…")) }) { GitHub.send("POST", "repos/$repo/actions/runs/$id/cancel") } }) { Text(L("Stop"), color = Red) }
        if (push && run != null && !live) TextButton({ scope.act({ tick++ }) { GitHub.send("POST", "repos/$repo/actions/runs/$id/rerun"); delay(2500) } }) { Text(L("Run again")) }
        run?.optLong("workflow_id")?.takeIf { it > 0 }?.let { w ->
            val followed = app.booper.engine.GitWatch.follows(repo, w)
            TextButton({ app.booper.engine.GitWatch.follow(repo, w, run.str("name"), !followed) }) { Text(if (followed) L("Stop following") else L("Follow")) }
        }
    }) {
        val a = remember(left.obj) { list(left.obj?.optJSONArray("artifacts")) }; val l = remember(jobs.obj) { list(jobs.obj?.optJSONArray("jobs")) }
        fun fetch(f: JSONObject) {
            val key = f.optLong("id")
            if (key in load || f.optBoolean("expired")) return
            load[key] = 0
            scope.launch {
                try { val l2 = GitHub.unpack(GitHub.download("repos/$repo/actions/artifacts/$key/zip", f.str("name") + "-$key.zip") { load[key] = it }); val apk = l2.singleOrNull() ?: l2.firstOrNull { it.name.endsWith(".apk", true) }
                    if (apk != null) landed(ctx, apk) else { if (l2.size <= 10) withContext(Dispatchers.IO) { if (l2.count { saveToDownloads(ctx, it, it.name) } == l2.size) L("Saved to Download") else L("Couldn't save") }.let { toast(it) }; files = l2 } } catch (e: CancellationException) { throw e } catch (e: Exception) { toast(e.message) } finally { load.remove(key) }
            }
        }
        val ready = a.firstOrNull { !it.optBoolean("expired") }
        LaunchedEffect(ready?.optLong("id"), live) { if (get && !live && ready != null && fetched.add(id)) fetch(ready) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item { run?.let { r -> Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                RunIcon(r)
                Text(listOf(r.str("conclusion").ifBlank { r.str("status") }, took(r.str("run_started_at"), if (live) "" else r.str("updated_at")), r.optJSONObject("actor")?.str("login").orEmpty(), r.str("head_sha").take(7)).filter { it.isNotBlank() }.joinToString(" · "), Modifier.padding(start = 10.dp), color = Dim, fontSize = 13.5.sp)
            } } }
            item { Header(L("Steps")) }
            items(l, key = { it.optLong("id") }) { j -> val key = j.optLong("id"); val on = key !in closed; val done = j.str("status") == "completed"
                // the job's log, or only the lines written while one step ran
                fun log(step: JSONObject?) { if (!done) toast(L("The log is there when the job has finished.")) else scope.act {
                    var f = GitHub.download("repos/$repo/actions/jobs/$key/logs", "log-$key.txt")
                    if (step != null) f = stepLog(f, step.str("started_at"), step.str("completed_at"), "log-$key-${step.optInt("number")}.txt")
                    Nav.push(Screen.TextFile(f.absolutePath, (step ?: j).str("name") + ".txt"))
                } }
                Column {
                    Entry({ RunIcon(j) }, j.str("name"), took(j.str("started_at"), j.str("completed_at")), end = { if (done) TextButton({ log(null) }) { Text(L("Log")) } }) { closed = if (key in closed) closed - key else closed + key }
                    if (on) list(j.optJSONArray("steps")).forEach { s -> Row(Modifier.fillMaxWidth().clickable { log(s) }.padding(start = 56.dp, end = 16.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        val (i, c) = runMark(s); Icon(i, null, Modifier.size(17.dp), tint = if (s.str("status") == "queued" || s.str("status") == "pending") Dim else c)
                        Text(s.str("name"), Modifier.weight(1f).padding(horizontal = 10.dp), color = Color(0xFFCFCFD3), fontSize = 14.sp)
                        Text(took(s.str("started_at"), s.str("completed_at")), color = Dim, fontSize = 12.sp)
                    } }
                }
            }
            if (a.isNotEmpty()) item { Header(L("Downloads")) }
            items(a, key = { "a" + it.optLong("id") }) { f -> val key = f.optLong("id")
                Entry({ Down(load[key]) }, f.str("name"), if (f.optBoolean("expired")) L("Expired") else bytes(f.optLong("size_in_bytes"))) { fetch(f) }
            }
            status(jobs, l.isEmpty())
        }
        if (ready != null) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(CircleShape).background(Color.White).clickable { fetch(ready) }.padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
            val at = load[ready.optLong("id")]
            Text(if (at == null) L("Download") + " " + ready.str("name") else L("Downloading…") + " $at%", color = Color.Black, fontWeight = FontWeight.SemiBold)
        }
    }
    files?.let { l -> AlertDialog({ files = null }, { TextButton({ files = null }) { Text(L("Close")) } }, containerColor = Color.Black, title = { Text(L("Files")) }, text = { LazyColumn { items(l) { f -> Entry({ Mark(Icons.Outlined.Description) }, f.name, bytes(f.length())) { openFile(ctx, f, f.name) } } } }) }
}
/** How long something ran, as m:ss; without an end it is still running. */
private fun took(from: String, to: String): String {
    val a = runCatching { java.time.Instant.parse(from).epochSecond }.getOrNull() ?: return ""
    val b = runCatching { java.time.Instant.parse(to).epochSecond }.getOrNull() ?: return ""
    val s = (b - a).coerceAtLeast(0)
    return "${s / 60}:${"%02d".format(s % 60)}"
}
/** Every line of a job log starts with its time: those of one step are picked out by it, to the second. */
private suspend fun stepLog(all: java.io.File, from: String, to: String, name: String): java.io.File = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    val a = from.take(19); val b = to.take(19)
    val out = java.io.File(all.parentFile, name)
    out.bufferedWriter().use { w ->
        var take = false
        all.useLines { lines -> lines.forEach { line ->
            val t = line.removePrefix("\uFEFF")
            // a line without a time belongs to the one before it
            if (t.length > 19 && t[4] == '-' && t[10] == 'T') take = t.substring(0, 19).let { it >= a && it <= b }
            if (take) w.appendLine(if (t.length > 29 && t[10] == 'T') t.substringAfter(' ') else t)
        } }
    }
    out
}
@Composable private fun Down(p: Int?) { if (p == null) Mark(Icons.Outlined.Download, Color.White) else if (p in 1..99) WaitRing({ p / 100f }, Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp) else WaitRing(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp) }

@Composable
private fun Releases(repo: String, tick: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var q by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }; val w = q.trim()
    // a search looks further back than the page itself
    val d = gitData("repos/$repo/releases?per_page=" + if (w.isEmpty()) 30 else 100, tick); val all = remember(d.arr) { list(d.arr) }
    fun has(t: String) = w.split(' ').all { t.contains(it, true) }
    // a release found by its name shows all its files, any other only the files that fit
    val found = remember(all, w) { all.map { r -> r to list(r.optJSONArray("assets")).let { a -> if (w.isEmpty() || has(r.str("name") + " " + r.str("tag_name"))) a else a.filter { has(it.str("name")) } } }
        .filter { (r, a) -> w.isEmpty() || a.isNotEmpty() || has(r.str("name") + " " + r.str("tag_name")) } }
    val load = remember { mutableStateMapOf<Long, Int>() }
    val open = remember { mutableStateMapOf<Long, Boolean>() }
    LazyColumn(Modifier.fillMaxSize()) {
    item(key = "search") { OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), placeholder = { Text(L("Search releases and files")) }, singleLine = true, shape = CircleShape,
        leadingIcon = { Icon(Icons.Outlined.Search, null) }, trailingIcon = { if (q.isNotEmpty()) IconButton({ q = "" }) { Icon(Icons.Outlined.Close, L("Clear")) } }) }
        found.forEach { (r, assets) ->
            item(key = r.optLong("id")) { Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp)) {
                Text(r.str("name").ifBlank { r.str("tag_name") }, fontSize = 18.sp, fontWeight = FontWeight.SemiBold); Text(r.str("tag_name") + " · " + ago(r.str("published_at")), color = Dim, fontSize = 13.sp)
                if (w.isEmpty() && r.str("body").isNotBlank()) {
                    val id = r.optLong("id"); val lines = r.str("body").trim().lines(); val long = lines.size > 15
                    Box(Modifier.padding(top = 6.dp)) { MarkdownText(githubText(if (long && open[id] != true) lines.take(15).joinToString("\n") else r.str("body"), repo, ""), 14f) }
                    if (long) Text(if (open[id] == true) L("Show less") else L("Show more"), Modifier.clickable { open[id] = open[id] != true }.padding(vertical = 8.dp), color = Blue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            } }
            items(assets, key = { "a" + it.optLong("id") }) { f -> val key = f.optLong("id")
                Entry({ Down(load[key]) }, f.str("name"), bytes(f.optLong("size")) + " · " + count(f.optInt("download_count")) + " ↓") { if (key !in load) { load[key] = 0; scope.launch {
                    try { landed(ctx, GitHub.download("repos/$repo/releases/assets/$key", f.str("name"), f.optLong("size")) { load[key] = it }) } catch (e: CancellationException) { throw e } catch (e: Exception) { toast(e.message) } finally { load.remove(key) }
                } } }
            }
        }
        if (all.isNotEmpty() && found.isEmpty()) item { Text(L("Nothing here"), Modifier.padding(24.dp), color = Dim) }
        status(d, all.isEmpty())
    }
}

/** A finished download goes to the phone's Download folder and opens from there; Booper keeps nothing it does not need to show it. */
private suspend fun landed(ctx: android.content.Context, f: java.io.File) {
    val at = withContext(Dispatchers.IO) { putInDownloads(ctx, f, f.name) }
    toast(if (at != null) L("Saved to Download") else L("Couldn't save"))
    if (at?.scheme != "content" || ownViewer(f.name) || f.extension.lowercase() in textExts) openFile(ctx, f, f.name)
    else { openOutside(ctx, f, f.name, at); f.delete() }
}

/** A message becomes an issue of a repository named as owner/name. */
@Composable
internal fun IssueFromText(text: String, close: () -> Unit) {
    var repo by remember { mutableStateOf(app.booper.data.Extra.text("issueRepo")) }
    var title by remember { mutableStateOf(text.lineSequence().first().take(80)) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog({ if (!busy) close() }, { TextButton({ busy = true; app.booper.data.Extra.put("issueRepo", repo.trim()); scope.launch {
        runCatching { withContext(Dispatchers.IO) { JSONObject(GitHub.send("POST", "repos/${repo.trim()}/issues", JSONObject().put("title", title.trim()).put("body", text))) } }
            .onSuccess { toast(L("Sent")); close() }.onFailure { toast(it.message); busy = false }
    } }, enabled = !busy && '/' in repo && title.isNotBlank()) { Text(L("Send")) } }, dismissButton = { TextButton(close) { Text(L("Cancel")) } }, containerColor = Color.Black,
        title = { Text(L("Open a GitHub issue")) }, text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(repo, { repo = it }, label = { Text(L("Repository (owner/name)")) }, singleLine = true)
            OutlinedTextField(title, { title = it }, label = { Text(L("Title")) })
        } })
}
