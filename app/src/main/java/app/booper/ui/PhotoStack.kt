package app.booper.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Message
import app.booper.engine.Engine
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

/** A message that is nothing but photos or videos can go into a stack with its neighbours. */
private fun Message.onlyMedia() = !deleted && !viewOnce && text.isBlank() && quoted.isBlank() && media.isNotEmpty() && media.all { it.type == "image" || it.type == "video" }

/**
 * Photos sent in one go (same person, at most a minute apart) become one entry. [rev] is newest first.
 * Returns the list to show, where a stack is stood for by its newest message, and the stacks by that message's id.
 */
fun photoStacks(rev: List<Message>, account: (Message) -> String): Pair<List<Message>, Map<String, List<Message>>> {
    val rows = ArrayList<Message>(); val stacks = HashMap<String, List<Message>>()
    var i = 0
    while (i < rev.size) {
        val first = rev[i]
        var j = i + 1
        if (first.onlyMedia()) while (j < rev.size) {
            val next = rev[j]
            if (!next.onlyMedia() || next.out != first.out || next.sender != first.sender || account(next) != account(first) || rev[j - 1].ts - next.ts > 60_000) break
            j++
        }
        rows.add(first)
        val run = rev.subList(i, j)
        if (first.onlyMedia() && run.sumOf { it.media.size } > 1) stacks[first.id] = run.asReversed().toList()
        i = j
    }
    return rows to stacks
}

private fun model(src0: String): Any? { val src = src0.substringBefore("#v="); return Engine.mediaFile(src) ?: src.takeIf { it.startsWith("http") } }

fun stackItems(messages: List<Message>) = messages.flatMap { m -> m.media.map { GalleryItem(it.src, it.type == "video", m) } }

/** The pile of cards in the chat: "N Photos" above the top few pictures, a tap opens them all. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoStack(messages: List<Message>, out: Boolean, indent: Boolean, sender: String, mv: Int, obscure: Boolean, chatKey: String, time: String, onLong: () -> Unit, onReply: () -> Unit) {
    val items = stackItems(messages)
    items.forEach { LaunchedEffect(it.src, mv) { if (!it.video && model(it.src) == null && !Engine.tapToLoad(chatKey)) Native.downloadMedia(chatKey, it.src) } }
    var drag by remember { mutableFloatStateOf(0f) }
    val reply by rememberUpdatedState(onReply)
    Column(Modifier.fillMaxWidth().padding(start = if (indent) 40.dp else 0.dp, top = 6.dp)
        .offset { androidx.compose.ui.unit.IntOffset(drag.toInt(), 0) }
        // a swipe replies, like on any other message
        .pointerInput(Unit) {
            sideways(can = { if (out) it < 0 else it > 0 }, onEnd = { if (kotlin.math.abs(drag) > 130f) reply(); drag = 0f }, onCancel = { drag = 0f }) { _, d ->
                drag = (drag + d * 0.5f).coerceIn(if (out) -320f else 0f, if (out) 0f else 320f)
            }
        }, horizontalAlignment = if (out) Alignment.End else Alignment.Start) {
        if (sender.isNotBlank()) Text(sender, Modifier.padding(start = 16.dp, bottom = 3.dp), fontSize = 14.sp, color = Color.Gray)
        Row(Modifier.padding(horizontal = 22.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.GridView, null, Modifier.size(16.dp))
            Text("${items.size} " + L(if (items.any { it.video }) "items" else "Photos"), Modifier.padding(start = 6.dp), fontSize = 14.sp)
        }
        Box(Modifier.padding(horizontal = 18.dp, vertical = 14.dp).size(220.dp, 260.dp).combinedClickable(onClick = { Nav.push(Screen.PhotoStack(items)) }, onLongClick = onLong),
            contentAlignment = Alignment.Center) {
            // back cards first, so the oldest picture lies on top
            items.take(3).withIndex().reversed().forEach { (i, it) ->
                Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = when (i) { 1 -> -6f; 2 -> 6f; else -> 0f } }
                    .clip(RoundedCornerShape(20.dp)).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                    val low = remember(it.src, mv) { Engine.isPreview(it.src) }
                    key(low) { AsyncImage(model(it.src), null, Modifier.fillMaxSize().then(if (obscure) Modifier.blur(24.dp) else if (low) Modifier.blur(8.dp) else Modifier), contentScale = ContentScale.Crop) }
                    if (i == 0 && it.live()) LiveMark(Modifier.align(Alignment.TopEnd))
                    if (i == 0 && it.video) Icon(Icons.Outlined.PlayArrow, null, Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), tint = Color.White)
                }
            }
        }
        // whoever saw one of them saw them all
        if (out) {
            var info by remember { mutableStateOf(false) }
            val newest = messages.maxByOrNull { it.ts }
            val seen = messages.any { it.seen }
            Box {
                Row(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(10.dp)).clickable { info = true }.padding(horizontal = 10.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (time.isNotBlank()) Text(time, fontSize = 11.sp, color = Color.Gray)
                    Ticks(seen || messages.any { it.delivered }, if (seen) Color.White else Color(0xFF6B6B70))
                }
                if (newest != null) ReceiptMenu(newest, chatKey, info) { info = false }
            }
        } else if (time.isNotBlank()) Text(time, Modifier.padding(horizontal = 22.dp), fontSize = 11.sp, color = Color.Gray)
    }
}

/** The held pile, over the menu: the top cards and how many there are. */
@Composable
internal fun HeldPile(m: Message, open: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("${m.media.size} " + L(if (m.media.any { it.type == "video" }) "items" else "Photos"), color = Color.White, fontSize = 14.sp)
        Box(Modifier.padding(horizontal = 18.dp, vertical = 12.dp).size(200.dp, 236.dp).clickable(onClick = open), contentAlignment = Alignment.Center) {
            m.media.take(3).withIndex().reversed().forEach { (i, md) ->
                Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = when (i) { 1 -> -6f; 2 -> 6f; else -> 0f } }
                    .clip(RoundedCornerShape(20.dp)).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(20.dp))) {
                    AsyncImage(model(md.src), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
        }
    }
}

/** Everything in a stack as a grid: open one, or select some to send on or save. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoStackScreen(items: List<GalleryItem>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var selecting by remember { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<Int>() }
    var sharing by remember { mutableStateOf<List<GalleryItem>?>(null) }
    var saving by remember { mutableStateOf(false) }
    fun chosen() = if (picked.isEmpty()) items else picked.sorted().map { items[it] }
    fun toggle(i: Int) { if (!picked.remove(i)) picked.add(i) }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = Color.White) }
            Text(if (selecting) picked.size.toString() else "", Modifier.weight(1f).padding(start = 8.dp), color = Color.White, fontSize = 18.sp)
            TextButton({ selecting = !selecting; picked.clear() }) { Text(L(if (selecting) "Cancel" else "Select"), color = Color.White, fontSize = 18.sp) }
        }
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(items) { i, it ->
                Box(Modifier.fillMaxWidth().aspectRatio(0.9f).combinedClickable(
                    onClick = { if (selecting) toggle(i) else Nav.push(Screen.Gallery(items, i)) },
                    onLongClick = { selecting = true; toggle(i) }), contentAlignment = Alignment.Center) {
                    AsyncImage(model(it.src), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    if (it.live() && !selecting) LiveMark(Modifier.align(Alignment.TopEnd))
                    if (it.video) Icon(Icons.Outlined.PlayArrow, null, Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), tint = Color.White)
                    if (selecting && i in picked) Icon(Icons.Outlined.CheckCircle, null, Modifier.align(Alignment.TopEnd).padding(8.dp).size(30.dp).clip(CircleShape).background(Color.Black), tint = Color.White)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton({ sharing = chosen() }) { Icon(Icons.Outlined.Share, L("Share"), tint = Color.White) }
            IconButton({
                if (!saving) feedScope.launch {
                    saving = true
                    var ok = 0; val l = chosen()
                    l.forEach { if (saveItem(ctx, it)) ok++ }
                    saving = false
                    Toast.makeText(ctx, "$ok/${l.size} " + L("saved"), Toast.LENGTH_SHORT).show()
                }
            }) { Icon(Icons.Outlined.Download, L("Download"), tint = Color.White) }
        }
    }
    sharing?.let { ShareMediaDialog(it) { sharing = null } }
}
