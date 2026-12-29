package app.booper.ui

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How far a picture or a video is zoomed and where it stands; the same feel wherever it is shown. */
internal class ZoomState(private val scope: CoroutineScope) {
    var zoom by mutableFloatStateOf(1f); private set
    var off by mutableStateOf(Offset.Zero); private set
    private var glide: Job? = null
    private companion object { const val NEAR = 1.08f }

    fun reset() { glide?.cancel(); zoom = 1f; off = Offset.Zero }
    fun hold() { glide?.cancel() }

    private fun within(o: Offset, z: Float, w: Int, h: Int): Offset { val x = w * (z - 1f).coerceAtLeast(0f) / 2f; val y = h * (z - 1f).coerceAtLeast(0f) / 2f; return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y)) }

    /** Two fingers or a drag while zoomed; past the ends it gives way, and more stiffly the further it goes. */
    fun move(by: Float, mid: Offset, pan: Offset, w: Int, h: Int) {
        val stiff = if ((zoom < 1f && by < 1f) || (zoom > 8f && by > 1f)) 1f + (by - 1f) * 0.35f else by
        val z = (zoom * stiff).coerceIn(0.5f, 11f)
        // the spot between the fingers stays between them
        off = if (z > 1f) within(mid - (mid - off) * (z / zoom) + pan, z, w, h) else off * 0.8f + pan
        zoom = z
    }

    /** Let go: what was pushed past an end springs back, and a picture that was moving runs on and slows down. */
    fun release(vx: Float, vy: Float, w: Int, h: Int) {
        glide?.cancel()
        if (zoom < 1f || zoom > 8f) { to(if (zoom < 1f) 1f else 8f, if (zoom < 1f) Offset.Zero else within(off * (8f / zoom), 8f, w, h), true); return }
        // so near the whole picture that nobody sees the difference: it is the whole picture, or the next double tap would only shrink it
        if (zoom < NEAR) { to(1f, Offset.Zero); return }
        if (kotlin.math.hypot(vx, vy) <= 100f) return
        glide = scope.launch {
            val run = exponentialDecay<Float>(frictionMultiplier = 0.7f)
            launch { AnimationState(off.x, vx).animateDecay(run) { val to = within(Offset(value, off.y), zoom, w, h); off = to; if (to.x != value) cancelAnimation() } }
            launch { AnimationState(off.y, vy).animateDecay(run) { val to = within(Offset(off.x, value), zoom, w, h); off = to; if (to.y != value) cancelAnimation() } }
        }
    }

    private fun to(z1: Float, o1: Offset, bounce: Boolean = false) {
        val z0 = zoom; val o0 = off
        glide?.cancel()
        glide = scope.launch { animate(0f, 1f, animationSpec = if (bounce) spring(dampingRatio = 0.75f, stiffness = 380f) else tween(240)) { t, _ -> zoom = z0 + (z1 - z0) * t; off = o0 + (o1 - o0) * t }; zoom = z1; off = o1 }
    }

    /** A double tap: to the spot that was tapped, or back to the whole picture. */
    fun flip(at: Offset, w: Int, h: Int) {
        if (zoom >= NEAR) to(1f, Offset.Zero) else { val spot = at - Offset(w / 2f, h / 2f); to(2.5f, within(spot - spot * 2.5f, 2.5f, w, h)) }
    }
}

@Composable
internal fun rememberZoom(): ZoomState { val s = rememberCoroutineScope(); return remember { ZoomState(s) } }

/** Pinch, and drag with momentum while zoomed. A lone finger on a whole picture is left to whatever is around it. */
internal fun Modifier.zoomGestures(z: ZoomState, key: Any?): Modifier = pointerInput(key) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        z.hold()
        val speed = VelocityTracker()
        // the slight shake of a tap is not a drag: taking it would cancel the double tap that zooms out
        var moved = false
        // from the second finger on it is a zoom until the last one is lifted, whatever pages or slides away around it
        var pinch = false
        var way = Offset.Zero
        do {
            // asked before anything around or on the picture, so that a swipe cannot begin in the middle of a zoom
            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val down = ev.changes.count { it.pressed }
            way += ev.calculatePan()
            if (down >= 2) pinch = true
            if (pinch || way.getDistance() > viewConfiguration.touchSlop) moved = true
            if (moved && (pinch || z.zoom > 1.01f)) {
                val mid = if (down >= 2) ev.calculateCentroid(useCurrent = false).takeIf { it != Offset.Unspecified }?.minus(Offset(size.width / 2f, size.height / 2f)) ?: Offset.Zero else Offset.Zero
                if (down >= 2 || z.zoom > 1.01f) z.move(if (down >= 2) ev.calculateZoom() else 1f, mid, ev.calculatePan(), size.width, size.height)
                ev.changes.forEach { if (pinch || it.positionChanged()) it.consume() }
            }
            if (down == 1) ev.changes.firstOrNull { it.pressed }?.let { speed.addPosition(it.uptimeMillis, it.position) } else if (down > 1) speed.resetTracking()
        } while (ev.changes.any { it.pressed })
        val v = speed.calculateVelocity()
        // a touch that stopped the way back to the whole picture must not leave it smaller than it is
        if (moved || z.zoom != 1f && z.zoom < 1.08f || z.zoom > 8f) z.release(v.x, v.y, size.width, size.height)
    }
}

internal fun Modifier.zoomed(z: ZoomState): Modifier = graphicsLayer { scaleX = z.zoom; scaleY = z.zoom; translationX = z.off.x; translationY = z.off.y }

/** Words that two fingers make larger or smaller; the lines are broken anew, so nothing runs off the side. */
@Composable
internal fun PinchText(m: Modifier = Modifier, words: @Composable () -> Unit) {
    var by by androidx.compose.runtime.saveable.rememberSaveable { mutableFloatStateOf(1f) }
    val d = LocalDensity.current
    Box(m.pointerInput(Unit) { awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false); var pinch = false
        do {
            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (ev.changes.count { it.pressed } >= 2) { pinch = true; by = (by * ev.calculateZoom()).coerceIn(0.6f, 4f) }
            if (pinch) ev.changes.forEach { it.consume() }
        } while (ev.changes.any { it.pressed })
    } }) { androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale * by), content = words) }
}

/** A picture that fills the screen and can be zoomed; [tap] is a single tap on it. */
@Composable
internal fun ZoomPicture(model: Any, z: ZoomState, name: String? = null, tap: () -> Unit = {}) {
    val on by rememberUpdatedState(tap)
    Box(Modifier.fillMaxSize().zoomGestures(z, model).pointerInput(model) { detectTapGestures(onTap = { on() }, onDoubleTap = { z.flip(it, size.width, size.height) }) }) {
        AsyncImage(model, name, Modifier.fillMaxSize().zoomed(z), contentScale = ContentScale.Fit)
    }
}

/** A picture pinched in a list: it lifts out of its place over everything and goes back when let go. */
internal object Lift {
    var model by mutableStateOf<Any?>(null)
    var box by mutableStateOf(Rect.Zero)
    var zoom by mutableFloatStateOf(1f)
    var move by mutableStateOf(Offset.Zero)
}

internal fun Modifier.pinchLift(model: Any, on: Boolean = true): Modifier = if (!on) this else composed {
    val scope = rememberCoroutineScope()
    var box by remember { mutableStateOf(Rect.Zero) }
    onGloballyPositioned { box = it.boundsInRoot() }.pointerInput(model) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var lifted = false
            var from = Offset.Zero
            do {
                val ev = awaitPointerEvent()
                if (ev.changes.count { it.pressed } >= 2) {
                    val mid = ev.calculateCentroid(useCurrent = true)
                    if (!lifted) { lifted = true; from = mid; Lift.box = box; Lift.zoom = 1f; Lift.move = Offset.Zero; Lift.model = model }
                    Lift.zoom = (Lift.zoom * ev.calculateZoom()).coerceIn(1f, 6f)
                    // the spot first pinched stays under the fingers
                    val pinched = from - Offset(box.width / 2f, box.height / 2f)
                    Lift.move = mid - from + pinched * (1f - Lift.zoom)
                }
                if (lifted) ev.changes.forEach { it.consume() }
            } while (ev.changes.any { it.pressed })
            if (lifted) scope.launch {
                val z0 = Lift.zoom; val m0 = Lift.move
                try { animate(1f, 0f, animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f)) { t, _ -> Lift.zoom = 1f + (z0 - 1f) * t; Lift.move = m0 * t } }
                finally { Lift.model = null }
            }
        }
    }
}

/** Drawn once, over the whole app. */
@Composable
internal fun LiftLayer() {
    val model = Lift.model ?: return
    var at by remember { mutableStateOf(Offset.Zero) }
    val d = LocalDensity.current
    Box(Modifier.fillMaxSize().onGloballyPositioned { at = it.positionInRoot() }, contentAlignment = Alignment.TopStart) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = ((Lift.zoom - 1f) * 0.8f).coerceIn(0f, 0.85f))))
        val b = Lift.box
        AsyncImage(model, null, Modifier.offset { IntOffset((b.left - at.x).toInt(), (b.top - at.y).toInt()) }.size(with(d) { b.width.toDp() }, with(d) { b.height.toDp() })
            .graphicsLayer { scaleX = Lift.zoom; scaleY = Lift.zoom; translationX = Lift.move.x; translationY = Lift.move.y }, contentScale = ContentScale.Fit)
    }
}
