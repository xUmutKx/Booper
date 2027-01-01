package app.booper.ui

import androidx.compose.material.icons.outlined.MoreTime
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Info
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Schedule
import app.booper.data.Extra
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Forum
import app.booper.data.Network
import androidx.compose.material.icons.outlined.VisibilityOff
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import app.booper.engine.AiDrafts
import app.booper.engine.AiQueue
import app.booper.engine.Duet
import app.booper.engine.Net
import app.booper.engine.isPicture
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Difference
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Store
import app.booper.engine.ClaudeApp
import app.booper.engine.ClaudeFile
import app.booper.engine.ClaudeItem
import app.booper.engine.ClaudeModel
import app.booper.engine.ClaudeOption
import app.booper.engine.ClaudeRepo
import app.booper.engine.ClaudeRow
import app.booper.engine.ClaudeStep
import app.booper.engine.ClaudeTalk
import app.booper.engine.Engine
import app.booper.engine.Safe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Card = Color.Black
/** The Claude screens are white and black; their colours come back with a switch in Usage. */
internal fun tone(c: Long): Color = if (app.booper.data.Extra.flag("claude_colors")) Color(c) else Color.White
private val Line = Color(0xFF232323)
private val Dim = Color(0xFF9A9A9E)
private val Clay get() = tone(0xFFD97757)
private val Plus get() = tone(0xFF3FCB6B)
private val Minus get() = tone(0xFFFF5C6E)
private val Warn get() = tone(0xFFFFB31A)
private val Blue get() = tone(0xFF2F86EA)

internal fun claudePath(id: String): Pair<String, String>? = when {
    id.startsWith("/chat/") -> "chat" to id.removePrefix("/chat/").substringBefore('/').substringBefore('?')
    id.startsWith("/code/session_") || id.startsWith("/code/cse_") -> "code" to id.removePrefix("/code/").substringBefore('/').substringBefore('?')
    id.startsWith("/duet/chan_") -> "duet" to id.removePrefix("/duet/")
    else -> null
}

@Composable
private fun Round(icon: ImageVector, name: String, on: Boolean = false, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).clip(CircleShape).background(if (on) Color.White else Card).border(1.dp, Line, CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, name, Modifier.size(22.dp), tint = if (on) Color.Black else Color.White) }

@Composable
private fun Beat(color: Color = Clay) {
    val ms by ticking()
    Box(Modifier.size(9.dp).graphicsLayer { alpha = 0.65f - 0.35f * kotlin.math.cos(ms / 700f * Math.PI.toFloat()) }.background(color, CircleShape))
}

@Composable
private fun StateDot(state: String, unread: Boolean) = when {
    state == "working" -> Beat()
    state == "blocked" -> Box(Modifier.size(9.dp).background(Warn, CircleShape))
    state == "failed" -> Box(Modifier.size(9.dp).background(Minus, CircleShape))
    unread || state == "review_ready" -> Box(Modifier.size(9.dp).background(Blue, CircleShape))
    else -> Unit
}

internal fun whenResets(t: Long) = if (t <= 0) "" else L("Resets") + " " + java.text.SimpleDateFormat(if (t - System.currentTimeMillis() < 20 * 3600_000L) "HH:mm" else "EEE HH:mm", java.util.Locale.getDefault()).format(java.util.Date(t))
private fun short(n: Long) = if (n >= 1_000_000) "%.1fM".format(n / 1e6) else if (n >= 1000) "%.1fk".format(n / 1e3) else "$n"

private var tabAfterSwitch = ""

/** Everything of a claude.ai account: chats, Code sessions, Duet and projects. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClaudeHome(accId: String) {
    val app = remember(accId) { ClaudeApp.of(accId) }
    var tab by rememberSaveable { mutableStateOf(tabAfterSwitch.ifEmpty { Extra.text("claude_tab", "code") }.let { if (it == "duet") "chat" else it }) }
    LaunchedEffect(Unit) { tabAfterSwitch = "" }
    LaunchedEffect(tab) { Extra.put("claude_tab", tab) }
    var peek by remember { mutableStateOf<String?>(null) }
    var shelf by rememberSaveable(tab) { mutableStateOf(false) }
    var find by rememberSaveable { mutableStateOf<String?>(null) }
    var usage by remember { mutableStateOf(false) }
    var switch by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<String?>(null) }
    AccountEditor(naming) { naming = null }
    var menu by remember { mutableStateOf<ClaudeRow?>(null) }
    var acting by remember { mutableStateOf<Pair<ClaudeRow, String>?>(null) }
    val others = ClaudeJoin.others(accId)
    fun load(few: Boolean = false) {
        app.run { when (tab) { "chat" -> app.loadChats(); "code" -> app.loadSessions(few); "duet" -> app.loadSpaces(); else -> app.loadProjects() } }
        others.forEach { a -> val o = ClaudeApp.of(a.id); o.run { when (tab) { "chat" -> o.loadChats(); "code" -> o.loadSessions(few) } } }
    }
    LaunchedEffect(tab) { var n = 0; while (true) { Engine.front.first { it > 0 }; Net.until(); load(n++ % 20 != 0); delay(if (tab == "code") 15_000 else 60_000) } }
    BackHandler(find != null) { find = null }
    BackHandler(shelf) { shelf = false }
    LaunchedEffect(app.showProjects) { if (!app.showProjects && tab == "projects") tab = "chat" }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding().turnsPages("claude")) {
        OfflineLine()
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Round(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) { Nav.pop() }
            Spacer(Modifier.weight(1f))
            // one tap on a face brings that account to the front
            if (others.isNotEmpty()) (ClaudeJoin.others("").map { it.id }).forEach { a ->
                // a tap on the one already chosen, or a long press on any: its name and picture
                Box(Modifier.clip(CircleShape).border(2.dp, if (a == accId) Color.White else Color.Transparent, CircleShape).combinedClickable(onLongClick = { naming = a }) { if (a != accId) keepClaude(a) else naming = a }.padding(4.dp)) { AccountFace(a, 30) }
            }
            Round(Icons.Outlined.Search, L("Search"), find != null) { find = if (find == null) "" else null }
            LaunchedEffect(accId) { runCatching { app.loadUsage() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it } }
            UsageRing(app.limits.firstOrNull()?.percent) { usage = true }
            Round(Icons.Outlined.Forum, L("All AI chats")) { Nav.push(Screen.AiAll) }
        }
        find?.let { f -> OutlinedTextField(f, { find = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp), singleLine = true, placeholder = { Text(L("Search")) }, shape = RoundedCornerShape(24.dp)) }
            ?: Row(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp)).clickable { switch = true }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(when (tab) { "chat" -> "Claude"; "code" -> "Claude Code"; else -> "Claude Duet" }, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Icon(Icons.Outlined.ExpandMore, L("Accounts"), Modifier.padding(start = 8.dp).size(24.dp), tint = Dim)
            }
        if (app.problem.isNotBlank()) Problem(app.problem, { load() }) { Nav.push(Screen.Login(accId)) }
        // a merged conversation tells what happened last in either account
        fun fresh(l: List<ClaudeRow>) = if (others.isEmpty()) l else l.map { r ->
            val j = ClaudeJoin.of(accId, r.kind, r.id); val o = j?.let { ClaudeApp.of(it.acc) }
            val m = (if (r.kind == "code") o?.sessions else o?.chats)?.firstOrNull { ClaudeJoin.bare(it.id) == ClaudeJoin.bare(j!!.id) }
            when {
                m == null -> r
                m.at > r.at -> r.copy(sub = m.sub.ifBlank { r.sub }, at = m.at, state = m.state, unread = m.unread)
                m.state == "working" -> r.copy(state = m.state)
                else -> r
            }
        }.sortedByDescending { it.at }
        val all = when (tab) { "chat" -> fresh(app.chats); "code" -> fresh(app.sessions); "duet" -> app.spaces; else -> emptyList() }
        // each tab has its own archive: Code's is the one of the account, the others are kept on this phone
        val putAway = if (tab == "code") app.shelved else all.filter { it.id in app.away }
        val shelfCtx = LocalContext.current
        val rows = (if (shelf) putAway else if (tab == "code") all else all.filter { it.id !in app.away }).filter { r -> find.isNullOrBlank() || r.title.contains(find!!, true) || r.sub.contains(find!!, true) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
            if (tab == "projects") {
                if (app.projects.isEmpty()) item { Text(if (app.busy) L("Loading…") else L("Nothing here yet"), Modifier.padding(48.dp), color = Dim) }
                items(app.projects, key = { it.id }) { p -> ProjectLine(p) { app.opened = p } }
                return@LazyColumn
            }
            if (rows.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { if (app.busy) BusyMark(Clay, Modifier.size(26.dp)) else if (app.problem.isBlank()) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (tab == "duet") L("Claude did not list a Duet conversation") else L("Nothing here yet"), color = Dim)
                if (tab == "duet") TextButton({ load() }) { Text(L("Try again"), color = Color.White) }
            } } }
            val pinned = rows.filter { it.star }
            fun shelve(r: ClaudeRow) { if (tab == "code") app.run { runCatching { if (shelf) app.unarchive(r) else app.archive(r) }.onFailure { e -> withContext(Dispatchers.Main) { Toast.makeText(shelfCtx, e.message ?: L("Did not work"), Toast.LENGTH_LONG).show() } }.getOrThrow() } else app.putAway(r.id, !shelf) }
            @Composable fun Entry(r: ClaudeRow) = SwipeAway(r.id, if (shelf) Icons.Outlined.Unarchive else Icons.Outlined.Archive, menu == null, { shelve(r) }) { LiftRow(menu?.id == r.id, menu != null && menu?.id != r.id, { menu = null }, {
                LiftAction(Icons.Outlined.Edit, L("Rename")) { acting = r to "rename"; menu = null }
                LiftAction(if (shelf) Icons.Outlined.Unarchive else Icons.Outlined.Archive, L(if (shelf) "Unarchive" else "Archive")) { shelve(r); menu = null }
                if (r.kind == "chat" || r.kind == "code") LiftAction(Icons.Outlined.Inbox, L(if (AiInbox.inInbox(accId, r.kind, r.id)) "Remove from inbox" else "Show in inbox")) { AiInbox.flip(accId, r.kind, r.id, r.title); menu = null }
                LiftAction(Icons.Outlined.Delete, L("Delete"), Color(0xFFFF6B6B)) { acting = r to "delete"; menu = null }
            }) { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).combinedClickable(onLongClick = { if (r.kind != "duet") menu = r }) { if (menu != null) menu = null else Nav.push(Screen.ClaudeTalk(accId, r.kind, r.id, r.org)) }.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.title, color = Color.White, fontSize = 16.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (r.unread) FontWeight.SemiBold else FontWeight.Normal)
                    if (r.sub.isNotBlank()) Text(r.sub, color = if (r.state == "blocked") Warn else Dim, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(10.dp)); Text(stamp(r.at), color = Dim, fontSize = 12.sp); Spacer(Modifier.width(10.dp))
                Box(Modifier.width(10.dp), contentAlignment = Alignment.Center) { StateDot(r.state, r.unread) }
            } } }
            if (shelf) item { Small(L("Archived")) }
            if (pinned.isNotEmpty()) { item { Small(L("Pinned")) }; items(pinned, key = { "p" + it.id }) { Entry(it) }; item { Small(L("Recents")) } }
            items(rows.filter { !it.star }, key = { it.id }) { Entry(it) }
            // the other accounts' below, so that both are in one list with the chosen one first
            if (!shelf && (tab == "chat" || tab == "code")) others.forEach { a ->
                val o = ClaudeApp.of(a.id)
                // one that is merged with a conversation listed above is already there
                val mine = (if (tab == "chat") app.chats else app.sessions).mapTo(HashSet()) { ClaudeJoin.bare(it.id) }
                val theirs = (if (tab == "chat") o.chats.filter { it.id !in o.away } else o.sessions).filter { r -> (find.isNullOrBlank() || r.title.contains(find!!, true) || r.sub.contains(find!!, true)) &&
                    ClaudeJoin.of(a.id, r.kind, r.id).let { j -> j == null || j.acc != accId || ClaudeJoin.bare(j.id) !in mine } }
                if (theirs.isNotEmpty()) item(key = "who" + a.id) { Row(Modifier.padding(start = 12.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { AccountFace(a.id, 22); Spacer(Modifier.width(8.dp)); Text(ClaudeJoin.name(a.id), color = Dim, fontSize = 13.5.sp) } }
                items(theirs, key = { a.id + it.id }) { r -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { Nav.push(Screen.ClaudeTalk(a.id, r.kind, r.id, r.org)) }.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    Text(r.title.ifBlank { "Claude" }, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (r.sub.isNotBlank()) Text(r.sub, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } }
            }
            if (shelf || putAway.isNotEmpty()) item {
                TextButton({ shelf = !shelf; menu = null }, Modifier.fillMaxWidth()) { Text(if (shelf) L("Back to the list") else L("Archived") + " (" + putAway.size + ")", color = Dim) }
            }
            if (tab == "duet" && rows.isNotEmpty()) item { Text(L("Duet works on its own and uses your plan's or its own credits. Booper only sends what you write here."), Modifier.padding(16.dp), color = Dim, fontSize = 12.5.sp) }
        }
        if (tab == "chat") AskBar(L("Ask Claude"), open = { Nav.push(Screen.ClaudeTalk(accId, "chat", "", "")) }) { q ->
            val no = System.nanoTime(); app.talk("", "chat", "", false, no).send(q)
            Nav.push(Screen.ClaudeTalk(accId, "chat", "", "", no = no))
        }
        if (tab == "code") Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(RoundedCornerShape(30.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(30.dp)).clickable { Nav.push(Screen.ClaudeTalk(accId, tab, "", "")) }.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Add, null, tint = Color.White); Spacer(Modifier.width(12.dp)); Text(if (tab == "code") L("Start a coding session") else L("Ask Claude"), color = Dim, fontSize = 16.sp)
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            val tabs = listOf(Triple("chat", L("Chat"), Icons.AutoMirrored.Outlined.Chat), Triple("code", "Code", Icons.Outlined.Code), Triple("duet", "Duet", Icons.Outlined.Folder)) +
                (if (app.showProjects) listOf(Triple("projects", L("Projects"), Icons.Outlined.Folder)) else emptyList())
            tabs.forEach { (k, n, i) ->
                Box {
                    Column(Modifier.clip(RoundedCornerShape(24.dp)).background(if (tab == k) Color(0xFF1A1A1A) else Color.Transparent)
                        .combinedClickable(onLongClick = { peek = k; app.run { when (k) { "chat" -> app.loadChats(); "code" -> app.loadSessions(); "duet" -> app.loadSpaces(); else -> app.loadProjects() } } }) { if (k == "duet") Nav.push(Screen.Duet(accId)) else tab = k }
                        .padding(horizontal = if (tabs.size > 3) 18.dp else 26.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(i, null, Modifier.size(22.dp), tint = if (tab == k) Color.White else Dim); Text(n, color = if (tab == k) Color.White else Dim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    TabPeek(app, accId, k, n, peek == k) { peek = null }
                }
            }
        }
    }
    app.opened?.let { p -> ProjectSheet(app, accId, p) { app.opened = null } }
    if (switch) AiAccounts(Network.CLAUDE_WEB, accId, { tabAfterSwitch = tab }) { switch = false }
    if (usage) UsageSheet(app, null) { usage = false }
    acting?.let { (r, what) -> RowMenu(app, r, what) { acting = null } }
}

@Composable private fun Small(t: String) = Text(t, Modifier.padding(start = 12.dp, top = 14.dp, bottom = 4.dp), color = Dim, fontSize = 13.5.sp)

@Composable
private fun Problem(t: String, retry: () -> Unit, web: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black).padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(t, Modifier.weight(1f), color = Color.White, fontSize = 13.5.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
    val human = t == ClaudeApp.HUMAN; val there = Nav.top is Screen.Login
    // back from the check: asked again without another tap
    LaunchedEffect(there) { if (!there && checking) { checking = false; if (human) retry() } }
    if (human) TextButton({ checking = true; web() }) { Text(L("Open the check"), color = Color.White) }
    else { TextButton(retry) { Text(L("Try again"), color = Color.White) }; TextButton(web) { Text("Web", color = Color.White) } }
}
/** The page is open for the person to pass its check. */
private var checking = false

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) = ModalBottomSheet(onDismiss, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(true)) {
    Column(Modifier.fillMaxWidth().heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.86f).dp).verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) { content() }
}

@Composable
private fun RowMenu(app: ClaudeApp, r: ClaudeRow, start: String = "", done: () -> Unit) {
    var edit by remember { mutableStateOf(start == "rename") }; var sure by remember { mutableStateOf(start == "delete") }; var t by remember { mutableStateOf(r.title) }
    if (edit) AlertDialog(done, containerColor = Color.Black, title = { Text(L("Rename")) }, text = { OutlinedTextField(t, { t = it }, singleLine = true) }, confirmButton = { TextButton({ app.run { app.rename(r, t.trim()) }; done() }, enabled = t.isNotBlank()) { Text(L("Save")) } }, dismissButton = { TextButton(done) { Text(L("Cancel")) } })
    else if (sure) AlertDialog(done, containerColor = Color.Black, title = { Text(L("Delete this conversation?")) }, text = { Text(L("It is deleted from your Claude account too.")) }, confirmButton = { TextButton({ app.run { app.delete(r) }; done() }) { Text(L("Delete"), color = Minus) } }, dismissButton = { TextButton(done) { Text(L("Cancel")) } })
    else Sheet(done) {
        MenuRow(Icons.Outlined.Edit, L("Rename")) { edit = true }
        if (r.kind == "code") MenuRow(Icons.Outlined.Archive, L("Archive")) { app.run { app.archive(r) }; done() }
        MenuRow(Icons.Outlined.Delete, L("Delete")) { sure = true }
    }
}

@Composable
internal fun Meter(name: String, percent: Int, sub: String, hot: Boolean) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(16.dp)) {
    Row { Text(name, Modifier.weight(1f), fontSize = 16.sp); Text("%$percent", color = Dim, fontSize = 15.sp) }
    Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(7.dp).clip(CircleShape).background(Color(0xFF1E1E1E))) { Box(Modifier.fillMaxWidth((percent / 100f).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(if (percent >= 95) Minus else if (hot || percent >= 75) Warn else Blue)) }
    if (sub.isNotBlank()) Text(sub, color = Dim, fontSize = 13.sp)
}

@Composable
private fun UsageSheet(app: ClaudeApp, talk: ClaudeTalk?, duet: ClaudeRow? = null, done: () -> Unit) {
    LaunchedEffect(Unit) { app.run { if (duet != null) app.loadUsage(duet.id, duet.org) else if (talk?.kind == "duet") app.loadUsage(talk.id.substringBefore('#'), talk.org) else app.loadUsage() } }
    var stay by remember { mutableStateOf(Extra.flag("claude_stay")) }
    Sheet(done) {
        if (ClaudeJoin.others(app.accId).isNotEmpty()) Row(Modifier.padding(start = 24.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { AccountFace(app.accId, 28); Spacer(Modifier.width(10.dp)); Text(ClaudeJoin.name(app.accId), color = Color.White, fontSize = 16.sp) }
        UsageBody(app, talk, duet != null || talk?.kind == "duet")
        Text(if (app.direct) L("Connected directly, without a page") else L("Connected through a hidden page"), Modifier.padding(horizontal = 24.dp, vertical = 6.dp), color = Dim, fontSize = 13.sp)
        var more by rememberSaveable { mutableStateOf(false) }
        MenuRow(if (more) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, L("Settings")) { more = !more }
        if (more) {
        SwitchRow(Icons.Outlined.Group, L("Show who wrote each message"), L("Under every message, yours too"), Extra.flag("claude_who")) { v -> Extra.set("claude_who", v) }
        if (ClaudeJoin.others(app.accId).isNotEmpty()) SwitchRow(Icons.Outlined.Group, L("Forget the chosen account"), L("A merged conversation starts with its own account again each time"), Extra.flag("claude_forget")) { v -> Extra.set("claude_forget", v) }
        SwitchRow(Icons.Outlined.Palette, L("Colours on the Claude screens"), L("Off: everything is white"), Extra.flag("claude_colors")) { v -> Extra.set("claude_colors", v) }
        SwitchRow(Icons.Outlined.AutoAwesome, L("Background animation behind AI chats"), L("The one chosen in Appearance"), Extra.flag("ai_bg")) { v -> Extra.set("ai_bg", v) }
        var left by remember { mutableStateOf(Extra.flag("claude_left")) }
        SwitchRow(Icons.Outlined.DataUsage, L("The ring shows what is left"), L("Off: it shows what is used up"), left) { v -> left = v; Extra.set("claude_left", v) }
        if (ClaudeJoin.others(app.accId).isNotEmpty()) SwitchRow(Icons.Outlined.Sync, L("Change account when the limit is used up"), L("Goes on in the other account; you only tap send"), !stay) { v -> stay = !v; Extra.set("claude_stay", stay) }
        }
    }
}
@Composable
private fun UsageBody(app: ClaudeApp, talk: ClaudeTalk?, duet: Boolean = false) {
    if (talk != null && talk.room > 0) { Small("   " + L("Context")); Meter(L("Context window"), (talk.used * 100 / talk.room).toInt(), "${short(talk.used)} / ${short(talk.room)} token" + (if (talk.whole > talk.room) " · " + L("summarized there; the model could take %s").format(short(talk.whole)) else ""), talk.used * 100 / talk.room > 75) }
    if (talk != null && talk.kind == "code" && talk.room <= 0) { Small("   " + L("Context")); Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp)) { Text(L("Context window"), Modifier.weight(1f)); Text(if (talk.used > 0) short(talk.used) + " token" else "—", color = Dim) } }
    Small("   " + L("Plan usage"))
    if (app.limits.isEmpty()) Text(if (app.busy) L("Loading…") else app.problem.ifBlank { L("Nothing here yet") }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp), color = Dim)
    app.limits.forEach { Meter(it.name, it.percent, whenResets(it.resets), it.hot) }
    ResetRow(app)
    app.gifts.forEach { g -> Meter(L("Promotional credits"), if (g.given > 0) ((g.given - g.left) * 100 / g.given).toInt() else 0,
        listOf(L("%s left").format("%.2f %s".format(g.left / 100.0, g.money)) + (if (g.given > 0) " / %.2f".format(g.given / 100.0) else ""), if (g.ends > 0) L("until") + " " + stamp(g.ends) else "").filter { it.isNotBlank() }.joinToString(" · "), false) }
    if (duet) app.duetSpent?.let { (n, c) -> Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp)) { Text(L("Used by this Duet"), Modifier.weight(1f)); Text(short(n) + " token" + if (c > 0) " · $c " + L("sessions") else "", color = Dim) } }
    if (app.credits.isNotBlank()) Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp)) { Text(L("Credits left"), Modifier.weight(1f)); Text(app.credits, color = Dim) }
}

/** The saved limit reset of the account: shown when there is one, used from here. */
@Composable
private fun ResetRow(app: ClaudeApp) {
    var sure by remember { mutableStateOf(false) }
    val ctx = LocalContext.current.applicationContext
    LaunchedEffect(Unit) { app.scope.launch { app.lookReset() } }
    when (app.reset) {
        "yes" -> MenuRow(Icons.Outlined.Refresh, L("Reset the limit"), L("A saved reset is waiting; it can be used once")) { sure = true }
        // the search for one says nothing: only what it finds counts
        "using" -> Row(Modifier.padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            BusyMark(Clay, Modifier.size(16.dp)); Spacer(Modifier.width(12.dp))
            Text(L("Resetting…"), color = Dim, fontSize = 13.sp)
        }
    }
    if (sure) AlertDialog({ sure = false }, containerColor = Color.Black, title = { Text(L("Reset the limit")) },
        text = { Text(L("The saved reset is used up by this.")) },
        confirmButton = { TextButton({
            sure = false
            app.scope.launch {
                val done = app.useReset()
                withContext(Dispatchers.Main) { Toast.makeText(ctx, if (done) L("The limit was reset") else L("Could not confirm the reset"), Toast.LENGTH_LONG).show() }
            }
        }) { Text(L("Reset")) } },
        dismissButton = { TextButton({ sure = false }) { Text(L("Cancel")) } })
}

/** Model, thinking and, for Code, what it may do without asking. */
@Composable
private fun ModelSheet(app: ClaudeApp, t: ClaudeTalk, done: () -> Unit) {
    LaunchedEffect(Unit) { app.run { } }
    Sheet(done) { ModelBody(app, t, done) }
}
@Composable
private fun Choice(name: String, sub: String, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 24.dp, vertical = 11.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f }, verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(name, fontSize = 16.sp); if (sub.isNotBlank()) Text(sub, color = Dim, fontSize = 13.sp) }
    if (on) Icon(Icons.Outlined.Check, null, tint = Clay)
}
@Composable
private fun Chips(l: List<ClaudeOption>, on: String, pick: (String) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    l.forEach { o -> Text(o.name, Modifier.clip(CircleShape).background(if (o.id == on) Color.White else Card).border(1.dp, Line, CircleShape).clickable { pick(o.id) }.padding(horizontal = 16.dp, vertical = 9.dp), color = if (o.id == on) Color.Black else Color.White, fontSize = 14.5.sp) }
}
private fun permissions() = listOf(ClaudeOption("default", L("Ask first"), L("Asks before commands and changes")), ClaudeOption("acceptEdits", L("Accept edits"), L("Changes files without asking, asks before commands")), ClaudeOption("plan", L("Plan"), L("Reads and plans, changes nothing")), ClaudeOption("auto", L("Auto"), L("Decides by itself what needs a question")))

@Composable
private fun ModelBody(app: ClaudeApp, t: ClaudeTalk, picked: () -> Unit = {}) {
    val s = if (t.kind == "chat") "chat" else "code"
    val all = app.models[s].orEmpty(); val now = t.model.ifEmpty { app.model[s].orEmpty() }
    var more by remember { mutableStateOf(false) }
    Small("   " + L("Model"))
    if (all.isEmpty()) Text(if (app.busy) L("Loading…") else app.problem.ifBlank { L("Nothing here yet") }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp), color = Dim)
    all.filter { !it.more || more || it.id == now }.forEach { m: ClaudeModel -> Choice(m.name, m.about, m.id == now, !m.off) { t.useModel(m.id); picked() } }
    if (!more && all.any { it.more && it.id != now }) Choice(L("More models"), "", false) { more = true }
    val m = all.firstOrNull { it.id == now }
    if (m != null && m.efforts.isNotEmpty()) { Small("   " + L("Thinking effort")); val e = (if (t.kind == "chat") app.effort["chat"] else t.effort.ifEmpty { app.effort["code"] }).orEmpty().ifEmpty { m.efforts.firstOrNull { it.best }?.id.orEmpty() }; Chips(m.efforts, e) { t.useEffort(it); picked() }
        m.efforts.firstOrNull { it.id == e }?.about?.takeIf { it.isNotBlank() }?.let { Text(it, Modifier.padding(horizontal = 24.dp), color = Dim, fontSize = 13.sp) } }
    if (s == "chat" && m != null && m.modes.isNotEmpty()) { Small("   " + L("Thinking")); Chips(m.modes, app.mode) { app.pickMode(it) } }
    if (t.kind == "code") { Small("   " + L("What it may do")); val p = t.permission.ifEmpty { app.permission.ifEmpty { "default" } }; permissions().forEach { o -> Choice(o.name, o.about, o.id == p) { t.usePermission(o.id) } } }
}

internal fun readFile(ctx: Context, u: Uri): ClaudeFile? = runCatching {
    val cr = ctx.contentResolver
    var name = "file"; cr.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) name = it.getString(0) ?: name }
    val mime = cr.getType(u) ?: android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.').lowercase()) ?: "application/octet-stream"
    val raw = cr.openInputStream(u)!!.use { it.readBytes() }
    if (raw.size > PART) return null
    if (mime.startsWith("image/") && (raw.size > (if (mime == "image/gif") 3_000_000 else 1_500_000) || mime !in setOf("image/jpeg", "image/png", "image/webp", "image/gif"))) {
        ClaudeFile(name.substringBeforeLast('.') + ".jpg", "image/jpeg", app.booper.engine.Upright.jpeg(raw, 2400, 85)!!)
    } else ClaudeFile(name, mime, raw)
}.getOrNull()

private const val PART = 30_000_000

/** Like [readFile]; a file over Claude's limit for one file comes as several, in order. Empty when it can not be had. */
internal fun readFiles(ctx: Context, u: Uri): List<ClaudeFile> {
    readFile(ctx, u)?.let { return listOf(it) }
    return runCatching {
        val cr = ctx.contentResolver
        var name = "file"; var size = 0L
        cr.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) { name = it.getString(0) ?: name; size = it.getLong(1) } }
        // all of it is in memory until it is sent
        // some apps do not say how large it is, or say nothing: then it is counted while it is read
        if (size > 8L * PART) return emptyList()
        val out = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 16)
        cr.openInputStream(u)!!.use { i -> while (true) { val r = i.read(b); if (r < 0) break; out.write(b, 0, r); if (out.size() > 8L * PART) return emptyList() } }
        val all = out.toByteArray()
        val n = (all.size + PART - 1) / PART
        (0 until n).map { i -> ClaudeFile("$name.part${i + 1}of$n", "application/octet-stream", all.copyOfRange(i * PART, minOf(all.size, (i + 1) * PART))) }
    }.getOrDefault(emptyList())
}

/** An attached file as a small picture of itself; a tap opens it. */
private val textEnds = setOf("txt", "md", "csv", "json", "xml", "html", "css", "js", "ts", "kt", "java", "py", "go", "log", "yml", "yaml", "sh", "srt", "ini", "toml", "sql", "c", "cpp", "h", "tex")
/** Shown as text here; very large ones are left to other apps. */
private fun ClaudeFile.isText() = bytes.size < 2_000_000 && !mime.startsWith("image/") && (mime.startsWith("text/") || name.substringAfterLast('.', "").lowercase() in textEnds)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileThumb(f: ClaudeFile, size: Int, remove: (() -> Unit)? = null, all: List<ClaudeFile> = emptyList(), progress: Float? = null) {
    val ctx = LocalContext.current
    var big by remember { mutableStateOf(false) }
    var called by remember { mutableStateOf(false) }
    val picture = f.mime.startsWith("image/"); val words = f.isText()
    val doc = if (picture || words) null else docOf(f)
    val weight = if (f.bytes.size >= 1_000_000) "%.1f MB".format(f.bytes.size / 1_000_000f) else "${f.bytes.size / 1000} KB"
    if (called) AlertDialog({ called = false }, containerColor = Color.Black, title = { Text(weight) }, text = { androidx.compose.foundation.text.selection.SelectionContainer { Text(f.name, color = Color.White) } },
        confirmButton = { TextButton({ called = false }) { Text(L("Close")) } })
    Box {
        Box(Modifier.size(size.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF161616)).combinedClickable(onLongClick = { called = true }) {
            if (picture || words) big = true else runCatching {
                val out = java.io.File(java.io.File(ctx.cacheDir, "claudefiles").apply { mkdirs() }, f.name.substringAfterLast('/')); out.writeBytes(f.bytes); openFile(ctx, out, out.name)
            }.onFailure { Toast.makeText(ctx, L("Did not work"), Toast.LENGTH_SHORT).show() }
        }, contentAlignment = Alignment.Center) {
            if (picture) coil.compose.AsyncImage(f.bytes, f.name, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else if (words) {
                // the first lines, as they stand in it
                val top = remember(f) { String(f.bytes, 0, minOf(f.bytes.size, 700), Charsets.UTF_8) }
                Text(top, Modifier.fillMaxSize().padding(6.dp), color = Color(0xFFBDBDC2), fontSize = 6.sp, lineHeight = 7.5.sp, overflow = TextOverflow.Clip)
                Text(f.name, Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xCC000000)).padding(horizontal = 5.dp, vertical = 1.dp), color = Color.White, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            else if (doc != null) {
                androidx.compose.foundation.Image(doc, f.name, Modifier.fillMaxSize().background(Color.White), contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopCenter)
                Text(f.name, Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xCC000000)).padding(horizontal = 5.dp, vertical = 1.dp), color = Color.White, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            else Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Description, null, Modifier.size(22.dp), tint = Dim)
                // the end of a long name tells two files apart better than its beginning
                val most = size / 6; val end = (most - 1) * 3 / 5
                Text(if (f.name.length > most) f.name.take(most - 1 - end) + "…" + f.name.takeLast(end) else f.name, color = Color.White, fontSize = 9.5.sp, lineHeight = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(weight, color = Dim, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1, softWrap = false)
            }
        }
        if (remove != null && picture) Text(f.name, Modifier.align(Alignment.BottomCenter).width(size.dp).background(Color(0xB3000000)).padding(horizontal = 6.dp, vertical = 1.dp), color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // while it goes up, a ring around the cross fills
        if (progress != null) {
            Box(Modifier.size(size.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.35f * (1f - progress.coerceIn(0f, 1f)))))
            if (progress > 0f) WaitRing({ progress }, Modifier.align(Alignment.TopEnd).size(28.dp), color = Color.White, strokeWidth = 2.5.dp, trackColor = Color(0xFF3A3A3C))
            else BusyMark(Color.White, Modifier.align(Alignment.TopEnd).size(28.dp))
        }
        if (remove != null) Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(22.dp).clip(CircleShape).background(Color(0xCC000000)).clickable(onClick = remove), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Close, L("Remove"), Modifier.size(14.dp), tint = Color.White) }
    }
    // the bars are measured on the app's own window: inside the dialog they cannot be relied on, and what stood low was cut off
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    if (big) androidx.compose.ui.window.Dialog({ big = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        WholeScreen()
        // a picture of the conversation: the others in it are a swipe away. What comes in meanwhile does not move them.
        val whole = LocalPictures.current
        val pics = remember(f) { (if (picture && remove == null) whole().takeIf { f in it } else null) ?: all.filter { it.mime.startsWith("image/") || it.isText() }.ifEmpty { listOf(f) } }
        val pager = androidx.compose.foundation.pager.rememberPagerState(pics.indexOf(f).coerceAtLeast(0)) { pics.size }
        val z = rememberZoom()
        LaunchedEffect(pager.settledPage) { z.reset() }
        val now = pics[pager.currentPage.coerceIn(0, pics.lastIndex)]
        var down by remember { mutableFloatStateOf(0f) }
        val scope = rememberCoroutineScope()
        fun rise() { scope.launch { androidx.compose.animation.core.animate(down, 0f) { v, _ -> down = v } } }
        val gone = (down / 1200f).coerceIn(0f, 0.8f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 1f - gone)).padding(bars).pointerInput(Unit) {
            detectVerticalDragGestures(onDragEnd = { if (down > 260f) big = false else rise() }, onDragCancel = { rise() }) { _, d -> if (z.zoom <= 1.01f) down = (down + d).coerceAtLeast(0f) }
        }) {
            androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxSize().graphicsLayer { translationY = down; scaleX = 1f - gone * 0.3f; scaleY = 1f - gone * 0.3f }, userScrollEnabled = z.zoom <= 1.01f) { p ->
                val mine = rememberZoom()
                if (pics[p].isText()) {
                    val lines = remember(pics[p]) { String(pics[p].bytes, Charsets.UTF_8).lines() }
                    PinchText(Modifier.fillMaxSize().padding(top = 66.dp, bottom = 74.dp, start = 16.dp, end = 16.dp)) { androidx.compose.foundation.text.selection.SelectionContainer {
                        LazyColumn(Modifier.fillMaxSize()) { items(lines) { l -> Text(l, color = Color(0xFFE6E6E8), fontSize = 13.5.sp, lineHeight = 19.sp) } }
                    } }
                } else ZoomPicture(pics[p].bytes, if (p == pager.settledPage) z else mine, pics[p].name)
            }
            // speaking goes on while a picture is looked at
            LocalMouth.current?.let { (on, tap) ->
                Row(Modifier.align(Alignment.BottomEnd).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (on()) { Listening(); Spacer(Modifier.width(10.dp)) }
                    Box(Modifier.size(50.dp).clip(CircleShape).background(if (on()) Color(0xFFE5484D) else Color(0xCC1E1E1E)).clickable(onClick = tap), contentAlignment = Alignment.Center) { Icon(if (on()) Icons.Outlined.Stop else Icons.Outlined.Mic, L("Speak"), tint = Color.White) }
                }
            }
            if (pics.size > 1) Text("${pager.currentPage + 1} / ${pics.size}", Modifier.align(Alignment.BottomCenter).padding(16.dp), color = Color.White, fontSize = 14.sp)
            Box(Modifier.align(Alignment.TopStart).padding(12.dp).size(46.dp).clip(CircleShape).background(Color(0xCC1E1E1E)).clickable { big = false }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
            Box(Modifier.align(Alignment.TopEnd).padding(12.dp).size(46.dp).clip(CircleShape).background(Color(0xCC1E1E1E)).clickable { keepBytes(ctx, now.name, now.bytes) }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Download, L("Save"), tint = Color.White) }
        }
    }
}

/** Puts what is at hand into the phone's Download folder. */
internal fun keepBytes(ctx: android.content.Context, name: String, bytes: ByteArray) {
    val ok = runCatching {
        val f = java.io.File(java.io.File(ctx.cacheDir, "claudefiles").apply { mkdirs() }, name.replace('/', '_').take(80)); f.writeBytes(bytes); saveToDownloads(ctx, f, f.name)
    }.getOrDefault(false)
    Toast.makeText(ctx, if (ok) L("Saved to Download") else L("Couldn't save"), Toast.LENGTH_SHORT).show()
}

/** The first page of a document that is held in memory. */
@Composable
private fun docOf(f: ClaudeFile): androidx.compose.ui.graphics.ImageBitmap? {
    val ext = f.name.substringAfterLast('.', "").lowercase()
    if (!DocPreview.can(ext)) return null
    val ctx = LocalContext.current
    val at by androidx.compose.runtime.produceState<java.io.File?>(null, f) { value = withContext(Dispatchers.IO) { runCatching {
        java.io.File(java.io.File(ctx.cacheDir, "claudefiles").apply { mkdirs() }, app.booper.engine.Engine.hash(f.name + "|" + f.bytes.size + "|" + f.bytes.contentHashCode()) + "." + ext).also { if (it.length() != f.bytes.size.toLong()) it.writeBytes(f.bytes) } }.getOrNull() } }
    return docPage(at, ext)
}

private fun sentAt(ctx: android.content.Context, x: ClaudeItem.Sent, t: ClaudeTalk) = java.io.File(java.io.File(ctx.cacheDir, "claudefiles/" + app.booper.engine.Engine.hash(t.id + "|" + x.id)), x.name.substringAfterLast('/').trimStart('.').takeLast(80).ifBlank { "file" })
/** Brings a file over once, however many places ask for it. */
private suspend fun bringSent(ctx: android.content.Context, x: ClaudeItem.Sent, t: ClaudeTalk): java.io.File =
    Brings.once(sentAt(ctx, x, t)) { if (x.file.startsWith("/")) t.app.file(x.file, t.id, t.org) else t.app.file(x.file) }

/** A picture Claude handed over: it stands in the conversation, and a tap opens it large, with the others a swipe away. */
@Composable
private fun SentPicture(x: ClaudeItem.Sent, t: ClaudeTalk) {
    val ctx = LocalContext.current
    var here by remember(x.id) { mutableStateOf(sentAt(ctx, x, t).takeIf { it.length() > 0 }) }
    var why by remember(x.id) { mutableStateOf("") }; var again by remember(x.id) { mutableStateOf(0) }; var big by remember { mutableStateOf(false) }
    LaunchedEffect(x.id, again) { if (here == null) try { why = ""; here = bringSent(ctx, x, t) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { why = e.message ?: L("Did not work") } }
    // its shape is known before it is drawn, so the list does not jump
    val shape by androidx.compose.runtime.produceState(1.6f, here) { here?.let { f -> withContext(Dispatchers.IO) { val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeFile(f.path, o); if (o.outWidth > 0 && o.outHeight > 0) value = o.outWidth.toFloat() / o.outHeight } } }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
        Box(Modifier.fillMaxWidth(if (shape < 0.8f) 0.62f else 1f).aspectRatio(shape.coerceIn(0.45f, 3f)).clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(16.dp)).clickable { if (here != null) big = true else if (why.isNotBlank()) again++ }, contentAlignment = Alignment.Center) {
            val f = here
            if (f != null) coil.compose.AsyncImage(f, x.name, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else if (why.isBlank()) BusyMark(Clay, Modifier.size(26.dp))
            else Text(why + "\n" + L("Try again"), Modifier.padding(16.dp), color = Dim, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        Text(x.name, Modifier.padding(start = 6.dp, top = 3.dp), color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    if (big) androidx.compose.ui.window.Dialog({ big = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        WholeScreen()
        val pics = remember { t.items.filterIsInstance<ClaudeItem.Sent>().filter { isPicture(it.name) }.let { l -> if (l.any { it.id == x.id }) l else listOf(x) } }
        val pager = androidx.compose.foundation.pager.rememberPagerState(pics.indexOfFirst { it.id == x.id }.coerceAtLeast(0)) { pics.size }
        val z = rememberZoom()
        LaunchedEffect(pager.settledPage) { z.reset() }
        Box(Modifier.fillMaxSize().background(Color.Black).padding(bars)) {
            androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = z.zoom <= 1.01f) { p ->
                val mine = rememberZoom()
                var f by remember { mutableStateOf(sentAt(ctx, pics[p], t).takeIf { it.length() > 0 }) }
                LaunchedEffect(Unit) { if (f == null) f = try { bringSent(ctx, pics[p], t) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { null } }
                f?.let { ZoomPicture(it, if (p == pager.settledPage) z else mine, pics[p].name) } ?: Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { BusyMark(Color.White, Modifier.size(34.dp)) }
            }
            if (pics.size > 1) Text("${pager.currentPage + 1} / ${pics.size}", Modifier.align(Alignment.BottomCenter).padding(16.dp), color = Color.White, fontSize = 14.sp)
            Box(Modifier.align(Alignment.TopStart).padding(12.dp).size(46.dp).clip(CircleShape).background(Color(0xCC1E1E1E)).clickable { big = false }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
            Box(Modifier.align(Alignment.TopEnd).padding(12.dp).size(46.dp).clip(CircleShape).background(Color(0xCC1E1E1E)).clickable {
                val y = pics[pager.currentPage]; feedScope.launch { val ok = runCatching { val f = bringSent(ctx, y, t); withContext(Dispatchers.IO) { saveToDownloads(ctx, f, y.name) } }.getOrDefault(false); Toast.makeText(ctx, L(if (ok) "Saved to Download" else "Did not work"), Toast.LENGTH_SHORT).show() }
            }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Download, L("Save"), tint = Color.White) }
        }
    }
}

/** A file Claude handed over: a tap keeps it in Download and opens it. A document shows its first page, on Wi-Fi by itself. */
@Composable
private fun SentCard(x: ClaudeItem.Sent, t: ClaudeTalk) {
    val ctx = LocalContext.current; val key = "sent|" + t.id + "|" + x.id
    val busy = Brings.busy.containsKey(key)
    val ext = x.name.substringAfterLast('.', "").lowercase()
    var here by remember(x.id) { mutableStateOf(sentAt(ctx, x, t).takeIf { it.length() > 0 }) }
    LaunchedEffect(x.id, busy) { if (here == null) here = sentAt(ctx, x, t).takeIf { it.length() > 0 }
        if (here == null && !busy && DocPreview.can(ext) && app.booper.engine.Native.freeNet() && docsBrought.add(x.id)) here = try { bringSent(ctx, x, t) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { null } }
    val page = docPage(here, ext)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(16.dp)).clickable(enabled = !busy) {
        Brings.keep(ctx, key, x.name.substringAfterLast('/')) { bringSent(ctx, x, t) }
    }) {
        if (page != null) androidx.compose.foundation.Image(page, x.name, Modifier.fillMaxWidth().aspectRatio((page.width.toFloat() / page.height).coerceIn(1.2f, 2.4f)).background(Color.White), contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopCenter)
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (busy) BusyMark(Clay, Modifier.size(22.dp)) else Icon(Icons.Outlined.Download, null, tint = Color.White)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(x.name, color = Color.White, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(if (busy) L("Downloading…") else L("Tap to download"), color = Dim, fontSize = 12.5.sp) }
        }
    }
}
private val docsBrought: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

/**
 * Where a list that runs from the bottom stands. At its end it goes along with what is added; a little above it,
 * what is being read stays where it is and the rest is written on below. Called when a message goes out, which always leads to the end.
 */
internal class EndHold(val list: androidx.compose.foundation.lazy.LazyListState) : () -> Unit {
    var follow by mutableStateOf(true)
    private var key: Any? = null; private var size = 0; private var count = 0
    override fun invoke() { follow = true }

    /** How much the lowest item in view has grown since it was last put right. Such a list lets it push everything up. */
    private fun grown(): Int {
        val all = list.layoutInfo
        val low = all.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex } ?: return 0
        return if (!follow && low.key == key && all.totalItemsCount == count) low.size - size else 0
    }
    fun settle() {
        val d = grown(); val all = list.layoutInfo
        all.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex }?.let { key = it.key; size = it.size; count = all.totalItemsCount }
        // without a scroll of its own, so that a finger on the list is not thrown off
        if (d != 0) list.dispatchRawDelta(d.toFloat())
    }
    /** Hides the one frame between the growing and the putting right. */
    val still: Modifier = Modifier.graphicsLayer { translationY = grown().toFloat() }
}

/** [now] changes with everything that is added to the list. */
@Composable
internal fun stickToEnd(list: androidx.compose.foundation.lazy.LazyListState, now: Any?): EndHold {
    val hold = remember(list) { EndHold(list) }
    LaunchedEffect(hold) {
        var was = false
        // only a finger, or the way back to the end, changes it; never what is added
        androidx.compose.runtime.snapshotFlow { list.isScrollInProgress to (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 48) }.collect { (moving, end) -> if (moving || was) hold.follow = end; was = moving }
    }
    LaunchedEffect(hold) { androidx.compose.runtime.snapshotFlow { list.layoutInfo }.collect { hold.settle() } }
    LaunchedEffect(now, hold.follow) { if (hold.follow && !list.isScrollInProgress) list.scrollToItem(0) }
    return hold
}

/** All pictures of the conversation, in their order. */
private val LocalPictures = androidx.compose.runtime.compositionLocalOf<() -> List<ClaudeFile>> { { emptyList() } }

/** The microphone of the conversation, for what covers it: is it on, and the tap on it. */
private val LocalMouth = androidx.compose.runtime.compositionLocalOf<Pair<() -> Boolean, () -> Unit>?> { null }

@Composable
internal fun Listening(words: String = "") {
    val turn = androidx.compose.animation.core.rememberInfiniteTransition(label = "mic")
    Row(Modifier.padding(start = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.height(22.dp), contentAlignment = Alignment.Center) { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(5) { i ->
                val h by turn.animateFloat(0.25f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(330 + i * 70), androidx.compose.animation.core.RepeatMode.Reverse), label = "b$i")
                Box(Modifier.size(width = 3.dp, height = (20 * h).dp).clip(CircleShape).background(Clay))
            }
        } }
        Spacer(Modifier.width(6.dp)); Text(words.ifBlank { L("Listening…") }, color = Clay, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** What goes along when a conversation is carried on in another account. */
internal object ClaudeCarry {
    var repo = ""; var branch = ""
    /** The conversation that is gone on with, and the "account|kind" it goes to: the new one is merged with it once it exists. */
    var from: ClaudeJoin.Ref? = null; var to = ""
    fun take(place: String): ClaudeJoin.Ref? = from.takeIf { to == place }.also { from = null; to = "" }
}

/** One conversation with Claude, a Code session or Duet. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClaudeTalkScreen(accId: String, kind: String, id: String, org: String, chatKey: String = "", temp: Boolean = false, no: Long = 0, lead: (@Composable () -> Unit)? = null, foot: (@Composable () -> Unit)? = null, more: (() -> Unit)? = null) {
    val app = remember(accId) { ClaudeApp.of(accId) }
    val t = remember(accId, kind, id, temp, no) { app.talk(id, kind, org, temp, no) }
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val keys = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { if (id.isEmpty() && kind != "duet") { delay(350); runCatching { keys.requestFocus() } } }
    DisposableEffect(t) { t.open(); if (chatKey.isNotEmpty()) Engine.seen(chatKey); onDispose { t.close(); app.keep(t) } }
    // what is not sent yet stays: also after leaving the chat or closing the app
    val draft = if (temp) "" else "cl|$accId|$kind|" + id.removePrefix("cse_").removePrefix("session_").ifEmpty { "new" }
    var text by rememberSaveable(id) { mutableStateOf(if (draft.isEmpty()) "" else AiDrafts.text(draft)) }
    val files = remember(draft) { mutableStateListOf<ClaudeFile>().apply { if (draft.isNotEmpty()) addAll(AiDrafts.files(draft)) } }
    KeepDraft(draft, text, files)
    var later by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf("") }
    var env by rememberSaveable { mutableStateOf("") }; var repo by remember { mutableStateOf<ClaudeRepo?>(null) }; var branch by rememberSaveable { mutableStateOf("") }
    val fresh = t.id.isEmpty()
    LaunchedEffect(kind, fresh) { if (kind == "code" && fresh) app.run { app.loadPlaces() } }
    LaunchedEffect(app.environments) { if (env.isEmpty()) env = app.environments.firstOrNull()?.id.orEmpty() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { l -> scope.launch(Dispatchers.IO) { l.forEach { u -> val f = readFiles(ctx, u); withContext(Dispatchers.Main) { if (f.isNotEmpty()) files.addAll(f) else Toast.makeText(ctx, L("This file is too big"), Toast.LENGTH_SHORT).show() } } } }
    var plus by remember { mutableStateOf(false) }
    val aside = rememberKeyboardAside(keys); val taken = remember(draft) { Taken() }
    androidx.activity.compose.BackHandler(plus) { plus = false }
    // the phone's own speech typing, when Claude's can not be had
    val speak = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val heard = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        if (heard.isNotBlank()) text = if (text.isBlank()) heard else text.trimEnd() + " " + heard
    }
    // the phone may be set to English while its owner speaks what the SIM's country speaks
    fun spoken(): String = Extra.text("claude_voice").ifBlank {
        val sim = (ctx.getSystemService(android.content.Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager)?.simCountryIso.orEmpty().lowercase()
        if (sim == "tr") "tr" else java.util.Locale.getDefault().language
    }
    var tongue by remember { mutableStateOf(false) }
    var splitting by remember { mutableStateOf(false) }
    var spokenFrom by remember { mutableStateOf(0) }
    val place = "$accId|$kind|" + id.removePrefix("cse_").removePrefix("session_")
    LaunchedEffect(app.said, app.saidAt) { if (app.saidAt == place && app.said.isNotEmpty()) text = app.said }
    androidx.compose.runtime.SideEffect { if (app.saidAt == place) app.typed = text }
    fun listen() {
        val before = text.trimEnd()
        spokenFrom = before.length
        app.dictate(place, spoken(), before, { x -> if (draft.isNotEmpty()) AiDrafts.setText(draft, x) }) {
            if (app.deaf) micBlocked(ctx)
            else {
                Toast.makeText(ctx, L("Claude's speech typing did not answer, using the phone's"), Toast.LENGTH_SHORT).show()
                runCatching { speak.launch(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, spoken())) }
            }
        }
    }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) listen() else micBlocked(ctx) }
    // something opened on top of the conversation does not end the speaking, leaving it does
    DisposableEffect(app) { onDispose { if (Nav.stack.none { it is Screen.ClaudeTalk && it.accId == accId }) app.stopHearing() } }
    if (tongue) AlertDialog({ tongue = false }, containerColor = Color.Black, confirmButton = {}, title = { Text(L("Language you speak")) }, text = {
        Column { listOf("tr" to "Türkçe", "en" to "English", "de" to "Deutsch", "fr" to "Français", "es" to "Español").forEach { (code, name) ->
            Text((if (code == spoken()) "✓ " else "") + name, Modifier.fillMaxWidth().clickable { Extra.put("claude_voice", code); tongue = false }.padding(vertical = 12.dp), color = Color.White, fontSize = 16.sp) } }
    })
    val list = rememberLazyListState()
    // speaking brings the end of the conversation into view
    LaunchedEffect(app.hearing) { if (app.hearing) list.scrollToItem(0) }
    // the same conversation of another account, when the two are merged
    var join by remember(accId, kind, t.id) { mutableStateOf(ClaudeJoin.of(accId, kind, t.id)) }
    val mate = remember(join?.acc, join?.id) { join?.let { ClaudeApp.of(it.acc).talk(it.id, kind, it.org) } }
    DisposableEffect(mate) { mate?.open(); onDispose { mate?.let { it.close(); it.app.keep(it) } } }
    // the account written with stays chosen, from whichever side the merged conversation is opened
    val pair = join?.let { j -> listOf(t.id, j.id).sorted().joinToString("+") }
    var toMate by remember(accId, t.id) { mutableStateOf(join != null && !Extra.flag("claude_forget") && Extra.text("claude_to_$pair") == join?.acc) }
    LaunchedEffect(toMate, pair) { if (pair != null) Extra.put("claude_to_$pair", if (toMate) join?.acc.orEmpty() else accId) }
    var joining by remember { mutableStateOf("") }
    val to = if (toMate && mate != null) mate else t
    // gathered anew only when a message changes, not with every letter typed below
    val shown = remember(t, mate, t.items, mate?.items) { ClaudeJoin.merged(t, mate) }
    val listed by remember(shown) { derivedStateOf { shown.asReversed().filter { (by, x) -> when (x) { is ClaudeItem.Said -> x.waiting || !AiGone.has(by.app.accId + by.id, x.id, x.text); is ClaudeItem.Answer -> !AiGone.has(by.app.accId + by.id, x.id, x.text); else -> true } } } }
    // the inbox shows the newest words of what stands here
    LaunchedEffect(shown.size, t.working, mate?.working) {
        val (who, x) = shown.lastOrNull { (_, x) -> x is ClaudeItem.Said || x is ClaudeItem.Answer } ?: return@LaunchedEffect
        if (!temp && kind != "duet") when (x) {
            is ClaudeItem.Said -> ClaudeLast.put(who.app.accId, kind, who.id, x.at, L("You") + ": " + x.text)
            is ClaudeItem.Answer -> ClaudeLast.put(who.app.accId, kind, who.id, x.at, x.text)
            else -> {}
        }
    }
    // nothing chosen yet: the next message goes where the last one of mine went
    val chosen = remember(pair) { pair != null && Extra.text("claude_to_$pair").isNotEmpty() }
    var picked by rememberSaveable(id) { mutableStateOf(false) }
    LaunchedEffect(join?.id, shown.size) {
        val other = mate ?: return@LaunchedEffect
        if (picked || chosen) return@LaunchedEffect
        fun last(x: ClaudeTalk) = x.items.maxOfOrNull { (it as? ClaudeItem.Said)?.at ?: 0L } ?: 0L
        toMate = last(other) > last(t)
    }
    // something shared from another app waits in the box until it is sent
    LaunchedEffect(Unit) {
        val sh = Ui.share ?: return@LaunchedEffect
        Ui.share = null
        if (sh.text.isNotBlank()) text = sh.text
        sh.uris.take(10).forEach { u -> files.addAll(withContext(Dispatchers.IO) { readFiles(ctx, u) }) }
    }
    // a message Claude did not take comes back into the box, unless something new is being written there
    LaunchedEffect(to, to.unsent) {
        val s = to.unsent ?: return@LaunchedEffect
        if (text.isBlank() && files.isEmpty()) { text = s.text; files.addAll(s.data) }
        if (text == s.text) to.givenBack(s)
    }
    val toEnd = stickToEnd(list, listOf(shown.size, shown.lastOrNull()?.second, to.working))
    val row = ClaudeRow(t.id, kind, t.title, "", 0, org = t.org)
    // opened from a notification the conversation may not know its own name yet: the list and the inbox do
    LaunchedEffect(kind) { if (kind != "duet") Extra.put("claude_tab", kind) }
    fun bare(v: String) = v.removePrefix("cse_").removePrefix("session_")
    val named = (app.sessions + app.chats).firstOrNull { t.id.isNotEmpty() && bare(it.id) == bare(t.id) }?.title.orEmpty()
        .ifBlank { Store.chat("$accId|" + if (kind == "code") "/code/session_" + bare(t.id) else "/chat/" + t.id)?.title.orEmpty().takeIf { it != "Claude Code" && it != "Claude" }.orEmpty() }
    LaunchedEffect(t.id, t.title.isBlank()) { if (kind == "code" && t.id.isNotEmpty() && t.title.isBlank() && named.isBlank()) app.run { app.loadSessions() } }
    // the same work in another account: a new conversation there that gets this one as a file, with its repository
    fun carry(other: String) {
        val past = t.items.mapNotNull { x -> when (x) { is ClaudeItem.Said -> "Me: " + x.text; is ClaudeItem.Answer -> "Claude: " + x.text; else -> null } }.joinToString("\n\n")
        val next = "cl|$other|$kind|new"
        AiDrafts.setText(next, text.ifBlank { L("Continue from where the attached conversation stopped.") })
        AiDrafts.setFiles(next, (if (past.isBlank()) emptyList() else listOf(ClaudeFile("previous-chat.txt", "text/plain", past.takeLast(150_000).toByteArray()))) + files.toList())
        ClaudeCarry.repo = t.repo; ClaudeCarry.branch = t.branch
        if (join == null && t.id.isNotEmpty()) { ClaudeCarry.from = ClaudeJoin.Ref(accId, t.id, t.org); ClaudeCarry.to = "$other|$kind" }
        text = ""; files.clear()
        keepClaude(other)
        Nav.replace(Screen.ClaudeTalk(other, kind, "", ""))
    }
    // a merged conversation goes on in the one that is there already, only an account without one gets a new one
    fun goOn(other: String) { if (other == accId) toMate = false else if (other == join?.acc) toMate = true else carry(other) }
    val began = remember { if (id.isEmpty()) ClaudeCarry.take("$accId|$kind") else null }
    LaunchedEffect(t.id) { if (began != null && t.id.isNotEmpty() && join == null) { ClaudeJoin.set(accId, kind, t.id, t.org.ifEmpty { app.org }, began); join = began } }
    LaunchedEffect(fresh, app.repos) {
        if (fresh && kind == "code" && ClaudeCarry.repo.isNotEmpty()) app.repos.firstOrNull { it.full.equals(ClaudeCarry.repo, true) }?.let { repo = it; branch = ClaudeCarry.branch; ClaudeCarry.repo = "" }
    }
    LaunchedEffect(Unit) { if (fresh && kind == "code" && ClaudeCarry.repo.isNotEmpty()) app.run { app.loadPlaces() } }
    val mouth: Pair<() -> Boolean, () -> Unit> = ({ app.hearing } to { if (app.hearing) app.stopHearing() else if (micFree(ctx)) listen() else allow.launch(android.Manifest.permission.RECORD_AUDIO) })
    val outside = LocalLink.current
    val follow: (String) -> Unit = { u -> if (u.startsWith("aibo://")) { val hall = Duet.of(app, t.id.substringBefore('#'), t.org)
            hall.named(u)?.let { Nav.push(Screen.ClaudeTalk(accId, "duet", hall.id + "#" + it, t.org)) } ?: Toast.makeText(ctx, L("This task is not in the list yet"), Toast.LENGTH_SHORT).show() }
        else if (outside != null) outside(u) else runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) } }
    androidx.compose.runtime.CompositionLocalProvider(LocalLink provides (if (kind == "duet") follow else outside), LocalMouth provides mouth, LocalPictures provides {
        shown.flatMap { (_, x) -> when (x) { is ClaudeItem.Said -> x.data; is ClaudeItem.Seen -> x.files; else -> emptyList() } }.filter { it.mime.startsWith("image/") }
    }) {
    Column(Modifier.fillMaxSize().background(aiBack()).statusBarsPadding().navigationBarsPadding().imePadding()) {
        OfflineLine()
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Round(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) { Nav.pop() }
            lead?.invoke()
            val others = (if (kind == "code") app.sessions else app.chats).let { if (kind == "duet") emptyList() else it }
            val step = with(androidx.compose.ui.platform.LocalDensity.current) { 22.dp.toPx() }
            val buzz = androidx.compose.ui.platform.LocalHapticFeedback.current
            val near by rememberUpdatedState(others)
            // the list is there before the first swipe asks for it
            LaunchedEffect(app, kind) { if (!fresh && kind != "duet" && near.size < 2) app.run { if (kind == "code") app.loadSessions() else app.loadChats() } }
            // one swipe over the name is one conversation further, at once: up or left the next, down or right the one before
            Column(Modifier.weight(1f).clickable(enabled = !fresh) { sheet = "info" }.pointerInput(t.id) {
                var x = 0f; var y = 0f; var gone = false
                detectDragGestures(onDragStart = { x = 0f; y = 0f; gone = false }) { c, d ->
                    c.consume(); x += d.x; y += d.y
                    val side = kotlin.math.abs(x) > kotlin.math.abs(y); val far = if (side) x else y
                    if (gone || kotlin.math.abs(far) < step) return@detectDragGestures
                    gone = true
                    val on = if (far < 0) 1 else -1
                    val at = near.indexOfFirst { bare(it.id) == bare(t.id) }
                    val r = (if (at < 0) near.firstOrNull() else near.getOrNull(at + on)) ?: return@detectDragGestures
                    buzz.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    Nav.turnTo(Screen.ClaudeTalk(accId, kind, r.id, r.org), if (side) on else on * 2)
                }
            }.padding(start = 4.dp)) {
                Text(if (temp) L("Incognito chat") else t.title.ifBlank { named }.ifBlank { if (fresh) (if (kind == "code") L("New session") else L("New chat")) else if (kind == "duet") "Claude Duet" else if (kind == "code") "Claude Code" else "Claude" }, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOf(t.repo.substringAfterLast('/'), t.branch).filter { it.isNotBlank() }.joinToString(" · ")
                if (temp) Text(L("Not kept in your history"), color = Dim, fontSize = 12.sp, maxLines = 1)
                else if (kind != "duet") Row(verticalAlignment = Alignment.CenterVertically) {
                    // whose account this is: with two that are merged, the one the next message goes out as
                    if (ClaudeJoin.others(accId).isNotEmpty()) { AccountFace(to.app.accId, 15); Spacer(Modifier.width(5.dp)) }
                    Text(aiLabel(to.app.accId) + if (sub.isBlank()) "" else " · $sub", color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else if (sub.isNotBlank()) Text(sub, color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // the plan's use as a ring: what is used up, or with the switch in the sheet what is left
            run {
                LaunchedEffect(to.app) { while (true) { Engine.front.first { it > 0 }; runCatching { to.app.loadUsage() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }; delay(120_000) } }
                val used = to.app.limits.firstOrNull()?.percent
                // how full the conversation itself is, once it is worth knowing, as a thin ring inside
                UsageRing(used, if (to.room > 0 && to.used * 10 > to.room * 6) (to.used.toFloat() / to.room).coerceAtMost(1f) else 0f) { sheet = "usage" }
            }
            // only a chat that has not begun can be made one that leaves no trace
            if (kind == "chat" && fresh && t.items.isEmpty()) Round(Icons.Outlined.VisibilityOff, L("Incognito chat"), temp) { Nav.push(Screen.PrivateAsk) }
            if (!fresh) Box {
                var menu by remember { mutableStateOf(false) }
                Round(Icons.Outlined.MoreVert, L("Info")) { if (more != null) more() else if (kind != "duet") menu = true else sheet = "info" }
                androidx.compose.material3.DropdownMenu(menu, { menu = false }, containerColor = Color.Black) {
                    @Composable fun entry(icon: androidx.compose.ui.graphics.vector.ImageVector, t: String, on: Boolean = false, f: () -> Unit) = androidx.compose.material3.DropdownMenuItem({ Text(t, color = Color.White) }, { menu = false; f() },
                        leadingIcon = { Icon(icon, null, Modifier.size(21.dp), tint = Color.White) }, trailingIcon = if (on) ({ Icon(Icons.Outlined.Check, L("On"), Modifier.size(18.dp), tint = Color.White) }) else null)
                    if (kind == "code") entry(Icons.Outlined.Difference, L("Changes")) { sheet = "changes" }
                    // what only Claude's own page has stands one tap away
                    if (t.id.isNotEmpty() && kind != "duet") entry(Icons.Outlined.Language, L("Open on the web")) {
                        Nav.push(Screen.Link(if (kind == "code") "https://claude.ai/code/session_" + t.id.removePrefix("cse_").removePrefix("session_") else "https://claude.ai/chat/" + t.id, accId))
                    }
                    if (t.id.isNotEmpty()) entry(Icons.Outlined.Inbox, L(if (AiInbox.inInbox(accId, kind, t.id)) "Remove from inbox" else "Show in inbox")) { AiInbox.flip(accId, kind, t.id, t.title.ifBlank { row.title }) }
                    entry(Icons.Outlined.Info, L("Info")) { sheet = "info" }
                    // merging and taking apart stand here, where no finger slips onto them
                    if (!temp && t.id.isNotEmpty() && kind != "duet") {
                        if (join != null) entry(Icons.Outlined.LinkOff, L("Unmerge")) { ClaudeJoin.cut(accId, kind, t.id); join = null; toMate = false }
                        ClaudeJoin.others(accId).filter { it.id != join?.acc }.forEach { a -> entry(Icons.Outlined.Link, L("Merge with %s").format(ClaudeJoin.name(a.id))) { joining = a.id } }
                    }
                    entry(Icons.Outlined.Animation, L("Moving background"), Extra.flag("ai_bg")) { Extra.set("ai_bg", !Extra.flag("ai_bg")) }
                    if (kind == "code" && app.isShelved(t.id)) entry(Icons.Outlined.Unarchive, L("Unarchive")) { app.run { runCatching { app.unarchive(row) }.onFailure { e -> withContext(Dispatchers.Main) { Toast.makeText(ctx, e.message ?: L("Did not work"), Toast.LENGTH_LONG).show() } }.getOrThrow() } }
                    else if (kind == "code") entry(Icons.Outlined.Archive, L("Archive")) { app.run { app.archive(row); withContext(Dispatchers.Main) { Nav.pop() } } }
                    entry(Icons.Outlined.Group, L(if (Extra.flag("claude_who")) "Hide who wrote each message" else "Show who wrote each message")) { Extra.set("claude_who", !Extra.flag("claude_who")) }
                }
            }
        }
        if (t.moved && kind == "chat") Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black).padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(L("Claude's server did not take this message from here. You can write it on Claude's own page, or go on in a new chat that gets this one as a file."), Modifier.weight(1f), color = Color.White, fontSize = 13.5.sp)
                Icon(Icons.Outlined.Close, L("Close"), Modifier.size(30.dp).clip(CircleShape).clickable { t.hideMoved() }.padding(5.dp), tint = Dim)
            }
            if (t.pageWhy.isNotEmpty()) Text(L("Writing it there by itself did not work: %s").format(t.pageWhy), color = Dim, fontSize = 12.5.sp)
            TextButton({ Nav.push(Screen.Link("https://claude.ai/chat/${t.id}", accId)) }) { Text(L("Open this chat on Claude's page"), color = Color.White) }
            TextButton({
                val last = t.items.lastOrNull { it is ClaudeItem.Said && it.failed } as? ClaudeItem.Said
                val past = t.items.filter { it !== last }.mapNotNull { x -> when (x) { is ClaudeItem.Said -> "Me: " + x.text; is ClaudeItem.Answer -> "Claude: " + x.text; else -> null } }.joinToString("\n\n")
                val next = "cl|$accId|chat|new"
                AiDrafts.setText(next, last?.text ?: text)
                AiDrafts.setFiles(next, listOf(ClaudeFile("previous-chat.txt", "text/plain", past.takeLast(150_000).toByteArray())) + (last?.data ?: files.toList()))
                text = ""; files.clear()
                Nav.replace(Screen.ClaudeTalk(accId, "chat", "", ""))
            }) { Text(L("Go on in a new chat"), color = Color.White) }
        }
        else if (to.problem.isNotBlank()) Problem(to.problem, { to.problem = ""; to.close(); to.open() }) { Nav.push(Screen.Login(to.app.accId)) }
        else if (fresh && app.problem.isNotBlank()) Problem(app.problem, { app.run { if (kind == "code") app.loadPlaces() } }) { Nav.push(Screen.Login(accId)) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize().aiAnimation().then(toEnd.still), state = list, reverseLayout = true, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (to.working) item(key = "doing") { Doing(to) }
                // a message taken back returns to the box, with its files
                if (to.rewinding) item(key = "rewinding") { Row(verticalAlignment = Alignment.CenterVertically) { BusyMark(Color.White, Modifier.size(14.dp)); Spacer(Modifier.width(10.dp)); Text(L("Rewinding…"), color = Dim, fontSize = 14.sp) } }
                if (to.rewound != null && !to.silent && !to.working) item(key = "rewound") { Row(verticalAlignment = Alignment.CenterVertically) { Text(L("Rewound. The next message replaces what came after."), Modifier.weight(1f), color = Dim, fontSize = 13.sp); TextButton({ to.unwind() }) { Text(L("Undo"), color = Color.White) } } }
                val taken = { m: ClaudeItem.Said -> text = if (text.isBlank()) m.text else m.text + "\n" + text; files.addAll(m.data); Unit }
                items(listed, key = { it.first.app.accId + "|" + it.second.id }) { (by, x) ->
                    val mine = x is ClaudeItem.Said
                    // under every message whose it is, when asked for
                    if (Extra.flag("claude_who") && (mine || x is ClaudeItem.Answer)) Column(Modifier.fillMaxWidth()) {
                        ItemView(by, x, by.app, taken) { q -> text = quoted(q, text) }
                        Row(Modifier.align(if (mine) Alignment.End else Alignment.Start).padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            AccountFace(by.app.accId, 16); Spacer(Modifier.width(5.dp)); Text((if (mine) L("You") else "Claude") + " · " + ClaudeJoin.name(by.app.accId), color = Dim, fontSize = 11.sp)
                        }
                    } else ItemView(by, x, by.app, taken) { q -> text = quoted(q, text) }
                }
                if (t.older) item(key = "older") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextButton({ t.more() }, enabled = !t.loading) { Text(L("Earlier messages"), color = Dim) } } }
                if (shown.isEmpty()) item(key = "none") { Box(Modifier.fillMaxWidth().padding(vertical = 60.dp), contentAlignment = Alignment.Center) {
                    if (t.loading && t.problem.isBlank()) BusyMark(Clay, Modifier.size(26.dp)) else Text(if (kind == "code") L("What should Claude build?") else if (fresh) L("What can I help with?") else L("No messages yet"), color = Dim, fontSize = 20.sp) } }
            }
            if (!toEnd.follow) Box(Modifier.align(Alignment.BottomCenter).padding(8.dp)) { Round(Icons.Outlined.ArrowDownward, L("To the end")) { scope.launch { list.animateScrollToItem(0) } } }
        }
        // a used-up limit: one tap goes on elsewhere, or the next message waits for the reset
        // a session says so in words of its own, a chat only turns the message away
        val halt = to.items.lastOrNull()
        val back = (halt as? ClaudeItem.Said)?.takeIf { it.failed && (to.app.fullUntil > 0 || to.problem.contains("limit", true)) }
        val stuck = back != null || (halt as? ClaudeItem.Note)?.let { it.bad && it.text.contains("limit", true) } == true
        // when it is there again, asked at once and once more at that time
        var until by remember(to) { mutableLongStateOf(to.app.fullUntil) }
        LaunchedEffect(to, stuck) { if (stuck) { val o = to.app; o.run { o.loadUsage() }.join(); while (true) { until = o.fullUntil; delay(if (until > 0) (until - System.currentTimeMillis()).coerceIn(1_000L, 60_000L) else 60_000L) } } }
        // reached while this is open: over to the account with the most left; the message there waits for a tap
        var went by remember(to) { mutableStateOf(false) }
        LaunchedEffect(to, stuck, to.working) {
            if (to.working) went = true
            else if (stuck && went && !fresh && !Extra.flag("claude_stay")) {
                went = false
                val free = ClaudeJoin.others(to.app.accId).map { it.id }.filter { ClaudeJoin.spent(it) < 100 }.minByOrNull { ClaudeJoin.spent(it) } ?: return@LaunchedEffect
                Toast.makeText(ctx, L("The limit is used up, going on with %s").format(ClaudeJoin.name(free)), Toast.LENGTH_LONG).show()
                goOn(free)
            }
        }
        if (stuck && !fresh) Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 6.dp)) {
            @Composable fun Way(icon: ImageVector, name: String, end: (@Composable () -> Unit)? = null, tap: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = tap).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(22.dp), tint = Color.White); Spacer(Modifier.width(12.dp)); Text(name, Modifier.weight(1f), color = Color.White, fontSize = 14.5.sp); end?.invoke() }
            ClaudeJoin.others(to.app.accId).forEach { a -> Row(Modifier.fillMaxWidth().clickable { goOn(a.id) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                AccountFace(a.id, 26); Spacer(Modifier.width(10.dp)); Text(L("Go on with this account"), Modifier.weight(1f), color = Color.White, fontSize = 14.5.sp)
                if (ClaudeApp.of(a.id).limits.isNotEmpty()) Text("${ClaudeJoin.spent(a.id)}%", color = Dim, fontSize = 13.sp) } }
            if (kind != "duet") {
                val waits = AiQueue.items.firstOrNull { it.acc == to.app.accId && it.talk == to.id && it.reset }
                // what is in the box, else the message that was turned away, else a word to go on
                val words = text.trim().ifBlank { if (files.isEmpty()) back?.text.orEmpty().ifBlank { L("Continue") } else "" }
                val along = if (text.isBlank() && files.isEmpty()) back?.data.orEmpty() else files.toList()
                if (waits != null) Way(Icons.Outlined.Schedule, L("Goes on by itself") + " \u00b7 " + ClaudeJoin.soon(waits.at), { Text(L("Cancel"), color = Dim, fontSize = 13.sp) }) { AiQueue.remove(waits.id) }
                else if (until > 0) Way(Icons.Outlined.Schedule, L("Go on by itself when the limit resets") + " \u00b7 " + ClaudeJoin.soon(until)) {
                    AiQueue.add(to.app.accId, true, kind, to.id, to.org, to.title, words, along, until + 30_000, true); text = ""; files.clear() }
                else if (to.app.limits.isNotEmpty()) Way(Icons.Outlined.PlayArrow, L("The limit is there again, go on")) { if (to.send(words, along)) { text = ""; files.clear() } }
                Way(Icons.Outlined.MoreTime, L("Pick another time")) { if (text.isBlank()) text = L("Continue"); later = true }
            }
        }
        // stopped by the safety filters: one tap asks again with a simpler model
        if (kind != "duet" && t.flagged != null) {
            val surface = if (kind == "chat") "chat" else "code"
            val chosen = t.model.ifEmpty { app.model[surface].orEmpty() }
            // one the user picks here is the one to ask again with
            val was = remember(t.flagged?.at) { chosen }
            val next = if (chosen != was) app.find(surface, chosen) else t.lower(); var pick by remember { mutableStateOf(false) }
            if (pick) ModelSheet(app, t) { pick = false }
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Warn.copy(alpha = 0.5f), RoundedCornerShape(18.dp)).padding(14.dp)) {
                Text(L("Claude's safety filters stopped this answer"), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(L("You can ask the same message again with another model, or write it differently."), color = Dim, fontSize = 13.sp)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (next != null) Text(L("Try again with %s").format(next.name), Modifier.clip(CircleShape).background(Color.White).clickable { if (!t.again(next.id)) Toast.makeText(ctx, L("The model is changed. Send the message again with its files."), Toast.LENGTH_LONG).show() }.padding(horizontal = 16.dp, vertical = 9.dp), color = Color.Black, fontSize = 14.sp)
                    else Text(L("Try again"), Modifier.clip(CircleShape).background(Color.White).clickable { t.again(chosen) }.padding(horizontal = 16.dp, vertical = 9.dp), color = Color.Black, fontSize = 14.sp)
                    Text(L("Model"), Modifier.clip(CircleShape).border(1.dp, Line, CircleShape).clickable { pick = true }.padding(horizontal = 16.dp, vertical = 9.dp), color = Color.White, fontSize = 14.sp)
                }
            }
        }
        // the sessions that work on this task of Duet's
        if (kind == "duet" && t.workers.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            t.workers.forEach { w -> Tag(Icons.Outlined.Code, L("Session") + ": " + w.title.ifBlank { "Claude Code" }.take(40)) { Nav.push(Screen.ClaudeTalk(accId, "code", w.id, t.org)) } }
        }
        // Duet's tasks that are being worked on now, and the browser Claude has open
        val hall = if (kind == "duet") remember(t.id) { Duet.of(app, t.id.substringBefore('#'), t.org) } else null
        val busy = hall?.tasks.orEmpty().filter { it.status == "working" || it.workers.any { w -> w.working } }
        // while the keyboard is open, or a lot waits in the box, the room belongs to what is being written
        val typing = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
        if (hall != null && '#' !in t.id && !typing && busy.isNotEmpty()) BusyTasks(busy) { x -> Nav.push(Screen.ClaudeTalk(app.accId, "duet", hall.id + "#" + x.id, t.org)) }
        if (!typing && (kind == "code" || kind == "duet") && t.id.isNotEmpty()) LiveBrowsers(app, t.org, if (kind == "code") listOf(t.id) else (t.workers + busy.flatMap { it.workers }).map { it.id }.distinct(), t.working || busy.isNotEmpty())
        // what is running at this moment: agents and commands
        if (kind == "code" && !typing && t.running.isNotEmpty()) RunningCard(t.running)
        // the plan it works through
        val open = t.todos.count { it.state != "completed" }
        if (kind == "code" && !typing && open > 0) { var all by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).clickable { all = !all }.animateContentSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.Checklist, null, Modifier.size(18.dp), tint = Dim); Spacer(Modifier.width(10.dp)); Text((t.todos.firstOrNull { it.state == "in_progress" } ?: t.todos.first { it.state != "completed" }).text, Modifier.weight(1f), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${t.todos.size - open}/${t.todos.size}", color = Dim, fontSize = 13.sp) }
                if (all) Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) { t.todos.forEach { d -> Row(Modifier.padding(top = 7.dp)) { Icon(if (d.state == "completed") Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null, Modifier.size(17.dp), tint = if (d.state == "completed") Plus else if (d.state == "in_progress") Clay else Dim); Spacer(Modifier.width(10.dp)); Text(d.text, color = if (d.state == "completed") Dim else Color.White, fontSize = 14.sp) } } }
            } }
        AiPickBar { l -> text = l.joinToString("") { quoted(it, "") } + text }
        // how full the conversation is, and what the last message cost
        if (kind == "code" && (t.room > 0 || t.used > 0)) Text(L("Context") + " " + (if (t.room > 0) "${t.used * 100 / t.room}% · " + short(t.used) + " / " + short(t.room) else short(t.used) + " token") +
            (if (t.spent > 0) " · " + L("last message") + " " + short(t.spent) + " token" else ""),
            Modifier.fillMaxWidth().clickable { sheet = "usage" }.padding(horizontal = 24.dp, vertical = 2.dp), color = if (t.room > 0 && t.used * 100 / t.room > 75) Warn else Dim, fontSize = 12.sp, maxLines = 1)
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(28.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(28.dp)).padding(8.dp)) {
            if (kind == "code" && fresh) Row(Modifier.horizontalScroll(rememberScrollState()).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tag(Icons.Outlined.Cloud, app.environments.firstOrNull { it.id == env }?.name ?: L("Environment")) { sheet = "env" }
                Tag(Icons.Outlined.Folder, repo?.full ?: L("No repository")) { sheet = "repo" }
                if (repo != null) Tag(Icons.Outlined.Code, branch.ifBlank { repo!!.branch.ifBlank { L("Branch") } }) { sheet = "branch" }
            }
            // each account has a Duet of its own: a tap changes over to it
            if (kind == "duet" && lead != null) AccountPills(accId, null, false, {}, { other -> Nav.replace(Screen.Duet(other)) })
            if (kind != "duet" && !temp) AccountPills(accId, join?.acc, toMate && mate != null, { picked = true; toMate = false }, { other ->
                picked = true
                when {
                    join?.acc == other -> toMate = true
                    fresh -> {
                        // what was typed and attached goes along to the other account
                        if (text.isNotBlank()) AiDrafts.setText("cl|$other|$kind|new", text)
                        if (files.isNotEmpty()) AiDrafts.setFiles("cl|$other|$kind|new", files.toList())
                        keepClaude(other)
                        Nav.replace(Screen.ClaudeTalk(other, kind, "", ""))
                    }
                    else -> scope.launch {
                        val o = ClaudeApp.of(other)
                        fun same() = (if (kind == "code") o.sessions else o.chats).filter { it.kind == kind && t.title.isNotBlank() && it.title.trim().equals(t.title.trim(), true) }
                        // looking for one of the same name can take a while: without a word it seems that nothing happens
                        if (same().isEmpty()) Toast.makeText(ctx, L("Looking in %s…").format(ClaudeJoin.name(other)), Toast.LENGTH_SHORT).show()
                        if (same().isEmpty()) kotlinx.coroutines.withTimeoutOrNull(6_000) { o.run { if (kind == "code") o.loadSessions() else o.loadChats() }.join() }
                        val one = same().singleOrNull()
                        if (one == null) joining = other
                        else { val with = ClaudeJoin.Ref(other, one.id, one.org); ClaudeJoin.set(accId, kind, t.id, t.org, with); join = with; toMate = true
                            Toast.makeText(ctx, L("Merged with the chat of the same name"), Toast.LENGTH_SHORT).show() }
                    }
                }
            })
            if (files.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { files.toList().forEach { f -> FileThumb(f, if (typing) 52 else 72, remove = { files.remove(f) }, all = files.toList()) } }
            if (kind == "chat") to.held?.let { Text(L("Next: %s").format(it), Modifier.padding(horizontal = 12.dp, vertical = 2.dp), color = Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (app.hearing) Listening()
            if (splitting) SplitDialog(text.trim(), Int.MAX_VALUE, { splitting = false }) { l -> l.forEachIndexed { i, p -> files.add(ClaudeFile("message-${i + 1}of${l.size}.txt", "text/plain", p.toByteArray())) }; text = "" }
            // one line for all that can be done with a long text, so that the text itself stays in sight
            val small = files.firstOrNull { it.isText() && it.bytes.size <= 4000 }; val long = text.length > 4000 && kind != "duet"
            if (!app.hearing && (small != null || long)) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // a small text file can just as well be part of the message
                if (small != null) TextButton({ text = (text.trimEnd() + "\n\n" + String(small.bytes, Charsets.UTF_8).trim()).trim(); files.remove(small) }) { Text(L("Put the text into the message"), color = Color.White) }
                if (long) TextButton({ files.add(ClaudeFile("message-${files.size + 1}.txt", "text/plain", text.toByteArray())); text = "" }) { Text(L("Send as a .txt file"), color = Color.White) }
                if (long) TextButton({ splitting = true }) { Text(L("Split into several .txt files…"), color = Color.White) }
            }
            val slash = if (kind == "duet") null else Slash(to, permissions(), { sheet = it }, { text = it })
            if (slash != null && !app.hearing) SlashList(text, slash.lines(text))
            var tall by remember { mutableStateOf(false) }
            if (text.isEmpty()) tall = false
            PasteTarget({ u, _ -> scope.launch(kotlinx.coroutines.Dispatchers.IO) { val f = readFiles(ctx, u); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { files.addAll(f) } } }, Modifier.weight(1f, fill = false).fillMaxWidth()) {
                val box = rememberScrollState()
                // what is put into the box from outside (a command, a quote) leaves the cursor at its end
                var typed by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length))) }
                // what is being said stands in grey and comes in letter by letter
                val there by androidx.compose.animation.core.animateIntAsState(text.length, androidx.compose.animation.core.tween(if (app.hearing) 350 else 0), label = "said")
                val coming = if (!app.hearing) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.VisualTransformation { t0 ->
                    val from = spokenFrom.coerceIn(0, t0.length); val to0 = there.coerceIn(from, t0.length)
                    androidx.compose.ui.text.input.TransformedText(androidx.compose.ui.text.buildAnnotatedString { append(t0.text)
                        addStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFF9A9AA0)), from, to0); addStyle(androidx.compose.ui.text.SpanStyle(color = Color.Transparent), to0, t0.length) }, androidx.compose.ui.text.input.OffsetMapping.Identity)
                }
                LaunchedEffect(Unit) {
                    var end = 0
                    androidx.compose.runtime.snapshotFlow { box.maxValue }.collect { m -> if (m != Int.MAX_VALUE) { if (app.hearing || box.value >= end - 60) box.scrollTo(m); end = m } }
                }
                // the arrow makes the box as high as the screen allows, and small again
                Box(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().heightIn(max = if (tall) 560.dp else 190.dp).verticalScroll(box)) { BasicTextField(if (typed.text == text) typed else androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length)), { typed = it; if (text != it.text) text = it.text }, visualTransformation = coming, modifier = Modifier.focusRequester(keys).fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp), textStyle = TextStyle(color = Color.White, fontSize = 16.5.sp, lineHeight = 22.sp), cursorBrush = SolidColor(Clay),
                    decorationBox = { inner -> Box { if (text.isEmpty()) Text((if (kind == "chat" && to.working) L("Add something while it works") else if (kind == "code") (if (t.working) L("Add something while it works") else L("Tell Claude what to do")) else if (kind == "duet") L("Write to Duet") else L("Ask Claude")) + (if (mate != null) " · " + ClaudeJoin.name(to.app.accId) else ""), color = Dim, fontSize = 16.5.sp); inner() } }) }
                if (tall || box.maxValue in 1 until Int.MAX_VALUE) Icon(if (tall) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, L(if (tall) "Smaller" else "Larger"),
                    Modifier.align(Alignment.TopEnd).size(34.dp).clip(CircleShape).background(Color(0xFF161616)).clickable { tall = !tall }.padding(6.dp), tint = Color.White)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Round(if (plus) Icons.Outlined.Close else Icons.Outlined.Add, L("Attach"), plus) {
                    if (Extra.flag("aiFiles")) pick.launch("*/*") else { plus = !plus; if (plus) aside.hide() else aside.back() }
                }
                val s = if (kind == "chat") "chat" else "code"
                if (kind != "duet") {
                    val m = to.model.ifEmpty { to.app.model[s].orEmpty() }; val e = (if (kind == "chat") to.app.effort["chat"] else to.effort.ifEmpty { to.app.effort["code"] }).orEmpty()
                        .ifEmpty { to.app.find(s, m)?.efforts?.firstOrNull { it.best }?.id.orEmpty() }
                    // the box takes all that is left, so that sending stands at the right edge
                    // the effort stands below the name, so that both fit however many buttons there are
                    Box(Modifier.weight(1f)) { Column(Modifier.height(44.dp).clip(CircleShape).background(Color(0xFF161616)).clickable { sheet = "model" }.padding(horizontal = 14.dp), verticalArrangement = Arrangement.Center) {
                        Text(if (m.isEmpty()) L("Model") else to.app.modelName(s, m).removePrefix("Claude "), color = Color.White, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        to.app.find(s, m)?.efforts?.firstOrNull { it.id == e }?.let { Text(it.name, color = Dim, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    } }
                } else Spacer(Modifier.weight(1f))
                // tap to speak and tap again to end; a long press chooses the language
                Box(Modifier.size(44.dp).clip(CircleShape).background(if (app.hearing) Color(0xFFE5484D) else Color(0xFF161616)).combinedClickable(onLongClick = { tongue = true }) {
                    if (app.hearing) app.stopHearing()
                    else if (micFree(ctx)) listen()
                    else allow.launch(android.Manifest.permission.RECORD_AUDIO)
                }, contentAlignment = Alignment.Center) { Icon(if (app.hearing) Icons.Outlined.Stop else Icons.Outlined.Mic, L("Speak"), tint = Color.White) }
                if (to.working && kind != "duet") StopTwice { to.stop() }
                val can = (text.isNotBlank() || files.isNotEmpty()) && !(kind == "chat" && to.held != null) && !(kind == "code" && fresh && (env.isEmpty() || t.loading))
                if (can || !to.working) Box(Modifier.size(44.dp).clip(CircleShape).background(if (can) Color.White else Color(0xFF1E1E1E)).combinedClickable(onLongClick = { if (kind != "duet") later = true }) {
                    app.stopHearing(true)
                    if (can && files.isEmpty() && slash?.done(text) == true) return@combinedClickable
                    if (can && to.send(text.trim(), files.toList(), env, repo, branch.ifBlank { repo?.branch.orEmpty() }, over = true)) { text = ""; files.clear(); if (plus) { plus = false; aside.back() }; toEnd(); scope.launch { list.scrollToItem(0) } }
                }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ArrowUpward, L("Send"), tint = if (can) Color.Black else Dim) }
            }
        }
        AsideRoom(aside, plus, true) { AttachPanel(files, taken, aside, scope, { u -> readFiles(ctx, u) }, { pick.launch("*/*") }, { plus = false; aside.back() }) }
        if (!plus && aside.hold == 0) foot?.invoke()
    }
    }
    if (later) AiScheduleSheet(AiTarget(to.app.accId, true, kind, to.id, to.org, to.title), text, files.toList(), { text = ""; files.clear() }) { later = false }
    if (joining.isNotEmpty()) JoinPicker(joining, kind, t.title, t.repo, { r ->
        val with = ClaudeJoin.Ref(joining, r.id, r.org)
        ClaudeJoin.set(accId, kind, t.id, t.org, with); join = with; toMate = true; joining = ""
    }, { val o = joining; joining = ""; carry(o) }) { joining = "" }
    when (sheet) {
        "model" -> ModelSheet(to.app, to) { sheet = "" }
        "usage" -> UsageSheet(to.app, to) { sheet = "" }
        "changes" -> ChangesSheet(t) { sheet = "" }
        "info" -> TalkInfo(app, t, row, chatKey) { sheet = "" }
        "env" -> PickSheet(L("Environment"), app.environments, env, { sheet = "" }) { env = it }
        "repo" -> PickSheet(L("Repository"), listOf(ClaudeOption("", L("No repository"))) + app.repos.map { ClaudeOption(it.full, it.full) }, repo?.full.orEmpty(), { sheet = "" }) { f -> repo = app.repos.firstOrNull { it.full == f }; branch = "" }
        "branch" -> { var l by remember { mutableStateOf<List<String>>(emptyList()) }; LaunchedEffect(repo) { repo?.let { r -> app.run { l = app.branches(r) } } }; PickSheet(L("Branch"), l.map { ClaudeOption(it, it) }, branch, { sheet = "" }) { branch = it } }
    }
}

@Composable
private fun Tag(icon: ImageVector, t: String, onClick: () -> Unit) = Row(Modifier.clip(CircleShape).background(Color(0xFF161616)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, Modifier.size(16.dp), tint = Dim); Spacer(Modifier.width(6.dp)); Text(t, Modifier.widthIn(max = 190.dp), color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }

@Composable
private fun PickSheet(title: String, l: List<ClaudeOption>, on: String, done: () -> Unit, pick: (String) -> Unit) = Sheet(done) {
    var f by remember { mutableStateOf("") }
    Text(title, Modifier.padding(horizontal = 24.dp, vertical = 6.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
    if (l.size > 8) OutlinedTextField(f, { f = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), singleLine = true, placeholder = { Text(L("Search")) }, shape = RoundedCornerShape(24.dp))
    if (l.isEmpty()) Text(L("Loading…"), Modifier.padding(24.dp), color = Dim)
    l.filter { it.name.contains(f, true) }.take(150).forEach { o -> Choice(o.name, "", o.id == on) { pick(o.id); done() } }
}

@Composable
private fun Doing(t: ClaudeTalk) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val s = ((now - t.since) / 1000).coerceAtLeast(0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (t.kind == "duet") DuetMark(true, 30) else BusyMark(Clay); Spacer(Modifier.width(10.dp))
        Text(t.doing, Modifier.weight(1f, false), color = Color(0xFFCFCFD3), fontSize = 14.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (t.since > 0) Text("  " + (if (s >= 60) "${s / 60}m " else "") + "${s % 60}s", color = Dim, fontSize = 13.sp)
    }
}

private fun stepIcon(tool: String) = when (tool) { "Bash" -> Icons.Outlined.Terminal; "Edit", "Write", "MultiEdit" -> Icons.Outlined.Edit; "Read" -> Icons.Outlined.Description; "Grep", "Glob" -> Icons.Outlined.Search; "WebSearch", "WebFetch", "web_search", "web_fetch" -> Icons.Outlined.Language; "TodoWrite" -> Icons.Outlined.Checklist; else -> Icons.Outlined.Build }

@Composable
private fun Counts(p: Int, m: Int) { if (p > 0) Text("+$p", color = Plus, fontSize = 13.sp); if (m > 0) { Spacer(Modifier.width(6.dp)); Text("−$m", color = Minus, fontSize = 13.sp) } }

/** What is long stays in a box of its own height and is moved inside it; a bar at the side shows where one is. */
@Composable
private fun Boxed(most: Int, content: @Composable ColumnScope.() -> Unit) {
    val at = rememberScrollState()
    Column(Modifier.fillMaxWidth().heightIn(max = most.dp).drawWithContent {
        drawContent()
        if (at.maxValue in 1 until Int.MAX_VALUE) {
            val all = size.height + at.maxValue; val h = (size.height * size.height / all).coerceAtLeast(28.dp.toPx())
            val y = (size.height - h) * at.value / at.maxValue
            drawRoundRect(Color(0xFF8A8A90), androidx.compose.ui.geometry.Offset(size.width - 4.dp.toPx(), y), androidx.compose.ui.geometry.Size(4.dp.toPx(), h), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
        }
    }.verticalScroll(at).padding(end = 8.dp), content = content)
}

/** The files these steps changed, each with what was added and taken out; folded away, and so is every file in it. */
@Composable
private fun Edited(id: String, edits: List<ClaudeStep>) {
    var open by rememberSaveable(id + "edited") { mutableStateOf(false) }
    var shown by rememberSaveable(id + "file") { mutableStateOf("") }
    val files = edits.groupBy { it.file }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(16.dp)).animateContentSize()) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(L("Edited %d files").format(files.size), Modifier.weight(1f), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Counts(edits.sumOf { it.plus }, edits.sumOf { it.minus }); Spacer(Modifier.width(6.dp))
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(18.dp), tint = Dim)
        }
        if (open) Boxed(360) {
            files.forEach { (path, l) ->
                Row(Modifier.fillMaxWidth().clickable { shown = if (shown == path) "" else path }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(path.substringAfterLast('/'), Modifier.weight(1f), color = Color(0xFFD5D5D8), fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Spacer(Modifier.width(8.dp))
                    Counts(l.sumOf { it.plus }, l.sumOf { it.minus })
                }
                if (shown == path) Column(Modifier.padding(horizontal = 10.dp).padding(bottom = 8.dp)) {
                    Text(path, color = Dim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
                    DiffView(l.flatMapIndexed { i, x -> (if (i > 0) listOf("@@") else emptyList()) + x.diff }, 600, 300)
                }
            }
        }
    }
}

@Composable
internal fun DiffView(lines: List<String>, most: Int = 60, tall: Int = 0) {
    var all by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black).border(1.dp, Line, RoundedCornerShape(12.dp)).padding(vertical = 6.dp)) {
        val rows: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.horizontalScroll(rememberScrollState())) {
                    (if (all) lines else lines.take(most)).forEach { l ->
                        val c = l.firstOrNull()
                        Text(l.ifEmpty { " " }, Modifier.widthIn(min = 360.dp).background(when (c) { '+' -> Color(0xFF0B2A15); '-' -> Color(0xFF2E0E13); else -> Color.Transparent }).padding(horizontal = 12.dp), color = when (c) { '+' -> Color(0xFF9BE8B0); '-' -> Color(0xFFFFAAB4); '@' -> Blue; else -> Color(0xFFB8B8BC) }, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, lineHeight = 17.sp, softWrap = false)
                    }
                }
        }
        if (tall > 0) Boxed(tall, rows) else Column(content = rows)
        if (!all && lines.size > most) TextButton({ all = true }) { Text(L("Show more") + " (${lines.size - most})", color = Dim) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StepView(s: ClaudeStep, live: Boolean) {
    var open by rememberSaveable(s.id) { mutableStateOf(false) }
    var all by rememberSaveable(s.id + "all") { mutableStateOf(false) }
    val more = s.diff.isNotEmpty() || s.input.isNotBlank() || s.output.isNotBlank()
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).combinedClickable(onLongClick = { all = true; open = true }) { if (more || open) { open = !open; if (!open) all = false } }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(26.dp)) { if (!s.done && live) BusyMark(Clay, Modifier.size(15.dp)) else Icon(if (s.failed) Icons.Outlined.ErrorOutline else stepIcon(s.tool), null, Modifier.size(17.dp), tint = if (s.failed) Minus else Dim) }
            Text(s.title.ifBlank { s.tool }, Modifier.weight(1f), color = Color(0xFFD5D5D8), fontSize = 14.sp, maxLines = if (all) Int.MAX_VALUE else if (open) 6 else 1, overflow = TextOverflow.Ellipsis); Spacer(Modifier.width(8.dp)); Counts(s.plus, s.minus)
        }
        if (open) Column(Modifier.padding(start = 26.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.file.isNotBlank()) androidx.compose.foundation.text.selection.SelectionContainer { Text(s.file, color = Dim, fontSize = 12.5.sp) }
            if (all && s.diff.isNotEmpty() && s.input.isNotBlank()) CodeBlock(s.input, s.tool)
            if (s.diff.isNotEmpty()) DiffView(s.diff, 600, 300) else if (s.input.isNotBlank()) CodeBlock(s.input, s.tool)
            if (s.output.isNotBlank() && s.diff.isEmpty()) CodeBlock(s.output, L("Result"))
        }
    }
}

@Composable
private fun RunningCard(l: List<app.booper.engine.ClaudeRunning>) {
    // folded until it is wanted, and it stays as it was left
    var all by remember { mutableStateOf(Extra.flag("claude_running", false)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
    fun took(from: Long) = if (from <= 0) "" else ((now - from) / 1000).coerceAtLeast(0).let { if (it < 60) "${it}s" else "${it / 60}m ${it % 60}s" }
    val agents = l.count { it.agent }
    val head = listOfNotNull(agents.takeIf { it > 0 }?.let { L("%d agents").format(it) }, (l.size - agents).takeIf { it > 0 }?.let { L("%d tasks").format(it) }).joinToString(" · ")
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).clickable { all = !all; Extra.set("claude_running", all) }.animateContentSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BusyMark(Clay, Modifier.size(15.dp)); Spacer(Modifier.width(10.dp))
            Text(L("Running") + ": " + head, Modifier.weight(1f), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(if (all) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, null, Modifier.size(20.dp), tint = Dim)
        }
        if (all) Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
            // agents first; a tap on one shows what it has done so far
            l.sortedByDescending { it.agent }.forEach { r -> var more by rememberSaveable(r.id) { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().clickable(enabled = r.steps.isNotEmpty()) { more = !more }.padding(top = 8.dp)) {
                    Icon(if (r.agent) Icons.Outlined.SmartToy else Icons.Outlined.Terminal, null, Modifier.padding(top = 1.dp).size(16.dp), tint = if (r.agent) Clay else Dim)
                    Column(Modifier.weight(1f).padding(start = 9.dp)) {
                        Row { Text(r.title.ifBlank { L(if (r.agent) "Agent" else "Command") }, Modifier.weight(1f), color = Color.White, fontSize = 13.5.sp, maxLines = if (r.agent) 2 else 1, overflow = TextOverflow.Ellipsis); Text(took(r.since), Modifier.padding(start = 8.dp), color = Dim, fontSize = 12.sp) }
                        val sub = listOf(if (r.agent) r.kind.ifBlank { L("Agent") } else "", if (r.steps.size > 1) L("%d steps").format(r.steps.size) else "").filter { it.isNotBlank() }.joinToString(" · ")
                        if (sub.isNotBlank()) Text(sub, color = Clay, fontSize = 11.5.sp, maxLines = 1)
                        if (more) r.steps.forEach { Text(it, color = Dim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        else if (r.doing.isNotBlank()) Text(r.doing, color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } }
        }
    }
}

/** Duet's tasks that are being worked on, as one line; a tap unfolds them, another folds them again. */
@Composable
private fun BusyTasks(l: List<app.booper.engine.DuetTask>, go: (app.booper.engine.DuetTask) -> Unit) {
    var all by remember { mutableStateOf(Extra.flag("duet_running", false)) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).animateContentSize()) {
        Row(Modifier.fillMaxWidth().clickable { all = !all; Extra.set("duet_running", all) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            BusyMark(Clay, Modifier.size(15.dp)); Spacer(Modifier.width(10.dp))
            Text(L("%d tasks").format(l.size) + if (all) "" else " · " + l.first().title, Modifier.weight(1f), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(if (all) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, null, Modifier.size(20.dp), tint = Dim)
        }
        if (all) Column(Modifier.heightIn(max = 230.dp).verticalScroll(rememberScrollState())) { l.forEach { x -> DuetTaskCard(x) { go(x) } } }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WorkView(w: ClaudeItem.Work, live: Boolean) {
    var open by rememberSaveable(w.id) { mutableStateOf(false) }
    var files by rememberSaveable(w.id + "files") { mutableStateOf(false) }
    if (w.steps.size == 1) { StepView(w.steps[0], live); return }
    val p = w.steps.sumOf { it.plus }; val m = w.steps.sumOf { it.minus }
    val what = w.steps.groupBy { when (it.tool) { "Bash" -> L("commands"); "Edit", "Write", "MultiEdit" -> L("edits"); "Read" -> L("files read"); "Grep", "Glob", "WebSearch", "web_search" -> L("searches"); else -> L("steps") } }.map { "${it.value.size} ${it.key}" }.joinToString(", ")
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).combinedClickable(onLongClick = { open = true; files = true }) { open = !open; files = false }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(what, Modifier.weight(1f, false), color = Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Spacer(Modifier.width(8.dp)); Counts(p, m)
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(18.dp), tint = Dim)
        }
        val edits = w.steps.filter { it.diff.isNotEmpty() && !it.failed && it.file.isNotBlank() }
        if (open && files) w.steps.map { it.file }.filter { it.isNotBlank() }.distinct().forEach { Text(it, Modifier.padding(start = 26.dp, bottom = 2.dp), color = Dim, fontSize = 12.5.sp) }
        if (open) Boxed(420) { w.steps.forEach { StepView(it, live) } } else if (live) w.steps.lastOrNull { !it.done }?.let { StepView(it, true) }
        if (edits.isNotEmpty()) Edited(w.id, edits)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemView(t: ClaudeTalk, x: ClaudeItem, app: ClaudeApp, back: (ClaudeItem.Said) -> Unit, quote: (String) -> Unit) {
    val clip = LocalClipboardManager.current; val ctx = LocalContext.current
    fun copy(s: String) { clip.setText(AnnotatedString(s)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show() }
    when (x) {
        is ClaudeItem.Said -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            val look = aiLook(true)
            AiHold(x.text, app.accId + "|ai", quote, Modifier.widthIn(max = 320.dp).clip(look.shape).background(look.back).aiEdge(look).graphicsLayer { alpha = if (x.waiting) 0.6f else 1f }.padding(horizontal = 16.dp, vertical = 11.dp), mine = true, remove = { AiGone.add(app.accId + t.id, x.id, x.text) }, rewind = if (t.canRewind(x)) ({ t.rewind(x, back) }) else null) {
                if (x.data.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { x.data.forEach { f ->
                    val p = if (t.uploading != x.id) null else if (t.kind == "chat" && f.isText()) 1f else app.going[f.bytes] ?: 0f
                    FileThumb(f, 108, remove = if (p != null && t.canTakeBack(x)) ({ if (t.takeBack(x)) back(x) }) else null, all = x.data, progress = p) } }
                x.files.filter { n -> x.data.none { it.name == n } }.forEach { f -> Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.Description, null, Modifier.size(15.dp), tint = Dim); Spacer(Modifier.width(6.dp)); Text(f, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                var all by remember(x.id) { mutableStateOf(false) }; var cut by remember(x.id) { mutableStateOf(false) }
                if (x.text.isNotBlank()) Text(remember(x.text) { markdownInline(x.text, Color(0xFF7FB2FF)) }, color = look.ink, fontSize = 16.sp, lineHeight = 22.sp, maxLines = if (all) Int.MAX_VALUE else 14, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!all) cut = it.hasVisualOverflow })
                if (!all && cut) Text(L("Show more"), Modifier.clickable { all = true }.padding(top = 6.dp), color = Dim, fontSize = 14.sp)
            }
            if (x.waiting && !x.failed) Row(verticalAlignment = Alignment.CenterVertically) {
                BusyMark(Dim, Modifier.padding(end = 6.dp).size(11.dp))
                Text(if (t.uploading == x.id) (L("Uploading files…") + " " + t.uploaded).trim() else if (x.sent) L("Sent, waiting for Claude…") else L("Sending…"), Modifier.padding(top = 3.dp, end = 6.dp), color = Dim, fontSize = 12.sp)
                if (t.canTakeBack(x)) TextButton({ if (t.takeBack(x)) back(x) }) { Text(L("Cancel"), color = Color.White) }
            }
            if (x.failed) Row(verticalAlignment = Alignment.CenterVertically) { Text(L("Not sent"), color = Minus, fontSize = 13.sp); TextButton({ t.retry(x) }) { Text(L("Try again"), color = Color.White) } }
        }
        is ClaudeItem.Answer -> Column(Modifier.fillMaxWidth()) {
            AiHold(x.text, app.accId + "|ai", quote, remove = { AiGone.add(app.accId + t.id, x.id, x.text) }) { AiAnswer(x.text) }
        }
        is ClaudeItem.Thought -> { var open by rememberSaveable(x.id) { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { open = !open }.animateContentSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.Psychology, null, Modifier.size(17.dp), tint = Dim); Spacer(Modifier.width(9.dp)); Text(if (x.live) L("Thinking…") else L("Thought"), color = Dim, fontSize = 14.sp) }
                if (open && x.text.isNotBlank()) Text(x.text, Modifier.padding(start = 26.dp, top = 6.dp), color = Dim, fontSize = 14.sp, lineHeight = 20.sp, fontStyle = FontStyle.Italic)
            } }
        is ClaudeItem.Doc -> ArtifactCard(x.title, x.kind, x.body)
        is ClaudeItem.Sent -> if (isPicture(x.name)) SentPicture(x, t) else SentCard(x, t)
        is ClaudeItem.Page -> { val ctx = LocalContext.current
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(16.dp)).clickable { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(x.url))) } }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Description, null, tint = Color.White); Spacer(Modifier.width(12.dp)); Text(L("Open artifact"), color = Color.White, fontSize = 15.sp) } }
        is ClaudeItem.Seen -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { x.files.forEach { FileThumb(it, 120, all = x.files) } }
        is ClaudeItem.Work -> WorkView(x, t.working && t.items.lastOrNull { it !is ClaudeItem.Said || !it.waiting }?.id == x.id)
        is ClaudeItem.Decide -> DuetAskCard(x.ask, app, t)
        is ClaudeItem.React -> DuetReactions(x, app, t)
        is ClaudeItem.Task -> DuetTaskCard(x.task, Modifier.clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp))) { Nav.push(Screen.ClaudeTalk(app.accId, "duet", t.id.substringBefore('#') + "#" + x.task.id, t.org)) }
        is ClaudeItem.Note -> Text(x.text, Modifier.fillMaxWidth().padding(vertical = 2.dp), color = if (x.bad) Color(0xFFFF9C9C) else Dim, fontSize = 13.5.sp)
        is ClaudeItem.Ask -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).border(1.dp, Warn.copy(alpha = 0.5f), RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(L("Claude wants to use") + " " + x.tool, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp)
            if (x.title.isNotBlank()) Text(x.title, color = Color(0xFFD5D5D8), fontSize = 14.5.sp)
            if (x.about.isNotBlank()) { val plan = x.raw.optString("tool_name") == "ExitPlanMode"; if (plan) MarkdownText(x.about, 15f) else if (x.about.startsWith("+") || x.about.startsWith("-") || "\n+" in x.about) DiffView(x.about.split('\n')) else CodeBlock(x.about, x.tool) }
            val said = AskDraft.of(x.id); var no by remember(x.id) { mutableStateOf(said.own[""].orEmpty().isNotEmpty()) }; val why = said.own[""].orEmpty()
            if (no) OutlinedTextField(why, { said.type("", it) }, Modifier.fillMaxWidth(), placeholder = { Text(L("What should it do instead?")) }, shape = RoundedCornerShape(16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!no) { Press(L("Allow"), true) { t.allow(x, true) }; if ((x.raw.optJSONArray("permission_suggestions")?.length() ?: 0) > 0 && !x.raw.optBoolean("suppress_always_allow_rule")) Press(L("Always allow"), false) { t.allow(x, true, always = true) } }
                Press(L("Deny"), no) { if (no || t.kind == "chat") { t.allow(x, false, why = why.trim()); said.done() } else no = true }
            }
        }
        is ClaudeItem.Choose -> { val said = AskDraft.of(x.id); val picked = said.picked; val own = said.own
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).border(1.dp, Clay.copy(alpha = 0.5f), RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                x.questions.forEach { q ->
                    Text(q.text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp)
                    q.options.forEach { o -> val on = o.id in picked[q.text].orEmpty()
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) Color(0xFF241711) else Color.Black).border(1.dp, if (on) Clay else Color.Transparent, RoundedCornerShape(14.dp)).clickable { picked[q.text] = if (q.many) (if (on) picked[q.text].orEmpty() - o.id else picked[q.text].orEmpty() + o.id) else listOf(o.id) }.padding(12.dp)) {
                            Column { Text(o.name, color = Color.White, fontSize = 15.sp); if (o.about.isNotBlank()) Text(o.about, color = Dim, fontSize = 13.sp) } } }
                    OutlinedTextField(own[q.text].orEmpty(), { said.type(q.text, it); if (it.isNotBlank()) picked.remove(q.text) }, Modifier.fillMaxWidth(), placeholder = { Text(L("Something else")) }, shape = RoundedCornerShape(16.dp))
                }
                val ans = x.questions.associate { q -> q.text to picked[q.text].orEmpty().joinToString(", ").ifEmpty { own[q.text].orEmpty().trim() } }
                Press(L("Send"), true, ans.values.all { it.isNotBlank() }) { t.choose(x, ans); said.done() }
            } }
    }
}

@Composable
private fun Press(t: String, main: Boolean, enabled: Boolean = true, onClick: () -> Unit) = Text(t, Modifier.clip(CircleShape).background(if (main) Color.White else Color(0xFF1E1E1E)).clickable(enabled = enabled, onClick = onClick).graphicsLayer { alpha = if (enabled) 1f else 0.4f }.padding(horizontal = 18.dp, vertical = 10.dp), color = if (main) Color.Black else Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)

@Composable
private fun ChangesSheet(t: ClaudeTalk, done: () -> Unit) = Sheet(done) {
    val l = t.changes()
    Row(Modifier.padding(horizontal = 24.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(L("Changes") + " (${l.size})", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold); Counts(l.sumOf { it.plus }, l.sumOf { it.minus }) }
    if (l.isEmpty()) Text(L("No files changed in the messages loaded so far"), Modifier.padding(24.dp), color = Dim)
    if (t.older) Text(L("Only edits in the loaded messages are counted."), Modifier.padding(horizontal = 24.dp), color = Dim, fontSize = 13.sp)
    l.forEach { f -> var open by remember(f.file) { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { open = !open }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(f.file.substringAfterLast('/'), fontSize = 15.sp); Text(f.file.substringBeforeLast('/', ""), color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }; Counts(f.plus, f.minus) }
            if (open) DiffView(f.diff, 200)
        } }
}

/** The information page of an AI conversation: what it runs on, what it has used, and the few things of Booper that make sense here. */
@Composable
private fun TalkInfo(app: ClaudeApp, t: ClaudeTalk, row: ClaudeRow, chatKey: String, done: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { app.run { app.loadUsage() } }
    val ctx = LocalContext.current; val clip = LocalClipboardManager.current
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { u -> if (u != null) { ctx.contentResolver.openOutputStream(u)?.use { o -> o.write(t.items.mapNotNull { when (it) { is ClaudeItem.Said -> "**" + L("You") + ":** " + it.text; is ClaudeItem.Answer -> it.text; is ClaudeItem.Work -> it.steps.joinToString("\n") { s -> "- `${s.tool}` ${s.title}" }; else -> null } }.joinToString("\n\n").toByteArray()) } } }
    Sheet(done) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
            Text(t.title.ifBlank { "Claude" }, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            listOf(when (t.kind) { "code" -> "Claude Code"; "duet" -> "Claude Duet"; else -> "Claude" }, t.repo, t.branch).filter { it.isNotBlank() }.joinToString(" · ").let { Text(it, color = Dim, fontSize = 13.5.sp) }
        }
        val said = t.items.count { it is ClaudeItem.Said }; val steps = t.items.filterIsInstance<ClaudeItem.Work>().sumOf { it.steps.size }; val ch = t.changes()
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun Fact(v: String, n: String) = Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(v, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1); Text(n, color = Dim, fontSize = 12.sp, maxLines = 1) }
            Fact("$said", L("messages")); Fact("$steps", L("steps")); if (t.kind == "code") { Fact("${ch.size}", L("files")); if (t.tokensOut > 0) Fact(short(t.tokensOut), "token") }
        }
        if (t.kind != "duet") ModelBody(app, t)
        UsageBody(app, t)
        Small("   " + L("Conversation"))
        if (chatKey.isNotEmpty()) { val meta by Store.meta.collectAsStateCompat(); val muted = meta[chatKey]?.muted == true; SwitchRow(Icons.Outlined.ErrorOutline, L("Mute"), null, muted) { v -> Store.editMeta(chatKey) { it.copy(muted = v) } } }
        MenuRow(Icons.Outlined.Description, L("Export chat")) { save.launch(t.title.ifBlank { "claude" }.replace(Regex("[^\\p{L}\\p{N} ._-]"), "") + ".md") }
        if (t.kind != "duet") {
            val link = "https://claude.ai/" + (if (t.kind == "code") "code/" else "chat/") + t.id.replace(Regex("^cse_"), "session_")
            MenuRow(Icons.Outlined.ContentCopy, L("Copy link")) { clip.setText(AnnotatedString(link)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show() }
            MenuRow(Icons.Outlined.MoreVert, L("Rename, archive or delete")) { menu = true }
        }
    }
    if (menu) RowMenu(app, row) { menu = false; done() }
}

@Composable private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateCompat() = androidx.compose.runtime.produceState(value) { collect { value = it } }

/** Claude at work: eight rays that breathe one after the other while the whole star turns. */
@Composable
internal fun BusyMark(color: Color, modifier: Modifier = Modifier) {
    val ms by ticking()
    androidx.compose.foundation.Canvas(modifier.size(20.dp)) {
        val turn = ms % 5200f / 5200f * 360f; val wave = ms % 1300f / 1300f
        val r = size.minDimension / 2
        for (i in 0 until 8) {
            val beat = (kotlin.math.sin(2 * Math.PI * (wave + i / 8f * 2)).toFloat() + 1f) / 2f
            val angle = Math.toRadians(turn + i * 45.0)
            val way = androidx.compose.ui.geometry.Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat())
            val tip = r * (0.55f + 0.38f * beat)
            drawLine(color, center + way * (r * 0.14f), center + way * tip, strokeWidth = r * 0.17f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            // a dot leaves the longest ray
            if (beat > 0.75f) drawCircle(color, r * 0.09f * (beat - 0.75f) * 4, center + way * (r * 0.98f))
        }
    }
}

/** The five hours' use as a ring with its number; a second, thin one inside tells how full the conversation is. */
@Composable
private fun UsageRing(used: Int?, full: Float = 0f, tap: () -> Unit) {
    val left = Extra.flag("claude_left")
    val hot = Warn; val cool = Blue
    Box(Modifier.size(44.dp).clip(CircleShape).background(Card).clickable(onClick = tap).drawBehind {
        fun ring(inset: Float, wide: Float, part: Float, c: Color) {
            val sz = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset); val o = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(Color(0xFF2A2A2A), 0f, 360f, false, o, sz, style = Stroke(wide)); drawArc(c, -90f, 360f * part, false, o, sz, style = Stroke(wide, cap = StrokeCap.Round))
        }
        if (used != null) ring(5.dp.toPx(), 3.dp.toPx(), (if (left) 100 - used else used).coerceIn(0, 100) / 100f, if (used >= 80) hot else cool)
        if (full > 0) ring(9.5.dp.toPx(), 1.5.dp.toPx(), full, if (full > 0.75f) hot else Dim)
    }, contentAlignment = Alignment.Center) {
        if (used == null) Icon(Icons.Outlined.DataUsage, L("Usage"), Modifier.size(20.dp), tint = Color.White)
        else Text("${(if (left) 100 - used else used).coerceIn(0, 100)}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** What was chosen and typed for a question of Claude's: it is still there after scrolling away, leaving the chat or closing the app. */
internal class AskDraft private constructor(private val id: String) {
    val picked = mutableStateMapOf<String, List<String>>()
    val own = mutableStateMapOf<String, String>()
    fun type(q: String, t: String) {
        own[q] = t
        val o = org.json.JSONObject(); own.forEach { (k, v) -> if (v.isNotEmpty()) o.put(k, v) }
        val e = sp().edit(); if (o.length() == 0) e.remove(id) else e.putString(id, Safe.lock(o.toString()))
        sp().all.keys.takeIf { it.size > 40 && id !in it }?.first()?.let { e.remove(it) }
        e.apply()
    }
    fun done() { all.remove(id); sp().edit().remove(id).apply() }
    companion object {
        private val all = HashMap<String, AskDraft>()
        private fun sp() = Engine.appContext().getSharedPreferences("booper_ask", 0)
        fun of(id: String) = all.getOrPut(id) { AskDraft(id).also { d ->
            runCatching { org.json.JSONObject(Safe.unlock(sp().getString(id, "").orEmpty())) }.getOrNull()?.let { o -> o.keys().forEach { k -> d.own[k] = o.optString(k) } }
        } }
    }
}

// the same pieces for Duet's screen
@Composable internal fun ClRound(icon: ImageVector, name: String, on: Boolean = false, onClick: () -> Unit) = Round(icon, name, on, onClick)
@Composable internal fun ClSheet(done: () -> Unit, content: @Composable () -> Unit) = Sheet(done, content)
@Composable internal fun ClDot(state: String, unread: Boolean) = StateDot(state, unread)
@Composable internal fun ClRing(used: Int?, tap: () -> Unit) = UsageRing(used, 0f, tap)
@Composable internal fun ClUsage(app: ClaudeApp, duet: ClaudeRow?, done: () -> Unit) = UsageSheet(app, null, duet, done)
@Composable internal fun ClChoice(name: String, sub: String, on: Boolean, onClick: () -> Unit) = Choice(name, sub, on, onClick = onClick)
@Composable internal fun ClProblem(t: String, retry: () -> Unit, web: () -> Unit) = Problem(t, retry, web)
