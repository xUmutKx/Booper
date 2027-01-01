@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.booper.ui

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import app.booper.engine.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume

/**
 * Makes the mp4 Instagram takes. [source] is a video, or with [still] a ready story picture that is shown for 15
 * seconds. A [song] (one entry of the music search) takes the place of the sound. A story fills 9:16 and ends after
 * 60 seconds, a post keeps its shape and ends after 90. [over] is laid over a story, as large as its page.
 */
internal suspend fun igVideo(source: Uri, still: Boolean, story: Boolean, song: JSONObject?, over: android.graphics.Bitmap? = null): File {
    val ctx = Engine.appContext()
    val limit = if (story) 60_000L else 90_000L
    val length = if (still) 15_000L else withContext(Dispatchers.IO) {
        val r = android.media.MediaMetadataRetriever()
        try { r.setDataSource(ctx, source); r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } finally { r.release() }
    }.coerceAtMost(limit)
    check(length > 0) { L("This video could not be opened") }
    val sound = song?.let { s ->
        withContext(Dispatchers.IO) {
            val url = s.optString("url").ifBlank { error(L("This song cannot be used")) }
            File(ctx.cacheDir, "song.m4a").also { f -> java.net.URL(url).openStream().use { i -> f.outputStream().use { o -> i.copyTo(o) } } }
        }
    }
    val out = File(ctx.cacheDir, "ig_${System.currentTimeMillis()}.mp4")
    val item = MediaItem.Builder().setUri(source)
    if (still) item.setImageDurationMs(length)
    else item.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(length).build())
    val picture = EditedMediaItem.Builder(item.build()).apply {
        if (still) setFrameRate(30)
        if (sound != null && !still) setRemoveAudio(true)
        val frame = if (story) Presentation.createForWidthAndHeight(1080, 1920, Presentation.LAYOUT_SCALE_TO_FIT) else Presentation.createForHeight(1280)
        setEffects(Effects(emptyList(), if (over == null) listOf(frame) else listOf(frame, androidx.media3.effect.OverlayEffect(
            com.google.common.collect.ImmutableList.of<androidx.media3.effect.TextureOverlay>(androidx.media3.effect.BitmapOverlay.createStaticBitmapOverlay(over))))))
    }.build()
    val tracks = mutableListOf(EditedMediaItemSequence(listOf(picture)))
    if (sound != null) {
        val from = song.optLong("start")
        val audio = MediaItem.Builder().setUri(Uri.fromFile(sound))
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(from).setEndPositionMs(from + length).build()).build()
        tracks.add(EditedMediaItemSequence(listOf(EditedMediaItem.Builder(audio).setRemoveVideo(true).build())))
    }
    val whole = Composition.Builder(tracks).apply {
        if (android.os.Build.VERSION.SDK_INT >= 29) setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
    }.build()
    withContext(Dispatchers.Main) {
        suspendCancellableCoroutine<Unit> { co ->
            val t = Transformer.Builder(ctx).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (co.isActive) co.resume(Unit) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        android.util.Log.w("Booper", "video", exportException); out.delete(); if (co.isActive) co.resume(Unit)
                    }
                }).build()
            co.invokeOnCancellation { android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching { t.cancel() }; out.delete() } }
            t.start(whole, out.path)
        }
    }
    check(out.length() > 0) { L("The video could not be prepared") }
    return out
}

/** The first picture of a video as a JPEG, for its cover. */
internal fun igCover(video: File): ByteArray {
    val r = android.media.MediaMetadataRetriever()
    try {
        r.setDataSource(video.path)
        val b = r.getFrameAtTime(0) ?: error(L("This video could not be opened"))
        return java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    } finally { r.release() }
}
