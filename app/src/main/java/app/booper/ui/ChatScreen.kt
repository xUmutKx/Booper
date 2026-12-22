@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.booper.ui

import android.Manifest
import android.content.ClipData
import android.content.ContentValues
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import android.graphics.BitmapFactory
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings as SysSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.automirrored.outlined.Forward
import app.booper.engine.Native
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.MarkChatUnread
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FormatPaint
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowDown
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.text.withLink
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import app.booper.data.ChatMeta
import app.booper.data.Kind
import app.booper.data.Message
import app.booper.data.Network
import app.booper.data.Prefs
import app.booper.data.Scheduled
import app.booper.data.Settings
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Notifier
import app.booper.service.ActionReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.math.roundToInt

private fun mediaModel(src0: String): Any? { val src = src0.substringBefore("#v="); return Engine.mediaFile(src) ?: src.takeIf { it.startsWith("http") } }

private val emojiSet: List<String> = run {
    val s = "😀😂🥹😍🥰😘😎🤔😴😭😡👍👎🙏👏🔥❤️💔✨🎉🤝💯😅😇🤗😬🙄😱🤯🥳😏😉🤩😋😜🤤😷🤒🤧💪👀🙌👌✌️🤞👋🌹🌸⭐🌙☀️⚡❄️🍕🍔☕🍺🎂⚽🎮🎵📷💻📱🚗✈️🏠💰🎁"
    val out = mutableListOf<String>(); val bi = java.text.BreakIterator.getCharacterInstance(); bi.setText(s)
    var st = bi.first(); var en = bi.next()
    while (en != java.text.BreakIterator.DONE) { out += s.substring(st, en); st = en; en = bi.next() }
    out
}

/** Shared player for voice messages: seek, speed, progress. */
object Voice {
    private var mp: MediaPlayer? = null
    var playing by mutableStateOf<String?>(null)
    var current by mutableStateOf<String?>(null)
    var speed by mutableStateOf(1f)
    var paused by mutableStateOf(false)
    private var file: File? = null
    private var lastPos = 0
    fun start(id: String, f: File) {
        stop()
        runCatching {
            mp = MediaPlayer().apply { setDataSource(f.absolutePath); setOnCompletionListener { lastPos = 0; paused = true; playing = null }; prepare(); applySpeed(this); start() }
            file = f; playing = id; current = id; paused = false
        }
    }
    private fun applySpeed(p: MediaPlayer) { runCatching { p.playbackParams = p.playbackParams.setSpeed(speed) } }
    fun toggle(id: String, f: File) {
        if (current == id && mp != null) {
            val p = mp!!
            if (playing == id) { p.pause(); playing = null; paused = true } else { applySpeed(p); p.start(); playing = id; paused = false }
            return
        }
        start(id, f)
    }
    fun cycleSpeed() { speed = when (speed) { 1f -> 1.5f; 1.5f -> 2f; else -> 1f }; mp?.let { p -> if (playing != null) applySpeed(p) } }
    fun position(id: String): Float { val p = mp ?: return 0f; if (current != id) return 0f; return runCatching { p.currentPosition.toFloat() / p.duration.coerceAtLeast(1) }.getOrDefault(0f) }
    fun millis(id: String): Int = if (current == id) runCatching { mp?.currentPosition ?: 0 }.getOrDefault(0) else 0
    fun total(id: String): Int = if (current == id) runCatching { mp?.duration ?: 0 }.getOrDefault(0) else 0
    fun seek(id: String, f: File, frac: Float) {
        if (current != id || mp == null) { start(id, f) }
        mp?.let { p -> runCatching { p.seekTo((p.duration * frac.coerceIn(0f, 1f)).toInt()) } }
    }
    fun stop() { runCatching { mp?.stop(); mp?.release() }; mp = null; playing = null; current = null; paused = false }
}

@Composable
fun ChatScreen(key: String) = ChatView(key, quick = false)

@Composable
fun ChatView(key: String, quick: Boolean, bubble: Boolean = false, onClose: () -> Unit = { Nav.pop() }) {
    // merged chats: one timeline, the composer sends through the chosen network ("via")
    var via by remember(key) { mutableStateOf(key) }
    ChatViewInner(via, key, quick, bubble, onClose) { via = it }
}

@Composable
private fun ChatViewInner(key: String, home: String, quick: Boolean, bubble: Boolean, onClose: () -> Unit, onVia: (String) -> Unit) {
    val chat = Store.chat(home) ?: Store.chat(key)
    val acc = Store.account(key.substringBefore('|'))
    val msgsAll by Store.messages.collectAsState()
    val metaAll by Store.meta.collectAsState()
    val s by Prefs.s.collectAsState()
    val mv by Engine.mediaVersion.collectAsState()
    val m = metaAll[key] ?: ChatMeta()
    val links = remember(metaAll, home) { Store.linked(home) }
    val srcOf = remember { HashMap<String, String>() }
    val msgs = if (links.size < 2) msgsAll[key].orEmpty() else links.flatMap { k -> msgsAll[k].orEmpty().onEach { srcOf[it.id] = k } }.sortedBy { it.ts }
    fun sk(x: Message) = srcOf[x.id] ?: key
    var text by remember { mutableStateOf(Ui.drafts[key] ?: "") }
    SideEffect { Ui.chatKey = key }
    DisposableEffect(key) { onDispose { if (text.isNotBlank()) Ui.drafts[key] = text else Ui.drafts.remove(key) } }
    var attach by remember { mutableStateOf(false) }
    var burst by remember { mutableStateOf<String?>(null) }
    var callDlg by remember { mutableStateOf(false) }
    if (callDlg) CallDialog(key) { callDlg = false }
    var stickers by remember { mutableStateOf(false) }
    var infoMsg by remember { mutableStateOf<Message?>(null) }
    var previewAt by remember { mutableStateOf<Int?>(null) }
    infoMsg?.let { im ->
        val (d, r) = Native.receiptTimes[im.id] ?: (0L to 0L)
        val f = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault())
        fun t(x: Long, known: Boolean) = if (x > 0) f.format(java.util.Date(x)) else if (known) "✓" else "—"
        AlertDialog(onDismissRequest = { infoMsg = null }, confirmButton = { TextButton({ infoMsg = null }) { Text(L("Close")) } }, title = { Text(L("Message info")) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row { Ticks(false, Color.Gray); Spacer(Modifier.width(10.dp)); Text(L("Sent") + ": " + t(im.ts, true)) }
                Row { Ticks(true, Color(0xFF6B6B70)); Spacer(Modifier.width(10.dp)); Text(L("Delivered") + ": " + t(d, im.delivered)) }
                Row { Ticks(true, Color.White); Spacer(Modifier.width(10.dp)); Text(L("Read") + ": " + t(r, im.seen)) }
            }
        })
    }
    burst?.let { EmojiBurst(it) { burst = null } }
    var emojis by remember { mutableStateOf(false) }
    var schedule by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Message?>(null) }
    var reply by remember { mutableStateOf<Message?>(null) }
    var editing by remember { mutableStateOf<Message?>(null) }
    var pending by remember { mutableStateOf(listOf<Pair<Uri, String?>>()) }
    var hd by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf<String?>(null) }
    var recording by remember { mutableStateOf<MediaRecorder?>(null) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val firstUnread = remember(key) { chat?.unread ?: 0 }
    var replied by remember(key) { mutableStateOf(false) }
    val camFile = remember { File(Engine.mediaDir(), "camera_${System.currentTimeMillis()}.jpg") }
    val recFile = remember { File(Engine.mediaDir(), "voice_${System.currentTimeMillis()}.ogg") }

    DisposableEffect(key) {
        Engine.visibleChat = key
        Engine.openChat(key)
        if (!bubble) Notifier.cancel(key)
        Store.linked(key).forEach { k ->
            if (k != key) { Engine.openChat(k); Engine.closeChat(k) }
            Store.editMeta(k) { it.copy(markedUnread = false) }
            Store.setChatField(k) { it.copy(unread = 0) }
        }
        onDispose {
            Engine.visibleChat = null
            Voice.stop()
            Store.editMeta(key) { it.copy(lastSeenMsg = Store.messages.value[key]?.lastOrNull()?.id ?: it.lastSeenMsg) }
            Engine.closeChat(key)
            if (!quick && !bubble) app.booper.engine.AutoArchive.onLeave(key, replied)
        }
    }
    LaunchedEffect(msgs.size) { if (list.firstVisibleItemIndex < 3) list.animateScrollToItem(0) }
    LaunchedEffect(list.canScrollForward, msgs.size) { if (!list.canScrollForward && msgs.size >= 20) Engine.loadMore(key) }

    fun queue(uri: Uri, mime: String? = null) { pending = pending + (uri to mime) }
    fun sendBytes(uri: Uri, forcedMime: String? = null, caption: String = text.trim()) = scope.launch {
        val cr = ctx.contentResolver
        val mime = forcedMime ?: cr.getType(uri) ?: "application/octet-stream"
        var bytes = withContext(Dispatchers.IO) { cr.openInputStream(uri)?.use { it.readBytes() } } ?: return@launch
        var outMime = mime
        if (!hd && mime.startsWith("image/") && !mime.contains("gif")) {
            // SD: shrink to 1280px JPEG
            withContext(Dispatchers.IO) {
                runCatching {
                    val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                    var ss = 1; while (maxOf(o.outWidth, o.outHeight) / (ss * 2) >= 1280) ss *= 2
                    val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = ss })
                    val k = 1280f / maxOf(bmp.width, bmp.height)
                    val sm = if (k < 1f) android.graphics.Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true) else bmp
                    val os = java.io.ByteArrayOutputStream(); sm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 78, os)
                    if (os.size() < bytes.size) { bytes = os.toByteArray(); outMime = "image/jpeg" }
                }
            }
        }
        if (bytes.size > 90 * 1024 * 1024) { Toast.makeText(ctx, L("File too large"), Toast.LENGTH_SHORT).show(); return@launch }
        val name = displayName(ctx, uri)
        Engine.sendFile(key, name, outMime, bytes, caption); replied = true
    }
    LaunchedEffect(key) {
        // content shared into Booper from another app
        Ui.share?.let { sh ->
            Ui.share = null
            if (sh.text.isNotBlank()) Engine.send(key, sh.text)
            sh.uris.forEach { u -> sendBytes(u, null) }
        }
    }
    var locSheet by remember { mutableStateOf(false) }
    var pendingLive by remember { mutableStateOf<Boolean?>(null) }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val live = pendingLive; pendingLive = null
        if (live != null && r.values.any { it }) Native.shareLocation(key, live) else if (live != null) Toast.makeText(ctx, L("Location unavailable (allow location permission)"), Toast.LENGTH_SHORT).show()
    }
    if (locSheet) AlertDialog(onDismissRequest = { locSheet = false }, title = { Text(L("Location")) }, text = { Text(L("Share your location")) },
        confirmButton = { TextButton({ locSheet = false; pendingLive = true; locPerm.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)) }) { Text(L("Live (15 min)")) } },
        dismissButton = { TextButton({ locSheet = false; pendingLive = false; locPerm.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)) }) { Text(L("Current location")) } })
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { l ->
        if (l.isNotEmpty()) {
            // skip pictures that cannot be opened (broken files, unsupported formats) instead of queueing a black preview
            val good = l.filter { u ->
                val t = ctx.contentResolver.getType(u) ?: ""
                if (!t.startsWith("image/")) true
                else runCatching { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }; o.outWidth > 0 }.getOrDefault(false)
            }
            if (good.size < l.size) Toast.makeText(ctx, "${l.size - good.size} " + L("pictures could not be opened and were skipped"), Toast.LENGTH_LONG).show()
            if (good.isNotEmpty()) { val first = pending.size; good.forEach { queue(it) }; previewAt = first }
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> l.forEach { u -> queue(u, "doc:" + (ctx.contentResolver.getType(u) ?: "application/octet-stream")) } }
    val camUri = remember { FileProvider.getUriForFile(ctx, "app.booper.files", camFile) }
    val takePic = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) { queue(camUri, "image/jpeg"); previewAt = pending.size - 1 } }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) takePic.launch(camUri) }
    fun camera() {
        attach = false
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) takePic.launch(camUri) else camPerm.launch(Manifest.permission.CAMERA)
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun toggleRecord() {
        val r = recording
        if (r != null) {
            runCatching { r.stop() }; r.release(); recording = null
            if (recFile.length() > 1000) Engine.sendFile(key, "voice.ogg", "audio/ogg; codecs=opus", recFile.readBytes(), "")
            return
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { micPerm.launch(Manifest.permission.RECORD_AUDIO); return }
        runCatching {
            val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            if (Build.VERSION.SDK_INT >= 29) { rec.setOutputFormat(MediaRecorder.OutputFormat.OGG); rec.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS) }
            else { rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC) }
            rec.setAudioSamplingRate(48000); rec.setAudioEncodingBitRate(32000)
            rec.setOutputFile(recFile.absolutePath); rec.prepare(); rec.start(); recording = rec
        }.onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_SHORT).show() }
    }

    fun send() {
        val t = text.trim()
        editing?.let { em -> if (t.isNotEmpty()) Native.editMsg(sk(em), em.id, t); editing = null; text = ""; return }
        if (pending.isNotEmpty()) {
            pending.forEachIndexed { i, (u, m) -> sendBytes(u, m, if (i == 0) t else "") }
            pending = emptyList(); text = ""; reply = null; return
        }
        if (t.isEmpty()) return
        val limit = acc?.network?.textLimit ?: 20000
        if (t.length > limit && acc?.network?.kind != Kind.AI) {
            if (s.longAsFile && acc?.network != Network.INSTAGRAM) {
                Engine.sendFile(key, "message.txt", "text/plain", t.toByteArray(), t.take(80) + "…")
                Toast.makeText(ctx, L("Too long for this network — sent as a .txt file"), Toast.LENGTH_SHORT).show()
            } else t.chunked(limit).forEach { Engine.send(key, it) }
            text = ""; reply = null; return
        }
        Engine.send(key, t, reply?.takeIf { sk(it) == key }?.id ?: ""); replied = true
        text = ""; reply = null; Ui.drafts.remove(key)
    }

    val focus = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    var entered by remember { mutableStateOf(!quick) }
    LaunchedEffect(Unit) { entered = true; if (quick) { kotlinx.coroutines.delay(250); runCatching { focus.requestFocus(); kb?.show() } } }
    val enter by animateFloatAsState(if (entered) 1f else 0f, tween(380, easing = FastOutSlowInEasing), label = "enter")
    val wall = if (s.chatWallpaper != 0L) s.chatWallpaper.color() else MaterialTheme.colorScheme.background
    val wallImg = remember(s.wallpaperImage) { s.wallpaperImage.takeIf { it.isNotBlank() }?.let { File(ctx.filesDir, it) }?.takeIf { it.exists() } }
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = enter; translationY = (1f - enter) * 90f }.background(if (quick) Color.Black.copy(alpha = 0.92f) else wall)
        .let { if (wallImg != null && !quick) it.paint(coil.compose.rememberAsyncImagePainter(wallImg), contentScale = ContentScale.Crop) else it }.statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!quick) IconButton(onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, Modifier.size(28.dp)) } else Spacer(Modifier.width(48.dp))
            if (search != null) {
                TextField(search!!, { search = it }, Modifier.weight(1f), placeholder = { Text(L("Search in chat")) }, singleLine = true,
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent))
                IconButton({ search = null }) { Icon(Icons.Outlined.Close, null) }
            } else {
                Row(Modifier.weight(1f).clickable { if (!quick) Nav.push(Screen.ChatInfo(key)) }, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (quick) Arrangement.Center else Arrangement.Start) {
                    Avatar(if (mv >= 0) chat?.avatarSrc() else null, chat?.name() ?: "", 38.dp, badge = false)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(chat?.name()?.let { app.booper.engine.Contacts.name(it) } ?: L("Chat"), fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (Native.typingNow.containsKey(key)) Text(L("typing…"), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (quick) IconButton(onClose) { Icon(Icons.Outlined.Close, null, Modifier.size(24.dp)) }
                else {
                    IconButton({ callDlg = true }) { Icon(Icons.Outlined.Call, null, Modifier.size(22.dp)) }
                    IconButton({ Nav.push(Screen.ChatInfo(key)) }) { Icon(Icons.Outlined.Info, null, Modifier.size(22.dp)) }
                }
            }
        }
        val shown = if (search.isNullOrBlank()) msgs else msgs.filter { it.text.contains(search!!, true) }
        val rev = shown.asReversed()
        // "New" sits above the oldest unread *incoming* message; never on my own messages, and gone once I've replied
        val newDividerAt = remember(firstUnread, rev.size) {
            if (firstUnread <= 0 || rev.firstOrNull()?.out != false) null
            else {
                var n = 0; var at: String? = null
                for (x in rev) { if (x.out) break; n++; at = x.id; if (n >= firstUnread) break }
                at
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().vScrollbar(list).let { if (quick) it else it.bgAnimation(s.bgAnim) }, state = list, reverseLayout = true, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
            if (Native.typingNow.containsKey(key)) item(key = "typing") {
                Box(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(18.dp)).background(s.bubbleIn.color()).padding(horizontal = 16.dp, vertical = 13.dp)) { TypingDots(s.bubbleInText.color().copy(alpha = 0.8f)) }
            }
            val keyed = rev.let { l -> val seen = HashMap<String, Int>(); l.map { x -> val c = (seen[x.id] ?: 0) + 1; seen[x.id] = c; x.id + "#" + c } }
            itemsIndexed(rev, key = { i, _ -> keyed[i] }) { i, msg ->
                val older = rev.getOrNull(i + 1)
                val grouped = older != null && older.out == msg.out && older.sender == msg.sender && (msg.ts - older.ts) < 5 * 60_000
                val fresh = remember { msg.out && i == 0 && System.currentTimeMillis() - msg.ts < 2500 }
                val pop = remember { androidx.compose.animation.core.Animatable(if (fresh) 0f else 1f) }
                LaunchedEffect(Unit) { if (fresh) pop.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
                Box(Modifier.graphicsLayer { alpha = pop.value; translationY = (1f - pop.value) * 70.dp.toPx(); val sc = 0.88f + 0.12f * pop.value; scaleX = sc; scaleY = sc; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f) }
                    .animateItem(fadeInSpec = tween(320), fadeOutSpec = tween(180), placementSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))) { Bubble(msg, m, s, grouped, rev.getOrNull(i - 1).let { nw -> nw == null || nw.out != msg.out || nw.sender != msg.sender || (nw.ts - msg.ts) >= 5 * 60_000 }, chat?.group == true, msg.id in m.bookmarks, quick, mv, onLong = { selected = msg }, onReply = { reply = msg }, net = Store.account(sk(msg).substringBefore('|'))?.network) }
                if (msg.id == newDividerAt) NewDivider()
                if (s.timeSeparators && msg.date.isNotBlank() && (older == null || older.date != msg.date)) DateHeader(dateLabel(msg.date))
                if (links.size > 1 && (older == null || sk(older) != sk(msg))) Store.account(sk(msg).substringBefore('|'))?.let { a ->
                    Text(a.network.title + " · " + a.name, Modifier.fillMaxWidth().padding(vertical = 6.dp), fontSize = 11.sp, color = Color.Gray, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            if (msgs.isEmpty()) item {
                Text(if (acc?.loggedIn == true || acc?.network?.kind == Kind.AI) L("No messages yet") else L("Account not connected"),
                    Modifier.fillMaxWidth().padding(40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (pending.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(pending.size) { i ->
                Box(Modifier.size(74.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E)).clickable { previewAt = i }) {
                    val pm = pending[i].second ?: ctx.contentResolver.getType(pending[i].first) ?: ""
                    if (pm.startsWith("image/") || pm.startsWith("video/")) AsyncImage(pending[i].first, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Description, null, Modifier.size(24.dp), tint = Color.White)
                        Text(displayName(ctx, pending[i].first), fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f)).clickable { pending = pending.filterIndexed { j, _ -> j != i } }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Close, null, Modifier.size(14.dp), tint = Color.White)
                    }
                }
            }
        }
        previewAt?.let { start ->
            if (pending.isEmpty()) previewAt = null
            else androidx.compose.ui.window.Dialog({ pending = pending.filter { it.first != camUri }; camFile.delete(); previewAt = null }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
                val pager = androidx.compose.foundation.pager.rememberPagerState(start.coerceIn(0, pending.size - 1)) { pending.size }
                Column(Modifier.fillMaxSize().background(Color.Black)) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ pending = pending.filter { it.first != camUri }; camFile.delete(); previewAt = null }) { Icon(Icons.Outlined.Close, null, tint = Color.White) }
                        Text("${pager.currentPage + 1} / ${pending.size}", color = Color.White, modifier = Modifier.weight(1f).padding(start = 6.dp), fontSize = 18.sp)
                        IconButton({ val k = pager.currentPage; pending = pending.filterIndexed { j, _ -> j != k }; if (pending.isEmpty()) previewAt = null }) { Icon(Icons.Outlined.Delete, null, tint = Color.White) }
                    }
                    androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { p ->
                        val (u, mm) = pending.getOrNull(p) ?: return@HorizontalPager
                        val pm = mm ?: ctx.contentResolver.getType(u) ?: ""
                        if (!pm.startsWith("doc:") && (pm.startsWith("image/") || pm.startsWith("video/"))) AsyncImage(u, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Outlined.Description, null, Modifier.size(64.dp), tint = Color.White); Text(displayName(ctx, u), color = Color.White, modifier = Modifier.padding(12.dp))
                            if (pm.startsWith("doc:")) Text(L("Sent as file"), color = Color(0xFFAAAAAA), fontSize = 13.sp)
                        }
                    }
                    if (pending.size > 1) LazyRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(pending.size) { i ->
                            Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C1C1E)).border(if (i == pager.currentPage) 2.dp else 0.dp, Color.White, RoundedCornerShape(10.dp))
                                .clickable { scope.launch { pager.animateScrollToPage(i) } }) {
                                val pm = pending[i].second ?: ctx.contentResolver.getType(pending[i].first) ?: ""
                                if (!pm.startsWith("doc:") && (pm.startsWith("image/") || pm.startsWith("video/"))) AsyncImage(pending[i].first, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Icon(Icons.Outlined.Description, null, Modifier.align(Alignment.Center), tint = Color.White)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (hd) "HD" else "SD", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF2A2A2A)).clickable { hd = !hd }.padding(horizontal = 18.dp, vertical = 14.dp))
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.size(48.dp).clip(CircleShape).background(if (Ui.viewOnce) Color.White else Color(0xFF2A2A2A)).clickable { Ui.viewOnce = !Ui.viewOnce }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Visibility, null, tint = if (Ui.viewOnce) Color.Black else Color.White)
                        }
                        Spacer(Modifier.width(6.dp))
                        TextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text(L("Add a caption")) }, maxLines = 4,
                            colors = TextFieldDefaults.colors(focusedContainerColor = Color(0xFF1C1C1E), unfocusedContainerColor = Color(0xFF1C1C1E), focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                            shape = RoundedCornerShape(22.dp))
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White).clickable { previewAt = null; send() }, contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Outlined.Send, null, tint = Color.Black, modifier = Modifier.size(28.dp))
                        }
                    }
                }
            }
        }
        if (links.size > 1) {
            var viaMenu by remember { mutableStateOf(false) }
            Box(Modifier.padding(start = 16.dp, top = 4.dp)) {
                Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF1C1C1E)).clickable { viaMenu = true }.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(L("Send to") + " " + (chat?.name() ?: "") + " · " + (acc?.network?.title ?: ""), fontSize = 12.sp, color = Color.White)
                    Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(16.dp), tint = Color.White)
                }
                DropdownMenu(viaMenu, { viaMenu = false }, containerColor = Color.Black, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)), shadowElevation = 0.dp, tonalElevation = 0.dp) {
                    links.forEach { k ->
                        val a = Store.account(k.substringBefore('|'))
                        DropdownMenuItem(text = { Text((Store.chat(k)?.name() ?: "") + " · " + (a?.network?.title ?: "") + " (" + (a?.name ?: "") + ")", fontWeight = if (k == key) FontWeight.Bold else FontWeight.Normal) },
                            onClick = { viaMenu = false; onVia(k) })
                    }
                }
            }
        }
        reply?.let { r ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(16.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Outlined.Reply, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(r.text.ifBlank { L("Photo") }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton({ reply = null }, Modifier.size(28.dp)) { Icon(Icons.Outlined.Close, null) }
            }
        }
        Row(Modifier.fillMaxWidth().let { if (!attach && !emojis) it.navigationBarsPadding() else it }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(if (attach) Color.White else Color.Transparent).clickable { attach = !attach; emojis = false; stickers = false }, contentAlignment = Alignment.Center) {
                Icon(if (attach) Icons.Outlined.Close else Icons.Outlined.Add, null, Modifier.size(24.dp), tint = if (attach) Color.Black else MaterialTheme.colorScheme.onSurface)
            }
            if (recording != null) {
                Text("● " + L("Recording… tap stop to send"), Modifier.weight(1f).padding(start = 12.dp), color = Color(0xFFFF5A5A), fontSize = 17.sp)
            } else TextField(text, { text = it; Native.typing(key, it.isNotBlank()) }, Modifier.weight(1f).heightIn(max = 170.dp).focusRequester(focus),
                placeholder = { Text(L("Send a %s message").format(acc?.network?.title ?: ""), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp) },
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                maxLines = 6,
                keyboardOptions = KeyboardOptions(imeAction = if (s.enterToSend) ImeAction.Send else ImeAction.Default),
                keyboardActions = KeyboardActions(onSend = { send() }))
            if (text.isBlank() && pending.isEmpty()) {
                if (s.cameraButton && recording == null) IconButton({ camera() }) { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(22.dp)) }
                IconButton({ toggleRecord() }) { Icon(if (recording != null) Icons.Outlined.Stop else Icons.Outlined.Mic, null, Modifier.size(22.dp)) }
                if (s.archiveInComposer && !quick) IconButton({ Store.editMeta(key) { it.copy(archived = true) }; onClose() }) { Icon(Icons.Outlined.Archive, null) }
            } else {
                SendButton(s.sendStyle, onLong = { schedule = true }) { send() }
            }
        }
        if (attach) LazyRow(Modifier.navigationBarsPadding().padding(bottom = 14.dp), contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item { AttachBtn(Icons.Outlined.CameraAlt, L("Camera")) { camera() } }
            item { AttachBtn(Icons.Outlined.PhotoLibrary, L("Gallery")) { attach = false; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) } }
            item { AttachBtn(Icons.Outlined.ContentPaste, L("Paste")) {
                attach = false
                val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val it0 = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
                val u = it0?.uri
                if (u != null) queue(u, ctx.contentResolver.getType(u)) else if (!it0?.text.isNullOrBlank()) text += it0!!.text
                else Toast.makeText(ctx, L("Clipboard is empty"), Toast.LENGTH_SHORT).show()
            } }
            item { AttachBtn(Icons.Outlined.Folder, L("Files")) { attach = false; pickFile.launch(arrayOf("*/*")) } }
            item { AttachBtn(Icons.Outlined.EmojiEmotions, L("Emojis")) { attach = false; emojis = true } }
            item { AttachBtn(Icons.Outlined.StickyNote2, L("Stickers")) { attach = false; stickers = true } }
            item { AttachBtn(Icons.Outlined.LocationOn, L("Location")) { attach = false; locSheet = true } }
        }
        if (attach) RecentMedia { uri, mime -> attach = false; queue(uri, mime) }
        if (stickers) Box(Modifier.navigationBarsPadding()) { StickerPanel(key) { stickers = false } }
        if (emojis) LazyRow(Modifier.navigationBarsPadding().padding(bottom = 10.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
            items(emojiSet) { e -> Text(e, fontSize = 30.sp, modifier = Modifier.clip(CircleShape).clickable { text += e }.padding(8.dp)) }
        }
    }

    selected?.let { msg ->
        val clip = LocalClipboardManager.current
        var delMenu by remember(msg.id) { mutableStateOf(false) }
        var morePick by remember(msg.id) { mutableStateOf(false) }
        val close = { selected = null }
        androidx.compose.ui.window.Dialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            // Beeper-style: blurred backdrop, the message, a compact reaction pill and a narrow menu on the message's side
            val dv = androidx.compose.ui.platform.LocalView.current
            SideEffect {
                (dv.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { w ->
                    w.setDimAmount(0f)
                    if (Build.VERSION.SDK_INT >= 31) { w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND); w.attributes = w.attributes.apply { blurBehindRadius = 60 } }
                }
            }
            val side = if (msg.out) Alignment.End else Alignment.Start
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { close() }, contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalAlignment = side) {
                    val pm = msg.media.firstOrNull { it.type == "image" || it.type == "video" || it.type == "sticker" }
                    if (pm != null) Box(Modifier.widthIn(max = 330.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, Color(0xFF3A3A3C), RoundedCornerShape(22.dp))
                        .clickable { if (pm.type == "video") { close(); openVideo(ctx, pm.src) } else { close(); Nav.push(Screen.MediaView(pm.src)) } }) {
                        val model = mediaModel(pm.src)
                        if (model != null) AsyncImage(model, null, Modifier.widthIn(max = 330.dp).heightIn(max = 380.dp), contentScale = ContentScale.Fit)
                        if (pm.type == "video") Box(Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(36.dp))
                        }
                    }
                    if (msg.text.isNotBlank() || pm == null) Box(Modifier.padding(top = if (pm != null) 6.dp else 0.dp).widthIn(max = 330.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black).border(1.dp, Color(0xFF3A3A3C), RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 9.dp)) {
                        Text(msg.text.ifBlank { if (msg.media.isNotEmpty()) L("Attachment") else "" }, maxLines = 8, overflow = TextOverflow.Ellipsis, fontSize = s.msgFontSize.sp, lineHeight = (s.msgFontSize * 1.25f).sp, color = Color.White)
                    }
                    Text(listOf(if (msg.date.isNotBlank()) dateLabel(msg.date) else "", msg.time).filter { it.isNotBlank() }.joinToString(" "), Modifier.padding(horizontal = 6.dp, vertical = 4.dp), fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f), letterSpacing = 0.3.sp)
                    Row(Modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black).padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf("❤️", "😂", "👍", "😮", "😢", "🙏").forEach { e ->
                            Text(e, fontSize = 22.sp, modifier = Modifier.clip(CircleShape).clickable { Engine.react(sk(msg), msg.id, e); burst = e; close() }.padding(horizontal = 5.dp, vertical = 4.dp))
                        }
                        Box(Modifier.padding(horizontal = 4.dp).size(28.dp).clip(CircleShape).clickable { morePick = !morePick }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.AddCircleOutline, null, Modifier.size(24.dp), tint = Color.White)
                        }
                    }
                    if (morePick) LazyRow(Modifier.padding(top = 6.dp).widthIn(max = 330.dp).clip(RoundedCornerShape(24.dp)).background(Color.Black).padding(horizontal = 6.dp, vertical = 3.dp)) {
                        items(emojiSet) { e -> Text(e, fontSize = 22.sp, modifier = Modifier.clip(CircleShape).clickable { Engine.react(sk(msg), msg.id, e); burst = e; close() }.padding(horizontal = 5.dp, vertical = 4.dp)) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.width(218.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black).padding(vertical = 6.dp)) {
                        val native = acc?.network?.kind == Kind.NATIVE
                        val canDelAll = native && msg.out && acc?.network != Network.INSTAGRAM
                        if (delMenu) {
                            if (canDelAll) PopRow(Icons.Outlined.Delete, L("Delete for everyone"), danger = true) { Native.deleteMsg(sk(msg), msg.id, true); close() }
                            PopRow(Icons.Outlined.DeleteOutline, L("Delete for me"), danger = true) { Native.deleteMsg(sk(msg), msg.id, false); close() }
                            PopRow(Icons.Outlined.Close, L("Cancel")) { delMenu = false }
                        } else {
                            PopRow(Icons.AutoMirrored.Outlined.Reply, L("Reply")) { reply = msg; close() }
                            if (msg.out && native && acc?.network != Network.INSTAGRAM && msg.text.isNotBlank()) PopRow(Icons.Outlined.Edit, L("Edit")) { editing = msg; text = msg.text; close() }
                            if (msg.text.isNotBlank()) PopRow(Icons.Outlined.ContentCopy, L("Copy")) { clip.setText(AnnotatedString(msg.text)); close() }
                            PopRow(Icons.AutoMirrored.Outlined.Forward, L("Forward")) { Ui.share = ShareData(msg.text, emptyList()); close(); onClose() }
                            PopRow(Icons.Outlined.Delete, L("Delete"), danger = true) { delMenu = true }
                            PopRow(Icons.Outlined.MarkChatUnread, L("Mark as Unread")) { Store.editMeta(key) { it.copy(markedUnread = true) }; close(); onClose() }
                            msg.media.firstOrNull { it.type == "sticker" }?.let { st -> PopRow(Icons.Outlined.StarBorder, L("Save sticker")) {
                                val f = Engine.mediaFile(st.src)
                                if (f != null) { runCatching { f.copyTo(java.io.File(Engine.stickerDir(), "sv_" + f.name.substringAfterLast('/').let { n -> if (n.endsWith(".webp")) n else "$n.webp" }), overwrite = true) }; Toast.makeText(ctx, L("Sticker saved"), Toast.LENGTH_SHORT).show() }
                                else Toast.makeText(ctx, L("Download the sticker first"), Toast.LENGTH_SHORT).show()
                                close()
                            } }
                            PopRow(if (msg.id in m.bookmarks) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, if (msg.id in m.bookmarks) L("Remove bookmark") else L("Bookmark")) {
                                Store.editMeta(key) { if (msg.id in it.bookmarks) it.copy(bookmarks = it.bookmarks - msg.id) else it.copy(bookmarks = it.bookmarks + msg.id) }; close()
                            }
                            if (msg.out) PopRow(Icons.Outlined.Info, L("Info")) { infoMsg = msg; close() }
                            PopRow(Icons.Outlined.Share, L("Share")) { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg.text), null)); close() }
                        }
                    }
                }
            }
        }
    }
    if (schedule) TimePickDialog(L("Send later"), { schedule = false }) { t ->
        val sc = Scheduled(UUID.randomUUID().toString().take(8), key, text.trim(), t)
        Store.schedule(sc); Notifier.alarm(t, ActionReceiver.SEND_LATER, sc.id, sc.id.hashCode()); text = ""
        Toast.makeText(ctx, L("Scheduled"), Toast.LENGTH_SHORT).show()
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun SendButton(style: Int, onLong: () -> Unit = {}, onClick: () -> Unit) {
    val hap = androidx.compose.ui.platform.LocalHapticFeedback.current
    val m = Modifier.combinedClickable(onClick = onClick, onLongClick = { hap.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onLong() })
    if (style == 2) Box(Modifier.size(42.dp).clip(CircleShape).then(m), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ArrowUpward, null, tint = MaterialTheme.colorScheme.primary) }
    else Box(Modifier.padding(start = 4.dp).size(42.dp).clip(CircleShape).background(if (style == 1) MaterialTheme.colorScheme.primary else Color.White).then(m),
        contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ArrowUpward, null, Modifier.size(22.dp), tint = if (style == 1) MaterialTheme.colorScheme.onPrimary else Color.Black) }
}

@Composable
private fun AttachBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(22.dp)); Spacer(Modifier.height(4.dp)); Text(label, fontSize = 11.sp)
    }
}

@Composable
private fun NewDivider() {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
        Text(L("New"), Modifier.padding(horizontal = 18.dp), fontWeight = FontWeight.Bold, fontSize = 17.sp)
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun DateHeader(t: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) { Text(t, fontSize = 16.sp, letterSpacing = 0.5.sp) }
}

private fun bubbleShape(out: Boolean, r: Int, tails: Boolean, grouped: Boolean): Shape =
    if (!tails || grouped) RoundedCornerShape(r.dp)
    else if (out) RoundedCornerShape(r.dp, r.dp, 6.dp, r.dp) else RoundedCornerShape(r.dp, r.dp, r.dp, 6.dp)

/** Dark-theme outgoing bubble colour of each network's own app. */
private fun nativeBubble(n: Network): Long = when (n) {
    Network.WHATSAPP -> 0xFF005C4B; Network.TELEGRAM -> 0xFF2B5278; Network.INSTAGRAM -> 0xFF6E3AF0
    Network.MESSENGER -> 0xFF0A7CFF; Network.DISCORD -> 0xFF4752C4; Network.TIKTOK -> 0xFFD8264A
    else -> n.color
}

private val urlRe = Regex("""https?://[^\s]+""")
private val linkRe = Regex("""(https?://|www\.)[^\s]+|(?<![\w@])(chat\.whatsapp\.com|t\.me|wa\.me)/[^\s]+""")

/** Text with tappable links (opens in the browser / the right app, invite links join inside Booper). */
@Composable
fun linkified(t: String): androidx.compose.ui.text.AnnotatedString {
    val col = MaterialTheme.colorScheme.primary
    return remember(t, col) {
        androidx.compose.ui.text.buildAnnotatedString {
            var i = 0
            linkRe.findAll(t).forEach { mt ->
                append(t.substring(i, mt.range.first))
                val raw = mt.value.trimEnd('.', ',', ')', '!', '?', ';', ':')
                val url = if (raw.startsWith("http")) raw else "https://$raw"
                withLink(androidx.compose.ui.text.LinkAnnotation.Clickable(url, androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = col, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))) {
                    if (inviteNetwork(url) != null) Ui.joinLink = url
                    else runCatching { Engine.appContext().startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) { append(raw) }
                append(mt.value.substring(raw.length))
                i = mt.range.last + 1
            }
            append(t.substring(i))
        }
    }
}

@Composable
private fun Bubble(msg: Message, m: ChatMeta, s: Settings, grouped: Boolean, lastOfRun: Boolean, group: Boolean, bookmarked: Boolean, quick: Boolean, mv: Int,
                   onLong: () -> Unit, onReply: () -> Unit, net: Network? = null) {
    val hap = LocalHapticFeedback.current
    val bg = if (msg.out) (if (m.bubbleColor != 0L) m.bubbleColor else if (s.nativeColors && net != null) nativeBubble(net) else s.bubbleOut).color() else s.bubbleIn.color()
    val fg = if (msg.out) s.bubbleOutText.color() else s.bubbleInText.color()
    val shape = bubbleShape(msg.out, s.bubbleRadius, s.bubbleTails, grouped)
    val obscure = s.obscureAll || m.obscure
    var reveal by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val ctx = LocalContext.current
    val gIn = group && !msg.out
    Box(Modifier.fillMaxWidth()) {
    val p = (kotlin.math.abs(drag) / 300f).coerceIn(0f, 1f)
    if (p > 0.05f) Icon(Icons.AutoMirrored.Outlined.Reply, null, Modifier.align(if (msg.out) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 14.dp)
        .size((14 + 12 * p).dp).graphicsLayer { alpha = p; scaleX = 0.6f + 0.4f * p; scaleY = 0.6f + 0.4f * p }, tint = if (p >= 1f) Color.White else Color.Gray)
    if (gIn && !grouped) {
        val nm = msg.sender.takeIf { it.isNotBlank() && !app.booper.engine.Contacts.isLid(it) } ?: "?"
        Box(Modifier.padding(start = 6.dp, top = 14.dp).size(28.dp).clip(CircleShape).background(Color.Black).border(1.dp, nameColor(nm).copy(alpha = 0.8f), CircleShape), contentAlignment = Alignment.Center) {
            Text(nm.trimStart('~', '+', ' ').take(1).uppercase().ifBlank { "?" }, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
            Native.senderAvatars[nm]?.let { AsyncImage(it, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop) }
        }
    }
    Column(Modifier.fillMaxWidth().padding(start = if (gIn) 40.dp else 0.dp).padding(top = if (grouped) 2.dp else 6.dp)
        .offset { IntOffset(drag.roundToInt(), 0) }
        .let { mod ->
            if (s.swipeReply) mod.pointerInput(msg.id) {
                detectHorizontalDragGestures(onDragEnd = { if (kotlin.math.abs(drag) > 300f) { if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); onReply() }; drag = 0f },
                    onDragCancel = { drag = 0f }) { _, d -> drag = (drag + d * 0.5f).coerceIn(if (msg.out) -320f else 0f, if (msg.out) 0f else 320f) }
            } else mod
        },
        horizontalAlignment = if (msg.out) Alignment.End else Alignment.Start) {
        if (group && !msg.out && !grouped && msg.sender.isNotBlank() && !app.booper.engine.Contacts.isLid(msg.sender))
            Text(msg.sender, fontSize = 14.sp, color = nameColor(msg.sender), modifier = Modifier.padding(start = 16.dp, bottom = 3.dp), fontWeight = FontWeight.SemiBold)
        if (msg.quoted.isNotBlank() && msg.text.isBlank()) Text(msg.quoted, fontSize = 14.sp, maxLines = 2, color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp).widthIn(max = 300.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(10.dp))
        val upl = msg.id.startsWith("pending_") && !msg.text.startsWith("⚠")
        Box(contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = if (msg.out) Alignment.End else Alignment.Start) {
        msg.media.forEach { md ->
            if (md.type == "audio") VoiceBubble(msg.id, md.src, md.dur, bg, fg, shape, onLong)
            else if (md.type == "file") FileCard(md, bg, fg, shape, onLong)
            else {
                val model = mediaModel(md.src)
                Box(Modifier.padding(vertical = 2.dp).widthIn(max = 300.dp).clip(RoundedCornerShape(s.bubbleRadius.dp))
                    .combinedClickable(onClick = {
                        if (obscure && !reveal) { reveal = true }
                        else if (md.type == "video") { openVideo(ctx, md.src.replace(".thumb.jpg", ".mp4")) }
                        else { Nav.push(Screen.MediaView(md.src)) }
                    }, onLongClick = onLong)) {
                    if (model != null && mv >= 0) AsyncImage(model, null, Modifier.widthIn(max = 300.dp).heightIn(max = if (md.type == "sticker") 170.dp else 440.dp)
                        .let { if (obscure && !reveal && Build.VERSION.SDK_INT >= 31) it.blur(24.dp) else it }, contentScale = ContentScale.Fit)
                    else Row(Modifier.background(MaterialTheme.colorScheme.surfaceVariant).clickable {
                        Native.downloadMedia(Ui.chatKey, md.src)
                    }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        // pictures and stickers fetch themselves when they scroll into view (no toast); the preview replaces this chip when ready
                        var asked by remember(md.src) { mutableStateOf(false) }
                        LaunchedEffect(md.src, mv) { if (!asked && md.type != "video" && s.autoPhotos && !md.src.startsWith("bm:pending_")) { asked = true; Native.downloadMedia(Ui.chatKey, md.src) } }
                        if (asked) androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Icon(Icons.Outlined.Download, null, Modifier.size(24.dp))
                        Text(when (md.type) { "video" -> L("Video"); "sticker" -> L("Sticker"); else -> L("Photo") }, Modifier.padding(start = 10.dp), fontSize = 15.sp)
                    }
                    if (md.type == "video") Box(Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                }
            }
        }
        }
        if (upl) Box(Modifier.size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f)).clickable { Native.cancelUpload(Ui.chatKey, msg.id) }, contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(48.dp), color = Color.White, strokeWidth = 3.dp)
            Icon(Icons.Outlined.Close, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        }
        if (msg.text.isNotBlank()) {
            val url = if (s.linkPreviews) urlRe.find(msg.text)?.value else null
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.widthIn(max = 330.dp).clip(shape).background(bg).let { if (s.bubbleBorder) it.border(0.8.dp, Color.White.copy(alpha = 0.28f), shape) else it }
                    .combinedClickable(onClick = { if (obscure) reveal = !reveal }, onLongClick = { if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); onLong() })) {
                    if (msg.quoted.isNotBlank()) {
                        // the replied-to message sits inside the bubble; mine is labelled "You"
                        val mine = remember(msg.quoted) { Store.messages.value[Ui.chatKey].orEmpty().any { it.out && it.text.trim() == msg.quoted.trim() } }
                        Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text(if (mine) L("You") else (msg.sender.ifBlank { L("Reply") }), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = fg.copy(alpha = 0.8f))
                            Text(msg.quoted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = fg.copy(alpha = 0.9f))
                        }
                    }
                    if (url != null) LinkCard(url)
                    var expanded by remember(msg.id) { mutableStateOf(false) }
                    var overflow by remember(msg.id) { mutableStateOf(false) }
                    val maxL = if (expanded || s.collapseLines <= 0) Int.MAX_VALUE else s.collapseLines
                    Text(if (obscure && !reveal) androidx.compose.ui.text.AnnotatedString(msg.text) else linkified(msg.text), color = fg, fontSize = s.msgFontSize.sp, lineHeight = (s.msgFontSize * 1.25f).sp, maxLines = maxL, overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow || (it.lineCount >= maxL && maxL != Int.MAX_VALUE && it.didOverflowHeight) },
                        modifier = Modifier.padding(start = 13.dp, end = 13.dp, top = 7.dp, bottom = if (overflow || expanded) 2.dp else 7.dp)
                            .let { if (obscure && !reveal && Build.VERSION.SDK_INT >= 31) it.blur(8.dp) else it })
                    if (overflow || expanded) Text(if (expanded) L("Show less") else L("Show more"), color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(start = 13.dp, end = 13.dp, bottom = 8.dp, top = 4.dp))
                }
                if (quick && !msg.out) IconButton(onReply) { Icon(Icons.AutoMirrored.Outlined.Reply, null) }
            }
        }
        if (msg.reactions.isNotBlank() || bookmarked || (msg.time.isNotBlank() && lastOfRun)) Row(Modifier.padding(horizontal = 10.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            if (bookmarked) Icon(Icons.Outlined.Bookmark, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
            if (msg.reactions.isNotBlank()) Text(msg.reactions, fontSize = 15.sp, modifier = Modifier.padding(end = 6.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 6.dp))
            if (msg.time.isNotBlank() && lastOfRun) {
                Text(msg.time, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (msg.out) Ticks(msg.seen || msg.delivered, if (msg.seen) Color.White else Color(0xFF6B6B70))
            }
        }
    }
    }
}

/** Plays videos inside the app: streamed http(s) urls ("thumb#v=url" for Instagram) or downloaded files. */
internal fun openVideo(ctx: Context, src: String) {
    if ("#v=" in src) { Nav.push(Screen.Video(src.substringAfter("#v="))); return }
    if (src.startsWith("http")) { Nav.push(Screen.Video(src)); return }
    val f = Engine.mediaFile(src)
    if (f == null) { Native.downloadMedia(Ui.chatKey, src); return }
    Nav.push(Screen.Video(f.absolutePath))
}

private const val TT_UA = "Mozilla/5.0 (Linux; Android 14; SM-S911B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

/** Direct mp4 of a TikTok video id, read from the public page's embedded JSON (what FOSS clients such as yt-dlp do); null if blocked. */
private class TT(val url: String, val cookies: String, val images: List<String>)
private fun tiktokDirect(id: String): TT? = runCatching {
    val cn = java.net.URL("https://www.tiktok.com/@_/video/$id").openConnection() as java.net.HttpURLConnection
    cn.setRequestProperty("User-Agent", TT_UA); cn.connectTimeout = 12000; cn.readTimeout = 15000; cn.instanceFollowRedirects = true
    val html = cn.inputStream.bufferedReader().readText()
    val cookies = (cn.headerFields["Set-Cookie"] ?: emptyList()).joinToString("; ") { it.substringBefore(';') }
    val json = Regex("""<script id="__UNIVERSAL_DATA_FOR_REHYDRATION__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1) ?: return null
    val item = org.json.JSONObject(json).optJSONObject("__DEFAULT_SCOPE__")?.optJSONObject("webapp.reflow.video.detail")?.optJSONObject("itemInfo")?.optJSONObject("itemStruct") ?: return null
    val imgs = item.optJSONObject("imagePost")?.optJSONArray("images")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optJSONObject("imageURL")?.optJSONArray("urlList")?.optString(0)?.takeIf { u -> u.isNotBlank() } } }.orEmpty()
    if (imgs.isNotEmpty()) return TT("", cookies, imgs)
    val v = item.optJSONObject("video") ?: return null
    val url = v.optString("playAddr").ifBlank { v.optJSONArray("bitrateInfo")?.optJSONObject(0)?.optJSONObject("PlayAddr")?.optJSONArray("UrlList")?.optString(0).orEmpty() }
    if (url.isBlank()) null else TT(url, cookies, emptyList())
}.getOrNull()

@Composable
fun VideoScreen(src: String) {
    val ctx = LocalContext.current
    val ttId = Regex("tiktok\\.com/embed/v2/(\\d+)").find(src)?.groupValues?.get(1)
    var direct by remember(src) { mutableStateOf<TT?>(null) }
    var tried by remember(src) { mutableStateOf(ttId == null) }
    LaunchedEffect(src) { if (ttId != null) { direct = withContext(kotlinx.coroutines.Dispatchers.IO) { tiktokDirect(ttId) }; tried = true } }
    var dragY by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var zoff by remember { mutableStateOf(Offset.Zero) }
    val zm = Modifier.graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = zoff.x; translationY = zoff.y }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
        detectVerticalDragGestures(onDragEnd = { if (dragY > 260f) Nav.pop(); dragY = 0f }, onDragCancel = { dragY = 0f }) { _, d -> if (d > 0 || dragY > 0) dragY += d }
    }.pointerInput(Unit) {
        // two fingers zoom freely (0.5x - 8x), one finger pans while zoomed; otherwise the touch is left for swipe-down-to-close
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
                val ev = awaitPointerEvent()
                val down = ev.changes.count { it.pressed }
                if (down >= 2 || zoom > 1.01f) {
                    if (down >= 2) zoom = (zoom * ev.calculateZoom()).coerceIn(0.5f, 8f)
                    zoff = if (zoom > 1f) zoff + ev.calculatePan() else Offset.Zero
                    ev.changes.forEach { it.consume() }
                }
            } while (ev.changes.any { it.pressed })
            if (zoom < 1f) { zoom = 1f; zoff = Offset.Zero }
        }
    }) {
        if (!tried) androidx.compose.material3.CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        else if (direct != null && direct!!.images.isNotEmpty()) {
            val imgs = direct!!.images
            val pg = androidx.compose.foundation.pager.rememberPagerState { imgs.size }
            androidx.compose.foundation.pager.HorizontalPager(pg, Modifier.fillMaxSize().then(zm)) { i -> AsyncImage(imgs[i], null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            Text("${pg.currentPage + 1} / ${imgs.size}", color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp).navigationBarsPadding())
        }
        else if (ttId != null && direct == null) androidx.compose.ui.viewinterop.AndroidView(factory = { c ->
            android.webkit.WebView(c).also { w ->
                w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true; w.settings.mediaPlaybackRequiresUserGesture = false
                w.settings.userAgentString = TT_UA
                w.setBackgroundColor(android.graphics.Color.BLACK)
                w.webViewClient = android.webkit.WebViewClient()
                w.loadUrl(src.substringAfter("#v=", src))
            }
        }, onRelease = { it.destroy() }, modifier = Modifier.fillMaxSize().statusBarsPadding().padding(top = 48.dp))
        else {
            var vvRef by remember { mutableStateOf<android.widget.VideoView?>(null) }
            var playing by remember { mutableStateOf(true) }
            var pos by remember { mutableIntStateOf(0) }
            var dur by remember { mutableIntStateOf(1) }
            LaunchedEffect(vvRef) { while (true) { vvRef?.let { v -> runCatching { pos = v.currentPosition; dur = v.duration.coerceAtLeast(1); playing = v.isPlaying } }; kotlinx.coroutines.delay(250) } }
            androidx.compose.ui.viewinterop.AndroidView(factory = { c ->
                android.widget.VideoView(c).also { vv ->
                    val d = direct
                    if (d != null) vv.setVideoURI(Uri.parse(d.url), mapOf("Cookie" to d.cookies, "Referer" to "https://www.tiktok.com/", "User-Agent" to TT_UA))
                    else vv.setVideoURI(if (src.startsWith("http")) Uri.parse(src) else Uri.fromFile(File(src)))
                    vv.setOnPreparedListener { it.isLooping = false; vv.start() }
                    vv.setOnErrorListener { _, _, _ -> Toast.makeText(c, L("Could not play video"), Toast.LENGTH_SHORT).show(); true }
                    vvRef = vv
                }
            }, modifier = Modifier.fillMaxSize().padding(bottom = 130.dp).then(zm))
            fun tm(ms: Int) = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 40.dp)) {
                androidx.compose.material3.Slider(pos.toFloat(), { v -> pos = v.toInt(); vvRef?.seekTo(v.toInt()) }, valueRange = 0f..dur.toFloat(),
                    colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0xFF3A3A3A)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tm(pos), color = Color.White, fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))
                    IconButton({ vvRef?.seekTo(((vvRef?.currentPosition ?: 0) - 10000).coerceAtLeast(0)) }) { Icon(Icons.Outlined.Replay10, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
                    IconButton({ vvRef?.let { v -> if (v.isPlaying) v.pause() else v.start(); playing = v.isPlaying } }) { Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(40.dp)) }
                    IconButton({ vvRef?.seekTo((vvRef?.currentPosition ?: 0) + 10000) }) { Icon(Icons.Outlined.Forward10, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
                    Spacer(Modifier.weight(1f))
                    Text(tm(dur), color = Color.White, fontSize = 13.sp)
                }
            }
        }
        IconButton({ Nav.pop() }, Modifier.statusBarsPadding().padding(8.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = Color.White) }
    }
}

@Composable
private fun VoiceBubble(id: String, src: String, dur: String, bg: Color, fg: Color, shape: Shape, onLong: () -> Unit) {
    val f = Engine.mediaFile(src)
    val playing = Voice.playing == id
    val active = Voice.current == id
    val ctx = LocalContext.current
    var full by remember { mutableStateOf(false) }
    val bars = remember(id) { val r = java.util.Random(id.hashCode().toLong()); List(64) { 0.2f + r.nextFloat() * 0.8f } }
    var prog by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, active) { while (active) { prog = Voice.position(id); kotlinx.coroutines.delay(80) }; if (!active) prog = 0f }
    if (full && f != null) VoiceFull(id, f, bars, dur) { full = false }
    fun play() {
        when {
            f != null -> Voice.toggle(id, f)
            src.startsWith("http") -> ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src)))
            else -> { Native.downloadMedia(Ui.chatKey, src) }
        }
    }
    Row(Modifier.padding(vertical = 2.dp).fillMaxWidth(0.86f).widthIn(max = 340.dp).clip(shape).background(bg)
        .combinedClickable(onClick = { play() }, onLongClick = { if (f != null) full = true else onLong() }).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, tint = fg, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(8.dp))
        // waveform: tap or drag to jump
        Waveform(bars, if (active) prog else 0f, fg, Modifier.weight(1f).height(36.dp)) { fr -> if (f != null) Voice.seek(id, f, fr) }
        Spacer(Modifier.width(8.dp))
        val left = if (active && Voice.total(id) > 0) Voice.total(id) - Voice.millis(id) else 0
        Text(if (active && left > 0) "%d:%02d".format(left / 60000, left / 1000 % 60) else dur.ifBlank { "--:--" }, color = fg, fontSize = 15.sp)
        if (active) Text("${Voice.speed.let { if (it == 1.5f) "1.5" else it.toInt().toString() }}x", color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(10.dp)).background(fg.copy(alpha = 0.18f)).clickable { Voice.cycleSpeed() }.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun Waveform(bars: List<Float>, progress: Float, fg: Color, modifier: Modifier, onSeek: (Float) -> Unit) {
    var w by remember { mutableFloatStateOf(1f) }
    Row(modifier.onSizeChanged { w = it.width.toFloat().coerceAtLeast(1f) }
        .pointerInput(Unit) { detectTapGestures { onSeek((it.x / w).coerceIn(0f, 1f)) } }
        .pointerInput(Unit) { detectHorizontalDragGestures { ch, _ -> ch.consume(); onSeek((ch.position.x / w).coerceIn(0f, 1f)) } },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        bars.forEachIndexed { i, h ->
            val done = i.toFloat() / bars.size < progress
            Box(Modifier.weight(1f).fillMaxHeight(h).clip(RoundedCornerShape(2.dp)).background(fg.copy(alpha = if (done) 1f else 0.4f)))
        }
    }
}

/** Long-press on a voice message: full player with big waveform, scrubbing and speed. */
@Composable
private fun VoiceFull(id: String, f: File, bars: List<Float>, dur: String, onClose: () -> Unit) {
    var prog by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) { prog = Voice.position(id); kotlinx.coroutines.delay(60) } }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFF141414)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Waveform(bars, prog, Color.White, Modifier.fillMaxWidth().height(110.dp)) { fr -> Voice.seek(id, f, fr) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                val t = Voice.total(id).takeIf { it > 0 }
                Text("%d:%02d".format(Voice.millis(id) / 60000, Voice.millis(id) / 1000 % 60), color = Color(0xFFAAAAAA), fontSize = 13.sp)
                Text(t?.let { "%d:%02d".format(it / 60000, it / 1000 % 60) } ?: dur, color = Color(0xFFAAAAAA), fontSize = 13.sp)
            }
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text("${Voice.speed.let { if (it == 1.5f) "1.5" else it.toInt().toString() }}x", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2A2A)).clickable { Voice.cycleSpeed() }.padding(horizontal = 14.dp, vertical = 8.dp))
                Box(Modifier.size(64.dp).clip(CircleShape).background(Color.White).clickable { Voice.toggle(id, f) }, contentAlignment = Alignment.Center) {
                    Icon(if (Voice.playing == id) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(40.dp))
                }
            }
        }
    }
}

private data class Og(val title: String, val desc: String, val image: String, val site: String)
private val ogCache = HashMap<String, Og?>()

private fun fetchOg(url: String): Og? = runCatching {
    val c = URL(url).openConnection() as HttpURLConnection
    c.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; Booper link preview)"); c.connectTimeout = 6000; c.readTimeout = 6000; c.instanceFollowRedirects = true
    val bytes = c.inputStream.use { ins -> val buf = java.io.ByteArrayOutputStream(); val b = ByteArray(8192); var n = ins.read(b); while (n > 0 && buf.size() < 300_000) { buf.write(b, 0, n); n = ins.read(b) }; buf.toByteArray() }
    val html = String(bytes, Charsets.UTF_8)
    fun meta(p: String) = Regex("""<meta[^>]+(?:property|name)=["']$p["'][^>]+content=["']([^"']*)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
        ?: Regex("""<meta[^>]+content=["']([^"']*)["'][^>]+(?:property|name)=["']$p["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
    val title = meta("og:title") ?: Regex("<title>([^<]*)</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1) ?: return@runCatching null
    Og(android.text.Html.fromHtml(title, 0).toString(), android.text.Html.fromHtml(meta("og:description") ?: "", 0).toString(), meta("og:image") ?: "", URL(url).host.removePrefix("www."))
}.getOrNull()

@Composable
private fun LinkCard(url: String) {
    val og by produceState(initialValue = ogCache[url], url) {
        if (!ogCache.containsKey(url)) { val r = withContext(Dispatchers.IO) { fetchOg(url) }; ogCache[url] = r; value = r }
    }
    val ctx = LocalContext.current
    val o = og ?: return
    Column(Modifier.widthIn(max = 330.dp).clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }) {
        if (o.image.isNotBlank()) AsyncImage(o.image, null, Modifier.widthIn(max = 330.dp).heightIn(max = 220.dp).background(Color.Black), contentScale = ContentScale.Crop)
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp)) {
            Text(o.title, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (o.desc.isNotBlank()) Text(o.desc, fontSize = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            Text(o.site, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
fun ChatInfoScreen(key: String) {
    val c = Store.chat(key)
    val acc = Store.account(key.substringBefore('|'))
    val metaAll by Store.meta.collectAsState()
    val m = metaAll[key] ?: ChatMeta()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var dlg by remember { mutableStateOf("") }
    val mv by Engine.mediaVersion.collectAsState()
    val exportChat = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { u ->
        if (u != null) scope.launch(Dispatchers.IO) {
            val msgs = Store.messages.value[key].orEmpty()
            val txt = buildString {
                appendLine("${c?.title ?: key} · ${acc?.network?.title ?: ""} · ${msgs.size}")
                appendLine()
                msgs.forEach { x ->
                    append("[${x.date} ${x.time}] ").append(if (x.out) L("You") else x.sender.ifBlank { c?.title ?: "" }).append(": ").append(x.text)
                    x.media.forEach { md -> append(" <${md.type}>") }
                    appendLine()
                }
            }
            ctx.contentResolver.openOutputStream(u)?.use { it.write(txt.toByteArray()) }
        }
    }
    var callDlg2 by remember { mutableStateOf(false) }
    if (callDlg2) CallDialog(key) { callDlg2 = false }
    var gDesc by remember { mutableStateOf("") }
    var gPeople by remember { mutableStateOf(listOf<GroupPerson>()) }
    var gName by remember { mutableStateOf("") }
    var gAdmin by remember { mutableStateOf(false) }
    var gAnnounce by remember { mutableStateOf(false) }
    var gLocked by remember { mutableStateOf(false) }
    var gVer by remember { mutableStateOf(0) }
    var gEdit by remember { mutableStateOf("") }        // "name" | "topic" | "add"
    var gPerson by remember { mutableStateOf<GroupPerson?>(null) }
    var gLink by remember { mutableStateOf<String?>(null) }
    val groupOk = c?.group == true && (acc?.network == Network.WHATSAPP || acc?.network == Network.TELEGRAM)
    // WhatsApp lets every member edit name/description unless "only admins can edit" is on
    val canEdit = gAdmin || (acc?.network == Network.WHATSAPP && !gLocked)
    fun gRun(action: String, arg: String = "", done: (String) -> Unit = { gVer++ }) = scope.launch {
        val res = withContext(Dispatchers.IO) { runCatching { Native.groupAction(key, action, arg) } }
        res.onSuccess { done(it) }.onFailure { Toast.makeText(ctx, L("Failed") + ": " + (it.message ?: ""), Toast.LENGTH_LONG).show() }
    }
    var showPeople by remember { mutableStateOf(false) }
    var pq by remember { mutableStateOf("") }
    var community by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    LaunchedEffect(key, gVer) {
        if (groupOk) withContext(Dispatchers.IO) {
            if (acc?.network == Network.WHATSAPP) runCatching {
                val arr = org.json.JSONArray(Native.communities(acc.id))
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i); val gs = o.optJSONArray("groups")
                    val ids = (0 until (gs?.length() ?: 0)).map { gs!!.getString(it) } + o.optString("id")
                    if (c?.id in ids) { val nm = o.optString("name").ifBlank { L("Community") }; withContext(Dispatchers.Main) { community = nm to ids.map { "${acc.id}|$it" } } }
                }
            }
            runCatching {
                val o = org.json.JSONObject(Native.groupDetails(key))
                val ps = o.optJSONArray("people")
                val l = (0 until (ps?.length() ?: 0)).map { i -> ps!!.getJSONObject(i).let {
                    GroupPerson(it.optString("id"), app.booper.engine.Contacts.name(it.optString("name").ifBlank { "+" + it.optString("phone") }), it.optString("phone"), it.optBoolean("admin"), it.optBoolean("me"))
                } }.sortedWith(compareByDescending<GroupPerson> { it.me }.thenByDescending { it.admin }.thenBy { it.name.lowercase() })
                withContext(Dispatchers.Main) {
                    gDesc = o.optString("description"); gPeople = l; gName = o.optString("name"); gAdmin = o.optBoolean("iAmAdmin")
                    gAnnounce = o.optBoolean("announce"); gLocked = o.optBoolean("locked")
                }
            }
        }
    }
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch { val b = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } }; Engine.setAvatarOverride(key, b) }
    }
    if (gEdit.isNotEmpty()) {
        var v by remember(gEdit) { mutableStateOf(when (gEdit) { "name" -> gName.ifBlank { c?.title ?: "" }; "topic" -> gDesc; else -> "" }) }
        AlertDialog(onDismissRequest = { gEdit = "" },
            title = { Text(when (gEdit) { "name" -> L("Group name"); "topic" -> L("Description"); else -> L("Add members") }) },
            text = {
                Column {
                    OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth(), singleLine = gEdit != "topic", maxLines = if (gEdit == "topic") 8 else 1,
                        placeholder = { if (gEdit == "add") Text(if (acc?.network == Network.TELEGRAM) "@username" else "+90 555 123 4567") })
                    if (gEdit == "add") Text(L("Separate several with commas"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = { TextButton({
                val a = gEdit; val t = v.trim(); gEdit = ""
                if (a == "add") t.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { gRun("add", it) }
                else gRun(a, t) { if (a == "name") Store.setChatField(key) { ch -> ch.copy(title = t) }; gVer++ }
            }) { Text(L("Save")) } },
            dismissButton = { TextButton({ gEdit = "" }) { Text(L("Cancel")) } })
    }
    gLink?.let { link ->
        val clip = LocalClipboardManager.current
        AlertDialog(onDismissRequest = { gLink = null }, title = { Text(L("Invite link")) },
            text = { androidx.compose.foundation.text.selection.SelectionContainer { Text(link) } },
            confirmButton = { TextButton({ clip.setText(androidx.compose.ui.text.AnnotatedString(link)); gLink = null; Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show() }) { Text(L("Copy")) } },
            dismissButton = { Row {
                TextButton({ gRun("revoke") { gLink = it } }) { Text(L("Reset link")) }
                TextButton({ ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null)); gLink = null }) { Text(L("Share")) }
            } })
    }
    gPerson?.let { gp ->
        AlertDialog(onDismissRequest = { gPerson = null }, title = { Text(gp.name) },
            text = {
                Column {
                    MenuRow(Icons.Outlined.Mail, L("Message")) {
                        gPerson = null
                        val cid = if (acc?.network == Network.WHATSAPP) (gp.phone.takeIf { it.isNotBlank() }?.let { "$it@s.whatsapp.net" } ?: gp.id) else gp.id
                        val k = "${acc?.id}|$cid"
                        if (Store.chat(k) == null && acc != null) Store.addChat(app.booper.data.Chat(acc.id, cid, gp.name, "", "", 0, null, false, false, System.currentTimeMillis()))
                        Nav.openChat(k)
                    }
                    if (gp.phone.isNotBlank()) MenuRow(Icons.Outlined.Call, L("Call") + " +" + gp.phone) {
                        gPerson = null; ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+" + gp.phone)))
                    }
                    if (gp.phone.isNotBlank()) {
                        val clip = LocalClipboardManager.current
                        MenuRow(Icons.Outlined.ContentCopy, L("Copy number")) { clip.setText(androidx.compose.ui.text.AnnotatedString("+" + gp.phone)); gPerson = null }
                    }
                    if (gAdmin) {
                        MenuRow(Icons.Outlined.Shield, if (gp.admin) L("Dismiss as admin") else L("Make group admin")) { gPerson = null; gRun(if (gp.admin) "demote" else "promote", gp.id) }
                        MenuRow(Icons.Outlined.PersonRemove, L("Remove from group")) { gPerson = null; gRun("remove", gp.id) }
                    }
                }
            },
            confirmButton = { TextButton({ gPerson = null }) { Text(L("Close")) } })
    }
    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally, contentPadding = PaddingValues(bottom = 40.dp)) {
        item { Row(Modifier.fillMaxWidth().padding(10.dp)) { IconButton({ Nav.pop() }) { Icon(Icons.Outlined.Close, null, Modifier.size(24.dp)) } } }
        item {
            Box {
                val avs = if (mv >= 0) c?.avatarSrc() else null
                Box(Modifier.clip(CircleShape).clickable { avs?.let { Nav.push(Screen.MediaView(it)) } }) { Avatar(avs, c?.name() ?: "", 88.dp, badge = false) }
                Box(Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp).size(30.dp).clip(CircleShape).background(Color.White)
                    .clickable { pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.PhotoCamera, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(c?.name() ?: "", fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clickable { dlg = "nick" })
            val digits = c?.id?.substringBefore("@").orEmpty()
            val sub = listOfNotNull(if (acc?.network == Network.WHATSAPP && digits.isNotEmpty() && digits.all(Char::isDigit) && c?.group != true) "+$digits" else null,
                acc?.network?.title, acc?.name).joinToString(" · ")
            Text(sub, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(56.dp)) {
                Column(Modifier.clickable { callDlg2 = true }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.Call, null, Modifier.size(24.dp)); Spacer(Modifier.height(8.dp)); Text(L("Call"), fontSize = 13.sp)
                }
                Column(Modifier.clickable { dlg = "info" }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.AccountCircle, null, Modifier.size(24.dp)); Spacer(Modifier.height(8.dp)); Text(L("Info"), fontSize = 13.sp)
                }
            }
        }
        if (groupOk) {
            community?.let { (cn, keys) ->
                item { MenuRow(Icons.Outlined.Groups, L("Community") + ": " + cn, sub = "${keys.size - 1} " + L("groups")) {} }
                item {
                    val allHidden = keys.all { Store.meta(it).archived && Store.meta(it).muted }
                    MenuRow(Icons.Outlined.Archive, if (allHidden) L("Show whole community") else L("Archive & mute whole community")) {
                        keys.forEach { k -> Store.editMeta(k) { it.copy(archived = !allHidden, muted = !allHidden) } }
                    }
                }
            }
            if (gDesc.isNotBlank() || canEdit) item {
                val clip = LocalClipboardManager.current
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(L("Description"), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (gDesc.isNotBlank()) IconButton({ clip.setText(androidx.compose.ui.text.AnnotatedString(gDesc)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show() }, Modifier.size(32.dp)) {
                            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (canEdit) IconButton({ gEdit = "topic" }, Modifier.size(32.dp)) { Icon(Icons.Outlined.Edit, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    // everyone can read, select/copy and tap links in the description
                    if (gDesc.isBlank()) Text(L("Add a group description"), Modifier.padding(top = 4.dp).clickable { gEdit = "topic" }, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(linkified(gDesc), Modifier.padding(top = 4.dp), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            if (canEdit) item { MenuRow(Icons.Outlined.Edit, L("Group name"), sub = gName.ifBlank { c?.title }) { gEdit = "name" } }
            if (gAdmin) item { MenuRow(Icons.Outlined.PersonAdd, L("Add members")) { gEdit = "add" } }
            item { MenuRow(Icons.Outlined.Link, L("Invite link")) { gRun("invite") { gLink = it } } }
            if (acc?.network == Network.WHATSAPP && gAdmin) {
                item { MenuRow(Icons.Outlined.Campaign, L("Only admins can send messages"), trailing = { BSwitch(gAnnounce) { v -> gAnnounce = v; gRun("announce", if (v) "1" else "0") } }) {
                    gAnnounce = !gAnnounce; gRun("announce", if (gAnnounce) "1" else "0") } }
                item { MenuRow(Icons.Outlined.Lock, L("Only admins can edit group info"), trailing = { BSwitch(gLocked) { v -> gLocked = v; gRun("locked", if (v) "1" else "0") } }) {
                    gLocked = !gLocked; gRun("locked", if (gLocked) "1" else "0") } }
            }
            if (gPeople.isNotEmpty()) item {
                MenuRow(Icons.Outlined.Group, L("People") + " (${gPeople.size})", trailing = { Icon(if (showPeople) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null) }) { showPeople = !showPeople }
            }
            if (showPeople) {
                item { OutlinedTextField(pq, { pq = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, placeholder = { Text(L("Search")) }, shape = RoundedCornerShape(24.dp)) }
                items(gPeople.filter { pq.isBlank() || it.name.contains(pq, true) || it.phone.contains(pq) }) { gp ->
                    val nm = if (gp.me) L("You") else gp.name; val ph = gp.phone; val adm = gp.admin
                    Row(Modifier.fillMaxWidth().clickable(enabled = !gp.me) { gPerson = gp }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clip(CircleShape).background(Color.Black).border(1.dp, nameColor(nm), CircleShape), contentAlignment = Alignment.Center) {
                            Text(nm.trimStart('~', '+', ' ').take(1).uppercase().ifBlank { "?" }, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(nm, fontSize = 16.sp); if (ph.isNotBlank() && ph != nm.removePrefix("+")) Text("+$ph", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (adm) Text(L("Admin"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        unsavedPhone(c)?.let { ph -> item { val cx = LocalContext.current; MenuRow(Icons.Outlined.PersonAdd, L("Add to contacts"), sub = ph) { c?.let { addToContacts(cx, it) } } } }
        item { MenuRow(Icons.Outlined.Search, L("Search & Media")) { Nav.pop() } }
        item { MenuRow(Icons.Outlined.Bookmark, L("Bookmarks"), trailing = { Icon(Icons.Outlined.ChevronRight, null) }) { dlg = "bm" } }
        item { MenuRow(if (m.muted) Icons.Outlined.Notifications else Icons.Outlined.NotificationsOff, if (m.muted) L("Unmute") else L("Mute")) { Store.editMeta(key) { it.copy(muted = !it.muted) } } }
        item { MenuRow(Icons.Outlined.Bedtime, if (m.snoozeUntil > System.currentTimeMillis()) L("Unsnooze") else L("Snooze")) {
            if (m.snoozeUntil > System.currentTimeMillis()) Store.editMeta(key) { it.copy(snoozeUntil = 0) } else { dlg = "snooze" } } }
        item { MenuRow(Icons.Outlined.FormatPaint, L("Appearance")) { dlg = "color" } }
        item { MenuRow(Icons.Outlined.ChatBubbleOutline, L("Bubble"), sub = listOf(L("Default"), L("Always"), L("Never"))[m.bubble.coerceIn(0, 2)]) {
            Store.editMeta(key) { it.copy(bubble = (it.bubble + 1) % 3) }
        } }
        if (c?.group != true) item {
            val others = Store.linked(key).drop(1)
            MenuRow(Icons.AutoMirrored.Outlined.CallMerge, L("Merge with…"), sub = others.mapNotNull { k -> Store.account(k.substringBefore('|'))?.network?.title }.joinToString(", ").ifBlank { null }) { dlg = "merge" }
        }
        if (m.link.isNotBlank()) item { MenuRow(Icons.AutoMirrored.Outlined.CallSplit, L("Unmerge")) { Store.linked(key).forEach { Store.unmerge(it) } } }
        item { Spacer(Modifier.height(18.dp)) }
        if (c?.group == true && acc?.network?.kind == Kind.NATIVE && acc.network != Network.INSTAGRAM) item {
            MenuRow(Icons.AutoMirrored.Outlined.ExitToApp, L("Leave group / channel")) { Native.leave(key); Store.editMeta(key) { it.copy(archived = true) }; Nav.pop() }
        }
        item { MenuRow(Icons.Outlined.KeyboardDoubleArrowDown, if (m.lowPriority) L("Remove from Low Priority") else L("Move to Low Priority")) { Store.editMeta(key) { it.copy(lowPriority = !it.lowPriority, archived = false) } } }
        item { MenuRow(Icons.Outlined.Notifications, L("System notification settings")) {
            ctx.startActivity(Intent(SysSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(SysSettings.EXTRA_CHANNEL_ID, Notifier.CH_MSG))
        } }
        item { MenuRow(Icons.Outlined.VisibilityOff, L("Obscure Messages"), trailing = { BSwitch(m.obscure) { v -> Store.editMeta(key) { it.copy(obscure = v) } } }) { Store.editMeta(key) { it.copy(obscure = !it.obscure) } } }
        item { MenuRow(Icons.Outlined.AccessTime, if (m.reminderAt > 0) L("Remove reminder") else L("Remind me")) {
            if (m.reminderAt > 0) Store.editMeta(key) { it.copy(reminderAt = 0) } else { dlg = "remind" } } }
        item { MenuRow(Icons.AutoMirrored.Outlined.Label, L("Labels")) { dlg = "labels" } }
        item { MenuRow(Icons.Outlined.Archive, if (m.archived) L("Unarchive") else L("Archive")) { Store.editMeta(key) { it.copy(archived = !it.archived) } } }
        item { MenuRow(Icons.Outlined.Lock, L("Chat lock"), trailing = { BSwitch(m.locked) { v -> Nav.auth(L("Chat lock")) { Store.editMeta(key) { it.copy(locked = v) } } } }) {
            Nav.auth(L("Chat lock")) { Store.editMeta(key) { it.copy(locked = !it.locked) } } } }
        item { MenuRow(Icons.Outlined.Edit, L("Nickname"), sub = m.nick.ifBlank { null }) { dlg = "nick" } }
        item { MenuRow(Icons.Outlined.Download, L("Export chat"), sub = L("Back up this chat as a text file")) { exportChat.launch(((c?.title ?: "chat").replace(Regex("[^\\p{L}\\p{N} ._-]"), "") + ".txt")) } }
        if (mv >= 0 && Engine.avatarOverride(key) != null) item { MenuRow(Icons.Outlined.Delete, L("Remove custom photo")) { Engine.setAvatarOverride(key, null) } }
    }
    when (dlg) {
        "snooze" -> TimePickDialog(L("Snooze"), { dlg = "" }) { t -> Store.editMeta(key) { it.copy(snoozeUntil = t) } }
        "remind" -> TimePickDialog(L("Remind me"), { dlg = "" }) { t -> Store.editMeta(key) { it.copy(reminderAt = t) }; Notifier.alarm(t, ActionReceiver.REMIND, key, key.hashCode() + 11) }
        "labels" -> LabelPicker(key) { dlg = "" }
        "merge" -> MergePicker(key) { dlg = "" }
        "color" -> ColorPickDialog(L("Bubble color for this chat"), m.bubbleColor, { dlg = "" }) { col -> Store.editMeta(key) { it.copy(bubbleColor = col) } }
        "nick" -> NickDialog(m.nick, c?.title ?: "", { dlg = "" }) { n -> Store.editMeta(key) { it.copy(nick = n) } }
        "info" -> AlertDialog(onDismissRequest = { dlg = "" }, confirmButton = { TextButton({ dlg = "" }) { Text(L("Close")) } }, title = { Text(c?.title ?: "") }, text = {
            Text("${acc?.network?.title} · ${acc?.name}\nID: ${c?.id}\n${L("Messages stored")}: ${Store.messages.value[key]?.size ?: 0}")
        })
        "bm" -> AlertDialog(onDismissRequest = { dlg = "" }, confirmButton = { TextButton({ dlg = "" }) { Text(L("Close")) } }, title = { Text(L("Bookmarks")) }, text = {
            val ms = Store.messages.value[key].orEmpty().filter { it.id in m.bookmarks }
            LazyColumn { items(ms) { Text(it.text.ifBlank { "🖼️" }, Modifier.padding(vertical = 8.dp)) }; if (ms.isEmpty()) item { Text(L("No bookmarks")) } }
        })
    }
}

@Composable
private fun NickDialog(current: String, hint: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var t by remember { mutableStateOf(current) }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color(0xFF0B0B0B), title = { Text(L("Nickname"), fontSize = 18.sp) },
        text = { OutlinedTextField(t, { t = it }, singleLine = true, placeholder = { Text(hint) }) },
        confirmButton = { TextButton({ onSave(t.trim()); onDismiss() }) { Text(L("Save")) } })
}

val swatches = listOf(0xFF000000, 0xFF1C1C1E, 0xFF3A3A3C, 0xFFFFFFFF)

/** Horizontal gradient bar with a draggable knob (0..1). */
@Composable
private fun GradientBar(value: Float, colors: List<Color>, onChange: (Float) -> Unit) {
    Box(Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(13.dp))
        .background(androidx.compose.ui.graphics.Brush.horizontalGradient(colors))
        .pointerInput(Unit) {
            awaitEachGesture {
                val d = awaitFirstDown(); onChange((d.position.x / size.width).coerceIn(0f, 1f))
                do { val e = awaitPointerEvent(); e.changes.forEach { ch -> onChange((ch.position.x / size.width).coerceIn(0f, 1f)); ch.consume() } } while (e.changes.any { it.pressed })
            }
        }) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val x = value * size.width
            drawCircle(Color.Black, 11.dp.toPx(), Offset(x.coerceIn(11.dp.toPx(), size.width - 11.dp.toPx()), size.height / 2))
            drawCircle(Color.White, 9.dp.toPx(), Offset(x.coerceIn(11.dp.toPx(), size.width - 11.dp.toPx()), size.height / 2))
        }
    }
}

@Composable
fun ColorPickDialog(title: String, current: Long, onDismiss: () -> Unit, allowReset: Boolean = true, onPick: (Long) -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(((if (current != 0L) current else 0xFF000000L) and 0xFFFFFFFFL).toInt(), it) } }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var sa by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    val argb = android.graphics.Color.HSVToColor(floatArrayOf(h, sa, v)).toLong() and 0xFFFFFFFFL
    var hex by remember { mutableStateOf("") }
    LaunchedEffect(argb) { hex = "%06X".format(argb and 0xFFFFFF) }
    fun setHex(t: String) {
        hex = t.uppercase().filter { ch -> ch.isDigit() || ch in 'A'..'F' }.take(6)
        if (hex.length == 6) { val o = FloatArray(3); android.graphics.Color.colorToHSV((hex.toLong(16) or 0xFF000000L).toInt(), o); h = o[0]; sa = o[1]; v = o[2] }
    }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color(0xFF0B0B0B), shape = RoundedCornerShape(24.dp),
        title = { Text(title, fontSize = 18.sp) },
        confirmButton = { TextButton({ onPick(argb); onDismiss() }) { Text(L("Apply"), color = Color.White) } },
        dismissButton = { if (allowReset) TextButton({ onPick(0); onDismiss() }) { Text(L("Default"), color = Color.White) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(argb.color()).border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(12.dp)))
                    swatches.forEach { c -> Box(Modifier.size(28.dp).clip(CircleShape).background(c.color()).border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                        .clickable { val o = FloatArray(3); android.graphics.Color.colorToHSV(c.toInt(), o); h = o[0]; sa = o[1]; v = o[2] }) }
                }
                GradientBar(h / 360f, (0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }) { h = it * 359.9f }
                GradientBar(sa, listOf(Color.hsv(h, 0f, v), Color.hsv(h, 1f, v))) { sa = it }
                GradientBar(v, listOf(Color.Black, Color.hsv(h, sa, 1f))) { v = it }
                OutlinedTextField(hex, { setHex(it) }, singleLine = true, prefix = { Text("#") }, textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp),
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            }
        })
}

@Composable
fun MediaViewer(src: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        var dragY by remember { mutableFloatStateOf(0f) }
        var gesturing by remember { mutableStateOf(false) }
        val sc by animateFloatAsState(scale, if (gesturing) androidx.compose.animation.core.snap<Float>() else tween(220), label = "zoom")
        AsyncImage(mediaModel(src), null, Modifier.fillMaxSize().pointerInput(Unit) {
            // spring back when the finger lifts without closing
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                gesturing = true
                do { val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final) } while (e.changes.any { it.pressed })
                gesturing = false
                if (scale < 1f) { scale = 1f; off = Offset.Zero }
                dragY = 0f
            }
        }.pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { if (scale != 1f) { scale = 1f; off = Offset.Zero } else scale = 2.5f })
        }.pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
                // free pinch: smaller than the screen and up to 8x; letting go below 1x snaps back
                scale = (scale * zoom).coerceIn(0.5f, 8f)
                if (scale <= 1f) { off = Offset.Zero; if (kotlin.math.abs(zoom - 1f) < 0.01f) { dragY += pan.y; if (kotlin.math.abs(dragY) > 380f) { dragY = 0f; Nav.pop() } } } else off += pan
            }
        }.graphicsLayer(scaleX = sc, scaleY = sc, translationX = off.x, translationY = off.y + dragY, alpha = 1f - (kotlin.math.abs(dragY) / 900f).coerceIn(0f, 0.6f)), contentScale = ContentScale.Fit)
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton({ scope.launch { localCopy(src)?.let { share(ctx, it) } } }) { Icon(Icons.Outlined.Share, null, tint = Color.White) }
            IconButton({ scope.launch { val f = localCopy(src); val ok = f != null && saveToGallery(ctx, f); Toast.makeText(ctx, if (ok) L("Saved to gallery") else L("Could not save"), Toast.LENGTH_SHORT).show() } }) {
                Icon(Icons.Outlined.Download, null, tint = Color.White)
            }
        }
    }
}

private suspend fun localCopy(src: String): File? = withContext(Dispatchers.IO) {
    Engine.mediaFile(src) ?: runCatching {
        val f = File(Engine.mediaDir(), Engine.hash(src) + ".bin"); if (!f.exists()) URL(src).openStream().use { i -> f.outputStream().use { i.copyTo(it) } }; f
    }.getOrNull()
}

private fun share(ctx: Context, f: File) {
    val uri = FileProvider.getUriForFile(ctx, "app.booper.files", f)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, uri)
        .also { it.clipData = ClipData.newRawUri("", uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}

private suspend fun saveToGallery(ctx: Context, f: File): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Booper_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Booper")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)!!
        ctx.contentResolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
        true
    }.getOrDefault(false)
}

@Composable
fun SendLaterScreen() {
    val sched by Store.scheduled.collectAsState()
    SubPage(L("Send Later")) {
        if (sched.isEmpty()) item { Text(L("No scheduled messages. Type a message in a chat and tap the clock."), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(sched, key = { it.id }) { sc ->
            MenuRow(Icons.Outlined.Update, sc.text, sub = "${Store.chat(sc.chatKey)?.name() ?: "?"} · ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(sc.at))}",
                trailing = { IconButton({ Store.unschedule(sc.id) }) { Icon(Icons.Outlined.Delete, null) } }) { Nav.openChat(sc.chatKey) }
        }
    }
}

/** Inline grid of the newest photos/videos on the device (like the official apps' attach sheet). */
@Composable
private fun RecentMedia(onPick: (Uri, String) -> Unit) {
    val ctx = LocalContext.current
    val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    fun granted() = perms.any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED } ||
        (Build.VERSION.SDK_INT >= 34 && ContextCompat.checkSelfPermission(ctx, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED)
    var ok by remember { mutableStateOf(granted()) }
    val req = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { ok = granted() }
    LaunchedEffect(Unit) { if (!ok) req.launch(perms) }
    var media by remember { mutableStateOf<List<Pair<Uri, String>>>(emptyList()) }
    LaunchedEffect(ok) {
        if (!ok) return@LaunchedEffect
        media = withContext(Dispatchers.IO) {
            val out = mutableListOf<Pair<Uri, String>>()
            val uri = MediaStore.Files.getContentUri("external")
            val proj = arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MIME_TYPE, MediaStore.Files.FileColumns.MEDIA_TYPE)
            val sel = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE} OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}"
            runCatching {
                ctx.contentResolver.query(uri, proj, sel, null, "${MediaStore.Files.FileColumns.DATE_ADDED} DESC")?.use { c ->
                    while (c.moveToNext() && out.size < 120) {
                        val id = c.getLong(0); val mime = c.getString(1) ?: "image/*"
                        val base = if (c.getInt(2) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        out += android.content.ContentUris.withAppendedId(base, id) to mime
                    }
                }
            }
            out
        }
    }
    if (!ok) {
        TextButton({ req.launch(perms) }, Modifier.padding(horizontal = 16.dp)) { Text(L("Allow access to photos")) }
        return
    }
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(3), Modifier.fillMaxWidth().height(330.dp).navigationBarsPadding(),
        contentPadding = PaddingValues(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(media.size) { i ->
            val (u, mime) = media[i]
            Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF111111)).clickable { onPick(u, mime) }) {
                AsyncImage(u, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (mime.startsWith("video")) Icon(Icons.Outlined.PlayArrow, null, Modifier.align(Alignment.Center).size(30.dp), tint = Color.White)
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FileCard(md: app.booper.data.Media, bg: Color, fg: Color, shape: Shape, onLong: () -> Unit) {
    val ctx = LocalContext.current
    val name = md.dur.substringBefore('|').ifBlank { "file" }
    val size = md.dur.substringAfter('|', "")
    val ext = name.substringAfterLast('.', "").lowercase()
    val f = Engine.mediaFile(md.src)
    Row(Modifier.padding(vertical = 2.dp).widthIn(max = 300.dp).clip(shape).background(bg)
        .combinedClickable(onClick = {
            if (f == null) { Native.downloadMedia(Ui.chatKey, md.src); return@combinedClickable }
            val uri = FileProvider.getUriForFile(ctx, "app.booper.files", f)
            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { Toast.makeText(ctx, L("No app can open this file"), Toast.LENGTH_SHORT).show() }
        }, onLongClick = onLong).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Description, null, tint = fg, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(name, color = fg, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(listOf(ext.uppercase().ifBlank { null }, size.ifBlank { null }).filterNotNull().joinToString(" · "), color = fg.copy(alpha = 0.65f), fontSize = 13.sp)
        }
    }
}

/** WhatsApp-style drawn check marks: one for sent, two overlapping for delivered/read. */
@Composable
fun Ticks(double: Boolean, color: Color) {
    val w = if (double) 17.dp else 12.dp
    androidx.compose.foundation.Canvas(Modifier.padding(start = 4.dp).size(w, 11.dp)) {
        val sw = 1.7.dp.toPx()
        fun check(dx: Float) {
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(dx + 0.8.dp.toPx(), 5.8.dp.toPx()); lineTo(dx + 3.8.dp.toPx(), 8.8.dp.toPx()); lineTo(dx + 10.4.dp.toPx(), 1.4.dp.toPx())
            }
            drawPath(p, color, style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        check(0f)
        if (double) check(4.6.dp.toPx())
    }
}

/** Real file name for a content Uri (lastPathSegment is often just an id without extension). */
internal fun displayName(ctx: android.content.Context, uri: Uri): String {
    val n = runCatching {
        ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()
    if (!n.isNullOrBlank()) return n
    val seg = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "file"
    if (seg.contains('.')) return seg
    val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(ctx.contentResolver.getType(uri))
    return if (ext != null) "$seg.$ext" else seg
}

/** Ask how to call: normal phone call or WhatsApp (opens the official app; the protocol library cannot place calls). */
/** Compact Beeper-style popup menu row: label left, icon right. */
@Composable
private fun PopRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, danger: Boolean = false, onClick: () -> Unit) {
    val c = if (danger) Color(0xFFF2A7A7) else Color.White
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontSize = 16.sp, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(icon, null, Modifier.size(21.dp), tint = c)
    }
}

data class GroupPerson(val id: String, val name: String, val phone: String, val admin: Boolean, val me: Boolean)

@Composable
private fun CallDialog(key: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val acc = Store.account(key.substringBefore('|'))
    val digits = Store.chat(key)?.id?.substringBefore("@").orEmpty().filter { it.isDigit() }
    val phone = digits.takeIf { acc?.network == Network.WHATSAPP && it.length in 7..15 }
    AlertDialog(onDismissRequest = onDismiss, confirmButton = {}, title = { Text(L("Call")) }, text = {
        Column {
            if (phone != null) {
                MenuRow(Icons.Outlined.Call, L("Phone call"), sub = "+$phone") {
                    onDismiss(); runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                MenuRow(Icons.Outlined.Chat, L("Call on WhatsApp"), sub = L("Opens the WhatsApp app")) {
                    onDismiss()
                    val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { runCatching { ctx.packageManager.getPackageInfo(it, 0) }.isSuccess }
                    if (pkg == null) Toast.makeText(ctx, L("WhatsApp is not installed"), Toast.LENGTH_SHORT).show()
                    else runCatching { ctx.startActivity(i.setPackage(pkg)) }
                }
            } else if (acc?.network?.kind == Kind.WEB) {
                MenuRow(Icons.Outlined.Call, L("Call"), sub = acc.network.title) { onDismiss(); Engine.call(key) }
            } else Text(L("Calls open in the official app"))
        }
    })
}
