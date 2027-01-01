package app.booper.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import app.booper.engine.AiDrafts
import app.booper.engine.AiQueue
import app.booper.engine.ClaudeApp
import app.booper.engine.ClaudeFile

/** Where a message of an assistant's screen goes: the account and the conversation. */
internal class AiTarget(val acc: String, val claude: Boolean, val kind: String, val talk: String, val org: String, val title: String)

/** Holding the send button: send this later, or see and take back what already waits for this conversation. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun AiScheduleSheet(to: AiTarget, text: String, files: List<ClaudeFile>, queued: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var after by remember { mutableStateOf("30") }
    var picking by remember { mutableStateOf(false) }
    val app = if (to.claude) remember(to.acc) { ClaudeApp.of(to.acc) } else null
    LaunchedEffect(app) { app?.run { app.loadUsage() } }
    val now = System.currentTimeMillis()
    // a used-up limit is what is waited for; with none used up, the one that resets first
    val reset = app?.limits?.filter { it.percent >= 100 && it.resets > now }?.maxOfOrNull { it.resets }
        ?: app?.limits?.filter { it.resets > now }?.minOfOrNull { it.resets }
    val there = text.isNotBlank() || files.isNotEmpty()
    fun add(at: Long, onReset: Boolean) {
        if (to.talk.isEmpty()) { Toast.makeText(ctx, L("Send one message first, then you can schedule"), Toast.LENGTH_LONG).show(); return }
        AiQueue.add(to.acc, to.claude, to.kind, to.talk, to.org, to.title, text.trim(), files, at, onReset)
        Toast.makeText(ctx, L("Scheduled") + " · " + stamp(at), Toast.LENGTH_LONG).show()
        queued(); onDismiss()
    }
    if (picking) { TimePickDialog(L("Send later"), { picking = false }) { t -> picking = false; add(t, false) }; return }
    androidx.compose.material3.ModalBottomSheet(onDismiss, containerColor = Color.Black, contentColor = Color.White, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(start = 16.dp, end = 16.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(L("Send later"), fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            @Composable fun key(t: String, main: Boolean, modifier: Modifier, click: () -> Unit) = Box(modifier.clip(CircleShape).background(if (main) Color.White else Color(0xFF161616)).clickable(onClick = click).padding(horizontal = 8.dp, vertical = 13.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                Text(t, color = if (main) Color.Black else Color.White, fontSize = 14.5.sp, maxLines = 1, softWrap = false)
            }
            if (there) {
                if (to.claude) {
                    if (reset != null) key(L("When the limit resets") + " · " + stamp(reset), true, Modifier.fillMaxWidth()) { add(reset + (after.toLongOrNull() ?: 0L) * 1000, true) }
                    else Text(L("The time of the next reset is not known yet"), fontSize = 13.sp, color = Color.Gray)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    key(L("30 min"), false, Modifier.weight(1f)) { add(System.currentTimeMillis() + 30 * 60_000L, false) }
                    key(L("1 hour"), false, Modifier.weight(1f)) { add(System.currentTimeMillis() + 3600_000L, false) }
                    key(L("5 hours"), false, Modifier.weight(1f)) { add(System.currentTimeMillis() + 5 * 3600_000L, false) }
                }
                key(L("Pick date and time"), false, Modifier.fillMaxWidth()) { picking = true }
            } else Text(L("Write the message first, then hold the send button"), fontSize = 13.sp)
            AiQueue.items.filter { it.acc == to.acc && it.talk == to.talk }.forEach { q ->
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(q.text.ifBlank { L("File") }, maxLines = 2, fontSize = 14.sp); Text((if (q.reset) L("When the limit resets") + " · " else "") + stamp(q.at), fontSize = 12.sp, color = Color.Gray) }
                    IconButton({ AiQueue.remove(q.id) }) { Icon(Icons.Outlined.Delete, L("Delete")) }
                }
            }
            if (there && to.claude) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L("Seconds after the reset"), Modifier.weight(1f), fontSize = 14.sp, color = Color.Gray)
                listOf("0", "30", "60", "120").forEach { v -> key(v, after == v, Modifier.width(52.dp)) { after = v } }
            }
        }
    }
}

/** Writes down what waits in an assistant's message box; an empty [key] is a chat that leaves no trace. */
@Composable
internal fun KeepDraft(key: String, text: String, files: List<ClaudeFile>) {
    if (key.isEmpty()) return
    val now by rememberUpdatedState(text)
    // once the typing pauses, and away from the screen's own thread: locking it in the phone's safe chip takes long enough that
    // doing it with every letter made the keyboard crawl. Leaving the screen still writes it at once.
    LaunchedEffect(key, text) {
        if (text.isEmpty()) AiDrafts.setText(key, "")
        else { kotlinx.coroutines.delay(600); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AiDrafts.setText(key, text) } }
    }
    val held = files.toList()
    LaunchedEffect(key, held) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AiDrafts.setFiles(key, held) } }
    DisposableEffect(key) { onDispose { AiDrafts.setText(key, now) } }
}
