package app.booper.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine
import app.booper.engine.Native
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

internal class IgNoteRow(val id: String, val userId: String, val user: String, val pic: String, val text: String, val song: String, val mine: Boolean)

private val noteCache = mutableStateOf(listOf<IgNoteRow>())
/** When the notes were read last; 0 makes the next look read them again. */
private var notesAt = 0L

/** The Notes of an account, kept for a few minutes; [round] above 0 reads them again. The error of a failed read comes along. */
@Composable
internal fun igNotes(accId: String?, round: Int): Pair<List<IgNoteRow>, String> {
    var notes by noteCache
    var err by remember { mutableStateOf("") }
    LaunchedEffect(accId, round) {
        val acc = accId ?: return@LaunchedEffect
        if (round == 0 && notes.isNotEmpty() && System.currentTimeMillis() - notesAt < 5 * 60_000L) return@LaunchedEffect
        withContext(Dispatchers.IO) { runCatching {
            val a = JSONArray(Native.igNotes(acc))
            (0 until a.length()).map { a.getJSONObject(it).let { o -> IgNoteRow(o.optString("id"), o.optString("userId"), o.optString("user"), o.optString("pic"), o.optString("text"), o.optString("song"), o.optBoolean("mine")) } }
        } }.onSuccess { notes = it; notesAt = System.currentTimeMillis(); err = "" }.onFailure { err = it.message.orEmpty() }
    }
    return notes to err
}

/** A note as the small bubble that sits on the top edge of a face. */
@Composable
internal fun NoteBubble(n: IgNoteRow, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(11.dp)).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(11.dp)).padding(horizontal = 6.dp, vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (n.text.isNotBlank()) Text(n.text, color = Color.White, fontSize = 10.sp, lineHeight = 12.sp, maxLines = if (n.song.isBlank()) 2 else 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (n.song.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.MusicNote, null, Modifier.size(10.dp), tint = Color.White)
            Text(n.song, color = Color.White, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun NoteDialog(accId: String, old: IgNoteRow?, done: (Boolean) -> Unit) {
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
internal fun ReadNoteDialog(accId: String, n: IgNoteRow, done: () -> Unit) {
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
