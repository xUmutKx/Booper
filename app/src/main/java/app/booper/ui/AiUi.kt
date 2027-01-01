package app.booper.ui

import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Code
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.MaterialTheme
import app.booper.data.Prefs
import app.booper.data.Account
import app.booper.engine.AiDrafts
import app.booper.engine.AiEars
import app.booper.engine.AiEars.Step
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.AiPlace
import app.booper.engine.AiRow
import app.booper.engine.AiTalk
import app.booper.engine.AiTurn
import app.booper.engine.ClaudeFile
import app.booper.data.Extra
import app.booper.engine.Engine
import app.booper.engine.PageAi
import app.booper.service.SyncService
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Card = Color.Black
private val Line = Color(0xFF232323)
private val Dim = Color(0xFF9A9A9E)
private val Bad = Color.White

/** The three assistants that have a screen of their own with an account. */
val aiSites = listOf(Network.CLAUDE_WEB, Network.CHATGPT_WEB, Network.GEMINI_WEB)
/** What stands under a conversation: the account where there is more than one, else simply the assistant's name. */
fun aiLabel(accId: String): String {
    val a = Store.account(accId) ?: return ""
    if (Store.accounts.value.count { it.network == a.network && it.enabled } < 2) return aiName(a.network)
    return a.name.substringAfter("· ").trim().takeIf { it.isNotBlank() && it != "account" } ?: aiName(a.network)
}
fun aiName(n: Network) = n.title.substringBefore(" ·")
private fun aiPrefs() = Engine.appContext().getSharedPreferences("booper", 0)
/** Whether assistants' conversations are also listed in the inbox. By default they live on the AI screens only. */
internal object AiInbox {
    private var held by mutableStateOf<Boolean?>(null)
    var show: Boolean
        get() = held ?: aiPrefs().getBoolean("aiInbox", false)
        set(v) { held = v; aiPrefs().edit().putBoolean("aiInbox", v).apply() }
    /** The list of all assistants stands in one part for each. */
    var parts: Boolean get() = app.booper.data.Extra.flag("ai_parts", true); set(v) = app.booper.data.Extra.set("ai_parts", v)
    private var pinned by mutableStateOf<Set<String>?>(null)
    /** Single conversations that stand in the inbox although the others stay on their own screens. */
    var kept: Set<String>
        get() = pinned ?: aiPrefs().getStringSet("kept", emptySet()).orEmpty().toSet()
        set(v) { pinned = v; aiPrefs().edit().putStringSet("kept", v).apply() }
    private fun path(kind: String, id: String) = if (kind == "code") "/code/session_" + id.removePrefix("cse_").removePrefix("session_") else "/chat/$id"
    fun inInbox(acc: String, kind: String, id: String) = "$acc|${path(kind, id)}" in kept
    fun listed(acc: String, id: String) = show || inInbox(acc, "code", id) || ClaudeJoin.of(acc, "code", id)?.let { inInbox(it.acc, "code", it.id) } == true
    fun flip(acc: String, kind: String, id: String, title: String) {
        val key = "$acc|${path(kind, id)}"
        if (key in kept) { kept = kept - key; return }
        kept = kept + key
        if (Store.chat(key) == null) Store.addChat(app.booper.data.Chat(acc, path(kind, id), title.ifBlank { "Claude" }, "", "", 0, null, false, false, System.currentTimeMillis()))
    }
    fun away(accountId: String): Boolean = !show && Store.account(accountId)?.network?.let { it.kind == app.booper.data.Kind.AI || it in aiSites } == true
}
fun aiScreen(n: Network, accId: String): Screen = if (n == Network.CLAUDE_WEB) Screen.Claude(accId) else Screen.Ai(accId)
fun aiHome(n: Network, accId: String): Screen { aiPrefs().edit().putString("aiLast_${n.id}", accId).apply(); return aiScreen(n, accId) }
/** The Claude account picked stays the one in use: it is kept for the next time, and the Claude page left underneath shows it too. */
internal fun keepClaude(accId: String) {
    val home = aiHome(Network.CLAUDE_WEB, accId)
    Nav.stack.indices.forEach { i -> if (Nav.stack[i] is Screen.Claude) Nav.stack[i] = home }
}
fun aiAccount(n: Network, l0: List<Account>): Account? { val l = l0.filter { it.network == n && it.enabled }; return l.firstOrNull { it.id == aiPrefs().getString("aiLast_${n.id}", "") } ?: l.firstOrNull { it.loggedIn } ?: l.firstOrNull() }

/** How one side of a conversation looks: Booper's own quiet look, or the bubbles of all other chats when that is chosen. */
internal class AiLook(val bubbles: Boolean, val back: Color, val ink: Color, val shape: androidx.compose.ui.graphics.Shape)
@Composable
internal fun aiLook(me: Boolean): AiLook {
    val s by Prefs.s.collectAsState()
    if (app.booper.data.Extra.flag("glass")) return AiLook(false, Color.Transparent, Color.White, RoundedCornerShape(22.dp))
    return if (s.aiBubbles) AiLook(true, (if (me) s.bubbleOut else s.bubbleIn).color(), (if (me) s.bubbleOutText else s.bubbleInText).color(), RoundedCornerShape(s.bubbleRadius.dp))
    else AiLook(false, if (app.booper.data.Extra.flag("ai_bg")) Color.Black.copy(alpha = 0.6f) else Color.Black, Color.White, RoundedCornerShape(22.dp))
}
/** The words around the bubbles are white: a light background would swallow them. */
@Composable
internal fun aiBack(): Color { val s by Prefs.s.collectAsState(); return if (!s.aiBubbles) Color.Black else (if (s.chatWallpaper != 0L) s.chatWallpaper.color() else MaterialTheme.colorScheme.background).let { if (it.luminance() < 0.3f) it else Color.Black } }
/** How the bridge writes the address of a file ChatGPT made. */
private const val MADE = "https://made.booper.invalid/"

@Composable
internal fun AiAnswer(text: String) {
    val look = aiLook(false)
    Box(Modifier.fillMaxWidth(if (look.bubbles) 0.94f else 1f).clip(look.shape).background(look.back).aiEdge(look).padding(horizontal = 14.dp, vertical = 10.dp)) { MarkdownText(text, color = look.ink) }
    PullCards(text)
}

/** A black bubble on black is told apart by its thin edge. */
@Composable
internal fun Modifier.aiEdge(look: AiLook): Modifier = if (look.bubbles) this else if (app.booper.data.Extra.flag("glass")) glassEdge(look.shape) else border(1.dp, Color(0xFF2A2A2A), look.shape)

@Composable
internal fun Modifier.aiAnimation(): Modifier {
    val kind = Prefs.s.collectAsState().value.bgAnim
    return if (app.booper.data.Extra.flag("ai_bg")) bgAnimation(if (kind == 0) 7 else kind) else this
}

/** One tap: the account used last, or the sign-in when there is none yet. */
fun openAi(n: Network, ctx: android.content.Context) {
    val a = aiAccount(n, Store.accounts.value)
    if (a == null) addAi(n, ctx) else if (!a.loggedIn) Nav.push(Screen.Login(a.id)) else Nav.push(aiHome(n, a.id))
}
fun addAi(n: Network, ctx: android.content.Context) {
    if (!Engine.multiProfile && Store.accounts.value.any { it.network == n }) { Toast.makeText(ctx, L("This phone's WebView can not keep two accounts of one network apart. Update Android System WebView."), Toast.LENGTH_LONG).show(); return }
    val a = Store.addAccount(n); Engine.ensure(a); SyncService.start(ctx)
    Nav.push(Screen.Login(a.id, fresh = true))
}

@Composable
private fun Round(icon: ImageVector, name: String, on: Boolean = false, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).clip(CircleShape).background(if (on) Color.White else Card).border(1.dp, Line, CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, name, Modifier.size(22.dp), tint = if (on) Color.Black else Color.White) }

@Composable private fun Head(t: String) = Text(t, Modifier.padding(start = 14.dp, top = 16.dp, bottom = 4.dp), color = Dim, fontSize = 13.5.sp)

@Composable
private fun Trouble(t: String, retry: () -> Unit, human: Boolean = false, web: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black).padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(t, Modifier.weight(1f), color = Bad, fontSize = 13.5.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
    if (human) Text(L("Open the check"), Modifier.padding(6.dp).clip(CircleShape).background(Color.White).clickable(onClick = web).padding(horizontal = 14.dp, vertical = 9.dp), color = Color.Black, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
    else { TextButton(retry) { Text(L("Try again"), color = Color.White) }; TextButton(web) { Text("Web", color = Color.White) } }
}
/** After the site's human check: asks again as soon as this screen is back. */
@Composable
private fun AfterCheck(app: PageAi, again: () -> Unit) {
    val there = Nav.top is Screen.Web
    LaunchedEffect(there) { if (!there && checking == app.accId) { checking = ""; app.passed(); again() } }
}
/** The page is loaded anew so that the check stands there, and shown. */
private fun openPage(app: PageAi, check: Boolean) {
    if (check) { checking = app.accId; Engine.reload(app.accId) }
    Nav.push(Screen.Web(app.accId))
}
/** The account whose human check is open on its page. */
private var checking = ""

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Below(onDismiss: () -> Unit, content: @Composable () -> Unit) = ModalBottomSheet(onDismiss, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(true)) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) { content() }
}

@Composable
private fun Entry(icon: ImageVector, t: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(22.dp), tint = Color.White); Spacer(Modifier.width(16.dp)); Text(t, color = Color.White, fontSize = 16.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Old chats, projects, gems and notebooks of a ChatGPT or Gemini account. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AiHome(accId: String) {
    val accounts by Store.accounts.collectAsState()
    val acc = accounts.firstOrNull { it.id == accId }
    if (acc == null) { LaunchedEffect(Unit) { Nav.pop() }; return }
    val app = remember(accId) { PageAi.of(accId) }
    val ctx = LocalContext.current
    var find by rememberSaveable { mutableStateOf<String?>(null) }
    var hits by remember { mutableStateOf<List<AiRow>?>(null) }
    var switch by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<AiRow?>(null) }
    var acting by remember { mutableStateOf<Pair<AiRow, String>?>(null) }
    val clip = LocalClipboardManager.current
    var project by remember { mutableStateOf<AiPlace?>(null) }
    LaunchedEffect(accId, acc.loggedIn) { while (acc.loggedIn) { val wait = 90_000 - app.age(); if (wait > 0 && app.rows.isNotEmpty()) delay(wait); app.run { app.load() }.join(); if (app.age() > 90_000) delay(90_000) } }
    LaunchedEffect(find) { val f = find.orEmpty().trim(); hits = null; if (f.length >= 2) { delay(450); hits = runCatching { app.find(f) }.getOrNull() } }
    BackHandler(find != null) { find = null }
    fun open(r: AiRow) = Nav.push(Screen.AiTalk(accId, r.id, r.title))
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Round(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) { Nav.pop() }
            Spacer(Modifier.weight(1f))
            Round(Icons.Outlined.Search, L("Search"), find != null) { find = if (find == null) "" else null }
            if (acc.network == Network.CHATGPT_WEB) {
                Round(Icons.Outlined.Code, "Codex") { Nav.push(Screen.Codex(accId)) }
                Round(Icons.Outlined.SmartToy, "Dot") { Nav.push(Screen.Dot(accId)) }
                Round(Icons.Outlined.DataUsage, L("Usage")) { Nav.push(Screen.CodexUse(accId)) }
            }
            Round(Icons.Outlined.Forum, L("All AI chats")) { Nav.push(Screen.AiAll) }
        }
        find?.let { f -> OutlinedTextField(f, { find = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp), singleLine = true, placeholder = { Text(L("Search")) }, shape = RoundedCornerShape(24.dp)) }
            ?: Row(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp)).clickable { switch = true }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f, false)) {
                    Text(app.name, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    val who = acc.name.substringAfter("· ", "").takeIf { it.isNotBlank() && it != "account" } ?: acc.name
                    if (accounts.count { it.network == acc.network && it.enabled } > 1) Text(who, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Outlined.ExpandMore, L("Accounts"), Modifier.padding(start = 8.dp).size(24.dp), tint = Dim)
            }
        if (!acc.loggedIn) Trouble(L("Login required"), { Engine.reload(accId) }) { Nav.push(Screen.Login(accId)) }
        else if (app.problem.isNotBlank()) Trouble(app.problem, { app.run { app.load() } }, app.problem == app.human) { openPage(app, app.problem == app.human) }
        AfterCheck(app) { app.run { app.load() } }
        val list = rememberLazyListState()
        val q = find.orEmpty().trim()
        val rows = if (q.isEmpty()) app.rows else (app.rows.filter { it.title.contains(q, true) } + hits.orEmpty()).distinctBy { it.id }
        // further ones come when the person has scrolled to the end, one part at a time. The end is measured on a list
        // that already holds what came last: otherwise one part calls the next until the whole history is loaded
        LaunchedEffect(app, q.isEmpty()) {
            if (q.isEmpty()) androidx.compose.runtime.snapshotFlow {
                val i = list.layoutInfo
                app.more && !app.busy && i.totalItemsCount > app.rows.size && (list.firstVisibleItemIndex > 0 || !list.canScrollForward) && (i.visibleItemsInfo.lastOrNull()?.index ?: 0) >= i.totalItemsCount - 4
            }.collect { if (it) { app.run { app.next() }.join(); if (app.problem.isNotBlank()) delay(15_000) } }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
            if (q.isEmpty()) {
                item { Entry(Icons.Outlined.Edit, L("New chat")) { Nav.push(Screen.AiTalk(accId, "", "")) } }
                if (app.gem && app.places.none { it.kind == "notebook" }) item { Entry(Icons.Outlined.AutoStories, "Gemini Notebook") { Nav.push(Screen.Notebooks(accId)) } }
                items(app.places.filter { it.kind == "page" }, key = { "w" + it.path }) { p -> Entry(if ("image" in p.path || "video" in p.path) Icons.Outlined.Image else Icons.Outlined.AutoAwesome, p.title) { Engine.openPage(accId, p.path); Nav.push(Screen.Web(accId, p.title)) } }
                listOf(Triple("project", L("Projects"), Icons.Outlined.Folder), Triple("notebook", L("Notebooks"), Icons.Outlined.AutoStories), Triple("gem", "Gems", Icons.Outlined.AutoAwesome)).forEach { (k, n, i) ->
                    val l = app.places.filter { it.kind == k }
                    if (l.isNotEmpty()) { item { Head(n) }; items(l, key = { "p" + it.path }) { p -> Entry(i, p.title) {
                        if (k == "project") project = p
                        else if (k == "notebook") {
                            // a notebook has its sources and studio too: it opens whole
                            val id = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}").find(p.path)?.value
                            Nav.push(if (id != null) Screen.Notebook(accId, id, p.title) else Screen.Notebooks(accId))
                        } else Nav.push(Screen.AiTalk(accId, "", p.title, p.path))
                    } } }
                }
                if (rows.isNotEmpty()) item { Head(L("Chats")) }
            }
            items(rows, key = { it.id }) { r ->
                LiftRow(menu?.id == r.id, menu != null && menu?.id != r.id, { menu = null }, {
                    LiftAction(Icons.Outlined.Edit, L("Rename")) { acting = r to "rename"; menu = null }
                    LiftAction(Icons.Outlined.Link, L("Copy link")) { clip.setText(AnnotatedString(app.link(r.id))); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show(); menu = null }
                    LiftAction(Icons.Outlined.Delete, L("Delete"), Color(0xFFFF6B6B)) { acting = r to "delete"; menu = null }
                }) { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).combinedClickable(onLongClick = { menu = r }) { if (menu != null) menu = null else open(r) }.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(r.title.ifBlank { L("New chat") }, Modifier.weight(1f), color = Color.White, fontSize = 16.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (r.star) Icon(Icons.Outlined.PushPin, null, Modifier.padding(start = 8.dp).size(16.dp), tint = Dim)
                    if (r.at > 0) Text(stamp(r.at), Modifier.padding(start = 10.dp), color = Dim, fontSize = 12.sp)
                } }
            }
            if (rows.isEmpty() || app.busy) item { Box(Modifier.fillMaxWidth().padding(if (rows.isEmpty()) 48.dp else 14.dp), contentAlignment = Alignment.Center) {
                if (app.busy || (q.length >= 2 && hits == null && acc.loggedIn)) WaitRing(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp) else if (app.problem.isBlank()) Text(L("Nothing here yet"), color = Dim)
            } }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).clip(RoundedCornerShape(30.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(30.dp)).clickable { Nav.push(Screen.AiTalk(accId, "", "")) }.padding(horizontal = 18.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Add, null, tint = Color.White); Spacer(Modifier.width(12.dp)); Text(L("Ask %s").format(app.name), color = Dim, fontSize = 16.sp)
        }
    }
    if (switch) AiAccounts(acc.network, accId) { switch = false }
    acting?.let { (r, what) -> RowSheet(app, r, what) { acting = null } }
    project?.let { p ->
        var l by remember(p) { mutableStateOf<List<AiRow>?>(null) }
        LaunchedEffect(p) { l = runCatching { app.inside(p) }.getOrDefault(emptyList()) }
        Below({ project = null }) {
            Text(p.title, Modifier.padding(horizontal = 24.dp, vertical = 6.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            MenuRow(Icons.Outlined.Edit, L("New chat")) { project = null; Nav.push(Screen.AiTalk(accId, "", p.title, p.path)) }
            if (l == null) Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { WaitRing(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp) }
            l?.forEach { r -> MenuRow(Icons.Outlined.Description, r.title.ifBlank { L("New chat") }) { project = null; open(r) } }
        }
    }
}

/** Whether an assistant at work stands at the top of the screen. */
@Composable
internal fun AiLiveRows() {
    val ctx = LocalContext.current; val front by Engine.front.collectAsState(); val live = app.booper.engine.AiLive
    val may = remember(front) { live.allowed(ctx) }
    SwitchRow(Icons.Outlined.Notifications, L("Show at the top while it works"), L("A small live notification, also over other apps, until the answer is there"), live.on) { live.on = it }
    if (live.on) SwitchRow(Icons.Outlined.Checklist, L("Also what it is doing"), L("The current step stands in the notification"), live.steps) { live.steps = it }
    var paint by remember { mutableStateOf(false) }; var tint by remember { mutableStateOf(live.color) }
    if (live.on) MenuRow(Icons.Outlined.Brush, L("Color at the top"), trailing = { Box(Modifier.size(26.dp).clip(CircleShape).background(if (tint == 0L) Color.Transparent else Color(tint.toInt())).border(1.dp, Color(0xFF6A6A6E), CircleShape)) }) { paint = true }
    if (paint) ColorPickDialog(L("Color at the top"), tint, { paint = false }) { live.color = it; tint = it; paint = false }
    if (live.on && may == false) MenuRow(Icons.Outlined.OpenInBrowser, L("Allow live notifications"), L("Android does not show Booper at the top yet")) { live.settings(ctx) }
}

/** The accounts of one assistant: change, add, sign in again; and how its conversations look. */
@Composable
internal fun AiAccounts(n: Network, accId: String, moving: () -> Unit = {}, home: (String) -> Screen = { aiHome(n, it) }, done: () -> Unit) {
    val accounts by Store.accounts.collectAsState(); val s by Prefs.s.collectAsState(); val ctx = LocalContext.current
    Below(done) {
        // the accounts stand side by side as pictures; a tap changes over, a long press changes picture and name
        var naming by remember { mutableStateOf<String?>(null) }
        AccountEditor(naming) { naming = null }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
            @Composable fun One(t: String, on: Boolean, click: () -> Unit, long: (() -> Unit)? = null, face: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) =
                Column(Modifier.width(76.dp).clip(RoundedCornerShape(18.dp)).combinedClickable(onLongClick = long, onClick = click).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).border(2.dp, if (on) Color.White else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) { face() }
                    Text(t, Modifier.padding(top = 6.dp), color = if (on) Color.White else Color(0xFF9A9A9E), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            accounts.filter { it.network == n }.forEach { a ->
                One(if (a.loggedIn) a.name.substringAfterLast(" · ") else L("Login required"), a.id == accId, { done(); if (a.id != accId) { moving(); Nav.replace(home(a.id)) } }, { naming = a.id }) {
                    AccountFace(a.id, 56); NetBadge(n, Modifier.align(Alignment.BottomEnd), 20.dp)
                }
            }
            One(L("Add"), false, { done(); addAi(n, ctx) }) { Box(Modifier.size(56.dp).clip(CircleShape).background(Color(0xFF1C1C1E)), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.PersonAdd, L("Add another account"), tint = Color.White) } }
        }
        SwitchRow(Icons.Outlined.ChatBubbleOutline, L("Look like a normal chat"), L("Bubbles in your colors instead of its own look"), s.aiBubbles) { v -> Prefs.update { it.copy(aiBubbles = v) } }
        AiLiveRows()
        MenuRow(Icons.Outlined.OpenInBrowser, L("Login / connection")) { done(); Nav.push(Screen.Login(accId)) }
        MenuRow(Icons.Outlined.Refresh, L("Reconnect")) { done(); Engine.reload(accId) }
    }
}


@Composable
private fun RowSheet(app: PageAi, r: AiRow, start: String = "", page: (() -> Unit)? = null, done: () -> Unit) {
    var edit by remember { mutableStateOf(start == "rename") }; var sure by remember { mutableStateOf(start == "delete") }; var t by remember { mutableStateOf(r.title) }
    val clip = LocalClipboardManager.current; val ctx = LocalContext.current
    if (edit) AlertDialog(done, containerColor = Color.Black, title = { Text(L("Rename")) }, text = { OutlinedTextField(t, { t = it }, singleLine = true) },
        confirmButton = { TextButton({ app.run { app.rename(r, t.trim()) }; done() }, enabled = t.isNotBlank()) { Text(L("Save")) } }, dismissButton = { TextButton(done) { Text(L("Cancel")) } })
    else if (sure) AlertDialog(done, containerColor = Color.Black, title = { Text(L("Delete this conversation?")) }, text = { Text(L("It is deleted from your %s account too.").format(app.name)) },
        confirmButton = { TextButton({ app.run { app.delete(r) }; done() }) { Text(L("Delete")) } }, dismissButton = { TextButton(done) { Text(L("Cancel")) } })
    else Below(done) {
        MenuRow(Icons.Outlined.Edit, L("Rename")) { edit = true }
        if (page != null) MenuRow(Icons.Outlined.TravelExplore, L("Open on %s's own page").format(app.name)) { page() }
        MenuRow(Icons.Outlined.Link, L("Copy link")) { clip.setText(AnnotatedString(app.link(r.id))); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show(); done() }
        MenuRow(Icons.Outlined.Delete, L("Delete")) { sure = true }
    }
}

/** One conversation with ChatGPT or Gemini. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AiTalkScreen(accId: String, id: String, title: String, path: String = "", temp: Boolean = false, chatKey: String = "", no: Long = 0) {
    val app = remember(accId) { PageAi.of(accId) }
    val t = remember(accId, id, path, temp, no) { app.talk(id, title, path, temp, no) }
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val keys = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { if (id.isEmpty()) { kotlinx.coroutines.delay(350); runCatching { keys.requestFocus() } } }
    DisposableEffect(t) { t.open(); if (chatKey.isNotEmpty()) Engine.seen(chatKey); onDispose { t.close() } }
    val draft = if (temp) "" else "ai|$accId|" + id.ifEmpty { "new$path" }
    var text by rememberSaveable(id, path, no) { mutableStateOf(if (draft.isEmpty()) "" else AiDrafts.text(draft)) }
    val files = remember(draft) { mutableStateListOf<ClaudeFile>().apply { if (draft.isNotEmpty()) addAll(AiDrafts.files(draft)) } }
    var sent: () -> Unit = {}
    KeepDraft(draft, text, files)
    var later by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { l -> scope.launch(Dispatchers.IO) { l.take(10).forEach { u -> val f = readFile(ctx, u); withContext(Dispatchers.Main) { if (f != null) files += f else Toast.makeText(ctx, L("Could not read the file"), Toast.LENGTH_SHORT).show() } } } }
    fun attach(l: List<android.net.Uri>) { scope.launch(Dispatchers.IO) { l.take(10).forEach { u -> val f = runCatching { readFile(ctx, u) }.getOrNull(); withContext(Dispatchers.Main) { if (f != null) files += f else Toast.makeText(ctx, L("Could not read the file"), Toast.LENGTH_SHORT).show() } } } }
    var plus by remember { mutableStateOf(false) }
    val aside = rememberKeyboardAside(keys); val taken = remember(draft) { Taken() }
    androidx.activity.compose.BackHandler(plus) { plus = false }
    // something shared from another app waits in the box until it is sent
    LaunchedEffect(Unit) {
        val sh = Ui.share ?: return@LaunchedEffect
        Ui.share = null
        if (sh.text.isNotBlank()) text = sh.text
        sh.uris.take(10).forEach { u -> withContext(Dispatchers.IO) { runCatching { readFile(ctx, u) }.getOrNull() }?.let { files.add(it) } }
    }
    // ---------- speaking
    val ears = AiEars; val place = "ai|$accId|$id|$path|$no"; val heard = ears.place == place
    var tongue by remember { mutableStateOf(false) }; var both by remember { mutableStateOf(false) }
    // the phone may be set to English while its owner speaks what the SIM's country speaks
    fun spoken(): String = Extra.text("claude_voice").ifBlank {
        val sim = (ctx.getSystemService(android.content.Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager)?.simCountryIso.orEmpty().lowercase()
        if (sim == "tr") "tr" else java.util.Locale.getDefault().language }.let { mapOf("tr" to "tr-TR", "en" to "en-US", "de" to "de-DE", "fr" to "fr-FR", "es" to "es-ES")[it] ?: it }
    fun wrong(m: String) { Toast.makeText(ctx, m, Toast.LENGTH_LONG).show() }
    fun listen() { if (!ears.can()) wrong(L("This phone has no speech recognition")) else if (both) { keyboard?.hide(); ears.talk(place, spoken(), t, ::wrong) } else ears.write(place, spoken(), text, { x -> text = x; if (draft.isNotEmpty()) AiDrafts.setText(draft, x) }, ::wrong) }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) listen() else micBlocked(ctx) }
    fun speak(talk: Boolean) { both = talk; if (micFree(ctx)) listen() else allow.launch(android.Manifest.permission.RECORD_AUDIO) }
    DisposableEffect(place) { onDispose { if (ears.place == place) ears.stop() } }
    if (tongue) androidx.compose.material3.AlertDialog({ tongue = false }, containerColor = Color.Black, confirmButton = {}, title = { Text(L("Language you speak")) }, text = {
        Column { listOf("tr" to "Türkçe", "en" to "English", "de" to "Deutsch", "fr" to "Français", "es" to "Español").forEach { (code, name) ->
            Text((if (spoken().startsWith(code)) "✓ " else "") + name, Modifier.fillMaxWidth().clickable { Extra.put("claude_voice", code); tongue = false }.padding(vertical = 12.dp), color = Color.White, fontSize = 16.sp) } }
    })
    val list = rememberLazyListState()
    val outside = LocalLink.current
    val follow: (String) -> Unit = { u ->
        if (u.startsWith(MADE)) { val name = android.net.Uri.parse(u).getQueryParameter("p").orEmpty().substringAfterLast('/').ifBlank { "file" }
            Toast.makeText(ctx, L("Downloading…") + " " + name, Toast.LENGTH_SHORT).show()
            Brings.keep(ctx, u, name) { Brings.once(java.io.File(ctx.cacheDir, "media/ai/" + Engine.hash(accId + u) + "/" + name.takeLast(80))) { app.made(u) } } }
        else if (outside != null) outside(u) else runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) } }
    androidx.compose.runtime.CompositionLocalProvider(LocalLink provides follow) {
    Column(Modifier.fillMaxSize().background(aiBack()).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Round(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) { Nav.pop() }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(if (temp) L("Temporary chat") else t.title.ifBlank { if (t.fresh) L("New chat") else app.name }, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (temp) L("Not kept, gone when you leave") else aiLabel(accId), color = Dim, fontSize = 12.sp, maxLines = 1)
            }
            // only a chat that has not begun can be made a temporary one
            if (t.fresh && id.isEmpty() && path.isEmpty()) Round(Icons.Outlined.VisibilityOff, L("Temporary chat"), temp) { Nav.push(Screen.PrivateAsk) }
            if (!t.fresh) Round(Icons.Outlined.Edit, L("New chat")) { Nav.replace(Screen.AiTalk(accId, "", "", temp = false)) }
            if (t.id.isNotEmpty() && !temp) Round(Icons.Outlined.MoreVert, L("Info")) { sheet = "row" }
        }
        if (t.problem.isNotBlank()) Trouble(t.problem, { t.retryOpen() }, t.problem == app.human) { openPage(app, t.problem == app.human) }
        AfterCheck(app) { t.retryOpen() }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val shown = t.items
            val toEnd = stickToEnd(list, listOf(shown.size, shown.lastOrNull(), t.working))
            sent = toEnd
            LazyColumn(Modifier.fillMaxSize().aiAnimation().then(toEnd.still), state = list, reverseLayout = true, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (t.working && !t.drawing && shown.lastOrNull()?.let { it.me || (it.text.isBlank() && it.images.isEmpty() && it.cards.isEmpty()) } != false) item(key = "doing") { Row(verticalAlignment = Alignment.CenterVertically) { WaitRing(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text(L("Thinking…"), color = Dim, fontSize = 14.5.sp) } }
                if (t.drawing) item(key = "drawing") { Row(verticalAlignment = Alignment.CenterVertically) { WaitRing(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text(L("The picture is being made…"), color = Dim, fontSize = 14.5.sp) } }
                if (t.asks.isNotEmpty() && !t.working) item(key = "asks") { AsksCard(t) }
                if (t.quiz != null) item(key = "quiz") { QuizCard(t) }
                items(shown.indices.reversed().filter { i -> shown[i].let { it.waiting || !AiGone.has(accId + t.id, it.id, it.text) } }, key = { it }) { i -> shown.getOrNull(i)?.let { TurnView(t, it, { l -> text = if (text.isBlank()) it.text else it.text + "\n" + text; files.addAll(l) }) { q -> text = quoted(q, text) } } }
                if (app.gem && t.id.isNotEmpty() && shown.size >= 8) item(key = "older") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextButton({ t.older() }, enabled = !t.loading && !t.working) { Text(L("Earlier messages"), color = Dim) } } }
                if (shown.isEmpty()) item(key = "none") { Box(Modifier.fillMaxWidth().padding(vertical = 70.dp), contentAlignment = Alignment.Center) {
                    if (t.loading) WaitRing(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp) else if (t.problem.isBlank()) Text(if (temp) L("This chat stays out of your history") else L("What can I help with?"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                } }
            }
            if (!toEnd.follow) Box(Modifier.align(Alignment.BottomCenter).padding(8.dp)) { Round(Icons.Outlined.ArrowDownward, L("To the end")) { scope.launch { list.animateScrollToItem(0) } } }
        }
        AiPickBar { l -> text = l.joinToString("") { quoted(it, "") } + text }
        if (heard && ears.step != Step.OFF) Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Listening(when (ears.step) { Step.THINK -> ears.words.ifBlank { L("Thinking…") }; Step.SPEAK -> L("Speaking…"); Step.LISTEN -> ears.words; else -> "" }) }
            if (ears.step == Step.SPEAK) TextButton({ ears.hush() }) { Text(L("My turn"), color = Color.White) }
            if (ears.step != Step.WRITE) TextButton({ ears.stop() }) { Text(L("End"), color = Color.White) }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(28.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(28.dp)).padding(8.dp)) {
            if (files.isNotEmpty() || t.tool.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (t.tool.isNotEmpty()) Chip(t.tool) { t.tool = "" }
                files.toList().forEach { f -> FileThumb(f, 72, remove = { files.remove(f) }, all = files.toList()) }
            }
            PasteTarget({ u, _ -> attach(listOf(u)) }, Modifier.fillMaxWidth()) {
                // typing by hand ends the listening, which would write over it
                BasicTextField(text, { if (ears.place == place && ears.step == Step.WRITE) ears.stop(); text = it }, Modifier.focusRequester(keys).fillMaxWidth().heightIn(min = 26.dp, max = 190.dp).padding(horizontal = 12.dp, vertical = 8.dp), textStyle = TextStyle(color = Color.White, fontSize = 16.5.sp, lineHeight = 22.sp), cursorBrush = SolidColor(Color.White),
                    decorationBox = { inner -> Box { if (text.isEmpty()) Text(L("Ask %s").format(app.name), color = Dim, fontSize = 16.5.sp); inner() } })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Round(if (plus) Icons.Outlined.Close else Icons.Outlined.Add, L("Attach"), plus) {
                    if (Extra.flag("aiFiles")) sheet = "plus" else { plus = !plus; if (plus) aside.hide() else aside.back() }
                }
                val on = app.models.firstOrNull { it.id == t.model } ?: app.models.firstOrNull { it.on }
                Box(Modifier.weight(1f)) { if (app.models.isNotEmpty()) Row(Modifier.height(44.dp).clip(CircleShape).background(Color(0xFF161616)).clickable { sheet = "model" }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Tune, null, Modifier.size(17.dp), tint = Dim); Spacer(Modifier.width(8.dp)); Text(on?.name ?: L("Model"), color = Color.White, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } }
                val can = (text.isNotBlank() || files.isNotEmpty()) && !t.working && !t.loading
                val writes = heard && ears.step == Step.WRITE
                // tap to speak and tap again to end; a long press chooses the language
                Box(Modifier.size(44.dp).clip(CircleShape).background(if (writes) Color(0xFFE5484D) else Color(0xFF161616)).combinedClickable(onLongClick = { tongue = true }) { if (writes) ears.stop() else speak(false) },
                    contentAlignment = Alignment.Center) { Icon(if (writes) Icons.Outlined.Stop else Icons.Outlined.Mic, L("Speak"), tint = Color.White) }
                if (t.working) StopTwice { if (heard) ears.stop(); t.stop() }
                // with nothing written the button begins a talk
                if (!t.working && text.isBlank() && files.isEmpty()) Round(Icons.Outlined.GraphicEq, L("Talk with %s").format(app.name), heard && !writes) { if (heard && !writes) ears.stop() else speak(true) }
                else if (!t.working || text.isNotBlank()) Box(Modifier.size(44.dp).clip(CircleShape).background(if (can) Color.White else Color(0xFF1E1E1E)).combinedClickable(onLongClick = { later = true }) {
                    if (writes) ears.stop()
                    if (can && t.send(text.trim(), files.toList())) { text = ""; files.clear(); if (plus) { plus = false; aside.back() }; sent(); scope.launch { list.scrollToItem(0) } }
                }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ArrowUpward, L("Send"), tint = if (can) Color.Black else Dim) }
            }
        }
        AsideRoom(aside, plus, true) { AttachPanel(files, taken, aside, scope, { u -> listOfNotNull(readFile(ctx, u)) }, { pick.launch("*/*") }, { plus = false; aside.back() }) { sheet = "plus" } }
    }
    }
    if (later) AiScheduleSheet(AiTarget(accId, false, "", t.id, "", t.title), text, files.toList(), { text = ""; files.clear() }) { later = false }
    when (sheet) {
        "plus" -> Below({ sheet = "" }) {
            MenuRow(Icons.Outlined.Image, L("Photos")) { sheet = ""; pick.launch("image/*") }
            MenuRow(Icons.Outlined.Description, L("File")) { sheet = ""; pick.launch("*/*") }
            MenuRow(Icons.Outlined.ContentPaste, L("Paste")) { sheet = ""; clipFiles(ctx).let { if (it.isEmpty()) Toast.makeText(ctx, L("No photo or file is copied"), Toast.LENGTH_SHORT).show() else attach(it) } }
            // the page lists its ways of answering among its tools: those are chosen with the model button
            val tools = app.tools.filter { n -> n !in listOf("Auto", "Everyday help", "Deeper analysis", "Code & complex work", "Thinking level") && app.models.none { it.name == n } }
            if (app.gem) MenuRow(Icons.Outlined.AutoStories, "Gemini Notebook") { sheet = ""; Nav.push(Screen.Notebooks(accId)) }
            if (tools.isNotEmpty()) Head(L("Tools"))
            tools.forEach { n -> MenuRow(toolIcon(n), n) { sheet = ""; t.tool = n } }
        }
        "model" -> Below({ sheet = "" }) {
            Text(L("Model"), Modifier.padding(horizontal = 24.dp, vertical = 6.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (app.models.isEmpty()) Text(L("The page has not named its models yet"), Modifier.padding(24.dp), color = Dim)
            app.models.forEach { m -> val on = m.id == t.model || (t.model.isEmpty() && m.on)
                Row(Modifier.fillMaxWidth().clickable { if (!t.working) t.useModel(m); sheet = "" }.padding(horizontal = 24.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(m.name, fontSize = 16.sp); if (m.about.isNotBlank()) Text(m.about, color = Dim, fontSize = 13.sp) }
                    if (on) Icon(Icons.Outlined.Check, null, tint = Color.White)
                } }
        }
        "row" -> RowSheet(app, AiRow(t.id, t.title, 0, false), page = { sheet = ""; t.showCard("", -1) { Nav.push(Screen.Web(accId, t.title.ifBlank { app.name })) } }) { sheet = "" }
    }
}

@Composable
private fun Chip(t: String, onClick: () -> Unit) = Row(Modifier.clip(CircleShape).background(Color(0xFF1E1E1E)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(t, Modifier.widthIn(max = 180.dp), color = Color.White, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Spacer(Modifier.width(6.dp)); Icon(Icons.Outlined.Close, L("Remove"), Modifier.size(15.dp), tint = Dim)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TurnView(t: AiTalk, x: AiTurn, back: (List<ClaudeFile>) -> Unit, quote: (String) -> Unit) {
    val clip = LocalClipboardManager.current; val ctx = LocalContext.current
    val v by Engine.mediaVersion.collectAsState()
    fun copy(s: String) { clip.setText(AnnotatedString(s)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show() }
    @Composable fun pictures(most: androidx.compose.ui.unit.Dp) = x.images.forEachIndexed { i, s ->
        val f = if (v >= 0) Engine.mediaFile(s) else null
        if (f != null || s.startsWith("http")) AsyncImage(f ?: s, null, Modifier.padding(vertical = 4.dp).widthIn(max = most).heightIn(max = 420.dp).clip(RoundedCornerShape(16.dp)).clickable { Nav.push(Screen.Gallery(x.images.map { GalleryItem(it, false) }, i)) }, contentScale = ContentScale.Fit)
        else if (s.startsWith("bm:")) {
            // it is on its way; after a while a tap asks for it again
            var slow by remember(s) { mutableStateOf(false) }
            LaunchedEffect(s) { kotlinx.coroutines.delay(45_000); slow = true }
            Box(Modifier.padding(vertical = 4.dp).size(minOf(most, 260.dp)).clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(16.dp)).clickable(enabled = slow) { slow = false; t.retryOpen() }, contentAlignment = Alignment.Center) {
                if (slow) Text(L("Try again"), color = Dim, fontSize = 14.sp) else WaitRing(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            }
        }
    }
    if (x.me) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        pictures(220.dp)
        val look = aiLook(true)
        // what was attached, shown from the phone's own copy where the page has no picture of it
        val own by produceState(emptyList<ClaudeFile>(), x.text, x.files) { value = withContext(Dispatchers.IO) { app.booper.engine.AiSent.of(t.app.accId, x.text, x.files) } }
        val shownFiles = if (x.images.isEmpty()) own else own.filter { !it.mime.startsWith("image/") }
        if (shownFiles.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { shownFiles.forEach { f -> val up = t.onWay == x.id && t.upload >= 0f; FileThumb(f, 108, remove = if (up) ({ t.takeBack(x)?.let(back) }) else null, progress = if (up) t.upload else null) } }
        AiHold(x.text, t.app.accId + "|ai", quote, Modifier.widthIn(max = 320.dp).clip(look.shape).background(look.back).aiEdge(look).graphicsLayer { alpha = if (x.waiting) 0.6f else 1f }.padding(horizontal = 16.dp, vertical = 11.dp), mine = true, remove = { AiGone.add(t.app.accId + t.id, x.id, x.text) }) {
            x.files.filter { n -> own.none { it.name == n } }.forEach { f -> Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.Description, null, Modifier.size(15.dp), tint = Dim); Spacer(Modifier.width(6.dp)); Text(f, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
            var all by remember(x.id) { mutableStateOf(false) }; var cut by remember(x.id) { mutableStateOf(false) }
            if (x.text.isNotBlank()) Text(x.text, color = look.ink, fontSize = 16.sp, lineHeight = 22.sp, maxLines = if (all) Int.MAX_VALUE else 14, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!all) cut = it.hasVisualOverflow })
            if (!all && cut) Text(L("Show more"), Modifier.clickable { all = true }.padding(top = 6.dp), color = Dim, fontSize = 14.sp)
        }
        if (t.onWay == x.id) Row(verticalAlignment = Alignment.CenterVertically) {
            if (t.upload in 0f..0.999f) WaitRing({ t.upload }, Modifier.size(13.dp), color = Color.White, strokeWidth = 2.dp, trackColor = Line) else WaitRing(Modifier.size(13.dp), color = Dim, strokeWidth = 1.5.dp)
            Text(if (t.upload < 0) L("Sending…") else L("Uploading files…") + (if (t.upload in 0.01f..0.999f) " ${(t.upload * 100).toInt()}%" else ""), Modifier.padding(start = 7.dp, end = 4.dp), color = Dim, fontSize = 12.sp)
            TextButton({ t.takeBack(x)?.let(back) }) { Text(L("Cancel"), color = Color.White) }
        }
        if (x.failed) Row(verticalAlignment = Alignment.CenterVertically) { Text(L("Not sent"), color = Bad, fontSize = 13.sp); if (x.files.isEmpty()) TextButton({ t.again(x) }) { Text(L("Try again"), color = Color.White) } }
    } else Column(Modifier.fillMaxWidth()) {
        if (x.text.isNotBlank()) AiHold(x.text, t.app.accId + "|ai", quote, remove = { AiGone.add(t.app.accId + t.id, x.id, x.text) }) { AiAnswer(x.text) }
        pictures(420.dp)
        // quizzes, canvases and the like live on the page: a card opens it right there
        val bare = x.text.isBlank() && x.images.isEmpty() && x.cards.isEmpty() && !x.live && !(t.working && t.items.lastOrNull()?.id == x.id)
        (if (bare) listOf("") else x.cards).forEachIndexed { i, name ->
            Row(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).clickable(enabled = !t.loading) { t.showCard(x.id, if (bare) -1 else i) { Nav.push(Screen.Web(t.app.accId, name.ifBlank { t.app.name })) } }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(22.dp), tint = Color.White); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name.ifBlank { L("Interactive answer") }, color = Color.White, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(L("Opens on %s's own page").format(t.app.name), color = Dim, fontSize = 12.5.sp)
                }
                if (t.loading) WaitRing(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            }
        }
    }
}

private fun toolIcon(n: String): ImageVector = n.lowercase().let { s ->
    when {
        "image" in s || "görsel" in s -> Icons.Outlined.Image
        "video" in s -> Icons.Outlined.Movie
        "music" in s || "müzik" in s -> Icons.Outlined.MusicNote
        "canvas" in s -> Icons.Outlined.Brush
        "research" in s || "araştır" in s -> Icons.Outlined.TravelExplore
        "search" in s || "google" in s -> Icons.Outlined.Search
        "learn" in s || "öğren" in s -> Icons.Outlined.School
        else -> Icons.Outlined.AutoAwesome
    }
}

/** Stops only on a second tap soon after the first: one that slipped would throw away the answer. */
@Composable
internal fun StopTwice(stop: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(2500); armed = false } }
    val ctx = LocalContext.current
    Box(Modifier.size(44.dp).clip(CircleShape).background(if (armed) Color(0xFFE5484D) else Card).border(1.dp, Line, CircleShape).clickable {
        if (armed) { armed = false; stop() } else { armed = true; Toast.makeText(ctx, L("Tap again to stop"), Toast.LENGTH_SHORT).show() }
    }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Stop, L("Stop"), tint = Color.White) }
}
