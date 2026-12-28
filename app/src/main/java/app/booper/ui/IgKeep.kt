package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** What the button was last answered, by account and person: Instagram's own pages still show the old state for a while. */
private val stood = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()
internal fun igStands(accId: String, p: IgPerson): IgPerson {
    stood["$accId|${p.id}"]?.takeIf { System.currentTimeMillis() - it.second < 60_000L }?.let { (now, _) ->
        // a request may have been accepted meanwhile, which is newer than the answer
        if (!(now == "requested" && p.following)) { p.following = now == "following"; p.requested = now == "requested" }
    }
    return p
}

/** Follow, ask a private account, take the request back or stop following: one button that says how things stand. */
@Composable
internal fun FollowButton(accId: String, p: IgPerson, small: Boolean = false, changed: () -> Unit) {
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var busy by remember(p) { mutableStateOf(false) }
    var sure by remember(p) { mutableStateOf(false) }
    fun go(on: Boolean) {
        if (busy) return
        busy = true
        val before = p.following
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { Native.igFollow(accId, p.id, on) } }.onSuccess { now ->
                stood["$accId|${p.id}"] = now to System.currentTimeMillis()
                p.following = now == "following"; p.requested = now == "requested"
                // what a private account shows depends on it
                if (p.private && p.following != before) changed()
            }.onFailure { if (it is CancellationException) throw it; Toast.makeText(ctx, it.message?.let { m -> L(m) } ?: "Instagram", Toast.LENGTH_LONG).show() }
            busy = false
        }
    }
    // a request goes back at once; to stop following is asked first
    val undo: () -> Unit = { if (p.following) { sure = true } else { go(false) } }
    if (small) {
        if (p.following || p.requested) TextButton(undo, enabled = !busy) { Text(if (p.following) L("Unfollow") else L("Withdraw"), color = Color(0xFFAAAAAA), fontSize = 13.sp, maxLines = 1) }
        else TextButton({ go(true) }, enabled = !busy) { Text(if (p.followsMe) L("Follow back") else L("Follow"), color = Color.White, fontSize = 13.sp, maxLines = 1) }
    } else {
        val wide = Modifier.fillMaxWidth().padding(top = 8.dp)
        if (p.following || p.requested) OutlinedButton(undo, wide, enabled = !busy) { Text(if (p.following) L("Unfollow") else L("Withdraw the request")) }
        else Button({ go(true) }, wide, enabled = !busy) { Text(if (p.private) L("Send follow request") else if (p.followsMe) L("Follow back") else L("Follow")) }
    }
    if (sure) AlertDialog({ sure = false }, containerColor = Color.Black,
        title = { Text(L("Stop following %s?").format(p.user)) },
        text = if (p.private) ({ Text(L("To follow a private account again, a new request is needed.")) }) else null,
        confirmButton = { TextButton({ sure = false; go(false) }) { Text(L("Unfollow")) } },
        dismissButton = { TextButton({ sure = false }) { Text(L("Cancel")) } })
}

private class Kept(val media: String, val pic: String, val video: Boolean, val ts: Long)

/** Makes a highlight out of the running and the archived stories; with an [id] the chosen ones are added to that one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HighlightSheet(accId: String, me: String, id: String, title: String, saved: () -> Unit, close: () -> Unit) {
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var name by remember { mutableStateOf(title) }
    val all = remember { mutableStateListOf<Kept>() }
    val picked = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    val grid = rememberLazyGridState()
    suspend fun take(ids: List<String>) {
        val a = JSONArray(withContext(Dispatchers.IO) { Native.igReels(accId, ids.joinToString(",")) })
        all.addAll((0 until a.length()).map { a.getJSONObject(it) }.map { Kept(it.optString("media"), it.optString("url").substringBefore("#v="), it.optString("type") == "video", it.optLong("ts")) }
            .filter { n -> n.media.isNotBlank() && all.none { it.media == n.media } }.distinctBy { it.media })
    }
    LaunchedEffect(Unit) {
        try {
            // the running ones first; having none is no reason to stop
            runCatching { take(listOf(me)) }.onFailure { if (it is CancellationException) throw it }
            val days = JSONArray(withContext(Dispatchers.IO) { Native.igArchive(accId) }).let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("id") } }.chunked(8)
            for (part in days) {
                busy = true; take(part); busy = false
                // more of the archive only when the end comes near
                snapshotFlow { val l = grid.layoutInfo; (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= all.size - 9 }.firstTrue()
            }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { err = e.message ?: "Instagram" }
        busy = false
    }
    ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * 0.85f).dp).navigationBarsPadding().imePadding()) {
            Text(if (id.isEmpty()) L("New highlight") else L("Add stories"), Modifier.padding(horizontal = 16.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(15) }, Modifier.weight(1f), singleLine = true, shape = CircleShape, placeholder = { Text(L("Name of the highlight")) })
                Button({
                    saving = true
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { Native.igHighlightSave(accId, id, name.trim(), picked.joinToString(",")) } }
                            .onSuccess { saved(); close() }.onFailure { if (it is CancellationException) throw it; Toast.makeText(ctx, it.message ?: "Instagram", Toast.LENGTH_LONG).show() }
                        saving = false
                    }
                }, enabled = !saving && picked.isNotEmpty() && name.isNotBlank()) { Text(L("Save") + if (picked.isEmpty()) "" else " (${picked.size})") }
            }
            if (err.isNotBlank()) Text(err, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Color(0xFFFF6B6B))
            if (all.isEmpty()) Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                if (busy) CircularProgressIndicator() else if (err.isBlank()) Text(L("Your story archive is empty. Instagram keeps old stories only while the archive is turned on there."), color = Color(0xFF8E8E93))
            }
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), state = grid, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(all.size, key = { all[it].media }) { i ->
                    val k = all[i]; val at = picked.indexOf(k.media)
                    Box(Modifier.aspectRatio(0.62f).background(Color(0xFF161616)).clickable { if (at >= 0) picked.remove(k.media) else picked.add(k.media) }) {
                        AsyncImage(k.pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        if (k.video) Icon(Icons.Outlined.PlayArrow, null, Modifier.align(Alignment.TopStart).padding(5.dp).size(18.dp), tint = Color.White)
                        Text(java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(k.ts)), Modifier.align(Alignment.BottomStart).padding(5.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 7.dp, vertical = 1.dp), fontSize = 11.sp)
                        if (at >= 0) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
                        Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(if (at >= 0) Color.White else Color.Black.copy(alpha = 0.4f)).border(1.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
                            if (at >= 0) Text("${at + 1}", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
private suspend fun kotlinx.coroutines.flow.Flow<Boolean>.firstTrue() { first { it } }

/** What can be done with an own highlight: other name, more stories, gone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HighlightMenu(accId: String, h: Triple<String, String, String>, more: () -> Unit, changed: () -> Unit, close: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(h.second) }
    var busy by remember { mutableStateOf(false) }
    fun run(f: () -> Unit) {
        busy = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { f() } }.onSuccess { changed(); close() }
                .onFailure { if (it is CancellationException) throw it; Toast.makeText(ctx, it.message ?: "Instagram", Toast.LENGTH_LONG).show() }
            busy = false
        }
    }
    when (ask) {
        "name" -> AlertDialog(close, containerColor = Color.Black, title = { Text(L("Rename")) }, text = { OutlinedTextField(name, { name = it.take(15) }, singleLine = true) },
            confirmButton = { TextButton({ run { Native.igHighlightSave(accId, h.first, name.trim(), "") } }, enabled = !busy && name.isNotBlank()) { Text(L("Save")) } }, dismissButton = { TextButton(close) { Text(L("Cancel")) } })
        "gone" -> AlertDialog(close, containerColor = Color.Black, title = { Text(L("Delete") + ": " + h.second) }, text = { Text(L("The stories stay in your archive.")) },
            confirmButton = { TextButton({ run { Native.igHighlightDelete(accId, h.first) } }, enabled = !busy) { Text(L("Delete")) } }, dismissButton = { TextButton(close) { Text(L("Cancel")) } })
        else -> ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
                SheetRow(Icons.Outlined.Add, L("Add stories")) { more() }
                SheetRow(Icons.Outlined.Edit, L("Rename")) { ask = "name" }
                SheetRow(Icons.Outlined.Delete, L("Delete")) { ask = "gone" }
            }
        }
    }
}
