package app.booper.ui

import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Login
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Person
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.data.Extra
import app.booper.data.glyph
import app.booper.engine.Engine
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

private val Dim = Color(0xFF9A9AA0)
/** The networks whose posts stand on a page of their own in Social: id to name. */
internal val postNets = listOf("bs" to "Bluesky", "tw" to "X", "tb" to "Tumblr", "px" to "Pixiv", "wk" to "Wikipedia", "rs" to "Reddit")
internal fun postMark(k: String) = when (k) { "bs" -> app.booper.R.drawable.ic_net_bluesky; "tb" -> app.booper.R.drawable.ic_net_tumblr; "px" -> app.booper.R.drawable.ic_net_pixiv; "wk" -> app.booper.R.drawable.ic_net_wikipedia; "rs" -> app.booper.data.Network.REDDIT.glyph; else -> app.booper.R.drawable.ic_net_x }

private val address = Regex("https?://[^\\s<>\"]+")
private fun linked(t: String): AnnotatedString = buildAnnotatedString {
    var at = 0
    address.findAll(t).forEach { m -> append(t.substring(at, m.range.first)); withLink(LinkAnnotation.Url(m.value, TextLinkStyles(SpanStyle(color = Color(0xFF7FB2FF))))) { append(m.value) }; at = m.range.last + 1 }
    append(t.substring(at))
}

/** A page that is read behind the list; the list lies over it. Null where nothing has to be read that way. */
@Composable
internal fun rememberReader(src: String, accId: String): PageReader? {
    val ctx = LocalContext.current
    val r = remember(src, accId) { if (src == "rs" || src == "tb" || (src == "tw" && accId.isNotEmpty())) PageReader(WebView(ctx).also { if (accId.isNotEmpty()) Engine.useProfile(it, accId) }) else null }
    DisposableEffect(r) { onDispose { r?.web?.destroy() } }
    return r
}
@Composable
private fun Covered(r: PageReader?, modifier: Modifier, under: @Composable () -> Unit = {}, content: @Composable () -> Unit) = Box(modifier) {
    if (r != null) key(r) { AndroidView({ r.web }, Modifier.fillMaxSize()) }
    under()
    Box(Modifier.fillMaxSize().background(Color.Black)) { content() }
}
/** Starts the sign-in of a page of Social; false where the caller has a form of its own for it. */
internal fun siteLogin(src: String): Boolean { val u = Sites.login[src] ?: return false; Nav.push(Screen.Link(u, "")); return true }
/** Who is signed in on a page of Social: the names, with what signs each out. */
internal fun siteUsers(src: String): List<Pair<String, () -> Unit>> = when (src) {
    "bs" -> Bsky.accounts.map { a -> a.name to { feedScope.launch { Bsky.remove(a) }; Unit } }
    "px", "tb" -> if (Sites.on(src)) listOf(L("Signed in") to { Sites.out(src) }) else emptyList()
    else -> emptyList()
}

/** The page of Bluesky, X, Tumblr or Pixiv in Social. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostsPane(src: String, tapped: Int, modifier: Modifier, gone: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var signIn by remember { mutableStateOf(false) }
    if (signIn) BskyLogin { signIn = false }
    val xAcc = if (src == "tw") socialAcc(app.booper.data.Network.TWITTER)?.id.orEmpty() else ""
    val inside = when (src) { "bs" -> Bsky.me != null; "tw" -> xAcc.isNotEmpty(); else -> Sites.on(src) }
    val reader = rememberReader(src, xAcc)
    var word by rememberSaveable(src) { mutableStateOf("") }
    var typed by rememberSaveable(src) { mutableStateOf("") }
    var asking by rememberSaveable(src) { mutableStateOf(false) }
    var picked by rememberSaveable(src) { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val adult = PostList.adult
    fun login() { if (src == "bs") signIn = true else if (!siteLogin(src)) {
        val a = app.booper.data.Store.addAccount(if (src == "tw") app.booper.data.Network.TWITTER else app.booper.data.Network.REDDIT); Engine.ensure(a)
        app.booper.service.SyncService.start(ctx); Nav.push(Screen.Login(a.id, fresh = true)) } }
    val mine = Follow.of(src)
    val tabs = (if (mine.isNotEmpty() && src != "tb") listOf("mine" to L("My list")) else emptyList()) + when (src) {
        "bs" -> listOfNotNull(if (inside) "home" to L("Following") else null, "hot" to L("Popular"), if (adult) "adult" to "18+" else null)
        "rs" -> listOf("home" to L("Popular"))
        "wk" -> listOf("day" to L("Today"), "random" to L("Random"))
        "px" -> (if (inside) listOf("home" to L("Following"), "tips" to L("Suggested")) else emptyList()) + listOf("daily" to L("Today"), "weekly" to L("This week"), "monthly" to L("This month")) + if (inside && adult) listOf("daily_r18" to "R-18") else emptyList()
        "tb" -> listOfNotNull(if (mine.isNotEmpty()) "blogs" to L("Blogs") else null, if (inside) "home" to L("My feed") else null, "hot" to L("Popular"))
        else -> if (inside) listOf("home" to L("My feed")) else emptyList()
    }
    val tab = tabs.firstOrNull { it.first == picked }?.first ?: tabs.firstOrNull()?.first.orEmpty()
    BackHandler(asking || word.isNotBlank()) { word = ""; typed = ""; asking = false }
    val now = remember(src) { arrayOfNulls<PostList>(1) }
    Column(modifier.fillMaxWidth()) {
        Tucked(asking || menu) { Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (word.isNotBlank()) LowChip(true, { word = ""; typed = ""; asking = false }) { Text(if (src == "px" && word.startsWith("@")) PostList.nameOf(src, word.drop(1)) else if (src == "rs") word.replace("@", "r/") else word, color = Color.White, fontSize = 13.sp, maxLines = 1); Icon(Icons.Outlined.Close, L("Close"), Modifier.padding(start = 4.dp).size(14.dp), tint = Color.White) }
                tabs.forEach { (k, n) -> LowChip(tab == k && word.isBlank(), { picked = k; word = ""; typed = "" }) { Text(n, color = Color.White, fontSize = 13.sp) } }
                if (src != "tb" && src != "wk") LowChip(adult, { PostList.adult = !adult; if (src == "px" && !adult && !inside) Toast.makeText(ctx, L("Pixiv shows R-18 only to people who are signed in."), Toast.LENGTH_LONG).show() }) { Text("NSFW", color = Color.White, fontSize = 13.sp) }
                if (src != "wk" && word.startsWith("@")) word.drop(1).trim().let { w -> val on = Follow.has(src, w)
                    LowChip(on, { Follow.set(src, w, PostList.nameOf(src, w), !on) }) { Text(if (on) L("Following") else L("Follow"), color = Color.White, fontSize = 13.sp) } }
            }
            ShelfButton(src, postNets.first { it.first == src }.second) { n -> val l = now[0] ?: return@ShelfButton emptyList()
                fun new() = l.posts.filter { p -> p.link.isNotBlank() && !Shelf.has(p.link) && (adult || !p.adult) }
                var tries = 0; var had = -1
                while (new().size < n && l.next.isNotBlank() && tries++ < 40) {
                    if (l.busy) { kotlinx.coroutines.delay(300); continue }
                    if (l.posts.size == had) break
                    had = l.posts.size; l.load(src, tab, word, false, reader); if (l.err.isNotBlank()) break
                }
                new().take(n).map { Shelf.Take(src, null, it) } }
            IconButton({ asking = !asking }, Modifier.size(42.dp)) { Icon(Icons.Outlined.Search, L("Search"), tint = Color.White) }
            Box {
                IconButton({ menu = true }, Modifier.size(42.dp)) { Icon(Icons.Outlined.MoreVert, L("More"), tint = Color.White) }
                DropdownMenu(menu, { menu = false }, containerColor = Color.Black, border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF333333))) {
                    @Composable fun entry(icon: androidx.compose.ui.graphics.vector.ImageVector, t: String, f: () -> Unit) = DropdownMenuItem({ Text(t) }, { menu = false; f() }, leadingIcon = { Icon(icon, null, Modifier.size(21.dp)) })
                    if (src == "bs") {
                        Bsky.accounts.drop(1).forEach { a -> entry(Icons.Outlined.Person, a.name) { scope.launch { Bsky.use(a) } } }
                        entry(Icons.Outlined.PersonAdd, L("Add account")) { signIn = true }
                        Bsky.me?.let { a -> entry(Icons.Outlined.Logout, L("Sign out") + ": " + a.name) { scope.launch { Bsky.remove(a) } } }
                    }
                    if (src != "bs" && src != "wk" && !inside) entry(Icons.Outlined.Login, L("Sign in")) { login() }
                    if (src == "wk") Wiki.languages.forEach { (k, n) -> entry(if (Wiki.lang == k) Icons.Outlined.Check else Icons.Outlined.Language, n) { Wiki.lang = k; word = ""; typed = "" } }
                    if (src == "px" || src == "tb") siteUsers(src).forEach { (_, out) -> entry(Icons.Outlined.Logout, L("Sign out")) { out() } }
                    mine.forEach { (id, n) -> entry(Icons.Outlined.Person, n) { word = "@$id" } }
                    entry(Icons.Outlined.VisibilityOff, L("Hide this page")) { Extra.set("page_$src", false); gone() }
                }
            }
        } }
        if (asking) {
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).focusRequester(focus), singleLine = true, shape = CircleShape,
                placeholder = { Text(if (src == "tb") L("Search, or @blog") else if (src == "rs") L("Name of a subreddit") else if (src == "tw" && !inside) L("Name of an account") else if (src == "px" || src == "wk") L("Search") else L("Search, or @name")) }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { word = typed.trim().let { when {
                    it.isBlank() -> ""
                    src == "tb" && it.startsWith("@") -> "@" + Tumblr.name(it)
                    src == "rs" -> "@" + it.removePrefix("@").removePrefix("/").removePrefix("r/").trim('/')
                    src == "tw" && !inside -> "@" + it.removePrefix("@").substringAfterLast('/')
                    else -> it } }; asking = false }))
        }
        // X without an account shows people by their name: there is nothing to list before one is chosen
        if (src == "tw" && !inside && word.isBlank() && mine.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(L("Sign in for your own feed, or add the accounts you want to read."), color = Dim, fontSize = 15.sp)
                TextButton({ login() }) { Text(L("Sign in"), color = Color.White) }; TextButton({ asking = true }) { Text(L("Add an account by name"), color = Color.White) }
            }
            return@Column
        }
        val list = remember(src, tab, word, Wiki.lang, adult && src == "px", if (src == "bs") Bsky.me?.did else xAcc + inside, if (word.isBlank() && (src == "tb" || tab == "mine")) mine.joinToString { it.first } else "") {
            PostList.of(listOf(if (src == "wk") src + Wiki.lang else src, if (word.isBlank()) tab else "", word, adult && src == "px", Bsky.me?.did, inside, xAcc, if (word.isBlank() && (src == "tb" || tab == "mine")) mine.joinToString { it.first } else "").joinToString("|")) }
        androidx.compose.runtime.SideEffect { now[0] = list }
        LaunchedEffect(list) { if (list.posts.isEmpty() || System.currentTimeMillis() - list.at > 20 * 60_000L) list.load(src, tab, word, true, reader) }
        val tuck = LocalTuck.current
        LaunchedEffect(list) { snapshotFlow { list.state.firstVisibleItemIndex == 0 && list.state.firstVisibleItemScrollOffset == 0 }.collect { if (it) tuck.out = true } }
        var was by remember { mutableIntStateOf(tapped) }
        LaunchedEffect(tapped) { if (was != tapped) { was = tapped; word = ""; list.state.scrollToItem(0) } }
        LaunchedEffect(list) {
            snapshotFlow { (list.state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to list.state.layoutInfo.totalItemsCount }.collect { (at, total) ->
                if (total > 0 && at >= total - 12 && list.next.isNotBlank() && list.err.isBlank() && list.posts.isNotEmpty()) list.load(src, tab, word, false, reader)
            }
        }
        var pulled by remember { mutableStateOf(false) }
        Covered(reader, Modifier.weight(1f), { if (Shelf.lends(src) && (src != "tw" || xAcc.isNotEmpty())) ShelfReader(src, xAcc) }) { PullToRefreshBox(pulled, { pulled = true; scope.launch { try { list.load(src, tab, word, true, reader) } finally { pulled = false } } }, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), list.state) {
                items(list.posts.filter { adult || !it.adult }, key = { it.id }) { p -> if (src == "wk") WikiCard(p) else PostView(p) { w -> word = w; typed = "" } }
                item(key = "end") {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (list.busy && !pulled) CircularProgressIndicator(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp)
                        else if (list.err.isNotBlank()) { Text(list.err, color = Color.White, fontSize = 14.sp); TextButton({ scope.launch { list.load(src, tab, word, list.posts.isEmpty(), reader) } }) { Text(L("Try again"), color = Color.White) }; if (!inside && src != "bs" && src != "wk") TextButton({ login() }) { Text(L("Sign in"), color = Color.White) } }
                        else if (list.posts.isEmpty()) Text(L("Nothing here"), color = Dim, fontSize = 14.sp)
                    }
                }
            }
        } }
    }
}

@Composable
internal fun PostView(p: Post, whole: Boolean = false, find: ((String) -> Unit)? = null) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var full by rememberSaveable(p.id) { mutableStateOf(whole) }
    var liked by remember(p.id) { mutableStateOf(p.liked) }
    val blur = remember { ctx.getSharedPreferences("booper", 0).getBoolean("feedBlur", true) }
    var clear by rememberSaveable(p.id + "clear") { mutableStateOf(false) }
    val covered = p.adult && blur && !clear
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().clickable(enabled = find != null) { find?.invoke("@" + p.who) }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(p.pic.ifBlank { null }, null, Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF1A1A1A)), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(p.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(if (p.src == "bs" || p.src == "tw") "@" + p.who else "", stamp(p.ts), if (p.by.isBlank()) "" else if (p.src == "rs") p.by else L("shared") + ": " + p.by).filter { it.isNotBlank() }.joinToString(" · "), color = Dim, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val on = Follow.has(p.src, p.who)
            IconButton({ Follow.set(p.src, p.who, p.name, !on) }, Modifier.size(38.dp)) { Icon(if (on) Icons.Outlined.Check else Icons.Outlined.PersonAdd, if (on) L("Following") else L("Follow"), Modifier.size(19.dp), tint = if (on) Color.White else Dim) }
        }
        if (p.text.isNotBlank()) Text(remember(p.text) { linked(p.text) }, Modifier.fillMaxWidth().clickable { full = !full }.padding(horizontal = 14.dp, vertical = 6.dp), color = Color.White, fontSize = 15.sp, lineHeight = 21.sp, maxLines = if (full) Int.MAX_VALUE else 8, overflow = TextOverflow.Ellipsis)
        val acc = if (p.src == "tw") socialAcc(app.booper.data.Network.TWITTER)?.id.orEmpty() else ""
        // a video whose file the page does not name plays on its own page
        fun open(i: Int) { if (covered) clear = true else if (p.media[i].video && "#v=" !in p.media[i].url) Nav.push(Screen.Link(p.link, acc)) else Nav.push(Screen.Gallery(p.media.map { GalleryItem(it.url, it.video, link = p.link) }, i)) }
        @Composable fun Shot(i: Int, m: Modifier, fit: ContentScale) = Box(m.clip(RoundedCornerShape(14.dp)).background(Color(0xFF101010)).clickable { open(i) }, contentAlignment = Alignment.Center) {
            // the system's blur needs Android 12: before it there is a plain cover
            if (!covered || android.os.Build.VERSION.SDK_INT >= 31) AsyncImage(p.media[i].url.substringBefore("#v=").ifBlank { null }, null, Modifier.then(if (covered) Modifier.blur(50.dp) else Modifier).fillMaxWidth(), contentScale = fit)
            if (covered) Text("NSFW", Modifier.clip(CircleShape).background(Color.Black).padding(horizontal = 12.dp, vertical = 5.dp), color = Color.White, fontSize = 13.sp)
            else if (p.media[i].video) Icon(Icons.Outlined.PlayArrow, L("Play"), Modifier.size(52.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(10.dp), tint = Color.White)
        }
        if (p.media.size == 1) Shot(0, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).heightIn(min = 160.dp, max = 560.dp), ContentScale.FillWidth)
        else if (p.media.size > 1) LazyRow(Modifier.fillMaxWidth().height(320.dp).padding(vertical = 4.dp), contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(p.media.size) { i -> Shot(i, Modifier.fillMaxHeight().width(250.dp), ContentScale.Crop) }
        }
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.likes > 0 || p.src == "bs") Row(Modifier.clip(CircleShape).clickable(enabled = p.src == "bs" && Bsky.me != null) {
                scope.launch { val old = liked; liked = if (old.isBlank()) "…" else ""; try { liked = Bsky.like(p, old) } catch (e: Exception) { liked = old; Toast.makeText(ctx, e.message ?: "Error", Toast.LENGTH_LONG).show() } }
            }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (liked.isNotBlank()) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, L("Like"), Modifier.size(20.dp), tint = if (liked.isNotBlank()) Color(0xFFFF4D6A) else Dim)
                Text(" " + shortNumber(p.likes + (if (liked.isNotBlank()) 1 else 0) - (if (p.liked.isNotBlank()) 1 else 0)), color = Dim, fontSize = 13.sp)
            }
            if (!whole && p.src != "tb" && (p.src != "tw" || acc.isNotEmpty())) Row(Modifier.clip(CircleShape).clickable { Nav.push(Screen.PostPage(p.src, if (p.src == "rs" || p.src == "tw") p.link else p.id)) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Outlined.Chat, L("Comments"), Modifier.size(19.dp), tint = Dim); if (p.talks > 0) Text(" ${p.talks}", color = Dim, fontSize = 13.sp) }
            Spacer(Modifier.weight(1f))
            ShelfMark(p)
            IconButton({ copyLink(ctx, p.link) }, Modifier.size(38.dp)) { Icon(Icons.Outlined.ContentCopy, L("Copy link"), Modifier.size(18.dp), tint = Dim) }
            IconButton({ shareLink(ctx, p.link) }, Modifier.size(38.dp)) { Icon(Icons.Outlined.Share, L("Share"), Modifier.size(18.dp), tint = Dim) }
            IconButton({ Nav.push(Screen.Link(p.link, acc)) }, Modifier.size(38.dp)) { Icon(Icons.Outlined.Language, L("Open on the web"), Modifier.size(18.dp), tint = Dim) }
        }
    }
}

/** One post with what was said under it; also where a link to it leads. */
@Composable
internal fun PostScreen(src: String, id: String) {
    val reader = if (src == "tb") null else rememberReader(src, if (src == "tw") socialAcc(app.booper.data.Network.TWITTER)?.id.orEmpty() else "")
    var post by remember(id) { mutableStateOf<Post?>(null) }; var said by remember(id) { mutableStateOf(emptyList<Said>()) }; var err by remember(id) { mutableStateOf("") }; var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, tick) {
        err = ""
        // what was kept is there at once, and stays when nothing newer can be had
        val kept = Shelf.thread(src, id); if (kept != null) { post = kept.first; said = kept.second }
        try { val (p, s) = when (src) { "bs" -> Bsky.thread(id); "px" -> Pixiv.talk(id); "rs", "tw" -> (reader ?: error(L("Sign in to see this"))).talk(src, id); else -> Tumblr.one(id.substringBefore('/'), id.substringAfter('/')) to emptyList() }; post = p; if (s.isNotEmpty() || kept == null) said = s }
        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { if (kept == null) err = e.message ?: "Error" }
    }
    Amoled { Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }; Text(postNets.firstOrNull { it.first == src }?.second.orEmpty(), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
        Covered(reader, Modifier.weight(1f).fillMaxWidth()) { LazyColumn(Modifier.fillMaxSize()) {
            item { post?.let { PostView(it, true) } ?: Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                if (err.isBlank()) CircularProgressIndicator(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp)
                else Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(err, color = Color.White); TextButton({ tick++ }) { Text(L("Try again"), color = Color.White) } } } }
            items(said.size) { i -> val s = said[i]
                Row(Modifier.fillMaxWidth().padding(start = (14 + minOf(s.deep, 5) * 14).dp, end = 14.dp, top = 8.dp, bottom = 4.dp)) {
                    AsyncImage(s.pic.ifBlank { null }, null, Modifier.size(26.dp).clip(CircleShape).background(Color(0xFF1A1A1A)), contentScale = ContentScale.Crop)
                    Column(Modifier.padding(start = 10.dp)) { Text(s.name, color = Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold); Text(remember(s.text) { linked(s.text) }, color = Color.White, fontSize = 14.5.sp) }
                } }
        } }
    } }
}

/** Signs in to Bluesky with an app password, which its settings give out and can take back. */
@Composable
internal fun BskyLogin(done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }; var pw by remember { mutableStateOf("") }; var code by remember { mutableStateOf("") }; var ask by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    AlertDialog({ if (!busy) done() }, containerColor = Color.Black, title = { Text("Bluesky") }, text = { Column {
        Text(L("Make an app password in Bluesky: Settings, Privacy and security, App passwords."), color = Dim, fontSize = 13.sp)
        OutlinedTextField(name, { name = it.trim() }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text(L("Name or e-mail")) })
        OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text(L("App password")) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        if (ask) OutlinedTextField(code, { code = it.trim() }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text(L("Code from the e-mail")) })
        if (err.isNotBlank()) Text(err, Modifier.padding(top = 8.dp), color = Color.White, fontSize = 13.sp)
    } }, confirmButton = { TextButton({ busy = true; err = ""; scope.launch { try { Bsky.login(name, pw, code); done() } catch (e: Exception) { err = e.message ?: "Error"; if ("code" in err || "token" in err.lowercase()) ask = true } finally { busy = false } } }, enabled = !busy && name.isNotBlank() && pw.isNotBlank()) { Text(L("Sign in"), color = Color.White) } },
        dismissButton = { TextButton(done) { Text(L("Cancel"), color = Color.White) } })
}
