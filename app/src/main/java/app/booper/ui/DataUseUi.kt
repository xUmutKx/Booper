package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import app.booper.engine.DataUse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun howMuch(b: Long) = when { b >= 1_000_000_000L -> "%.1f GB".format(b / 1e9); b >= 10_000_000L -> "%d MB".format(b / 1_000_000L); b >= 100_000L -> "%.1f MB".format(b / 1e6); else -> "%d KB".format(b / 1000) }

@Composable
private fun Used(name: String, all: Long, behind: Long, most: Long, mark: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    mark(); Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
        Row { Text(name, Modifier.weight(1f), fontSize = 16.sp); Text(howMuch(all), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        Text(L("In the background") + ": " + howMuch(behind), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0xFF26272B))) {
            Box(Modifier.fillMaxWidth(if (most > 0) (all.toFloat() / most).coerceIn(0f, 1f) else 0f).height(4.dp).background(MaterialTheme.colorScheme.primary))
        }
    }
}

private fun forWhat(k: String) = when (k) {
    "talk" -> "Conversations and the pictures in them" to Icons.Outlined.Forum
    "live" -> "Answers while they are written" to Icons.Outlined.Bolt
    "sent" -> "Messages and files sent" to Icons.Outlined.Upload
    "files" -> "Files and pictures brought" to Icons.Outlined.Download
    "voice" -> "Speech typing" to Icons.Outlined.Mic
    "browser" -> "Claude's browser, live" to Icons.Outlined.Language
    else -> "Lists and limits" to Icons.Outlined.MoreHoriz
}

/** How much data each network used. */
@Composable
fun DataUseScreen() {
    val ctx = LocalContext.current
    var days by remember { mutableStateOf(1) }
    var sums by remember { mutableStateOf<List<Triple<String, Long, Long>>>(emptyList()) }
    var parts by remember { mutableStateOf<List<DataUse.Part>>(emptyList()) }
    var kinds by remember { mutableStateOf<List<DataUse.Part>>(emptyList()) }
    LaunchedEffect(days) {
        while (true) {
            withContext(Dispatchers.IO) {
                val from = java.util.Calendar.getInstance().apply { listOf(java.util.Calendar.HOUR_OF_DAY, java.util.Calendar.MINUTE, java.util.Calendar.SECOND, java.util.Calendar.MILLISECOND).forEach { set(it, 0) }; add(java.util.Calendar.DAY_OF_YEAR, 1 - days) }.timeInMillis
                val l = listOf("Wi-Fi" to false, L("Mobile data") to true).mapNotNull { (n, mobile) -> DataUse.total(ctx, mobile, from)?.let { Triple(n, it.open + it.behind, it.behind) } }
                val p = DataUse.parts(days); val k = DataUse.kinds(days)
                withContext(Dispatchers.Main) { sums = l; parts = p; kinds = k }
            }
            kotlinx.coroutines.delay(5000)
        }
    }
    SubPage(L("Data use")) {
        item { Row(Modifier.padding(horizontal = 14.dp)) { listOf(1 to L("Today"), 7 to L("7 days"), 30 to L("30 days")).forEach { (n, t) ->
            TextButton({ days = n }) { Text(t, color = if (n == days) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (n == days) FontWeight.Bold else FontWeight.Normal) } } } }
        item { Header(L("By network")) }
        val top = parts.maxOfOrNull { it.all } ?: 0L
        if (parts.isEmpty()) item { Hint(L("Nothing counted yet")) }
        parts.forEach { p -> item(key = p.who) {
            val n = Network.entries.firstOrNull { it.id == p.who }
            Used(n?.title ?: if (p.who == DataUse.MAIL) L("Mail") else L("Everything else"), p.all, p.behind, top) {
                if (n != null) NetTile(n, 28.dp) else Icon(if (p.who == DataUse.MAIL) Icons.Outlined.Mail else Icons.Outlined.MoreHoriz, null, Modifier.size(28.dp))
            }
        } }
        if (kinds.isNotEmpty()) {
            item { Header(L("What Claude used it for")) }
            val high = kinds.maxOf { it.all }
            kinds.forEach { k -> item(key = "k" + k.who) { val (n, i) = forWhat(k.who); Used(L(n), k.all, k.behind, high) { Icon(i, null, Modifier.size(24.dp)) } } }
            item { Hint(L("Counted from this version on. Where Claude's own page does the asking it is an estimate.")) }
        }
        item { Header(L("Counted by Android")) }
        val most = sums.maxOfOrNull { it.second } ?: 0L
        sums.forEach { (n, all, behind) -> item { Used(n, all, behind, most) {} } }
        if (sums.isEmpty()) item { Hint(L("This phone does not tell")) }
        item { Hint(L("WhatsApp, Telegram, Instagram, Signal and Discord are counted exactly. For networks that are web pages it is an estimate. The list by network begins with this version; Android's own count goes further back.")) }
    }
}
