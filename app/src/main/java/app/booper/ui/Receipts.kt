package app.booper.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Message
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Native
import kotlinx.coroutines.flow.first

private val Faint = Color(0xFF8E8E93)

/** Today only the time is told, with the seconds while it is within the last hour. */
private fun told(x: Long): String {
    val today = java.util.Calendar.getInstance(); val then = java.util.Calendar.getInstance().apply { timeInMillis = x }
    val same = today.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) && today.get(java.util.Calendar.DAY_OF_YEAR) == then.get(java.util.Calendar.DAY_OF_YEAR)
    val pattern = if (!same) "dd.MM.yyyy HH:mm" else if (today.timeInMillis - x < 3_600_000L) "HH:mm:ss" else "HH:mm"
    return java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(java.util.Date(x))
}

/** What the ticks of an own message open: its times, and in a group first everybody with where the message is with them. */
@Composable
internal fun ReceiptMenu(msg: Message, chatKey: String, open: Boolean, onClose: () -> Unit) {
    DropdownMenu(open, onClose, shape = RoundedCornerShape(20.dp), containerColor = Color.Black, tonalElevation = 0.dp, border = BorderStroke(1.dp, Color(0xFF3A3A3C))) {
        val net = Store.account(chatKey.substringBefore('|'))?.network
        if (!msg.out) Others(msg, chatKey)
        else if (Store.isCrowd(chatKey) && !chatKey.endsWith("@newsletter") && (net == Network.WHATSAPP || net == Network.SIGNAL || net == Network.TELEGRAM)) People(msg, chatKey) else Whole(msg)
    }
}

@Composable
private fun Times(sent: String, delivered: String?, read: String, heard: Long = 0, once: Boolean = false) {
    Column(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(Triple(L("Sent at"), sent, 0), Triple(L("Delivered at"), delivered, 1), Triple(L("Read at"), read, 2)).forEach { (label, time, n) ->
            if (time != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(26.dp)) { Ticks(n > 0, if (n == 2) Color.White else Faint) }
                Text(label, Modifier.width(116.dp), fontSize = 14.sp, color = Color(0xFFB0B0B4)); Text(time, fontSize = 14.sp, color = Color.White)
            }
        }
        if (heard > 0) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(26.dp)) { Icon(if (once) Icons.Outlined.Visibility else Icons.Outlined.Headphones, null, Modifier.size(16.dp), tint = Color.White) }
            Text(if (once) L("Opened at") else L("Listened at"), Modifier.width(116.dp), fontSize = 14.sp, color = Color(0xFFB0B0B4)); Text(told(heard), fontSize = 14.sp, color = Color.White)
        }
    }
}

/** The times of a chat of two. */
@Composable
private fun Whole(msg: Message) {
    val (d, r) = Native.receiptTimes[msg.id] ?: (0L to 0L)
    // an unknown time is before their next message: they had it on the screen by then
    val next = remember(msg.id) { if (r > 0 && d > 0) 0L else Store.messages.value.values.firstOrNull { l -> l.any { it.id == msg.id } }.orEmpty().filter { !it.out && it.ts > msg.ts }.minOfOrNull { it.ts } ?: 0L }
    fun t(x: Long, known: Boolean) = if (x > 0) told(x) else if (known && next > 0) "≤ " + told(next) else if (known) "N/A" else "—"
    Times(t(msg.ts, true), t(d, msg.delivered || msg.seen), t(r, msg.seen), msg.heard, msg.viewOnce)
}

internal fun othersSeen(chatKey: String) = Store.isCrowd(chatKey) && !chatKey.endsWith("@newsletter") && Store.account(chatKey.substringBefore('|'))?.network.let { it == Network.WHATSAPP || it == Network.SIGNAL }

private var lateOf: Pair<List<Message>, Pair<Pair<String, Long>?, Long>>? = null
/** Whether anybody but its writer wrote something after [msg]. Of a list only its last writer, and the last one before with another name, count. */
private fun seenLater(l: List<Message>, msg: Message): Boolean {
    val (last, other) = lateOf?.takeIf { it.first === l }?.second ?: run {
        val a = l.filter { !it.out && it.sender.isNotBlank() }.maxByOrNull { it.ts }
        val n = a?.sender?.trimStart('~', '@')?.trim()
        ((a?.let { n!! to it.ts }) to (l.filter { !it.out && it.sender.isNotBlank() && it.sender.trimStart('~', '@').trim() != n }.maxOfOrNull { it.ts } ?: 0L)).also { lateOf = l to it }
    }
    if (last == null) return false
    return (if (last.first == msg.sender.trimStart('~', '@').trim()) other else last.second) > msg.ts
}
/** Somebody is known to have seen this message of another person; without that it gets no ticks. */
@Composable
internal fun othersKnown(msg: Message, chatKey: String): Boolean {
    val yes by androidx.compose.runtime.produceState(seenLater(Store.messages.value[chatKey].orEmpty(), msg), msg.id, chatKey) {
        value = seenLater(Store.messages.value[chatKey].orEmpty(), msg)
        if (!value) { Store.messages.first { seenLater(it[chatKey].orEmpty(), msg) }; value = true }
    }
    return yes
}

/**
 * Who has seen a message somebody else wrote. The network tells that to its writer alone, so this goes by what can be
 * seen here: whoever wrote something after it had it in front of them. A receipt that does come is taken before that.
 */
@Composable
private fun Others(msg: Message, chatKey: String) {
    fun plain(n: String) = n.trimStart('~', '@').trim()
    val list by androidx.compose.runtime.produceState<List<Triple<String, String, Pair<Long, Boolean>>>?>(null, msg.id) {
        val wrote = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            Store.messages.value[chatKey].orEmpty().filter { !it.out && it.ts > msg.ts && it.sender.isNotBlank() && plain(it.sender) != plain(msg.sender) }.groupBy { plain(it.sender) }.mapValues { (_, l) -> l.minOf { it.ts } }
        }
        val told = Native.readers(chatKey, msg.id)?.first.orEmpty().filter { it.read > 0 && plain(it.name) != plain(msg.sender) }
        value = (told.map { Triple(it.id, it.name, it.read to true) } + wrote.filterKeys { n -> told.none { plain(it.name) == n } }.map { (n, at) -> Triple(n, app.booper.engine.Contacts.name(n), at to false) }).sortedByDescending { it.third.first }
    }
    val l = list ?: return
    Column(Modifier.width(290.dp)) {
        Text(if (l.isEmpty()) L("Nobody is known to have seen it yet") else L("Seen by at least %d").format(l.size), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 14.sp, color = Color.White)
        l.take(150).forEach { (id, name, at) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                MemberFace(chatKey.substringBefore('|'), id, name, 36, Color.White.copy(alpha = 0.5f)); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontSize = 15.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(L("Read at") + " " + (if (at.second) "" else "≤ ") + told(at.first), fontSize = 12.sp, color = Faint, maxLines = 1)
                }
            }
        }
        Text(L("Who has read a message is told only to its writer. These people wrote something after it."), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 12.sp, lineHeight = 16.sp, color = Faint)
    }
}

/** Everybody in the group; a tap on one of them tells their times. */
@Composable
private fun People(msg: Message, chatKey: String) {
    var got by remember(msg.id) { mutableStateOf<Pair<List<Native.Reader>, Boolean>?>(null) }
    var asked by remember(msg.id) { mutableStateOf(false) }
    var one by remember(msg.id) { mutableStateOf<String?>(null) }
    val turn = Native.receiptTurn.intValue
    LaunchedEffect(msg.id, turn) {
        // many receipts come together: they are read once
        if (asked) kotlinx.coroutines.delay(600)
        Native.readers(chatKey, msg.id)?.let { got = it }
        asked = true
    }
    if (!asked && got == null) { Box(Modifier.width(280.dp).padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp) }; return }
    val (all, readOnly) = got?.takeIf { it.first.isNotEmpty() } ?: run { Whole(msg); return }
    val acc = chatKey.substringBefore('|')
    val p = all.firstOrNull { it.id == one }
    if (p != null) {
        Column(Modifier.width(290.dp)) {
            Row(Modifier.fillMaxWidth().clickable { one = null }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), Modifier.size(20.dp), tint = Color.White); Spacer(Modifier.width(10.dp))
                MemberFace(acc, p.id, p.name, 34, Color.White.copy(alpha = 0.5f)); Spacer(Modifier.width(10.dp))
                Text(p.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Times(if (msg.ts > 0) told(msg.ts) else "N/A",
                // who has read it had it by then, also when nobody told when it arrived
                if (readOnly) null else if (p.delivered > 0) told(p.delivered) else if (p.read > 0) "≤ " + told(p.read) else "—",
                if (p.read > 0) told(p.read) else "—", p.heard, msg.viewOnce)
        }
        return
    }
    val sorted = remember(all) { all.sortedWith(compareBy<Native.Reader> { if (it.read > 0) 0 else if (it.delivered > 0) 1 else 2 }.thenByDescending { maxOf(it.read, it.delivered) }.thenBy { it.name.lowercase() }) }
    val read = all.count { it.read > 0 }; val had = all.count { it.read > 0 || it.delivered > 0 }
    Column(Modifier.width(290.dp)) {
        Text(if (had == 0 && msg.delivered && !readOnly) L("Nothing is known per person for this message.")
            else "$read/${all.size} " + L("read") + if (readOnly) "" else " · $had/${all.size} " + L("delivered"), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 12.sp, color = Faint)
        // a menu draws all its rows at once: very large groups show the first of them, those with news on top
        sorted.take(150).forEach { x ->
            Row(Modifier.fillMaxWidth().clickable { one = x.id }.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                MemberFace(acc, x.id, x.name, 36, Color.White.copy(alpha = 0.5f)); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(x.name, fontSize = 15.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (x.heard > 0) (if (msg.viewOnce) L("Opened at") else L("Listened at")) + " " + told(x.heard) else if (x.read > 0) L("Read at") + " " + told(x.read) else if (x.delivered > 0) L("Delivered at") + " " + told(x.delivered)
                        else if (readOnly) L("Not read yet") else if (had == 0 && msg.delivered) "—" else L("Not delivered yet"), fontSize = 12.sp, color = Faint, maxLines = 1)
                }
                if (x.read > 0 || x.delivered > 0) Ticks(true, if (x.read > 0) Color.White else Color(0xFF6B6B70))
            }
        }
        if (sorted.size > 150) Text("+" + (sorted.size - 150), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 13.sp, color = Faint)
    }
}
