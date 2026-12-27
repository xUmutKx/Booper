package app.booper.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/** The rows above a list make room while one reads downwards and come back as soon as one goes up a little. */
internal class TopTuck : NestedScrollConnection {
    var out by mutableStateOf(true)
    private var way = 0f
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // pulling at the very top, or at a list that is too short to move, counts as going up
        val d = consumed.y + available.y.coerceAtLeast(0f)
        if (d == 0f) return Offset.Zero
        if ((d > 0) != (way > 0)) way = 0f
        way += d
        if (way < -90f) out = false else if (way > 60f) out = true
        return Offset.Zero
    }
}
internal val LocalTuck = staticCompositionLocalOf { TopTuck() }

/** Something above the list that goes away with the others; [stay] keeps it, for instance while something is typed. */
@Composable
internal fun Tucked(stay: Boolean = false, content: @Composable () -> Unit) =
    AnimatedVisibility(stay || LocalTuck.current.out, enter = expandVertically(), exit = shrinkVertically()) { Column { content() } }
