package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import app.booper.data.Extra
import kotlinx.coroutines.delay

/** How loud videos and stories play inside Booper; the phone's own volume stays as it is. */
internal object Volume {
    private var level by mutableFloatStateOf(Extra.text("video_vol").toFloatOrNull()?.coerceIn(0.05f, 1f) ?: 1f)
    private var off by mutableStateOf(Extra.flag("video_mute"))
    /** 0 is silent. */
    val now: Float get() = if (off) 0f else level
    fun flip() { off = !off; Extra.set("video_mute", off) }
    fun to(v: Float) { if (v < 0.03f) off = true else { off = false; level = v.coerceAtMost(1f) } }
    fun keep() { Extra.set("video_mute", off); Extra.put("video_vol", level.toString()) }
}

/** The sound of a player: a tap turns it off and on, held it brings a bar and the finger sets how loud. */
@Composable
internal fun VolumeButton(modifier: Modifier = Modifier) {
    var bar by remember { mutableStateOf(false) }
    var touched by remember { mutableIntStateOf(0) }
    val tall = 150.dp
    val now = Volume.now
    LaunchedEffect(bar, touched) { if (bar) { delay(2500); bar = false } }
    Box(modifier.size(48.dp).pointerInput(Unit) {
        val room = tall.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(); down.consume()
            val short = withTimeoutOrNull(300) { while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; c.consume(); if (!c.pressed) break }; true }
            if (short == true) { Volume.flip(); return@awaitEachGesture }
            bar = true
            var at = Volume.now
            while (true) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) { c.consume(); break }
                val d = c.previousPosition.y - c.position.y
                if (d != 0f) { at = (at + d / room).coerceIn(0f, 1f); Volume.to(at); touched++ }
                c.consume()
            }
            Volume.keep(); touched++
        }
    }, contentAlignment = Alignment.Center) {
        Icon(if (now == 0f) Icons.AutoMirrored.Outlined.VolumeOff else if (now < 0.5f) Icons.AutoMirrored.Outlined.VolumeDown else Icons.AutoMirrored.Outlined.VolumeUp, L("Sound"), tint = Color.White)
        if (bar) Popup(Alignment.TopCenter, IntOffset(0, with(LocalDensity.current) { 52.dp.roundToPx() })) {
            Box(Modifier.width(44.dp).height(tall).clip(RoundedCornerShape(22.dp)).background(Color.Black).border(1.dp, Color(0xFF48484A), RoundedCornerShape(22.dp)).pointerInput(Unit) {
                awaitEachGesture {
                    var c = awaitFirstDown()
                    while (true) {
                        Volume.to(1f - (c.position.y / size.height).coerceIn(0f, 1f)); touched++; c.consume()
                        c = awaitPointerEvent().changes.firstOrNull { it.id == c.id } ?: break
                        if (!c.pressed) break
                    }
                    Volume.keep()
                }
            }, contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.fillMaxWidth().fillMaxHeight(now).background(Color.White))
            }
        }
    }
}
