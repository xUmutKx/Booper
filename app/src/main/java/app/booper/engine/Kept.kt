package app.booper.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.MediaStore
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

/** What was put into the phone's gallery, so that the same picture or video is put there only once. */
internal object Kept {
    private const val SIDE = 32
    private const val SIZE = 32 + 1 + 8 + SIDE * SIDE
    private const val MOST = 3000
    private fun box(ctx: Context) = File(ctx.filesDir, "gallery_kept")

    /** The file's own number and, for a picture, a tiny grey copy of it: sent again it is packed anew, but looks the same. */
    class Look(val sum: ByteArray, val grey: ByteArray?)
    fun look(f: File, video: Boolean): Look {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return Look(d.digest(), if (video) null else runCatching { grey(f) }.getOrNull())
    }
    private fun grey(f: File): ByteArray? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) return null
        var by = 1; while (minOf(o.outWidth, o.outHeight) / (by * 2) >= 256) by *= 2
        var b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = by }) ?: return null
        // halved step by step, so that every point is a true mean and not a sample
        while (minOf(b.width, b.height) >= SIDE * 2) b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
        b = Bitmap.createScaledBitmap(b, SIDE, SIDE, true)
        val p = IntArray(SIDE * SIDE); b.getPixels(p, 0, SIDE, 0, 0, SIDE, SIDE)
        return ByteArray(p.size) { i -> val c = p[i]; ((((c shr 16) and 255) * 77 + ((c shr 8) and 255) * 150 + (c and 255) * 29) shr 8).toByte() }
    }
    /** Strict on purpose: two pages of notes look alike from afar, and one missing would be worse than one too many. */
    private fun same(a: ByteArray, all: ByteArray, at: Int): Boolean {
        var sum = 0
        for (i in a.indices) { val d = kotlin.math.abs((a[i].toInt() and 255) - (all[at + i].toInt() and 255)); if (d > 14) return false; sum += d }
        return sum <= a.size * 3
    }
    /** One picture, however it was packed. */
    fun alike(a: Look, b: Look) = a.sum.contentEquals(b.sum) || a.grey != null && b.grey != null && same(a.grey, b.grey, 0)
    fun has(ctx: Context, l: Look): Boolean {
        val all = box(ctx).takeIf { it.exists() }?.readBytes() ?: return false
        for (n in 0 until all.size / SIZE) {
            val at = n * SIZE; val video = all[at + 32] == 1.toByte()
            val hit = (0 until 32).all { all[at + it] == l.sum[it] } || (!video && l.grey != null && same(l.grey, all, at + 41))
            // deleted from the gallery since: then it may come back
            if (hit && there(ctx, ByteBuffer.wrap(all, at + 33, 8).long, video)) return true
        }
        return false
    }
    private fun there(ctx: Context, id: Long, video: Boolean): Boolean {
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        return runCatching { ctx.contentResolver.query(android.content.ContentUris.withAppendedId(base, id), arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.moveToFirst() } }.getOrNull() ?: false
    }
    fun add(ctx: Context, l: Look, id: Long, video: Boolean) {
        // a picture that can not be read is known by its number alone: noise no other picture looks like
        val rec = ByteBuffer.allocate(SIZE).put(l.sum).put(if (video) 1.toByte() else 0.toByte()).putLong(id).put(l.grey ?: ByteArray(SIDE * SIDE) { (if ((it + it / SIDE) % 2 == 0) 0 else 255).toByte() }).array()
        val f = box(ctx)
        if (f.length() >= MOST.toLong() * SIZE) { val old = f.readBytes(); f.writeBytes(old.copyOfRange(old.size - (MOST - 500) * SIZE, old.size)) }
        f.appendBytes(rec)
    }
}
