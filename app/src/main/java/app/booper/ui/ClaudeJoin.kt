package app.booper.ui

import kotlinx.coroutines.flow.first
import app.booper.data.Extra
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Network
import androidx.compose.runtime.collectAsState
import app.booper.data.Store
import app.booper.engine.ClaudeApp
import app.booper.engine.ClaudeItem
import app.booper.engine.ClaudeRow
import app.booper.engine.ClaudeTalk
import app.booper.engine.Engine

/** The same conversation kept in two Claude accounts, read as one and written to from either. */
internal object ClaudeJoin {
    class Ref(val acc: String, val id: String, val org: String)
    private fun sp() = Engine.appContext().getSharedPreferences("booper_cljoin", 0)
    // one session is named "cse_…" or "session_…" depending on where it is opened from
    fun bare(id: String) = id.removePrefix("cse_").removePrefix("session_")
    private fun key(acc: String, kind: String, id: String) = "$acc|$kind|${bare(id)}"
    private fun keys(acc: String, kind: String, id: String) = listOf(key(acc, kind, id), "$acc|$kind|cse_${bare(id)}", "$acc|$kind|session_${bare(id)}")

    fun of(acc: String, kind: String, id: String): Ref? {
        if (id.isEmpty()) return null
        val p = keys(acc, kind, id).firstNotNullOfOrNull { sp().getString(it, null) }?.split('|') ?: return null
        return if (p.size == 3 && Store.account(p[0]) != null) Ref(p[0], p[1], p[2]) else null
    }
    fun set(acc: String, kind: String, id: String, org: String, with: Ref) {
        cut(acc, kind, id); cut(with.acc, kind, with.id)
        sp().edit().putString(key(acc, kind, id), "${with.acc}|${with.id}|${with.org}").putString(key(with.acc, kind, with.id), "$acc|$id|$org").apply()
    }
    fun cut(acc: String, kind: String, id: String) {
        val old = of(acc, kind, id)
        sp().edit().apply { keys(acc, kind, id).forEach { remove(it) }; if (old != null) keys(old.acc, kind, old.id).forEach { remove(it) } }.apply()
    }

    fun others(accId: String) = Store.accounts.value.filter { it.network == Network.CLAUDE_WEB && it.enabled && it.loggedIn && it.id != accId }
    fun name(accId: String) = Store.account(accId)?.name?.substringAfter("· ")?.ifBlank { null } ?: "Claude"

    /** How much of an account's fullest limit is used, in percent. */
    fun spent(accId: String) = System.currentTimeMillis().let { now -> ClaudeApp.of(accId).limits.filter { it.resets <= 0 || it.resets > now }.maxOfOrNull { it.percent } ?: 0 }
    /** A time to come: the hour while it is less than a day away, else the day. */
    fun soon(t: Long): String = if (t - System.currentTimeMillis() < 20 * 3_600_000L) java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(t)) else stamp(t)

    /** Both conversations in the order things were said; what carries no time stays behind what it followed. */
    fun merged(a: ClaudeTalk, b: ClaudeTalk?): List<Pair<ClaudeTalk, ClaudeItem>> {
        if (b == null) return a.items.distinctBy { it.id }.map { a to it }
        fun timed(t: ClaudeTalk): List<Triple<Long, ClaudeTalk, ClaudeItem>> {
            var at = 0L
            return t.items.distinctBy { it.id }.map { x -> when (x) { is ClaudeItem.Said -> if (x.at > 0) at = x.at; is ClaudeItem.Answer -> if (x.at > 0) at = x.at; else -> {} }; Triple(at, t, x) }
        }
        // the same conversation under both names is still only one
        return (timed(a) + if (b === a) emptyList() else timed(b)).sortedBy { it.first }.map { it.second to it.third }
    }
}

/** The picture chosen for an account; until one is, its number among the Claude accounts. */
@Composable
internal fun AccountFace(accId: String, size: Int) {
    val v by Engine.mediaVersion.collectAsState()
    val photo = remember(v, accId) { Engine.avatarOverride("acc|$accId") }
    if (photo != null) Avatar(photo, "", size.dp, badge = false)
    else Box(Modifier.size(size.dp).clip(CircleShape).background(Color(0xFF2A2A2A)), contentAlignment = Alignment.Center) {
        val no = Store.accounts.value.filter { it.network == Store.account(accId)?.network }.indexOfFirst { it.id == accId } + 1
        Text("$no", color = Color.White, fontSize = (size * 0.48f).sp, lineHeight = (size * 0.48f).sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Who the next message goes out as; shown once there is more than one Claude account. */
@Composable
internal fun AccountPills(accId: String, mate: String?, toMate: Boolean, onSelf: () -> Unit, onOther: (String) -> Unit) {
    val others = ClaudeJoin.others(accId)
    if (others.isEmpty()) return
    // what each has used, kept fresh while this is on the screen; asking also brings the account's name
    androidx.compose.runtime.LaunchedEffect(accId) {
        // this account first; the others only once the conversation is there, their pages would slow it down
        ClaudeApp.of(accId).let { o -> o.run { o.loadUsage() } }; kotlinx.coroutines.delay(5_000)
        while (true) { app.booper.engine.Engine.front.first { it > 0 }; app.booper.engine.Net.until(); (others.map { it.id } + accId).forEach { id -> val o = ClaudeApp.of(id); o.run { o.loadUsage() } }; kotlinx.coroutines.delay(120_000) }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        var naming by remember { mutableStateOf<String?>(null) }
        AccountEditor(naming) { naming = null }
        val named = !Extra.flag("claude_faces")
        @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
        @Composable fun One(t: String, on: Boolean, id: String?, click: () -> Unit) = if (id != null && !named) {
            Row(Modifier.clip(CircleShape).border(2.dp, if (on) Color.White else Color.Transparent, CircleShape).combinedClickable(onLongClick = { naming = id }, onClick = click).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                AccountFace(id, 30)
                if (ClaudeApp.of(id).limits.isNotEmpty()) { val p = ClaudeJoin.spent(id); Text("$p%", Modifier.padding(start = 6.dp, end = 6.dp), color = if (p >= 80) tone(0xFFFFB057) else Color.White, fontSize = 12.5.sp) }
            }
        } else Row(Modifier.clip(CircleShape).background(if (on) Color.White else Color(0xFF161616)).combinedClickable(onLongClick = { naming = id }, onClick = click)
            .padding(start = if (id != null) 4.dp else 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp).heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically) {
            if (id != null) { AccountFace(id, 26); Text(" ") }
            Text(t, color = if (on) Color.Black else Color.White, fontSize = 13.sp, maxLines = 1, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            if (id != null && ClaudeApp.of(id).limits.isNotEmpty()) { val p = ClaudeJoin.spent(id); Text("$p%", Modifier.padding(start = 6.dp), color = if (p >= 80) Color(0xFFE07A1F) else if (on) Color(0xFF6E6E72) else Color(0xFF9A9AA0), fontSize = 12.sp) }
        }
        One(ClaudeJoin.name(accId), !toMate, accId, onSelf)
        others.forEach { a -> One(ClaudeJoin.name(a.id), toMate && a.id == mate, a.id) { onOther(a.id) } }
    }
}

/** Which conversation of the other account is the same one as this. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun JoinPicker(other: String, kind: String, title: String, repo: String = "", pick: (ClaudeRow) -> Unit, fresh: () -> Unit, close: () -> Unit) {
    val app = ClaudeApp.of(other)
    LaunchedEffect(other) { app.run { if (kind == "code") app.loadSessions() else app.loadChats() } }
    var q by remember { mutableStateOf("") }
    // the same name, then the same repository, come first
    fun like(r: ClaudeRow) = if (title.isNotBlank() && r.title.equals(title, true)) 2 else if (repo.isNotBlank() && r.repo.equals(repo, true)) 1 else 0
    val rows = (if (kind == "code") app.sessions else app.chats).filter { it.kind == kind && (q.isBlank() || it.title.contains(q.trim(), true) || it.sub.contains(q.trim(), true)) }.sortedByDescending { like(it) }
    // the other account may have nothing of this kind to merge with: then that is said, and what can be done instead
    val none = q.isBlank() && rows.isEmpty() && !app.busy && app.problem.isBlank()
    val dim = Color(0xFF8E8E93); val card = Color.Black; val line = Color(0xFF2C2C2E); val clay = tone(0xFFD97757)
    ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            // the two accounts that become one conversation
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 66.dp, height = 44.dp)) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color(0xFF48484A), CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Link, null, tint = Color.White) }
                    Box(Modifier.align(Alignment.CenterEnd).size(44.dp).border(3.dp, Color.Black, CircleShape).padding(3.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color(0xFF48484A), CircleShape), contentAlignment = Alignment.Center) {
                        Text(ClaudeJoin.name(other).take(1).uppercase(), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(L("Merge with a chat of %s").format(ClaudeJoin.name(other)), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
                    if (title.isNotBlank()) Text(title, color = dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(card).border(1.dp, line, CircleShape).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, null, Modifier.size(19.dp), tint = dim)
                BasicTextField(q, { q = it }, Modifier.weight(1f).padding(start = 10.dp), singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Color.White),
                    decorationBox = { inner -> Box { if (q.isEmpty()) Text(L("Search"), color = dim, fontSize = 15.sp); inner() } })
            }
            LazyColumn(Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                item(key = "new") {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).border(1.dp, line, RoundedCornerShape(18.dp)).clickable(onClick = fresh).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(Color.Black).border(1.dp, Color(0xFF48484A), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Add, null, tint = Color.White) }
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(if (kind == "code") L("New session") else L("New chat"), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(L("It gets this conversation as a file; you tap send, and the two are merged"), color = dim, fontSize = 13.sp, lineHeight = 17.sp)
                        }
                    }
                }
                if (rows.isEmpty()) item(key = "none") { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    if (app.busy) BusyMark(clay, Modifier.size(24.dp)) else Text(app.problem.ifBlank { if (none) L("%s has nothing to merge with yet. Start a new one there above.").format(ClaudeJoin.name(other)) else L("Nothing here yet") }, color = dim, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
                items(rows.take(80), key = { it.id }) { r ->
                    val best = like(r) > 0
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(card).border(1.dp, if (best) clay else line, RoundedCornerShape(18.dp)).clickable { pick(r) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(Color.Black).border(1.dp, Color(0xFF48484A), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                            Text(r.repo.substringAfter('/').ifBlank { r.title }.trim().take(1).uppercase(), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            // the owner's picture on GitHub lies over the letter once it is there
                            if (r.repo.contains('/')) coil.compose.AsyncImage("https://github.com/" + r.repo.substringBefore('/') + ".png?size=120", null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(r.title.ifBlank { L("Chat") }, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (r.sub.isNotBlank()) Text(r.sub, color = dim, fontSize = 13.sp, maxLines = 2, lineHeight = 17.sp, overflow = TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (r.at > 0) Text(stamp(r.at), color = dim, fontSize = 12.sp)
                            if (r.state == "working") Text(L("Working…"), color = clay, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

/** An account's name and picture: several photos, a moving one or a drawn one, the same choices as for a person. */
@Composable
internal fun AccountEditor(naming: String?, close: () -> Unit) {
        var photos by remember { mutableStateOf<String?>(null) }
        var drawing by remember { mutableStateOf<String?>(null) }
        naming?.let { id ->
            var typed by remember(id) { mutableStateOf(ClaudeJoin.name(id)) }
            AlertDialog({ close() }, { TextButton({ Store.account(id)?.let { a -> if (typed.isNotBlank() && typed.trim() != ClaudeJoin.name(id)) Store.updateAccount(a.copy(name = a.name.substringBefore(" · ") + " · " + typed.trim(), custom = true)) }; close() }) { Text(L("Save")) } },
                dismissButton = { TextButton({ close() }) { Text(L("Cancel")) } }, containerColor = Color.Black, title = { Text(L("Account")) }, text = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.clip(CircleShape).clickable { photos = id; close() }) { AccountFace(id, 76) }
                        TextButton({ photos = id; close() }) { Text(L("Profile picture")) }
                        androidx.compose.material3.OutlinedTextField(typed, { typed = it }, singleLine = true, label = { Text(L("Name")) })
                        // what this account has used, and when each limit is there again
                        ClaudeApp.of(id).limits.forEach { l -> Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(l.name, fontSize = 14.sp); if (l.resets > 0) Text(whenResets(l.resets), color = Color(0xFF8E8E93), fontSize = 12.5.sp) }
                            Text("${l.percent}%", color = if (l.percent >= 80) tone(0xFFFFB057) else Color.White, fontSize = 14.sp)
                        } }
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(L("Show names next to the pictures"), Modifier.weight(1f), fontSize = 14.sp)
                            androidx.compose.material3.Switch(!Extra.flag("claude_faces"), { Extra.set("claude_faces", !it) })
                        }
                    }
                })
        }
        // the same choices as for a person: several photos, a moving one, a drawn one
        photos?.let { id -> PhotosSheet("acc|$id", face = { drawing = id; photos = null }) { photos = null } }
        drawing?.let { id -> FacePicker("acc|$id", ClaudeJoin.name(id), { photos = id; drawing = null }) { drawing = null } }
}
