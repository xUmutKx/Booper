package app.booper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VerticalSplit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.Engine

/** One column beside the list, with a back stack of its own. An empty one ends with the inbox and is not shown. */
class Lane(val stack: SnapshotStateList<Screen>) {
    var w by mutableFloatStateOf(1f)
    val open get() = stack.size > 1
}

/** What is being carried under the finger. */
class Held(val screen: Screen, val name: String, val face: @Composable () -> Unit)

/** The columns of a screen held sideways: the list and up to three others, each with any page of the app. */
object Panes {
    val lanes = mutableStateListOf(Lane(Nav.mainStack))
    /** Held sideways and wide enough. */
    var on by mutableStateOf(false)
    var columns by mutableStateOf(2)
    var list by mutableStateOf(Engine.appContext().getSharedPreferences("booper", 0).getBoolean("paneList", true)); private set
    var held by mutableStateOf<Held?>(null)
    var at by mutableStateOf(Offset.Zero)
    internal val bounds = HashMap<Lane, Rect>()

    val main get() = lanes.first { it.stack === Nav.mainStack }
    fun shown(): List<Lane> = lanes.filter { it.open }.takeLast(columns).ifEmpty { listOf(main) }
    val most get() = (columns - (if (list) 1 else 0)).coerceAtLeast(1)
    fun owns(s: List<Screen>) = lanes.any { it.stack === s }
    /** Where a tap in the list opens: the main column, or the last one when that is closed and there is no room for it. */
    fun target(): SnapshotStateList<Screen> = if (!main.open && lanes.count { it.open } >= most) shown().last().stack else Nav.mainStack

    fun showList(v: Boolean) {
        list = v; Engine.appContext().getSharedPreferences("booper", 0).edit().putBoolean("paneList", v).apply()
        if (v) while (lanes.count { it.open } > most) close(lanes.last { it.open })
    }
    fun close(l: Lane) {
        while (l.stack.size > 1) l.stack.removeAt(l.stack.lastIndex)
        if (l.stack !== Nav.mainStack) lanes.remove(l)
        if (Nav.host === l.stack) Nav.host = Nav.mainStack
    }
    fun swap(a: Lane, b: Lane) { val i = lanes.indexOf(a); val j = lanes.indexOf(b); if (i >= 0 && j >= 0) { lanes[i] = b; lanes[j] = a } }

    /** Where the finger is: a gap between two columns, or a column that would be replaced. */
    internal data class Spot(val i: Int, val over: Boolean)
    internal fun spot(): Spot? {
        if (held == null) return null
        val l = shown(); val x = at.x; val first = bounds[l.first()] ?: return null
        if (list && x < first.left) return null
        if (!l.first().open) return Spot(0, true)
        if (l.size < most) return Spot(l.count { (bounds[it]?.center?.x ?: 0f) < x }, false)
        return Spot(l.indexOfLast { (bounds[it]?.left ?: 0f) <= x }.coerceAtLeast(0), true)
    }
    internal fun drop() { val s = spot(); val h = held; held = null; if (s != null && h != null) put(h.screen, s.i, s.over) }

    private fun allowed(s: Screen, go: () -> Unit) {
        val k = (s as? Screen.Chat)?.key ?: return go()
        val m = Store.meta(k)
        if (m.hidden) Nav.openChat(k) else if (m.locked && Prefs.v.chatLock) Nav.auth(L("Locked chat")) { go() } else go()
    }
    private fun blank(s: Screen) = s is Screen.AiTalk && s.id.isEmpty() || s is Screen.ClaudeTalk && s.id.isEmpty()
    private fun put(s: Screen, i: Int, over: Boolean) = allowed(s) {
        val l = shown(); val near = l.getOrNull(i)
        // already on the screen: only its place changes
        val same = if (blank(s)) null else l.firstOrNull { it.open && it.stack.last() == s }
        val lane = same ?: if (over && near != null) near else if (!main.open) main else Lane(mutableStateListOf(Screen.Inbox))
        if (same == null) { while (lane.stack.size > 1) lane.stack.removeAt(lane.stack.lastIndex); lane.stack.add(s) }
        if (same != null && over && near != null && near !== same) swap(same, near)
        else if (!over && near !== lane) {
            lanes.remove(lane)
            lanes.add(near?.let { lanes.indexOf(it) }?.takeIf { it >= 0 } ?: lanes.size, lane)
        }
        Nav.host = lane.stack
    }
    /** Opens [s] in a column of its own, right of the one in use. */
    fun beside(s: Screen) {
        val l = shown(); val i = l.indexOfFirst { it.stack === Nav.host }.let { if (it < 0) 0 else it }
        if (!l.first().open) put(s, 0, true) else if (l.size < most) put(s, i + 1, false) else put(s, if (i + 1 < l.size) i + 1 else (i - 1).coerceAtLeast(0), true)
    }
}

/** Held sideways: this icon can be picked up and dropped between the columns. A short tap and a hold without moving do what they always do. */
@Composable
fun Modifier.paneSource(screen: Screen, name: String, tap: () -> Unit, long: () -> Unit, face: @Composable () -> Unit): Modifier {
    if (!Panes.on) return this
    val hap = LocalHapticFeedback.current
    val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val t by rememberUpdatedState(tap); val lg by rememberUpdatedState(long); val f by rememberUpdatedState(face); val n by rememberUpdatedState(name)
    return this.onGloballyPositioned { spot[0] = it }.pointerInput(screen) {
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false); d.consume()
            if (awaitLongPressOrCancellation(d.id) == null) {
                val up = currentEvent.changes.firstOrNull { it.id == d.id }
                if (up != null && !up.pressed && !up.isConsumed) { up.consume(); t() }
                return@awaitEachGesture
            }
            fun root(o: Offset) = spot[0]?.takeIf { it.isAttached }?.localToRoot(o) ?: o
            val h = Held(screen, n, f); var moved = false
            hap.performHapticFeedback(HapticFeedbackType.LongPress)
            Panes.at = root(d.position); Panes.held = h
            try {
                val done = drag(d.id) { c -> if ((c.position - d.position).getDistance() > viewConfiguration.touchSlop) moved = true; Panes.at = root(c.position); c.consume() }
                if (done && moved) Panes.drop() else { Panes.held = null; if (done) lg() }
            } finally { if (Panes.held === h) Panes.held = null }
        }
    }
}

/** Pictures, videos, maps and two chats at once cover everything. */
private fun covers(s: Screen) = s is Screen.MediaView || s is Screen.Face || s is Screen.Gallery || s is Screen.Video || s is Screen.PhotoStack || s is Screen.Place || s is Screen.Split

/** The columns, with bars between them that can be dragged; a tap on a bar offers to close or swap. */
@Composable
internal fun PaneRow(width: Dp) {
    val sp = remember { Engine.appContext().getSharedPreferences("booper", 0) }
    var part by remember { mutableFloatStateOf(sp.getFloat("paneSplit", 0.38f)) }
    val dens = LocalDensity.current; val px = with(dens) { width.toPx() }
    val hap = LocalHapticFeedback.current
    val shown = Panes.shown(); val list = Panes.list
    // both sides stay readable
    val least = (if (shown.size > 1) 220f else 280f).div(width.value).coerceAtMost(0.45f)
    val listPart = if (!list) 0f else part.coerceIn(least, if (shown.size > 1) maxOf(least, 0.34f) else 1f - least)
    val total = shown.map { it.w }.sum().coerceAtLeast(0.1f)
    val spot = Panes.spot()
    LaunchedEffect(spot) { if (spot != null) hap.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    // columns that were gone back out of
    val closed = Panes.lanes.filter { !it.open && it.stack !== Nav.mainStack }
    LaunchedEffect(closed.size) { closed.forEach { Panes.close(it) } }
    if (shown.any { it.stack !== Nav.mainStack }) BackHandler(!Panes.main.open) { Panes.close(Panes.shown().last()) }

    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            if (list) Box(Modifier.weight(listPart).fillMaxHeight().clipToBounds().pointerInput(Unit) {
                awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Press) { Nav.host = Panes.target(); Nav.fromList = true } } }
            }) { InboxScreen() }
            if (list) Bar({ d -> part = (listPart + d / px).coerceIn(least, 1f - least) }, { sp.edit().putFloat("paneSplit", part).apply() }) { done ->
                Choice(Icons.Outlined.VerticalSplit, L("Hide the chat list")) { done(); Panes.showList(false) }
                if (shown.first().open) Choice(Icons.Outlined.Close, L("Close this panel")) { done(); Panes.close(shown.first()) }
            } else Bar({}, {}) { done ->
                Choice(Icons.Outlined.VerticalSplit, L("Show the chat list")) { done(); Panes.showList(true) }
                if (shown.first().open) Choice(Icons.Outlined.Close, L("Close this panel")) { done(); Panes.close(shown.first()) }
            }
            shown.forEachIndexed { i, l ->
                key(l) {
                    Gap(spot?.over == false && spot.i == i)
                    if (i > 0) { val before = shown[i - 1]
                        Bar({ d -> val m = d / px / (1f - listPart) * total; if (before.w + m > 0.3f && l.w - m > 0.3f) { before.w += m; l.w -= m } }, {}) { done ->
                            Choice(Icons.Outlined.SwapHoriz, L("Swap the panels")) { done(); Panes.swap(before, l) }
                            Choice(Icons.Outlined.Close, L("Close the left panel")) { done(); Panes.close(before) }
                            Choice(Icons.Outlined.Close, L("Close the right panel")) { done(); Panes.close(l) }
                        } }
                    val grow = remember { Animatable(if (shown.size > 1) 0.3f else 1f) }
                    LaunchedEffect(Unit) { grow.animateTo(1f, tween(280, easing = FastOutSlowInEasing)) }
                    Box(Modifier.weight(((1f - listPart) * l.w / total * grow.value).coerceAtLeast(0.02f)).fillMaxHeight().clipToBounds().onGloballyPositioned { Panes.bounds[l] = it.boundsInRoot() }.pointerInput(l) {
                        awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Press) {
                            Nav.fromList = false; Nav.host = l.stack
                            (l.stack.lastOrNull() as? Screen.Chat)?.let { Ui.chatKey = Store.sendTarget(it.key) }
                        } } }
                    }) {
                        if (l.open && l.stack !== Nav.mainStack) BackHandler(Nav.host === l.stack) { Nav.pop() }
                        AnimatedContent(l.stack.last { !covers(it) }, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "pane") { s ->
                            if (s == Screen.Inbox) Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(L("Choose a chat on the left"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(L("Hold an icon and drag it here to open it in a panel"), Modifier.padding(top = 6.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } } else ScreenOf(s)
                        }
                        if (spot?.over == true && spot.i == i) Target(Modifier.fillMaxSize())
                    }
                    if (i == shown.lastIndex) Gap(spot?.over == false && spot.i > i)
                }
            }
        }
        // what is carried follows the finger
        Panes.held?.let { h ->
            val pop = remember(h) { Animatable(0.7f) }; LaunchedEffect(h) { pop.animateTo(1f, tween(160)) }
            Row(Modifier.offset { IntOffset((Panes.at.x - 40.dp.toPx()).toInt(), (Panes.at.y - 64.dp.toPx()).toInt()) }.graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = 0.96f }
                .clip(RoundedCornerShape(30.dp)).background(Color(0xFF161616)).border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(30.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                h.face(); Spacer(Modifier.width(10.dp))
                Text(h.name, Modifier.widthIn(max = 160.dp).padding(end = 10.dp), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val over = shown.firstOrNull { covers(it.stack.last()) }
        if (over != null) key(over.stack.last()) {
            BackHandler { Nav.host = over.stack; Nav.pop() }
            // nothing below may be touched through it
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pointerInput(over) {
                awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Press) { Nav.fromList = false; Nav.host = over.stack } } }
            }) { ScreenOf(over.stack.last()) }
        }
    }
}

/** The place that opens up where the carried chat would go. */
@Composable
private fun Gap(on: Boolean) {
    val w by animateDpAsState(if (on) 104.dp else 0.dp, tween(200, easing = FastOutSlowInEasing), label = "gap")
    if (w > 0.dp) Target(Modifier.width(w).fillMaxHeight())
}

@Composable
private fun Target(modifier: Modifier) {
    val a by rememberInfiniteTransition(label = "target").animateFloat(0.45f, 1f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "target")
    Box(modifier.padding(5.dp).graphicsLayer { alpha = a }.clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.14f)).border(2.dp, Color.White, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Outlined.Add, null, Modifier.size(28.dp), tint = Color.White); Text(L("Drop here"), color = Color.White, fontSize = 13.sp, maxLines = 1) }
    }
}

@Composable
private fun Bar(move: (Float) -> Unit, end: () -> Unit, menu: @Composable (done: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val mv by rememberUpdatedState(move); val en by rememberUpdatedState(end)
    val busy = Panes.held != null
    val h by animateDpAsState(if (busy) 120.dp else 44.dp, label = "bar")
    Box(Modifier.width(16.dp).fillMaxHeight().clickable { open = true }.draggable(rememberDraggableState { mv(it) }, Orientation.Horizontal, onDragStopped = { en() }), contentAlignment = Alignment.Center) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
        Box(Modifier.width(5.dp).height(h).clip(CircleShape).background(if (busy) Color.White else MaterialTheme.colorScheme.onSurfaceVariant))
        DropdownMenu(open, { open = false }) { menu { open = false } }
    }
}

@Composable
private fun Choice(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, onClick: () -> Unit) = DropdownMenuItem({ Text(name) }, onClick, leadingIcon = { Icon(icon, null) })
