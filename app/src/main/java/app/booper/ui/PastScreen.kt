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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
import app.booper.engine.Past
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Messages and photos of this day in earlier years. */
@Composable
fun PastScreen() {
    val all by produceState<List<Triple<Int, String, Message>>?>(null) {
        value = withContext(Dispatchers.IO) { Past.today().filter { (_, k, _) -> !(Prefs.v.chatLock && Store.meta(k).locked) } }
    }
    SubPage(L("On this day")) {
        val list = all
        if (list == null) item { Text(L("Loading…"), Modifier.padding(30.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else if (list.isEmpty()) item { Text(L("Nothing from this day in earlier years on this phone yet. From now on every day is kept here, encrypted, so this fills up with time."), Modifier.padding(30.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        list?.groupBy { it.first }?.forEach { (y, l) ->
            item { Header(if (y == 1) L("A year ago today") else L("%d years ago today").format(y)) }
            items(l) { (_, key, m) ->
                val c = Store.chat(key); val acc = Store.account(key.substringBefore('|'))
                val there = Store.messages.value[key]?.any { it.id == m.id } == true
                Row(Modifier.fillMaxWidth().clickable { if (there) Ui.jump = m.id; Nav.openChat(key) }.padding(start = 16.dp, end = 16.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c?.avatarSrc(), c?.name() ?: "?", 44.dp, acc?.network, accId = acc?.id)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row {
                            Text(Contacts.name(c?.name() ?: "?"), Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(m.time, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val who = if (m.out) L("You") + ": " else m.sender.takeIf { c?.group == true && it.isNotBlank() && !Contacts.isLid(it) }?.let { Contacts.name(it) + ": " }.orEmpty()
                        Text(who + starText(m), fontSize = 14.sp, maxLines = 6, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
                    }
                    m.media.firstOrNull { it.type == "image" || it.type == "video" }?.let { Engine.mediaFile(it.src.substringBefore("#v=")) }?.let {
                        AsyncImage(it, null, Modifier.padding(start = 10.dp).size(64.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                    }
                }
            }
        }
    }
}
