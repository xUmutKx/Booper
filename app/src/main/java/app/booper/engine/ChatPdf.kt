package app.booper.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.booper.data.Message
import app.booper.ui.L
import app.booper.ui.shortText
import java.io.File
import java.io.OutputStream

/** A chat on A4 pages: bubbles, names, times and pictures. */
class ChatPdf(private val title: String, private val sub: String, private val group: Boolean) {
    private val w = 595; private val h = 842; private val edge = 36f
    private val bubble = 340; private val pad = 8f
    private val doc = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var no = 0; private var y = 0f; private var pictures = 0
    private fun ink(size: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; if (bold) typeface = Typeface.DEFAULT_BOLD }
    private val body = ink(10.5f, 0xFF111111.toInt()); private val small = ink(7.5f, 0xFF777777.toInt()); private val name = ink(9f, 0xFF33557A.toInt(), true)
    private val head = ink(18f, 0xFF111111.toInt(), true); private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun cv(): Canvas = page!!.canvas
    private fun open() { no++; page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, no).create()); y = edge }
    private fun close() { page?.let { val t = "$no"; it.canvas.drawText(t, w / 2f - small.measureText(t) / 2, h - 16f, small); doc.finishPage(it) }; page = null }
    private fun room(need: Float) { if (page == null) open() else if (y + need > h - edge) { close(); open() } }
    private fun lay(t: String, p: TextPaint, width: Int, a: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL) = StaticLayout.Builder.obtain(t, 0, t.length, p, width.coerceAtLeast(1)).setAlignment(a).build()
    private fun put(l: StaticLayout, x: Float, top: Float) { val c = cv(); c.save(); c.translate(x, top); l.draw(c); c.restore() }

    /** Pieces that always fit on one page. */
    private fun pieces(t: String): List<String> = t.lines().chunked(30).map { it.joinToString("\n") }.flatMap { it.chunked(1200) }

    private fun picture(m: Message): Bitmap? {
        val md = m.media.firstOrNull { it.type == "image" || it.type == "sticker" } ?: return null
        // the pages stay in memory until the end
        if (pictures >= 200) return null
        val f: File = Engine.mediaFile(md.src.substringBefore("#v=")) ?: return null
        return runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.absolutePath, o)
            var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 600) s *= 2
            val b = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = s; if (md.type == "image") inPreferredConfig = Bitmap.Config.RGB_565 }) ?: return null
            val turn = runCatching { when (android.media.ExifInterface(f.absolutePath).getAttributeInt("Orientation", 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f } }.getOrDefault(0f)
            if (turn == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(turn) }, true)
        }.getOrNull()?.also { pictures++ }
    }

    private fun words(m: Message, drawn: Boolean): String {
        if (m.viewOnce) return L("View-once message")
        val what = when (m.media.firstOrNull()?.type) { null -> ""; "image" -> if (drawn) "" else L("Photo"); "sticker" -> if (drawn) "" else L("Sticker"); "video" -> L("Video"); "audio" -> L("Voice message")
            "file" -> m.media.first().dur.substringBefore('|').ifBlank { L("File") }; else -> m.media.first().type }
        return listOf(what, shortText(m.text)).filter { it.isNotBlank() }.joinToString("\n").let { if (m.deleted) (it + "\n(" + L("Deleted") + ")").trim() else it }
    }

    fun write(msgs: List<Message>, out: OutputStream) {
        try {
            open()
            val t = lay(title, head, (w - 2 * edge).toInt()); put(t, edge, y); y += t.height + 2
            val s = lay(sub, small, (w - 2 * edge).toInt()); put(s, edge, y); y += s.height + 14
            var day = ""; var who: String? = null
            for (m in msgs) {
                if (m.id.startsWith("pending_")) continue
                if (m.date.isNotBlank() && m.date != day) {
                    day = m.date; who = null
                    val l = lay(day, small, (w - 2 * edge).toInt(), Layout.Alignment.ALIGN_CENTER)
                    // a date never stands alone at the foot of a page
                    room(l.height + 60f); y += 8; put(l, edge, y); y += l.height + 8
                }
                val from = if (m.out) L("You") else m.sender.ifBlank { title }.let { Contacts.name(it) }
                val pic = if (m.viewOnce) null else picture(m)
                val text = words(m, pic != null)
                val parts = if (text.isBlank()) (if (pic != null) listOf("") else continue) else pieces(text).let { if (pic != null && (text.length > 300 || text.count { c -> c == '\n' } > 8)) listOf("") + it else it }
                parts.forEachIndexed { i, part ->
                    val b = if (i == 0) pic else null
                    val k = b?.let { minOf(220f / it.width, 280f / it.height, 1f) } ?: 0f
                    val bw = b?.let { it.width * k } ?: 0f; val bh = b?.let { it.height * k } ?: 0f
                    val nl = if (group && !m.out && i == 0 && from != who) lay(from, name, bubble) else null
                    val tl = if (part.isBlank()) null else lay(part, body, bubble)
                    val time = if (i == parts.size - 1) m.time else ""
                    val inner = maxOf(bw, small.measureText(time), (listOfNotNull(nl, tl).flatMap { l -> (0 until l.lineCount).map { l.getLineWidth(it) } }.maxOrNull() ?: 0f))
                    val height = pad * 2 + (nl?.height ?: 0) + bh + (if (b != null && tl != null) 4 else 0) + (tl?.height ?: 0) + (if (time.isEmpty()) 0f else 11f)
                    room(height)
                    val x = if (m.out) w - edge - inner - pad * 2 else edge
                    fill.color = if (m.out) 0xFFDCEBFA.toInt() else 0xFFF0F0F2.toInt()
                    cv().drawRoundRect(RectF(x, y, x + inner + pad * 2, y + height), 9f, 9f, fill)
                    var at = y + pad
                    nl?.let { put(it, x + pad, at); at += it.height }
                    b?.let { cv().drawBitmap(it, null, RectF(x + pad, at, x + pad + bw, at + bh), Paint(Paint.FILTER_BITMAP_FLAG)); at += bh + if (tl != null) 4 else 0 }
                    tl?.let { put(it, x + pad, at); at += it.height }
                    if (time.isNotEmpty()) cv().drawText(time, x + pad + inner - small.measureText(time), at + 8.5f, small)
                    y += height + if (i == parts.size - 1) 5f else 2f
                }
                who = from
            }
            close()
            doc.writeTo(out)
        } finally { doc.close() }
    }
}
