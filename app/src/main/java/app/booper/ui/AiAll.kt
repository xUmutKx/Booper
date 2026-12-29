package app.booper.ui

import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Account
import app.booper.data.Kind
import app.booper.data.Network
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.ClaudeApp
import app.booper.engine.PageAi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** One conversation of any assistant, as a row of the common list. */
private class AnyChat(val key: String, val acc: Account, val title: String, val sub: String, val at: Long, val open: () -> Unit)


/** The conversations of every assistant and every account in one list, and their settings behind one button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAllScreen() {
    val accounts by Store.accounts.collectAsState()
    val local by Store.chats.collectAsState()
    val ai = accounts.filter { it.enabled && (it.network in aiSites || it.network.kind == Kind.AI) }
    var only by rememberSaveable { mutableStateOf("") }
    var find by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by remember { mutableStateOf(false) }
    var choose by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    LaunchedEffect(ai.filter { it.loggedIn }.map { it.id }) {
        while (true) {
            app.booper.engine.Engine.front.first { it > 0 }; app.booper.engine.Net.until()
            ai.filter { it.loggedIn }.forEach { a ->
                if (a.network == Network.CLAUDE_WEB) ClaudeApp.of(a.id).let { c -> c.run { c.loadChats(); c.loadSessions() } }
                else if (PageAi.has(a.network)) PageAi.of(a.id).let { p -> p.run { p.load() } }
            }
            delay(90_000)
        }
    }

    val all = ai.flatMap { a ->
        when {
            a.network == Network.CLAUDE_WEB -> ClaudeApp.of(a.id).let { c -> (c.chats + c.sessions).map { r ->
                AnyChat(a.id + r.id, a, r.title, if (r.kind == "code") "Code" else "", r.at) { Nav.push(Screen.ClaudeTalk(a.id, r.kind, r.id, r.org)) } } }
            PageAi.has(a.network) -> PageAi.of(a.id).rows.map { r -> AnyChat(a.id + r.id, a, r.title, "", r.at) { Nav.push(Screen.AiTalk(a.id, r.id, r.title)) } }
            else -> local[a.id].orEmpty().map { c -> AnyChat(c.key, a, c.title, c.preview, c.order) { Nav.openChat(c.key) } }
        }
    }.filter { (only.isEmpty() || it.acc.id == only) && (find.isNullOrBlank() || it.title.contains(find!!, true)) }.sortedByDescending { it.at }
    val busy = ai.any { it.loggedIn && (if (it.network == Network.CLAUDE_WEB) ClaudeApp.of(it.id).busy else PageAi.has(it.network) && PageAi.of(it.id).busy) }

    fun start(a: Account) {
        choose = false
        when {
            !a.loggedIn -> Nav.push(Screen.Login(a.id))
            a.network == Network.CLAUDE_WEB -> Nav.push(aiHome(a.network, a.id))
            PageAi.has(a.network) -> Nav.push(Screen.AiTalk(a.id, "", ""))
            else -> Nav.openChat(app.booper.engine.Ai.newChat(a))
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
            Text(L("All AI chats"), Modifier.weight(1f).padding(start = 6.dp), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            IconButton({ find = if (find == null) "" else null }) { Icon(Icons.Outlined.Search, L("Search"), tint = Color.White) }
            IconButton({ choose = true }) { Icon(Icons.Outlined.Edit, L("New chat"), tint = Color.White) }
            IconButton({ settings = true }) { Icon(Icons.Outlined.Settings, L("Settings"), tint = Color.White) }
        }
        if (Ui.share != null) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(18.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(L("Choose a chat to share"), Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(L("Cancel"), color = Color.White, modifier = Modifier.clickable { Ui.share = null; Nav.home() })
        }
        find?.let { f -> OutlinedTextField(f, { find = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp), singleLine = true, placeholder = { Text(L("Search")) }, shape = RoundedCornerShape(24.dp)) }
        if (ai.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun Pick(id: String, a: Account?) = Row(Modifier.clip(CircleShape).background(if (only == id) Color(0xFF262626) else Color.Black).clickable { only = id }.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                if (a != null) { NetTile(a.network, 18.dp, a.id); Spacer(Modifier.width(8.dp)) }
                Text(if (a == null) L("All") else aiName(a.network) + if (ai.count { it.network == a.network } > 1) " · " + a.name.substringAfter("· ") else "", color = Color.White, fontSize = 13.sp, maxLines = 1)
            }
            Pick("", null); ai.forEach { Pick(it.id, it) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
            if (ai.isEmpty()) item { MenuRow(Icons.Outlined.PersonAdd, L("Add account")) { settings = true } }
            else if (all.isEmpty() && !busy) item { Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { Text(L("Nothing here yet"), color = Color(0xFF9A9A9E)) } }
            // an account that could not be read says so instead of just showing nothing
            items(ai.filter { (only.isEmpty() || it.id == only) && it.network in aiSites }.mapNotNull { a ->
                val why = if (!a.loggedIn) L("Login required") else if (a.network == Network.CLAUDE_WEB) ClaudeApp.of(a.id).problem else PageAi.of(a.id).problem
                why.takeIf { it.isNotBlank() }?.let { a to it }
            }, key = { "why" + it.first.id }) { (a, why) ->
                Text(a.name + ": " + why, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { Nav.push(Screen.Login(a.id)) }.padding(14.dp), color = Color.White, fontSize = 13.sp)
            }
            // one part for each assistant, closed until it is tapped; a search or a chosen assistant shows everything at once
            val rows = ArrayList<Any>()
            if (only.isEmpty() && find.isNullOrBlank() && ai.size > 1 && AiInbox.parts) ai.forEach { a -> val l = all.filter { it.acc.id == a.id }
                if (l.isNotEmpty()) { rows.add(a to l); if (app.booper.data.Extra.flag("ai_open_" + a.id)) rows.addAll(l) } } else rows.addAll(all)
            items(rows, key = { r -> if (r is AnyChat) r.key else "part" + ((r as Pair<*, *>).first as Account).id }) { r ->
                if (r !is AnyChat) {
                    val a = (r as Pair<*, *>).first as Account; val l = r.second as List<*>; val flag = "ai_open_" + a.id; val open = app.booper.data.Extra.flag(flag)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { app.booper.data.Extra.set(flag, !open) }.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        NetTile(a.network, 26.dp, a.id); Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(aiName(a.network) + if (ai.count { it.network == a.network } > 1) " · " + a.name.substringAfter("· ") else "", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!open) Text((l.firstOrNull() as? AnyChat)?.title.orEmpty(), color = Color(0xFF9A9A9E), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("${l.size}", Modifier.padding(horizontal = 8.dp), color = Color(0xFF9A9A9E), fontSize = 13.sp)
                        Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = Color(0xFF9A9A9E))
                    }
                    return@items
                }
                val c: AnyChat = r
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { c.open() }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    NetTile(c.acc.network, 22.dp, c.acc.id); Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.title, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (c.sub.isNotBlank()) Text(c.sub, color = Color(0xFF9A9A9E), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(10.dp)); Text(stamp(c.at), color = Color(0xFF9A9A9E), fontSize = 12.sp)
                }
            }
        }
        val whom = ai.firstOrNull { it.id == only && it.loggedIn } ?: ai.firstOrNull { it.loggedIn && (it.network in aiSites) }
        if (whom != null && whom.network in aiSites && Ui.share == null) AskBar(L("Ask") + " " + aiName(whom.network)) { q ->
            val no = System.nanoTime()
            if (whom.network == Network.CLAUDE_WEB) { ClaudeApp.of(whom.id).talk("", "chat", "", false, no).send(q); Nav.push(Screen.ClaudeTalk(whom.id, "chat", "", "", no = no)) }
            else { PageAi.of(whom.id).talk("", "", "", false, no).send(q, emptyList()); Nav.push(Screen.AiTalk(whom.id, "", "", no = no)) }
        }
    }

    if (choose) ModalBottomSheet({ choose = false }, containerColor = Color.Black, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            ai.forEach { a -> MenuRow(Icons.Outlined.Edit, a.name, sub = aiName(a.network)) { start(a) } }
        }
    }
    if (settings) ModalBottomSheet({ settings = false }, containerColor = Color.Black, contentColor = Color.White) {
        val s by Prefs.s.collectAsState()
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            SwitchRow(Icons.Outlined.ChatBubbleOutline, L("Look like a normal chat"), L("Bubbles in your colors instead of its own look"), s.aiBubbles) { v -> Prefs.update { it.copy(aiBubbles = v) } }
            accounts.filter { it.network in aiSites || it.network.kind == Kind.AI }.forEach { a ->
                Row(Modifier.fillMaxWidth().clickable { settings = false; Nav.push(Screen.Login(a.id)) }.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    NetTile(a.network, 24.dp, a.id); Spacer(Modifier.width(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, color = Color.White, fontSize = 16.sp)
                        Text(if (a.loggedIn) L("Connected") else L("Login required"), color = Color(0xFF9A9A9E), fontSize = 12.5.sp)
                    }
                }
            }
            SwitchRow(Icons.Outlined.ExpandLess, L("One part for each assistant"), L("Off: all chats in one list, newest first"), AiInbox.parts) { v -> AiInbox.parts = v }
            SwitchRow(Icons.Outlined.Inbox, L("Show AI chats in the inbox too"), null, AiInbox.show) { v -> AiInbox.show = v }
            aiSites.forEach { n -> MenuRow(Icons.Outlined.PersonAdd, L("Add account") + ": " + aiName(n)) { settings = false; addAi(n, ctx) } }
            MenuRow(Icons.Outlined.PersonAdd, L("All accounts")) { settings = false; Nav.push(Screen.Accounts) }
        }
    }
}

/** A box to type a question into right where the lists are. */
@Composable
internal fun AskBar(hint: String, open: (() -> Unit)? = null, send: (String) -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(RoundedCornerShape(28.dp)).background(Color.Black).border(1.dp, Color(0xFF262626), RoundedCornerShape(28.dp)).padding(start = if (open == null) 18.dp else 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        // the empty chat itself, for attaching something or leaving no trace
        if (open != null) Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = open), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Add, L("New chat"), tint = Color.White) }
        BasicTextField(q, { q = it }, Modifier.weight(1f), textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Color.White), maxLines = 5,
            decorationBox = { inner -> Box { if (q.isEmpty()) Text(hint, color = Color(0xFF9A9A9E), fontSize = 16.sp); inner() } })
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (q.isBlank()) Color(0xFF1E1E1E) else Color.White).clickable(enabled = q.isNotBlank()) { val t = q.trim(); q = ""; send(t) }, contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.ArrowUpward, L("Send"), Modifier.size(20.dp), tint = if (q.isBlank()) Color(0xFF9A9A9E) else Color.Black)
        }
    }
}
