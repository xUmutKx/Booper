package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine
import app.booper.engine.Native
import app.booper.engine.Planned
import app.booper.engine.Safe
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private val Dim = Color(0xFF9A9A9E)
private fun tell(t: String?) = Toast.makeText(Engine.appContext(), L(t ?: "Did not work"), Toast.LENGTH_LONG).show()

/** The words of own posts as they were changed here, and whether their comments are closed, by post id. */
internal val igWords = mutableStateMapOf<String, String>()
internal val igQuiet = mutableStateMapOf<String, Boolean>()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(title: String, close: () -> Unit, content: @Composable () -> Unit) = Amoled {
    ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * 0.85f).dp)) {
            Text(title, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

/** Changes the words under an own post. */
@Composable
internal fun CaptionDialog(acc: String, p: FeedPost, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(igWords[p.id] ?: p.caption) }; var busy by remember { mutableStateOf(false) }
    Amoled { AlertDialog({ if (!busy) close() }, containerColor = Color(0xFF111111), title = { Text(L("Edit caption")) }, text = { OutlinedTextField(text, { text = it.take(2200) }, Modifier.fillMaxWidth(), maxLines = 10, enabled = !busy) },
        confirmButton = { TextButton({
            busy = true
            scope.launch { val t = text.trim(); withContext(Dispatchers.IO) { runCatching { Native.igCaption(acc, p.id, t) } }.onSuccess { igWords[p.id] = t; tell("Saved"); close() }.onFailure { tell(it.message) }; busy = false }
        }, enabled = !busy) { Text(if (busy) "…" else L("Save")) } }, dismissButton = { TextButton(close, enabled = !busy) { Text(L("Cancel")) } }) }
}

/** Takes an own post off the profile; it can be brought back from the archive. */
internal fun archivePost(acc: String, p: FeedPost) { feedScope.launch {
    withContext(Dispatchers.IO) { runCatching { Native.igArchivePost(acc, p.id, true) } }.onSuccess { FeedCache.gone(p.id); igForget(p.id); tell("Archived. You find it under your picture in the story line.") }.onFailure { tell(it.message) }
} }
internal fun closeComments(acc: String, p: FeedPost, off: Boolean) { feedScope.launch {
    withContext(Dispatchers.IO) { runCatching { Native.igCommentsOff(acc, p.id, off) } }.onSuccess { igQuiet[p.id] = off; tell(if (off) "Comments are off" else "Comments are on") }.onFailure { tell(it.message) }
} }

/** The own posts that are archived. A tap puts one back on the profile, after asking. */
@Composable
internal fun IgArchivedPosts(accId: String, close: () -> Unit) {
    val all = remember { mutableStateListOf<FeedPost>() }; val scope = rememberCoroutineScope(); val grid = rememberLazyGridState()
    var next by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(true) }; var err by remember { mutableStateOf("") }; var back by remember { mutableStateOf<FeedPost?>(null) }
    suspend fun read(on: String) {
        busy = true
        try { val o = withContext(Dispatchers.IO) { JSONObject(Native.igArchived(accId, on)) }; val a = o.getJSONArray("posts"); val fresh = (0 until a.length()).map { igFeedPost(a.getJSONObject(it)) }.filter { n -> all.none { it.id == n.id } }
            all.addAll(fresh); next = if (fresh.isEmpty()) "" else o.optString("next")
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.message ?: "Instagram"; next = "" }
        busy = false
    }
    LaunchedEffect(Unit) { read(""); snapshotFlow { ((grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= grid.layoutInfo.totalItemsCount - 9) to all.size }.collect { (near, _) -> if (near && next.isNotEmpty()) read(next) } }
    Sheet(L("Archived posts"), close) {
        if (err.isNotBlank()) Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        else if (busy && all.isEmpty()) Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { WaitRing() }
        else Text(L(if (all.isEmpty()) "Nothing here" else "Tap a post to put it back on your profile"), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Dim, fontSize = 13.sp)
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), state = grid, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(all.size, key = { all[it].id }) { i -> val p = all[i]; AsyncImage(p.media.first().url.substringBefore("#v="), null, Modifier.aspectRatio(0.8f).background(Color(0xFF1C1C1C)).clickable { back = p }, contentScale = ContentScale.Crop) }
        }
    }
    back?.let { p -> Amoled { AlertDialog({ back = null }, containerColor = Color(0xFF111111), title = { Text(L("Put this post back on your profile?")) },
        confirmButton = { TextButton({ back = null; scope.launch { withContext(Dispatchers.IO) { runCatching { Native.igArchivePost(accId, p.id, false) } }.onSuccess { all.remove(p); tell("It is on your profile again") }.onFailure { tell(it.message) } } }) { Text(L("Put back")) } },
        dismissButton = { TextButton({ back = null }) { Text(L("Cancel")) } }) } }
}

/** What waits to go out on Instagram at a set time. */
@Composable
internal fun IgPlannedList(accId: String, close: () -> Unit) = Sheet(L("Scheduled posts and stories"), close) {
    val l = Planned.items.filter { it.acc == accId }.sortedBy { it.at }
    Text(L(if (l.isEmpty()) "Nothing is scheduled. Tap the clock when you make a post or a story." else "The phone has to be on and connected at that time"), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Dim, fontSize = 13.sp)
    LazyColumn(Modifier.fillMaxSize()) { items(l.size, key = { l[it].id }) { k -> val i = l[k]; val going = Planned.on(i.id)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(i.face, null, Modifier.size(56.dp, 72.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C1C1C)), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(L(if (i.kind == "story") "Story" else "Post") + " \u00b7 " + java.text.SimpleDateFormat("d MMM EEE HH:mm", java.util.Locale.getDefault()).format(java.util.Date(i.at)), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (i.caption.isNotBlank()) Text(i.caption, fontSize = 13.sp, color = Dim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (i.problem.isNotEmpty()) Text(L(i.problem), fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                if (!going) TextButton({ Planned.now(i.id) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(L(if (i.problem.isEmpty()) "Share now" else "Send again"), color = Color.White) }
            }
            if (going) WaitRing(Modifier.size(24.dp), strokeWidth = 2.dp) else IconButton({ Planned.remove(i.id) }) { Icon(Icons.Outlined.Delete, L("Delete")) }
        }
    } }
}

/** One account as it is kept between two looks at the own circle. */
private fun JSONObject.slim() = JSONObject().put("id", optString("id")).put("user", optString("user")).put("name", optString("name")).put("pic", optString("pic"))

/** Who does not follow back, and who stopped following since the last look. The lists stay on the phone. */
@Composable
internal fun IgCircleSheet(accId: String, close: () -> Unit) {
    val file = remember { File(Engine.appContext().filesDir, "ig_circle_${Engine.hash(accId).take(24)}") }
    val cold = remember { mutableStateListOf<IgPerson>() }; val left = remember { mutableStateListOf<Pair<IgPerson, Long>>() }
    var tab by remember { mutableIntStateOf(0) }; var busy by remember { mutableStateOf(true) }; var err by remember { mutableStateOf("") }; var note by remember { mutableStateOf("") }
    var done by remember { mutableIntStateOf(0) }; var all by remember { mutableIntStateOf(0) }; var since by remember { mutableStateOf(0L) }
    /** Every page of one list. */
    suspend fun whole(kind: String): List<JSONObject> {
        val out = LinkedHashMap<String, JSONObject>(); var max = ""
        for (i in 0 until 60) {
            val o = withContext(Dispatchers.IO) { JSONObject(Native.igCircle(accId, kind, max)) }; val a = o.getJSONArray("people"); val had = out.size
            for (k in 0 until a.length()) a.getJSONObject(k).let { if (it.optString("id") !in out) { out[it.optString("id")] = it; done++ } }
            max = o.optString("next"); if (max.isBlank() || out.size == had) break
            delay(900) // asking faster gets an account limited
        }
        return out.values.toList()
    }
    LaunchedEffect(Unit) {
        try {
            val old = withContext(Dispatchers.IO) { runCatching { JSONObject(Safe.unlock(file.readText())) }.getOrNull() }
            fun gone(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }
            since = old?.optLong("at") ?: 0L
            gone(old?.optJSONArray("left")).forEach { left.add(IgPerson(it) to it.optLong("ts")) }
            val me = withContext(Dispatchers.IO) { val user = JSONObject(Native.igMe(accId)).optString("user"); IgPerson(JSONObject(Native.igProfile(accId, user)).getJSONObject("person")) }
            all = (me.followers + me.follows).toInt()
            val fans = whole("followers"); val mine = whole("following")
            val ids = fans.map { it.optString("id") }.toSet()
            // a few are always missing: closed accounts still count
            val full = fans.size >= me.followers * 0.97 - 2
            if (!full) note = L("Instagram gave only %s of your %s followers, so this list may hold people who do follow you.").format(shortNumber(fans.size.toLong()), shortNumber(me.followers))
            cold.addAll(mine.filter { it.optString("id") !in ids }.map { IgPerson(it.put("following", true)) })
            if (full) {
                val now = System.currentTimeMillis(); val before = gone(old?.optJSONArray("people")).filter { it.optString("id") !in ids }
                // each one is asked about, so that nobody is blamed for a gap in the list
                val said = before.take(40).map { o -> delay(400); o to withContext(Dispatchers.IO) { runCatching { Native.igFollowsMe(accId, o.optString("id")) }.getOrNull() } }
                val sure = said.filter { it.second == false }.map { it.first }
                val kept = gone(old?.optJSONArray("left")).filter { it.optString("id") !in ids }
                val new = sure.map { it.slim().put("ts", now) } + kept.filter { k -> sure.none { it.optString("id") == k.optString("id") } }
                left.clear(); new.forEach { left.add(IgPerson(it) to it.optLong("ts")) }
                // those not asked about yet stay on the list for the next look
                val open = before.drop(40) + said.filter { it.second != false }.map { it.first }
                withContext(Dispatchers.IO) { runCatching { file.writeText(Safe.lock(JSONObject().put("at", if (since == 0L) now else since).put("people", JSONArray((fans + open).map { it.slim() })).put("left", JSONArray(new.take(500))).toString())) } }
                if (since == 0L) since = now
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.message ?: "Instagram" }
        busy = false
    }
    Sheet(L("Who follows me back"), close) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(L("Not following back") + if (busy) "" else " ${cold.size}", L("Unfollowed you") + " ${left.size}").forEachIndexed { i, t ->
                Text(t, Modifier.clip(CircleShape).background(if (tab == i) Color.White else Color(0xFF1E1E20)).clickable { tab = i }.padding(horizontal = 14.dp, vertical = 8.dp), fontSize = 14.sp, color = if (tab == i) Color.Black else Color.White) }
        }
        if (err.isNotBlank()) Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        if (busy) { Text(L("Reading your lists") + if (all > 0) " $done/$all" else "…", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Dim, fontSize = 13.sp)
            if (all > 0) LinearProgressIndicator({ (done / all.toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), color = Color.White, trackColor = Color(0xFF2A2A2A)) }
        else if (note.isNotEmpty()) Text(note, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Dim, fontSize = 13.sp)
        if (tab == 1) Text(if (since == 0L) L("The first look only remembers who follows you") else L("Since %s. Who closed the account is here too.").format(java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(since))), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Dim, fontSize = 13.sp)
        val l = if (tab == 0) cold.map { it to 0L } else left.toList()
        LazyColumn(Modifier.fillMaxSize()) { items(l.size, key = { l[it].first.id }) { i -> val (p, ts) = l[i]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { HitRow(p.pic, p.user, listOf(p.name, stamp(ts)).filter { it.isNotBlank() }.joinToString(" \u00b7 "), null) { close(); Nav.push(Screen.IgProfile(accId, p.user)) } }
                if (tab == 0) FollowButton(accId, p, small = true) {}
            }
        } }
    }
}
