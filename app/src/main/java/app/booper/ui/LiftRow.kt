package app.booper.ui

import androidx.compose.animation.scaleIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    row()
    // the menu of the inbox: the row floats over black, what can be done with it under it
    if (up) Floating(close) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color.Black).border(1.dp, Color(0xFF222222), RoundedCornerShape(30.dp))) { row() }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth(0.7f).clip(RoundedCornerShape(30.dp)).background(Color.Black).border(1.dp, Color(0xFF222222), RoundedCornerShape(30.dp)).padding(vertical = 10.dp)) { actions() }
    }
}

/** What a long press lifts out of a screen: in the middle, on black. */
@Composable
internal fun Floating(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val hap = LocalHapticFeedback.current
    androidx.compose.runtime.LaunchedEffect(Unit) { if (app.booper.data.Prefs.v.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress) }
    var shown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.88f)).clickable(interactionSource = null, indication = null) { close() }.padding(14.dp), contentAlignment = Alignment.Center) {
            AnimatedVisibility(shown, enter = scaleIn(initialScale = 0.92f) + fadeIn()) {
                Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, content = content)
            }
        }
    }
}

@Composable
internal fun LiftAction(icon: ImageVector, name: String, color: Color = Color.White, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), color = color, fontSize = 16.sp, maxLines = 1); Icon(icon, null, Modifier.size(21.dp), tint = color)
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
