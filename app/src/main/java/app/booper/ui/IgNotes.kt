package app.booper.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private fun tell(t: String?) = Toast.makeText(Engine.appContext(), t, Toast.LENGTH_LONG).show()

/** A search over Instagram's music; a tap picks the song, the cross lets it go. */
@Composable
internal fun SongPicker(accId: String, song: JSONObject?, pick: (JSONObject?) -> Unit) {
    var find by remember { mutableStateOf("") }
    var songs by remember { mutableStateOf(listOf<JSONObject>()) }
    LaunchedEffect(find) {
        val q = find.trim()
        if (q.isEmpty()) { songs = emptyList(); return@LaunchedEffect }
        delay(500)
        withContext(Dispatchers.IO) { runCatching { val a = JSONArray(Native.igMusic(accId, q)); (0 until a.length()).map { a.getJSONObject(it) } } }
            .onSuccess { songs = it.take(8) }.onFailure { if (it !is kotlinx.coroutines.CancellationException) tell(it.message) }
    }
    if (song != null) Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.MusicNote, null)
        Text(song.optString("title") + " · " + song.optString("artist"), Modifier.weight(1f).padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton({ pick(null) }) { Icon(Icons.Outlined.Close, L("Delete")) }
    } else Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(L("Add a song")) }, leadingIcon = { Icon(Icons.Outlined.Search, null) })
        songs.forEach { t ->
            Column(Modifier.fillMaxWidth().clickable { pick(t); find = "" }.padding(vertical = 6.dp)) {
                Text(t.optString("title"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.optString("artist"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

private class IgNoteRow(val id: String, val userId: String, val user: String, val pic: String, val text: String, val song: String, val mine: Boolean)

private val noteCache = mutableStateOf(listOf<IgNoteRow>())
/** When the notes were read last; 0 makes the next look read them again. */
private var notesAt = 0L

/** Instagram Notes: faces with what they say or play above them; the first place is the own note. */
@Composable
fun NotesRow() {
    val accounts by Store.accounts.collectAsState()
    val acc = accounts.firstOrNull { it.enabled && it.network == Network.INSTAGRAM }?.id ?: return
    var notes by noteCache
    var err by remember { mutableStateOf("") }
    var round by remember { mutableStateOf(0) }
    var open by remember { mutableStateOf<IgNoteRow?>(null) }
    var writing by remember { mutableStateOf(false) }
    LaunchedEffect(acc, round) {
        if (round == 0 && notes.isNotEmpty() && System.currentTimeMillis() - notesAt < 5 * 60_000L) return@LaunchedEffect
        withContext(Dispatchers.IO) { runCatching {
            val a = JSONArray(Native.igNotes(acc))
            (0 until a.length()).map { a.getJSONObject(it).let { o -> IgNoteRow(o.optString("id"), o.optString("userId"), o.optString("user"), o.optString("pic"), o.optString("text"), o.optString("song"), o.optBoolean("mine")) } }
        } }.onSuccess { notes = it; notesAt = System.currentTimeMillis(); err = "" }.onFailure { err = it.message.orEmpty() }
    }
    if (err.isNotBlank()) Text(err, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val mine = notes.firstOrNull { it.mine }
    val line = listOf(mine) + notes.filter { !it.mine }.sortedByDescending { isPinnedPerson(it.user) }
    LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(line.size) { i ->
            val n = line[i]
            Column(Modifier.width(84.dp).clickable { if (n == null || n.mine) writing = true else open = n }, horizontalAlignment = Alignment.CenterHorizontally) {
                // the bubble stands above the face, not on it
                Box(Modifier.height(44.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    val say = listOfNotNull(n?.text?.takeIf { it.isNotBlank() }, n?.song?.takeIf { it.isNotBlank() }).joinToString("\n")
                    if (say.isNotBlank()) Text(say, Modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
                        color = Color.White, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
                Box(Modifier.padding(top = 3.dp).size(52.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape), contentAlignment = Alignment.Center) {
                    if (n == null) Icon(Icons.Outlined.Add, null, tint = Color.White)
                    else AsyncImage(n.pic, null, Modifier.size(52.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                }
                Text(if (n == null || n.mine) L("Your note") else n.user, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (writing) NoteDialog(acc, mine) { changed -> writing = false; if (changed) round++ }
    open?.let { n -> ReadNoteDialog(acc, n) { open = null } }
}

@Composable
private fun NoteDialog(accId: String, old: IgNoteRow?, done: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var song by remember { mutableStateOf<JSONObject?>(null) }
    var close by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun run(f: () -> Unit) {
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { f() } }
            busy = false
            r.onSuccess { done(true) }.onFailure { tell(it.message) }
        }
    }
    AlertDialog(onDismissRequest = { if (!busy) done(false) }, title = { Text(L("Your note")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (old != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(listOf(old.text, old.song).filter { it.isNotBlank() }.joinToString("\n"), Modifier.weight(1f))
                    TextButton({ if (!busy) run { Native.igNoteDelete(accId, old.id) } }) { Text(L("Delete")) }
                }
                OutlinedTextField(text, { text = it.take(60) }, Modifier.fillMaxWidth(), placeholder = { Text(L("Share a thought")) }, maxLines = 3)
                SongPicker(accId, song) { song = it }
                SwitchRow(Icons.Outlined.Group, L("Close friends only"), null, close) { close = it }
            }
        },
        confirmButton = { TextButton({ run { Native.igNote(accId, text.trim(), song?.toString().orEmpty(), close) } }, enabled = !busy && (text.isNotBlank() || song != null)) { Text(L("Share")) } },
        dismissButton = { TextButton({ if (!busy) done(false) }) { Text(L("Cancel")) } })
}

@Composable
private fun ReadNoteDialog(accId: String, n: IgNoteRow, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var reply by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = done, title = { Text(n.user) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (n.text.isNotBlank()) Text(n.text, fontSize = 17.sp)
                if (n.song.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.MusicNote, null, Modifier.size(18.dp)); Text(n.song, Modifier.padding(start = 6.dp)) }
                OutlinedTextField(reply, { reply = it }, Modifier.fillMaxWidth(), placeholder = { Text(L("Send message")) }, maxLines = 4)
            }
        },
        confirmButton = {
            TextButton({
                val t = reply.trim()
                scope.launch {
                    withContext(Dispatchers.IO) { runCatching { Native.igSayTo(accId, n.userId, t) } }.onSuccess { tell(L("Sent")); done() }.onFailure { tell(it.message) }
                }
            }, enabled = reply.isNotBlank()) { Text(L("Send")) }
        },
        dismissButton = { TextButton({ done(); Nav.push(Screen.IgProfile(accId, n.user)) }) { Text(L("Profile")) } })
}
