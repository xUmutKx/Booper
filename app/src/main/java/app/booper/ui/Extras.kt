package app.booper.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.FilterList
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
    var title by remember { mutableStateOf(Extra.text("countdown_$key").substringBeforeLast('|')) }
    var picking by remember { mutableStateOf(false) }
    if (picking) { DateTimeDialog({ picking = false }) { t -> Extra.put("countdown_$key", title.trim().ifEmpty { L("Countdown") }.replace('|', ' ') + "|" + t); close() }; return }
    AlertDialog(onDismissRequest = close, containerColor = Color.Black, title = { Text(L("Countdown")) }, text = { OutlinedTextField(title, { title = it }, singleLine = true, placeholder = { Text(L("Title")) }) },
        confirmButton = { TextButton({ picking = true }) { Text(L("Pick date and time")) } },
        dismissButton = { TextButton({ Extra.put("countdown_$key", ""); close() }) { Text(L("Remove")) } })
}

// ---------- the small tools of a chat, off until they are turned on in the settings

/** Other alphabets of Unicode, so that a text keeps its look in any app. */
private val textStyles: List<Pair<String, (String) -> String>> = run {
    // letters are taken apart first, so that the dots and tails of ç, ğ, ö, ş, ü stay on them
    fun shift(up: Int, low: Int, digit: Int = 0): (String) -> String = { t -> buildString { java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD).forEach { c -> when {
        c in 'A'..'Z' -> appendCodePoint(up + (c - 'A')); c in 'a'..'z' -> appendCodePoint(low + (c - 'a')); digit > 0 && c in '0'..'9' -> appendCodePoint(digit + (c - '0')); else -> append(c) } } } }
    fun over(mark: Char): (String) -> String = { t -> t.map { if (it == ' ') " " else "$it$mark" }.joinToString("") }
    listOf(L("Bold") to shift(0x1D5D4, 0x1D5EE, 0x1D7EC), L("Italic") to shift(0x1D63C, 0x1D656), L("Handwriting") to shift(0x1D4D0, 0x1D4EA), "Gothic" to shift(0x1D56C, 0x1D586),
        L("Typewriter") to shift(0x1D670, 0x1D68A, 0x1D7F6), L("Wide") to shift(0xFF21, 0xFF41, 0xFF10), L("Circled") to shift(0x24B6, 0x24D0), L("Underlined") to over('\u0332'), L("Struck through") to over('\u0336'))
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ToolsSheet(key: String, names: List<String>, close: () -> Unit) {
    var tool by remember { mutableStateOf("") }
    when (tool) {
        "countdown" -> { CountdownDialog(key) { tool = "" }; return }
        "random" -> { RandomDialog(names) { tool = "" }; return }
        "urgent" -> {
            var t by remember { mutableStateOf(Extra.text("urgent_$key")) }
            AlertDialog(onDismissRequest = { tool = "" }, containerColor = Color.Black, title = { Text(L("Urgent word")) },
                text = { OutlinedTextField(t, { t = it }, singleLine = true, supportingText = { Text(L("A message with it rings even when muted. Several with commas.")) }) },
                confirmButton = { TextButton({ Extra.put("urgent_$key", t.trim()); tool = "" }) { Text(L("Save")) } }, dismissButton = { TextButton({ tool = "" }) { Text(L("Cancel")) } })
            return
        }
    }
    val clip = LocalClipboardManager.current; val ctx = LocalContext.current
    fun copy(t: String) { clip.setText(AnnotatedString(t)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show() }
    androidx.compose.material3.ModalBottomSheet({ if (tool.isEmpty()) close() else tool = "" }, containerColor = Color.Black, contentColor = Color.White, sheetState = androidx.compose.material3.rememberModalBottomSheetState(true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(start = 16.dp, end = 16.dp, bottom = 28.dp)) {
            when (tool) {
                "text" -> {
                    var t by remember { mutableStateOf("") }
                    OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), maxLines = 4, placeholder = { Text(L("Write something")) }, supportingText = { Text(L("Tap a style to copy it")) })
                    textStyles.forEach { (name, f) -> val shown = f(t.ifBlank { name })
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(enabled = t.isNotBlank()) { copy(shown) }.padding(horizontal = 10.dp, vertical = 9.dp)) { Text(name, fontSize = 11.sp, color = Color.Gray); Text(shown, fontSize = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis) } }
                }
                "dice" -> {
                    var out by remember { mutableStateOf("") }
                    Text(out.ifEmpty { "–" }, Modifier.fillMaxWidth().clickable(enabled = out.isNotEmpty()) { copy(out) }.padding(vertical = 26.dp), fontSize = 40.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    val roll = java.util.concurrent.ThreadLocalRandom.current()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton({ out = "🎲 " + roll.nextInt(1, 7) }) { Text(L("Dice")) }
                        TextButton({ out = "🎲 " + roll.nextInt(1, 7) + " · " + roll.nextInt(1, 7) }) { Text(L("Two dice")) }
                        TextButton({ out = "🪙 " + if (roll.nextBoolean()) L("Heads") else L("Tails") }) { Text(L("Coin")) }
                        TextButton({ out = roll.nextInt(1, 101).toString() }) { Text("1–100") }
                    }
                }
                "split" -> {
                    var sum by remember { mutableStateOf("") }; var people by remember { mutableStateOf((names.size + 1).coerceAtLeast(2).toString()) }; var tip by remember { mutableStateOf("") }
                    val num = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                    OutlinedTextField(sum, { sum = it }, Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = num, label = { Text(L("Total")) })
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(people, { people = it }, Modifier.weight(1f), singleLine = true, keyboardOptions = num, label = { Text(L("People")) })
                        OutlinedTextField(tip, { tip = it }, Modifier.weight(1f), singleLine = true, keyboardOptions = num, label = { Text(L("Tip %")) })
                    }
                    val each = (sum.replace(',', '.').toDoubleOrNull() ?: 0.0) * (1 + (tip.replace(',', '.').toDoubleOrNull() ?: 0.0) / 100) / (people.toIntOrNull()?.takeIf { it > 0 } ?: 1)
                    val line = L("%s each").format("%.2f".format(each))
                    Text(line, Modifier.fillMaxWidth().clickable { copy(line) }.padding(vertical = 20.dp), fontSize = 26.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                else -> {
                    MenuRow(Icons.Outlined.AccessTime, L("Countdown"), sub = countdownLine(key).ifEmpty { L("None") }) { tool = "countdown" }
                    MenuRow(Icons.Outlined.TouchApp, L("Urgent word"), sub = Extra.text("urgent_$key").ifBlank { L("None") }) { tool = "urgent" }
                    MenuRow(Icons.Outlined.PanTool, L("Pick at random")) { tool = "random" }
                    MenuRow(Icons.Outlined.TextFields, L("Text styles"), sub = L("Bold, handwriting, gothic and more, for any app")) { tool = "text" }
                    MenuRow(Icons.Outlined.SpaceBar, L("Dice and coin")) { tool = "dice" }
                    MenuRow(Icons.Outlined.ContentCopy, L("Split the bill")) { tool = "split" }
                }
            }
        }
    }
}

// ---------- a random one

@Composable
fun RandomDialog(names: List<String>, close: () -> Unit) {
    var list by remember { mutableStateOf(names.joinToString(", ")) }
    var chosen by remember { mutableStateOf("") }
    val clip = LocalClipboardManager.current
    AlertDialog(onDismissRequest = close, containerColor = Color.Black, title = { Text(L("Pick at random")) }, text = {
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

val barItems = listOf("filter" to "Filters", "inbox" to "Inbox", "archive" to "Archive", "mail" to "Mail", "feed" to "Social", "search" to "Search", "ai" to "All AI chats", "claude" to "Claude", "settings" to "Settings")

fun barOrder(): List<String> {
    // asked for: Claude stands in a bar that was put together before it was there; taken out again it stays out
    if (!Extra.flag("barClaude")) {
        Extra.set("barClaude", true)
        Extra.text("bar").split(',').filter { it.isNotBlank() }.let { l -> if (l.isNotEmpty() && "claude" !in l) Extra.put("bar", (l - "settings" + "claude" + (if ("settings" in l) listOf("settings") else emptyList())).joinToString(",")) }
    }
    val v = Extra.text("bar")
    if (v.isEmpty()) return listOf("filter", "inbox", "archive", "claude", "feed", "search", "settings")
    val l = v.split(',').filter { id -> barItems.any { it.first == id } }
    return if ("settings" in l) l else l + "settings"
}

/** The sign a part of the bar has, so that the list of them shows what is meant. */
@Composable
private fun BarIcon(id: String) {
    if (id == "claude") { NetBadge(app.booper.data.Network.CLAUDE_WEB, size = 24.dp); return }
    Icon(when (id) { "filter" -> Icons.Outlined.FilterList; "inbox" -> Icons.Outlined.Inbox; "archive" -> Icons.Outlined.Archive; "mail" -> Icons.Outlined.Mail; "feed" -> Icons.Outlined.DynamicFeed
        "search" -> Icons.Outlined.Search; "ai" -> Icons.Outlined.AutoAwesome; else -> Icons.Outlined.Settings }, null, Modifier.size(24.dp))
}

@Composable
fun BarDialog(close: () -> Unit) {
    var order by remember { mutableStateOf(barOrder().let { on -> on + barItems.map { it.first }.filter { it !in on } }) }
    var on by remember { mutableStateOf(barOrder().toSet()) }
    AlertDialog(onDismissRequest = close, title = { Text(L("Bottom bar")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            order.forEachIndexed { i, id ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(id in on, { v -> if (id != "settings") on = if (v) on + id else on - id })
                    BarIcon(id)
                    Text(L(barItems.first { it.first == id }.second), Modifier.weight(1f).padding(start = 12.dp))
                    Box(Modifier.width(40.dp).clickable { if (i > 0) order = order.toMutableList().apply { add(i - 1, removeAt(i)) } }.padding(6.dp)) { Icon(Icons.Outlined.ArrowUpward, L("Up")) }
                }
            }
            // one of them can stand at the top left of the inbox as well
            Text(L("Top left"))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf("" to "Off") + barItems.filter { it.first in setOf("mail", "feed", "ai", "claude") }).forEach { (id, n) ->
                    androidx.compose.material3.FilterChip(Extra.text("corner") == id, { Extra.put("corner", id) }, { Text(L(n)) })
                }
            }
            listOf("swipeL" to "Swipe the bar left", "swipeR" to "Swipe the bar right", "swipeU" to "Swipe the bar up").forEach { (k, title) ->
                Text(L(title))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ((if (k == "swipeU") listOf("none" to "Off") else listOf("none" to "Off", "step" to "One by one")) + barItems.filter { it.first != "filter" }).forEach { (id, n) ->
                        androidx.compose.material3.FilterChip(barSwipe(k) == id, { Extra.put(k, id) }, { Text(L(n)) })
                    }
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
        SwitchRow(Icons.Outlined.Keyboard, L("Keep the keyboard open with the + menu"), L("Otherwise it makes room for the pictures and comes back afterwards"), Extra.flag("kbStay")) { Extra.set("kbStay", it) }
        SwitchRow(Icons.Outlined.Folder, L("AI chats: + opens the phone's file picker"), L("Otherwise the newest pictures, as in a chat"), Extra.flag("aiFiles")) { Extra.set("aiFiles", it) }
        SwitchRow(Icons.Outlined.Image, L("Load pictures in mails"), L("The sender can tell that the mail was opened"), !Extra.flag("mailPicsAsk")) { Extra.set("mailPicsAsk", !it) }
        val taps = listOf("" to L("Off"), "react" to L("React"), "reply" to L("Reply"), "copy" to L("Copy"))
        MenuRow(Icons.Outlined.TouchApp, L("Double tap on a message"), sub = taps.firstOrNull { it.first == Extra.text("doubleTap") }?.second) {
            Extra.put("doubleTap", taps[(taps.indexOfFirst { it.first == Extra.text("doubleTap") } + 1) % taps.size].first)
        }
        SwitchRow(Icons.Outlined.TouchApp, L("Mini tools"), L("On the chat info page: countdown, urgent word, random pick, text styles, dice, splitting a bill"), Extra.flag("miniTools")) { Extra.set("miniTools", it) }
        SwitchRow(Icons.Outlined.Schedule, L("Show their time zone"), L("Chosen on the chat info page of each person"), Extra.flag("showZone")) { Extra.set("showZone", it) }
        SwitchRow(Icons.Outlined.AccessTime, L("Reply later"), L("In the menu of a message; waiting ones stand on top of the chat"), Extra.flag("replyLater")) { Extra.set("replyLater", it) }
        SwitchRow(Icons.Outlined.ContentCopy, L("Copy with sender and time"), null, Extra.flag("copySign")) { Extra.set("copySign", it) }
    }
    if (dlg == "bar") BarDialog { dlg = "" }
}

/** Where a shortcut of the bottom bar or of the corner leads. */
internal fun goShortcut(id: String, ctx: android.content.Context, open: (Screen) -> Unit) = when (id) {
    "mail" -> open(Screen.Mail)
    "feed" -> open(Screen.Feed)
    "ai" -> open(Screen.AiAll)
    "claude" -> aiAccount(app.booper.data.Network.CLAUDE_WEB, Store.accounts.value)?.let { open(aiHome(app.booper.data.Network.CLAUDE_WEB, it.id)) } ?: openAi(app.booper.data.Network.CLAUDE_WEB, ctx)
    else -> Unit
}

/** Where a sideways swipe on the bottom bar leads: Claude, on the tab seen last, unless chosen otherwise. */
internal fun barSwipe(k: String) = Extra.text(k).ifEmpty { if (k == "swipeU") "search" else "step" }

/** The pages a swipe goes through one by one: those of the bottom bar, Mail always among them, Claude last since it has no bar of its own. */
internal fun swipePages(): List<String> {
    val on = barOrder()
    return listOf("inbox", "archive", "mail", "feed", "claude").filter { it == "inbox" || it == "mail" || it in on }
}

/** One page along from where one is: [here] is the screen with the bar, empty on the inbox itself; [way] 1 is the next, -1 the one before. */
internal fun pageStep(here: String, way: Int, ctx: android.content.Context) {
    val pages = swipePages()
    val now = pages.indexOf(here.ifEmpty { Ui.space })
    if (now < 0) return
    // round and round: after the last comes the first
    val to = pages[(now + way + pages.size) % pages.size]
    if (to == here.ifEmpty { Ui.space }) return
    if (to == "inbox" || to == "archive") { if (here.isNotEmpty()) Nav.home(); Ui.searching = false; Ui.query = ""; Ui.selected.clear(); Ui.space = to; return }
    goShortcut(to, ctx) { if (here.isEmpty()) Nav.pushFrom(it, way) else if (to == "claude") { Nav.home(); Nav.pushFrom(it, way) } else Nav.turnTo(it, way) }
}
