@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.booper.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Turns any picture into a 512x512 WhatsApp-style sticker on a transparent canvas.
 * Modes (as in Beeper's sticker maker): 0 Auto = cut out the subject, 1 Circle, 2 Rounded, 3 Original.
 */
object StickerMaker {
    const val AUTO = 0; const val CIRCLE = 1; const val ROUNDED = 2; const val ORIGINAL = 3

    /** ML Kit subject segmentation; null when unavailable (model not downloaded yet, no Play services…). */
    private fun cutout(src: Bitmap): Bitmap? = runCatching {
        val opts = com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
        val seg = com.google.mlkit.vision.segmentation.subject.SubjectSegmentation.getClient(opts)
        val r = com.google.android.gms.tasks.Tasks.await(seg.process(com.google.mlkit.vision.common.InputImage.fromBitmap(src, 0)), 20, java.util.concurrent.TimeUnit.SECONDS)
        seg.close()
        r.foregroundBitmap?.let { trim(it) }
    }.getOrNull()

    /** Crops away fully transparent borders. */
    private fun trim(b: Bitmap): Bitmap? {
        val w = b.width; val h = b.height; val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var bt = -1
        for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) > 16) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y }
        if (r < l || bt < t) return null
        return Bitmap.createBitmap(b, l, t, r - l + 1, bt - t + 1)
    }

    fun make(ctx: android.content.Context, uri: Uri, border: Boolean, mode: Int): ByteArray? = runCatching {
        val opt = BitmapFactory.Options().apply { inMutable = false }
        var src = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opt) } ?: return null
        if (src.width > 1600 || src.height > 1600) { val k = 1600f / maxOf(src.width, src.height); src = Bitmap.createScaledBitmap(src, (src.width * k).toInt(), (src.height * k).toInt(), true) }
        var m = mode
        if (m == AUTO) { val cut = cutout(src); if (cut != null) src = cut else m = ROUNDED }
        val out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val pad = if (border) 24f else 6f
        val box = 512f - pad * 2
        if (m == CIRCLE) { // centre square crop
            val s0 = minOf(src.width, src.height); src = Bitmap.createBitmap(src, (src.width - s0) / 2, (src.height - s0) / 2, s0, s0)
        }
        val sc = minOf(box / src.width, box / src.height)
        val w = src.width * sc; val h = src.height * sc
        val r = RectF((512 - w) / 2, (512 - h) / 2, (512 + w) / 2, (512 + h) / 2)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (m == AUTO) {
            if (border) { // white outline that follows the subject's shape
                val mask = src.extractAlpha()
                val white = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = android.graphics.Color.WHITE }
                val o = 12f
                for (i in 0 until 24) {
                    val a = Math.PI * 2 * i / 24
                    c.drawBitmap(mask, null, RectF(r.left + (o * kotlin.math.cos(a)).toFloat(), r.top + (o * kotlin.math.sin(a)).toFloat(), r.right + (o * kotlin.math.cos(a)).toFloat(), r.bottom + (o * kotlin.math.sin(a)).toFloat()), white)
                }
            }
            c.drawBitmap(src, null, r, paint)
        } else {
            val corner = when (m) { CIRCLE -> w / 2; ROUNDED -> 36f; else -> 0f }
            if (border) {
                val br = RectF(r.left - 12, r.top - 12, r.right + 12, r.bottom + 12)
                c.drawRoundRect(br, corner + 12, corner + 12, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
            }
            c.save()
            if (corner > 0) c.clipPath(Path().apply { addRoundRect(r, corner, corner, Path.Direction.CW) })
            c.drawBitmap(src, null, r, paint)
            c.restore()
        }
        val bo = ByteArrayOutputStream()
        @Suppress("DEPRECATION")
        out.compress(if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP, 85, bo)
        bo.toByteArray()
    }.getOrNull()

    fun save(bytes: ByteArray): File = File(Engine.stickerDir(), "my_${System.currentTimeMillis()}.webp").also { it.writeBytes(bytes) }
}

/** Sticker drawer under the composer: saved collection + "make sticker from photo". */
@Composable
fun StickerPanel(chatKey: String, onSent: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ver by remember { mutableStateOf(0) }
    var border by remember { mutableStateOf(true) }
    var mode by remember { mutableStateOf(StickerMaker.AUTO) }
    val sp = remember { Engine.appContext().getSharedPreferences("booper", 0) }
    var favs by remember(ver) { mutableStateOf(sp.getStringSet("favStickers", emptySet()).orEmpty()) }
    var menu by remember { mutableStateOf<java.io.File?>(null) }
    val files = remember(ver) { Engine.stickerDir().listFiles()?.filter { it.name.endsWith(".webp") }?.sortedByDescending { it.lastModified() }.orEmpty() }
    val sorted = files.sortedByDescending { it.name in favs }
    menu?.let { f -> androidx.compose.material3.AlertDialog(onDismissRequest = { menu = null }, text = {
        Column {
            androidx.compose.material3.TextButton({ val n = if (f.name in favs) favs - f.name else favs + f.name; sp.edit().putStringSet("favStickers", n).apply(); favs = n; menu = null }) { Text(if (f.name in favs) L("Remove from favorites") else L("Add to favorites")) }
            androidx.compose.material3.TextButton({ f.delete(); ver++; menu = null }) { Text(L("Delete")) }
        }
    }, confirmButton = {}) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch {
            val b = withContext(Dispatchers.IO) { StickerMaker.make(ctx, u, border, mode)?.also { StickerMaker.save(it) } }
            if (b == null) android.widget.Toast.makeText(ctx, L("Could not make sticker"), android.widget.Toast.LENGTH_SHORT).show()
            ver++
        }
    }
    Column(Modifier.fillMaxWidth().background(Color.Black).padding(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(L("Auto"), L("Circle"), L("Rounded"), L("Original")).forEachIndexed { i, n ->
                FilterChip(mode == i, { mode = i }, { Text(n, fontSize = 13.sp) })
            }
            FilterChip(border, { border = !border }, { Text(L("White outline"), fontSize = 13.sp) })
        }
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxWidth().heightIn(max = 300.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E))
                    .combinedClickable(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(30.dp), tint = Color.White)
                }
            }
            items(sorted.size) { i ->
                val f = sorted[i]
                Box(Modifier.aspectRatio(1f)) {
                    AsyncImage(f, null, Modifier.fillMaxSize().combinedClickable(
                        onClick = { scope.launch { val b = withContext(Dispatchers.IO) { f.readBytes() }; Native.sendSticker(chatKey, b); onSent() } },
                        onLongClick = { menu = f }), contentScale = ContentScale.Fit)
                    if (f.name in favs) Icon(Icons.Outlined.Star, null, Modifier.align(Alignment.TopEnd).size(16.dp), tint = Color(0xFFFFC107))
                }
            }
        }
        Text(L("Tap to send · long-press for favorite/delete · + makes a sticker from a photo"), fontSize = 11.sp, color = Color.Gray, modifier = Modifier.padding(4.dp))
    }
}
