package app.booper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Message
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.Contacts
import app.booper.engine.Engine
import coil.compose.AsyncImage

/** Bookmarked messages of every network in one list, or of one chat when [key] is given. */
@Composable
fun StarredScreen(key: String) {
    val stars by Store.stars.collectAsState()
    val meta by Store.meta.collectAsState()
    val accounts by Store.accounts.collectAsState()
    val all by Store.messages.collectAsState()
    val mv by Engine.mediaVersion.collectAsState()
    var q by remember { mutableStateOf("") }
    val live = accounts.map { it.id }.toSet()
    val only = if (key.isEmpty()) null else Store.linked(key).toSet()
    val list = stars.filter { s ->
        val m = meta[s.key]
        s.key.substringBefore('|') in live && (if (only != null) s.key in only else m?.hidden != true && !(m?.locked == true && Prefs.v.chatLock))
    }.map { s -> s to (all[s.key]?.firstOrNull { it.id == s.msg.id } ?: s.msg) }
        .filter { (s, m) -> q.isBlank() || m.text.contains(q, true) || m.sender.contains(q, true) || (Store.chat(s.key)?.name() ?: "").contains(q, true) }
        .sortedByDescending { it.first.at }
    SubPage(L("Bookmarks")) {
        item { OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), singleLine = true, placeholder = { Text(L("Search")) }, shape = RoundedCornerShape(24.dp)) }
        if (list.isEmpty()) item { Text(L("No bookmarks. Hold a message and choose Bookmark."), Modifier.padding(30.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { it.first.key + "#" + it.first.msg.id }) { (s, m) ->
            val c = Store.chat(s.key); val acc = Store.account(s.key.substringBefore('|'))
            Row(Modifier.fillMaxWidth().clickable { Ui.jump = m.id; if (only != null && Nav.stack.any { it is Screen.Chat && it.key in only }) { while (Nav.stack.last() !is Screen.Chat) Nav.pop() } else Nav.openChat(s.key) }
                .padding(start = 16.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(if (mv >= 0) c?.avatarSrc() else null, c?.name() ?: "?", 44.dp, acc?.network, accId = acc?.id)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row {
                        Text(Contacts.name(c?.name() ?: "?"), Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (m.ts > 0) stamp(m.ts) else listOf(m.date, m.time).filter { it.isNotBlank() }.joinToString(" "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val who = if (m.out) L("You") + ": " else m.sender.takeIf { c?.group == true && it.isNotBlank() && !Contacts.isLid(it) }?.let { Contacts.name(it) + ": " }.orEmpty()
                    Text(who + starText(m), fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
                }
                m.media.firstOrNull { it.type == "image" || it.type == "video" || it.type == "sticker" }?.src?.substringBefore("#v=")?.let { src -> Engine.mediaFile(src) ?: src.takeIf { it.startsWith("http") } }?.let {
                    AsyncImage(it, null, Modifier.padding(start = 10.dp).size(52.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                }
                IconButton({ Store.star(s.key, m) }) { Icon(Icons.Outlined.Bookmark, L("Remove bookmark"), Modifier.size(20.dp)) }
            }
        }
    }
}

internal fun starText(m: Message): String = if (m.viewOnce) L("View-once message") else m.text.ifBlank {
    when (m.media.firstOrNull()?.type) { "image" -> L("Photo"); "video" -> L("Video"); "audio" -> L("Voice message"); "sticker" -> L("Sticker"); "file" -> m.media.first().dur.substringBefore('|').ifBlank { L("File") }; else -> L("Message") }
}
