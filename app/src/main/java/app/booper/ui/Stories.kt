package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Message
import app.booper.data.Store
import app.booper.engine.Engine
import coil.compose.AsyncImage

/** Chat ids that carry stories/statuses rather than conversations. */
fun isStoryChat(id: String) = id == "status@broadcast" || id.endsWith("@status")

/** One person's stories across networks. */
data class StoryGroup(val who: String, val net: String, val items: List<Message>) { val last get() = items.maxOf { it.ts } }

fun storyGroups(): List<StoryGroup> {
    val out = mutableListOf<StoryGroup>()
    Store.chats.value.values.flatten().filter { isStoryChat(it.id) }.forEach { c ->
        val net = Store.account(c.accountId)?.network?.title ?: ""
        Store.messages.value[c.key].orEmpty().filter { it.ts > System.currentTimeMillis() - 24 * 3600_000L || it.ts == 0L }
            .groupBy { if (it.out) "You" else it.sender.ifBlank { "?" } }
            .forEach { (who, ms) -> out += StoryGroup(who, net, ms.sortedBy { it.ts }) }
    }
    return out.sortedByDescending { it.last }
}

@Composable
fun StoriesScreen() {
    val msgs by Store.messages.collectAsState()
    val groups = remember(msgs) { storyGroups() }
    var open by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Stories"), fontSize = 22.sp, modifier = Modifier.padding(start = 8.dp))
        }
        if (groups.isEmpty()) Text(L("No stories in the last 24 hours"), Modifier.fillMaxWidth().padding(40.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn {
            items(groups.size) { i ->
                val g = groups[i]
                Row(Modifier.fillMaxWidth().clickable { open = i }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    StoryRing(g.who, 52)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(g.who, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        Text("${g.net} · ${g.items.size} · ${g.items.last().time}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    open?.let { i -> StoryViewer(groups, i) { open = null } }
}

@Composable
fun StoryRing(name: String, size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).border(2.dp, Brush.sweepGradient(listOf(Color(0xFFFEDA75), Color(0xFFFA7E1E), Color(0xFFD62976), Color(0xFF962FBF), Color(0xFFFEDA75))), CircleShape)
        .padding(4.dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
        Text(name.trimStart('~', '+', ' ').take(1).uppercase().ifBlank { "?" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size / 2.6f).sp)
    }
}

/** Full-screen story player: tap right/left to move, auto-advance, swipe through people. */
@Composable
fun StoryViewer(groups: List<StoryGroup>, start: Int, onClose: () -> Unit) {
    var gi by remember { mutableIntStateOf(start) }
    var ii by remember { mutableIntStateOf(0) }
    val g = groups.getOrNull(gi) ?: run { onClose(); return }
    val m = g.items.getOrNull(ii) ?: run { onClose(); return }
    fun next() { if (ii + 1 < g.items.size) ii++ else if (gi + 1 < groups.size) { gi++; ii = 0 } else onClose() }
    fun prev() { if (ii > 0) ii-- else if (gi > 0) { gi--; ii = 0 } }
    LaunchedEffect(gi, ii) { kotlinx.coroutines.delay(6000); next() }
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(gi, ii) {
            detectTapGestures { o -> if (o.x > size.width / 3) next() else prev() }
        }) {
            val md = m.media.firstOrNull()
            val model = md?.let { Engine.mediaFile(it.src) ?: it.src.takeIf { s -> s.startsWith("http") } }
            if (model != null) AsyncImage(model, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            if (m.text.isNotBlank()) Text(m.text, Modifier.align(if (model != null) Alignment.BottomCenter else Alignment.Center).padding(24.dp).padding(bottom = 30.dp)
                .clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = if (model != null) 0.55f else 0f)).padding(10.dp),
                color = Color.White, fontSize = if (model != null) 16.sp else 26.sp, textAlign = TextAlign.Center)
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    g.items.indices.forEach { k -> Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (k <= ii) Color.White else Color.White.copy(alpha = 0.3f))) }
                }
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    StoryRing(g.who, 34); Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) { Text(g.who, color = Color.White, fontWeight = FontWeight.SemiBold); Text(m.time, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp) }
                    IconButton(onClose) { Icon(Icons.Outlined.Close, null, tint = Color.White) }
                }
            }
        }
    }
}

/** Horizontal row of story rings shown above the inbox list. */
@Composable
fun StoriesRow() {
    val msgs by Store.messages.collectAsState()
    val groups = remember(msgs) { storyGroups() }
    if (groups.isEmpty()) return
    var open by remember { mutableStateOf<Int?>(null) }
    androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(groups.size) { i ->
            Column(Modifier.width(64.dp).clickable { open = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                StoryRing(groups[i].who, 58)
                Text(groups[i].who, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
    open?.let { i -> StoryViewer(groups, i) { open = null } }
}
