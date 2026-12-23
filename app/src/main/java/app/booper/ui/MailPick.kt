package app.booper.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Picking many rows of a list with the finger. Holding a row picks it, and dragging on from there picks every row
 * on the way; once something is picked, dragging along the pictures on the left does the same without holding
 * (and takes rows out again when it starts on a picked one). A plain tap is left to the row.
 */
@Composable
internal fun Modifier.dragSelect(state: LazyListState, keys: List<String>, picked: Set<String>, onPick: (Set<String>) -> Unit): Modifier {
    val all by rememberUpdatedState(keys)
    val now by rememberUpdatedState(picked)
    val set by rememberUpdatedState(onPick)
    val haptic = LocalHapticFeedback.current
    // the drag under way: where it started, what was picked then, whether it picks or takes out
    val drag = remember { object { var from = ""; var had = emptySet<String>(); var adds = true; var y = 0f } }
    var speed by remember { mutableFloatStateOf(0f) }
    fun keyAt(y: Float) = state.layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }?.key as? String
    fun reach() {
        val to = all.indexOf(keyAt(drag.y) ?: return); val from = all.indexOf(drag.from)
        if (to < 0 || from < 0) return
        val span = all.subList(minOf(from, to), maxOf(from, to) + 1).toSet()
        set(if (drag.adds) drag.had + span else drag.had - span)
    }
    // near the upper or lower edge the list moves on under the finger
    LaunchedEffect(speed) { while (speed != 0f) { state.scrollBy(speed); reach(); delay(16) } }
    return pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val side = now.isNotEmpty() && down.position.x < 74.dp.toPx()
            // along the pictures a drag starts it; elsewhere holding still does
            val ended = withTimeoutOrNull(if (side) 60_000L else viewConfiguration.longPressTimeoutMillis) {
                var moved = false
                while (!moved) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                    if (c == null || !c.pressed) return@withTimeoutOrNull false
                    moved = (c.position - down.position).getDistance() > viewConfiguration.touchSlop
                }
                true
            }
            // ended: null = held still, false = lifted, true = moved away
            if (if (side) ended != true else ended != null) return@awaitEachGesture
            val first = keyAt(down.position.y) ?: return@awaitEachGesture
            if (first !in all) return@awaitEachGesture
            drag.from = first; drag.had = now; drag.adds = !(side && first in now); drag.y = down.position.y
            if (!side) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            reach()
            val edge = 72.dp.toPx()
            try {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val c = e.changes.firstOrNull { it.id == down.id }
                    // taken away from the list and the row, so neither scrolls nor opens the mail
                    e.changes.forEach { it.consume() }
                    if (c == null || !c.pressed) break
                    drag.y = c.position.y
                    speed = if (drag.y > size.height - edge) 22f else if (drag.y < edge) -22f else 0f
                    reach()
                }
            } finally { speed = 0f }
        }
    }
}
