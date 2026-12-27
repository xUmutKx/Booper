package app.booper.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Kind
import app.booper.data.Message
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Crowds
import app.booper.engine.Tally
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** What the weekly card tells, worked out on this phone. */
internal class WeekFacts(
    val came: Int, val sent: Int, val perDay: List<Int>, val before: Int, val chats: Int, val hours: List<Int>, val words: Int, val wordsEach: Int,
    val media: List<Pair<String, Int>>, val myAnswer: Long, val theirAnswer: Long, val begunMe: Int, val begunThem: Int, val emoji: List<Pair<String, Int>>,
    val nets: List<Pair<Network, Int>>, val top: List<Pair<String, Int>>, val streaks: List<Pair<String, Int>>, val longest: List<Pair<String, Long>>, val night: Int)

private const val HOUR = 3_600_000L
private val EMOJI = Regex("[\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{2764}](?:\\x{FE0F}|[\\x{1F3FB}-\\x{1F3FF}]|\\x{200D}[\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}]\\x{FE0F}?)*")

private fun middle(l: List<Long>): Long = if (l.isEmpty()) -1 else l.sorted()[l.size / 2]

internal fun weekFacts(all: Map<String, List<Message>>, days: List<Long>): WeekFacts {
    Tally.count(all)
    val from = Calendar.getInstance().apply { timeInMillis = days.first(); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    val now = System.currentTimeMillis()
    val ids = days.map { Tally.day(it) }
    fun back(n: Int) = Tally.day(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -n) }.timeInMillis)
    val earlier = (7..13).map { back(it) }
    val keys = all.keys.filter { k -> val net = Store.account(k.substringBefore('|'))?.network
        net != null && net.kind != Kind.AI && net !in aiSites && Store.meta(k).let { !it.hidden && !it.locked } && !isStoryChat(k.substringAfter('|')) && !Crowds.left(k) }
    val tally = keys.associateWith { Tally.of(it) }
    var came = 0; var sent = 0; val perDay = IntArray(7)
    val top = HashMap<String, Int>(); val nets = HashMap<Network, Int>()
    tally.forEach { (k, t) -> ids.forEachIndexed { i, d -> t[d]?.let { x -> came += x.came; sent += x.sent; perDay[i] += x.came + x.sent; top[k] = (top[k] ?: 0) + x.came + x.sent } } }
    top.forEach { (k, n) -> Store.account(k.substringBefore('|'))?.network?.let { nets[it] = (nets[it] ?: 0) + n } }
    val hours = IntArray(8); var words = 0; var texts = 0; var night = 0; val media = HashMap<String, Int>(); val emoji = HashMap<String, Int>()
    val mine = ArrayList<Long>(); val theirs = ArrayList<Long>(); var begunMe = 0; var begunThem = 0
    val cal = Calendar.getInstance()
    for (k in keys) {
        val l = all[k].orEmpty()
        val alone = !Store.isCrowd(k)
        var last: Message? = null
        for (m in l) {
            if (m.ts in from..now) {
                cal.timeInMillis = m.ts; val h = cal.get(Calendar.HOUR_OF_DAY)
                hours[h / 3]++
                if (m.out) {
                    if (h < 5) night++
                    if (m.text.isNotBlank()) { texts++; words += m.text.trim().split(Regex("\\s+")).size; EMOJI.findAll(m.text).forEach { e -> emoji[e.value] = (emoji[e.value] ?: 0) + 1 } }
                    m.media.forEach { x -> media[x.type] = (media[x.type] ?: 0) + 1 }
                }
                val p = last
                if (alone && p != null && p.ts > 0) {
                    val gap = m.ts - p.ts
                    // an answer after half a day is a new conversation, not a slow answer
                    if (gap > 6 * HOUR) { if (m.out) begunMe++ else begunThem++ } else if (m.out != p.out) (if (m.out) mine else theirs) += gap
                }
            }
            last = m
        }
    }
    val streaks = tally.mapNotNull { (k, t) ->
        if (Store.isCrowd(k)) return@mapNotNull null
        fun both(n: Int) = t[back(n)]?.let { it.came > 0 && it.sent > 0 } == true
        // today may still come
        var n = 0; var i = if (both(0)) 0 else 1
        while (i < 40 && both(i)) { n++; i++ }
        if (n >= 3) k to n else null
    }.sortedByDescending { it.second }.take(5)
    val names = listOf("image" to L("Photo"), "video" to L("Video"), "audio" to L("Voice message"), "sticker" to L("Sticker"), "file" to L("File"))
    return WeekFacts(came, sent, perDay.toList(), tally.values.sumOf { t -> earlier.sumOf { d -> t[d]?.let { it.came + it.sent } ?: 0 } }, top.count { it.value > 0 }, hours.toList(), words, if (texts > 0) Math.round(words.toFloat() / texts) else 0,
        names.mapNotNull { (t, n) -> media[t]?.let { n to it } }, middle(mine), middle(theirs), begunMe, begunThem, emoji.entries.sortedByDescending { it.value }.take(6).map { it.key to it.value },
        nets.entries.filter { it.value > 0 }.sortedByDescending { it.value }.map { it.key to it.value }, top.entries.filter { it.value > 0 }.sortedByDescending { it.value }.take(5).map { it.key to it.value }, streaks,
        keys.map { it to Usage.chat(it) }.filter { it.second > 0 }.sortedByDescending { it.second }.take(5), night)
}

@Composable
private fun Bars(values: List<Pair<String, Long>>, grow: Float, label: (Long) -> String) {
    val top = values.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    val ink = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        values.forEach { (name, v) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (v > 0) label(v) else "", fontSize = 10.sp, color = Color.Gray, maxLines = 1, softWrap = false)
                Spacer(Modifier.height(3.dp))
                Box(Modifier.fillMaxWidth().height((100f * grow * v / top).dp.coerceAtLeast(2.dp)).clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)).background(if (v == top) ink else ink.copy(alpha = 0.55f)))
                Text(name, Modifier.padding(top = 3.dp), fontSize = 11.sp, color = Color.Gray, maxLines = 1, softWrap = false)
            }
        }
    }
}

private fun lasted(ms: Long) = if (ms < 60_000) L("%d s").format(ms / 1000) else duration(ms / 1000)

@Composable
fun UsageScreen() {
    val messages by Store.messages.collectAsState()
    val with = Crowds.with
    val days = remember { (6 downTo 0).map { back -> Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -back) }.timeInMillis } }
    val names = remember { SimpleDateFormat("EEE", Locale.getDefault()) }
    var asked by remember { mutableIntStateOf(0) }
    // how big the groups are is asked first where it is not known; what is left out goes once the answers are there
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { val since = days.first() - 86_400_000L; Crowds.learn(Store.messages.value.filterValues { l -> (l.lastOrNull()?.ts ?: 0L) > since }.keys) }; asked++ }
    val facts by produceState<WeekFacts?>(null, messages, with, asked) { value = withContext(Dispatchers.Default) { weekFacts(messages, days) } }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(facts != null) { if (facts != null) grow.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val spent = days.map { names.format(Date(it)) to Usage.day(it) }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
            Text(L("Weekly card"), fontSize = 20.sp, color = Color.White)
        }
        @Composable fun card(title: String, sub: String = "", body: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF121214)).padding(vertical = 12.dp)) {
            Text(title, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Color.White, fontSize = 15.sp)
            if (sub.isNotEmpty()) Text(sub, Modifier.padding(horizontal = 16.dp), color = Color.Gray, fontSize = 12.5.sp)
            body()
        }
        @Composable fun line(name: String, v: String, open: (() -> Unit)? = null) = Row((if (open != null) Modifier.clickable(onClick = open) else Modifier).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(name, Modifier.weight(1f), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(v, Modifier.padding(start = 10.dp), color = Color.Gray, fontSize = 13.sp)
        }
        @Composable fun chat(k: String, v: String) = line(Store.chat(k)?.name() ?: "", v) { Nav.openChat(k) }
        card(L("Time in chats") + " · " + duration(spent.sumOf { it.second })) { Bars(spent, grow.value) { "${it / 60}" } }
        val f = facts
        if (f == null) Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        else {
            val all = f.came + f.sent
            val change = if (f.before >= 20) ((all - f.before) * 100f / f.before).toInt().let { (if (it > 0) "+$it%" else "$it%") + " " + L("against the week before") } else ""
            card(L("Messages") + " · $all (" + L("%d sent").format(f.sent) + ")", change) { Bars(days.mapIndexed { i, d -> names.format(Date(d)) to f.perDay[i].toLong() }, grow.value) { "$it" } }
            card(L("At what time")) { Bars(f.hours.mapIndexed { i, n -> "%02d".format(i * 3) to n.toLong() }, grow.value) { "$it" } }
            card(L("In numbers")) {
                line(L("Chats with messages"), "${f.chats}")
                line(L("Messages a day"), "${Math.round(all / 7f)}")
                f.perDay.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { line(L("Busiest day"), SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(days[it.index])) + " · ${it.value}") }
                if (f.words > 0) line(L("Words you wrote"), "${f.words} · " + L("%d a message").format(f.wordsEach))
                if (f.myAnswer >= 0) line(L("You answer after"), lasted(f.myAnswer))
                if (f.theirAnswer >= 0) line(L("They answer after"), lasted(f.theirAnswer))
                if (f.begunMe + f.begunThem > 0) line(L("Who writes first"), L("you %d · they %d").format(f.begunMe, f.begunThem))
                if (f.night > 0) line(L("Sent between 00 and 05"), "${f.night}")
                f.media.forEach { (n, c) -> line(L("Sent") + ": " + n, "$c") }
            }
            if (f.emoji.isNotEmpty()) card(L("Your emojis")) { Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                f.emoji.forEach { (e, n) -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(e, fontSize = 24.sp); Text("$n", color = Color.Gray, fontSize = 11.sp) } } } }
            if (f.nets.size > 1) card(L("By network")) { f.nets.forEach { (n, c) -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                NetTile(n, 18.dp); Spacer(Modifier.width(10.dp)); Text(n.title.substringBefore(" ·"), Modifier.weight(1f), color = Color.White, fontSize = 14.sp, maxLines = 1); Text("$c · ${c * 100 / all.coerceAtLeast(1)}%", color = Color.Gray, fontSize = 13.sp) } } }
            if (f.top.isNotEmpty()) card(L("Most messages")) { f.top.forEach { chat(it.first, "${it.second}") } }
            if (f.streaks.isNotEmpty()) card(L("Days in a row"), L("Both of you wrote")) { f.streaks.forEach { chat(it.first, L("%d days").format(it.second)) } }
            if (f.longest.isNotEmpty()) card(L("Most time, all along")) { f.longest.forEach { chat(it.first, duration(it.second)) } }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF121214)).clickable { Crowds.with = !with }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(L("Count big groups"), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Normal); Text(L("Those with more than 20 people, here and in the recap"), color = Color.Gray, fontSize = 12.5.sp) }
            Switch(with, { Crowds.with = it })
        }
        Text(L("Answer times, words and hours come from the messages kept on this phone, the last 300 of a chat."), Modifier.padding(horizontal = 28.dp, vertical = 8.dp), color = Color.Gray, fontSize = 11.5.sp)
        Spacer(Modifier.height(20.dp))
    }
}
