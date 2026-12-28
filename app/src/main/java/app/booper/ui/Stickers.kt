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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.StarBorder
import app.booper.data.Extra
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
        var src = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { app.booper.engine.Upright.load(it, 1600) } ?: return null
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

    // ---- animated stickers from video / GIF: frames -> single-frame WebP -> hand-built animated WebP container
    private fun fit512(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val sc = minOf(500f / src.width, 500f / src.height)
        val w = src.width * sc; val h = src.height * sc
        Canvas(out).drawBitmap(src, null, RectF((512 - w) / 2, (512 - h) / 2, (512 + w) / 2, (512 + h) / 2), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }
    private fun le(o: ByteArrayOutputStream, v: Int, n: Int) { for (i in 0 until n) o.write((v shr (8 * i)) and 0xFF) }
    private fun chunk(o: ByteArrayOutputStream, tag: String, d: ByteArray) {
        o.write(tag.toByteArray()); le(o, d.size, 4); o.write(d); if (d.size % 2 == 1) o.write(0)
    }
    /** Payload chunks of a still WebP (everything but the RIFF header and VP8X). */
    private fun frameChunks(webp: ByteArray): ByteArray {
        val o = ByteArrayOutputStream(); var p = 12
        while (p + 8 <= webp.size) {
            val tag = String(webp, p, 4)
            val len = (webp[p + 4].toInt() and 0xFF) or ((webp[p + 5].toInt() and 0xFF) shl 8) or ((webp[p + 6].toInt() and 0xFF) shl 16) or ((webp[p + 7].toInt() and 0xFF) shl 24)
            val end = minOf(webp.size, p + 8 + len + (len and 1))
            if (tag != "VP8X") o.write(webp, p, end - p)
            p = end
        }
        return o.toByteArray()
    }
    private fun muxAnimated(frames: List<Bitmap>, frameMs: Int, quality: Int): ByteArray {
        val body = ByteArrayOutputStream()
        val vp8x = ByteArrayOutputStream(); vp8x.write(0x12); le(vp8x, 0, 3); le(vp8x, 511, 3); le(vp8x, 511, 3) // animation + alpha flags, 512x512
        chunk(body, "VP8X", vp8x.toByteArray())
        val anim = ByteArrayOutputStream(); le(anim, 0, 4); le(anim, 0, 2) // bg colour, loop forever
        chunk(body, "ANIM", anim.toByteArray())
        for (f in frames) {
            val bo = ByteArrayOutputStream()
            @Suppress("DEPRECATION")
            f.compress(if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP, quality, bo)
            val fr = ByteArrayOutputStream(); le(fr, 0, 3); le(fr, 0, 3); le(fr, 511, 3); le(fr, 511, 3); le(fr, frameMs, 3); fr.write(0x01) // no blend, keep
            fr.write(frameChunks(bo.toByteArray()))
            chunk(body, "ANMF", fr.toByteArray())
        }
        val out = ByteArrayOutputStream(); out.write("RIFF".toByteArray()); le(out, body.size() + 4, 4); out.write("WEBP".toByteArray()); out.write(body.toByteArray())
        return out.toByteArray()
    }
    /** Video or GIF -> animated 512x512 sticker (max ~3 s, below WhatsApp's 500 KB limit); null if it cannot be read. */
    fun makeAnimated(ctx: android.content.Context, uri: Uri): ByteArray? = runCatching {
        val mime = ctx.contentResolver.getType(uri) ?: ""
        val fps = 10; val maxMs = 3000
        val frames = ArrayList<Bitmap>()
        if (mime == "image/gif") {
            val mv = ctx.contentResolver.openInputStream(uri)?.use { android.graphics.Movie.decodeStream(it) } ?: return null
            val dur = mv.duration().coerceAtLeast(1)
            val total = minOf(dur, maxMs)
            val base = Bitmap.createBitmap(mv.width(), mv.height(), Bitmap.Config.ARGB_8888)
            var t = 0
            while (t < total) {
                base.eraseColor(0); mv.setTime(t % dur); mv.draw(Canvas(base), 0f, 0f)
                frames.add(fit512(base)); t += 1000 / fps
            }
        } else {
            val r = android.media.MediaMetadataRetriever()
            r.setDataSource(ctx, uri)
            val dur = (r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L).coerceAtLeast(1)
            val total = minOf(dur, maxMs.toLong())
            var t = 0L
            while (t < total) {
                r.getFrameAtTime(t * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST)?.let { frames.add(fit512(it)) }
                t += 1000L / fps
            }
            r.release()
        }
        if (frames.isEmpty()) return null
        var q = 60; var res = muxAnimated(frames, 1000 / fps, q)
        while (res.size > 490_000 && q > 15) { q -= 15; res = muxAnimated(frames, 1000 / fps, q) }
        if (res.size > 490_000) return null
        res
    }.getOrNull()

    private val looks = java.util.concurrent.ConcurrentHashMap<String, app.booper.engine.Kept.Look>()
    /** All stickers, each picture once, with every file it lies in; the newest first. */
    internal fun groups(): List<List<File>> {
        val out = ArrayList<Pair<app.booper.engine.Kept.Look, ArrayList<File>>>()
        for (f in Engine.stickerDir().listFiles()?.filter { it.name.endsWith(".webp") }?.sortedByDescending { it.lastModified() }.orEmpty()) {
            val at = f.name + f.length()
            val l = looks[at] ?: runCatching { app.booper.engine.Kept.look(f, false) }.getOrNull()?.also { looks[at] = it } ?: continue
            out.firstOrNull { app.booper.engine.Kept.alike(it.first, l) }?.second?.add(f) ?: out.add(l to arrayListOf(f))
        }
        return out.map { it.second }
    }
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
    // what others sent is only shown when it is wanted
    var got by remember { mutableStateOf(Extra.flag("stickers_got")) }
    var loved by remember { mutableStateOf(false) }
    var tall by remember { mutableStateOf(Extra.flag("stickers_tall")) }
    var bin by remember { mutableStateOf<List<File>>(emptyList()) }
    var gone by remember { mutableStateOf(emptySet<String>()) }
    // each picture once, with every file it lies in
    var all by remember { mutableStateOf<List<List<File>>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(ver) { all = withContext(Dispatchers.IO) { StickerMaker.groups() }; if (bin.isEmpty()) gone = emptySet() }
    fun id(g: List<File>) = g.first().name
    fun fav(g: List<File>) = g.any { it.name in favs }
    val sorted = all.filter { g -> id(g) !in gone && (got || fav(g) || g.any { it.name.startsWith("my_") || it.name.startsWith("sv_") }) && (!loved || fav(g)) }.sortedByDescending { fav(it) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    // taken away at once, but only deleted for good after a moment in which it can be brought back
    androidx.compose.runtime.LaunchedEffect(bin) { if (bin.isNotEmpty()) { kotlinx.coroutines.delay(6000); val l = bin; withContext(Dispatchers.IO) { l.forEach { it.delete() } }; bin = emptyList(); ver++ } }
    val still by androidx.compose.runtime.rememberUpdatedState(bin)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { still.forEach { it.delete() } } }
    fun love(l: List<List<File>>) { val on = l.any { !fav(it) }; val n = if (on) favs + l.map { it.first().name } else favs - l.flatten().map { it.name }.toSet(); sp.edit().putStringSet("favStickers", n).apply(); favs = n; picked = emptySet() }
    fun drop(l: List<List<File>>) { bin.forEach { it.delete() }; gone = gone + l.map { id(it) }; bin = l.flatten(); picked = emptySet() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch {
            val b = withContext(Dispatchers.IO) { StickerMaker.make(ctx, u, border, mode)?.also { StickerMaker.save(it) } }
            if (b == null) Toast.makeText(ctx, L("Could not make sticker"), Toast.LENGTH_SHORT).show()
            ver++
        }
    }
    val pickAnim = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) scope.launch {
            Toast.makeText(ctx, L("Making animated sticker…"), Toast.LENGTH_SHORT).show()
            val b = withContext(Dispatchers.IO) { StickerMaker.makeAnimated(ctx, u)?.also { StickerMaker.save(it) } }
            if (b == null) Toast.makeText(ctx, L("Could not make sticker"), Toast.LENGTH_SHORT).show()
            ver++
        }
    }
    Column(Modifier.fillMaxWidth().background(Color.Black).padding(8.dp)) {
        val chosen = sorted.filter { id(it) in picked }
        if (chosen.isNotEmpty()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.IconButton({ picked = emptySet() }) { Icon(Icons.Outlined.Close, L("Cancel"), tint = Color.White) }
            Text("${chosen.size}", Modifier.weight(1f), color = Color.White, fontSize = 17.sp)
            androidx.compose.material3.IconButton({ picked = sorted.map { id(it) }.toSet() }) { Icon(Icons.Outlined.SelectAll, L("Select all"), tint = Color.White) }
            androidx.compose.material3.IconButton({ love(chosen) }) { Icon(if (chosen.all { fav(it) }) Icons.Outlined.Star else Icons.Outlined.StarBorder, L("Favorites"), tint = Color(0xFFFFC107)) }
            androidx.compose.material3.IconButton({ drop(chosen) }) { Icon(Icons.Outlined.Delete, L("Delete"), tint = Color.White) }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(loved, { loved = !loved }, { Text(L("Favorites"), fontSize = 13.sp) })
            FilterChip(got, { got = !got; Extra.set("stickers_got", got) }, { Text(L("Received"), fontSize = 13.sp) })
            listOf(L("Auto"), L("Circle"), L("Rounded"), L("Original")).forEachIndexed { i, n ->
                FilterChip(mode == i, { mode = i }, { Text(n, fontSize = 13.sp) })
            }
            FilterChip(border, { border = !border }, { Text(L("White outline"), fontSize = 13.sp) })
            FilterChip(false, { pickAnim.launch("video/*") }, { Text(L("Video sticker"), fontSize = 13.sp) })
            FilterChip(false, { pickAnim.launch("image/gif") }, { Text(L("GIF sticker"), fontSize = 13.sp) })
        }
            androidx.compose.material3.IconButton({ tall = !tall; Extra.set("stickers_tall", tall) }) { Icon(if (tall) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, L(if (tall) "Smaller" else "Larger"), tint = Color.White) }
        }
        if (bin.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(L("Deleted"), Modifier.weight(1f), color = Color.Gray, fontSize = 13.sp)
            androidx.compose.material3.TextButton({ bin = emptyList(); gone = emptySet() }) { Text(L("Undo"), color = Color.White) }
        }
        val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
        val now by androidx.compose.runtime.rememberUpdatedState(sorted)
        // the first place of the grid is the plus
        fun at(o: androidx.compose.ui.geometry.Offset) = grid.layoutInfo.visibleItemsInfo.firstOrNull { o.x >= it.offset.x && o.x < it.offset.x + it.size.width && o.y >= it.offset.y && o.y < it.offset.y + it.size.height }?.index?.minus(1)?.takeIf { it in now.indices }
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxWidth().heightIn(max = if (tall) 560.dp else 300.dp).pointerInput(Unit) {
            var from = -1; var before = emptySet<String>()
            // held and drawn over the others: everything between the first and the finger is chosen
            detectDragGesturesAfterLongPress(onDragStart = { o -> from = at(o) ?: -1; before = picked; if (from >= 0) picked = before + id(now[from]) }, onDragEnd = { from = -1 }, onDragCancel = { from = -1 }) { c, _ ->
                c.consume(); val to = at(c.position)
                if (from >= 0 && to != null && from < now.size) picked = before + (minOf(from, to)..maxOf(from, to)).map { id(now[it]) }
                if (from >= 0) { if (c.position.y > size.height - 70) grid.dispatchRawDelta(18f) else if (c.position.y < 70) grid.dispatchRawDelta(-18f) }
            }
        }, grid, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E))
                    .combinedClickable(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(30.dp), tint = Color.White)
                }
            }
            items(sorted.size, key = { id(sorted[it]) }) { i ->
                val g = sorted[i]; val f = g.first(); val on = id(g) in picked
                Box(Modifier.aspectRatio(1f)) {
                    AsyncImage(f, null, Modifier.fillMaxSize().padding(if (on) 6.dp else 0.dp).clickable {
                        if (picked.isNotEmpty()) picked = if (on) picked - id(g) else picked + id(g)
                        else scope.launch { val b = withContext(Dispatchers.IO) { f.readBytes() }; Native.sendSticker(chatKey, b); onSent() }
                    }, contentScale = ContentScale.Fit)
                    if (fav(g)) Icon(Icons.Outlined.Star, null, Modifier.align(Alignment.TopEnd).size(16.dp), tint = Color(0xFFFFC107))
                    if (on) Icon(Icons.Outlined.CheckCircle, null, Modifier.align(Alignment.TopStart).size(22.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black), tint = Color.White)
                }
            }
        }
        Text(L("Tap to send · hold and drag to select · + makes a sticker from a photo"), fontSize = 11.sp, color = Color.Gray, modifier = Modifier.padding(4.dp))
    }
}
