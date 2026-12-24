package app.booper.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/** The two space backgrounds. [ph] runs 0..1 and each scene meets itself again at the end. */

private const val TURN = (PI * 2).toFloat()
/** The same number for the same [i] on every frame. */
private fun rnd(i: Int): Float { val x = sin(i * 127.1 + 311.7) * 43758.5453; return (x - floor(x)).toFloat() }
private fun ink(rgb: Long, a: Float) = Color(0xFF000000 or rgb).copy(alpha = a.coerceIn(0f, 1f))

private fun DrawScope.arc(at: Offset, rx: Float, ry: Float, from: Float, sweep: Float, color: Color, width: Float) =
    drawArc(color, from * 360f / TURN, sweep * 360f / TURN, false, Offset(at.x - rx, at.y - ry), Size(rx * 2, ry * 2), style = Stroke(width, cap = StrokeCap.Round), blendMode = BlendMode.Plus)

private fun DrawScope.glow(at: Offset, r: Float, vararg stops: Pair<Float, Color>) {
    if (r > 1f) drawCircle(Brush.radialGradient(*stops, center = at, radius = r), r, at, blendMode = BlendMode.Plus)
}

private fun DrawScope.stars(ph: Float) {
    for (i in 0 until 110) drawCircle(ink(0xFFFFFF, (0.2f + 0.6f * rnd(i + 3) * (0.6f + 0.4f * sin(ph * TURN * 2 + i))) * 0.7f),
        (0.4f + rnd(i + 7) * 0.9f) * density, Offset(rnd(i) * size.width, rnd(i + 999) * size.height))
}

/** A black hole with its disk seen nearly edge on; the far side of the disk is bent over and under the shadow. */
internal fun DrawScope.blackHole(ph: Float) {
    stars(ph)
    val c = Offset(size.width / 2, size.height * 0.42f); val r0 = size.minDimension * 0.17f; val pi = PI.toFloat()
    glow(c, r0 * 3.6f, 0f to ink(0xFF8A2A, 0.20f), 0.45f to ink(0xC2410C, 0.09f), 1f to Color.Transparent)
    for (i in 0 until 26) {
        val f = i / 25f; val r = r0 * (1.07f + f * 0.68f)
        arc(c, r, r * (1 - 0.06f * f), pi, pi, ink(if (f < 0.18f) 0xFFF3DA else if (f < 0.5f) 0xFFC064 else 0xE0631C, (1 - f * 0.85f) * 0.30f + 0.02f), r0 * 0.055f)
    }
    for (i in 0 until 10) { val f = i / 9f; val r = r0 * (1.05f + f * 0.36f); arc(c, r, r, 0f, pi, ink(if (f < 0.3f) 0xFFE2B0 else 0xD9601A, (1 - f) * 0.22f + 0.02f), r0 * 0.045f) }
    drawCircle(Color.Black, r0, c)
    arc(c, r0 * 1.015f, r0 * 1.015f, 0f, TURN, ink(0xFFF1D6, 0.95f), 1.6f * density)
    arc(c, r0 * 1.03f, r0 * 1.03f, 0f, TURN, ink(0xFFB35C, 0.35f), 5f * density)
    fun flat(f: Float) = 0.09f + 0.10f * f
    // the near side of the disk passes in front of the shadow
    for (i in 0 until 34) {
        val f = i / 33f; val rx = r0 * (1.18f + f * 1.95f); val ry = rx * flat(f)
        val rgb = if (f < 0.14f) 0xFFF6E4L else if (f < 0.34f) 0xFFD592L else if (f < 0.62f) 0xFF9A3CL else if (f < 0.82f) 0xD9601AL else 0x7C2D12L
        val a = (1 - f) * 0.42f + 0.05f
        arc(c, rx, ry, 0f, pi, ink(rgb, a), r0 * 0.075f)
        // the side coming towards us is the brighter one
        arc(c, rx, ry, pi * 0.55f, pi * 0.55f, ink(rgb, a * 0.45f), r0 * 0.06f)
    }
    // matter going round, the inner part faster
    for (i in 0 until 220) {
        val f = rnd(i + 11).pow(1.6f); val rx = r0 * (1.18f + f * 1.95f); val ry = rx * flat(f)
        val laps = if (f < 0.25f) 3 else if (f < 0.6f) 2 else 1
        val a = rnd(i + 29) * TURN + ph * TURN * laps
        if (sin(a) <= 0 && abs(cos(a) * rx) < r0 * 1.02f) continue
        arc(c, rx, ry, a % TURN, 0.10f + 0.16f * (1 - f), ink(if (f < 0.3f) 0xFFFFFF else if (f < 0.65f) 0xFFD9A0 else 0xFF8A3C, 0.25f + 0.55f * (if (cos(a) < 0) 1f else 0.45f) * (1 - f * 0.6f)), (0.8f + rnd(i) * 1.4f) * density)
    }
}

/** A star that swells, bursts and leaves a glowing cloud of threads behind. */
internal fun DrawScope.supernova(ph: Float) {
    stars(ph)
    val c = Offset(size.width / 2, size.height * 0.42f); val m = size.minDimension
    val boom = 0.16f
    if (ph < boom) {
        val s = ph / boom; val beat = 0.85f + 0.15f * sin(s * s * 60)
        glow(c, m * (0.06f + 0.12f * s * s) * beat, 0f to Color.White, 0.25f to ink(0xBFDBFE, 0.9f * s + 0.1f), 1f to Color.Transparent)
        for (i in 0 until 4) {
            val a = i * PI.toFloat() / 2; val l = m * 0.3f * s * s
            drawLine(ink(0xDBEAFE, 0.6f * s), Offset(c.x - cos(a) * l, c.y - sin(a) * l), Offset(c.x + cos(a) * l, c.y + sin(a) * l), 1.4f * density, blendMode = BlendMode.Plus)
        }
        return
    }
    val t = (ph - boom) / (1 - boom); val out = 1 - (1 - t).pow(2.4f); val fade = if (t < 0.6f) 1f else 1 - (t - 0.6f) / 0.4f
    val r = m * (0.05f + 0.62f * out)
    val clouds = longArrayOf(0x22D3EE, 0xF97316, 0xDB2777, 0x7C3AED, 0xFBBF24)
    for (i in 0 until 46) {
        val a = rnd(i + 5) * TURN; val d = r * (0.3f + 0.7f * rnd(i + 61))
        glow(Offset(c.x + cos(a) * d, c.y + sin(a) * d), m * (0.04f + 0.09f * rnd(i + 8)) * (0.4f + out), 0f to ink(clouds[i % 5], 0.17f * fade), 1f to Color.Transparent)
    }
    val threads = longArrayOf(0xFDE68A, 0xFB923C, 0xF472B6, 0x67E8F9)
    val path = Path()
    for (i in 0 until 150) {
        val a = rnd(i + 71) * TURN; val r1 = r * (0.55f + 0.5f * rnd(i + 19)); val r2 = r1 * (0.55f + 0.3f * rnd(i + 23)); val b = a + (rnd(i + 41) - 0.5f) * 0.35f
        path.reset(); path.moveTo(c.x + cos(a) * r2, c.y + sin(a) * r2)
        path.quadraticBezierTo(c.x + cos(b) * (r1 + r2) / 2, c.y + sin(b) * (r1 + r2) / 2, c.x + cos(a) * r1, c.y + sin(a) * r1)
        drawPath(path, ink(threads[i % 4], (0.25f + 0.5f * rnd(i)) * fade), style = Stroke((0.6f + rnd(i + 2) * 1.3f) * density, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
    }
    val shock = m * (0.05f + 0.95f * out)
    drawCircle(ink(0x93C5FD, 0.55f * (1 - t)), shock, c, style = Stroke(2.5f * density), blendMode = BlendMode.Plus)
    drawCircle(ink(0x93C5FD, 0.14f * (1 - t)), shock, c, style = Stroke(14f * density), blendMode = BlendMode.Plus)
    val flash = 1 - t * 7
    if (flash > 0) glow(c, m * (0.2f + 0.9f * (1 - flash)), 0f to ink(0xFFFFFF, flash), 0.4f to ink(0xFED7AA, flash * 0.6f), 1f to Color.Transparent)
    glow(c, m * 0.07f, 0f to ink(0xFFFFFF, 0.9f * fade), 0.3f to ink(0xBAE6FD, 0.6f * fade), 1f to Color.Transparent)
}
