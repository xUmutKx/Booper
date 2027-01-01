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

private fun DrawScope.ring(color: Color, wide: Float, from: Float, sweep: Float) =
    drawArc(color, from, sweep, false, Offset(wide / 2, wide / 2), Size(size.width - wide, size.height - wide), style = Stroke(wide, cap = StrokeCap.Round))

/**
 * Something is under way: the phone's ordinary spinning ring, as smooth as the screen, also while power is being saved.
 * Drawn fewer times a second it looked stuck.
 */
@Composable
internal fun WaitRing(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, strokeWidth: Dp = 4.dp, trackColor: Color = Color.Transparent) =
    androidx.compose.material3.CircularProgressIndicator(modifier, color, strokeWidth, trackColor)

/** How far it is: drawn anew only when that changes. */
@Composable
internal fun WaitRing(progress: () -> Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, strokeWidth: Dp = 4.dp, trackColor: Color = Color.Transparent) =
    Canvas(modifier.size(40.dp)) {
        val wide = strokeWidth.toPx()
        ring(trackColor, wide, 0f, 360f)
        ring(color, wide, -90f, 360f * progress().coerceIn(0f, 1f))
    }
