package app.booper.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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

/** Makes faces, number plates and anything else in a picture unreadable. The parts are really replaced, not covered. */
object Mosaic {
    /** Upright, and small enough for the memory. */
    fun load(ctx: Context, u: Uri): Bitmap? = runCatching {
        val max = 3000
        if (Build.VERSION.SDK_INT >= 28) android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(ctx.contentResolver, u)) { d, info, _ ->
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = true
            val k = max.toFloat() / maxOf(info.size.width, info.size.height)
            if (k < 1f) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
            var s = 1; while (maxOf(o.outWidth, o.outHeight) / s > max) s *= 2
            val b = ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) } ?: return null
            val turn = ctx.contentResolver.openInputStream(u)?.use { when (android.media.ExifInterface(it).getAttributeInt("Orientation", 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f } } ?: 0f
            (if (turn == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(turn) }, true)).copy(Bitmap.Config.ARGB_8888, true)
        }
    }.getOrNull()

    /** A copy of [b] in which [r] is made of a few big squares, too few to guess what was there. */
    fun hide(b: Bitmap, rs: List<Rect>): Bitmap {
        val out = b.copy(Bitmap.Config.ARGB_8888, true)
        for (x in rs) {
            val r = Rect(x); if (!r.intersect(0, 0, b.width, b.height) || r.width() < 2 || r.height() < 2) continue
            val cell = maxOf(minOf(r.width(), r.height()) / 5, maxOf(r.width(), r.height()) / 14, 2)
            val w = (r.width() / cell).coerceAtLeast(1); val h = (r.height() / cell).coerceAtLeast(1)
            val px = IntArray(r.width() * r.height()); b.getPixels(px, 0, r.width(), r.left, r.top, r.width(), r.height())
            // the plain average of every square: scaling down would keep single pixels
            val sum = Array(w * h) { LongArray(4) }
            for (j in 0 until r.height()) for (i in 0 until r.width()) {
                val c = px[j * r.width() + i]; val s = sum[minOf(j * h / r.height(), h - 1) * w + minOf(i * w / r.width(), w - 1)]
                s[0] += ((c shr 16) and 255).toLong(); s[1] += ((c shr 8) and 255).toLong(); s[2] += (c and 255).toLong(); s[3]++
            }
            for (j in 0 until r.height()) for (i in 0 until r.width()) {
                val s = sum[minOf(j * h / r.height(), h - 1) * w + minOf(i * w / r.width(), w - 1)]; val n = s[3].coerceAtLeast(1)
                px[j * r.width() + i] = (0xFF shl 24) or ((s[0] / n).toInt() shl 16) or ((s[1] / n).toInt() shl 8) or (s[2] / n).toInt()
            }
            out.setPixels(px, 0, r.width(), r.left, r.top, r.width(), r.height())
        }
        return out
    }

    /** Faces looking at the camera, found on the phone itself. */
    @Suppress("DEPRECATION")
    fun faces(b: Bitmap): List<Rect> = runCatching {
        // the finder wants an even width and this format
        val k = minOf(1f, 1200f / maxOf(b.width, b.height))
        val w = ((b.width * k).toInt() and 1.inv()).coerceAtLeast(2); val h = (b.height * k).toInt().coerceAtLeast(2)
        val small = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        Canvas(small).drawBitmap(b, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        val found = arrayOfNulls<android.media.FaceDetector.Face>(20)
        val n = android.media.FaceDetector(w, h, 20).findFaces(small, found)
        val fx = b.width.toFloat() / w; val fy = b.height.toFloat() / h
        found.take(n).filterNotNull().map { f ->
            val p = PointF(); f.getMidPoint(p); val d = f.eyesDistance()
            Rect(((p.x - d * 1.4f) * fx).toInt(), ((p.y - d * 1.6f) * fy).toInt(), ((p.x + d * 1.4f) * fx).toInt(), ((p.y + d * 2.1f) * fy).toInt())
        }
    }.getOrDefault(emptyList())
}

/** Drag over what should not be seen. [onDone] gets the new picture. */
@Composable
fun HidePartsDialog(uri: Uri, onDismiss: () -> Unit, onDone: (Uri) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var src by remember { mutableStateOf<Bitmap?>(null) }
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    var parts by remember { mutableStateOf(listOf<List<Rect>>()) }
    var busy by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf<Offset?>(null) }
    var to by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(uri) {
        val b = withContext(Dispatchers.IO) { Mosaic.load(ctx, uri) }
        if (b == null) { Toast.makeText(ctx, L("This picture could not be opened"), Toast.LENGTH_SHORT).show(); onDismiss() } else { src = b; shown = b }
    }
    LaunchedEffect(parts, src) { src?.let { b -> shown = if (parts.isEmpty()) b else withContext(Dispatchers.Default) { Mosaic.hide(b, parts.flatten()) } } }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onDismiss) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
                Text(L("Hide parts"), Modifier.weight(1f).padding(start = 6.dp), color = Color.White, fontSize = 18.sp)
                TextButton({
                    val b = src ?: return@TextButton
                    busy = true
                    scope.launch {
                        // made anew from the list: the picture on the screen may be one step behind
                        val u = withContext(Dispatchers.IO) { runCatching {
                            val f = File(Engine.mediaDir(), "hidden_${System.currentTimeMillis()}.jpg")
                            f.outputStream().use { Mosaic.hide(b, parts.flatten()).compress(Bitmap.CompressFormat.JPEG, 92, it) }
                            Uri.fromFile(f)
                        }.getOrNull() }
                        busy = false
                        if (u != null) onDone(u) else Toast.makeText(ctx, L("Could not save"), Toast.LENGTH_SHORT).show()
                    }
                }, enabled = parts.isNotEmpty() && !busy) { Text(L("Done"), color = if (parts.isNotEmpty()) Color.White else Color(0xFF55555A), fontWeight = FontWeight.Bold) }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val b = shown
                if (b == null) CircularProgressIndicator(color = Color.White)
                else {
                    Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize().pointerInput(b.width, b.height) {
                        detectDragGestures(onDragStart = { from = it; to = it }, onDragCancel = { from = null }, onDragEnd = {
                            val a = from; from = null
                            if (a != null) {
                                val k = minOf(size.width.toFloat() / b.width, size.height.toFloat() / b.height)
                                val left = (size.width - b.width * k) / 2; val top = (size.height - b.height * k) / 2
                                fun px(v: Float, o: Float, max: Int) = ((v - o) / k).toInt().coerceIn(0, max)
                                val r = Rect(px(minOf(a.x, to.x), left, b.width), px(minOf(a.y, to.y), top, b.height), px(maxOf(a.x, to.x), left, b.width), px(maxOf(a.y, to.y), top, b.height))
                                if (r.width() > 4 && r.height() > 4) parts = parts + listOf(listOf(r))
                            }
                        }) { c, _ -> c.consume(); to = c.position }
                    }) {
                        from?.let { a -> drawRect(Color.White, Offset(minOf(a.x, to.x), minOf(a.y, to.y)), Size(kotlin.math.abs(a.x - to.x), kotlin.math.abs(a.y - to.y)), style = Stroke(2.dp.toPx())) }
                    }
                }
            }
            Text(L("Drag over a face, a number plate or anything else"), Modifier.fillMaxWidth().padding(10.dp), color = Color(0xFF8E8E93), fontSize = 14.sp, textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton({
                    val b = src ?: return@TextButton
                    busy = true
                    scope.launch {
                        val f = withContext(Dispatchers.Default) { Mosaic.faces(b) }
                        busy = false
                        if (f.isEmpty()) Toast.makeText(ctx, L("No faces found. Drag over them yourself."), Toast.LENGTH_SHORT).show() else parts = parts + listOf(f)
                    }
                }, enabled = !busy) { Text(L("Find faces"), color = Color.White, fontSize = 16.sp) }
                TextButton({ parts = parts.dropLast(1) }, enabled = parts.isNotEmpty()) { Text(L("Undo"), color = if (parts.isNotEmpty()) Color.White else Color(0xFF55555A), fontSize = 16.sp) }
            }
        }
    }
}
