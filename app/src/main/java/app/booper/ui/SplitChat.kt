package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.Engine

/** The chat a message belongs to; empty where only one chat is on the screen. */
val LocalChat = androidx.compose.runtime.compositionLocalOf { "" }

/** Opens [b] beside [a]; both take the place of the chat that was open. */
fun openBeside(a: String, b: String) {
    // held sideways there are columns for that
    if (Nav.wide && !Nav.inBubble) { Panes.beside(Screen.Chat(b)); return }
    val go = { Nav.home(); Nav.push(Screen.Split(a, b)) }
    if (Store.meta(b).locked && Prefs.v.chatLock) Nav.auth(L("Locked chat")) { go() } else go()
}

/** Two chats at once: one above the other, or side by side when the screen is held sideways. */
@Composable
fun SplitScreen(a: String, b: String) {
    val sp = remember { Engine.appContext().getSharedPreferences("booper", 0) }
    var part by remember { mutableStateOf(sp.getFloat("chatSplit", 0.5f)) }
    var active by remember { mutableStateOf(b) }
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    // from the screen, not from the room left over: that shrinks with the keyboard
    val beside = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val px = with(LocalDensity.current) { (if (beside) maxWidth else maxHeight).toPx() }
        // with the keyboard open there is little room: the chat being written in gets most of it
        val now = if (typing && !beside) (if (active == a) 0.72f else 0.28f) else part.coerceIn(0.25f, 0.75f)
        val drag = Modifier.draggable(rememberDraggableState { d -> part = (part + d / px).coerceIn(0.25f, 0.75f) }, if (beside) Orientation.Horizontal else Orientation.Vertical,
            enabled = beside || !typing, onDragStopped = { sp.edit().putFloat("chatSplit", part).apply() })
        fun half(k: String) = Modifier.clipToBounds().pointerInput(k) {
            awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Press) { active = k; Ui.chatKey = Store.sendTarget(k) } } }
        }
        @Composable fun chat(k: String, other: String) = androidx.compose.runtime.key(k) { ChatView(k, quick = false, split = true, onClose = { Nav.replace(Screen.Chat(other)) }) }
        if (beside) Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(now).fillMaxHeight().then(half(a))) { chat(a, b) }
            Box(Modifier.width(14.dp).fillMaxHeight().then(drag), contentAlignment = Alignment.Center) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
                Box(Modifier.size(5.dp, 44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant))
            }
            Box(Modifier.weight(1f - now).fillMaxHeight().then(half(b))) { chat(b, a) }
        } else Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(now).fillMaxWidth().then(half(a))) { chat(a, b) }
            Box(Modifier.height(14.dp).fillMaxWidth().then(drag), contentAlignment = Alignment.Center) {
                Box(Modifier.height(1.dp).fillMaxWidth().background(MaterialTheme.colorScheme.outlineVariant))
                Box(Modifier.size(44.dp, 5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant))
            }
            Box(Modifier.weight(1f - now).fillMaxWidth().then(half(b))) { chat(b, a) }
        }
    }
}
