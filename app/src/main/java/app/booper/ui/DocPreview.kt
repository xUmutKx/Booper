package app.booper.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.booper.engine.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipFile

/**
 * The first page of a document as a picture, made on the phone with what Android brings along: PDFs by its own reader,
 * Office files by the picture kept inside them, or else drawn roughly from their text, boxes and pictures.
 */
internal object DocPreview {
    private val office = setOf("pptx", "ppsx", "potx", "docx", "dotx", "xlsx", "xlsm")
    private val plain = setOf("txt", "md", "csv", "log")
    fun can(ext: String) = ext == "pdf" || ext in office || ext in plain

    private val made = object : android.util.LruCache<String, ImageBitmap>(16 shl 20) { override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 }
    private val one = Mutex()
    private fun keyOf(f: File) = f.path + "|" + f.length()
    fun ready(f: File): ImageBitmap? = made.get(keyOf(f))

    suspend fun of(f: File, ext: String): ImageBitmap? = ready(f) ?: withContext(Dispatchers.IO) { one.withLock {
        ready(f)?.let { return@withLock it }
        val kept = File(File(Engine.appContext().cacheDir, "pages").apply { mkdirs() }, Engine.hash(keyOf(f)) + ".jpg")
        // an empty file stands for one that could not be drawn: it is not tried every time
        if (!kept.exists()) {
            val b = try { draw(f, ext) } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
            runCatching { if (b == null) kept.createNewFile() else kept.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
            b?.recycle()
        }
        if (kept.length() == 0L) null else runCatching { BitmapFactory.decodeFile(kept.path)?.asImageBitmap()?.also { made.put(keyOf(f), it) } }.getOrNull()
    } }

    private const val WIDE = 900
    private fun draw(f: File, ext: String): Bitmap? = when (ext) {
        "pdf" -> android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { pfd -> android.graphics.pdf.PdfRenderer(pfd).use { r -> r.openPage(0).use { p ->
            page((WIDE.toFloat() * p.height / p.width.coerceAtLeast(1)).toInt()).also { p.render(it, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } }
        in plain -> f.inputStream().use { i -> val b = ByteArray(3000); val n = i.read(b).coerceAtLeast(0); String(b, 0, n) }.takeIf { it.isNotBlank() }?.let { t -> page(620).also { words(Canvas(it), t, 40f, 34f, WIDE - 80f, 26f) } }
        else -> ZipFile(f).use { z -> z.inside() ?: when { ext.startsWith("pp") || ext.startsWith("po") -> slide(z); ext.startsWith("x") -> table(z); else -> letter(z) } }
    }
    private fun page(h: Int) = Bitmap.createBitmap(WIDE, h.coerceIn(1, 2400), Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE) }

    private fun ZipFile.bytes(name: String, most: Long = 12L shl 20): ByteArray? {
        val e = getEntry(name) ?: return null
        // what the entry says about its size need not be true
        return getInputStream(e).use { i -> val out = java.io.ByteArrayOutputStream(); val b = ByteArray(32768); while (true) { val n = i.read(b); if (n < 0) break; out.write(b, 0, n); if (out.size() > most) return null }; out.toByteArray() }
    }
    private fun picture(b: ByteArray?): Bitmap? {
        if (b == null) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(b, 0, b.size, o)
        if (o.outWidth <= 0) return null
        var n = 1; while (o.outWidth / (n * 2) >= WIDE || o.outHeight / (n * 2) >= WIDE * 2) n *= 2
        return BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = n })
    }
    /** The preview the program that wrote the file put into it. */
    private fun ZipFile.inside(): Bitmap? = if (bytes("docProps/core.xml")?.let { "python-" in String(it) } == true) null /* its picture is that of an empty template */ else listOf("docProps/thumbnail.jpeg", "docProps/thumbnail.jpg", "docProps/thumbnail.png", "Thumbnails/thumbnail.png").firstNotNullOfOrNull { picture(bytes(it)) }?.takeIf { it.width >= 200 }

    private fun ZipFile.xml(name: String): XmlPullParser? = bytes(name)?.let { b -> android.util.Xml.newPullParser().apply { setInput(b.inputStream(), null) } }
    private fun XmlPullParser.at(name: String): String? = (0 until attributeCount).firstOrNull { getAttributeName(it) == name }?.let { getAttributeValue(it) }
    private fun XmlPullParser.each(f: (Boolean, String) -> Boolean) { while (true) { val e = next(); if (e == XmlPullParser.END_DOCUMENT) return
        if ((e == XmlPullParser.START_TAG || e == XmlPullParser.END_TAG) && !f(e == XmlPullParser.START_TAG, name.substringAfter(':'))) return } }
    /** Number of a part to its place in the file. */
    private fun ZipFile.links(part: String): Map<String, String> {
        val dir = part.substringBeforeLast('/'); val out = HashMap<String, String>()
        xml(dir + "/_rels/" + part.substringAfterLast('/') + ".rels")?.let { x -> x.each { on, n ->
            if (on && n == "Relationship") { val to = x.at("Target").orEmpty()
                out[x.at("Id").orEmpty()] = if (to.startsWith("/")) to.drop(1) else (dir.split('/') + to.split('/')).fold(ArrayList<String>()) { l, s -> if (s == "..") l.removeLastOrNull() else if (s != ".") l.add(s); l }.joinToString("/") }
            true } }
        return out
    }

    private fun words(c: Canvas, t: CharSequence, x: Float, y: Float, w: Float, size: Float, color: Int = 0xFF202020.toInt(), bold: Boolean = false, middle: Boolean = false, tall: Float = 0f): Float {
        if (w < 8f) return 0f
        var s = size; var l: StaticLayout
        while (true) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = s; this.color = color; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
            l = StaticLayout.Builder.obtain(t, 0, t.length, p, w.toInt()).setAlignment(if (middle) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL).build()
            if (tall <= 0f || l.height <= tall || s <= 9f) break
            s *= 0.88f
        }
        c.save(); c.translate(x, y); l.draw(c); c.restore()
        return l.height.toFloat()
    }

    private class Shape { var x = 0f; var y = 0f; var w = 0f; var h = 0f; var kind: String? = null; var fill: Int? = null; var ink: Int? = null; var size = 0f; var bold = false; var middle = false; var pic = ""; val text = StringBuilder() }
    private fun light(c: Int) = (android.graphics.Color.red(c) * 3 + android.graphics.Color.green(c) * 6 + android.graphics.Color.blue(c)) / 10 > 190
    private fun rgb(v: String?): Int? = v?.takeIf { it.length == 6 }?.toIntOrNull(16)?.let { it or 0xFF000000.toInt() }

    private fun slide(z: ZipFile): Bitmap? {
        val main = "ppt/presentation.xml"
        var cx = 12192000f; var cy = 6858000f; var first = ""
        z.xml(main)?.let { x -> x.each { on, n ->
            if (on && n == "sldSz") { cx = x.at("cx")?.toFloatOrNull() ?: cx; cy = x.at("cy")?.toFloatOrNull() ?: cy }
            // "r:id" is the link, the plain "id" only a number
            if (on && n == "sldId" && first.isEmpty()) first = (0 until x.attributeCount).firstOrNull { x.getAttributeName(it).endsWith(":id") || x.getAttributeName(it) == "id" && !x.getAttributeNamespace(it).isNullOrEmpty() }?.let { x.getAttributeValue(it) }.orEmpty()
            true } }
        val part = z.links(main)[first] ?: "ppt/slides/slide1.xml"
        val x = z.xml(part) ?: return null
        val links = z.links(part)
        val k = WIDE / cx.coerceAtLeast(1f)
        val out = page((cy * k).toInt()); val c = Canvas(out)
        var back = android.graphics.Color.WHITE
        var s: Shape? = null; var inText = false; var inBack = false; var inLine = false; var inRun = false; var boxed = false; var any = false
        fun put(q: Shape) {
            val W = out.width.toFloat(); val H = out.height.toFloat()
            // a box without a place takes the one its kind usually has
            val r = if (boxed) RectF(q.x * k, q.y * k, (q.x + q.w) * k, (q.y + q.h) * k) else when (q.kind) {
                null -> return
                "ctrTitle" -> RectF(W * .08f, H * .2f, W * .92f, H * .5f); "title" -> RectF(W * .06f, H * .05f, W * .94f, H * .23f)
                "subTitle" -> RectF(W * .1f, H * .55f, W * .9f, H * .8f)
                "dt", "ftr", "sldNum" -> return
                else -> RectF(W * .06f, H * .27f, W * .94f, H * .92f) }
            q.fill?.let { v -> c.drawRect(r, Paint().apply { color = v }) }
            if (q.pic.isNotEmpty()) picture(links[q.pic]?.let { z.bytes(it) })?.let { b -> c.drawBitmap(b, null, r, Paint(Paint.FILTER_BITMAP_FLAG)); b.recycle(); any = true }
            val t = q.text.toString().trim()
            if (t.isNotEmpty()) {
                val title = q.kind == "title" || q.kind == "ctrTitle"
                val on = q.fill ?: back
                val ink = q.ink?.takeIf { light(it) != light(on) } ?: if (light(on)) 0xFF202020.toInt() else android.graphics.Color.WHITE
                words(c, t, r.left + 6, r.top + 4, r.width() - 12, (if (q.size > 0) q.size / 100f else if (title) 40f else 20f) * 12700f * k, ink, q.bold || title, q.middle || q.kind == "ctrTitle" || q.kind == "subTitle", r.height().coerceAtLeast(30f)); any = true
            }
        }
        x.each { on, n ->
            val q = s
            when {
                n == "bg" -> { inBack = on; if (!on) out.eraseColor(back) }
                (n == "sp" || n == "pic") && on -> { s = Shape(); boxed = false; inText = false }
                (n == "sp" || n == "pic") && q != null -> { put(q); s = null }
                n == "txBody" -> inText = on
                n == "ln" -> inLine = on
                n == "rPr" || n == "defRPr" -> { inRun = on; if (on && q != null && n == "rPr") { if (q.size == 0f) q.size = x.at("sz")?.toFloatOrNull() ?: 0f; if (x.at("b") == "1") q.bold = true } }
                on && inBack && n == "srgbClr" -> rgb(x.at("val"))?.let { back = it }
                q == null -> Unit
                on && n == "ph" -> q.kind = x.at("type") ?: "body"
                on && n == "off" && !inText -> { q.x = x.at("x")?.toFloatOrNull() ?: 0f; q.y = x.at("y")?.toFloatOrNull() ?: 0f }
                on && n == "ext" && !inText && !boxed && x.at("cx") != null -> { q.w = x.at("cx")?.toFloatOrNull() ?: 0f; q.h = x.at("cy")?.toFloatOrNull() ?: 0f; boxed = true }
                on && n == "blip" -> q.pic = (0 until x.attributeCount).firstOrNull { x.getAttributeName(it).endsWith("embed") }?.let { x.getAttributeValue(it) }.orEmpty()
                on && n == "srgbClr" && !inLine -> { val v = rgb(x.at("val")); if (!inText) { if (q.fill == null) q.fill = v } else if (inRun && q.ink == null) q.ink = v }
                on && n == "pPr" && x.at("algn") == "ctr" -> q.middle = true
                on && n == "br" -> q.text.append('\n')
                on && n == "t" && inText -> { if (q.text.length < 1500) q.text.append(x.nextText()) }
                !on && n == "p" && inText -> q.text.append('\n')
            }
            true
        }
        return if (any) out else null
    }

    private fun letter(z: ZipFile): Bitmap? {
        val part = "word/document.xml"; val x = z.xml(part) ?: return null
        val out = page(1270); val c = Canvas(out); val edge = 80f; val links by lazy { z.links(part) }
        var y = 70f; val line = StringBuilder(); var head = false; var bold = false; var middle = false; var any = false
        x.each { on, n ->
            when {
                on && n == "p" -> { line.clear(); head = false; bold = false; middle = false }
                on && n == "pStyle" -> x.at("val").orEmpty().let { if (it.startsWith("Heading", true) || it.startsWith("Title", true) || it.startsWith("Balk", true)) head = true }
                on && n == "jc" -> middle = x.at("val") == "center"
                on && n == "b" && line.isEmpty() -> bold = x.at("val").let { it != "0" && it != "false" }
                on && n == "tab" -> line.append("  ")
                on && n == "br" -> line.append('\n')
                on && n == "t" -> line.append(x.nextText())
                on && n == "blip" -> picture((0 until x.attributeCount).firstOrNull { x.getAttributeName(it).endsWith("embed") }?.let { links[x.getAttributeValue(it)] }?.let { z.bytes(it) })?.let { b ->
                    val w = minOf(WIDE - 2 * edge, b.width.toFloat()); val h = w * b.height / b.width
                    c.drawBitmap(b, null, RectF((WIDE - w) / 2, y, (WIDE + w) / 2, y + h), Paint(Paint.FILTER_BITMAP_FLAG)); b.recycle(); y += h + 14; any = true }
                !on && n == "p" -> if (line.isBlank()) y += 16 else { y += words(c, line.toString(), edge, y, WIDE - 2 * edge, if (head) 38f else 24f, bold = head || bold, middle = middle) + 12; line.clear(); any = true }
            }
            y < 1270
        }
        return if (any) out else null
    }

    private fun table(z: ZipFile): Bitmap? {
        val shared = ArrayList<String>(); val sb = StringBuilder()
        z.xml("xl/sharedStrings.xml")?.let { x -> x.each { on, n -> if (on && n == "si") sb.clear() else if (on && n == "t") sb.append(x.nextText()) else if (!on && n == "si") shared.add(sb.toString()); shared.size < 5000 } }
        val x = z.xml("xl/worksheets/sheet1.xml") ?: return null
        val out = page(620); val c = Canvas(out); val high = 40f; val wide = WIDE / 5f
        val line = Paint().apply { color = 0xFFD0D0D0.toInt(); strokeWidth = 1.5f }
        var row = -1; var col = 0; var kind = ""; var any = false
        x.each { on, n ->
            when {
                on && n == "row" -> { row++; col = -1 }
                on && n == "c" -> { col = x.at("r")?.takeWhile { it.isLetter() }?.takeIf { it.isNotEmpty() }?.fold(0) { a, ch -> a * 26 + (ch.uppercaseChar() - 'A' + 1) }?.minus(1) ?: (col + 1); kind = x.at("t").orEmpty() }
                on && (n == "v" || n == "t") && col in 0..4 -> { val v = x.nextText(); val t = if (kind == "s") v.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty() else v
                    if (t.isNotBlank()) { c.save(); c.clipRect(col * wide + 4, row * high, (col + 1) * wide - 4, (row + 1) * high); c.drawText(t.replace('\n', ' ').take(60), col * wide + 8, row * high + 28, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f; color = 0xFF202020.toInt(); if (row == 0) typeface = Typeface.DEFAULT_BOLD }); c.restore(); any = true } }
            }
            row * high < out.height
        }
        for (i in 1..4) c.drawLine(i * wide, 0f, i * wide, out.height.toFloat(), line)
        var y = high; while (y < out.height) { c.drawLine(0f, y, WIDE.toFloat(), y, line); y += high }
        return if (any) out else null
    }
}

/** The first page of [f] once it is drawn; null until then, and for what cannot be drawn. */
@Composable
internal fun docPage(f: File?, ext: String): ImageBitmap? {
    val b by produceState(f?.takeIf { DocPreview.can(ext) }?.let { DocPreview.ready(it) }, f?.path, f?.length(), ext) { value = if (f != null && DocPreview.can(ext)) DocPreview.of(f, ext) else null }
    return b
}
