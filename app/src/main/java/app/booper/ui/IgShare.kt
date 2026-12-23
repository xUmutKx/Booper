package app.booper.ui

import androidx.compose.material.icons.outlined.MusicNote
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream

private fun tell(t: String?) = Toast.makeText(Engine.appContext(), t, Toast.LENGTH_LONG).show()

/** The picture upright and not larger than needed. */
private fun decoded(uri: Uri): Bitmap {
    val files = Engine.appContext().contentResolver
    if (android.os.Build.VERSION.SDK_INT >= 28) return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(files, uri)) { d, info, _ ->
        d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        val long = maxOf(info.size.width, info.size.height)
        if (long > 2160) d.setTargetSampleSize((long + 2159) / 2160)
    }
    // Android 8: the turn a camera notes in the file has to be applied by hand
    val size = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    files.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it, null, size) }
    val o = android.graphics.BitmapFactory.Options().apply { inSampleSize = (maxOf(size.outWidth, size.outHeight) / 2160).coerceAtLeast(1) }
    val b = files.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }!!
    val turn = files.openInputStream(uri)!!.use { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }
    val degrees = when (turn) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
    return if (degrees == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(degrees) }, true)
}

/**
 * The picked picture as Instagram takes it, at most 1080 wide: a story keeps all of it on black 9:16, a post is cut
 * to between 4:5 and 1.91:1, a profile picture to a square.
 */
private fun prepared(uri: Uri, kind: String): Triple<ByteArray, Int, Int> {
    val full = decoded(uri)
    val ratio = full.width.toFloat() / full.height
    val (w, h) = when (kind) {
        "story" -> 1080 to 1920
        "picture" -> minOf(1080, full.width, full.height).let { it to it }
        else -> {
            val r = ratio.coerceIn(0.8f, 1.91f)
            val w = minOf(1080, full.width).coerceAtLeast(320)
            w to (w / r).toInt()
        }
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawColor(android.graphics.Color.BLACK)
    // a story fits the picture in, the others fill the frame with it
    val scale = if (kind == "story") minOf(w.toFloat() / full.width, h.toFloat() / full.height) else maxOf(w.toFloat() / full.width, h.toFloat() / full.height)
    val dw = full.width * scale; val dh = full.height * scale
    c.drawBitmap(full, null, android.graphics.RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    val bytes = ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    return Triple(bytes, w, h)
}

/** The own account in the story line: the profile and the three things to share. */
@Composable
internal fun OwnIgMenu(accId: String, user: String, note: (() -> Unit)? = null, close: () -> Unit) {
    var share by remember { mutableStateOf<String?>(null) }
    val kind = share
    if (kind != null) { IgShareDialog(accId, kind) { share = null; close() }; return }
    AlertDialog(onDismissRequest = close, confirmButton = { TextButton(close) { Text(L("Close")) } }, title = { Text(user.ifBlank { "Instagram" }) }, text = {
        Column {
            if (user.isNotBlank()) MenuRow(Icons.Outlined.Person, L("My profile")) { close(); Nav.push(Screen.IgProfile(accId, user)) }
            if (note != null) MenuRow(Icons.Outlined.MusicNote, L("Your note")) { close(); note() }
            MenuRow(Icons.Outlined.Image, L("New post")) { share = "post" }
            MenuRow(Icons.Outlined.Add, L("New story")) { share = "story" }
            MenuRow(Icons.Outlined.PhotoCamera, L("New Instant")) { share = "instant" }
        }
    })
}

/** Picks a picture and publishes it; a post also takes a caption and a song. */
@Composable
internal fun IgShareDialog(accId: String, kind: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf<Uri?>(null) }
    var caption by remember { mutableStateOf("") }
    var song by remember { mutableStateOf<JSONObject?>(null) }
    var video by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) { picked = u; video = Engine.appContext().contentResolver.getType(u)?.startsWith("video") == true } else if (picked == null) close()
    }
    // an Instant is a photo
    fun choose() = pick.launch(PickVisualMediaRequest(if (kind == "instant") ActivityResultContracts.PickVisualMedia.ImageOnly else ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    LaunchedEffect(Unit) { choose() }
    androidx.compose.ui.window.Dialog({ if (!busy) close() }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ if (!busy) close() }) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
                Text(when (kind) { "post" -> L("New post"); "story" -> L("New story"); else -> L("New Instant") }, Modifier.weight(1f), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                if (busy) CircularProgressIndicator(Modifier.padding(end = 16.dp).size(24.dp), strokeWidth = 2.dp, color = Color.White)
                else OutlinedButton({
                    val u = picked ?: return@OutlinedButton
                    busy = true
                    scope.launch {
                        val r = runCatching {
                            // a video, and a story with a song, go out as a film; the rest as the picture
                            if (video || (kind == "story" && song != null)) {
                                val source = if (video) u else withContext(Dispatchers.IO) {
                                    val f = java.io.File(Engine.appContext().cacheDir, "story.jpg"); f.writeBytes(prepared(u, "story").first); Uri.fromFile(f)
                                }
                                val film = igVideo(source, !video, kind == "story", song)
                                try { withContext(Dispatchers.IO) { Native.igShareVideo(accId, kind, film.readBytes(), igCover(film), caption.trim()) } } finally { film.delete() }
                            } else withContext(Dispatchers.IO) {
                                val (bytes, w, h) = prepared(u, if (kind == "instant") "post" else kind)
                                Native.igShare(accId, kind, bytes, w, h, caption.trim(), song?.toString().orEmpty())
                            }
                        }
                        busy = false
                        r.onSuccess { tell(L("Shared")); close() }.onFailure { tell(it.message) }
                    }
                }, Modifier.padding(end = 12.dp), enabled = picked != null) { Text(L("Share"), color = Color.White) }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AsyncImage(picked, null, Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 380.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = !busy) { choose() }, contentScale = ContentScale.Fit)
                if (video) Text(L("Video"), color = Color.White)
                if (kind == "post") OutlinedTextField(caption, { caption = it }, Modifier.fillMaxWidth(), placeholder = { Text(L("Add a caption")) }, maxLines = 4)
                if (kind != "instant") androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) { SongPicker(accId, song) { song = it } }
            }
        }
    }
}

/** Name, bio, link and picture of the own profile. */
@Composable
internal fun IgEditDialog(accId: String, done: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var changed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { JSONObject(Native.igAccount(accId)) } }
            .onSuccess { name = it.optString("name"); bio = it.optString("bio"); link = it.optString("link"); ready = true }.onFailure { tell(it.message); done(false) }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) {
            busy = true
            scope.launch {
                val r = withContext(Dispatchers.IO) { runCatching { Native.igPicture(accId, prepared(u, "picture").first) } }
                busy = false
                r.onSuccess { changed = true; tell(L("Saved")) }.onFailure { tell(it.message) }
            }
        }
    }
    AlertDialog(onDismissRequest = { if (!busy) done(changed) }, title = { Text(L("Edit profile")) },
        text = {
            if (!ready) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MenuRow(Icons.Outlined.PhotoCamera, L("Change profile picture")) { if (!busy) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(L("Name")) })
                OutlinedTextField(bio, { bio = it.take(150) }, Modifier.fillMaxWidth(), maxLines = 5, label = { Text(L("Bio")) })
                OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(L("Link")) })
            }
        },
        confirmButton = {
            TextButton({
                busy = true
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { Native.igEdit(accId, name.trim(), bio.trim(), link.trim()) } }
                    busy = false
                    r.onSuccess { tell(L("Saved")); done(true) }.onFailure { tell(it.message) }
                }
            }, enabled = ready && !busy) { Text(L("Save")) }
        },
        dismissButton = { TextButton({ if (!busy) done(changed) }) { Text(L("Cancel")) } })
}
