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

/** Turns any picture into a 512x512 WhatsApp-style sticker: transparent canvas, optional white outline. */
object StickerMaker {
    fun make(ctx: android.content.Context, uri: Uri, border: Boolean, round: Boolean): ByteArray? = runCatching {
        val src = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
        val out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val pad = if (border) 22f else 6f
        val box = 512f - pad * 2
        val sc = minOf(box / src.width, box / src.height)
        val w = src.width * sc; val h = src.height * sc
        val r = RectF((512 - w) / 2, (512 - h) / 2, (512 + w) / 2, (512 + h) / 2)
        val corner = if (round) minOf(w, h) / 2 else 36f
        if (border) {
            val br = RectF(r.left - 12, r.top - 12, r.right + 12, r.bottom + 12)
            c.drawRoundRect(br, corner + 12, corner + 12, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
        }
        c.save()
        c.clipPath(Path().apply { addRoundRect(r, corner, corner, Path.Direction.CW) })
        c.drawBitmap(src, null, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        c.restore()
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
    var round by remember { mutableStateOf(false) }
    val files = remember(ver) { Engine.stickerDir().listFiles()?.filter { it.name.endsWith(".webp") }?.sortedByDescending { it.lastModified() }.orEmpty() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch {
            val b = withContext(Dispatchers.IO) { StickerMaker.make(ctx, u, border, round)?.also { StickerMaker.save(it) } }
            if (b == null) android.widget.Toast.makeText(ctx, L("Could not make sticker"), android.widget.Toast.LENGTH_SHORT).show()
            ver++
        }
    }
    Column(Modifier.fillMaxWidth().background(Color.Black).padding(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(border, { border = !border }, { Text(L("White outline"), fontSize = 13.sp) })
            FilterChip(round, { round = !round }, { Text(L("Round"), fontSize = 13.sp) })
        }
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxWidth().heightIn(max = 300.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E))
                    .combinedClickable(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(30.dp), tint = Color.White)
                }
            }
            items(files.size) { i ->
                val f = files[i]
                AsyncImage(f, null, Modifier.aspectRatio(1f).combinedClickable(
                    onClick = { scope.launch { val b = withContext(Dispatchers.IO) { f.readBytes() }; Native.sendSticker(chatKey, b); onSent() } },
                    onLongClick = { f.delete(); ver++ }), contentScale = ContentScale.Fit)
            }
        }
        Text(L("Tap to send · long-press to remove · + makes a sticker from a photo"), fontSize = 11.sp, color = Color.Gray, modifier = Modifier.padding(4.dp))
    }
}
