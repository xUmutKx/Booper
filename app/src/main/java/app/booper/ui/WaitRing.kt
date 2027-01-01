package app.booper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import app.booper.engine.Heat
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.LaunchedEffect

private fun DrawScope.ring(color: Color, wide: Float, from: Float, sweep: Float) =
    drawArc(color, from, sweep, false, Offset(wide / 2, wide / 2), Size(size.width - wide, size.height - wide), style = Stroke(wide, cap = StrokeCap.Round))

/**
 * Something is under way. Thirty pictures a second, also while power is being saved: fewer looked stuck, and with every frame of the
 * screen, up to 120 a second, a ring that stays for minutes heated the phone. Half as many while nobody touches the screen.
 */
@Composable
internal fun WaitRing(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, strokeWidth: Dp = 4.dp, trackColor: Color = Color.Transparent) {
    val at = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var from = 0L
        while (true) {
            withFrameNanos { t -> if (from == 0L) from = t; at.floatValue = ((t - from) / 1_000_000 % 2800L) / 2800f }
            val step = if (Heat.idle) 66L else 33L
            // in the same moment as every other moving mark
            delay(step - android.os.SystemClock.uptimeMillis() % step)
        }
    }
    Canvas(modifier.size(40.dp)) {
        val wide = strokeWidth.toPx(); val p = at.floatValue
        ring(if (trackColor.alpha > 0f) trackColor else color.copy(alpha = color.alpha * 0.16f), wide, 0f, 360f)
        val breath = (kotlin.math.sin(p * 4 * Math.PI).toFloat() + 1f) / 2f
        val sweep = 70f + 200f * breath
        ring(color.copy(alpha = color.alpha * (0.55f + 0.45f * breath)), wide, p * 720f - 90f - sweep / 2, sweep)
    }
}

/** How far it is: drawn anew only when that changes. */
@Composable
internal fun WaitRing(progress: () -> Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, strokeWidth: Dp = 4.dp, trackColor: Color = Color.Transparent) =
    Canvas(modifier.size(40.dp)) {
        val wide = strokeWidth.toPx()
        ring(trackColor, wide, 0f, 360f)
        ring(color, wide, -90f, 360f * progress().coerceIn(0f, 1f))
    }
