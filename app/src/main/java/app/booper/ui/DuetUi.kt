package app.booper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Extra
import app.booper.data.Network
import app.booper.engine.ClaudeApp
import app.booper.engine.ClaudeItem
import app.booper.engine.ClaudeRow
import app.booper.engine.ClaudeTalk
import app.booper.engine.Duet
import app.booper.engine.DuetAsk
import app.booper.engine.DuetTask
import app.booper.engine.DuetThing
import app.booper.engine.Engine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Card = Color(0xFF0E0E0E)
private val Line = Color(0xFF232323)
private val Dim = Color(0xFF9A9A9E)

private val STATES = listOf("needs_input", "failed", "working", "idle", "", "resolved", "archived")
private fun stateName(s: String) = when (s) { "needs_input" -> L("Waits for you"); "failed" -> L("Failed"); "working" -> L("Working"); "idle" -> L("Paused"); "resolved" -> L("Done"); "archived" -> L("Archived"); else -> L("Other") }
private fun stateColor(s: String) = when (s) { "needs_input" -> tone(0xFFFFB31A); "failed" -> tone(0xFFFF5C6E); "working" -> tone(0xFFD97757); "resolved" -> tone(0xFF3FCB6B); else -> Dim }

/** Duet's sign: a white line that runs in loops around a point. It breathes slowly, and hurries while there is work. */
@Composable
internal fun DuetMark(busy: Boolean, size: Int) {
    val turn by rememberInfiniteTransition(label = "duet").animateFloat(0f, 1f, infiniteRepeatable(tween(if (busy) 1500 else 6500, easing = LinearEasing)), label = "duet")
    val high by animateFloatAsState(if (busy) 1f else 0.62f, tween(500), label = "high")
    Canvas(Modifier.size(size.dp)) {
        val w = this.size.width; val h = this.size.height; val p = Path(); val full = 2 * Math.PI
        for (i in 0..72) {
            val u = i / 72f; val edge = kotlin.math.sin(Math.PI * u).toFloat()
            val a = full * (u * 3 - turn)
            val x = w * (0.08f + 0.84f * u) + kotlin.math.cos(a).toFloat() * w * 0.13f * edge
            val y = h / 2 + kotlin.math.sin(a).toFloat() * h * 0.2f * high * edge
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        drawCircle(Color.White.copy(alpha = 0.2f + 0.12f * kotlin.math.sin(full * turn).toFloat()), w * 0.2f, center)
        drawPath(p, Color.White, style = Stroke(w * 0.04f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun DuetAskCard(a: DuetAsk, app: ClaudeApp, t: ClaudeTalk) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var own by rememberSaveable(a.msg) { mutableStateOf("") }; var sent by remember(a) { mutableStateOf<Int?>(null) }
    fun give(option: Int, text: String = "") { if (sent != null || a.closed) return; sent = option
        scope.launch { runCatching { Duet.of(app, t.id.substringBefore('#'), t.org).answer(a, option, text) }.onSuccess { t.close(); t.open() }.onFailure { sent = null; if (it is CancellationException) throw it; Toast.makeText(ctx, it.message ?: L("Did not work"), Toast.LENGTH_LONG).show() } } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).border(1.dp, if (a.closed) Line else Color(0xFF6A6A6E), RoundedCornerShape(20.dp)).animateContentSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(a.question, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp)
        if (a.about.isNotBlank()) Text(a.about, color = Dim, fontSize = 13.5.sp)
        a.options.forEach { o -> val i = o.id.toInt(); val on = a.picked == i || sent == i
            if (!a.closed || on) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) Color.White else Color(0xFF1A1A1A)).clickable(enabled = !a.closed && sent == null) { give(i) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(o.name, color = if (on) Color.Black else Color.White, fontSize = 15.sp)
                    val sub = listOf(if (o.best) L("Recommended") else "", o.about).filter { it.isNotBlank() }.joinToString(" · "); if (sub.isNotBlank()) Text(sub, color = if (on) Color(0xFF555555) else Dim, fontSize = 13.sp) }
                if (on) Icon(Icons.Outlined.Check, null, tint = Color.Black) } }
        if (a.closed) Text(if (a.said.isNotBlank()) a.said else if (a.picked < 0) L("Closed") else L("Answered"), color = Dim, fontSize = 13.5.sp)
        else {
            if (a.write) OutlinedTextField(own, { own = it }, Modifier.fillMaxWidth(), placeholder = { Text(L("Something else")) }, shape = RoundedCornerShape(16.dp), trailingIcon = { if (own.isNotBlank()) androidx.compose.material3.IconButton({ give(-2, own) }) { Icon(Icons.Outlined.ArrowUpward, L("Send"), tint = Color.White) } })
            if (a.skip) TextButton({ give(-3) }) { Text(L("Skip"), color = Dim) }
        }
    }
}

@Composable
internal fun DuetReactions(x: ClaudeItem.React, app: ClaudeApp, t: ClaudeTalk) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var list by remember(x) { mutableStateOf(x.list) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { list.filter { it.count > 0 }.forEach { r ->
        Text(r.sign + if (r.count > 1) " ${r.count}" else "", Modifier.clip(CircleShape).background(if (r.mine) Color(0xFF3A3A3C) else Card).border(1.dp, if (r.mine) Color.White else Line, CircleShape).clickable {
            val was = list; list = list.map { if (it.emoji == r.emoji) it.copy(mine = !r.mine, count = r.count + if (r.mine) -1 else 1) else it }
            scope.launch { runCatching { Duet.of(app, t.id.substringBefore('#'), t.org).react(x.msg, r) }.onFailure { list = was; if (it is CancellationException) throw it; Toast.makeText(ctx, it.message ?: L("Did not work"), Toast.LENGTH_LONG).show() } }
        }.padding(horizontal = 9.dp, vertical = 4.dp), color = Color.White, fontSize = 13.sp) } }
}

/** One task: its name, where it stands, and what it does or said last. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DuetTaskCard(t: DuetTask, m: Modifier = Modifier, hold: (() -> Unit)? = null, open: () -> Unit) = Row(m.fillMaxWidth().combinedClickable(onLongClick = hold, onClick = open).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    val w = t.workers.firstOrNull { it.working && it.of > 0 }
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        when {
            t.status == "working" && w != null -> CircularProgressIndicator({ w.done.toFloat() / w.of }, Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp, trackColor = Color(0xFF2A2A2A))
            t.status == "working" -> CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            else -> Icon(when (t.status) { "needs_input" -> Icons.Outlined.QuestionAnswer; "failed" -> Icons.Outlined.ErrorOutline; "resolved" -> Icons.Outlined.CheckCircle; "archived" -> Icons.Outlined.Archive; else -> Icons.Outlined.RadioButtonUnchecked }, null, Modifier.size(20.dp), tint = stateColor(t.status))
        }
    }
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
        Text(t.title, color = Color.White, fontSize = 16.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = if (t.unread) FontWeight.SemiBold else FontWeight.Normal)
        val sub = listOf(if (t.status.isEmpty()) "" else stateName(t.status), t.last).filter { it.isNotBlank() }.joinToString(" · ")
        if (sub.isNotBlank()) Text(sub, color = if (t.status == "needs_input") stateColor(t.status) else Dim, fontSize = 13.5.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.width(8.dp))
    if (t.unread) { Box(Modifier.size(8.dp).background(Color.White, CircleShape)); Spacer(Modifier.width(6.dp)) }
    Text(stamp(t.at), color = Dim, fontSize = 12.sp)
}

/** Duet as in Claude's own app: the conversation itself first, with its tasks, what it made and its files one tap away at the bottom. */
@Composable
fun DuetScreen(accId: String) {
    val app = remember(accId) { ClaudeApp.of(accId) }
    // the conversation of the last visit opens at once, before the list was asked for
    var room by remember(accId) { mutableStateOf(Extra.text("duet_room_$accId").split('|', limit = 3).takeIf { it.size == 3 && it[0].isNotEmpty() }?.let { ClaudeRow(it[0], "duet", it[2], "", 0, org = it[1]) }) }
    fun choose(r: ClaudeRow) { room = r; Extra.put("duet_room_$accId", r.id + "|" + r.org + "|" + r.title) }
    // whoever used the page last finds the page again
    var tab by rememberSaveable { mutableStateOf(if (Extra.flag("duet_web_$accId", false)) "web" else "chat") }
    fun go(t: String) { tab = t; if (t == "web" || t == "chat") Extra.set("duet_web_$accId", t == "web") }
    var sheet by remember { mutableStateOf("") }
    LaunchedEffect(accId) { app.run { app.loadSpaces() } }
    val rooms = app.spaces.filter { it.kind == "duet" }
    LaunchedEffect(rooms) { if (rooms.isNotEmpty() && (room == null || rooms.none { it.id == room!!.id })) choose(rooms.first()) }
    val wide = rememberSaveable { mutableStateOf(false) }
    // once opened the page stays loaded while the other tabs are looked at
    var paged by remember(accId, room?.id) { mutableStateOf(false) }
    if (tab == "web") paged = true
    val page = if (paged) rememberLinkWeb("https://claude.ai/duet" + (room?.let { "/" + it.id } ?: ""), accId, wide) else null
    BackHandler(tab != "chat") { if (tab == "web" && page?.canGoBack() == true) page.goBack() else if (tab == "web") Nav.pop() else go("chat") }
    val duet = remember(accId, room?.id) { room?.let { Duet.of(app, it.id, it.org) } }
    var error by remember(duet, tab) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    suspend fun load() { val d = duet ?: return
        try { app.start(); when (tab) { "web" -> Unit; "made" -> d.loadThings(); "files" -> d.loadFiles(); else -> d.loadTasks() }; error = "" } catch (e: CancellationException) { throw e } catch (e: Throwable) { if (tab != "chat") error = e.message ?: L("Did not work") } }
    LaunchedEffect(duet, tab) { while (true) { Engine.front.let { f -> if (f.value > 0) load() }; delay(if (tab == "tasks") 8_000 else 30_000) } }
    val bar: @Composable () -> Unit = { DuetBar(tab, duet?.tasks.orEmpty().count { it.status == "needs_input" || it.status == "failed" }) { go(it) } }
    val r = room
    if (tab == "chat" && r != null) key(r.id) {
        ClaudeTalkScreen(accId, "duet", r.id, r.org, lead = { ClRound(Icons.Outlined.Menu, L("Conversations")) { sheet = "rooms" }; DuetMark(app.talk(r.id, "duet", r.org).working, 38) }, foot = bar, more = { sheet = "more" })
    } else Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        OfflineLine()
        if (tab == "web" && page != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
                Text(r?.title ?: "Claude Duet", Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                WebKeys(page, true, wide)
                androidx.compose.material3.IconButton({ sheet = "more" }) { Icon(Icons.Outlined.MoreVert, L("Info"), tint = Color.White) }
            }
            WebPane(page, Modifier.weight(1f).fillMaxWidth())
            bar(); return@Column
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ClRound(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) { if (tab != "chat") tab = "chat" else Nav.pop() }
            ClRound(Icons.Outlined.Menu, L("Conversations")) { sheet = "rooms" }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(when (tab) { "tasks" -> L("Tasks"); "made" -> L("Artifacts"); "files" -> L("Files"); else -> "Claude Duet" }, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (r != null) Text(r.title, color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LaunchedEffect(accId, room?.id) { runCatching { app.loadUsage(room?.id.orEmpty(), room?.org.orEmpty()) }.onFailure { if (it is CancellationException) throw it } }
            if (ClaudeJoin.others(accId).isNotEmpty()) Box(Modifier.clip(CircleShape).clickable { sheet = "accounts" }) { AccountFace(accId, 40) }
            ClRing(app.limits.firstOrNull()?.percent) { sheet = "usage" }
            ClRound(Icons.Outlined.MoreVert, L("Info")) { sheet = "more" }
        }
        val wrong = error.ifBlank { if (r == null) app.problem else "" }
        if (wrong.isNotBlank()) ClProblem(wrong, { if (r == null) app.run { app.loadSpaces() } else scope.launch { load() } }) { go("web") }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(tab, transitionSpec = { (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 24 }) togetherWith fadeOut(tween(120)) }, label = "duet") { at -> when {
                duet == null || r == null -> Box(Modifier.fillMaxSize()) { Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (app.busy) DuetMark(true, 64)
                    else { Text(L("Claude did not list a Duet conversation"), color = Dim); TextButton({ app.run { app.loadSpaces() } }) { Text(L("Try again"), color = Color.White) }
                        TextButton({ go("web") }) { Text(L("Open Duet's page"), color = Color.White) } }
                } }
                at == "tasks" -> Tasks(accId, duet, r)
                at == "made" -> Made(accId, duet)
                at == "files" -> Files(duet)
                else -> Unit
            } }
        }
        bar()
    }
    when (sheet) {
        "usage" -> ClUsage(app, room) { sheet = "" }
        "accounts" -> AiAccounts(Network.CLAUDE_WEB, accId, home = { Screen.Duet(it) }) { sheet = "" }
        "rooms" -> ClSheet({ sheet = "" }) {
            Text(L("Conversations"), Modifier.padding(horizontal = 24.dp, vertical = 6.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (app.spaces.isEmpty()) Text(if (app.busy) L("Loading…") else L("Nothing here yet"), Modifier.padding(24.dp), color = Dim)
            app.spaces.forEach { x -> Row(Modifier.fillMaxWidth().clickable { sheet = ""; if (x.kind == "duet") { choose(x); if (tab != "web") go("chat") } else Nav.push(Screen.ClaudeTalk(accId, x.kind, x.id, x.org)) }.padding(horizontal = 24.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (x.kind == "duet") Icons.AutoMirrored.Outlined.Chat else Icons.Outlined.Code, null, Modifier.size(20.dp), tint = Dim); Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) { Text(x.title, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (x.id == r?.id) FontWeight.SemiBold else FontWeight.Normal)
                    if (x.sub.isNotBlank()) Text(x.sub, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                ClDot(x.state, x.unread); if (x.id == r?.id) { Spacer(Modifier.width(10.dp)); Icon(Icons.Outlined.Check, null, Modifier.size(20.dp), tint = Color.White) }
            } }
        }
        "more" -> {
            LaunchedEffect(duet) { runCatching { app.start(); duet?.loadConfig() }.onFailure { if (it is CancellationException) throw it } }
            fun web(p: String) { sheet = ""; Nav.push(Screen.Link("https://claude.ai/$p", accId)) }
            ClSheet({ sheet = "" }) {
                Text(L("Settings"), Modifier.padding(horizontal = 24.dp, vertical = 6.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                MenuRow(Icons.Outlined.Group, L("Accounts"), ClaudeJoin.name(accId)) { sheet = "accounts" }
                MenuRow(Icons.Outlined.DataUsage, L("Usage"), listOfNotNull(app.limits.firstOrNull()?.let { it.name + " · %" + it.percent }, app.gifts.takeIf { it.isNotEmpty() }?.let { l -> L("Promotional credits") + " " + l.groupBy { it.money }.map { (m, g) -> "%.2f %s".format(g.sumOf { it.left } / 100.0, m) }.joinToString(" + ") }).joinToString(" · ").ifBlank { null }) { sheet = "usage" }
                if (duet != null) MenuRow(Icons.Outlined.Tune, L("Model"), listOf(if (duet.model.isEmpty()) "" else app.modelName("code", duet.model), L("For the conversation and the tasks it starts")).filter { it.isNotBlank() }.joinToString(" · ")) { sheet = "model" }
                MenuRow(Icons.Outlined.CreditCard, L("Billing")) { web("settings/billing") }
                MenuRow(Icons.Outlined.Extension, L("Connectors")) { web("customize/connectors") }
                MenuRow(Icons.Outlined.School, L("Skills")) { web("customize/skills") }
                MenuRow(Icons.Outlined.OpenInBrowser, L("Open Duet's page")) { sheet = ""; go("web") }
            }
        }
        "model" -> { val ctx = LocalContext.current; ClSheet({ sheet = "" }) {
            Text(L("Model"), Modifier.padding(horizontal = 24.dp, vertical = 6.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            val l = app.models["code"].orEmpty().filter { !it.off }
            if (l.isEmpty()) Text(L("Loading…"), Modifier.padding(24.dp), color = Dim)
            l.forEach { m -> ClChoice(m.name, m.about, m.id == duet?.model) { sheet = ""; scope.launch { runCatching { duet?.pickModel(m.id) }.onFailure { Toast.makeText(ctx, it.message ?: L("Did not work"), Toast.LENGTH_LONG).show() } } } }
        } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DuetBar(tab: String, wait: Int, pick: (String) -> Unit) {
    // the keyboard needs the room
    if (WindowInsets.isImeVisible) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 2.dp, bottom = 6.dp).clip(CircleShape).background(Card).border(1.dp, Line, CircleShape).padding(4.dp)) {
        listOf(Triple("chat", L("Chat"), Icons.AutoMirrored.Outlined.Chat), Triple("tasks", L("Tasks"), Icons.Outlined.Checklist), Triple("made", L("Artifacts"), Icons.Outlined.AutoAwesomeMotion), Triple("files", L("Files"), Icons.Outlined.AttachFile), Triple("web", "Web", Icons.Outlined.Language)).forEach { (k, n, i) ->
            val back by animateColorAsState(if (tab == k) Color(0xFF262626) else Color.Transparent, tween(220), label = "tab")
            Column(Modifier.weight(1f).clip(CircleShape).background(back).clickable { pick(k) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box { Icon(i, null, Modifier.size(21.dp), tint = if (tab == k) Color.White else Dim)
                    if (k == "tasks" && wait > 0) Text("$wait", Modifier.align(Alignment.TopEnd).offset(x = 11.dp, y = (-4).dp).clip(CircleShape).background(Color.White).padding(horizontal = 4.dp), color = Color.Black, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold) }
                Text(n, color = if (tab == k) Color.White else Dim, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Head(t: String) = Text(t, Modifier.padding(start = 14.dp, top = 16.dp, bottom = 4.dp), color = Dim, fontSize = 14.sp, fontWeight = FontWeight.Medium)

@Composable
private fun Nothing(asked: Boolean, wrong: Boolean = false) = Box(Modifier.fillMaxWidth().padding(56.dp), contentAlignment = Alignment.Center) { if (asked) Text(L("Nothing here yet"), color = Dim) else if (!wrong) DuetMark(true, 56) }

@Composable
private fun Tasks(accId: String, d: Duet, room: ClaudeRow) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var held by remember { mutableStateOf<DuetTask?>(null) }; var naming by remember { mutableStateOf<DuetTask?>(null) }
    // finished ones are folded until they are wanted
    var open by rememberSaveable { mutableStateOf("") }
    fun act(f: suspend () -> Unit) = scope.launch { runCatching { f() }.onFailure { if (it is CancellationException) throw it; Toast.makeText(ctx, it.message ?: L("Did not work"), Toast.LENGTH_LONG).show() } }
    val by = d.tasks.groupBy { if (it.status in STATES) it.status else "" }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
        if (d.tasks.isEmpty()) item { Nothing("tasks" in d.asked) }
        STATES.filter { it in by || it in d.more && it.isNotEmpty() }.forEach { s ->
            val l = by[s].orEmpty(); val fold = s == "resolved" || s == "archived"; val shut = fold && s !in open.split(',')
            item(key = "h$s") { if (fold) Row(Modifier.fillMaxWidth().clickable { open = if (shut) "$open,$s" else open.replace(",$s", "") }, verticalAlignment = Alignment.CenterVertically) { Head(stateName(s) + " · " + l.size + if (s in d.more) "+" else ""); Icon(if (shut) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, null, Modifier.padding(start = 4.dp, top = 12.dp).size(20.dp), tint = Dim) }
                else Head((if (s.isEmpty() && by.size == 1) L("All tasks") else stateName(s)) + " · " + l.size) }
            if (!shut) items(l, key = { it.id }) { t -> DuetTaskCard(t, Modifier.animateItem().clip(RoundedCornerShape(16.dp)), { held = t }) { Nav.push(Screen.ClaudeTalk(accId, "duet", room.id + "#" + t.id, room.org)) } }
            if (!shut && s in d.more && s.isNotEmpty()) item(key = "m$s") { TextButton({ act { d.moreTasks(s) } }, Modifier.fillMaxWidth()) { Text(L("Show more"), color = Dim) } }
        }
        if ("" in d.more) item(key = "more") { TextButton({ act { d.moreTasks("") } }, Modifier.fillMaxWidth()) { Text(L("Show more"), color = Dim) } }
    }
    held?.let { t -> ClSheet({ held = null }) {
        Text(t.title, Modifier.padding(horizontal = 24.dp, vertical = 6.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        t.workers.forEach { w -> MenuRow(Icons.Outlined.Code, L("Open the coding session"), w.title.ifBlank { null }) { held = null; Nav.push(Screen.ClaudeTalk(accId, "code", w.id, room.org)) } }
        MenuRow(Icons.Outlined.Edit, L("Rename")) { naming = t; held = null }
        listOf(1 to L("Remind me tomorrow"), 7 to L("Remind me in a week")).forEach { (n, w) -> MenuRow(Icons.Outlined.Schedule, w) { held = null; act { d.remind(t, n) } } }
        val done = t.status == "resolved"
        MenuRow(if (done) Icons.Outlined.RadioButtonUnchecked else Icons.Outlined.CheckCircle, L(if (done) "Open again" else "Mark as done")) { held = null; act { d.resolve(t, !done) } }
    } }
    naming?.let { t -> var n by remember { mutableStateOf(t.title) }
        AlertDialog({ naming = null }, containerColor = Color.Black, title = { Text(L("Rename")) }, text = { OutlinedTextField(n, { n = it }) },
            confirmButton = { TextButton({ naming = null; act { d.rename(t, n.trim()) } }, enabled = n.isNotBlank()) { Text(L("Save")) } }, dismissButton = { TextButton({ naming = null }) { Text(L("Cancel")) } }) }
}

/** Brings a file over once and opens it. */
@Composable
private fun rememberOpener(d: Duet): Pair<String, (String, String, suspend () -> ByteArray) -> Unit> {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); var busy by remember { mutableStateOf("") }
    return busy to { id, name, get -> if (busy.isEmpty()) { busy = id
        scope.launch { try {
            val f = java.io.File(java.io.File(ctx.cacheDir, "media/claude/" + Engine.hash(d.id + "|" + id)), name.substringAfterLast('/').trimStart('.').takeLast(80).ifBlank { "file" })
            if (f.length() == 0L) { val b = get(); withContext(Dispatchers.IO) { f.parentFile?.mkdirs(); f.writeBytes(b) } }
            openFile(ctx, f, name)
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { Toast.makeText(ctx, e.message ?: L("Did not work"), Toast.LENGTH_LONG).show() } finally { busy = "" } } } }
}

@Composable
private fun FileLine(icon: ImageVector, name: String, sub: String, busy: Boolean, open: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = open).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp) else Icon(icon, null, Modifier.size(20.dp), tint = Color.White) }
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) { Text(name, color = Color.White, fontSize = 15.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis); if (sub.isNotBlank()) Text(sub, color = Dim, fontSize = 13.sp, maxLines = 1) }
}

@Composable
private fun Made(accId: String, d: Duet) {
    val (busy, bring) = rememberOpener(d); val scope = rememberCoroutineScope()
    fun icon(t: DuetThing) = when { t.kind.contains("image") -> Icons.Outlined.Image; t.kind.contains("slide") || t.kind.contains("pres") -> Icons.Outlined.Slideshow; t.href.isNotEmpty() -> Icons.Outlined.Language; else -> Icons.Outlined.Description }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
        if (d.things.isEmpty()) item { Nothing("things" in d.asked) }
        items(d.things, key = { it.id + it.href + it.path }) { t ->
            FileLine(icon(t), t.name, listOf(if (t.href.isNotEmpty()) L("Page") else if (t.size > 0) bytes(t.size) else "", stamp(t.at)).filter { it.isNotBlank() }.joinToString(" · "), busy == t.id + t.path) {
                if (t.href.isNotEmpty()) Nav.push(Screen.Link(t.href, accId)) else bring(t.id + t.path, t.name) { d.bytes(t) } }
        }
        if (d.moreThings.isNotEmpty()) item { TextButton({ scope.launch { runCatching { d.loadThings(true) }.onFailure { if (it is CancellationException) throw it } } }, Modifier.fillMaxWidth()) { Text(L("Show more"), color = Dim) } }
    }
}

@Composable
private fun Files(d: Duet) {
    val ctx = LocalContext.current; val (busy, bring) = rememberOpener(d); val scope = rememberCoroutineScope()
    var at by rememberSaveable(d.id) { mutableStateOf("") }; var find by rememberSaveable(d.id) { mutableStateOf("") }
    BackHandler(at.isNotEmpty()) { at = at.trimEnd('/').substringBeforeLast('/', "") }
    LaunchedEffect(at) { if (at.isNotEmpty()) runCatching { d.loadFiles(at) }.onFailure { if (it is CancellationException) throw it; Toast.makeText(ctx, it.message ?: L("Did not work"), Toast.LENGTH_LONG).show() } }
    val l = d.files[at]
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
        if (at.isNotEmpty()) item(key = "up") { FileLine(Icons.Outlined.ArrowUpward, at.trim('/').substringAfterLast('/'), L("Back"), false) { at = at.trimEnd('/').substringBeforeLast('/', "") } }
        if ((l?.size ?: 0) > 12) item(key = "find") { OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), singleLine = true, placeholder = { Text(L("Search")) }, shape = RoundedCornerShape(24.dp)) }
        if (l.isNullOrEmpty()) item { Nothing(l != null) }
        items(l.orEmpty().filter { find.isBlank() || it.name.contains(find, true) }, key = { it.path }) { f ->
            FileLine(if (f.folder) Icons.Outlined.Folder else Icons.Outlined.Description, f.name, listOf(if (f.size > 0) bytes(f.size) else "", stamp(f.at)).filter { it.isNotBlank() }.joinToString(" · "), busy == f.path) {
                if (f.folder) { find = ""; at = f.path } else bring(f.path, f.name) { d.bytes(f.path) } }
        }
    }
}
