package app.booper.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.booper.engine.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Something put onto a picture. All places and sizes are pixels of the picture itself. */
private sealed class Ink {
    abstract val color: Int
    data class Line(val points: List<Offset>, val width: Float, override val color: Int) : Ink()
    data class Words(val text: String, val at: Offset, val size: Float, override val color: Int) : Ink()
}

private fun wordsPaint(w: Ink.Words) = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = w.size; textAlign = Paint.Align.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD }

/** The same drawing goes to the screen and into the file. */
private fun paintInk(c: android.graphics.Canvas, all: List<Ink>) {
    for (x in all) when (x) {
        is Ink.Line -> {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = x.color; strokeWidth = x.width; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; style = Paint.Style.STROKE }
            val a = x.points.firstOrNull() ?: continue
            if (x.points.size == 1) { p.style = Paint.Style.FILL; c.drawCircle(a.x, a.y, x.width / 2, p); continue }
            val path = Path().apply { moveTo(a.x, a.y) }
            for (i in 1 until x.points.size) { val q = x.points[i - 1]; val n = x.points[i]; path.quadTo(q.x, q.y, (q.x + n.x) / 2, (q.y + n.y) / 2) }
            x.points.last().let { path.lineTo(it.x, it.y) }
            c.drawPath(path, p)
        }
        is Ink.Words -> {
            val p = wordsPaint(x); val lines = x.text.split('\n'); val h = x.size * 1.2f
            lines.forEachIndexed { i, t ->
                val y = x.at.y + (i - (lines.size - 1) / 2f) * h + x.size * 0.35f
                // an edge in the opposite shade keeps it readable on any picture
                val light = android.graphics.Color.luminance(x.color) > 0.5f
                p.style = Paint.Style.STROKE; p.strokeWidth = x.size * 0.12f; p.strokeJoin = Paint.Join.ROUND; p.color = if (light) 0xCC000000.toInt() else 0xCCFFFFFF.toInt(); c.drawText(t, x.at.x, y, p)
                p.style = Paint.Style.FILL; p.color = x.color; c.drawText(t, x.at.x, y, p)
            }
        }
    }
}

private fun hit(w: Ink.Words, p: Offset): Boolean {
    val lines = w.text.split('\n'); val pt = wordsPaint(w)
    val half = (lines.maxOf { pt.measureText(it) } / 2 + w.size * 0.4f); val tall = w.size * 1.2f * lines.size / 2 + w.size * 0.4f
    return kotlin.math.abs(p.x - w.at.x) <= half && kotlin.math.abs(p.y - w.at.y) <= tall
}

private val inkColors = listOf(Color.White, Color.Black, Color(0xFFFF3B30), Color(0xFFFF9500), Color(0xFFFFCC00), Color(0xFF34C759), Color(0xFF0A84FF), Color(0xFFBF5AF2))

/** Draw with the finger, add text and move it. [onDone] gets the new picture. */
@Composable
fun DrawPhotoDialog(uri: Uri, onDismiss: () -> Unit, onDone: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var src by remember { mutableStateOf<Bitmap?>(null) }
    var all by remember { mutableStateOf(listOf<Ink>()) }
    // what "Undo" goes back to
    var before by remember { mutableStateOf(listOf<List<Ink>>()) }
    var line by remember { mutableStateOf<List<Offset>?>(null) }
    var color by remember { mutableStateOf(inkColors[2]) }
    var thick by remember { mutableStateOf(0.3f) }
    var chosen by remember { mutableStateOf<Int?>(null) }
    // index of the text being written, -1 for a new one
    var write by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(uri) {
        val b = withContext(Dispatchers.IO) { Mosaic.load(ctx, uri) }
        if (b == null) { Toast.makeText(ctx, L("This picture could not be opened"), Toast.LENGTH_SHORT).show(); onDismiss() } else src = b
    }
    fun keep() { before = before + listOf(all) }
    fun change(i: Int, f: (Ink.Words) -> Ink.Words) { all = all.mapIndexed { j, x -> if (j == i && x is Ink.Words) f(x) else x } }
    fun penWidth(b: Bitmap) = maxOf(b.width, b.height) * (0.002f + 0.028f * thick)
    fun textSize(b: Bitmap) = maxOf(b.width, b.height) * (0.02f + 0.13f * thick)
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onDismiss) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
                Text(L("Draw and write"), Modifier.weight(1f).padding(start = 6.dp), color = Color.White, fontSize = 18.sp)
                val can = all.isNotEmpty() && !busy
                TextButton({
                    val b = src ?: return@TextButton
                    busy = true
                    scope.launch {
                        val u = withContext(Dispatchers.IO) { runCatching {
                            val out = b.copy(Bitmap.Config.ARGB_8888, true)
                            paintInk(android.graphics.Canvas(out), all)
                            val f = File(Engine.mediaDir(), "drawn_${System.currentTimeMillis()}.jpg")
                            f.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                            Uri.fromFile(f)
                        }.getOrNull() }
                        busy = false
                        if (u != null) onDone(u) else Toast.makeText(ctx, L("Could not save"), Toast.LENGTH_SHORT).show()
                    }
                }, enabled = can) { Text(L("Done"), color = if (can) Color.White else Color(0xFF55555A), fontWeight = FontWeight.Bold) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
                val b = src
                if (b == null) CircularProgressIndicator(color = Color.White)
                else {
                    Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    Canvas(Modifier.fillMaxSize().pointerInput(b) {
                        fun px(o: Offset): Offset { val k = minOf(size.width.toFloat() / b.width, size.height.toFloat() / b.height); return Offset((o.x - (size.width - b.width * k) / 2) / k, (o.y - (size.height - b.height * k) / 2) / k) }
                        detectTapGestures { o ->
                            val p = px(o); val i = all.indexOfLast { it is Ink.Words && hit(it, p) }
                            // a tap on a text chooses it, a second one changes its words
                            if (i >= 0) { if (chosen == i) write = i else chosen = i }
                            else if (chosen != null) chosen = null
                            else { keep(); all = all + Ink.Line(listOf(p), penWidth(b), color.toArgb()) }
                        }
                    }.pointerInput(b) {
                        fun zoom() = minOf(size.width.toFloat() / b.width, size.height.toFloat() / b.height)
                        fun px(o: Offset): Offset { val k = zoom(); return Offset((o.x - (size.width - b.width * k) / 2) / k, (o.y - (size.height - b.height * k) / 2) / k) }
                        var moving = -1
                        detectDragGestures(onDragStart = { o ->
                            val p = px(o); moving = all.indexOfLast { it is Ink.Words && hit(it, p) }
                            keep()
                            if (moving >= 0) chosen = moving else { chosen = null; line = listOf(p) }
                        }, onDragCancel = { line = null; moving = -1 }, onDragEnd = {
                            line?.let { l -> all = all + Ink.Line(l, penWidth(b), color.toArgb()) }
                            line = null; moving = -1
                        }) { c, d ->
                            c.consume()
                            if (moving >= 0) { val k = zoom(); change(moving) { it.copy(at = Offset((it.at.x + d.x / k).coerceIn(0f, b.width.toFloat()), (it.at.y + d.y / k).coerceIn(0f, b.height.toFloat()))) } }
                            else line = line?.plus(px(c.position))
                        }
                    }) {
                        val k = minOf(size.width / b.width, size.height / b.height)
                        val c = drawContext.canvas.nativeCanvas
                        c.save(); c.translate((size.width - b.width * k) / 2, (size.height - b.height * k) / 2); c.scale(k, k)
                        c.clipRect(0f, 0f, b.width.toFloat(), b.height.toFloat())
                        paintInk(c, line?.let { all + Ink.Line(it, penWidth(b), color.toArgb()) } ?: all)
                        c.restore()
                    }
                }
            }
            if (chosen != null) Text(L("Drag to move, tap again to change the words"), Modifier.fillMaxWidth().padding(top = 8.dp), color = Color(0xFF8E8E93), fontSize = 13.sp, textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                inkColors.forEach { c ->
                    Box(Modifier.size(32.dp).clip(CircleShape).background(c).border(if (c == color) 3.dp else 1.dp, if (c == color) Color(0xFF8E8E93) else Color.White.copy(alpha = 0.4f), CircleShape).clickable {
                        color = c
                        chosen?.let { i -> keep(); change(i) { it.copy(color = c.toArgb()) } }
                    })
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ if (src != null) write = -1 }) { Icon(Icons.Outlined.TextFields, L("Add text"), tint = Color.White) }
                Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    BSlider(thick, { v -> thick = v; val b = src; val i = chosen; if (b != null && i != null) change(i) { it.copy(size = textSize(b)) } }, 0f..1f)
                }
                TextButton({ all = before.last(); before = before.dropLast(1); chosen = null }, enabled = before.isNotEmpty()) { Text(L("Undo"), color = if (before.isNotEmpty()) Color.White else Color(0xFF55555A), fontSize = 16.sp) }
            }
        }
        write?.let { i ->
            var t by remember(i) { mutableStateOf((all.getOrNull(i) as? Ink.Words)?.text.orEmpty()) }
            AlertDialog(onDismissRequest = { write = null }, title = { Text(L("Add text")) },
                text = { OutlinedTextField(t, { t = it }, maxLines = 4) },
                dismissButton = { TextButton({ write = null }) { Text(L("Cancel")) } },
                confirmButton = { TextButton({
                    val b = src; val w = t.trim()
                    if (b != null) {
                        keep()
                        if (i < 0) { if (w.isNotEmpty()) { all = all + Ink.Words(w, Offset(b.width / 2f, b.height / 2f), textSize(b), color.toArgb()); chosen = all.size - 1 } }
                        else if (w.isEmpty()) { all = all.filterIndexed { j, _ -> j != i }; chosen = null }
                        else change(i) { it.copy(text = w) }
                    }
                    write = null
                }) { Text(L("Done")) } })
        }
    }
}
