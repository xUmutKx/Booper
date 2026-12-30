package app.booper.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Network
import app.booper.engine.Heat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun partName(k: String) = when (k) {
    "screen" -> "Lists, chats and buttons"
    "main" -> "Tasks on the screen's own thread"
    "draw" -> "Drawing and animations"
    "web" -> "Web pages, the part inside Booper"
    "hole" -> "Black hole background"
    "work" -> "Fetching and storing"
    "system" -> "Android's own upkeep"
    else -> "Direct connections and the rest"
}
private fun screenName(k: String) = when (k) {
    "inbox" -> "Inbox"; "chat" -> "Chats"; "claude" -> "Claude"; "ai" -> "Other assistants"; "page" -> "Web page"; "media" -> "Pictures and videos"; else -> "Other screens"
}

@Composable
private fun Share(name: String, much: Float, most: Float, under: String = "") = Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 7.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text(name, Modifier.weight(1f), fontSize = 16.sp); Spacer(Modifier.width(10.dp)); Text("%.1f%%".format(much), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
    if (under.isNotEmpty()) Text(under, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0xFF26272B))) {
        Box(Modifier.fillMaxWidth(if (most > 0) (much / most).coerceIn(0f, 1f) else 0f).height(4.dp).background(MaterialTheme.colorScheme.primary))
    }
}

/** What keeps the phone at work, and how warm it got. */
@Composable
fun HeatScreen() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var hours by remember { mutableStateOf(1) }
    var l by remember { mutableStateOf<List<Heat.Look>>(emptyList()) }
    LaunchedEffect(hours) { while (true) { l = withContext(Dispatchers.IO) { Heat.all(hours) }; kotlinx.coroutines.delay(15_000) } }
    val parts = remember(l) { Heat.shares(l) { it.parts } }
    val pages = remember(l) { Heat.shares(l) { it.pages } }
    val screens = remember(l) { l.groupBy { it.screen }.map { (s, x) -> Triple(s, Heat.mean(x) { it.load }, x.sumOf { it.span } / 60) }.sortedByDescending { it.second } }
    SubPage(L("Heat and load")) {
        item { Row(Modifier.padding(horizontal = 14.dp)) { listOf(1 to L("Last hour"), 24 to L("24 hours"), 72 to L("3 days")).forEach { (n, t) ->
            TextButton({ hours = n }) { Text(t, color = if (n == hours) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (n == hours) FontWeight.Bold else FontWeight.Normal) } } } }
        item { Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            fun give(f: (String) -> Unit) { scope.launch { f(withContext(Dispatchers.IO) { Heat.text(ctx, hours) }) } }
            Pill(L("Share"), false) { give { t ->
                val f = java.io.File(ctx.filesDir, "booper-heat.txt").apply { writeText(t) }
                val u = androidx.core.content.FileProvider.getUriForFile(ctx, "app.booper.files", f)
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
            } }
            Pill(L("Copy"), false) { give { t -> (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("booper heat", t.take(200_000))) } }
            Pill(L("Clear"), false) { Heat.clear(); l = emptyList() }
        } }
        item { SwitchRow(Icons.Outlined.BatterySaver, L("Save power"), L("Moving backgrounds and bubbles stand still, 60 pictures a second instead of 120. When the phone is warm part of it happens by itself."), app.booper.data.Extra.flag("saver")) { v -> app.booper.data.Extra.set("saver", v) } }
        if (l.isEmpty()) { item { Hint(L("Nothing measured yet. Use Booper for a minute and come back.")) }; return@SubPage }
        item { Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
            val mA = l.filter { it.mA > 0 }
            Text(L("Processor") + ": %.0f%%".format(Heat.mean(l) { it.load }), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(L("Battery") + ": %.1f °C → %.1f °C".format(l.first().heat, l.last().heat) + " · " + L("highest") + " %.1f °C".format(l.maxOf { it.heat }), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(L("Drawn per second") + ": %.0f".format(Heat.mean(l) { it.frames.toFloat() }) + " · " + L("Open pages") + ": %.0f".format(Heat.mean(l) { it.open.toFloat() }), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (mA.isNotEmpty()) Text(L("The whole phone draws") + ": %.0f mA".format(Heat.mean(mA) { it.mA.toFloat() }), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val on = l.filter { it.plugged }.sumOf { it.span } / 60
            if (on > 0) Text(L("On the charger") + ": " + L("%s min").format("$on") + " · " + L("charging warms the phone too"), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } }
        item { Header(L("What works in Booper")) }
        val top = parts.maxOfOrNull { it.second } ?: 0f
        parts.forEach { (k, v) -> item(key = "p$k") { Share(L(partName(k)), v, top) } }
        if (pages.isNotEmpty()) {
            item { Header(L("Hidden web pages")) }
            val high = pages.maxOf { it.second }
            pages.forEach { (k, v) -> item(key = "g$k") { Share(Network.entries.firstOrNull { it.id == k }?.title ?: k, v, high) } }
        }
        item { Header(L("By screen")) }
        val most = screens.maxOfOrNull { it.second } ?: 0f
        screens.forEach { (s, v, m) -> item(key = "s$s") { Share(L(screenName(s)), v, most, L("%s min").format("$m")) } }
        item { Hint(L("100% is one whole core of the processor. Web pages work outside Booper: of theirs only the longer stretches can be seen, so they take more than it says here. Measured only while Booper is open, kept for three days on this phone. What is shared holds numbers and kinds of screens, no names and no messages.")) }
    }
}
