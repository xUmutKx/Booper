@file:Suppress("UnsafeOptInUsageError")

package app.booper.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.widget.VideoView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import app.booper.engine.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/** Length in ms, upright size, and bits per second of a video. */
internal class Clip(val ms: Long, val w: Int, val h: Int, val rate: Long)

internal object VideoCut {
    private inline fun <T> read(ctx: android.content.Context, u: Uri, f: (MediaMetadataRetriever) -> T): T? = runCatching {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(ctx, u); f(r) } finally { runCatching { r.release() } }
    }.getOrNull()

    fun info(ctx: android.content.Context, u: Uri): Clip? = read(ctx, u) { r ->
        fun n(k: Int) = r.extractMetadata(k)?.toLongOrNull() ?: 0L
        val w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt(); val h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
        val side = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0L
        Clip(n(MediaMetadataRetriever.METADATA_KEY_DURATION), if (side) h else w, if (side) w else h, n(MediaMetadataRetriever.METADATA_KEY_BITRATE))
    }?.takeIf { it.ms > 0 && it.w > 0 && it.h > 0 }
        ?: runCatching { ctx.contentResolver.openInputStream(u)?.use { app.booper.engine.Avi.info(it, app.booper.engine.Split.size(ctx, u)) } }.getOrNull()

    fun strip(ctx: android.content.Context, u: Uri, ms: Long, n: Int): List<Bitmap?> = read(ctx, u) { r ->
        List(n) { i ->
            val at = ms * 1000 * i / n
            runCatching {
                if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160)
                else r.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { b -> val k = 160f / maxOf(b.width, b.height); Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) }
            }.getOrNull()
        }
    } ?: emptyList()

    /** Cuts, and with [short] (length of the shorter side, 0: as it is) shrinks. Called on the main thread. */
    suspend fun run(ctx: android.content.Context, u: Uri, c: Clip, from: Long, to: Long, short: Int, rate: Int, progress: (Float) -> Unit): File? {
        val out = File(Engine.mediaDir(), "cut_${System.currentTimeMillis()}.mp4")
        val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(from).apply { if (to < c.ms) setEndPositionMs(to) }.build()
        val item = EditedMediaItem.Builder(MediaItem.Builder().setUri(u).setClippingConfiguration(clip).build()).apply {
            if (short > 0) {
                val k = short.toFloat() / minOf(c.w, c.h)
                fun even(v: Int) = ((v * k).toInt() / 2 * 2).coerceAtLeast(2)
                setEffects(Effects(emptyList(), listOf(Presentation.createForWidthAndHeight(even(c.w), even(c.h), Presentation.LAYOUT_SCALE_TO_FIT))))
            }
        }.build()
        val whole = Composition.Builder(EditedMediaItemSequence(item)).apply {
            // a film in HDR would look washed out for whoever gets it
            if (short > 0 && Build.VERSION.SDK_INT >= 29) setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
        }.build()
        var tr: Transformer? = null
        val ok = try {
            suspendCancellableCoroutine<Boolean> { co ->
                val t = Transformer.Builder(ctx).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC).apply {
                    if (rate > 0) setEncoderFactory(DefaultEncoderFactory.Builder(ctx).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(rate).build()).build())
                }.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (co.isActive) co.resume(true) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        android.util.Log.w("Booper", "video", exportException); if (co.isActive) co.resume(false)
                    }
                }).build()
                tr = t
                val main = android.os.Handler(android.os.Looper.getMainLooper())
                co.invokeOnCancellation { main.post { runCatching { t.cancel() }; out.delete() } }
                t.start(whole, out.path)
                val held = ProgressHolder()
                main.post(object : Runnable { override fun run() {
                    if (!co.isActive) return
                    if (t.getProgress(held) == Transformer.PROGRESS_STATE_AVAILABLE) progress(held.progress / 100f)
                    main.postDelayed(this, 200)
                } })
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Booper", "video", e); runCatching { tr?.cancel() }; false }
        if (!ok || out.length() == 0L) { out.delete(); return null }
        return out
    }
}

private fun clock(ms: Long): String = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

/** Cut a video and make it smaller before it is sent. [onDone] gets the new video. */
@Composable
fun VideoCutDialog(uri: Uri, onDismiss: () -> Unit, onDone: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var clip by remember { mutableStateOf<Clip?>(null) }
    var strip by remember { mutableStateOf(listOf<Bitmap?>()) }
    var bytes by remember { mutableStateOf(0L) }
    var from by remember { mutableStateOf(0f) }
    var to by remember { mutableStateOf(1f) }
    var short by remember { mutableStateOf(0) }
    var view by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember { mutableStateOf(false) }
    var at by remember { mutableStateOf(0f) }
    var job by remember { mutableStateOf<Job?>(null) }
    var done by remember { mutableStateOf(0f) }
    LaunchedEffect(uri) {
        val c = withContext(Dispatchers.IO) { VideoCut.info(ctx, uri) }
        if (c == null) { Toast.makeText(ctx, L("This video could not be opened"), Toast.LENGTH_SHORT).show(); onDismiss(); return@LaunchedEffect }
        bytes = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: 0L }
        clip = c
        strip = withContext(Dispatchers.IO) { VideoCut.strip(ctx, uri, c.ms, 9) }
    }
    val c = clip
    LaunchedEffect(playing, c) {
        while (playing && c != null) {
            val v = view ?: break
            at = (v.currentPosition.toFloat() / c.ms).coerceIn(0f, 1f)
            if (at >= to || (!v.isPlaying && v.currentPosition > 0 && at > to - 0.02f)) { v.pause(); v.seekTo((from * c.ms).toInt()); playing = false }
            delay(60)
        }
    }
    DisposableEffect(Unit) { onDispose { runCatching { view?.stopPlayback() } } }
    fun rateOf(s: Int) = when (s) { 720 -> 2_500_000; 480 -> 1_200_000; else -> 700_000 }
    val len = if (c == null) 0L else ((to - from) * c.ms).toLong()
    val guess = if (c == null) 0L else if (short == 0) (bytes * (to - from)).toLong() else len * (rateOf(short) + 128_000) / 8000
    fun close() { job?.cancel(); onDismiss() }
    Dialog({ close() }, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ close() }) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
                Text(L("Trim video"), Modifier.weight(1f).padding(start = 6.dp), color = Color.White, fontSize = 18.sp)
                val can = c != null && job == null && (from > 0f || to < 1f || short > 0)
                TextButton({
                    val x = c ?: return@TextButton
                    runCatching { view?.pause() }; playing = false; done = 0f
                    job = scope.launch {
                        val f = VideoCut.run(ctx, uri, x, (from * x.ms).toLong(), (to * x.ms).toLong(), short, rateOf(short)) { done = it }
                        job = null
                        if (f != null) onDone(Uri.fromFile(f)) else Toast.makeText(ctx, L("The video could not be changed"), Toast.LENGTH_LONG).show()
                    }
                }, enabled = can) { Text(L("Done"), color = if (can) Color.White else Color(0xFF55555A), fontWeight = FontWeight.Bold) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().clickable(enabled = c != null && job == null) {
                val v = view ?: return@clickable; val x = c ?: return@clickable
                if (playing) { v.pause(); playing = false }
                else { if (at < from || at >= to - 0.01f) v.seekTo((from * x.ms).toInt()); v.start(); playing = true }
            }, contentAlignment = Alignment.Center) {
                AndroidView({ k -> VideoView(k).apply {
                    setOnPreparedListener { seekTo(1) }
                    setOnErrorListener { _, _, _ -> true }
                    setVideoURI(uri); view = this
                } })
                if (!playing && job == null) Box(Modifier.size(64.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.PlayArrow, null, Modifier.size(36.dp), tint = Color.White) }
            }
            if (job != null) LinearProgressIndicator(progress = { done }, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), color = Color.White, trackColor = Color(0xFF3A3A3C))
            if (c != null) {
                // one second always stays
                val least = (1000f / c.ms).coerceAtMost(1f)
                Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp).height(54.dp)) {
                    Row(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Color(0xFF1C1C1E))) {
                        strip.forEach { b -> Box(Modifier.weight(1f).fillMaxHeight()) { if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                    }
                    Canvas(Modifier.fillMaxSize().pointerInput(c, job == null) {
                        if (job != null) return@pointerInput
                        var left = true
                        // the handle nearest to the finger moves, and the picture there is shown
                        detectHorizontalDragGestures(onDragStart = { o -> val x = o.x / size.width; left = kotlin.math.abs(x - from) <= kotlin.math.abs(x - to); view?.pause(); playing = false }) { ch, _ ->
                            ch.consume()
                            val x = (ch.position.x / size.width).coerceIn(0f, 1f)
                            if (left) from = x.coerceAtMost(to - least).coerceAtLeast(0f) else to = x.coerceAtLeast(from + least).coerceAtMost(1f)
                            at = if (left) from else to
                            view?.seekTo((at * c.ms).toInt())
                        }
                    }) {
                        val a = from * size.width; val b = to * size.width; val dark = Color.Black.copy(alpha = 0.65f)
                        drawRect(dark, Offset.Zero, Size(a, size.height)); drawRect(dark, Offset(b, 0f), Size(size.width - b, size.height))
                        val t = 3.dp.toPx(); val g = 7.dp.toPx()
                        drawRect(Color.White, Offset(a, 0f), Size(b - a, t)); drawRect(Color.White, Offset(a, size.height - t), Size(b - a, t))
                        drawRoundRect(Color.White, Offset(a - g / 2, 0f), Size(g, size.height), CornerRadius(g / 2)); drawRoundRect(Color.White, Offset(b - g / 2, 0f), Size(g, size.height), CornerRadius(g / 2))
                        if (playing) drawRect(Color(0xFFFF3B30), Offset(at * size.width - t / 2, 0f), Size(t, size.height))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${clock((from * c.ms).toLong())} – ${clock((to * c.ms).toLong())} · ${clock(len)}", color = Color.White, fontSize = 14.sp)
                    if (guess > 0) Text(L("about %s").format(if (guess > 1 shl 20) "%.1f MB".format(guess / 1048576f) else "${guess / 1024} KB"), color = if (guess > 90L * 1024 * 1024) Color(0xFFFF6961) else Color(0xFF8E8E93), fontSize = 14.sp)
                }
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf(0) + listOf(720, 480, 360).filter { it < minOf(c.w, c.h) }).forEach { v ->
                        val on = short == v
                        Text(if (v == 0) L("Original") else "${v}p", Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Color.White else Color(0xFF2A2A2A)).clickable(enabled = job == null) { short = v }.padding(horizontal = 16.dp, vertical = 10.dp),
                            color = if (on) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
