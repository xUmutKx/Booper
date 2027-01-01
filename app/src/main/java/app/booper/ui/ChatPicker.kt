package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.booper.data.Kind
import app.booper.data.Message
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Native
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Chats of all networks to choose from, the newest first. With [single] a tap is the answer. */
@Composable
fun ChatPicker(title: String, action: String, start: Set<String> = emptySet(), without: Set<String> = emptySet(), single: Boolean = false, allowNone: Boolean = false, sending: Boolean = false, onDismiss: () -> Unit, onDone: (Set<String>) -> Unit) {
    var q by remember { mutableStateOf("") }
    var sel by remember { mutableStateOf(start) }
    // the order stays as it was when this opened: rows must not move away from under the finger
    val all = remember {
        val live = Store.accounts.value.filter { it.enabled }.map { it.id }.toSet(); val seen = HashSet<String>()
        Store.chats.value.filterKeys { it in live }.values.flatten().filter { !isStoryChat(it.id) && !Store.meta(it.key).hidden && it.key !in without }
            // for sending on: only people and groups one can write to, nothing that was put away and no AI chats
            .filter { c -> !sending || !c.readOnly && Store.meta(c.key).let { !it.lowPriority && !it.archived } && Store.account(c.accountId)?.network?.let { n -> n.kind != app.booper.data.Kind.AI && n !in aiSites } == true }
            .map { c -> c to maxOf(if (c.order > 1_000_000_000_000L) c.order else if (c.time.isBlank()) 0L else timeRank(c.time, c.order), Store.messages.value[c.key]?.lastOrNull()?.ts ?: 0L) }
            .sortedWith(compareByDescending<Pair<app.booper.data.Chat, Long>> { it.first.key in start }.thenByDescending { it.second }).map { it.first }
            // a merged person is one row
            .filter { c -> Store.meta(c.key).link.let { l -> l.isBlank() || seen.add(l) } }
    }
    val shown = all.filter { q.isBlank() || it.name().contains(q.trim(), true) || app.booper.engine.Contacts.name(it.title).contains(q.trim(), true) }
    fun pick(k: String) { if (single) onDone(setOf(k)) else sel = if (k in sel) sel - k else sel + k }
    // the bars are measured on the app's own window: inside the dialog they cannot be relied on, and the last rows lay below its edge
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        WholeScreen()
        val low = with(androidx.compose.ui.platform.LocalDensity.current) { WindowInsets.ime.getBottom(this).toDp() }
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = bars.calculateTopPadding(), bottom = maxOf(bars.calculateBottomPadding(), low))) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onDismiss) { Icon(Icons.Outlined.Close, L("Close"), tint = MaterialTheme.colorScheme.onBackground) }
                Text(title + if (!single && sel.isNotEmpty()) " · ${sel.size}" else "", Modifier.weight(1f), color = MaterialTheme.colorScheme.onBackground, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!single) TextButton({ onDone(sel) }, enabled = allowNone || sel.isNotEmpty()) { Text(action, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            }
            TextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), placeholder = { Text(L("Search")) }, singleLine = true,
                colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent), shape = RoundedCornerShape(16.dp))
            LazyColumn(Modifier.weight(1f).fillMaxWidth().vScrollbar(state), state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
                items(shown, key = { it.key }) { c ->
                    Row(Modifier.fillMaxWidth().clickable { pick(c.key) }.padding(horizontal = 18.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(c.avatarSrc(), c.name(), 40.dp, Store.account(c.accountId)?.network, accId = c.accountId)
                        Spacer(Modifier.width(14.dp))
                        Text(c.name(), Modifier.weight(1f), color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!single) Checkbox(c.key in sel, { pick(c.key) })
                    }
                }
            }
        }
    }
}

/** Sends a message on to any number of chats, whatever network they are on. It goes on when the screen is left. */
object ForwardTo {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private class Part(val name: String, val mime: String, val file: java.io.File, val sticker: Boolean)

    fun run(from: String, msg: Message, to: Collection<String>) = scope.launch {
        val ctx = Engine.appContext()
        fun say(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()
        // one person: their chat opens at once and shows the message going out
        to.singleOrNull()?.let { if (!Engine.isOpen(it)) Nav.openChat(it) }
        val targets = to.map { Store.sendTarget(it) }
        val left = ArrayList(targets); var sent = 0; val not = ArrayList<String>()
        // the same account: the network passes the message on by itself, no file has to be here
        val old = System.currentTimeMillis() - msg.ts > 10L * 86_400_000 // WhatsApp keeps files only for a while
        if (msg.media.size == 1 && msg.ts > 0 && !msg.viewOnce) targets.filter { it.substringBefore('|') == from.substringBefore('|') }.forEach { k ->
            val net = Store.account(k.substringBefore('|'))?.network
            if ((net == Network.WHATSAPP && !old || net == Network.TELEGRAM) && Native.passOn(from, msg, k)) { left.remove(k); sent++ }
        }
        if (msg.media.isEmpty()) left.toList().forEach { k -> Engine.send(k, msg.text); sent++; left.remove(k); delay(pause(k)) }
        if (left.isNotEmpty()) {
            // what waits for its file is already seen in the chat; the cross on it calls it off
            val pid = "pending_fw" + System.currentTimeMillis()
            left.forEach { k -> if (Store.account(k.substringBefore('|'))?.network?.kind == app.booper.data.Kind.NATIVE)
                Store.mergeMessages(k, listOf(Message(pid, true, msg.text, media = msg.media, ts = System.currentTimeMillis()))) }
            if (to.size > 1) say(L("Forwarding…"))
            val parts = msg.media.mapNotNull { md ->
                // loaded first when it is not on the phone yet
                val f = messageFile(from, md) ?: return@mapNotNull null
                if (f.length() > 90L * 1024 * 1024) return@mapNotNull null
                val name = when (md.type) { "file" -> md.dur.substringBefore('|').ifBlank { "file" }; "video" -> "video.mp4"; "audio" -> "voice.ogg"; "sticker" -> "sticker.webp"; else -> "photo.jpg" }
                val mime = when (md.type) { "file" -> mimeOf(name); "video" -> "video/mp4"; "audio" -> "audio/ogg; codecs=opus"; "sticker" -> "image/webp"; else -> "image/jpeg" }
                Part(name, mime, f, md.type == "sticker")
            }
            val shown = left.filter { k -> Store.messages.value[k].orEmpty().any { it.id == pid } }.toSet()
            left.forEach { Store.removeMessage(it, pid) }
            if (parts.size < msg.media.size) { say(L("The picture or file could not be loaded, it was not forwarded")); return@launch }
            for (k in left) {
                val acc = Store.account(k.substringBefore('|'))
                if (acc?.network?.kind != app.booper.data.Kind.NATIVE) { not += Store.chat(k)?.name() ?: acc?.name.orEmpty(); continue }
                if (k !in shown) continue
                parts.forEachIndexed { i, p ->
                    if (!p.mime.contains("image/") && !p.mime.startsWith("audio/")) { Native.sendStream(k, p.mime, p.name, if (i == 0) msg.text else "") { p.file.inputStream() }; delay(150); return@forEachIndexed }
                    val bytes = withContext(Dispatchers.IO) { runCatching { p.file.readBytes() }.getOrNull() } ?: return@forEachIndexed
                    if (p.sticker && (acc.network == Network.WHATSAPP || acc.network == Network.TELEGRAM)) Native.sendSticker(k, bytes)
                    else Engine.sendFile(k, p.name, p.mime, bytes, if (i == 0) msg.text else "")
                    delay(150)
                }
                sent++
                delay(pause(k))
            }
        }
        if (not.isNotEmpty()) say(L("Files cannot be forwarded to: %s").format(not.joinToString(", "))) else if (to.size > 1) say(L("Sent to %d chats").format(sent))
    }
    /** A web page shows one chat at a time: the next one may only open when this message has left. */
    private fun pause(k: String) = if (Store.account(k.substringBefore('|'))?.network?.kind == app.booper.data.Kind.WEB) 6500L else 500L
}
