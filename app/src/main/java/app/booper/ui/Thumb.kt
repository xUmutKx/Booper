package app.booper.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val thumbs = object : android.util.LruCache<String, Bitmap>(24 shl 20) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

private fun picture(f: File): Bitmap? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, o)
    if (o.outWidth <= 0) return@runCatching null
    var n = 1
    while (minOf(o.outWidth, o.outHeight) / (n * 2) >= 320) n *= 2
    BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = n })
}.getOrNull()

private fun frame(f: File): Bitmap? = runCatching {
    val r = MediaMetadataRetriever()
    try {
        r.setDataSource(f.path)
        r.getFrameAtTime(0)?.let { b -> val k = 360f / minOf(b.width, b.height); if (k >= 1f) b else Bitmap.createScaledBitmap(b, (b.width * k).toInt(), (b.height * k).toInt(), true) }
    } finally { r.release() }
}.getOrNull()

/** What is in the file decides, not its name: a picture, else a frame of a video; a video's still and the video stand in for each other. */
private fun thumbOf(f: File): Bitmap? {
    val dir = f.parentFile
    val other = when {
        f.name.endsWith(".thumb.jpg") -> f.name.removeSuffix(".thumb.jpg").let { if (it.endsWith(".mp4")) it else "$it.mp4" }
        f.name.endsWith(".mp4") -> listOf(f.name.removeSuffix(".mp4") + ".thumb.jpg", f.name + ".thumb.jpg").firstOrNull { File(dir, it).length() > 0 }
        else -> null
    }?.let { File(dir, it) }?.takeIf { it.length() > 0 }
    if (f.name.endsWith(".mp4")) return other?.let { picture(it) } ?: frame(f)
    return picture(f) ?: frame(f) ?: other?.let { frame(it) }
}

/** Fills its box with a small picture of a downloaded photo, sticker or video; the file kind when it cannot be shown. */
@Composable
fun FileThumb(f: File) {
    val key = f.path + "|" + f.length()
    val bmp by produceState<Result<Bitmap?>?>(thumbs.get(key)?.let { Result.success(it) }, key) {
        if (value == null) value = withContext(Dispatchers.IO) { Result.success(thumbOf(f)?.also { thumbs.put(key, it) }) }
    }
    val b = bmp?.getOrNull()
    if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else if (bmp != null) Text(f.name.substringAfterLast('.').uppercase(), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Hold a tile and slide the finger: every tile from the held one to the one under the finger is selected
 * (or unselected, when the held one already was). Near the top or bottom the grid scrolls by itself.
 */
fun Modifier.dragSelect(grid: LazyGridState, keys: () -> List<String>, selected: () -> Set<String>, set: (Set<String>) -> Unit): Modifier = composed {
    val keysNow by rememberUpdatedState(keys)
    val selNow by rememberUpdatedState(selected)
    val setNow by rememberUpdatedState(set)
    val hap = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    pointerInput(grid) {
        val edge = 72.dp.toPx()
        fun at(x: Float, y: Float): Int? {
            val p = IntOffset(x.toInt(), y.toInt())
            return grid.layoutInfo.visibleItemsInfo.firstOrNull { p.x >= it.offset.x && p.x < it.offset.x + it.size.width && p.y >= it.offset.y && p.y < it.offset.y + it.size.height }?.index
        }
        awaitPointerEventScope {
            while (true) {
                val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                // held still long enough: otherwise it is a tap or a scroll, which the tile and the grid handle
                val early = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                    }
                    true
                }
                if (early != null) continue
                val anchor = at(down.position.x, down.position.y) ?: continue
                val all = keysNow()
                val before = selNow()
                val add = all.getOrNull(anchor)?.let { it !in before } ?: continue
                var last = down.position
                fun apply() {
                    val i = at(last.x, last.y) ?: return
                    val range = all.subList(minOf(anchor, i), maxOf(anchor, i) + 1)
                    setNow(if (add) before + range else before - range.toSet())
                }
                hap.performHapticFeedback(HapticFeedbackType.LongPress)
                apply()
                var scroller: kotlinx.coroutines.Job? = null
                var speed = 0f
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == down.id }
                    // taken away from the tile and the grid: neither clicks nor scrolls
                    ev.changes.forEach { it.consume() }
                    if (c == null || !c.pressed) break
                    last = c.position
                    speed = when { last.y < edge -> -(edge - last.y) / 4f; last.y > size.height - edge -> (last.y - (size.height - edge)) / 4f; else -> 0f }
                    if (speed != 0f && scroller?.isActive != true) scroller = scope.launch {
                        while (speed != 0f) { grid.scrollBy(speed); apply(); kotlinx.coroutines.delay(16) }
                    }
                    apply()
                }
                speed = 0f
                scroller?.cancel()
            }
        }
    }
}
