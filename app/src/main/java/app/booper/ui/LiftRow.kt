package app.booper.ui

import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.core.animate
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A row that comes up out of its list when held: a little larger, on a card of its own, with what can be done to it
 * right there. The other rows step back; [close] puts it down again.
 */
@Composable
internal fun LiftRow(up: Boolean, others: Boolean, close: () -> Unit, actions: @Composable () -> Unit, row: @Composable () -> Unit) {
    val scale by animateFloatAsState(if (up) 1.03f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "lift")
    val dim by animateFloatAsState(if (others) 0.35f else 1f, label = "dim")
    val shape = RoundedCornerShape(20.dp)
    val hap = LocalHapticFeedback.current
    androidx.compose.runtime.LaunchedEffect(up) { if (up && app.booper.data.Prefs.v.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress) }
    if (up) BackHandler(onBack = close)
    Column(Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale; alpha = dim }
        .padding(vertical = if (up) 6.dp else 0.dp)
        .then(if (up) Modifier.shadow(14.dp, shape).clip(shape).background(Color(0xFF151515)).border(1.dp, Color(0xFF2C2C2C), shape) else Modifier)) {
        row()
        AnimatedVisibility(up, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) { actions() }
        }
    }
}

@Composable
internal fun LiftAction(icon: ImageVector, name: String, color: Color = Color.White, onClick: () -> Unit) =
    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(20.dp), tint = color); Text(name, color = color, fontSize = 11.5.sp, maxLines = 1)
    }

/** A row that is put away, or brought back, by swiping it to either side. */
@Composable
internal fun SwipeAway(key: Any, icon: ImageVector, can: Boolean, act: () -> Unit, row: @Composable () -> Unit) {
    var dx by remember(key) { mutableFloatStateOf(0f) }
    val far = with(LocalDensity.current) { 96.dp.toPx() }
    val scope = rememberCoroutineScope()
    val now by rememberUpdatedState(act)
    val hap = LocalHapticFeedback.current
    Box(Modifier.pointerInput(key, can) {
        if (!can) return@pointerInput
        fun back() { scope.launch { animate(dx, 0f) { v, _ -> dx = v } } }
        sideways(onEnd = { if (abs(dx) >= far) now(); back() }, onCancel = { back() }) { _, d ->
            val was = abs(dx) >= far
            dx = (dx + d).coerceIn(-far * 1.5f, far * 1.5f)
            if (!was && abs(dx) >= far && app.booper.data.Prefs.v.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }) {
        if (dx != 0f) Icon(icon, null, Modifier.align(if (dx > 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 26.dp).size(24.dp), tint = if (abs(dx) >= far) Color.White else Color(0xFF777777))
        Box(Modifier.graphicsLayer { translationX = dx }) { row() }
    }
}
