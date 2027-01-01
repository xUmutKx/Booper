package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val Dim = Color(0xFF9A9A9E)
private fun tell(t: String?) = Toast.makeText(Engine.appContext(), L(t ?: "Did not work"), Toast.LENGTH_LONG).show()

/** One comment under an Instagram post, or a reply to one. */
private class IgSaid(o: JSONObject) {
    val id: String = o.optString("id"); val user: String = o.optString("user"); val pic: String = o.optString("pic"); val text: String = o.optString("text"); val ts = o.optLong("ts"); val many = o.optLong("replies")
    var likes by mutableLongStateOf(o.optLong("likes")); var liked by mutableStateOf(o.optBoolean("liked"))
    /** Its replies once they were asked for. */
    var replies by mutableStateOf<List<IgSaid>?>(null); var open by mutableStateOf(false); var busy by mutableStateOf(false)
}
private fun saidOf(a: JSONArray) = (0 until a.length()).map { IgSaid(a.getJSONObject(it)) }

/** The comments of an Instagram post with their replies and hearts, and a field to write one or to answer one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IgCommentSheet(post: String, owner: String, close: () -> Unit) {
    val acc = igAcc() ?: return
    val list = remember(post) { mutableStateListOf<IgSaid>() }
    var next by remember(post) { mutableStateOf("") }; var busy by remember(post) { mutableStateOf(true) }
    var err by remember(post) { mutableStateOf("") }; var typed by remember(post) { mutableStateOf("") }; var round by remember(post) { mutableStateOf(0) }
    /** The comment that is being answered, and the one its replies hang under. */
    var to by remember(post) { mutableStateOf<Pair<IgSaid, IgSaid>?>(null) }
    val scope = rememberCoroutineScope(); val rows = rememberLazyListState(); val field = remember { FocusRequester() }
    suspend fun read(on: String) {
        busy = true
        try {
            val o = withContext(Dispatchers.IO) { JSONObject(Native.igComments(acc, post, on)) }; val l = saidOf(o.getJSONArray("comments"))
            if (on.isEmpty()) list.clear()
            val fresh = l.filter { n -> list.none { it.id == n.id } }
            list.addAll(fresh); next = if (fresh.isEmpty()) "" else o.optString("next"); err = ""
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.message ?: "Instagram"; next = "" }
        busy = false
    }
    suspend fun unfold(c: IgSaid) {
        c.busy = true
        withContext(Dispatchers.IO) { runCatching { saidOf(JSONArray(Native.igReplies(acc, post, c.id))) } }.onSuccess { c.replies = it; c.open = true }.onFailure { tell(it.message) }
        c.busy = false
    }
    LaunchedEffect(post, round) {
        read("")
        snapshotFlow { ((rows.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= rows.layoutInfo.totalItemsCount - 5) to list.size }.collect { (near, _) -> if (near && next.isNotEmpty()) read(next) }
    }
    fun like(c: IgSaid) {
        val on = !c.liked; c.liked = on; c.likes += if (on) 1 else -1
        scope.launch { withContext(Dispatchers.IO) { runCatching { Native.igCommentLike(acc, c.id, on) } }.onFailure { c.liked = !on; c.likes -= if (on) 1 else -1; tell(it.message) } }
    }
    fun answer(c: IgSaid, under: IgSaid) { to = c to under; typed = "@${c.user} "; scope.launch { delay(50); runCatching { field.requestFocus() } } }
    var away by remember(post) { mutableStateOf<Pair<IgSaid, IgSaid>?>(null) }
    away?.let { (c, under) -> DeleteAsk(L("Delete this comment?"), { away = null }) { away = null; scope.launch {
        // an own comment goes with the account that wrote it, any other one with the account the post belongs to
        withContext(Dispatchers.IO) { runCatching { Native.igCommentDelete(ownIg(c.user) ?: ownIg(owner) ?: acc, post, c.id) } }
            .onSuccess { if (c === under) list.remove(c) else under.replies = under.replies?.filter { it.id != c.id } }.onFailure { tell(it.message) }
    } } }
    @Composable fun Line(c: IgSaid, under: IgSaid) {
        val reply = c !== under
        Row(Modifier.fillMaxWidth().padding(start = if (reply) 56.dp else 16.dp, end = 4.dp, top = 6.dp, bottom = 2.dp)) {
            fun visit() { close(); Nav.push(Screen.IgProfile(acc, c.user)) }
            AsyncImage(c.pic, null, Modifier.padding(top = 2.dp).size(if (reply) 24.dp else 32.dp).clip(CircleShape).background(Color(0xFF1C1C1C)).clickable { visit() }, contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(c.user, Modifier.clickable { visit() }, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = nameColor(c.user))
                Text(c.text, Modifier.padding(top = 2.dp), fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stamp(c.ts), fontSize = 12.sp, color = Dim)
                    if (c.likes > 0) Text(shortNumber(c.likes) + " " + L("likes"), Modifier.padding(start = 14.dp), fontSize = 12.sp, color = Dim)
                    Text(L("Reply"), Modifier.padding(start = 8.dp).clip(CircleShape).clickable { answer(c, under) }.padding(horizontal = 8.dp, vertical = 6.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Dim)
                    if (ownIg(c.user) != null || ownIg(owner) != null) Text(L("Delete"), Modifier.clip(CircleShape).clickable { away = c to under }.padding(horizontal = 8.dp, vertical = 6.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Dim)
                }
            }
            IconButton({ like(c) }) { Icon(if (c.liked) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, L("Like"), Modifier.size(18.dp), tint = if (c.liked) Color(0xFFFF3B5C) else Dim) }
        }
    }
    Amoled {
    ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val most = (LocalConfiguration.current.screenHeightDp * 0.62f).dp
        if (list.isEmpty()) Box(Modifier.fillMaxWidth().padding(30.dp)) { if (busy) WaitRing(Modifier.size(26.dp), strokeWidth = 2.dp) else Text(err.ifBlank { L("No comments") }) }
        else LazyColumn(Modifier.fillMaxWidth().heightIn(max = most), state = rows) {
            items(list.size, key = { list[it].id }) { i -> val c = list[i]
                Column {
                    Line(c, c)
                    if (c.open) c.replies?.forEach { r -> Line(r, c) }
                    val n = maxOf(c.many, c.replies?.size?.toLong() ?: 0L)
                    if (n > 0) Text(if (c.busy) "…" else if (c.open) L("Hide the replies") else L("Show %s replies").format(shortNumber(n)),
                        Modifier.padding(start = 50.dp).clip(CircleShape).clickable(enabled = !c.busy) { if (c.open) c.open = false else if (c.replies != null) c.open = true else scope.launch { unfold(c) } }.padding(horizontal = 8.dp, vertical = 6.dp),
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Dim)
                }
            }
            if (busy) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { WaitRing(Modifier.size(24.dp), strokeWidth = 2.dp) } }
            else if (err.isNotBlank()) item { Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
        }
        fun send() {
            val t = typed.trim(); val at = to; if (t.isEmpty()) return
            typed = ""; to = null
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { Native.igComment(acc, post, t, at?.second?.id.orEmpty()) } }
                    .onSuccess { if (at == null) { round++; rows.scrollToItem(0) } else unfold(at.second) }.onFailure { typed = t; to = at; tell(it.message) }
            }
        }
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding()) {
            to?.let { (c, _) -> Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(L("Reply to %s").format(c.user), Modifier.weight(1f), fontSize = 13.sp, color = Dim, maxLines = 1)
                IconButton({ if (typed.trim() == "@${c.user}") typed = ""; to = null }, Modifier.size(32.dp)) { Icon(Icons.Outlined.Close, L("Cancel"), Modifier.size(18.dp)) }
            } }
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                // the cursor goes behind the name that is filled in for an answer
                var at by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
                val now = if (at.text == typed) at else androidx.compose.ui.text.input.TextFieldValue(typed, androidx.compose.ui.text.TextRange(typed.length))
                OutlinedTextField(now, { at = it; typed = it.text }, Modifier.weight(1f).focusRequester(field), maxLines = 4, shape = RoundedCornerShape(24.dp), placeholder = { Text(L("Add a comment")) })
                IconButton({ send() }, enabled = typed.isNotBlank()) { Icon(Icons.AutoMirrored.Outlined.Send, L("Send")) }
            }
        }
    }
    }
}

/** Who looked at an own story. [told] gets how many they are. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IgSeenBy(accId: String, media: String, asks: List<JSONObject>, told: (Long) -> Unit, close: () -> Unit, visit: (String) -> Unit) {
    val all = remember { mutableStateListOf<Pair<IgPerson, Boolean>>() }
    var next by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(true) }; var err by remember { mutableStateOf("") }; var n by remember { mutableLongStateOf(0L) }
    val rows = rememberLazyListState()
    suspend fun read(on: String) {
        busy = true
        try {
            val o = withContext(Dispatchers.IO) { JSONObject(Native.igViewers(accId, media, on)) }; val a = o.getJSONArray("people")
            val fresh = (0 until a.length()).map { a.getJSONObject(it) }.map { IgPerson(it) to it.optBoolean("liked") }.filter { x -> all.none { it.first.id == x.first.id } }
            all.addAll(fresh); next = if (fresh.isEmpty()) "" else o.optString("next"); n = maxOf(n, o.optLong("n"), all.size.toLong()); told(n)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.message ?: "Instagram"; next = "" }
        busy = false
    }
    LaunchedEffect(media) {
        read("")
        snapshotFlow { ((rows.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= rows.layoutInfo.totalItemsCount - 8) to all.size }.collect { (near, _) -> if (near && next.isNotEmpty()) read(next) }
    }
    Amoled { ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * 0.7f).dp)) {
            Text(L("Seen by") + if (busy && all.isEmpty()) "" else " $n", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (err.isNotBlank()) Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            else if (!busy && all.isEmpty()) Text(L("Nobody yet"), Modifier.padding(16.dp), color = Dim)
            LazyColumn(Modifier.fillMaxSize(), state = rows) {
                items(asks.size) { i -> Asked(accId, media, asks[i], visit) }
                items(all.size, key = { all[it].first.id }) { i -> val (p, liked) = all[i]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { HitRow(p.pic, p.user, p.name, if (p.verified) Icons.Outlined.Verified else null) { visit(p.user) } }
                        if (liked) Icon(Icons.Outlined.Favorite, L("Liked"), Modifier.padding(end = 18.dp).size(20.dp), tint = Color(0xFFFF3B5C))
                    }
                }
                if (busy) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { WaitRing(Modifier.size(26.dp), strokeWidth = 2.dp) } }
            }
        }
    } }
}

/** Finds one person on Instagram by name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IgFindOne(accId: String, hint: String, close: () -> Unit, pick: (IgPerson) -> Unit) {
    var typed by remember { mutableStateOf("") }; var found by remember { mutableStateOf<List<IgPerson>>(emptyList()) }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf("") }
    LaunchedEffect(typed) {
        val q = typed.trim().removePrefix("@"); err = ""; if (q.isEmpty()) { found = emptyList(); busy = false; return@LaunchedEffect }
        busy = true; delay(400)
        try { found = withContext(Dispatchers.IO) { JSONArray(Native.igSearch(accId, q)).let { a -> (0 until a.length()).map { IgPerson(a.getJSONObject(it)) } } } } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.message ?: "Instagram" }
        busy = false
    }
    Amoled { ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * 0.85f).dp)) {
            OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true, shape = CircleShape, placeholder = { Text(hint) }, leadingIcon = { Icon(Icons.Outlined.Search, null) })
            if (err.isNotBlank()) Text(err, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
            else if (!busy && found.isEmpty() && typed.isNotBlank()) Text(L("No results"), Modifier.padding(16.dp), color = Dim)
            LazyColumn(Modifier.fillMaxSize()) { items(found.size) { i -> val p = found[i]; HitRow(p.pic, p.user, p.name, if (p.verified) Icons.Outlined.Verified else null) { pick(p) } }
                if (busy) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { WaitRing(Modifier.size(26.dp), strokeWidth = 2.dp) } } }
        }
    } }
}

/** What came in on a poll or a question of an own story. */
@Composable
private fun Asked(acc: String, media: String, o: JSONObject, visit: (String) -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF161618)).padding(14.dp)) {
    Text(o.optString("text").ifBlank { L("Poll") }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    val options = o.optJSONArray("options"); val counts = o.optJSONArray("counts")
    if (options != null) { val n = (0 until options.length()).sumOf { counts?.optLong(it) ?: 0L }
        for (i in 0 until options.length()) { val c = counts?.optLong(i) ?: 0L; val part = if (n == 0L) 0f else c / n.toFloat()
            Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF2A2A2E))) {
                Box(Modifier.fillMaxWidth(part).height(36.dp).background(Color(0xFF4A4A52)))
                Text(options.optString(i), Modifier.align(Alignment.CenterStart).padding(start = 12.dp, end = 90.dp), fontSize = 14.sp, maxLines = 1)
                Text("$c \u00b7 ${Math.round(part * 100)}%", Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), fontSize = 13.sp, color = Dim)
            } }
    } else {
        val said = remember { mutableStateListOf<JSONObject>() }; var next by remember { mutableStateOf<String?>("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf("") }; val scope = rememberCoroutineScope()
        suspend fun read() { busy = true
            withContext(Dispatchers.IO) { runCatching { JSONObject(Native.igAnswers(acc, media, o.optString("id"), next.orEmpty())) } }
                .onSuccess { r -> val a = r.getJSONArray("answers"); for (i in 0 until a.length()) said.add(a.getJSONObject(i)); next = r.optString("next").ifBlank { null }; if (a.length() == 0) next = null }.onFailure { err = it.message ?: "Instagram"; next = null }
            busy = false }
        LaunchedEffect(Unit) { read() }
        said.forEach { a -> Column(Modifier.fillMaxWidth().clickable { visit(a.optString("user")) }.padding(top = 8.dp)) { Text(a.optString("user"), fontSize = 12.sp, color = Dim); Text(a.optString("text"), fontSize = 14.sp) } }
        if (busy) WaitRing(Modifier.padding(top = 8.dp).size(20.dp), strokeWidth = 2.dp)
        else if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        else if (said.isEmpty()) Text(L("No answers yet"), Modifier.padding(top = 6.dp), fontSize = 13.sp, color = Dim)
        else if (next != null) Text(L("Show more"), Modifier.padding(top = 4.dp).clip(CircleShape).clickable { scope.launch { read() } }.padding(8.dp), fontSize = 13.sp, color = Dim)
    }
}
