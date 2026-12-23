package app.booper.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs

/**
 * A sideways swipe that has to be meant: the finger goes well to the side and clearly flatter than steep before
 * anything moves, so scrolling up or down never swipes a row, a message or a picture by accident.
 */
internal suspend fun PointerInputScope.sideways(
    can: (Float) -> Boolean = { true },
    onStart: () -> Unit = {},
    onEnd: () -> Unit = {},
    onCancel: () -> Unit = {},
    onDrag: (PointerInputChange, Float) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val slop = viewConfiguration.touchSlop
    var x = 0f; var y = 0f
    while (true) {
        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
        if (!c.pressed || c.isConsumed) return@awaitEachGesture
        x += c.positionChange().x; y += c.positionChange().y
        if (abs(y) > slop * 1.2f) return@awaitEachGesture
        if (abs(x) > slop * 2.5f && abs(x) > abs(y) * 2.5f) { if (!can(x)) return@awaitEachGesture; c.consume(); onStart(); onDrag(c, x); break }
    }
    if (horizontalDrag(down.id) { c -> val d = c.positionChange().x; c.consume(); onDrag(c, d) }) onEnd() else onCancel()
}
