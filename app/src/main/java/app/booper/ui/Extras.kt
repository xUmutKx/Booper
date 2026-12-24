package app.booper.ui

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.SpaceBar
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Account
import app.booper.data.Extra
import app.booper.data.Kind
import app.booper.data.Store
import app.booper.engine.Ai
import app.booper.engine.PageAi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// ---------- notes to oneself: kept on this phone only

object Notes {
    fun all(): List<Pair<Long, String>> = Extra.list("notes").mapNotNull { l -> l.substringBefore('\t').toLongOrNull()?.let { it to l.substringAfter('\t').replace("\u0001", "\n") } }
    fun add(text: String) { if (text.isNotBlank()) Extra.keep("notes", Extra.list("notes") + "${System.currentTimeMillis()}\t${text.trim().replace("\n", "\u0001")}") }
    fun remove(at: Long) = Extra.keep("notes", Extra.list("notes").filterNot { it.startsWith("$at\t") })
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NotesScreen() {
    var text by remember { mutableStateOf("") }
    val clip = LocalClipboardManager.current
    var drop by remember { mutableStateOf(0L) }
    val all = Notes.all()
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = Color.White) }
            Text(L("My notes"), fontSize = 20.sp, color = Color.White)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true) {
            items(all.asReversed(), key = { it.first }) { (at, t) ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp), horizontalAlignment = Alignment.End) {
                    Column(Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFF1C1C1E)).combinedClickable(onClick = { clip.setText(AnnotatedString(t)) }, onLongClick = { drop = at }).padding(horizontal = 14.dp, vertical = 9.dp)) {
                        Text(marked(AnnotatedString(t)), color = Color.White, fontSize = 16.sp)
                        Text(stamp(at), color = Color.Gray, fontSize = 11.sp, modifier = Modifier.align(Alignment.End))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text(L("Note")) }, shape = RoundedCornerShape(24.dp), maxLines = 6)
            IconButton({ Notes.add(text); text = "" }) { Icon(Icons.Outlined.ArrowUpward, null, tint = Color.White) }
        }
    }
    if (drop != 0L) AlertDialog(onDismissRequest = { drop = 0L }, title = { Text(L("Delete") + "?") },
        confirmButton = { TextButton({ Notes.remove(drop); drop = 0L }) { Text(L("Delete")) } }, dismissButton = { TextButton({ drop = 0L }) { Text(L("Cancel")) } })
}

// ---------- time spent

private fun dayId(t: Long) = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(t))

/** Counts the time a chat is in front. */
object Usage {
    fun add(key: String, seconds: Long) {
        val d = "spent_" + dayId(System.currentTimeMillis())
        Extra.put(d, Extra.long(d) + seconds)
        Extra.put("spentc_$key", Extra.long("spentc_$key") + seconds)
    }
    fun day(t: Long) = Extra.long("spent_" + dayId(t))
    fun chat(key: String) = Extra.long("spentc_$key")
}

private fun duration(s: Long) = if (s >= 3600) L("%d h %d min").format(s / 3600, s % 3600 / 60) else L("%d min").format(s / 60)

@Composable
private fun Bars(values: List<Pair<String, Long>>, label: (Long) -> String) {
    val top = values.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    Row(Modifier.fillMaxWidth().height(150.dp).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        values.forEach { (name, v) ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Text(if (v > 0) label(v) else "", fontSize = 9.sp, color = Color.Gray, maxLines = 1)
                Box(Modifier.fillMaxWidth().height((100f * v / top).dp.coerceAtLeast(2.dp)).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(Color(0xFF5B8DEF)))
                Text(name, fontSize = 11.sp, color = Color.Gray, maxLines = 1)
            }
        }
    }
}

@Composable
fun UsageScreen() {
    val messages by Store.messages.collectAsState()
    val now = System.currentTimeMillis()
    val days = (6 downTo 0).map { back -> Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -back) }.timeInMillis }
    val names = SimpleDateFormat("EEE", Locale.getDefault())
    val since = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -6); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
    val week = remember(messages) { messages.filterKeys { k -> Store.meta(k).let { !it.hidden && !it.locked } }.mapValues { e -> e.value.filter { it.ts in since..now } } }
    val all = remember(week) { week.values.flatten() }
    val perDay = remember(all) { all.groupingBy { dayId(it.ts) }.eachCount() }
    val busiest = remember(week) { week.entries.filter { it.value.isNotEmpty() }.sortedByDescending { it.value.size }.take(5).map { it.key to it.value.size } }
    val spent = days.map { names.format(Date(it)) to Usage.day(it) }
    val total = spent.sumOf { it.second }
    val longest = week.keys.map { it to Usage.chat(it) }.filter { it.second > 0 }.sortedByDescending { it.second }.take(5)
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = Color.White) }
            Text(L("Weekly card"), fontSize = 20.sp, color = Color.White)
        }
        @Composable fun card(title: String, body: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF121214)).padding(vertical = 12.dp)) {
            Text(title, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Color.White, fontSize = 15.sp)
            body()
        }
        card(L("Time in chats") + " · " + duration(total)) { Bars(spent) { "${it / 60}" } }
        card(L("Messages") + " · ${all.size} (" + L("%d sent").format(all.count { it.out }) + ")") { Bars(days.map { names.format(Date(it)) to (perDay[dayId(it)] ?: 0).toLong() }) { "$it" } }
        @Composable fun line(k: String, v: String) = Row(Modifier.fillMaxWidth().clickable { Nav.openChat(k) }.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(Store.chat(k)?.name() ?: "", Modifier.weight(1f), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(v, color = Color.Gray, fontSize = 13.sp)
        }
        if (busiest.isNotEmpty()) card(L("Most messages")) { busiest.forEach { line(it.first, "${it.second}") } }
        if (longest.isNotEmpty()) card(L("Most time, all along")) { longest.forEach { line(it.first, duration(it.second)) } }
        Spacer(Modifier.height(20.dp))
    }
}

// ---------- the other person's clock and a countdown

val zones = listOf("Europe/Istanbul", "Europe/London", "Europe/Berlin", "Europe/Moscow", "Asia/Baku", "Asia/Dubai", "Asia/Kolkata", "Asia/Shanghai", "Asia/Tokyo",
    "Australia/Sydney", "America/Sao_Paulo", "America/New_York", "America/Chicago", "America/Los_Angeles")

/** "Countdown: title|time" of a chat as words, empty when there is none. */
fun countdownLine(key: String): String {
    val v = Extra.text("countdown_$key"); val at = v.substringAfterLast('|').toLongOrNull() ?: return ""
    val left = at - System.currentTimeMillis()
    if (left < -86_400_000L) return ""
    val d = left / 86_400_000L; val h = left % 86_400_000L / 3_600_000L
    return v.substringBeforeLast('|') + " · " + if (left <= 0) L("now") else if (d > 0) L("%d days %d hours").format(d, h) else L("%d hours %d min").format(h, left % 3_600_000L / 60_000L)
}

fun zoneLine(key: String): String {
    if (!Extra.flag("showZone")) return ""
    val z = Extra.text("zone_$key").ifEmpty { return "" }
    return L("Their time") + " " + SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone(z) }.format(Date())
}

/** A thin line above the messages: countdown and the other person's time. */
@Composable
fun ChatClockLine(key: String) {
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(key) { while (true) { delay(30_000); tick++ } }
    val line = remember(tick, Extra.text("countdown_$key"), Extra.text("zone_$key"), Extra.flag("showZone")) { listOf(countdownLine(key), zoneLine(key)).filter { it.isNotEmpty() }.joinToString("   ") }
    if (line.isNotEmpty()) Text(line, Modifier.fillMaxWidth().background(Color(0xFF101012)).padding(horizontal = 14.dp, vertical = 3.dp), fontSize = 11.sp, color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun CountdownDialog(key: String, close: () -> Unit) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf(Extra.text("countdown_$key").substringBeforeLast('|')) }
    fun pick() {
        val c = Calendar.getInstance()
        android.app.DatePickerDialog(ctx, { _, y, m, d ->
            android.app.TimePickerDialog(ctx, { _, h, min ->
                c.set(y, m, d, h, min, 0)
                Extra.put("countdown_$key", title.trim().ifEmpty { L("Countdown") }.replace('|', ' ') + "|" + c.timeInMillis); close()
            }, 12, 0, true).show()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }
    AlertDialog(onDismissRequest = close, title = { Text(L("Countdown")) }, text = { OutlinedTextField(title, { title = it }, singleLine = true, placeholder = { Text(L("Title")) }) },
        confirmButton = { TextButton({ pick() }) { Text(L("Pick date and time")) } },
        dismissButton = { TextButton({ Extra.put("countdown_$key", ""); close() }) { Text(L("Remove")) } })
}

// ---------- a random one

@Composable
fun RandomDialog(names: List<String>, close: () -> Unit) {
    var list by remember { mutableStateOf(names.joinToString(", ")) }
    var chosen by remember { mutableStateOf("") }
    val clip = LocalClipboardManager.current
    AlertDialog(onDismissRequest = close, title = { Text(L("Pick at random")) }, text = {
        Column {
            OutlinedTextField(list, { list = it }, maxLines = 4, supportingText = { Text(L("Names or choices, with commas")) })
            if (chosen.isNotEmpty()) Text(chosen, Modifier.padding(top = 8.dp).clickable { clip.setText(AnnotatedString(chosen)) }, fontSize = 22.sp)
        }
    }, confirmButton = { TextButton({ chosen = list.split(',').map { it.trim() }.filter { it.isNotEmpty() }.randomOrNull().orEmpty() }) { Text(L("Pick")) } },
        dismissButton = { TextButton(close) { Text(L("Close")) } })
}

// ---------- asking an assistant

/** The assistants that can be asked: accounts with an API key, and ChatGPT or Gemini signed in on their pages. */
fun askable(): List<Account> = Store.accounts.value.filter { it.loggedIn && it.enabled && (it.network.kind == Kind.AI && it.network.id in setOf("claude", "chatgpt", "gemini") || PageAi.has(it.network)) }

fun askedOne(): Account? = askable().let { l -> l.firstOrNull { it.id == Extra.text("askWith") } ?: l.firstOrNull { PageAi.has(it.network) } ?: l.firstOrNull() }

/** One question, one answer. A web account is asked in a temporary chat, so nothing is left in its history. */
suspend fun askAi(a: Account, prompt: String): String {
    if (!PageAi.has(a.network)) return withContext(Dispatchers.IO) { Ai.ask(a, prompt) }
    return withContext(Dispatchers.Main) {
        val talk = PageAi.of(a.id).talk("", "", "", true, System.nanoTime())
        if (!talk.send(prompt, emptyList())) error(L("Did not work"))
        for (i in 0 until 600) {
            delay(300)
            if (!talk.working) break
        }
        talk.items.lastOrNull { !it.me && it.text.isNotBlank() }?.text ?: error(talk.problem.ifBlank { L("No answer") })
    }
}

/** What to do with a message or a draft; [use] puts the answer into the composer. */
@Composable
fun AskDialog(text: String, draft: Boolean, use: (String) -> Unit, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    val ctx = LocalContext.current
    var out by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var who by remember { mutableStateOf(askedOne()) }
    var own by remember { mutableStateOf("") }
    val jobs = if (draft) listOf(L("Fix the writing") to "Fix spelling and grammar, keep the language and the meaning", L("Politer") to "Make it more polite, keep the language",
        L("Shorter") to "Make it shorter, keep the language", L("Friendlier") to "Make it warmer and more casual, keep the language", L("Into English") to "Translate it into English")
    else listOf(L("Summarize") to "Summarize it in a few short lines, in its own language", L("Suggest a reply") to "Suggest a short reply to it, in its language",
        L("Explain") to "Explain what it means, briefly, in Turkish", L("Into Turkish") to "Translate it into Turkish")
    fun run(job: String) {
        val a = who ?: return
        busy = true; out = ""
        scope.launch {
            out = runCatching { askAi(a, "$job. Answer with the result only.\n\n$text") }.getOrElse { Toast.makeText(ctx, it.message ?: L("Did not work"), Toast.LENGTH_LONG).show(); "" }
            busy = false
        }
    }
    AlertDialog(onDismissRequest = close, title = { Text(L("Ask AI")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (who == null) Text(L("Add an AI account first: an API key, or a ChatGPT or Gemini sign-in. Gemini gives free keys."))
            else {
                Text(who!!.name + "  ▾", Modifier.clickable { val l = askable(); who = l[(l.indexOfFirst { it.id == who?.id } + 1) % l.size]; Extra.put("askWith", who!!.id) }, fontSize = 12.sp, color = Color.Gray)
                if (busy) Text("…", fontSize = 22.sp)
                else if (out.isEmpty()) {
                    jobs.forEach { (n, job) -> Text(n, Modifier.fillMaxWidth().clickable { run(job) }.padding(vertical = 9.dp), fontSize = 16.sp) }
                    OutlinedTextField(own, { own = it }, placeholder = { Text(L("Or write what to do")) }, maxLines = 3)
                } else Text(out, fontSize = 15.sp)
            }
        }
    }, confirmButton = {
        if (out.isNotEmpty()) TextButton({ use(out); close() }) { Text(L("Use")) }
        else if (own.isNotBlank() && !busy) TextButton({ run(own) }) { Text(L("Ask")) }
    }, dismissButton = {
        if (out.isNotEmpty()) TextButton({ clip.setText(AnnotatedString(out)); close() }) { Text(L("Copy")) }
        else TextButton(close) { Text(L("Cancel")) }
    })
}

// ---------- bottom bar

val barItems = listOf("filter" to "Filters", "inbox" to "Inbox", "archive" to "Archive", "mail" to "Mail", "feed" to "Social", "search" to "Search", "settings" to "Settings")

fun barOrder(): List<String> {
    val v = Extra.text("bar")
    if (v.isEmpty()) return barItems.map { it.first }
    val l = v.split(',').filter { id -> barItems.any { it.first == id } }
    return if ("settings" in l) l else l + "settings"
}

@Composable
fun BarDialog(close: () -> Unit) {
    var order by remember { mutableStateOf(barOrder().let { on -> on + barItems.map { it.first }.filter { it !in on } }) }
    var on by remember { mutableStateOf(barOrder().toSet()) }
    AlertDialog(onDismissRequest = close, title = { Text(L("Bottom bar")) }, text = {
        Column {
            order.forEachIndexed { i, id ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(id in on, { v -> if (id != "settings") on = if (v) on + id else on - id })
                    Text(L(barItems.first { it.first == id }.second), Modifier.weight(1f))
                    Box(Modifier.width(40.dp).clickable { if (i > 0) order = order.toMutableList().apply { add(i - 1, removeAt(i)) } }.padding(6.dp)) { Icon(Icons.Outlined.ArrowUpward, L("Up")) }
                }
            }
        }
    }, confirmButton = { TextButton({ Extra.put("bar", order.filter { it in on }.joinToString(",")); close() }) { Text(L("Save")) } },
        dismissButton = { TextButton({ Extra.put("bar", ""); close() }) { Text(L("Default")) } })
}

/** The rows of the look and behaviour choices that have no page of their own. */
@Composable
fun ExtraRows(part: String) {
    var dlg by remember { mutableStateOf("") }
    if (part == "look") {
        val fonts = listOf("" to L("Default"), "serif" to L("Serif"), "mono" to L("Monospace"), "cursive" to L("Handwriting"), "condensed" to L("Narrow"))
        MenuRow(Icons.Outlined.TextFields, L("Font"), sub = fonts.firstOrNull { it.first == Extra.text("font") }?.second) {
            Extra.put("font", fonts[(fonts.indexOfFirst { it.first == Extra.text("font") } + 1) % fonts.size].first)
        }
    }
    if (part == "customize") {
        SwitchRow(Icons.Outlined.PanTool, L("One-hand mode"), L("Everything starts lower on the screen"), Extra.flag("oneHand")) { Extra.set("oneHand", it) }
        MenuRow(Icons.Outlined.SpaceBar, L("Bottom bar"), sub = barOrder().joinToString(" · ") { id -> L(barItems.first { it.first == id }.second) }) { dlg = "bar" }
        val taps = listOf("" to L("Off"), "react" to L("React"), "reply" to L("Reply"), "copy" to L("Copy"))
        MenuRow(Icons.Outlined.TouchApp, L("Double tap on a message"), sub = taps.firstOrNull { it.first == Extra.text("doubleTap") }?.second) {
            Extra.put("doubleTap", taps[(taps.indexOfFirst { it.first == Extra.text("doubleTap") } + 1) % taps.size].first)
        }
        SwitchRow(Icons.Outlined.Schedule, L("Show their time zone"), L("Chosen on the chat info page of each person"), Extra.flag("showZone")) { Extra.set("showZone", it) }
        SwitchRow(Icons.Outlined.AccessTime, L("Reply later"), L("In the menu of a message; waiting ones stand on top of the chat"), Extra.flag("replyLater")) { Extra.set("replyLater", it) }
        SwitchRow(Icons.Outlined.ContentCopy, L("Copy with sender and time"), null, Extra.flag("copySign")) { Extra.set("copySign", it) }
    }
    if (dlg == "bar") BarDialog { dlg = "" }
}
