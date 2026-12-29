package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Extra
import app.booper.engine.Engine
import app.booper.engine.PageAi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val Line = Color(0xFF232323)
private val Dim = Color(0xFF9A9A9E)
private val Bad = Color(0xFFFFB4B4)

private data class CxRow(val id: String, val title: String, val at: Long, val state: String, val where: String, val plus: Int, val minus: Int, val fresh: Boolean)
private data class CxPlace(val id: String, val name: String, val branch: String, val pin: Boolean)
private class CxTask(val title: String, val asked: String, val answer: String, val diff: List<String>, val state: String, val err: String, val pulls: List<String>)

private fun list(a: JSONArray?): List<JSONObject> = (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }
private fun open(state: String) = state in setOf("in_progress", "pending", "queued", "running")
private fun word(state: String) = when (state) { "completed" -> L("Done"); "failed", "error" -> L("Failed"); "cancelled", "canceled" -> L("Cancelled"); else -> if (open(state)) L("Working") else "" }

/** Asks now, and again every [pause] while Booper is looked at; a pause of 0 asks once. */
@Composable
private fun Again(key: Any?, pause: () -> Long, ask: suspend () -> Unit) = LaunchedEffect(key) {
    while (true) {
        Engine.front.first { it > 0 }
        ask()
        val p = pause(); if (p <= 0) break
        delay(p)
    }
}

/** The frame of these screens: back, the title, a new look, and the site's own page for what is not here. */
@Composable
private fun Frame(accId: String, title: String, path: String, wrong: String, again: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
    val app = remember(accId) { PageAi.of(accId) }
    fun site() { if (wrong == app.human) Engine.reload(accId) else Engine.openPage(accId, path); Nav.push(Screen.Web(accId, title)) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Knob(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) { Nav.pop() }
        Text(title, Modifier.weight(1f).padding(start = 4.dp), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Knob(Icons.Outlined.Refresh, L("Refresh"), again)
        Knob(Icons.Outlined.Language, L("Open page")) { site() }
    }
    if (wrong.isNotBlank()) Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1A0D0D)).padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(wrong, Modifier.weight(1f), color = Bad, fontSize = 13.5.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
        if (wrong == app.human) TextButton({ site() }) { Text(L("Open the check"), color = Color.White) } else TextButton(again) { Text(L("Try again"), color = Color.White) }
    }
    content()
}
@Composable
private fun Knob(icon: ImageVector, name: String, click: () -> Unit) =
    Box(Modifier.size(44.dp).clip(CircleShape).border(1.dp, Line, CircleShape).clickable(onClick = click), contentAlignment = Alignment.Center) { Icon(icon, name, Modifier.size(22.dp), tint = Color.White) }

@Composable
private fun Counts(plus: Int, minus: Int) { if (plus > 0) Text("+$plus", color = Color(0xFF7BD88F), fontSize = 13.sp); if (minus > 0) Text("-$minus", color = Color(0xFFFF8A8A), fontSize = 13.sp) }

/** Codex' tasks in the cloud, and a field to start one. */
@Composable
fun CodexScreen(accId: String) {
    val app = remember(accId) { PageAi.of(accId) }
    var rows by remember { mutableStateOf<List<CxRow>?>(null) }
    var cursor by remember { mutableStateOf("") }
    var places by remember { mutableStateOf<List<CxPlace>?>(null) }
    var place by remember { mutableStateOf(Extra.text("codex_place_$accId")) }
    var branch by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var wrong by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var turn by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    fun rowsOf(o: JSONObject) = list(o.optJSONArray("rows")).map { CxRow(it.optString("id"), it.optString("title"), it.optLong("at"), it.optString("state"), it.optString("where"), it.optInt("plus"), it.optInt("minus"), it.optBoolean("fresh")) }
    suspend fun load() {
        try {
            val o = app.call("codex") as? JSONObject ?: return
            val new = rowsOf(o); val had = rows.orEmpty()
            // what was loaded further down stays
            if (had.size <= new.size) { rows = new; cursor = o.optString("cursor") } else { val ids = new.mapTo(HashSet()) { it.id }; rows = new + had.filter { it.id !in ids } }
            if (places == null) places = list((app.call("codexPlaces") as? JSONObject)?.optJSONArray("rows")).map { CxPlace(it.optString("id"), it.optString("name"), it.optString("branch"), it.optBoolean("pin")) }.sortedByDescending { it.pin }
            wrong = ""
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { wrong = app.fail(e) }
    }
    // often only while something is being worked on
    Again(accId to turn, { if (rows.orEmpty().any { open(it.state) }) 15_000 else 90_000 }) { load() }
    val at = places?.let { l -> l.firstOrNull { it.id == place } ?: l.firstOrNull() }
    fun start() {
        val p = at ?: return; val t = text.trim(); if (t.isEmpty() || sending) return
        sending = true
        scope.launch {
            try {
                val o = app.call("codexNew", JSONObject().put("place", p.id).put("branch", branch.trim().ifEmpty { p.branch.ifEmpty { "main" } }).put("text", t), 60_000) as? JSONObject
                text = ""; wrong = ""; turn++
                o?.optString("id")?.takeIf { it.isNotEmpty() }?.let { Nav.push(Screen.CodexTask(accId, it, t.lineSequence().first().take(60))) }
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { wrong = app.fail(e) } finally { sending = false }
        }
    }
    Frame(accId, "Codex", "/codex", wrong, { turn++ }) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
            val l = rows
            if (l == null || l.isEmpty()) item { Text(if (l == null && wrong.isEmpty()) L("Loading…") else if (l == null) "" else L("Nothing here yet"), Modifier.fillMaxWidth().padding(40.dp), color = Dim) }
            items(l.orEmpty(), key = { it.id }) { r ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { Nav.push(Screen.CodexTask(accId, r.id, r.title)) }.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    Text(r.title.ifBlank { L("Task") }, color = Color.White, fontSize = 16.5.sp, fontWeight = if (r.fresh) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(listOf(word(r.state), r.where, if (r.at > 0) stamp(r.at) else "").filter { it.isNotBlank() }.joinToString(" · "), Modifier.weight(1f, false), color = if (r.state == "failed") Bad else Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Counts(r.plus, r.minus)
                    }
                }
            }
            if (cursor.isNotEmpty()) item { TextButton({
                val from = cursor; cursor = ""
                scope.launch {
                    try { (app.call("codex", JSONObject().put("cursor", from)) as? JSONObject)?.let { o -> val ids = rows.orEmpty().mapTo(HashSet()) { it.id }; rows = rows.orEmpty() + rowsOf(o).filter { ids.add(it.id) }; cursor = o.optString("cursor") } }
                    catch (e: CancellationException) { throw e } catch (e: Throwable) { cursor = from; wrong = app.fail(e) }
                }
            }) { Text(L("Show more"), color = Color.White) } }
        }
        val all = places ?: return@Frame
        if (all.isEmpty()) { Text(L("Codex has no environment yet. One is made on its page."), Modifier.padding(16.dp), color = Dim, fontSize = 14.sp); return@Frame }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            all.forEach { p -> val on = p.id == at?.id
                Text(p.name, Modifier.clip(CircleShape).background(if (on) Color.White else Color.Black).border(1.dp, Line, CircleShape).clickable { place = p.id; branch = ""; Extra.put("codex_place_$accId", p.id) }.padding(horizontal = 13.dp, vertical = 8.dp), color = if (on) Color.Black else Color.White, fontSize = 13.5.sp, maxLines = 1) }
        }
        OutlinedTextField(branch, { branch = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp), singleLine = true, placeholder = { Text(L("Branch") + ": " + at?.branch.orEmpty().ifEmpty { "main" }, color = Dim) }, shape = RoundedCornerShape(20.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), maxLines = 6, placeholder = { Text(L("What should Codex do?"), color = Dim) }, shape = RoundedCornerShape(24.dp))
            val can = text.isNotBlank() && !sending
            Box(Modifier.padding(bottom = 4.dp).size(48.dp).clip(CircleShape).background(if (can) Color.White else Color(0xFF2A2A2A)).clickable(can) { start() }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ArrowUpward, L("Send"), tint = if (can) Color.Black else Dim) }
        }
    }
}

/** One task: what was asked, what Codex answered, and what it changed. */
@Composable
fun CodexTaskScreen(accId: String, id: String, title: String) {
    val app = remember(accId) { PageAi.of(accId) }
    var task by remember { mutableStateOf<CxTask?>(null) }
    var wrong by remember { mutableStateOf("") }
    var turn by remember { mutableIntStateOf(0) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Again(id to turn, { val t = task; if (t == null || open(t.state)) 12_000 else 0 }) {
        try {
            (app.call("codexTask", JSONObject().put("id", id), 45_000) as? JSONObject)?.let { o ->
                val p = o.optJSONArray("pulls")
                task = CxTask(o.optString("title"), o.optString("asked"), o.optString("answer"), o.optString("diff").trimEnd().let { if (it.isEmpty()) emptyList() else it.lines() }, o.optString("state"), o.optString("err"), (0 until (p?.length() ?: 0)).map { p!!.optString(it) }.distinct())
            }
            wrong = ""
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { wrong = app.fail(e) }
    }
    val t = task
    Frame(accId, t?.title?.ifBlank { null } ?: title.ifBlank { L("Task") }, "/codex/tasks/$id", wrong, { turn++ }) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (t == null) { if (wrong.isEmpty()) Text(L("Loading…"), color = Dim); return@Column }
            if (t.asked.isNotBlank()) Text(t.asked, Modifier.align(Alignment.End).padding(start = 40.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF1C1C1E)).padding(horizontal = 14.dp, vertical = 10.dp), color = Color.White, fontSize = 16.sp)
            word(t.state).let { if (it.isNotEmpty()) Text(if (open(t.state)) it + " · " + L("It answers here as soon as it is done") else it, color = if (t.state == "failed") Bad else Dim, fontSize = 13.5.sp) }
            if (t.err.isNotBlank()) Text(t.err, color = Bad, fontSize = 14.sp)
            if (t.answer.isNotBlank()) MarkdownText(t.answer)
            t.pulls.forEach { u -> Text(u.removePrefix("https://github.com/"), Modifier.clip(CircleShape).border(1.dp, Line, CircleShape).clickable { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) } }.padding(horizontal = 14.dp, vertical = 9.dp), color = Color.White, fontSize = 14.sp) }
            if (t.diff.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(L("Changes"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Counts(t.diff.count { it.startsWith("+") && !it.startsWith("+++") }, t.diff.count { it.startsWith("-") && !it.startsWith("---") })
                }
                DiffView(t.diff, 200)
            }
        }
    }
}

/** What is left of the limits of the ChatGPT account. */
@Composable
fun CodexUseScreen(accId: String) {
    val app = remember(accId) { PageAi.of(accId) }
    var got by remember { mutableStateOf<JSONObject?>(null) }
    var wrong by remember { mutableStateOf("") }
    var turn by remember { mutableIntStateOf(0) }
    Again(turn, { 120_000 }) { try { got = app.call("codexUse") as? JSONObject; wrong = "" } catch (e: CancellationException) { throw e } catch (e: Throwable) { wrong = app.fail(e) } }
    Frame(accId, L("Usage"), "/codex/settings/usage", wrong, { turn++ }) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            val o = got
            if (o == null) { if (wrong.isEmpty()) Text(L("Loading…"), Modifier.padding(24.dp), color = Dim); return@Column }
            val l = list(o.optJSONArray("rows"))
            if (l.isEmpty()) Text(L("Nothing here yet"), Modifier.padding(24.dp), color = Dim)
            l.forEach { r ->
                val h = r.optLong("secs") / 3600; val span = if (h <= 0) "" else if (h < 48) L("%d hours").format(h) else L("%d days").format(h / 24); val p = r.optInt("percent")
                Meter(listOf(r.optString("name").ifBlank { "Codex" }, span).filter { it.isNotBlank() }.joinToString(" · "), p, whenResets(r.optLong("at")), p >= 80)
            }
            val more = listOf(L("Plan") to o.optString("plan"), L("Credits") to o.optString("credits").let { if (it == "unlimited") L("Unlimited") else it })
            more.filter { it.second.isNotBlank() }.forEach { (k, v) -> Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) { Text(k, Modifier.weight(1f), color = Dim, fontSize = 15.sp); Text(v, color = Color.White, fontSize = 15.sp) } }
        }
    }
}
