package app.booper.ui

import androidx.compose.material.icons.outlined.MusicNote
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ModeComment
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PhotoCamera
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine
import app.booper.engine.IgReady
import app.booper.engine.Planned
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream

private fun tell(t: String?) = Toast.makeText(Engine.appContext(), t, Toast.LENGTH_LONG).show()

/** The picture upright and not larger than needed. */
internal fun decoded(uri: Uri, most: Int = 2160): Bitmap {
    val files = Engine.appContext().contentResolver
    if (android.os.Build.VERSION.SDK_INT >= 28) return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(files, uri)) { d, info, _ ->
        d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        val long = maxOf(info.size.width, info.size.height)
        if (long > most) d.setTargetSampleSize((long + most - 1) / most)
    }
    // Android 8: the turn a camera notes in the file has to be applied by hand
    val size = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    files.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it, null, size) }
    val o = android.graphics.BitmapFactory.Options().apply { inSampleSize = (maxOf(size.outWidth, size.outHeight) / most).coerceAtLeast(1) }
    val b = files.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }!!
    val turn = files.openInputStream(uri)!!.use { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }
    val degrees = when (turn) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
    return if (degrees == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(degrees) }, true)
}

/**
 * The picked picture as Instagram takes it, at most 1080 wide: a post is cut to between 4:5 and 1.91:1, a profile picture to a square.
 */
private fun prepared(uri: Uri, kind: String, shape: Float? = null): Triple<ByteArray, Int, Int> {
    val full = decoded(uri)
    // the pictures of an album all take the shape of the first
    val ratio = shape ?: (full.width.toFloat() / full.height)
    val (w, h) = when (kind) {
        "picture" -> minOf(1080, full.width, full.height).let { it to it }
        else -> {
            val r = ratio.coerceIn(0.8f, 1.91f)
            val w = if (shape != null) 1080 else minOf(1080, full.width).coerceAtLeast(320)
            w to (w / r).toInt()
        }
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawColor(android.graphics.Color.BLACK)
    val scale = maxOf(w.toFloat() / full.width, h.toFloat() / full.height)
    val dw = full.width * scale; val dh = full.height * scale
    c.drawBitmap(full, null, android.graphics.RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    val bytes = ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    return Triple(bytes, w, h)
}

/** The own account in the story line: the profile and the three things to share. */
@Composable
internal fun OwnIgMenu(accId: String, user: String, pic: String? = null, note: (() -> Unit)? = null, close: () -> Unit) {
    var share by remember { mutableStateOf<String?>(null) }
    val kind = share
    if (kind == "close") { CloseFriends(accId) { share = null; close() }; return }
    if (kind == "planned") { IgPlannedList(accId) { share = null; close() }; return }
    if (kind == "archived") { IgArchivedPosts(accId) { share = null; close() }; return }
    if (kind == "circle") { IgCircleSheet(accId) { share = null; close() }; return }
    if (kind == "story") { StoryMaker(accId) { share = null; close() }; return }
    if (kind != null) { IgShareDialog(accId, kind) { share = null; close() }; return }
    var seen by remember { mutableStateOf<StoryGroup?>(null) }
    val scope = rememberCoroutineScope()
    seen?.let { g -> StoryViewer(listOf(g), 0) { seen = null; close() }; return }
    /** What is shared right now, to look at or to delete. */
    fun own(read: () -> StoryGroup?) { scope.launch { withContext(Dispatchers.IO) { runCatching(read) }.onSuccess { if (it == null) tell(L("Nothing here")) else seen = it }.onFailure { tell(it.message) } } }
    PersonSheet(user.ifBlank { "Instagram" }, pic, close) {
        if (user.isNotBlank()) SheetRow(Icons.Outlined.Person, L("My profile")) { close(); Nav.push(Screen.IgProfile(accId, user)) }
        if (user.isNotBlank()) SheetRow(Icons.Outlined.PlayArrow, L("Your story")) { own { JSONObject(Native.igProfile(accId, user)).optJSONObject("story")?.let { igStoryGroup(accId, it) } } }
        if (user.isNotBlank()) SheetRow(Icons.Outlined.Image, L("Your Instants")) { own { instantGroups(Native.igOwnInstants(accId), accId).firstOrNull()?.copy(who = user) } }
        if (note != null) SheetRow(Icons.Outlined.MusicNote, L("Your note")) { close(); note() }
        SheetRow(Icons.Outlined.Image, L("New post")) { share = "post" }
        SheetRow(Icons.Outlined.Add, L("New story")) { share = "story" }
        SheetRow(Icons.Outlined.PhotoCamera, L("New Instant")) { share = "instant" }
        SheetRow(Icons.Outlined.Schedule, L("Scheduled posts and stories") + app.booper.engine.Planned.items.count { it.acc == accId }.let { if (it > 0) " ($it)" else "" }) { share = "planned" }
        SheetRow(Icons.Outlined.Archive, L("Archived posts")) { share = "archived" }
        SheetRow(Icons.Outlined.PeopleOutline, L("Who follows me back")) { share = "circle" }
        SheetRow(Icons.Outlined.Group, L("Choose close friends")) { share = "close" }
    }
}

/** Picks a picture and publishes it; a post also takes a caption and a song. */
@Composable
private fun IgShareDialog(accId: String, kind: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val picked = remember { androidx.compose.runtime.mutableStateListOf<Uri>() }
    var caption by remember { mutableStateOf("") }
    var song by remember { mutableStateOf<JSONObject?>(null) }
    var video by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    fun took(l: List<Uri>) {
        if (l.isEmpty()) { if (picked.isEmpty()) close(); return }
        val (films, photos) = l.partition { Engine.appContext().contentResolver.getType(it)?.startsWith("video") == true }
        if (films.isNotEmpty() && l.size > 1) tell(L("Several at once works with photos only"))
        video = photos.isEmpty(); picked.clear(); picked.addAll(if (video) films.take(1) else photos.take(10)); if (picked.size > 1) song = null
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { took(listOfNotNull(it)) }
    val several = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { took(it) }
    // an Instant is a photo
    fun choose() = if (kind == "instant") pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else several.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    LaunchedEffect(Unit) { choose() }
    var timing by remember { mutableStateOf(false) }; var naming by remember { mutableStateOf(false) }; var quiet by remember { mutableStateOf(false) }
    /** Those who are asked to have the post on their profile too. */
    val along = remember { androidx.compose.runtime.mutableStateListOf<IgPerson>() }
    /** Everything cut and packed, so that it only has to be sent. */
    suspend fun ready(): IgReady {
        val all = picked.toList(); val words = caption.trim(); val track = song?.toString().orEmpty()
        val more = if (kind != "post") "" else JSONObject().put("coauthors", org.json.JSONArray(along.map { it.id })).put("noComments", quiet).toString()
        if (video) { val film = igVideo(all[0], false, false, song); return try { withContext(Dispatchers.IO) { IgReady(kind, words, "", more, film = film.readBytes(), cover = igCover(film)) } } finally { film.delete() } }
        return withContext(Dispatchers.IO) {
            val shape = if (all.size > 1) decoded(all[0], 400).let { it.width.toFloat() / it.height }.coerceIn(0.8f, 1.91f) else null
            IgReady(kind, words, if (all.size > 1) "" else track, more, all.map { prepared(it, "post", shape) })
        }
    }
    /** Shares it, or keeps it until [at]. */
    fun go(at: Long) {
        busy = true
        scope.launch {
            val r = runCatching { val it = ready()
                if (at > 0) { val id = java.util.UUID.randomUUID().toString().take(8); val rest = withContext(Dispatchers.IO) { Planned.write(id, it) }; Planned.add(id, accId, it, rest, at) }
                else withContext(Dispatchers.IO) { it.send(accId) { n -> step = n } } }
            busy = false; step = 0
            r.onSuccess { tell(L(if (at > 0) "Scheduled" else "Shared")); close() }.onFailure { tell(it.message?.let { m -> L(m) }) }
        }
    }
    androidx.compose.ui.window.Dialog({ if (!busy) close() }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().imePadding()) {
            if (timing) DateTimeDialog({ timing = false }) { timing = false; go(it) }
            if (naming) IgFindOne(accId, L("Who made this with you?"), { naming = false }) { p -> naming = false; if (along.none { it.id == p.id }) along.add(p) }
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ if (!busy) close() }) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
                Text(when (kind) { "post" -> L("New post"); else -> L("New Instant") }, Modifier.weight(1f), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                if (busy && step > 0) Text("$step/${picked.size}", Modifier.padding(end = 10.dp), color = Color.White)
                if (busy) WaitRing(Modifier.padding(end = 16.dp).size(24.dp), strokeWidth = 2.dp, color = Color.White)
                else {
                    if (kind == "post") IconButton({ timing = true }, enabled = picked.isNotEmpty()) { Icon(Icons.Outlined.Schedule, L("Schedule"), tint = Color.White) }
                    OutlinedButton({ go(0L) }, Modifier.padding(end = 12.dp), enabled = picked.isNotEmpty()) { Text(L("Share"), color = Color.White) }
                }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (picked.size > 1) {
                    Text(L("The first photo is the cover and gives the shape. Tap a photo to put it first."), color = Color(0xFF9A9A9E), fontSize = 13.sp)
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(picked.size) { i -> val u = picked[i]
                        Box { AsyncImage(u, null, Modifier.size(150.dp, 188.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = !busy) { picked.remove(u); picked.add(0, u) }, contentScale = ContentScale.Crop)
                            IconButton({ picked.remove(u) }, Modifier.align(Alignment.TopEnd).size(36.dp), enabled = !busy) { Icon(Icons.Outlined.Close, L("Remove"), Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(Color.Black.copy(alpha = 0.6f)), tint = Color.White) }
                            Text("${i + 1}", Modifier.align(Alignment.BottomStart).padding(8.dp), color = Color.White, fontWeight = FontWeight.Bold) } } }
                    TextButton({ choose() }, enabled = !busy) { Text(L("Pick another"), color = Color.White) }
                } else AsyncImage(picked.firstOrNull(), null, Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 380.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = !busy) { choose() }, contentScale = ContentScale.Fit)
                if (video) Text(L("Video"), color = Color.White)
                if (kind == "post") OutlinedTextField(caption, { caption = it }, Modifier.fillMaxWidth(), placeholder = { Text(L("Add a caption")) }, maxLines = 4)
                if (kind == "post") androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
                    along.toList().forEach { p -> Row(verticalAlignment = Alignment.CenterVertically) { Text("@" + p.user, Modifier.weight(1f)); IconButton({ along.remove(p) }, enabled = !busy) { Icon(Icons.Outlined.Close, L("Remove")) } } }
                    if (along.size < 5) TextButton({ naming = true }, enabled = !busy) { Text(L("Add a co-author"), color = Color.White) }
                    if (along.isNotEmpty()) Text(L("They get an invitation. Once they accept, the post is on both profiles."), color = Color(0xFF9A9A9E), fontSize = 13.sp)
                    SwitchRow(Icons.Outlined.ModeComment, L("Turn off comments"), null, quiet) { if (!busy) quiet = it }
                }
                if (kind != "instant" && picked.size < 2) androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) { SongPicker(accId, song) { song = it } }
            }
        }
    }
}

/** Everything of the own profile that can be changed. [done]: whether something was, and the username it has now. */
@Composable
internal fun IgEditDialog(accId: String, done: (Boolean, String) -> Unit) {
    class Line(val id: String, url: String, title: String) { var url by mutableStateOf(url); var title by mutableStateOf(title) }
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf("") }
    var had by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var pic by remember { mutableStateOf<Any?>(null) }
    var closed by remember { mutableStateOf(false) }
    val links = remember { androidx.compose.runtime.mutableStateListOf<Line>() }
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var changed by remember { mutableStateOf(false) }
    var cut by remember { mutableStateOf<Uri?>(null) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { JSONObject(Native.igAccount(accId)) } }
            .onSuccess { o ->
                user = o.optString("user"); had = user; name = o.optString("name"); bio = o.optString("bio"); pic = o.optString("pic"); closed = o.optBoolean("private")
                o.optJSONArray("links")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.forEach { links.add(Line(it.optString("id"), it.optString("url"), it.optString("title"))) } }
                ready = true
            }.onFailure { tell(it.message); done(false, "") }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) cut = u }
    androidx.compose.ui.window.Dialog({ if (!busy) done(changed, had) }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Amoled {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ if (!busy) done(changed, had) }) { Icon(Icons.Outlined.Close, L("Close")) }
                Text(L("Edit profile"), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                if (busy) WaitRing(Modifier.padding(end = 16.dp).size(24.dp), strokeWidth = 2.dp)
                else OutlinedButton({
                    busy = true
                    scope.launch {
                        val list = org.json.JSONArray(links.filter { it.url.isNotBlank() }.map { JSONObject().put("id", it.id).put("url", it.url.trim().let { u -> if ("://" in u) u else "https://$u" }).put("title", it.title.trim()) }).toString()
                        val r = withContext(Dispatchers.IO) { runCatching { Native.igEdit(accId, user.trim(), name.trim(), bio.trim(), list) } }
                        busy = false
                        r.onSuccess { tell(L("Saved")); done(true, user.trim()) }.onFailure { tell(it.message) }
                    }
                }, Modifier.padding(end = 12.dp), enabled = ready && user.isNotBlank()) { Text(L("Save")) }
            }
            if (!ready) Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { WaitRing() }
            else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(16.dp)).clickable(enabled = !busy) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AsyncImage(pic, null, Modifier.size(104.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF1C1C1C)), contentScale = ContentScale.Crop)
                    Text(L("Change profile picture"), Modifier.padding(top = 8.dp), fontSize = 14.sp)
                }
                OutlinedTextField(user, { user = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '.' || c == '_' }.take(30) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(L("Username")) }, prefix = { Text("@") })
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(L("Name")) })
                OutlinedTextField(bio, { bio = it.take(150) }, Modifier.fillMaxWidth(), maxLines = 6, label = { Text(L("Bio")) }, supportingText = { Text("${bio.length}/150") })
                Text(L("Links"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                links.toList().forEach { l ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            OutlinedTextField(l.url, { l.url = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(L("Link")) })
                            OutlinedTextField(l.title, { l.title = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(L("Title")) })
                        }
                        IconButton({ links.remove(l) }) { Icon(Icons.Outlined.Close, L("Remove")) }
                    }
                }
                if (links.size < 5) OutlinedButton({ links.add(Line("", "", "")) }, Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Text(L("Add a link"), Modifier.padding(start = 8.dp)) }
                SwitchRow(Icons.Outlined.Person, L("Private account"), L("Only followers you accept see your posts and stories"), closed) { v ->
                    closed = v
                    scope.launch { withContext(Dispatchers.IO) { runCatching { Native.igPrivate(accId, v) } }.onSuccess { changed = true }.onFailure { closed = !v; tell(it.message) } }
                }
            }
        }
        cut?.let { u -> CropPicture(u, { cut = null }) { bytes ->
            cut = null; busy = true
            scope.launch {
                val r = withContext(Dispatchers.IO) { runCatching { Native.igPicture(accId, bytes) } }
                busy = false
                r.onSuccess { changed = true; pic = java.nio.ByteBuffer.wrap(bytes); tell(L("Saved")) }.onFailure { tell(it.message) }
            }
        } }
    } }
}

/** The part of a picture that becomes the round one: moved with a finger, zoomed with two, turned with the button. */
@Composable
private fun CropPicture(uri: Uri, close: () -> Unit, done: (ByteArray) -> Unit) {
    val scope = rememberCoroutineScope()
    var full by remember { mutableStateOf<Bitmap?>(null) }
    var zoom by remember { mutableStateOf(1f) }
    var off by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var side by remember { mutableStateOf(1f) }
    LaunchedEffect(uri) { withContext(Dispatchers.IO) { runCatching { decoded(uri) } }.onSuccess { full = it }.onFailure { tell(it.message); close() } }
    /** Where the picture lies in a square of [to]; the same on the screen and in the result. */
    fun place(b: Bitmap, to: Float): android.graphics.RectF {
        val s = to / minOf(b.width, b.height) * zoom; val w = b.width * s; val h = b.height * s
        val x = to / 2 + off.x * to / side; val y = to / 2 + off.y * to / side
        return android.graphics.RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
    }
    androidx.compose.ui.window.Dialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(close) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
                Text(L("Move and zoom"), Modifier.weight(1f), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                TextButton({ full?.let { b -> full = Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(90f) }, true); zoom = 1f; off = androidx.compose.ui.geometry.Offset.Zero } }) { Text(L("Rotate"), color = Color.White) }
                OutlinedButton({
                    val b = full ?: return@OutlinedButton
                    scope.launch { done(withContext(Dispatchers.IO) {
                        val n = (minOf(b.width, b.height) / zoom).toInt().coerceIn(320, 1080)
                        val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
                        Canvas(out).apply { drawColor(android.graphics.Color.BLACK); drawBitmap(b, null, place(b, n.toFloat()), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
                        ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
                    }) }
                }, Modifier.padding(end = 12.dp), enabled = full != null) { Text(L("Done"), color = Color.White) }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val b = full
                if (b == null) WaitRing(color = Color.White)
                else androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clipToBounds().onSizeChanged { side = it.width.toFloat().coerceAtLeast(1f) }.pointerInput(b) {
                    detectTransformGestures { at, pan, by, _ ->
                        val z = (zoom * by).coerceIn(1f, 6f)
                        val c = at - androidx.compose.ui.geometry.Offset(side / 2, side / 2)
                        val o = c - (c - off) * (z / zoom) + pan
                        val s = side / minOf(b.width, b.height) * z
                        // the frame is always filled
                        val x = ((b.width * s - side) / 2).coerceAtLeast(0f); val y = ((b.height * s - side) / 2).coerceAtLeast(0f)
                        zoom = z; off = androidx.compose.ui.geometry.Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y))
                    }
                }) {
                    drawIntoCanvas { it.nativeCanvas.drawBitmap(b, null, place(b, size.width), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
                    drawPath(androidx.compose.ui.graphics.Path().apply {
                        fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                        addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)); addOval(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                    }, Color.Black.copy(alpha = 0.6f))
                    drawCircle(Color.White, size.width / 2 - 1.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                }
            }
        }
    }
}
