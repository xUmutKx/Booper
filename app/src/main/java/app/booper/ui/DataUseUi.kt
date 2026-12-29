package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

private fun amount(b: Long) = if (b >= 1_000_000_000L) "%.1f GB".format(b / 1e9) else "%d MB".format(b / 1_000_000L)

@Composable
private fun Share(name: String, bytes: Long, most: Long) = Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 7.dp)) {
    Row { Text(name, Modifier.weight(1f)); Text(amount(bytes), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0xFF26272B))) {
        Box(Modifier.fillMaxWidth(if (most > 0) (bytes.toFloat() / most).coerceIn(0f, 1f) else 0f).height(4.dp).background(MaterialTheme.colorScheme.primary))
    }
}

/** How much data Booper used, and what for. */
@Composable
fun DataUseScreen() {
    val ctx = LocalContext.current
    var days by remember { mutableStateOf(1) }
    var sums by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    var parts by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    LaunchedEffect(days) {
        withContext(Dispatchers.IO) {
            val c = java.util.Calendar.getInstance().apply { listOf(java.util.Calendar.HOUR_OF_DAY, java.util.Calendar.MINUTE, java.util.Calendar.SECOND, java.util.Calendar.MILLISECOND).forEach { set(it, 0) }; add(java.util.Calendar.DAY_OF_YEAR, 1 - days) }.timeInMillis
            val l = listOf("Wi-Fi" to false, L("Mobile data") to true).flatMap { (n, mobile) ->
                DataUse.total(ctx, mobile, c)?.let { listOf(n + " · " + L("Booper open") to it.open, n + " · " + L("In the background") to it.behind) }.orEmpty() }
            val p = DataUse.shares(days)
            withContext(Dispatchers.Main) { sums = l; parts = p }
        }
    }
    SubPage(L("Data use")) {
        item { Row(Modifier.padding(horizontal = 14.dp)) { listOf(1 to L("Today"), 7 to L("7 days"), 30 to L("30 days")).forEach { (n, t) ->
            TextButton({ days = n }) { Text(t, color = if (n == days) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (n == days) FontWeight.Bold else FontWeight.Normal) } } } }
        item { Header(L("Counted by Android")) }
        val most = sums.maxOfOrNull { it.second } ?: 0L
        sums.forEach { (n, b) -> item { Share(n, b, most) } }
        if (sums.isEmpty()) item { Text(L("This phone does not tell"), Modifier.padding(horizontal = 24.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { Header(L("What for")) }
        val top = parts.maxOfOrNull { it.second } ?: 0L
        parts.forEach { (k, b) -> item { Share(when (k) {
            DataUse.OPEN -> L("Booper open"); DataUse.DIRECT -> L("Direct connections in the background")
            else -> L("Hidden page") + " · " + (Network.entries.firstOrNull { it.id == k }?.title ?: k)
        }, b, top) } }
        item { Text(L("Told apart by what was running at the time, so it is an estimate. It is counted from this version on."), Modifier.padding(horizontal = 24.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }
    }
}
