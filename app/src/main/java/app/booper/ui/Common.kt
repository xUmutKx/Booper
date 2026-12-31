package app.booper.ui

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.mutableFloatStateOf
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.luminance
import android.os.Build
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material.icons.outlined.Group
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import app.booper.data.Chat
import app.booper.data.Network
import app.booper.data.glyph
import app.booper.data.tile
import app.booper.data.Store
import app.booper.engine.Engine
import java.util.Calendar
import java.util.Locale

/** Back-stack destinations. */
sealed class Screen {
    data object Inbox : Screen()
    data object Spaces : Screen()
    data class Discord(val accId: String) : Screen()
    data class Claude(val accId: String) : Screen()
    data class Duet(val accId: String) : Screen()
    /** A conversation of a claude.ai account; [kind] is chat, code or duet, an empty [id] starts a new one. */
    data class ClaudeTalk(val accId: String, val kind: String, val id: String, val org: String, val temp: Boolean = false, val no: Long = if (id.isEmpty()) System.nanoTime() else 0L) : Screen()
    /** ChatGPT or Gemini with an account; a talk without an id is a new one, inside [path] when that is a project, gem or notebook. [no] tells new ones apart. */
    data class Ai(val accId: String) : Screen()
    data class Notebooks(val accId: String) : Screen()
    data class Notebook(val accId: String, val id: String, val title: String) : Screen()
    data class AiTalk(val accId: String, val id: String, val title: String, val path: String = "", val temp: Boolean = false, val no: Long = if (id.isEmpty()) System.nanoTime() else 0L) : Screen()
    data class LocalGroup(val id: String) : Screen()
    data class LocalGroupEdit(val id: String) : Screen()
    data class Chat(val key: String) : Screen()
    /** [from]: set when a person was tapped somewhere, for the group they were tapped in. */
    data class ChatInfo(val key: String, val from: Person? = null) : Screen()
    data class MediaView(val src: String) : Screen()
    /** Somebody's profile picture, large. */
    data class Face(val accId: String, val name: String, val id: String = "", val group: String = "", val msg: String = "") : Screen()
    data class Web(val accId: String, val title: String = "") : Screen()
    /** Reddit's own page, looked at without an account. */
    data class Look(val path: String = "") : Screen()
    data object PrivateAsk : Screen()
    data class Link(val url: String, val accId: String) : Screen()
    /** A post of Bluesky, Pixiv or Tumblr with its comments. */
    data class PostPage(val src: String, val id: String) : Screen()
    /** ChatGPT's dot, the agent that works on its own, on its page for computers. */
    data class Dot(val accId: String) : Screen()
    /** Codex' tasks in the cloud, one of them, and what is left of the account's limits. */
    data class Codex(val accId: String) : Screen()
    data class CodexTask(val accId: String, val id: String, val title: String) : Screen()
    data class CodexUse(val accId: String) : Screen()
    /** What was kept on this phone from Social; [src] "" is all of it. */
    data class Shelf(val src: String, val saved: Boolean) : Screen()
    data object DataUse : Screen()
    data object HeatUse : Screen()
    data class Login(val accId: String, val fresh: Boolean = false) : Screen()
    data object Settings : Screen()
    data object Accounts : Screen()
    /** Every assistant's conversations in one list. */
    data object AiAll : Screen()
    /** Whom to send what was shared into Booper. */
    data object ShareTo : Screen()
    data object Appearance : Screen()
    data object Customize : Screen()
    data object Notifications : Screen()
    data object Privacy : Screen()
    data object Labs : Screen()
    data object Storage : Screen()
    data object AppIcon : Screen()
    data object SendLater : Screen()
    data object NewChat : Screen()
    data object Notes : Screen()
    data object Usage : Screen()
    data object CreateGroup : Screen()
    data object About : Screen()
    data object CrashLog : Screen()
    data object RedditFilter : Screen()
    /** Bookmarks of one chat, or of all with an empty key. */
    data class Starred(val key: String) : Screen()
    data class ChatStats(val key: String) : Screen()
    /** This day in earlier years. */
    data object Past : Screen()
    data object Car : Screen()
    /** Two chats at once. */
    data class Split(val a: String, val b: String) : Screen()
    /** A location sent in a chat; [text] is what it was when opened. */
    data class Place(val key: String, val id: String, val text: String) : Screen()
    data object Stories : Screen()
    data object Blast : Screen()
    data object Recap : Screen()
    data object Feed : Screen()
    data object SocialNews : Screen()
    /** A GitHub repository; [tab] is code, issues, pulls, builds, releases or commits. */
    data class GitRepo(val repo: String, val tab: String = "code") : Screen()
    data class GitTalk(val repo: String, val n: Int) : Screen()
    /** [get]: opened from a notification, the APK is downloaded without asking. */
    data class GitRun(val repo: String, val id: Long, val get: Boolean = false) : Screen()
    data class GitFile(val repo: String, val path: String, val ref: String, val push: Boolean, val fresh: Boolean = false) : Screen()
    /** Branch [head] on its way into [base] (empty: the main one), to be approved with one tap. */
    data class GitJoin(val repo: String, val base: String, val head: String) : Screen()
    data class GitDiff(val repo: String, val what: String, val title: String) : Screen()
    data class IgProfile(val accId: String, val user: String) : Screen()
    data class IgPost(val accId: String, val id: String) : Screen()
    data object Mail : Screen()
    data class MailView(val folder: String, val uid: Long, val from: String, val subject: String, val date: Long, val acc: String = "") : Screen()
    data class MailCompose(val to: String, val cc: String, val subject: String, val body: String, val replyId: String = "", val acc: String = "") : Screen()
    data class Video(val src: String) : Screen()
    data class Gallery(val items: List<GalleryItem>, val start: Int) : Screen()
    data class TextFile(val path: String, val name: String) : Screen()
    /** A file in Booper's own viewer. */
    data class FileView(val path: String, val name: String) : Screen()
    /** The files of all chats and mails. */
    data object Files : Screen()
    data class ChatMedia(val key: String) : Screen()
    data class PhotoStack(val items: List<GalleryItem>) : Screen()
    data class Person(val accId: String, val name: String, val id: String, val phone: String, val group: String, val admin: Boolean, val iAmAdmin: Boolean, val chatKey: String, val msg: String = "") : Screen()
}

fun Long.color() = Color(this.toInt())

/** The messages of these chats, one list for each key. What comes in elsewhere does not make the caller work again. */
@Composable
internal fun messagesOf(keys: List<String>): List<List<app.booper.data.Message>> = androidx.compose.runtime.key(keys) {
    remember { Store.messages.map { all -> keys.map { all[it].orEmpty() } }.distinctUntilChanged() }
        .collectAsState(remember { Store.messages.value.let { all -> keys.map { all[it].orEmpty() } } }).value
}

/** Display name: local nickname wins over the network title. */
fun Chat.name(): String = Store.meta(key).nick.ifBlank { app.booper.engine.Contacts.clean(title) }
fun Chat.avatarSrc(): String? = Engine.avatarOverride(key) ?: avatar

@Composable
fun Avatar(src: String?, title: String, size: Dp = 56.dp, network: Network? = null, obscure: Boolean = false, badge: Boolean = true, accId: String? = null) {
    val v by Engine.mediaVersion.collectAsState()
    Box(Modifier.size(size)) {
        val own = src?.let { Engine.mediaFile(it) }
        // a video as profile picture plays where it is big enough and stands still in lists
        val clip = own != null && src?.startsWith("av:") == true && Engine.isClip(own)
        val still by androidx.compose.runtime.produceState<java.io.File?>(null, own, clip, v) { value = if (clip) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Engine.still(own!!) } else null }
        val model: Any? = if (clip) still else own ?: src?.takeIf { it.startsWith("http") }
        val initials = title.split(' ', '-', '_', ',').filter { it.isNotBlank() && it[0].isLetterOrDigit() }.take(2)
            .joinToString("") { it.take(1).uppercase(Locale.getDefault()) }.ifBlank { title.take(1).ifBlank { "?" } }
        Box(
            Modifier.size(size).clip(CircleShape).background(Color.Black).let { if (model == null) it.border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape) else it }.let { if (obscure && Build.VERSION.SDK_INT >= 31) it.blur(12.dp) else it },
            contentAlignment = Alignment.Center
        ) {
            if (model == null && app.booper.engine.Faces.style > 0) DrawnFace(app.booper.engine.Faces.of(title), size)
            else Text(initials, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.34f).sp)
            // signed addresses change all the time, the picture behind them does not: it is kept under its own name
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val pic = remember(model) { (model as? String)?.let { u -> Engine.stableUrl(u)?.let { k -> coil.request.ImageRequest.Builder(ctx).data(u).memoryCacheKey("av:$k").diskCacheKey("av:$k").placeholderMemoryCacheKey("av:$k").build() } } ?: model }
            if (pic != null && v >= 0) AsyncImage(pic, null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop, onError = { (model as? String)?.let { app.booper.engine.Native.pictureLost(it) } })
            if (clip && size >= 72.dp) ClipView(own!!, Modifier.size(size).clip(CircleShape))
        }
        if (network != null && badge) NetBadge(network, Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp), (size * 0.414f).coerceAtLeast(18.dp), accId)
    }
}

/** A short silent video that starts over at its end. */
@Composable
fun ClipView(f: java.io.File, modifier: Modifier) = androidx.compose.runtime.key(f.path + f.lastModified()) {
    androidx.compose.ui.viewinterop.AndroidView({ c -> android.view.TextureView(c).also { t ->
        t.isOpaque = false
        t.surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
            private var p: android.media.MediaPlayer? = null
            private fun fit(w: Int, h: Int) { val m = p ?: return; if (m.videoWidth <= 0 || m.videoHeight <= 0 || w <= 0 || h <= 0) return
                val r = (m.videoWidth.toFloat() / m.videoHeight) / (w.toFloat() / h)
                t.setTransform(android.graphics.Matrix().apply { setScale(maxOf(1f, r), maxOf(1f, 1f / r), w / 2f, h / 2f) }) }
            override fun onSurfaceTextureAvailable(s: android.graphics.SurfaceTexture, w: Int, h: Int) {
                p = runCatching { android.media.MediaPlayer().apply { setDataSource(f.path); setSurface(android.view.Surface(s)); isLooping = true; setVolume(0f, 0f); setOnPreparedListener { fit(t.width, t.height); it.start() }; setOnErrorListener { _, _, _ -> true }; prepareAsync() } }.getOrNull()
            }
            override fun onSurfaceTextureSizeChanged(s: android.graphics.SurfaceTexture, w: Int, h: Int) = fit(w, h)
            override fun onSurfaceTextureDestroyed(s: android.graphics.SurfaceTexture): Boolean { p?.release(); p = null; return true }
            override fun onSurfaceTextureUpdated(s: android.graphics.SurfaceTexture) {}
        }
    } }, modifier)
}

/** Small monochrome network badge on the avatar edge (custom per-account icon if set). */
@Composable
fun NetBadge(n: Network, modifier: Modifier = Modifier, size: Dp = 20.dp, accId: String? = null) {
    val v by Engine.mediaVersion.collectAsState()
    val custom = accId?.let { Engine.avatarOverride("acc|$it") }?.let { Engine.mediaFile(it) }
    Box(
        modifier.size(size).clip(CircleShape).background(Color.Black).padding(2.5.dp),
        contentAlignment = Alignment.Center
    ) {
        if (custom != null && v >= 0) AsyncImage(custom, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        else if (n.tile != 0) androidx.compose.foundation.Image(painterResource(n.tile), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else if (n.glyph != 0) Icon(painterResource(n.glyph), null, Modifier.fillMaxSize(), tint = Color.White)
    }
}

/** Full white on a dark page (the theme's grey-white made the marks look dim), black on a light one. */
@Composable
fun markColor(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color.White else Color.Black

/** Monochrome network mark (Spaces, accounts); custom per-account icon if set. */
@Composable
fun NetTile(n: Network, size: Dp = 30.dp, accId: String? = null) {
    val v by Engine.mediaVersion.collectAsState()
    val custom = accId?.let { Engine.avatarOverride("acc|$it") }?.let { Engine.mediaFile(it) }
    val shape = RoundedCornerShape(size * 0.3f)
    // the mark alone, without a tile behind it: white on dark, black on light
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (custom != null && v >= 0) AsyncImage(custom, null, Modifier.fillMaxSize().clip(shape), contentScale = ContentScale.Crop)
        else androidx.compose.foundation.Image(painterResource(n.tile), n.title, Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(markColor()))
    }
}

val palette = listOf(Color(0xFF8E7CFF), Color(0xFFFF7A1A), Color(0xFF2EC4B6), Color(0xFFE0457B), Color(0xFF4B6BFF), Color(0xFF16C47F), Color(0xFFF2B705), Color(0xFF9B4DFF))
fun nameColor(s: String) = palette[(s.hashCode() and 0x7fffffff) % palette.size]

fun Modifier.dashedBorder(color: Color, radius: Dp = 22.dp, width: Dp = 2.dp) = drawBehind {
    drawRoundRect(color, style = Stroke(width.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))), cornerRadius = CornerRadius(radius.toPx()))
}

/** Rows stand closer together where a screen has many of them. */
val LocalTight = androidx.compose.runtime.compositionLocalOf { false }

@Composable
fun MenuRow(icon: ImageVector, text: String, sub: String? = null, selected: Boolean = false, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(RoundedCornerShape(24.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = if (LocalTight.current) { if (sub == null) 10.dp else 8.dp } else if (sub == null) 14.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(24.dp))
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(text, fontSize = 16.sp)
            if (sub != null) Text(sub, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

@Composable
fun BSwitch(checked: Boolean, onChange: (Boolean) -> Unit) = Switch(
    checked, onChange,
    colors = SwitchDefaults.colors(
        checkedThumbColor = Color.White, checkedTrackColor = Color.Black, checkedBorderColor = Color.White,
        uncheckedThumbColor = Color.White, uncheckedTrackColor = Color.Black, uncheckedBorderColor = Color.White
    )
)

@Composable
fun SwitchRow(icon: ImageVector, text: String, sub: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) =
    MenuRow(icon, text, sub, trailing = { BSwitch(checked, onChange) }) { onChange(!checked) }

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(text, Modifier.clip(RoundedCornerShape(20.dp)).background(if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceVariant)
        .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface, fontSize = 15.sp)
}

fun bytes(b: Long): String = when {
    b >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", b / (1L shl 20).toDouble())
    b >= 1L shl 10 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
    else -> "$b B"
}

/** Turns web-client time labels ("21:17", "Dün", "Mon", "12.11.2026", "3h") into a sortable epoch. */
/** How a time is written in lists: today the clock, this year day and month, before that with the year. */
fun stamp(t: Long): String {
    if (t <= 0) return ""
    val now = Calendar.getInstance(); val then = Calendar.getInstance().apply { timeInMillis = t }
    val year = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    val pattern = when {
        year && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR) -> "HH:mm"
        year -> "d MMM"
        else -> "d MMM yyyy"
    }
    return java.text.SimpleDateFormat(pattern, Locale.getDefault()).format(java.util.Date(t))
}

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

/** "19.12.2026" -> "Today" / "Yesterday" / as-is. */
fun dateLabel(d: String): String {
    val m = Regex("""^(\d{1,2})[./-](\d{1,2})[./-](\d{2,4})$""").find(d.trim()) ?: return d
    val c = Calendar.getInstance()
    var y = m.groupValues[3].toInt(); if (y < 100) y += 2000
    val day = m.groupValues[1].toInt(); val mon = m.groupValues[2].toInt()
    val today = c.get(Calendar.DAY_OF_MONTH) == day && c.get(Calendar.MONTH) + 1 == mon && c.get(Calendar.YEAR) == y
    c.add(Calendar.DAY_OF_YEAR, -1)
    val yest = c.get(Calendar.DAY_OF_MONTH) == day && c.get(Calendar.MONTH) + 1 == mon && c.get(Calendar.YEAR) == y
    return when { today -> L("Today"); yest -> L("Yesterday"); else -> d }
}

@Composable
fun BSlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, steps: Int = 0) = androidx.compose.material3.Slider(
    value, onChange, valueRange = range, steps = steps,
    colors = androidx.compose.material3.SliderDefaults.colors(
        thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0xFF3A3A3C),
        activeTickColor = Color.Black, inactiveTickColor = Color(0xFF8A8A8E)
    )
)


private val hueOf = mapOf(4 to 215f, 5 to 265f, 6 to 335f, 7 to 35f, 8 to 145f, 9 to 175f)

private fun groupColor(nm: String, pal: Int): Color {
    val base = nameColor(nm)
    if (pal in hueOf) { // one hue, members differ only in lightness
        val v = 0.62f + ((nm.hashCode() and 0x7fffffff) % 4) * 0.12f
        return Color(android.graphics.Color.HSVToColor(floatArrayOf(hueOf.getValue(pal), 0.62f, v.coerceAtMost(1f))))
    }
    return when (pal) {
        1 -> { val hsv = FloatArray(3); android.graphics.Color.colorToHSV(base.toArgb(), hsv); Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], 0.32f, 1f))) }
        2 -> { val hsv = FloatArray(3); android.graphics.Color.colorToHSV(base.toArgb(), hsv); Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))) }
        3 -> Color(0xFFBDBDBD)
        10 -> Color.White
        else -> base
    }
}

@Composable
private fun GLetter(nm: String, d: Dp, color: Color = Color.White) {
    val fs = d.value * 0.46f
    Text(nm.trimStart('~', '+', ' ').take(1).uppercase().ifBlank { "?" }, color = color, fontWeight = FontWeight.Bold, fontSize = fs.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        style = androidx.compose.ui.text.TextStyle(lineHeight = fs.sp, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both)))
}

/** Group icon when the group has no picture: little member circles with initials. Style and colours are chosen in Settings. */
@Composable
fun GroupCollage(names: List<String>, size: Dp, style: Int = -1, palette: Int = -1) {
    val st by app.booper.data.Prefs.s.collectAsState()
    val sty = if (style >= 0) style else st.groupStyle
    val pal = if (palette >= 0) palette else st.groupPalette
    val n = names.distinct().filter { it.isNotBlank() }.take(4).ifEmpty { listOf("?") }
    val pos = listOf(Alignment.TopStart, Alignment.TopEnd, Alignment.BottomStart, Alignment.BottomEnd)
    when (sty) {
        1 -> Box(Modifier.size(size).clip(CircleShape).background(Color(0xFF111111))) { // filled
            val d = size * (if (n.size == 1) 0.7f else 0.5f)
            n.forEachIndexed { i, nm ->
                Box(Modifier.align(if (n.size == 1) Alignment.Center else pos[i]).padding(size * 0.04f).size(d).clip(CircleShape).background(groupColor(nm, pal)), contentAlignment = Alignment.Center) {
                    GLetter(nm, d, if (pal == 1 || pal == 3 || pal == 10) Color(0xFF1A1A1A) else Color.White)
                }
            }
        }
        2 -> Box(Modifier.size(size)) { // stacked, overlapping
            val d = size * 0.58f
            val offs = if (n.size == 1) listOf(0.21f to 0.21f) else listOf(0f to 0f, 0.42f to 0.08f, 0.1f to 0.42f, 0.42f to 0.42f)
            n.forEachIndexed { i, nm ->
                Box(Modifier.offset(size * offs[i].first, size * offs[i].second).size(d).clip(CircleShape).background(Color.Black).border(2.dp, Color.Black, CircleShape).padding(2.dp).clip(CircleShape).background(groupColor(nm, pal)), contentAlignment = Alignment.Center) {
                    GLetter(nm, d, if (pal == 1 || pal == 3 || pal == 10) Color(0xFF1A1A1A) else Color.White)
                }
            }
        }
        3 -> Box(Modifier.size(size).clip(CircleShape).background(Color(0xFF111111)).padding(size * 0.1f)) { // rounded tiles
            val d = size * 0.38f
            n.forEachIndexed { i, nm ->
                Box(Modifier.align(if (n.size == 1) Alignment.Center else pos[i]).size(if (n.size == 1) size * 0.6f else d).clip(RoundedCornerShape(size * 0.1f)).background(groupColor(nm, pal).copy(alpha = 0.9f)), contentAlignment = Alignment.Center) {
                    GLetter(nm, d, if (pal == 1 || pal == 3 || pal == 10) Color(0xFF1A1A1A) else Color.White)
                }
            }
        }
        4 -> { // minimal: one soft gradient disc with a group glyph
            val c1 = groupColor(n[0], pal); val c2 = groupColor(n.getOrElse(1) { n[0] }, pal)
            Box(Modifier.size(size).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(c1.copy(alpha = 0.9f), c2.copy(alpha = 0.9f)))), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Group, null, Modifier.size(size * 0.5f), tint = if (pal == 1 || pal == 3 || pal == 10) Color(0xFF1A1A1A) else Color.White)
            }
        }
        else -> Box(Modifier.size(size).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)) { // outlined
            val d = size * (if (n.size == 1) 0.62f else 0.46f)
            n.forEachIndexed { i, nm ->
                Box(Modifier.align(if (n.size == 1) Alignment.Center else pos[i]).padding(size * 0.08f).size(d).clip(CircleShape).background(Color.Black).border(1.dp, groupColor(nm, pal).copy(alpha = 0.85f), CircleShape), contentAlignment = Alignment.Center) {
                    GLetter(nm, d)
                }
            }
        }
    }
}

/** Thin always-visible scroll bar on the right edge of a lazy list. */
fun Modifier.vScrollbar(state: androidx.compose.foundation.lazy.LazyListState): Modifier = drawWithContent {
    drawContent()
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val vis = info.visibleItemsInfo
    if (total > 0 && vis.isNotEmpty() && vis.size < total) {
        val h = size.height
        val barH = (h * vis.size / total).coerceIn(minOf(48f, h), h)
        val first = vis.first()
        val part = if (first.size > 0) (state.firstVisibleItemScrollOffset.toFloat() / first.size).coerceIn(0f, 1f) else 0f
        val f = if (!state.canScrollForward) 1f else ((state.firstVisibleItemIndex + part) / (total - vis.size).coerceAtLeast(1)).coerceIn(0f, 1f)
        // a chat counts from its newest message at the bottom
        val y = (h - barH) * if (info.reverseLayout) 1f - f else f
        drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(size.width - 6f, y), Size(4f, barH), CornerRadius(2f, 2f))
    }
}

/** Soft animated particles behind the chat: 1 cherry blossoms, 2 supernova, 3 snow, 4 hearts, 5 stars, 6 bubbles, 7 black hole, 8 sakura tree, 12 supernova. */
@androidx.compose.runtime.Composable
fun androidx.compose.ui.Modifier.bgAnimation(kind: Int): androidx.compose.ui.Modifier {
    if (kind == 0) return this
    val speed = app.booper.data.Prefs.s.collectAsState().value.bgSpeed.coerceIn(0.25f, 2f)
    val light = app.booper.data.Prefs.s.collectAsState().value.bgLight.coerceIn(0.2f, 1f)
    val look = app.booper.data.Prefs.s.collectAsState().value
    if (kind == 2 || kind == 7) return blackHole(speed, light, look.holeTint, look.holeSize.coerceIn(0.4f, 1.2f))
    // fifteen pictures a second, seven while the phone is warm or saving, none while the app is away or nobody touches the screen
    val dur = (if (kind == 12) 72000 else if (kind == 5 || kind >= 9) 18000 else 12000) * SLOW / (speed * 1.3f)
    val ph = remember { mutableFloatStateOf(0f) }
    val life = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(kind, speed, life) {
        life.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            var last = System.nanoTime()
            while (true) {
                if (app.booper.engine.Heat.idle) { app.booper.engine.Heat.rest(); last = System.nanoTime() }
                kotlinx.coroutines.delay(if (tooWarm(ctx)) 1000L else if (sparing(ctx)) 250L else 125L)
                val now = System.nanoTime()
                if (!tooWarm(ctx) && !app.booper.engine.Heat.idle) ph.floatValue = (ph.floatValue + (now - last) / 1_000_000f / dur) % 1f
                last = now
            }
        }
    }
    val seeds = androidx.compose.runtime.remember { List(34) { i -> floatArrayOf(((i * 37) % 100) / 100f, ((i * 53) % 100) / 100f, 0.5f + ((i * 29) % 50) / 100f, ((i * 71) % 100) / 100f) } }
    return this.drawBehind {
        val phase = ph.floatValue
        if (kind == 9) { shootingStars(phase); return@drawBehind }
        if (kind == 12) { supernova(phase); return@drawBehind }
        if (kind == 10) { aurora(phase); return@drawBehind }
        if (kind == 11) { fireflies(phase); return@drawBehind }
        if (kind == 5) { stars(phase); return@drawBehind }
        if (kind == 8) {
            // a tree leaning in from the right, in bloom
            val w = size.width; val h = size.height
            val wood = Color(0xFF5A3A34).copy(alpha = 0.75f)
            fun branch(x0: Float, y0: Float, x1: Float, y1: Float, thick: Float) = drawLine(wood, Offset(w * x0, h * y0), Offset(w * x1, h * y1), strokeWidth = thick * density, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            branch(0.96f, 1.0f, 0.90f, 0.62f, 16f); branch(0.90f, 0.62f, 0.93f, 0.34f, 11f); branch(0.90f, 0.62f, 0.66f, 0.46f, 8f)
            branch(0.92f, 0.44f, 0.72f, 0.24f, 6f); branch(0.93f, 0.34f, 1.0f, 0.20f, 5f); branch(0.72f, 0.50f, 0.55f, 0.52f, 4f)
            listOf(0.66f to 0.46f, 0.72f to 0.24f, 0.93f to 0.33f, 0.55f to 0.52f, 1.0f to 0.20f, 0.80f to 0.36f, 0.84f to 0.55f).forEachIndexed { i, (bx, by) ->
                for (k in 0 until 14) {
                    val a = k * 2.4f + i; val r = (6f + (k * 7 % 23)) * density
                    drawCircle(Color(if (k % 3 == 0) 0xFFFFD1DC else 0xFFF59BB4).copy(alpha = 0.55f), (3.5f + k % 4) * density, Offset(w * bx + kotlin.math.cos(a) * r, h * by + kotlin.math.sin(a) * r * 0.7f))
                }
            }
        }
        seeds.forEach { sd ->
            val x0 = sd[0]; val y0 = sd[1]; val sz = sd[2]; val sp = sd[3]
            val p = (phase * (0.6f + sp) + y0) % 1f
            when (kind) {
                1, 8 -> {
                    val x = ((x0 + kotlin.math.sin((p * 6.28f) + sp * 6f) * 0.06f).mod(1f)) * size.width
                    val y = p * size.height
                    rotate(p * 360f * (0.5f + sp), Offset(x, y)) {
                        drawOval(Color(0xFFFFB7C5).copy(alpha = 0.55f), Offset(x, y), Size(14f * sz * density, 9f * sz * density))
                    }
                }
                4 -> {
                    val x = ((x0 + kotlin.math.sin((p * 6.28f) + sp * 6f) * 0.05f).mod(1f)) * size.width
                    val y = (1f - p) * size.height
                    val r = 7f * sz * density
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(x, y + r * 0.9f)
                        cubicTo(x - r * 2f, y - r * 0.4f, x - r * 0.9f, y - r * 1.6f, x, y - r * 0.5f)
                        cubicTo(x + r * 0.9f, y - r * 1.6f, x + r * 2f, y - r * 0.4f, x, y + r * 0.9f)
                        close()
                    }
                    drawPath(path, Color(if (sp > 0.5f) 0xFFFF6B8A else 0xFFFF9EB5).copy(alpha = 0.45f * (1f - kotlin.math.abs(p - 0.5f) * 1.2f)))
                }
                6 -> {
                    val x = ((x0 + kotlin.math.sin((p * 6.28f) + sp * 6f) * 0.04f).mod(1f)) * size.width
                    val y = (1f - p) * size.height
                    drawCircle(Color(0xFF7FD8FF).copy(alpha = 0.35f * (1f - p)), 6f * sz * density * (1f + p), Offset(x, y), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4f * density))
                }
                else -> drawCircle(Color.White.copy(alpha = 0.6f), 2.2f * sz * density,
                    Offset(((x0 + kotlin.math.sin(p * 6.28f) * 0.03f).mod(1f)) * size.width, p * size.height))
            }
        }
        }.graphicsLayer {}
}

/** Really hot: then the sky stands still. Warm or saving power only draws it less often. */
internal fun tooWarm(c: android.content.Context): Boolean = saver() || app.booper.engine.Warm.level(c) >= 2
/** Chosen in the settings: nothing moves for show, and the screen is drawn less often. */
internal fun saver() = app.booper.data.Extra.flag("saver")
internal fun sparing(c: android.content.Context): Boolean {
    val p = c.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
    return saver() || p.isPowerSaveMode || app.booper.engine.Warm.level(c) >= 1
}

private val bursting = listOf("❤️‍🔥", "❤️", "❤", "💖", "💗", "💓", "💕", "💞", "💘", "💙", "💚", "💛", "🧡", "💜", "🖤", "🤍", "😍", "🥰", "😘", "🔥", "🎉", "🥳", "😂", "🤣", "👏", "✨", "🎂", "🌹", "🎈", "🎊", "🎁", "💐", "🌸", "⭐", "🌟", "😭", "😱", "👻", "🎆", "🎇")
/** The emoji that fills the screen when [t] is made only of such ones. */
fun burstOf(t: String): String? {
    var left = t.filterNot { it.isWhitespace() }; if (left.isEmpty() || left.length > 24) return null
    val first = bursting.firstOrNull { left.startsWith(it) } ?: return null
    while (left.isNotEmpty()) left = left.removePrefix(bursting.firstOrNull { left.startsWith(it) } ?: return null)
    return first
}

/** Instagram-style burst: the reacted emoji fountains upward and fades. */
@androidx.compose.runtime.Composable
fun EmojiBurst(emoji: String, onDone: () -> Unit) {
    val prog = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    val balloon = emoji == "🎈"
    androidx.compose.runtime.LaunchedEffect(emoji) { prog.animateTo(1f, androidx.compose.animation.core.tween(if (balloon) 3600 else 1400, easing = androidx.compose.animation.core.FastOutSlowInEasing)); onDone() }
    val big = if (emoji == "🔥") 22 else 18
    if (balloon) androidx.compose.ui.window.Popup(alignment = androidx.compose.ui.Alignment.BottomCenter, properties = androidx.compose.ui.window.PopupProperties(flags = android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)) {
        // balloons fly slowly over the whole screen and sway on the way; what lies below can still be touched
        val high = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
        androidx.compose.foundation.layout.BoxWithConstraints(androidx.compose.ui.Modifier.fillMaxSize()) { val wide = maxWidth
            repeat(16) { i ->
                androidx.compose.material3.Text(emoji, fontSize = (38 + (i * 29) % 44).sp, modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomStart).graphicsLayer {
                    val late = (i * 7 % 16) / 40f; val p = ((prog.value - late) / 0.6f).coerceIn(0f, 1f)
                    translationX = ((i * 61) % 100) / 100f * (wide - 60.dp).toPx() + kotlin.math.sin(p * 9f + i) * 16.dp.toPx(); translationY = 90.dp.toPx() - p * (high + 260).dp.toPx(); rotationZ = kotlin.math.sin(p * 8f + i) * 9f })
            }
        }
    } else androidx.compose.ui.window.Popup(alignment = androidx.compose.ui.Alignment.BottomCenter) {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(320.dp, 520.dp)) {
            // a heart also beats twice, large, before it goes
            if (emoji.first() == '❤' || emoji in setOf("💖", "💗", "💓", "💕", "💞", "💘", "💙", "💚", "💛", "🧡", "💜", "🖤", "🤍", "😍", "🥰"))
                androidx.compose.material3.Text(emoji, fontSize = 92.sp, modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.Center).graphicsLayer {
                    val p = prog.value; val beat = kotlin.math.abs(kotlin.math.sin(p * 9.42f)); val g = (p * 5).coerceAtMost(1f) * (0.85f + 0.3f * beat)
                    scaleX = g; scaleY = g; alpha = ((1f - p) * 3).coerceIn(0f, 1f) })
            repeat(if (emoji == "🔥") 22 else 18) { i ->
                val dx = (((i * 53) % 100) - 50) / 50f
                val rise = 0.45f + ((i * 37) % 55) / 100f
                val p = (prog.value * (0.75f + (i % 5) * 0.06f)).coerceIn(0f, 1f)
                androidx.compose.material3.Text(emoji, fontSize = (big + (i % 4) * 6).sp, modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                    .graphicsLayer { translationX = dx * 150.dp.toPx() * p; translationY = -rise * 470.dp.toPx() * p; alpha = (1f - p).coerceIn(0f, 1f) * 1.2f; scaleX = 0.7f + 0.6f * (1f - p); scaleY = scaleX })
            }
        }
    }
}

/** How many times slower everything that only moves for show goes: few pictures a second, and each one a small step, so nothing jerks. */
internal const val SLOW = 8

/**
 * The milliseconds a small sign has been moving, for its drawing only: twelve steps a second, four while the phone is warm.
 * The screen's own rate, up to 120 a second, kept the whole phone at work for a sign of twenty points. After [until] it rests.
 */
@androidx.compose.runtime.Composable
internal fun ticking(until: Long = Long.MAX_VALUE): androidx.compose.runtime.State<Float> {
    val ms = remember { mutableFloatStateOf(0f) }; val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(until) {
        val from = System.nanoTime(); var step = 83L; var n = 0
        while (true) {
            // nobody touches the screen: the sign stands where it is and nothing is drawn until the next touch
            if (app.booper.engine.Heat.idle) { app.booper.engine.Heat.rest(); n = 0 }
            if (n++ % 10 == 0) step = if (sparing(ctx)) 250L else 125L
            // all of them in the same moment: three marks on a screen are one drawing then, not three
            kotlinx.coroutines.delay(step - android.os.SystemClock.uptimeMillis() % step)
            // stands still while Booper is out of sight
            androidx.compose.runtime.withFrameNanos { }
            val now = (System.nanoTime() - from) / 1_000_000
            if (now >= until) { ms.floatValue = 0f; break }
            // starts over now and then: a large number would lose the small steps
            // eight times slower than it was drawn before: each of the few pictures a second moves it only a little, so it glides
            ms.floatValue = (now / SLOW % 5_460_000L).toFloat()
        }
    }
    return ms
}

/** Three bouncing dots, like the official apps' typing bubble. */
@androidx.compose.runtime.Composable
fun TypingDots(color: Color = Color.White, dot: Dp = 7.dp) {
    val ms = ticking()
    androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(dot * 0.6f), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            // slow as it is now, a hop would look stuck: the light passes from dot to dot instead
            Box(Modifier.graphicsLayer { val y = (kotlin.math.cos((ms.value / 150f - i * 0.7f).toDouble()).toFloat() + 1f) / 2f; alpha = 0.3f + 0.7f * y; scaleX = 0.85f + 0.15f * y; scaleY = scaleX }.size(dot).clip(CircleShape).background(color))
        }
    }
}

/** Phone number (+digits) of a direct WhatsApp/Telegram chat that isn't saved in the phone's contacts yet; null otherwise. */
fun unsavedPhone(c: Chat?): String? = chatPhone(c)?.takeIf { app.booper.engine.Contacts.name(it) == app.booper.engine.Contacts.fmt(it) }

/** The phone number of a one-to-one chat, or null when it has none. */
fun chatPhone(c: Chat?): String? {
    if (c == null || c.group) return null
    val d = (if (c.id.endsWith("@s.whatsapp.net")) c.id.substringBefore('@') else c.title.removePrefix("+")).filter { it.isDigit() }
    if (d.length < 8 || d.length > 12 || app.booper.engine.Contacts.isLid(d)) return null
    return "+$d"
}

/** Opens the system contact editor with the number filled in (no extra permission needed). */
fun addToContacts(ctx: android.content.Context, c: Chat) {
    val p = chatPhone(c) ?: return
    val i = android.content.Intent(android.content.Intent.ACTION_INSERT_OR_EDIT).setType(android.provider.ContactsContract.Contacts.CONTENT_ITEM_TYPE)
        .putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, p)
    c.title.takeIf { it.isNotBlank() && !it.removePrefix("+").all { ch -> ch.isDigit() || ch == ' ' } }?.let { i.putExtra(android.provider.ContactsContract.Intents.Insert.NAME, it) }
    runCatching { ctx.startActivity(i) }
}

/** Against someone looking over the shoulder: only a band around the finger can be read. */
@androidx.compose.runtime.Composable
fun androidx.compose.ui.Modifier.shoulderFilter(): androidx.compose.ui.Modifier {
    if (!app.booper.data.Extra.flag("shoulder")) return this
    val at = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(-1f) }
    return this.pointerInput(Unit) {
        awaitPointerEventScope { while (true) { awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull()?.let { at.value = it.position.y } } }
    }.drawWithContent {
        drawContent()
        val c = if (at.value < 0) size.height * 0.82f else at.value
        val half = 70f * density
        val dim = Color.Black.copy(alpha = 0.93f)
        drawRect(dim, size = Size(size.width, (c - half).coerceAtLeast(0f)))
        drawRect(dim, topLeft = Offset(0f, c + half), size = Size(size.width, (size.height - c - half).coerceAtLeast(0f)))
    }
}
