package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.engine.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** In-app full-screen video player: tap shows the controls, hold for 2×, speed picker, download. */
object Player {
    var src by mutableStateOf<String?>(null)
    /** Plays a local (bm:…) or web video. */
    fun open(s: String) { src = s }
}

private fun fmt(ms: Int) = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)

@Composable
fun VideoPlayerHost() {
    val s = Player.src ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val path = remember(s) { Engine.mediaFile(s)?.absolutePath ?: s }
    var mp by remember(s) { mutableStateOf<android.media.MediaPlayer?>(null) }
    var view by remember(s) { mutableStateOf<android.widget.VideoView?>(null) }
    var playing by remember(s) { mutableStateOf(true) }
    var pos by remember(s) { mutableIntStateOf(0) }
    var dur by remember(s) { mutableIntStateOf(0) }
    var speed by remember(s) { mutableFloatStateOf(1f) }
    var held by remember(s) { mutableStateOf(false) }
    var controls by remember(s) { mutableStateOf(true) }
    var failed by remember(s) { mutableStateOf(false) }
    fun applySpeed(x: Float) = runCatching { mp?.let { it.playbackParams = it.playbackParams.setSpeed(x) } }
    LaunchedEffect(s) { while (true) { view?.let { v -> pos = v.currentPosition; if (v.duration > 0) dur = v.duration }; delay(250) } }
    LaunchedEffect(controls, playing) { if (controls && playing) { delay(3500); controls = false } }
    androidx.compose.ui.window.Dialog({ Player.src = null }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(s) {
            detectTapGestures(
                onTap = { controls = !controls },
                onDoubleTap = { o -> view?.let { v -> v.seekTo((v.currentPosition + if (o.x > size.width / 2) 10_000 else -10_000).coerceAtLeast(0)) } },
                onPress = {
                    // hold anywhere: 2× until released
                    val job = scope.launch { delay(350); held = true; applySpeed(2f) }
                    tryAwaitRelease(); job.cancel()
                    if (held) { held = false; applySpeed(speed) }
                })
        }) {
            AndroidView({ c ->
                android.widget.VideoView(c).apply {
                    setOnPreparedListener { p -> mp = p; p.isLooping = true; dur = p.duration; runCatching { p.playbackParams = p.playbackParams.setSpeed(speed) }; start() }
                    setOnErrorListener { _, _, _ -> failed = true; true }
                    if (path.startsWith("http")) setVideoURI(android.net.Uri.parse(path)) else setVideoPath(path)
                    view = this
                }
            }, Modifier.align(Alignment.Center).fillMaxWidth(), onRelease = { it.stopPlayback() })
            if (failed) Text(L("Can't play this video"), Modifier.align(Alignment.Center), color = Color.White)
            if (held) Text("2× ▶▶", Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 16.dp).clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 5.dp), color = Color.White, fontWeight = FontWeight.Bold)
            if (controls) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ Player.src = null }) { Icon(Icons.Outlined.Close, null, tint = Color.White) }
                    Box(Modifier.weight(1f))
                    IconButton({
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { saveVideo(ctx, s) }
                            android.widget.Toast.makeText(ctx, if (ok) L("Saved to gallery") else L("Could not save"), android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }) { Icon(Icons.Outlined.Download, null, tint = Color.White) }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ view?.let { if (it.isPlaying) { it.pause(); playing = false } else { it.start(); playing = true } } }) {
                            Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        Text(fmt(pos), color = Color.White, fontSize = 12.sp)
                        Slider(if (dur > 0) pos.toFloat() / dur else 0f, { f -> view?.seekTo((f * dur).toInt()); pos = (f * dur).toInt() }, Modifier.weight(1f).padding(horizontal = 8.dp),
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.3f)))
                        Text(fmt(dur), color = Color.White, fontSize = 12.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        listOf(0.5f, 1f, 1.25f, 1.5f, 2f).forEach { x ->
                            Text((if (x % 1f == 0f) x.toInt().toString() else x.toString()) + "×", Modifier.padding(horizontal = 4.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (speed == x) Color.White else Color.Transparent).clickable { speed = x; applySpeed(x) }.padding(horizontal = 12.dp, vertical = 6.dp),
                                color = if (speed == x) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

/** Saves a local or web video to Movies/Booper. */
private fun saveVideo(ctx: android.content.Context, src: String): Boolean = runCatching {
    val local = Engine.mediaFile(src)
    val cv = android.content.ContentValues().apply {
        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "Booper_${System.currentTimeMillis()}.mp4")
        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
        if (android.os.Build.VERSION.SDK_INT >= 29) put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Movies/Booper")
    }
    val uri = ctx.contentResolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv) ?: return false
    ctx.contentResolver.openOutputStream(uri)?.use { o ->
        if (local != null) local.inputStream().use { it.copyTo(o) }
        else java.net.URL(src).openConnection().apply { connectTimeout = 15000; readTimeout = 30000 }.getInputStream().use { it.copyTo(o) }
    }
    true
}.getOrDefault(false)
