package app.booper.engine

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import java.io.File
import java.nio.ByteBuffer

/** Cuts a piece out of a recording. The sound itself is copied as it is, so nothing is lost. */
object VoiceCut {
    /** The part of [f] between [from] and [to] (0..1 of [ms]) in a new file next to it, or null when that did not work. */
    fun cut(f: File, from: Float, to: Float, ms: Long): File? {
        val out = File(f.parentFile, f.nameWithoutExtension + "_cut." + f.extension)
        out.delete()
        val ex = MediaExtractor(); var mux: MediaMuxer? = null
        return try {
            ex.setDataSource(f.absolutePath)
            val track = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val opus = fmt.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_OPUS
            if (opus && Build.VERSION.SDK_INT < 29) return null
            val m = MediaMuxer(out.absolutePath, if (opus) MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); mux = m
            val t = m.addTrack(fmt); m.start()
            val a = (from * ms * 1000).toLong(); val b = (to * ms * 1000).toLong()
            val buf = ByteBuffer.allocate(1 shl 17); val info = MediaCodec.BufferInfo()
            var first = -1L; var n = 0
            while (true) {
                val at = ex.sampleTime
                if (at < 0 || at > b) break
                if (at >= a) {
                    buf.clear()
                    val size = ex.readSampleData(buf, 0); if (size < 0) break
                    if (first < 0) first = at
                    info.set(0, size, at - first, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    m.writeSampleData(t, buf, info); n++
                }
                if (!ex.advance()) break
            }
            if (n == 0) return null
            m.stop()
            out.takeIf { it.length() > 0 }
        } catch (e: Exception) { null } finally { runCatching { mux?.release() }; ex.release() }
    }
}
