package app.booper.ui

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/** The space backgrounds. [ph] runs 0..1 and a scene meets itself again at the end. */

private const val TURN = (PI * 2).toFloat()
/** The same number for the same [i] on every frame. */
private fun rnd(i: Int): Float { val x = sin(i * 127.1 + 311.7) * 43758.5453; return (x - floor(x)).toFloat() }
private fun ink(rgb: Long, a: Float) = Color(0xFF000000 or rgb).copy(alpha = a.coerceIn(0f, 1f))

/** Small stars that breathe, and a few that flash into a cross. */
internal fun DrawScope.stars(ph: Float) {
    for (i in 0 until 90) {
        val tw = 0.5f + 0.5f * sin(ph * TURN * (2 + i % 3) + i * 2.4f)
        drawCircle(ink(0xFFFFFF, (0.15f + 0.5f * rnd(i + 3)) * (0.35f + 0.65f * tw)), (0.5f + rnd(i + 7) * 0.8f) * density, Offset(rnd(i) * size.width, rnd(i + 999) * size.height))
    }
    for (i in 0 until 9) {
        val x = rnd(i + 501) * size.width; val y = rnd(i + 777) * size.height
        val tw = (0.5f + 0.5f * sin(ph * TURN * (1 + i % 3) + i * 1.9f)).pow(3); val l = (3 + 6 * tw) * density
        // a sharp four-pointed star, turned to stand on the slant
        val w = l * 0.2f; val d = 0.7071f
        val star = Path().apply {
            for (k in 0 until 8) {
                val r = if (k % 2 == 0) l * 0.85f else w
                val c = if (k % 2 == 0) floatArrayOf(d, -d, -d, d)[k / 2] else floatArrayOf(0f, -1f, 0f, 1f)[k / 2]
                val sn = if (k % 2 == 0) floatArrayOf(d, d, -d, -d)[k / 2] else floatArrayOf(1f, 0f, -1f, 0f)[k / 2]
                if (k == 0) moveTo(x + c * r, y + sn * r) else lineTo(x + c * r, y + sn * r)
            }
            close()
        }
        drawPath(star, ink(0xFFF4E0, 0.15f + 0.7f * tw))
    }
}

/** Light streaming out of a star that keeps bursting, inside a slowly breathing cloud. */
internal fun DrawScope.supernova(ph: Float) {
    stars(ph * 5 % 1f)
    val far = size.maxDimension * 0.6f; val m = size.minDimension
    fun glow(at: Offset, r: Float, rgb: Long, a: Float) = drawCircle(Brush.radialGradient(listOf(ink(rgb, a), ink(rgb, a * 0.35f), Color.Transparent), at, r), r, at, blendMode = BlendMode.Plus)
    val hues = longArrayOf(0x7C3AED, 0xDB2777, 0x2563EB)
    for (i in 0 until 3) {
        val a = ph * TURN + i * TURN / 3
        glow(Offset(center.x + kotlin.math.cos(a) * m * 0.14f, center.y + sin(a) * m * 0.2f), m * (0.5f + 0.07f * sin(ph * TURN * 3 + i * 2)), hues[i], 0.13f)
    }
    for (i in 0 until 80) {
        // whole numbers of journeys, so that the end meets the start
        val p = (ph * (1 + i % 3) + rnd(i + 50)) % 1f
        val ang = rnd(i) * TURN; val r = p * far
        val sz = 0.5f + rnd(i + 9) * 0.5f
        val a = minOf(1f, p * 8) * (1f - p)
        val warm = rnd(i + 30) > 0.8f
        val dx = kotlin.math.cos(ang); val dy = sin(ang)
        val at = Offset(center.x + dx * r, center.y + dy * r)
        val tail = Offset(center.x + dx * r * 0.9f, center.y + dy * r * 0.9f)
        drawLine(Brush.linearGradient(listOf(Color.Transparent, ink(if (warm) 0xFFC27A else 0xBFD4FF, a * 0.55f)), start = tail, end = at), tail, at, 1.2f * sz * density, StrokeCap.Round)
        drawCircle(ink(if (warm) 0xFFC27A else 0xFFFFFF, a * 0.9f), 1.5f * sz * density + p * 1.6f * density, at)
    }
    val beat = 0.9f + 0.1f * sin(ph * TURN * 9)
    glow(center, m * 0.2f * beat, 0xBFDBFE, 0.35f)
    glow(center, m * 0.055f * beat, 0xFFFFFF, 0.8f)
}

/** Stars with one now and then falling across. */
internal fun DrawScope.shootingStars(ph: Float) {
    stars(ph)
    for (i in 0 until 4) {
        val t = (ph * 2 + i * 0.27f + rnd(i + 90) * 0.1f) % 1f
        if (t > 0.3f) continue
        val s = t / 0.3f; val m = size.minDimension
        val from = Offset(size.width * (0.35f + 0.6f * rnd(i + 40)), size.height * (0.05f + 0.5f * rnd(i + 60)))
        val head = Offset(from.x - m * 0.55f * s, from.y + m * 0.3f * s)
        val tail = Offset(head.x + m * 0.16f, head.y - m * 0.087f)
        val a = sin(s * PI.toFloat())
        drawLine(Brush.linearGradient(listOf(ink(0xFFFFFF, a * 0.85f), ink(0x93C5FD, 0f)), start = head, end = tail), head, tail, 1.4f * density, StrokeCap.Round)
        drawCircle(ink(0xFFFFFF, a), 1.3f * density, head)
    }
}

/** Curtains of green and violet light that sway slowly. */
internal fun DrawScope.aurora(ph: Float) {
    stars(ph)
    val w = size.width; val h = size.height; val hues = longArrayOf(0x2EE6A6, 0x35C3E8, 0x8B6CF0)
    for (k in 0 until 3) {
        val top = h * (0.12f + 0.09f * k); val deep = h * (0.30f + 0.05f * k); val n = 48
        for (i in 0 until n) {
            val f = i / (n - 1f)
            val y = top + h * 0.05f * sin(f * 5.2f + ph * TURN + k * 1.7f) + h * 0.025f * sin(f * 11f - ph * TURN * 2 + k)
            val a = 0.17f * (0.45f + 0.55f * sin(f * 7f + ph * TURN * (1 + k % 2) + k * 2.1f).let { it * it })
            drawRect(Brush.verticalGradient(0f to ink(hues[k], 0f), 0.25f to ink(hues[k], a), 1f to ink(hues[k], 0f), startY = y, endY = y + deep), Offset(f * w - w / n / 2, y), Size(w / n + 1f, deep), blendMode = BlendMode.Plus)
        }
    }
}

/** Warm points that wander and glow up now and then. */
internal fun DrawScope.fireflies(ph: Float) {
    for (i in 0 until 26) {
        val p = ph * TURN
        val at = Offset((rnd(i) + 0.06f * sin(p * (1 + i % 2) + i)) * size.width, (0.15f + 0.8f * rnd(i + 50) + 0.04f * sin(p * (1 + i % 3) + i * 2f)) * size.height)
        val a = (0.5f + 0.5f * sin(p * (2 + i % 3) + i * 1.3f)).pow(2); val r = (9f + 9f * rnd(i + 9)) * density
        drawCircle(Brush.radialGradient(listOf(ink(0xFFE27A, 0.55f * a), ink(0xB8D65A, 0.14f * a), Color.Transparent), at, r), r, at, blendMode = BlendMode.Plus)
        drawCircle(ink(0xFFF6CF, 0.25f + 0.7f * a), 1.3f * density, at)
    }
}

private const val WIDE = 440
private const val TALL = 800
/** One hole for all screens that show it: working out the bent light takes about a second. */
private object Hole {
    private var kept = java.lang.ref.SoftReference<HoleRender>(null)
    private var keptSize = 0f
    @Synchronized fun draw(sec: Double, size: Float, into: android.graphics.Bitmap) {
        val r = kept.get()?.takeIf { keptSize == size } ?: HoleRender(WIDE, TALL, WIDE * 0.64f, WIDE * 1.02f, WIDE * 0.23f * size, -22f).also { kept = java.lang.ref.SoftReference(it); keptSize = size }
        r.frame(sec); into.copyPixelsFromBuffer(java.nio.IntBuffer.wrap(r.out))
    }
}

/** A tilted black hole with its disk turning, stars behind it and now and then a ship passing. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun Modifier.blackHole(speed: Float = 1f, light: Float = 1f, tint: Long = 0, big: Float = 1f): Modifier {
    // with the keyboard up it stays where it is; put away, it sits lower
    val typing = androidx.compose.foundation.layout.WindowInsets.isImeVisible
    // in steps, so that sliding does not work the light out anew at every hair
    val grown = (big * 20).toInt() / 20f
    // whatever the disk's own colours are, the chosen one takes their brightness
    val paint = remember(tint) { if (tint == 0L) null else {
        val r = (tint shr 16 and 255) / 255f; val g = (tint shr 8 and 255) / 255f; val b = (tint and 255) / 255f
        ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(r * 0.40f, r * 0.74f, r * 0.16f, 0f, 0f, g * 0.40f, g * 0.74f, g * 0.16f, 0f, 0f, b * 0.40f, b * 0.74f, b * 0.16f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
    } }
    val sec = remember { mutableFloatStateOf(0f) }
    var shown by remember { mutableStateOf<ImageBitmap?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // a ship is a rare sight: at most one in a day
    var shipAt by remember { mutableFloatStateOf(-1000f) }
    LaunchedEffect(Unit) {
        val kept = ctx.getSharedPreferences("booper", 0)
        val today = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        if (kept.getString("shipDay", "") == today) return@LaunchedEffect
        kotlinx.coroutines.delay((20_000L..150_000L).random())
        if (kept.getString("shipDay", "") != today) { kept.edit().putString("shipDay", today).apply(); shipAt = sec.floatValue }
    }
    LaunchedEffect(speed, grown) {
        kotlinx.coroutines.delay(150)
        // one is drawn into while the other is on the screen
        val two = List(2) { android.graphics.Bitmap.createBitmap(WIDE, TALL, android.graphics.Bitmap.Config.ARGB_8888) }
        // it goes on from where it was when the speed is changed
        val from = sec.floatValue; val start = withFrameNanos { it }; var last = 0L; var n = 0
        while (true) {
            // about twenty a second is enough for something this slow
            val now = withFrameNanos { it }
            if (now - last < 45_000_000) continue
            last = now; val t = from + (now - start) / 1e9 * (0.625 * speed)
            val b = two[n++ % 2]
            withContext(Dispatchers.Default) { Hole.draw(t, grown, b) }
            shown = b.asImageBitmap(); sec.floatValue = t.toFloat()
        }
    }
    // where it stands: it glides there when the keyboard comes or goes, never jumps
    var room by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val drop = app.booper.data.Extra.number("hole_drop", 0.1f)
    val aim = room.width.toFloat().let { w -> (room.height * 0.5f - w * 1.02f).coerceIn(-w * 0.6f, 0f) + if (typing) 0f else room.height * drop }
    val high0 = remember { androidx.compose.animation.core.Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(aim, room) {
        if (room.height == 0) return@LaunchedEffect
        if (!placed) { high0.snapTo(aim); placed = true }
        else high0.animateTo(aim, androidx.compose.animation.core.tween(1600, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    return onSizeChanged { room = it }.drawBehind {
        val t = sec.floatValue
        stars(t / 14f % 1f)
        val w = size.width; val high = w * TALL / WIDE
        // on a low screen, as in a preview, the middle of it is what is seen
        val top = high0.value
        shown?.let { drawImage(it, dstOffset = IntOffset(0, top.toInt()), dstSize = IntSize(w.toInt(), high.toInt()), filterQuality = FilterQuality.Medium, alpha = light, colorFilter = paint) } ?: return@drawBehind
        // a small world far off, lit from the side of the disk
        val p = Offset(w * 0.16f, top + w * 0.6f); val pr = w * 0.014f
        drawCircle(Color(0xFF0E0B0A), pr, p)
        drawArc(ink(0xFFD6AA, 0.75f), -35f, 130f, false, Offset(p.x - pr, p.y - pr), Size(pr * 2, pr * 2), style = Stroke(density, cap = StrokeCap.Round))
        val s = (t - shipAt) / 15f
        if (s >= 0f && s < 1f) ship(s, w, top)
    }
}

/** A ship on its way past the hole: near and large at first, small when it leaves. */
private fun DrawScope.ship(s: Float, w: Float, top: Float) {
    fun at(k: Float) = Offset(w * (-0.08f + 0.95f * k), top + w * (1.66f - 1.1f * k + 0.22f * sin(k * PI.toFloat())))
    val here = at(s); val next = at(s + 0.01f)
    val turn = kotlin.math.atan2(next.y - here.y, next.x - here.x) * 360f / TURN
    val u = density * (2.1f - 1.5f * s); val a = minOf(1f, s * 12, (1 - s) * 6)
    // the light it leaves behind
    for (i in 0 until 14) drawLine(ink(0x9CCBFF, a * 0.32f * (1 - i / 14f)), at(s - i * 0.006f), at(s - (i + 1) * 0.006f), u * (1.1f - i * 0.06f), StrokeCap.Round)
    rotate(turn, here) {
        fun q(x: Float, y: Float) = Offset(here.x + x * u, here.y + y * u)
        val hull = Path().apply {
            moveTo(q(11f, 0f).x, q(11f, 0f).y)
            for ((x, y) in listOf(5f to -1.9f, -5f to -2.2f, -7f to -1.2f, -7f to 1.2f, -5f to 2.2f, 5f to 1.9f)) q(x, y).let { lineTo(it.x, it.y) }
            close()
        }
        val wings = Path().apply {
            for ((i, v) in listOf(1f to -1.5f, -5f to -6f, -8f to -6f, -6f to 0f, -8f to 6f, -5f to 6f, 1f to 1.5f).withIndex()) q(v.first, v.second).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
            close()
        }
        drawPath(wings, Color(0xFF4A4E57).copy(alpha = a)); drawPath(hull, Color(0xFFB9BEC8).copy(alpha = a))
        // the side towards the disk is lit
        drawLine(ink(0xFFE2BD, a), q(10f, -0.4f), q(-5f, -1.9f), u * 0.6f)
        drawCircle(ink(0xBFE3FF, a), u * 0.8f, q(5f, 0f))
        drawCircle(Brush.radialGradient(listOf(ink(0xE8F4FF, a), ink(0x5AA9FF, a * 0.5f), Color.Transparent), q(-8f, 0f), u * 5), u * 5, q(-8f, 0f), blendMode = BlendMode.Plus)
    }
}
