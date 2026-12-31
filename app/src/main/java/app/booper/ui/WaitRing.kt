package app.booper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.booper.engine.Heat
import kotlinx.coroutines.delay

private fun DrawScope.ring(color: Color, wide: Float, from: Float, sweep: Float) =
    drawArc(color, from, sweep, false, Offset(wide / 2, wide / 2), Size(size.width - wide, size.height - wide), style = Stroke(wide, cap = StrokeCap.Round))

/**
 * Something is under way. The library's ring moves with every frame the screen can show, up to 120 a second, and has the whole window
 * drawn as often: next to a command that runs for minutes that was most of Booper's load. This one moves thirty times a second for the
 * first moments, twelve after that, and less to save power or when nobody touches the screen.
 */
@Composable
internal fun WaitRing(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, strokeWidth: Dp = 4.dp, trackColor: Color = Color.Transparent) {
    val at = remember { mutableFloatStateOf(0f) }; val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        var from = 0L; var past = 0L
        while (true) {
            // after its first moments it stands still while nobody touches the screen
            if (past >= 3000 && Heat.idle) { Heat.rest() }
            withFrameNanos { t -> if (from == 0L) from = t; past = (t - from) / 1_000_000; at.floatValue = past % (1400L * SLOW) / (1400f * SLOW) }
            val step = if (sparing(ctx)) 250L else if (past < 3000) 66L else 125L
            // in the same moment as every other moving mark
            delay(step - android.os.SystemClock.uptimeMillis() % step)
        }
    }
    // slowly round, and the arc grows and shrinks while it goes: at a few pictures a second that reads as calm, not as stuck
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
