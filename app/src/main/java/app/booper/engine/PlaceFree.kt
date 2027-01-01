package app.booper.engine

/**
 * Takes the place where a photo or video was made out of the file. Only the bytes that hold it are blanked, the picture
 * itself is not touched: this works for JPEG, HEIC and WebP photos and for MP4 and MOV videos.
 */
object PlaceFree {
    /** Works on [out] itself: a copy of a big video would not fit in memory. */
    fun clean(out: ByteArray): ByteArray {
        var i = 0
        while (i < out.size - 12) {
            when (out[i].toInt()) {
                // "II*\0" and "MM\0*" start the camera's data
                0x49 -> if (out[i + 1].toInt() == 0x49 && out[i + 2].toInt() == 0x2A && out[i + 3].toInt() == 0) gps(out, i, true)
                0x4D -> if (out[i + 1].toInt() == 0x4D && out[i + 2].toInt() == 0 && out[i + 3].toInt() == 0x2A) gps(out, i, false)
                // the same place written as text: exif:GPSLatitude="41,0.5N"
                0x65 -> if (says(out, i, "exif:GPS")) text(out, i + 8)
                // +41.0082+028.9784/ in videos
                0x2B, 0x2D -> iso(out, i)
                0x6C -> if (says(out, i, "loci") && i >= 4 && int(out, i - 4, false) in 20..400 && int(out, i + 4, false) == 0) { "free".forEachIndexed { k, c -> out[i + k] = c.code.toByte() } }
            }
            i++
        }
        return out
    }

    /** The same for a file of any size, a piece at a time; the pieces overlap, so that nothing is missed between two. */
    fun clean(f: java.io.File) = java.io.RandomAccessFile(f, "rw").use { r ->
        val step = 4 shl 20; val buf = ByteArray(step + (2 shl 20)); var at = 0L
        while (at < r.length()) {
            val n = minOf(buf.size.toLong(), r.length() - at).toInt()
            val b = if (n == buf.size) buf else ByteArray(n)
            r.seek(at); r.readFully(b)
            val was = java.util.zip.CRC32().apply { update(b) }.value
            clean(b)
            if (java.util.zip.CRC32().apply { update(b) }.value != was) { r.seek(at); r.write(b) }
            if (at + n >= r.length()) break
            at += step
        }
    }

    private fun says(b: ByteArray, at: Int, s: String) = at + s.length <= b.size && s.indices.all { b[at + it].toInt() == s[it].code }
    private fun digit(b: ByteArray, at: Int) = at < b.size && b[at] in 0x30..0x39
    private fun int(b: ByteArray, at: Int, little: Boolean): Int {
        if (at < 0 || at + 4 > b.size) return -1
        val v = IntArray(4) { b[at + it].toInt() and 255 }
        return if (little) v[0] or (v[1] shl 8) or (v[2] shl 16) or (v[3] shl 24) else v[3] or (v[2] shl 8) or (v[1] shl 16) or (v[0] shl 24)
    }
    private fun short(b: ByteArray, at: Int, little: Boolean): Int {
        if (at < 0 || at + 2 > b.size) return -1
        val x = b[at].toInt() and 255; val y = b[at + 1].toInt() and 255
        return if (little) x or (y shl 8) else y or (x shl 8)
    }

    private val sizes = intArrayOf(0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8)
    /** Blanks the GPS table of the camera data that starts at [t]. */
    private fun gps(b: ByteArray, t: Int, le: Boolean) {
        val first = int(b, t + 4, le); if (first < 8 || first > 1 shl 20) return
        val dir = t + first; val n = short(b, dir, le)
        if (n !in 1..200 || dir + 2 + n * 12 > b.size) return
        for (k in 0 until n) {
            val e = dir + 2 + k * 12
            if (short(b, e, le) != 0x8825 || short(b, e + 2, le) != 4) continue
            val off = int(b, e + 8, le); if (off < 8) return
            val g = t + off; val m = short(b, g, le)
            if (g < t || m !in 1..64 || g + 2 + m * 12 > b.size) return
            for (j in 0 until m) {
                val x = g + 2 + j * 12
                val len = sizes.getOrElse(short(b, x + 2, le)) { 0 }.toLong() * (int(b, x + 4, le).toLong() and 0xFFFFFFFFL)
                val at = t.toLong() + int(b, x + 8, le)
                if (len in 5..4096 && at > t && at + len <= b.size) b.fill(0, at.toInt(), (at + len).toInt())
            }
            b.fill(0, g, g + 2 + m * 12)
            return
        }
    }
    private fun text(b: ByteArray, at: Int) {
        // up to the end of the value: the second quote, or the next tag
        var q = 0
        for (i in at until minOf(b.size, at + 120)) {
            val c = b[i].toInt()
            if (c == 0x3C || ((c == 0x22 || c == 0x27) && ++q == 2)) return
            if (digit(b, i)) b[i] = 0x30
        }
    }
    private fun iso(b: ByteArray, at: Int) {
        var i = at + 1
        fun digits(least: Int, most: Int): Boolean { var n = 0; while (n < most && digit(b, i)) { i++; n++ }; return n >= least }
        fun sign() = i < b.size && (b[i].toInt() == 0x2B || b[i].toInt() == 0x2D)
        fun dot() = i < b.size && b[i].toInt() == 0x2E
        if (!digits(2, 2) || !dot()) return
        i++; if (!digits(3, 8) || !sign()) return
        i++; if (!digits(3, 3) || !dot()) return
        i++; if (!digits(3, 8)) return
        // the height may follow
        if (sign()) { i++; digits(1, 6); if (dot()) { i++; digits(1, 6) } }
        for (k in at until i) if (digit(b, k)) b[k] = 0x30
    }
}
