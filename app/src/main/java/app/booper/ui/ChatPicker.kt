package app.booper.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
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
fun ChatPicker(title: String, action: String, start: Set<String> = emptySet(), without: Set<String> = emptySet(), single: Boolean = false, allowNone: Boolean = false, onDismiss: () -> Unit, onDone: (Set<String>) -> Unit) {
    var q by remember { mutableStateOf("") }
    var sel by remember { mutableStateOf(start) }
    // the order stays as it was when this opened: rows must not move away from under the finger
    val all = remember {
        val live = Store.accounts.value.filter { it.enabled }.map { it.id }.toSet(); val seen = HashSet<String>()
        Store.chats.value.filterKeys { it in live }.values.flatten().filter { !isStoryChat(it.id) && !Store.meta(it.key).hidden && it.key !in without }
            .sortedWith(compareByDescending<app.booper.data.Chat> { it.key in start }.thenByDescending { if (it.order > 1_000_000_000_000L) it.order else timeRank(it.time, it.order) })
            // a merged person is one row
            .filter { c -> Store.meta(c.key).link.let { l -> l.isBlank() || seen.add(l) } }
    }
    val shown = all.filter { q.isBlank() || it.name().contains(q.trim(), true) || app.booper.engine.Contacts.name(it.title).contains(q.trim(), true) }
    fun pick(k: String) { if (single) onDone(setOf(k)) else sel = if (k in sel) sel - k else sel + k }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onDismiss) { Icon(Icons.Outlined.Close, L("Close"), tint = MaterialTheme.colorScheme.onBackground) }
                Text(title + if (!single && sel.isNotEmpty()) " · ${sel.size}" else "", Modifier.weight(1f), color = MaterialTheme.colorScheme.onBackground, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!single) TextButton({ onDone(sel) }, enabled = allowNone || sel.isNotEmpty()) { Text(action, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            }
            TextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), placeholder = { Text(L("Search")) }, singleLine = true,
                colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent), shape = RoundedCornerShape(16.dp))
            LazyColumn(Modifier.weight(1f)) {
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
    private class Part(val name: String, val mime: String, val bytes: ByteArray, val sticker: Boolean)

    fun run(from: String, msg: Message, to: Collection<String>) = scope.launch {
        val ctx = Engine.appContext()
        fun say(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()
        if (msg.media.isNotEmpty()) say(L("Forwarding…"))
        val parts = msg.media.mapNotNull { md ->
            // loaded first when it is not on the phone yet
            val f = messageFile(from, md) ?: return@mapNotNull null
            if (f.length() > 90L * 1024 * 1024) return@mapNotNull null
            val name = when (md.type) { "file" -> md.dur.substringBefore('|').ifBlank { "file" }; "video" -> "video.mp4"; "audio" -> "voice.ogg"; "sticker" -> "sticker.webp"; else -> "photo.jpg" }
            val mime = when (md.type) { "file" -> mimeOf(name); "video" -> "video/mp4"; "audio" -> "audio/ogg; codecs=opus"; "sticker" -> "image/webp"; else -> "image/jpeg" }
            withContext(Dispatchers.IO) { runCatching { f.readBytes() }.getOrNull() }?.let { Part(name, mime, it, md.type == "sticker") }
        }
        if (parts.size < msg.media.size) { say(L("The picture or file could not be loaded, nothing was forwarded")); return@launch }
        var sent = 0; val not = ArrayList<String>()
        for (k0 in to) {
            val k = Store.sendTarget(k0)
            val acc = Store.account(k.substringBefore('|'))
            when {
                parts.isEmpty() -> { Engine.send(k, msg.text); sent++ }
                acc?.network?.kind != Kind.NATIVE -> not += Store.chat(k)?.name() ?: acc?.name.orEmpty()
                else -> {
                    parts.forEachIndexed { i, p ->
                        if (p.sticker && (acc.network == Network.WHATSAPP || acc.network == Network.TELEGRAM)) Native.sendSticker(k, p.bytes)
                        else Engine.sendFile(k, p.name, p.mime, p.bytes, if (i == 0) msg.text else "")
                        delay(150)
                    }
                    sent++
                }
            }
            delay(700)
        }
        if (not.isNotEmpty()) say(L("Files cannot be forwarded to: %s").format(not.joinToString(", "))) else say(L("Sent to %d chats").format(sent))
    }
}
