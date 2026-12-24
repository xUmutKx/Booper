package app.booper.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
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
    private fun key(acc: String, kind: String, id: String) = "$acc|$kind|$id"

    fun of(acc: String, kind: String, id: String): Ref? {
        if (id.isEmpty()) return null
        val p = sp().getString(key(acc, kind, id), null)?.split('|') ?: return null
        return if (p.size == 3 && Store.account(p[0]) != null) Ref(p[0], p[1], p[2]) else null
    }
    fun set(acc: String, kind: String, id: String, org: String, with: Ref) {
        cut(acc, kind, id); cut(with.acc, kind, with.id)
        sp().edit().putString(key(acc, kind, id), "${with.acc}|${with.id}|${with.org}").putString(key(with.acc, kind, with.id), "$acc|$id|$org").apply()
    }
    fun cut(acc: String, kind: String, id: String) {
        val old = of(acc, kind, id)
        sp().edit().apply { remove(key(acc, kind, id)); if (old != null) remove(key(old.acc, kind, old.id)) }.apply()
    }

    fun others(accId: String) = Store.accounts.value.filter { it.network == Network.CLAUDE_WEB && it.enabled && it.loggedIn && it.id != accId }
    fun name(accId: String) = Store.account(accId)?.name?.substringAfter("· ")?.ifBlank { null } ?: "Claude"

    /** Both conversations in the order things were said; what carries no time stays behind what it followed. */
    fun merged(a: ClaudeTalk, b: ClaudeTalk?): List<Pair<ClaudeTalk, ClaudeItem>> {
        if (b == null) return a.items.map { a to it }
        fun timed(t: ClaudeTalk): List<Triple<Long, ClaudeTalk, ClaudeItem>> {
            var at = 0L
            return t.items.map { x -> when (x) { is ClaudeItem.Said -> at = x.at; is ClaudeItem.Answer -> at = x.at; else -> {} }; Triple(at, t, x) }
        }
        return (timed(a) + timed(b)).sortedBy { it.first }.map { it.second to it.third }
    }
}

/** Who the next message goes out as; shown once there is more than one Claude account. */
@Composable
internal fun AccountPills(accId: String, mate: String?, toMate: Boolean, onSelf: () -> Unit, onOther: (String) -> Unit, onUnlink: () -> Unit) {
    val others = ClaudeJoin.others(accId)
    if (others.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // a long press names the account
        var naming by remember { mutableStateOf<String?>(null) }
        naming?.let { id ->
            var typed by remember(id) { mutableStateOf(ClaudeJoin.name(id)) }
            AlertDialog({ naming = null }, { TextButton({ Store.account(id)?.let { a -> if (typed.isNotBlank()) Store.updateAccount(a.copy(name = typed.trim(), custom = true)) }; naming = null }) { Text(L("Save")) } },
                dismissButton = { TextButton({ naming = null }) { Text(L("Cancel")) } }, title = { Text(L("Rename")) }, text = { androidx.compose.material3.OutlinedTextField(typed, { typed = it }, singleLine = true) })
        }
        @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
        @Composable fun One(t: String, on: Boolean, id: String?, click: () -> Unit) = Text(t, Modifier.clip(CircleShape).background(if (on) Color.White else Color(0xFF161616)).combinedClickable(onLongClick = { naming = id }, onClick = click)
            .padding(horizontal = 12.dp, vertical = 6.dp), color = if (on) Color.Black else Color.White, fontSize = 12.5.sp, maxLines = 1)
        One(ClaudeJoin.name(accId), !toMate, accId, onSelf)
        others.forEach { a -> One(ClaudeJoin.name(a.id), toMate && a.id == mate, a.id) { onOther(a.id) } }
        if (mate != null) One(L("Unmerge"), false, null, onUnlink)
    }
}

/** Which conversation of the other account is the same one as this. */
@Composable
internal fun JoinPicker(other: String, kind: String, title: String, pick: (ClaudeRow) -> Unit, fresh: () -> Unit, close: () -> Unit) {
    val app = ClaudeApp.of(other)
    LaunchedEffect(other) { app.run { if (kind == "code") app.loadSessions() else app.loadChats() } }
    val rows = (if (kind == "code") app.sessions else app.chats).filter { it.kind == kind }.sortedByDescending { it.title.equals(title, true) }
    AlertDialog(close, { TextButton(close) { Text(L("Close")) } }, containerColor = Color.Black,
        title = { Text(L("Merge with a chat of %s").format(ClaudeJoin.name(other)), fontSize = 18.sp) },
        dismissButton = { TextButton(fresh) { Text(L("New chat")) } },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (rows.isEmpty()) Text(if (app.busy) L("Loading…") else L("Nothing here yet"), color = Color.Gray)
                rows.take(60).forEach { r -> Text(r.title.ifBlank { L("Chat") }, Modifier.fillMaxWidth().clickable { pick(r) }.padding(vertical = 11.dp), maxLines = 2, fontSize = 15.sp) }
            }
        })
}
