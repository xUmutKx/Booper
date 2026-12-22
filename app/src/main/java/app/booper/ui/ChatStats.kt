package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Message
import app.booper.data.Store
import app.booper.data.Timeline
import app.booper.engine.Contacts
import app.booper.engine.Engine
import java.util.Calendar

/** What the messages on this phone say about a chat. */
class ChatNumbers(msgs: List<Message>, me: String, them: String, group: Boolean) {
    private val list = msgs.filter { it.ts > 0 && !it.id.startsWith("pending_") }
    val total = list.size
    val first = list.minOfOrNull { it.ts } ?: 0L
    val people: List<Pair<String, Int>> = list.groupingBy { m -> if (m.out) me else if (group) m.sender.takeIf { it.isNotBlank() && !Contacts.isLid(it) }?.let { Contacts.name(it) } ?: "?" else them }
        .eachCount().toList().sortedByDescending { it.second }
    val hours = IntArray(24)
    val days = IntArray(7)
    val photos = list.count { m -> m.media.any { it.type == "image" } }
    val videos = list.count { m -> m.media.any { it.type == "video" } }
    val voices = list.count { m -> m.media.any { it.type == "audio" } }
    /** The usual time until an answer, in ms; 0 when there are too few answers. */
    val mine: Long
    val theirs: Long

    init {
        val c = Calendar.getInstance()
        list.forEach { c.timeInMillis = it.ts; hours[c.get(Calendar.HOUR_OF_DAY)]++; days[(c.get(Calendar.DAY_OF_WEEK) + 5) % 7]++ }
        val a = ArrayList<Long>(); val b = ArrayList<Long>()
        var asked = 0L; var by = false
        list.sortedBy { it.ts }.forEach { m ->
            // the time runs from the first message that waits for an answer; after half a day it is a new conversation
            if (asked == 0L || m.out == by) { if (asked == 0L) asked = m.ts; by = m.out }
            else { (m.ts - asked).takeIf { it < 12 * 3_600_000L }?.let { (if (m.out) a else b).add(it) }; asked = m.ts; by = m.out }
        }
        fun middle(l: List<Long>) = if (l.size < 3) 0L else l.sorted()[l.size / 2]
        mine = middle(a); theirs = middle(b)
    }
}

private fun span(ms: Long): String = when {
    ms <= 0 -> "-"
    ms < 60_000 -> "${ms / 1000} " + L("s")
    ms < 3_600_000 -> "${ms / 60_000} " + L("min")
    else -> "%.1f ".format(ms / 3_600_000f) + L("h")
}

@Composable
fun ChatStatsScreen(key: String) {
    val all by Store.messages.collectAsState()
    val c = Store.chat(key)
    val lists = Store.linked(key).map { it to all[it].orEmpty() }
    val n = remember(lists.map { it.second }) { ChatNumbers(Timeline.merge(lists).first, L("You"), Contacts.name(c?.name() ?: "?"), c?.group == true) }
    SubPage(L("Chat statistics")) {
        if (n.total == 0) { item { Text(L("No messages yet"), Modifier.padding(30.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }; return@SubPage }
        item {
            val since = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(n.first))
            Column(Modifier.padding(horizontal = 30.dp, vertical = 8.dp)) {
                Text("${n.total}", fontSize = 40.sp, fontWeight = FontWeight.SemiBold)
                Text(L("messages since %s").format(since), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                Text(L("Counted from the messages kept on this phone"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Pill(L("Load older messages"), false) { Store.linked(key).forEach { Engine.loadMore(it) } }
            }
        }
        item { Header(L("Who writes more")) }
        item {
            val top = n.people.take(8)
            val rows = top + n.people.drop(8).sumOf { it.second }.let { r -> if (r > 0) listOf(L("Others") to r) else emptyList() }
            val most = rows.maxOf { it.second }
            Column(Modifier.padding(horizontal = 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rows.forEach { (who, k) ->
                    Column {
                        Row {
                            Text(who, Modifier.weight(1f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$k · ${Math.round(k * 100f / n.total)}%", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(Modifier.padding(top = 5.dp).fillMaxWidth((k.toFloat() / most).coerceIn(0.01f, 1f)).height(8.dp).clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(barColor()))
                    }
                }
            }
        }
        item { Header(L("Hours")) }
        item { Bars(n.hours, { "%02d:00 – %02d:00".format(it, (it + 1) % 24) }) { if (it % 6 == 0) "%02d".format(it) else "" } }
        item { Header(L("Days of the week")) }
        item {
            val names = java.text.DateFormatSymbols.getInstance(java.util.Locale.getDefault())
            fun at(i: Int) = (i + 1) % 7 + 1
            Bars(n.days, { names.weekdays[at(it)] }) { names.shortWeekdays[at(it)] }
        }
        if (c?.group != true) {
            item { Header(L("Usual time to answer")) }
            item { Fact(L("You"), span(n.mine)) }
            item { Fact(Contacts.name(c?.name() ?: "?"), span(n.theirs)) }
        }
        item { Header(L("Sent and received")) }
        item { Fact(L("Photos"), "${n.photos}") }
        item { Fact(L("Videos"), "${n.videos}") }
        item { Fact(L("Voice messages"), "${n.voices}") }
    }
}

@Composable
private fun Fact(name: String, value: String) = Row(Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 7.dp)) {
    Text(name, Modifier.weight(1f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(value, fontSize = 15.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun barColor() = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF338CED) else Color(0xFF257DE0)

/** One column per value; a tap on a column tells its number, the highest one is told at first. */
@Composable
private fun Bars(v: IntArray, name: (Int) -> String, tick: (Int) -> String) {
    val peak = v.indices.maxByOrNull { v[it] } ?: 0
    var on by remember(v.size) { mutableIntStateOf(-1) }
    val at = if (on in v.indices) on else peak
    val top = v[peak].coerceAtLeast(1)
    val ink = barColor()
    Column(Modifier.padding(horizontal = 30.dp)) {
        Text("${name(at)}: ${v[at]}", fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
        Row(Modifier.fillMaxWidth().height(120.dp)) {
            v.forEachIndexed { i, x ->
                Box(Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = null, indication = null) { on = i }.semantics { contentDescription = "${name(i)}: $x" }, contentAlignment = Alignment.BottomCenter) {
                    if (x > 0) Box(Modifier.padding(horizontal = 1.dp).fillMaxWidth().fillMaxHeight((x.toFloat() / top).coerceIn(0.02f, 1f)).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(ink.copy(alpha = if (i == at) 1f else 0.55f)))
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            v.indices.forEach { i -> Text(tick(i), Modifier.weight(1f), fontSize = 11.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
