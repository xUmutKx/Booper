package app.booper.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

/** Turns a GIF into the short silent video WhatsApp plays as an animation. */
object Gif {
    private const val STEP = 66 // milliseconds between frames

    @Suppress("DEPRECATION")
    fun toMp4(data: ByteArray): ByteArray? {
        val out = File(Engine.mediaDir(), "gif_${System.nanoTime()}.mp4")
        var codec: MediaCodec? = null
        var mux: MediaMuxer? = null
        return runCatching {
            val gif = android.graphics.Movie.decodeByteArray(data, 0, data.size)!!
            val scale = minOf(1f, 480f / maxOf(gif.width(), gif.height()))
            // sizes the encoders take: multiples of 16
            val w = ((gif.width() * scale).toInt() / 16 * 16).coerceAtLeast(128)
            val h = ((gif.height() * scale).toInt() / 16 * 16).coerceAtLeast(128)
            val length = gif.duration().takeIf { it > 0 } ?: 1000
            val frames = (minOf(length, 15_000) / STEP).coerceAtLeast(1)
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, 1_200_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 1000 / STEP)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).also { codec = it }
            c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); c.start()
            val m = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { mux = it }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp).apply { scale(w.toFloat() / gif.width(), h.toFloat() / gif.height()) }
            val argb = IntArray(w * h)
            val info = MediaCodec.BufferInfo()
            var fed = 0; var track = -1; var done = false; var idle = 0
            while (!done) {
                if (fed <= frames) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        if (fed == frames) c.queueInputBuffer(i, 0, 0, fed * STEP * 1000L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        else {
                            gif.setTime(fed * STEP)
                            bmp.eraseColor(android.graphics.Color.WHITE); gif.draw(canvas, 0f, 0f)
                            bmp.getPixels(argb, 0, w, 0, 0, w, h)
                            val img = c.getInputImage(i)!!
                            val (yp, up, vp) = img.planes
                            for (y in 0 until h) for (x in 0 until w) {
                                val p = argb[y * w + x]; val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
                                yp.buffer.put(y * yp.rowStride + x * yp.pixelStride, (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte())
                                if (x % 2 == 0 && y % 2 == 0) {
                                    up.buffer.put(y / 2 * up.rowStride + x / 2 * up.pixelStride, (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).toByte())
                                    vp.buffer.put(y / 2 * vp.rowStride + x / 2 * vp.pixelStride, (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).toByte())
                                }
                            }
                            c.queueInputBuffer(i, 0, w * h * 3 / 2, fed * STEP * 1000L, 0)
                        }
                        fed++
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = m.addTrack(c.outputFormat); m.start() }
                if (o >= 0) {
                    idle = 0
                    if (info.size > 0 && track >= 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) m.writeSampleData(track, c.getOutputBuffer(o)!!, info)
                    done = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    c.releaseOutputBuffer(o, false)
                } else if (++idle > 1000) error("the encoder stopped answering")
            }
            m.stop()
            out.readBytes()
        }.also {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { mux?.release() }
            out.delete()
        }.getOrNull()
    }
}
