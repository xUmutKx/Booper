package app.booper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.booper.data.Settings
import app.booper.engine.Heat
import kotlin.math.cos

private fun white(a: Float) = Color.White.copy(alpha = a)

/** How pinned messages and their bar may look; kept as "pin_look". */
internal fun pinLooks() = listOf("" to L("Normal"), "black" to L("AMOLED black"), "rainbow" to L("Rainbow edge"), "shine" to L("Shine"), "breath" to L("Breathing edge"))
internal fun pinSettings(look: String, s: Settings) = when (look) { "" -> s; "black" -> s.copy(bubbleLook = 0, bubbleMotion = 0, bubbleBorder = true)
    else -> s.copy(bubbleMotion = when (look) { "rainbow" -> 2; "shine" -> 1; else -> 3 }) }

/**
 * 0 to 1 over and over, in [ms]: fifteen steps a second, and all bubbles take theirs in the same moment. Each with the screen's own
 * rate had the whole conversation drawn up to 120 times a second for as long as it was open. From [rest] on it stands still until
 * the next round, and what does not change is not drawn.
 */
@Composable
internal fun turning(ms: Int, rest: Float = 1f): State<Float> {
    val at = remember { mutableFloatStateOf(0f) }; val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(ms) {
        while (true) {
            if (Heat.idle) { Heat.rest() }
            val step = if (tooWarm(ctx)) 1000L else if (sparing(ctx)) 250L else 125L
            kotlinx.coroutines.delay(step - android.os.SystemClock.uptimeMillis() % step)
            // stands still while Booper is out of sight
            withFrameNanos { }
            if (step < 1000L) at.floatValue = minOf((android.os.SystemClock.uptimeMillis() % (ms.toLong() * SLOW)) / (ms * SLOW).toFloat(), rest)
        }
    }
    return at
}

/** What a message bubble wears over its colour: [Settings.bubbleLook] stays still, [Settings.bubbleMotion] moves. */
@Composable
internal fun Modifier.bubbleFx(s: Settings, shape: Shape): Modifier {
    val look = s.bubbleLook; val motion = s.bubbleMotion
    if (look == 0 && motion == 0) return this
    val phase = if (motion == 0) null else turning(5200, if (motion == 1) 0.42f else 1f)
    return drawWithCache {
        val edge = shape.createOutline(size, layoutDirection, this)
        // half of a line along the edge is cut off with the rest of the bubble
        val line = Stroke(2.6.dp.toPx())
        val corner = Offset(size.width, size.height)
        // worked out once for this size, not with every step
        val fill = when (look) {
            1 -> Brush.linearGradient(listOf(white(0.24f), Color.Transparent, Color.Black.copy(alpha = 0.3f)), Offset.Zero, corner)
            2 -> Brush.verticalGradient(listOf(white(0.16f), Color.Transparent), endY = size.height * 0.55f)
            else -> null
        }
        val rim = when (look) {
            2 -> Brush.linearGradient(listOf(white(0.65f), white(0.08f), white(0.35f)), Offset.Zero, corner)
            3 -> Brush.linearGradient(listOf(Color(0xFF7DF9FF), Color(0xFFB388FF), Color(0xFFFF80AB)), Offset.Zero, corner)
            else -> null
        }
        onDrawWithContent {
            fill?.let { drawRect(it) }
            rim?.let { drawOutline(edge, it, style = line) }
            drawContent()
            val p = phase?.value ?: return@onDrawWithContent
            when (motion) {
                1 -> {
                    // a light passes over the bubble, then rests
                    val half = 70.dp.toPx(); val x = -half + p * 2.4f * (size.width + half * 2)
                    if (x < size.width + half) drawRect(Brush.linearGradient(listOf(Color.Transparent, white(0.2f), Color.Transparent), Offset(x - half, 0f), Offset(x + half, size.height)))
                }
                2 -> {
                    val wide = 260.dp.toPx()
                    drawOutline(edge, Brush.linearGradient(listOf(Color(0xFFFF5F6D), Color(0xFFFFC371), Color(0xFF47E891), Color(0xFF4FACFE), Color(0xFFB388FF), Color(0xFFFF5F6D)),
                        Offset(p * wide, 0f), Offset(p * wide + wide, wide * 0.35f), TileMode.Repeated), style = line)
                }
                3 -> drawOutline(edge, white(0.06f + 0.6f * (0.5f - 0.5f * cos(p * 6.2832f))), style = line)
            }
        }
    }.let {
        // the words and pictures stay as they were drawn while the light over them moves
        if (motion == 0) it else it.graphicsLayer { }
    }
}
