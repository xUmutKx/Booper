package app.booper.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.os.Build
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Photos the right way up. A camera often stores a picture lying on its side with a note on how to turn it; whoever makes
 * the picture anew without reading that note sends it lying down. Here it is always read, for JPEG and for HEIC.
 */
object Upright {
    private fun note(b: ByteArray) = runCatching { ExifInterface(ByteArrayInputStream(b)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)

    /** The picture as it is to be seen, its longer side at most [max]. */
    fun load(b: ByteArray, max: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) runCatching {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(b))) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val k = max.toFloat() / maxOf(info.size.width, info.size.height)
                if (k < 1f) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
            }
        }
        // Android 8, and files the newer reader refuses
        return runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(b, 0, b.size, o)
            var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= max) s *= 2
            val p = BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
            val k = (max.toFloat() / maxOf(p.width, p.height)).coerceAtMost(1f)
            val turn = when (note(b)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
            if (k == 1f && turn == 0f) p else Bitmap.createBitmap(p, 0, 0, p.width, p.height, android.graphics.Matrix().apply { postScale(k, k); postRotate(turn) }, true)
        }.getOrNull()
    }

    fun jpeg(b: ByteArray, max: Int, quality: Int): ByteArray? {
        val p = load(b, max) ?: return null
        return ByteArrayOutputStream().also { p.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
    }

    private fun isHeic(mime: String) = mime == "image/heic" || mime == "image/heif"

    /**
     * What is sent for [b]: a HEIC picture, or a JPEG that only a note turns, is made anew upright; null when it can go as it
     * is. With [live] the short video of a live photo goes along behind the picture.
     */
    fun forSending(b: ByteArray, mime: String, live: Boolean): ByteArray? {
        if (!isHeic(mime) && !((mime == "image/jpeg" || mime == "image/jpg") && note(b) !in 0..1)) return null
        val made = jpeg(b, 4096, 93) ?: return null
        return if (live) made + (clip(b) ?: ByteArray(0)) else made
    }

    /** The video inside a live photo: an MP4 behind the JPEG, or in the "mpvd" box of a HEIC. motion.go looks for it the same way. */
    fun clip(b: ByteArray): ByteArray? = clipAt(b)?.let { b.copyOfRange(it.first, it.last + 1) }
    fun clipAt(b: ByteArray): IntRange? {
        if (b.size < 64) return null
        fun four(at: Int) = String(b, at, 4, Charsets.ISO_8859_1)
        fun number(at: Int) = (0 until 4).fold(0) { n, k -> (n shl 8) or (b[at + k].toInt() and 255) }
        // from 8 on: the first box of a HEIC is its own "ftyp"
        for (i in 8..b.size - 12) {
            if (b[i] != 'f'.code.toByte() || b[i + 1] != 't'.code.toByte() || four(i) != "ftyp") continue
            val from = i - 4
            if (number(from) !in 16..64 || four(i + 4) !in listOf("isom", "iso2", "mp41", "mp42", "avc1", "qt  ")) continue
            // what a maker wrote after the box that holds the video is not part of it
            val end = if (from >= 8 && four(from - 4) == "mpvd" && number(from - 8) in 24..b.size - from + 8) from - 8 + number(from - 8) else b.size
            return from until end
        }
        return null
    }
}
