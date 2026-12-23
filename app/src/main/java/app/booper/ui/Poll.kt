package app.booper.ui

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.LaunchedEffect
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Message
import app.booper.engine.Native

class PollOption(val name: String, val votes: Int, val mine: Boolean)
class PollData(val question: String, val options: List<PollOption>, val multi: Boolean, val quiz: Boolean, val closed: Boolean)

private val pollVotes = Regex(" · (\\d+)$")

/** Reads a poll from its text (written by the core): the question, one line per option, its kind in brackets. */
fun pollOf(text: String): PollData? {
    if (!text.startsWith("Poll: ")) return null
    val lines = text.split('\n')
    val opts = lines.drop(1).filter { it.startsWith("○ ") || it.startsWith("● ") }.map { l ->
        val v = pollVotes.find(l)
        PollOption(l.drop(2).let { if (v != null) it.removeSuffix(v.value) else it }, v?.groupValues?.get(1)?.toIntOrNull() ?: -1, l.startsWith("●"))
    }
    if (opts.isEmpty()) return null
    return PollData(lines[0].removePrefix("Poll: "), opts, "(multiple choice)" in lines, "(quiz)" in lines, "(closed)" in lines)
}

/** A message as one line for lists and notifications: a poll by its question, a location by its name. */
fun shortText(t: String): String = when {
    t.startsWith("Poll: ") -> L("Poll") + ": " + t.substringBefore('\n').removePrefix("Poll: ")
    placeOf(t) != null -> if (placeOf(t)!!.live) L("Live location") else L("Location")
    else -> t
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PollCard(key: String, msg: Message, p: PollData, bg: Color, fg: Color, shape: Shape, onLong: () -> Unit) {
    val ctx = LocalContext.current
    // what was tapped and is on its way; null while the poll shows the votes as they are
    var draft by remember(msg.id, msg.text) { mutableStateOf<Set<Int>?>(null) }
    var busy by remember(msg.id) { mutableStateOf(false) }
    val mine = p.options.indices.filter { p.options[it].mine }.toSet()
    val open = !p.closed && !busy && !(p.quiz && mine.isNotEmpty())
    val total = p.options.sumOf { it.votes.coerceAtLeast(0) }
    var who by remember(msg.id) { mutableStateOf<Voters?>(null) }
    var everyone by remember(msg.id) { mutableStateOf(false) }
    // asked again whenever the counts or the own choice change
    LaunchedEffect(msg.id, msg.text) {
        if (total > 0) withContext(Dispatchers.IO) { runCatching { votersOf(Native.pollVoters(key, msg.id)) }.getOrNull() }?.let { who = it }
        else who = null
    }
    fun vote(picks: Set<Int>) {
        busy = true
        Native.votePoll(key, msg.id, picks.sorted()) { err -> busy = false; if (err != null) { draft = null; Toast.makeText(ctx, L(err), Toast.LENGTH_LONG).show() } }
    }
    Column(Modifier.padding(vertical = 2.dp).width(280.dp).clip(shape).background(bg).combinedClickable(onClick = {}, onLongClick = onLong).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(p.question, color = fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(when { p.closed -> L("Poll closed"); p.quiz -> L("Quiz"); p.multi -> L("Choose one or more"); else -> L("Choose one") }, Modifier.padding(bottom = 6.dp), color = fg.copy(alpha = 0.6f), fontSize = 12.sp)
        p.options.forEachIndexed { i, o ->
            val on = i in (draft ?: mine)
            val chose = who?.people?.filter { i in it.picks }.orEmpty()
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).combinedClickable(enabled = open, onClick = {
                // a tap is the vote, also where several may be picked
                val next = if (p.multi) { val now = draft ?: mine; if (i in now) now - i else now + i } else if (i in mine) emptySet() else setOf(i)
                draft = next; vote(next)
            }, onLongClick = onLong).padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (p.multi) (if (on) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank) else if (on) Icons.Outlined.RadioButtonChecked else Icons.Outlined.RadioButtonUnchecked,
                        null, Modifier.size(20.dp), tint = fg)
                    Text(o.name, Modifier.weight(1f).padding(horizontal = 8.dp), color = fg, fontSize = 15.sp)
                    if (o.votes >= 0) Text(o.votes.toString(), color = fg.copy(alpha = 0.8f), fontSize = 13.sp)
                }
                Box(Modifier.padding(start = 28.dp, top = 4.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(fg.copy(alpha = 0.15f))) {
                    if (total > 0 && o.votes > 0) Box(Modifier.fillMaxHeight().fillMaxWidth(o.votes.toFloat() / total).background(fg))
                }
                if (chose.isNotEmpty()) Text(chose.take(4).joinToString(", ") { it.shown() } + if (chose.size > 4) "  +" + (chose.size - 4) else "",
                    Modifier.padding(start = 28.dp, top = 4.dp), color = fg.copy(alpha = 0.65f), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (who?.people?.isNotEmpty() == true) TextButton({ everyone = true }, Modifier.align(Alignment.CenterHorizontally)) { Text(L("Votes"), color = fg, fontWeight = FontWeight.SemiBold) }
        else if (who?.hidden == true) Text(L("Votes are anonymous"), Modifier.padding(top = 6.dp), color = fg.copy(alpha = 0.6f), fontSize = 12.sp)
    }
    val list = who?.people.orEmpty()
    if (everyone) AlertDialog(onDismissRequest = { everyone = false }, containerColor = Color.Black, title = { Text(p.question, color = Color.White, fontSize = 17.sp) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            p.options.forEachIndexed { i, o ->
                val chose = list.filter { i in it.picks }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)) {
                    Text(o.name, Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(chose.size.toString(), color = Color.White)
                }
                chose.forEach { v ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = !v.me) { everyone = false; openPerson(key.substringBefore('|'), v.name, v.id, group = key) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(Native.senderAvatars[v.name], v.shown(), 30.dp, badge = false)
                        Text(v.shown(), Modifier.padding(start = 10.dp), color = Color.White)
                    }
                }
            }
        }
    }, confirmButton = { TextButton({ everyone = false }) { Text(L("Close")) } })
}

private class Voter(val id: String, val name: String, val me: Boolean, val picks: List<Int>) {
    fun shown() = if (me) L("You") else app.booper.engine.Contacts.name(name)
}
private class Voters(val hidden: Boolean, val people: List<Voter>)

private fun votersOf(json: String): Voters {
    val o = org.json.JSONObject(json); val a = o.optJSONArray("people")
    return Voters(o.optBoolean("hidden"), (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map { x ->
        val picks = x.optJSONArray("picks")
        Voter(x.optString("id"), x.optString("name"), x.optBoolean("me"), (0 until (picks?.length() ?: 0)).map { picks!!.getInt(it) })
    })
}

/** Asks for the question and the options of a new poll. */
@Composable
internal fun PollDialog(onDismiss: () -> Unit, send: (String, List<String>, Boolean) -> Unit) {
    var q by remember { mutableStateOf("") }
    val opts = remember { mutableStateListOf("", "") }
    var multi by remember { mutableStateOf(false) }
    val good = opts.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    AlertDialog(onDismissRequest = onDismiss, title = { Text(L("New poll")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(q, { q = it.take(250) }, Modifier.fillMaxWidth(), label = { Text(L("Question")) })
            opts.forEachIndexed { i, o ->
                OutlinedTextField(o, { v ->
                    opts[i] = v.take(100)
                    // a fresh line appears once the last one is used
                    if (i == opts.lastIndex && v.isNotBlank() && opts.size < 10) opts.add("")
                }, Modifier.fillMaxWidth().padding(top = 6.dp), label = { Text(L("Option") + " " + (i + 1)) }, singleLine = true)
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(L("Several answers allowed"), Modifier.weight(1f)); BSwitch(multi) { multi = it }
            }
        }
    }, confirmButton = { TextButton({ send(q.trim(), good, multi) }, enabled = q.isNotBlank() && good.size >= 2) { Text(L("Send")) } },
        dismissButton = { TextButton(onDismiss) { Text(L("Cancel")) } })
}
