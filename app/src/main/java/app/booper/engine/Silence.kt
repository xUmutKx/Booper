package app.booper.engine

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder

/** Finds the pauses of a voice message, so that the player can jump over them. */
object Silence {
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    var skip: Boolean get() = sp().getBoolean("skipSilence", true); set(v) { sp().edit().putBoolean("skipSilence", v).apply() }
    private const val STEP = 50

    /** Pauses longer than [least] ms, each as (start, end) in ms. */
    fun find(f: File, least: Int = 900): List<Pair<Int, Int>> = runCatching { pauses(levels(f), least) }.getOrDefault(emptyList())

    /** Quiet is measured against how loud this very message is. */
    fun pauses(l: List<Float>, least: Int): List<Pair<Int, Int>> {
        if (l.size < 40) return emptyList()
        val loud = l.sorted()[(l.size * 0.9f).toInt().coerceAtMost(l.size - 1)]
        val limit = maxOf(loud * 0.06f, 60f)
        val out = ArrayList<Pair<Int, Int>>(); var from = -1
        for (i in 0..l.size) {
            val quiet = i < l.size && l[i] < limit
            if (quiet && from < 0) from = i
            if (!quiet && from >= 0) { if ((i - from) * STEP >= least) out += from * STEP to i * STEP; from = -1 }
        }
        return out
    }

    /** The loudness of every 50 ms. */
    private fun levels(f: File): List<Float> {
        val ex = MediaExtractor(); var codec: MediaCodec? = null
        val out = ArrayList<Float>()
        try {
            ex.setDataSource(f.absolutePath)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: return out
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val c = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!); codec = c
            c.configure(fmt, null, null, 0); c.start()
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE); var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT); var float = false
            var sum = 0.0; var n = 0; var fed = false
            val info = MediaCodec.BufferInfo()
            while (true) {
                if (!fed) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val s = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (s < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                        else { c.queueInputBuffer(i, 0, s, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val g = c.outputFormat
                    rate = g.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = g.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    float = g.containsKey(MediaFormat.KEY_PCM_ENCODING) && g.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                }
                if (o < 0) continue
                val buf = c.getOutputBuffer(o)!!
                buf.position(info.offset); buf.limit(info.offset + info.size)
                val pcm = buf.slice().order(ByteOrder.nativeOrder())
                val per = rate * STEP / 1000
                for (k in 0 until info.size / ((if (float) 4 else 2) * channels)) {
                    var s = 0f
                    for (ch in 0 until channels) s += if (float) pcm.getFloat() * 32767f else pcm.getShort().toFloat()
                    s /= channels; sum += s * s; n++
                    if (n >= per) { out += kotlin.math.sqrt(sum / n).toFloat(); sum = 0.0; n = 0 }
                }
                c.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            return out
        } finally { runCatching { codec?.stop() }; runCatching { codec?.release() }; ex.release() }
    }
}
