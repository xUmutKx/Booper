package app.booper.engine

import android.net.Uri
import app.booper.ui.Clip
import app.booper.ui.VideoCut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/** Old AVI videos: most phones and apps do not play them, so they are made into MP4 before they leave. */
internal object Avi {
    fun isOne(name: String, mime: String) = name.endsWith(".avi", true) || mime.removePrefix("doc:").lowercase() in setOf("video/avi", "video/x-msvideo", "video/msvideo", "video/vnd.avi")

    /** Length, size and rate as the head of the file tells them: Android itself often can not say. */
    fun info(head: InputStream, size: Long): Clip? = runCatching {
        val b = ByteArray(72); java.io.DataInputStream(head).readFully(b)
        fun s(at: Int) = String(b, at, 4, Charsets.ISO_8859_1)
        fun n(at: Int) = (3 downTo 0).fold(0L) { v, k -> (v shl 8) or (b[at + k].toLong() and 255) }
        if (s(0) != "RIFF" || s(8) != "AVI " || s(24) != "avih") return null
        val ms = n(32) * n(48) / 1000
        if (ms <= 0 || n(64) !in 1..8192 || n(68) !in 1..8192) null else Clip(ms, n(64).toInt(), n(68).toInt(), size * 8000 / ms)
    }.getOrNull()

    /** The MP4 of [f], or null when this phone has no decoder for what is in it. [off] stops the work. */
    suspend fun toMp4(f: File, off: () -> Boolean): File? = coroutineScope {
        val ctx = Engine.appContext(); val u = Uri.fromFile(f)
        val c = withContext(Dispatchers.IO) { runCatching { f.inputStream().use { info(it, f.length()) } }.getOrNull() ?: VideoCut.info(ctx, u) } ?: Clip(Long.MAX_VALUE, 0, 0, 0)
        // about as large as it was: H.264 needs no more than the older formats
        val rate = if (c.rate <= 0) 0 else c.rate.coerceIn(400_000, 12_000_000).toInt()
        val work = async(Dispatchers.Main) { VideoCut.run(ctx, u, c, 0, Long.MAX_VALUE, 0, rate) {} }
        while (!work.isCompleted) { if (off()) { work.cancel(); return@coroutineScope null }; delay(300) }
        work.await()
    }
}
