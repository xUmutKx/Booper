package app.booper.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import coil.compose.AsyncImage
import app.booper.data.Network
import app.booper.engine.Engine
import java.util.Calendar
import java.util.Locale

/** Back-stack destinations. */
sealed class Screen {
    data object Inbox : Screen()
    data object Spaces : Screen()
    data class Chat(val key: String) : Screen()
    data class ChatInfo(val key: String) : Screen()
    data class MediaView(val src: String) : Screen()
    data class Web(val accId: String) : Screen()
    data object Settings : Screen()
    data object Accounts : Screen()
    data object Appearance : Screen()
    data object Notifications : Screen()
    data object Privacy : Screen()
    data object Labs : Screen()
    data object Storage : Screen()
    data object AppIcon : Screen()
    data object SendLater : Screen()
    data object About : Screen()
}

fun Long.color() = Color(this.toInt())

@Composable
fun Avatar(src: String?, title: String, size: Dp = 56.dp, network: Network? = null, obscure: Boolean = false) {
    val v by Engine.mediaVersion.collectAsState()
    Box(Modifier.size(size)) {
        val model: Any? = src?.let { s -> Engine.mediaFile(s) ?: s.takeIf { it.startsWith("http") } }
        val initials = title.split(' ', '-', '_').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase(Locale.getDefault()) }.ifBlank { "?" }
        val bg = palette[(title.hashCode() and 0x7fffffff) % palette.size]
        Box(
            Modifier.size(size).clip(CircleShape).background(bg).let { if (obscure && Build.VERSION.SDK_INT >= 31) it.blur(12.dp) else it },
            contentAlignment = Alignment.Center
        ) {
            Text(initials, color = Color.White, fontWeight = FontWeight.Black, fontSize = (size.value * 0.36f).sp)
            if (model != null && v >= 0) AsyncImage(model, null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
        }
        if (network != null) NetBadge(network, Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp), size * 0.38f)
    }
}

@Composable
fun NetBadge(n: Network, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Box(
        modifier.size(size).clip(CircleShape).background(Color(n.color.toInt())).border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
        contentAlignment = Alignment.Center
    ) { Text(n.short.take(2), color = Color.White, fontSize = (size.value * 0.36f).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = (size.value * 0.4f).sp) }
}

val palette = listOf(Color(0xFF8E7CFF), Color(0xFFFF7A1A), Color(0xFF2EC4B6), Color(0xFFE0457B), Color(0xFF4B6BFF), Color(0xFF16C47F), Color(0xFFF2B705), Color(0xFF9B4DFF))

@Composable
fun MenuRow(icon: ImageVector, text: String, sub: String? = null, selected: Boolean = false, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(RoundedCornerShape(22.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(26.dp))
        Spacer(Modifier.width(22.dp))
        Column(Modifier.weight(1f)) {
            Text(text, fontSize = 18.sp)
            if (sub != null) Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

@Composable
fun SwitchRow(icon: ImageVector, text: String, sub: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) =
    MenuRow(icon, text, sub, trailing = { Switch(checked, onChange) }) { onChange(!checked) }

fun bytes(b: Long): String = when {
    b >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", b / (1L shl 20).toDouble())
    b >= 1L shl 10 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
    else -> "$b B"
}

/** Turns web-client time labels ("21:17", "Dün", "Pzt", "12.11.2026", "3h") into a sortable epoch. */
fun timeRank(t: String, fallback: Long): Long {
    val s = t.trim().lowercase(Locale.getDefault())
    val now = Calendar.getInstance()
    fun cal(f: Calendar.() -> Unit) = (now.clone() as Calendar).apply(f).timeInMillis
    Regex("""^(\d{1,2})[:.](\d{2})\s*(am|pm|öö|ös)?$""").find(s)?.let { m ->
        var h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt()
        val ap = m.groupValues[3]; if ((ap == "pm" || ap == "ös") && h < 12) h += 12; if ((ap == "am" || ap == "öö") && h == 12) h = 0
        var v = cal { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, mi); set(Calendar.SECOND, 0) }
        if (v > now.timeInMillis + 60_000) v -= 86_400_000
        return v
    }
    if (s in setOf("dün", "yesterday")) return cal { add(Calendar.DAY_OF_YEAR, -1); set(Calendar.HOUR_OF_DAY, 12) } - (fallback % 1000)
    if (s in setOf("şimdi", "now", "bugün", "today")) return now.timeInMillis
    val days = listOf(listOf("paz", "sun", "pazar", "sunday"), listOf("pzt", "mon", "pazartesi", "monday"), listOf("sal", "tue", "salı", "tuesday"),
        listOf("çar", "wed", "çarşamba", "wednesday"), listOf("per", "thu", "perşembe", "thursday"), listOf("cum", "fri", "cuma", "friday"), listOf("cmt", "sat", "cumartesi", "saturday"))
    days.indexOfFirst { s in it }.takeIf { it >= 0 }?.let { d ->
        val today = now.get(Calendar.DAY_OF_WEEK) - 1
        var diff = today - d; if (diff <= 0) diff += 7
        return cal { add(Calendar.DAY_OF_YEAR, -diff); set(Calendar.HOUR_OF_DAY, 12) } - (fallback % 1000)
    }
    Regex("""^(\d{1,2})[./](\d{1,2})[./](\d{2,4})$""").find(s)?.let { m ->
        var y = m.groupValues[3].toInt(); if (y < 100) y += 2000
        return Calendar.getInstance().apply { set(y, m.groupValues[2].toInt() - 1, m.groupValues[1].toInt(), 12, 0) }.timeInMillis - (fallback % 1000)
    }
    Regex("""^(\d+)\s?(s|sn|m|dk|min|h|sa|saat|d|g|gün|w|hf|hafta|y)\b""").find(s)?.let { m ->
        val n = m.groupValues[1].toLong()
        val mult = when (m.groupValues[2]) { "s", "sn" -> 1_000L; "m", "dk", "min" -> 60_000L; "h", "sa", "saat" -> 3_600_000L; "d", "g", "gün" -> 86_400_000L; "w", "hf", "hafta" -> 604_800_000L; else -> 31_536_000_000L }
        return now.timeInMillis - n * mult
    }
    return fallback - 400L * 86_400_000L
}
