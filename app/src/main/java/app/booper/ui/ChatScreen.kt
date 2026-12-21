@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.booper.ui

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.Manifest
import android.content.ClipData
import android.content.ContentValues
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
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.LocalFireDepartment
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
import androidx.compose.foundation.layout.fillMaxHeight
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

private fun mediaModel(src: String): Any? = Engine.mediaFile(src) ?: src.takeIf { it.startsWith("http") }

private val emojiSet: List<String> = run {
    val s = "😀😂🥹😍🥰😘😎🤔😴😭😡👍👎🙏👏🔥❤️💔✨🎉🤝💯😅😇🤗😬🙄😱🤯🥳😏😉🤩😋😜🤤😷🤒🤧💪👀🙌👌✌️🤞👋🌹🌸⭐🌙☀️⚡❄️🍕🍔☕🍺🎂⚽🎮🎵📷💻📱🚗✈️🏠💰🎁"
    val out = mutableListOf<String>(); val bi = java.text.BreakIterator.getCharacterInstance(); bi.setText(s)
    var st = bi.first(); var en = bi.next()
    while (en != java.text.BreakIterator.DONE) { out += s.substring(st, en); st = en; en = bi.next() }
    out
}

/** Shared player for voice messages. */
object Voice {
    private var mp: MediaPlayer? = null
    var playing by mutableStateOf<String?>(null)
    fun toggle(id: String, f: File) {
        if (playing == id) { stop(); return }
        stop()
        runCatching {
            mp = MediaPlayer().apply { setDataSource(f.absolutePath); setOnCompletionListener { stop() }; prepare(); start() }
            playing = id
        }
    }
    fun stop() { runCatching { mp?.stop(); mp?.release() }; mp = null; playing = null }
}

@Composable
fun ChatScreen(key: String) = ChatView(key, quick = false)

@Composable
fun ChatView(key: String, quick: Boolean, bubble: Boolean = false, onClose: () -> Unit = { Nav.pop() }) {
    // merged chats: one timeline, the composer sends through the chosen network ("via")
    var via by remember(key) { mutableStateOf(Store.meta(key).sendVia.takeIf { it.isNotBlank() && it in Store.linked(key) } ?: key) }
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
    var newBelow by remember { mutableStateOf(0) }
    var lastSize by remember { mutableStateOf(msgs.size) }
    LaunchedEffect(msgs.size) {
        val added = msgs.size - lastSize; lastSize = msgs.size
        if (list.firstVisibleItemIndex < 3) { newBelow = 0; list.animateScrollToItem(0) }
        else if (added in 1..3 && msgs.lastOrNull()?.out == true) { newBelow = 0; list.animateScrollToItem(0) }
        else if (added in 1..50 && msgs.lastOrNull()?.out == false) newBelow += added
    }
    LaunchedEffect(Ui.jumpTo, msgs.size) {
        val id = Ui.jumpTo ?: return@LaunchedEffect
        val i = msgs.asReversed().distinctBy { it.id }.indexOfFirst { it.id == id }
        if (i >= 0) { Ui.jumpTo = null; list.scrollToItem(i + (if (Native.typingNow.containsKey(key)) 1 else 0)) }
    }
    LaunchedEffect(list) { androidx.compose.runtime.snapshotFlow { list.firstVisibleItemIndex }.collect { if (it < 2) newBelow = 0 } }
    LaunchedEffect(list.canScrollForward, msgs.size) { if (!list.canScrollForward && msgs.size >= 20) Engine.loadMore(key) }

    var hd by remember { mutableStateOf(photoHd()) }
    // every file is shown in the preview first (caption, HD, remove); nothing is sent until Send
    fun queue(uri: Uri, mime: String? = null) { pending = pending + (uri to mime); previewAt = pending.size - 1 }
    val recWave = remember { androidx.compose.runtime.mutableStateListOf<Float>() }
    var recStart by remember { mutableStateOf(0L) }
    var voiceDraft by remember { mutableStateOf<File?>(null) }
    var voiceSecs by remember { mutableStateOf(0L) }
    fun sendBytes(uri: Uri, forcedMime: String? = null, caption: String = text.trim()) = scope.launch {
        val cr = ctx.contentResolver
        val mime = forcedMime ?: cr.getType(uri) ?: "application/octet-stream"
        val bytes = withContext(Dispatchers.IO) { cr.openInputStream(uri)?.use { it.readBytes() } } ?: return@launch
        if (bytes.size > 90 * 1024 * 1024) { Toast.makeText(ctx, L("File too large"), Toast.LENGTH_SHORT).show(); return@launch }
        var name = displayName(ctx, uri)
        // "Normal" quality: long side 1600 px, JPEG 80. HD sends the original file untouched.
        val out = if (!hd && mime.startsWith("image/") && mime != "image/gif" && mime != "image/webp")
            withContext(Dispatchers.Default) { shrinkPhoto(bytes) }?.also { name = name.substringBeforeLast('.') + ".jpg" } else null
        Engine.sendFile(key, name, if (out != null) "image/jpeg" else mime, out ?: bytes, caption); replied = true
    }
    LaunchedEffect(key) {
        // content shared into Booper from another app
        Ui.share?.let { sh ->
            Ui.share = null
            if (sh.text.isNotBlank()) Engine.send(key, sh.text)
            sh.uris.forEach { u -> queue(u, null) }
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
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) queue(u) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) queue(u) }
    val camUri = remember { FileProvider.getUriForFile(ctx, "app.booper.files", camFile) }
    val takePic = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) queue(camUri, "image/jpeg") }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) takePic.launch(camUri) }
    fun camera() {
        attach = false
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) takePic.launch(camUri) else camPerm.launch(Manifest.permission.CAMERA)
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // stop ends the recording into a preview (play / delete / send); nothing goes out until send
    fun toggleRecord() {
        val r = recording
        if (r != null) {
            runCatching { r.stop() }; r.release(); recording = null
            voiceSecs = ((System.currentTimeMillis() - recStart) / 1000).coerceAtLeast(1)
            voiceDraft = if (recFile.length() > 1000) recFile else null
            return
        }
        voiceDraft = null; recWave.clear(); recStart = System.currentTimeMillis()
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { micPerm.launch(Manifest.permission.RECORD_AUDIO); return }
        runCatching {
            val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            if (Build.VERSION.SDK_INT >= 29) { rec.setOutputFormat(MediaRecorder.OutputFormat.OGG); rec.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS) }
            else { rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC) }
            rec.setAudioSamplingRate(48000); rec.setAudioEncodingBitRate(32000)
            rec.setOutputFile(recFile.absolutePath); rec.prepare(); rec.start(); recording = rec
            scope.launch { while (recording === rec) { recWave.add((runCatching { rec.maxAmplitude }.getOrDefault(0) / 32767f).coerceIn(0f, 1f)); kotlinx.coroutines.delay(80) } }
        }.onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_SHORT).show() }
    }
    fun cancelVoice() {
        recording?.let { runCatching { it.stop() }; it.release() }; recording = null
        Voice.stop(); voiceDraft = null; recWave.clear()
    }
    fun sendVoice() {
        val f = voiceDraft ?: return
        Voice.stop()
        // 64 levels 0..100 for the waveform WhatsApp draws
        val w = recWave.toList().ifEmpty { listOf(0.3f) }
        val wave = ByteArray(64) { i -> val a = w[(i * w.size / 64).coerceAtMost(w.size - 1)]; (kotlin.math.sqrt(a) * 100).toInt().coerceIn(0, 100).toByte() }
        val bytes = f.readBytes()
        if (Engine.kind(key) == Kind.NATIVE) Native.sendVoice(key, bytes, wave, voiceSecs) else Engine.sendFile(key, "voice.ogg", "audio/ogg; codecs=opus", bytes, "")
        replied = true; voiceDraft = null; recWave.clear()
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
                    Box {
                        Avatar(if (mv >= 0) chat?.avatarSrc() else null, chat?.name() ?: "", 38.dp, badge = false)
                        // which network this chat (or the one messages go to) is on
                        acc?.network?.let { n -> Box(Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp)) { NetTile(n, 16.dp) } }
                    }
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
        // keyed by message id so the list keeps its place when new messages arrive
        val rev = shown.asReversed().distinctBy { it.id }
        // "New" sits above the oldest unread *incoming* message; never on my own messages, and gone once I've replied
        val newDividerAt = remember(firstUnread, rev.size) {
            if (firstUnread <= 0 || rev.firstOrNull()?.out != false) null
            else {
                var n = 0; var at: String? = null
                for (x in rev) { if (x.out) break; n++; at = x.id; if (n >= firstUnread) break }
                at
            }
        }
        // drag the conversation to the left: my bubbles slide over and every message shows its exact time (seconds)
        val shiftAnim = remember { androidx.compose.animation.core.Animatable(0f) }
        val maxShift = with(androidx.compose.ui.platform.LocalDensity.current) { 74.dp.toPx() }
        androidx.compose.runtime.CompositionLocalProvider(LocalTimeShift provides { shiftAnim.value }) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize().let { if (quick) it else it.bgAnimation(s.bgAnim) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var dx = 0f; var dy = 0f; var horizontal: Boolean? = null
                    while (true) {
                        val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull() ?: break
                        if (!ch.pressed) break
                        dx += ch.position.x - ch.previousPosition.x; dy += ch.position.y - ch.previousPosition.y
                        if (horizontal == null && (kotlin.math.abs(dx) > 24f || kotlin.math.abs(dy) > 24f)) horizontal = kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.4f && dx < 0
                        if (horizontal == true) scope.launch { shiftAnim.snapTo((dx * 0.6f).coerceIn(-maxShift, 0f)) }
                    }
                    if (horizontal == true) scope.launch { shiftAnim.animateTo(0f, tween(260)) }
                }
            }, state = list, reverseLayout = true, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
            if (Native.typingNow.containsKey(key)) item(key = "typing") {
                Box(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(18.dp)).background(s.bubbleIn.color()).padding(horizontal = 16.dp, vertical = 13.dp)) { TypingDots(s.bubbleInText.color().copy(alpha = 0.8f)) }
            }
            itemsIndexed(rev, key = { _, x -> "m:" + x.id }) { i, msg ->
                val older = rev.getOrNull(i + 1)
                val grouped = older != null && older.out == msg.out && older.sender == msg.sender && (msg.ts - older.ts) < 5 * 60_000
                Box(Modifier.animateItem(fadeInSpec = tween(320), fadeOutSpec = tween(180), placementSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))) { Bubble(msg, m, s, grouped, rev.getOrNull(i - 1).let { nw -> nw == null || nw.out != msg.out || nw.sender != msg.sender || (nw.ts - msg.ts) >= 5 * 60_000 }, chat?.group == true, msg.id in m.bookmarks, quick, mv, onLong = { selected = msg }, onReply = { reply = msg }, net = Store.account(sk(msg).substringBefore('|'))?.network) }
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
        // scrolled up: new messages don't pull the chat down; this button does, with how many came in
        val away by remember { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex > 2 } }
        if (away) Box(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 12.dp)) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).border(0.8.dp, Color.White.copy(alpha = 0.15f), CircleShape)
                .clickable { scope.launch { list.animateScrollToItem(0) } }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.KeyboardArrowDown, null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
            if (newBelow > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-6).dp).clip(CircleShape).background(Color.White).padding(horizontal = 6.dp, vertical = 1.dp)) {
                Text(if (newBelow > 99) "99+" else "$newBelow", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        }
        }
        if (pending.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (pending.any { (u, m) -> (m ?: ctx.contentResolver.getType(u) ?: "").startsWith("image/") }) item {
                // HD = original file, SD = smaller photo; tap to switch for this send
                Box(Modifier.size(74.dp).clip(RoundedCornerShape(14.dp)).background(if (hd) Color.White else Color(0xFF1C1C1E)).clickable { hd = !hd }, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (hd) "HD" else "SD", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = if (hd) Color.Black else Color.White)
                        Text(if (hd) L("Original") else L("Smaller"), fontSize = 10.sp, color = if (hd) Color.Black else Color.White)
                    }
                }
            }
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
            else androidx.compose.ui.window.Dialog({ previewAt = null }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
                val pager = androidx.compose.foundation.pager.rememberPagerState(start.coerceIn(0, pending.size - 1)) { pending.size }
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxSize()) { p ->
                        val (u, mm) = pending.getOrNull(p) ?: return@HorizontalPager
                        val pm = mm ?: ctx.contentResolver.getType(u) ?: ""
                        if (pm.startsWith("image/") || pm.startsWith("video/")) AsyncImage(u, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        else Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            val pdf = remember(u) { if (pm == "application/pdf") pdfFirstPage(ctx, u) else null }
                            if (pdf != null) androidx.compose.foundation.Image(pdf, null, Modifier.fillMaxWidth().weight(1f, fill = false).background(Color.White), contentScale = ContentScale.Fit)
                            else Icon(Icons.Outlined.Description, null, Modifier.size(72.dp), tint = Color.White)
                            Text(displayName(ctx, u), color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(top = 14.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            val sz = remember(u) { runCatching { ctx.contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } ?: -1L }.getOrDefault(-1L) }
                            if (sz > 0) Text(if (sz > 1 shl 20) "%.1f MB".format(sz / 1048576f) else "${sz / 1024} KB", color = Color.Gray, fontSize = 13.sp)
                        }
                    }
                    // caption + HD + send, like the official apps
                    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.75f)).navigationBarsPadding().imePadding().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (pending.any { (pu, pmm) -> (pmm ?: ctx.contentResolver.getType(pu) ?: "").startsWith("image/") })
                            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(if (hd) Color.White else Color(0xFF2A2A2D)).clickable { hd = !hd }.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                Text(if (hd) "HD" else "SD", color = if (hd) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        TextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text(L("Add a caption")) }, maxLines = 4,
                            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
                        Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White).clickable { previewAt = null; send() }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.ArrowUpward, null, tint = Color.Black, modifier = Modifier.size(26.dp))
                        }
                    }
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ previewAt = null }) { Icon(Icons.Outlined.Close, null, tint = Color.White) }
                        Text("${pager.currentPage + 1} / ${pending.size}", color = Color.White, modifier = Modifier.weight(1f))
                        IconButton({ val k = pager.currentPage; pending = pending.filterIndexed { j, _ -> j != k }; if (pending.isEmpty()) previewAt = null }) { Icon(Icons.Outlined.Delete, null, tint = Color.White) }
                    }
                }
            }
        }
        if (links.size > 1 && Store.meta(home).showVia) {
            var viaMenu by remember { mutableStateOf(false) }
            Box(Modifier.padding(start = 16.dp, top = 4.dp)) {
                Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF1C1C1E)).clickable { viaMenu = true }.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(L("Send to") + " " + (chat?.name() ?: "") + " · " + (acc?.network?.title ?: ""), fontSize = 12.sp, color = Color.White)
                    Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(16.dp), tint = Color.White)
                }
                DropdownMenu(viaMenu, { viaMenu = false }) {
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
                Text(r.text.ifBlank { "📷" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton({ reply = null }, Modifier.size(28.dp)) { Icon(Icons.Outlined.Close, null) }
            }
        }
        Row(Modifier.fillMaxWidth().let { if (!attach && !emojis) it.navigationBarsPadding() else it }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(if (attach) Color.White else Color.Transparent).clickable { attach = !attach; emojis = false; stickers = false }, contentAlignment = Alignment.Center) {
                Icon(if (attach) Icons.Outlined.Close else Icons.Outlined.Add, null, Modifier.size(24.dp), tint = if (attach) Color.Black else MaterialTheme.colorScheme.onSurface)
            }
            if (recording != null || voiceDraft != null) {
                VoiceComposer(recording != null, recWave, recStart, voiceSecs, voiceDraft, Modifier.weight(1f), onCancel = { cancelVoice() })
            } else TextField(text, { text = it; Native.typing(key, it.isNotBlank()) }, Modifier.weight(1f).heightIn(max = 170.dp).focusRequester(focus),
                placeholder = { Text(L("Send a %s message").format(acc?.network?.title ?: ""), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp) },
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                maxLines = 6,
                keyboardOptions = KeyboardOptions(imeAction = if (s.enterToSend) ImeAction.Send else ImeAction.Default),
                keyboardActions = KeyboardActions(onSend = { send() }))
            if (voiceDraft != null && recording == null) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White).clickable { sendVoice() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.ArrowUpward, null, tint = Color.Black, modifier = Modifier.size(24.dp))
                }
            } else if (text.isBlank() && pending.isEmpty()) {
                if (s.cameraButton && recording == null) IconButton({ camera() }) { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(22.dp)) }
                IconButton({ toggleRecord() }) { Icon(if (recording != null) Icons.Outlined.Stop else Icons.Outlined.Mic, null, Modifier.size(22.dp)) }
                if (s.archiveInComposer && !quick) IconButton({ Store.editMeta(key) { it.copy(archived = true) }; onClose() }) { Icon(Icons.Outlined.Archive, null) }
            } else {
                SendButton(s.sendStyle, onLong = { schedule = true }) { send() }
            }
        }
        if (attach) LazyRow(Modifier.navigationBarsPadding().padding(bottom = 14.dp), contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item { AttachBtn(Icons.Outlined.CameraAlt, L("Camera")) { camera() } }
            item { AttachBtn(Icons.Outlined.Visibility, L("View once")) { attach = false; Ui.viewOnce = true; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) } }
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
                    Box(Modifier.widthIn(max = 330.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black).border(1.dp, Color(0xFF3A3A3C), RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 9.dp)) {
                        Text(msg.text.ifBlank { if (msg.media.isNotEmpty()) "📷" else "" }, maxLines = 8, overflow = TextOverflow.Ellipsis, fontSize = s.msgFontSize.sp, lineHeight = (s.msgFontSize * 1.25f).sp, color = Color.White)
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
                            PopRow(if (msg.id in m.bookmarks) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, if (msg.id in m.bookmarks) L("Remove bookmark") else L("Bookmark")) {
                                Store.editMeta(key) { if (msg.id in it.bookmarks) it.copy(bookmarks = it.bookmarks - msg.id) else it.copy(bookmarks = it.bookmarks + msg.id) }; close()
                            }
                            if (msg.out) PopRow(Icons.Outlined.Info, L("Info")) { infoMsg = msg; close() }
                            msg.media.firstOrNull { it.type == "image" || it.type == "video" || it.type == "sticker" }?.let { md ->
                                PopRow(Icons.Outlined.StickyNote2, if (md.type == "video") L("Make video sticker") else L("Make sticker")) {
                                    close()
                                    scope.launch {
                                        val f = Engine.mediaFile(if (md.type == "video") md.src.replace(".thumb.jpg", ".mp4") else md.src)
                                        val b = if (f == null || Engine.isPreviewOnly(md.src)) null else withContext(Dispatchers.IO) {
                                            if (md.type == "sticker") f.readBytes().also { StickerMaker.save(it) }
                                            else (if (md.type == "video") AnimatedStickerMaker.make(ctx, Uri.fromFile(f), true) else StickerMaker.make(ctx, Uri.fromFile(f), true, StickerMaker.AUTO))?.also { StickerMaker.save(it) }
                                        }
                                        if (f == null || Engine.isPreviewOnly(md.src)) Native.downloadMedia(sk(msg), md.src)
                                        Toast.makeText(ctx, if (b != null) L("Sticker saved") else if (f == null || Engine.isPreviewOnly(md.src)) L("Downloading…") else L("Could not make sticker"), Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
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
    val shiftOf = LocalTimeShift.current
    // seconds-precise time, revealed by dragging the conversation to the left
    Text(fullTime(msg), Modifier.align(Alignment.CenterEnd).padding(end = 2.dp).graphicsLayer { alpha = (-shiftOf() / 160f).coerceIn(0f, 1f) },
        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (p > 0.05f) Icon(Icons.AutoMirrored.Outlined.Reply, null, Modifier.align(Alignment.CenterStart).padding(horizontal = 14.dp)
        .size((14 + 12 * p).dp).graphicsLayer { alpha = p; scaleX = 0.6f + 0.4f * p; scaleY = 0.6f + 0.4f * p }, tint = if (p >= 1f) Color.White else Color.Gray)
    if (gIn && !grouped) {
        val nm = msg.sender.takeIf { it.isNotBlank() && !app.booper.engine.Contacts.isLid(it) } ?: "?"
        Box(Modifier.padding(start = 6.dp, top = 14.dp).size(28.dp).clip(CircleShape).background(Color.Black).border(1.dp, nameColor(nm).copy(alpha = 0.8f), CircleShape), contentAlignment = Alignment.Center) {
            Text(nm.trimStart('~', '+', ' ').take(1).uppercase().ifBlank { "?" }, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
            Native.senderAvatars[nm]?.let { AsyncImage(it, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop) }
        }
    }
    Column(Modifier.fillMaxWidth().padding(start = if (gIn) 40.dp else 0.dp).padding(top = if (grouped) 2.dp else 6.dp)
        .offset { IntOffset((drag + if (msg.out) shiftOf() else 0f).roundToInt(), 0) }
        .let { mod ->
            if (s.swipeReply) mod.pointerInput(msg.id) {
                detectHorizontalDragGestures(onDragEnd = { if (kotlin.math.abs(drag) > 300f) { if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); onReply() }; drag = 0f },
                    onDragCancel = { drag = 0f }) { _, d -> drag = (drag + d * 0.5f).coerceIn(0f, 320f) }
            } else mod
        },
        horizontalAlignment = if (msg.out) Alignment.End else Alignment.Start) {
        if (group && !msg.out && !grouped && msg.sender.isNotBlank() && !app.booper.engine.Contacts.isLid(msg.sender))
            Text(msg.sender, fontSize = 14.sp, color = nameColor(msg.sender), modifier = Modifier.padding(start = 16.dp, bottom = 3.dp), fontWeight = FontWeight.SemiBold)
        // a reply shows the quoted message inside the bubble (WhatsApp style); media-only replies get it on top
        if (msg.quoted.isNotBlank() && msg.text.isBlank()) Box(Modifier.widthIn(max = 300.dp).clip(shape).background(bg).padding(4.dp)) { QuoteBlock(msg, fg) }
        if (msg.viewOnce) ViewOnceCard(msg, bg, fg, shape, onLong)
        if (!msg.viewOnce) msg.media.forEach { md ->
            if (md.type == "audio") VoiceBubble(msg.id, md.src, md.dur, bg, fg, shape, onLong)
            else if (md.type == "file") FileCard(md, bg, fg, shape, onLong)
            else if (md.type == "shared") SharedVideoCard(md, bg, fg, shape, onLong, onReply)
            else if (md.type == "sticker" && md.src.endsWith(".webm")) VideoSticker(md.src, onLong)
            else {
                val previewOnly = Engine.isPreviewOnly(md.src)
                val model = mediaModel(md.src)
                Row(verticalAlignment = Alignment.CenterVertically) {
                if (msg.out && previewOnly && md.type == "image") DownloadDot { Native.downloadMedia(Ui.chatKey, md.src); Toast.makeText(ctx, L("Downloading…"), Toast.LENGTH_SHORT).show() }
                Box(Modifier.padding(vertical = 2.dp).widthIn(max = 300.dp).clip(RoundedCornerShape(s.bubbleRadius.dp))
                    .combinedClickable(onClick = {
                        if (obscure && !reveal) { reveal = true }
                        else if (previewOnly) { Native.downloadMedia(Ui.chatKey, md.src); Toast.makeText(ctx, L("Downloading…"), Toast.LENGTH_SHORT).show() }
                        else if (md.type == "video") { openVideo(ctx, md.src.replace(".thumb.jpg", ".mp4")) }
                        else { Nav.push(Screen.MediaView(md.src)) }
                    }, onLongClick = onLong)) {
                    // photos and videos get their real shape up front: the small preview WhatsApp sends would otherwise show tiny
                    val sized = md.type != "sticker" && (md.type == "video" || (md.w > 0 && md.h > 0))
                    val ratio = if (md.w > 0 && md.h > 0) (md.w.toFloat() / md.h).coerceIn(0.56f, 1.9f) else 0.75f
                    if (model != null && mv >= 0) AsyncImage(model, null, (if (sized) Modifier.width(260.dp).aspectRatio(ratio) else Modifier.widthIn(max = 300.dp).heightIn(max = if (md.type == "sticker") 170.dp else 440.dp))
                        .let { if (obscure && !reveal && Build.VERSION.SDK_INT >= 31) it.blur(24.dp) else it }, contentScale = if (sized) ContentScale.Crop else ContentScale.Fit)
                    else if (sized) Box(Modifier.width(260.dp).aspectRatio(ratio).background(Color(0xFF1C1C1E)))
                    else Box(Modifier.size(240.dp, 180.dp).background(MaterialTheme.colorScheme.surfaceVariant).clickable {
                        Native.downloadMedia(Ui.chatKey, md.src); Toast.makeText(ctx, L("Downloading…"), Toast.LENGTH_SHORT).show()
                    }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Download, null, Modifier.size(44.dp))
                    }
                    if (md.type == "video") Box(Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                }
                // full photo not on the phone yet: download button beside it (Beeper style)
                if (!msg.out && previewOnly && md.type == "image") DownloadDot { Native.downloadMedia(Ui.chatKey, md.src); Toast.makeText(ctx, L("Downloading…"), Toast.LENGTH_SHORT).show() }
                }
            }
        }
        val emojis = if (msg.viewOnce || msg.quoted.isNotBlank()) 0 else emojiOnly(msg.text)
        if (emojis > 0) Text(msg.text.trim(), fontSize = when (emojis) { 1 -> 64.sp; 2, 3 -> 48.sp; else -> 38.sp }, lineHeight = when (emojis) { 1 -> 72.sp; 2, 3 -> 56.sp; else -> 46.sp },
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp).combinedClickable(onClick = {}, onLongClick = { if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); onLong() }))
        else if (!msg.viewOnce && msg.text.length > LONG_TEXT) LongTextCard(msg.text, bg, fg, shape, onLong)
        else if (!msg.viewOnce && msg.text.isNotBlank()) {
            val url = if (s.linkPreviews) urlRe.find(msg.text)?.value else null
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.widthIn(max = 330.dp).clip(shape).background(bg).let { if (s.bubbleBorder) it.border(0.8.dp, Color.White.copy(alpha = 0.28f), shape) else it }
                    .combinedClickable(onClick = { if (obscure) reveal = !reveal }, onLongClick = { if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); onLong() })) {
                    if (msg.quoted.isNotBlank()) Box(Modifier.padding(start = 5.dp, end = 5.dp, top = 5.dp)) { QuoteBlock(msg, fg) }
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
        if (msg.failed.isNotBlank()) Text(if (msg.failed == "sending") L("Sending…") else L("Not sent") + " · " + L("Tap to retry"),
            Modifier.padding(horizontal = 10.dp, vertical = 2.dp).let { if (msg.failed != "sending") it.clickable { Native.retry(Ui.chatKey, msg) } else it },
            fontSize = 12.sp, color = if (msg.failed == "sending") MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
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

/** How far the chat is dragged to the left (px, <= 0): bubbles slide over and the exact times show. */
val LocalTimeShift = androidx.compose.runtime.staticCompositionLocalOf<() -> Float> { { 0f } }

private fun fullTime(m: Message): String =
    if (m.ts > 0) java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(m.ts)) else m.time

/** Quoted message inside a reply bubble: coloured bar, who wrote it, one or two lines of it. */
@Composable
private fun QuoteBlock(msg: Message, fg: Color) {
    val who = when { msg.quoteFrom == "me" -> L("You"); msg.quoteFrom.isNotBlank() && !app.booper.engine.Contacts.isLid(msg.quoteFrom) -> msg.quoteFrom; else -> "" }
    val bar = if (msg.quoteFrom == "me") MaterialTheme.colorScheme.primary else nameColor(who.ifBlank { "?" })
    Row(Modifier.widthIn(min = 120.dp, max = 300.dp).clip(RoundedCornerShape(10.dp)).background(fg.copy(alpha = 0.10f)).height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(bar))
        Column(Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
            if (who.isNotBlank()) Text(who, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = bar, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(msg.quoted, fontSize = 14.sp, color = fg.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Autoplay of shared videos (Settings › Media): muted and looped right in the chat. */
fun photoHd(): Boolean = Engine.appContext().getSharedPreferences("booper", 0).getBoolean("photoHd", true)

/** Long side 1600 px, JPEG 80, EXIF rotation applied. */
fun shrinkPhoto(bytes: ByteArray): ByteArray? = runCatching {
    val bo = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bo)
    var sample = 1; while (maxOf(bo.outWidth, bo.outHeight) / (sample * 2) >= 1600) sample *= 2
    var b = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val rot = runCatching { when (android.media.ExifInterface(bytes.inputStream()).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90; android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270; else -> 0 } }.getOrDefault(0)
    val scale = 1600f / maxOf(b.width, b.height)
    if (scale < 1f || rot != 0) {
        val mx = android.graphics.Matrix().apply { if (scale < 1f) postScale(scale, scale); if (rot != 0) postRotate(rot.toFloat()) }
        b = android.graphics.Bitmap.createBitmap(b, 0, 0, b.width, b.height, mx, true)
    }
    java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
}.getOrNull()

fun autoplayVideos(): Boolean = Engine.appContext().getSharedPreferences("booper", 0).getBoolean("autoplayVideos", false)

/**
 * A post / reel / TikTok someone shared: the preview fills the card, tap plays it full screen in Booper
 * (Instagram gives a direct video; TikTok plays in TikTok's own embedded player).
 */
@Composable
private fun SharedVideoCard(md: app.booper.data.Media, bg: Color, fg: Color, shape: Shape, onLong: () -> Unit, @Suppress("UNUSED_PARAMETER") onReply: () -> Unit) {
    var play by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val vid = remember(md.url) { Regex("/video/(\\d{8,})").find(md.url)?.groupValues?.get(1) ?: Regex("(\\d{15,})").find(md.url)?.groupValues?.get(1).orEmpty() }
    val isTikTok = md.url.contains("tiktok.com")
    val open: () -> Unit = {
        if (md.video.isNotBlank()) Player.open(md.video)
        else if (isTikTok && vid.isNotBlank()) { play = true }
        else if (md.url.isNotBlank()) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(md.url))) } }
        Unit
    }
    val tall = md.h > 0 && md.w > 0 && md.h > md.w
    Box(Modifier.padding(vertical = 2.dp).width(240.dp).height(if (tall || isTikTok || md.video.isNotBlank()) 380.dp else 260.dp).clip(shape).background(Color(0xFF111111))
        .combinedClickable(onClick = open, onLongClick = onLong), contentAlignment = Alignment.Center) {
        val model = mediaModel(md.src)
        if (md.video.isNotBlank() && autoplayVideos()) androidx.compose.ui.viewinterop.AndroidView({ c ->
            android.widget.VideoView(c).apply {
                setOnPreparedListener { p -> p.isLooping = true; p.setVolume(0f, 0f); start() }
                setOnErrorListener { _, _, _ -> true }
                setVideoURI(Uri.parse(md.video))
            }
        }, Modifier.fillMaxSize(), onRelease = { it.stopPlayback() })
        else if (model != null) AsyncImage(model, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (md.video.isNotBlank() || isTikTok) Box(Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(36.dp))
        }
        if (md.dur.isNotBlank()) Text(md.dur, Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 10.dp, vertical = 7.dp),
            color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (play) androidx.compose.ui.window.Dialog({ play = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            androidx.compose.ui.viewinterop.AndroidView({ c ->
                android.webkit.WebView(c).apply {
                    settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.mediaPlaybackRequiresUserGesture = false
                    settings.userAgentString = Engine.MOBILE_UA
                    runCatching { if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet()) }
                    android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    // HTML5 video in a WebView only plays with a chrome client attached
                    webChromeClient = android.webkit.WebChromeClient()
                    webViewClient = android.webkit.WebViewClient()
                    setBackgroundColor(android.graphics.Color.BLACK)
                    // TikTok's official embed player: progress bar, play/pause, sound
                    loadUrl("https://www.tiktok.com/player/v1/$vid?autoplay=1&progress_bar=1&play_button=1&volume_control=1&fullscreen_button=0&timestamp=1&loop=1&music_info=1&description=1&rel=0&native_context_menu=0")
                }
            }, Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), onRelease = { it.destroy() })
            IconButton({ play = false }, Modifier.align(Alignment.TopStart).statusBarsPadding()) { Icon(Icons.Outlined.Close, null, tint = Color.White) }
            if (md.url.isNotBlank()) TextButton({ runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(md.url))) } }, Modifier.align(Alignment.TopEnd).statusBarsPadding()) { Text("TikTok", color = Color.White) }
        }
    }
}

/** Animated video sticker (WebM): looped and muted, like Telegram/WhatsApp. */
@Composable
fun VideoSticker(src: String, onLong: () -> Unit = {}, size: androidx.compose.ui.unit.Dp = 170.dp) {
    val f = Engine.mediaFile(src)
    Box(Modifier.padding(vertical = 2.dp).size(size).combinedClickable(onClick = {}, onLongClick = onLong), contentAlignment = Alignment.Center) {
        if (f == null) Text("🏷", fontSize = 48.sp)
        else androidx.compose.ui.viewinterop.AndroidView({ c ->
            android.view.TextureView(c).apply {
                isOpaque = false
                surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                    var mp: MediaPlayer? = null
                    override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                        runCatching { mp = MediaPlayer().apply { setDataSource(f.absolutePath); setSurface(android.view.Surface(st)); isLooping = true; setVolume(0f, 0f); prepare(); start() } }
                    }
                    override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) {}
                    override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean { runCatching { mp?.release() }; mp = null; return true }
                    override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {}
                }
            }
        }, Modifier.fillMaxSize())
    }
}

/** Videos play in Booper's own full-screen player (hold for 2×, speed picker, download). */
private fun openVideo(ctx: Context, src: String) {
    val f = Engine.mediaFile(src)
    if (f == null) {
        if (src.startsWith("http")) Player.open(src) else { Native.downloadMedia(Ui.chatKey, src); Toast.makeText(ctx, L("Downloading…"), Toast.LENGTH_SHORT).show() }
        return
    }
    Player.open(src)
}

@Composable
private fun VoiceBubble(id: String, src: String, dur: String, bg: Color, fg: Color, shape: Shape, onLong: () -> Unit) {
    val f = Engine.mediaFile(src)
    val playing = Voice.playing == id
    val ctx = LocalContext.current
    val bars = remember(id) { val r = java.util.Random(id.hashCode().toLong()); List(34) { 0.25f + r.nextFloat() * 0.75f } }
    Row(Modifier.padding(vertical = 2.dp).widthIn(max = 330.dp).clip(shape).background(bg)
        .combinedClickable(onClick = {
            when {
                f != null -> Voice.toggle(id, f)
                src.startsWith("http") -> ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src)))
                else -> { Native.downloadMedia(Ui.chatKey, src); Toast.makeText(ctx, L("Downloading…"), Toast.LENGTH_SHORT).show() }
            }
        }, onLongClick = onLong).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, tint = fg, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(10.dp))
        Row(Modifier.height(34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            bars.forEach { h -> Box(Modifier.width(3.dp).height((34 * h).dp).clip(RoundedCornerShape(2.dp)).background(fg.copy(alpha = if (playing) 1f else 0.85f))) }
        }
        Spacer(Modifier.width(10.dp))
        Text(dur.ifBlank { "--:--" }, color = fg, fontSize = 17.sp)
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
            // the real phone number (WhatsApp's hidden LID ids are resolved), the network as its icon; no account name
            val phone by androidx.compose.runtime.produceState(initialValue = "", key) {
                value = if (acc?.network == Network.WHATSAPP && c?.group != true) withContext(Dispatchers.IO) { Native.phoneFor(key) } else ""
            }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Store.linked(key).mapNotNull { k -> Store.account(k.substringBefore('|'))?.network }.distinct().forEach { n -> NetTile(n, 20.dp); Spacer(Modifier.width(6.dp)) }
                if (phone.isNotBlank()) Text(phone, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
                    else {
                        // 3 lines first, tap "Read more" for the whole description
                        var full by remember(gDesc) { mutableStateOf(false) }
                        var cut by remember(gDesc) { mutableStateOf(false) }
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(linkified(gDesc), Modifier.padding(top = 4.dp), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface,
                                maxLines = if (full) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!full) cut = it.hasVisualOverflow })
                        }
                        if (cut || full) Text(if (full) L("Show less") else L("Read more"), Modifier.padding(top = 4.dp).clickable { full = !full },
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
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
        item { MenuRow(Icons.Outlined.Search, L("Search & Media")) { Nav.push(Screen.ChatSearch(key)) } }
        item { MenuRow(Icons.Outlined.Bookmark, L("Bookmarks"), trailing = { Icon(Icons.Outlined.ChevronRight, null) }) { dlg = "bm" } }
        item { MenuRow(if (m.muted) Icons.Outlined.Notifications else Icons.Outlined.NotificationsOff, if (m.muted) L("Unmute") else L("Mute")) { Store.editMeta(key) { it.copy(muted = !it.muted) } } }
        item { MenuRow(Icons.Outlined.Bedtime, if (m.snoozeUntil > System.currentTimeMillis()) L("Unsnooze") else L("Snooze")) {
            if (m.snoozeUntil > System.currentTimeMillis()) Store.editMeta(key) { it.copy(snoozeUntil = 0) } else { dlg = "snooze" } } }
        item { MenuRow(Icons.Outlined.FormatPaint, L("Appearance")) { dlg = "color" } }
        item { MenuRow(Icons.Outlined.ChatBubbleOutline, L("Bubble"), sub = listOf(L("Default"), L("Always"), L("Never"))[m.bubble.coerceIn(0, 2)]) {
            Store.editMeta(key) { it.copy(bubble = (it.bubble + 1) % 3) }
        } }
        if (acc?.network == Network.TIKTOK && c?.group != true) item {
            var streakDlg by remember { mutableStateOf(false) }
            MenuRow(Icons.Outlined.LocalFireDepartment, L("Keep streak"), sub = m.streakMsg.ifBlank { null }?.let { L("Daily") + ": " + it } ?: L("Off"),
                trailing = { BSwitch(m.streakMsg.isNotBlank()) { v -> if (v) streakDlg = true else Store.editMeta(key) { it.copy(streakMsg = "") } } }) { streakDlg = true }
            if (streakDlg) {
                var v by remember { mutableStateOf(m.streakMsg.ifBlank { "🔥" }) }
                AlertDialog(onDismissRequest = { streakDlg = false }, title = { Text(L("Keep streak")) }, text = {
                    Column {
                        Text(L("If you haven't written to this person by noon, Booper sends this once a day so the streak continues."), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("🔥", "❤️", "👋", "😘", "✨", "🫶").forEach { e -> Text(e, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { v = e }.padding(6.dp)) }
                        }
                        TextField(v, { v = it }, singleLine = true, placeholder = { Text("🔥") })
                    }
                }, confirmButton = { TextButton({ Store.editMeta(key) { it.copy(streakMsg = v.trim()) }; streakDlg = false }) { Text(L("Save")) } },
                    dismissButton = { TextButton({ Store.editMeta(key) { it.copy(streakMsg = "") }; streakDlg = false }) { Text(L("Off")) } })
            }
        }
        if (acc?.network?.kind == Kind.NATIVE) item {
            MenuRow(Icons.Outlined.Download, L("Media auto-download"), sub = listOf(L("Follow settings"), L("Always"), L("Never (preview only)"))[m.autoDl.coerceIn(0, 2)]) {
                Native.setChatAuto(key, (m.autoDl + 1) % 3)
            }
        }
        if (Store.linked(key).size > 1) {
            item {
                val ks = Store.linked(key)
                val cur = m.sendVia.takeIf { it in ks }
                val label = cur?.let { k -> Store.account(k.substringBefore('|'))?.let { a -> a.network.title + " (" + a.name + ")" } } ?: L("Most recent")
                MenuRow(Icons.AutoMirrored.Outlined.Forward, L("Send messages via"), sub = label) {
                    // cycles: most recent -> each network of the merged chat
                    val opts = listOf("") + ks
                    val next = opts[(opts.indexOf(cur ?: "") + 1) % opts.size]
                    ks.forEach { k -> Store.editMeta(k) { it.copy(sendVia = next) } }
                }
            }
            item { MenuRow(Icons.Outlined.ExpandMore, L("Show network switcher"), trailing = { BSwitch(m.showVia) { v -> Store.linked(key).forEach { k -> Store.editMeta(k) { it.copy(showVia = v) } } } }) {
                val v = !m.showVia; Store.linked(key).forEach { k -> Store.editMeta(k) { it.copy(showVia = v) } }
            } }
        }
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
        val sc by animateFloatAsState(scale, tween(220), label = "zoom")
        AsyncImage(mediaModel(src), null, Modifier.fillMaxSize().pointerInput(Unit) {
            // spring back when the finger lifts without closing
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do { val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final) } while (e.changes.any { it.pressed })
                dragY = 0f
            }
        }.pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { if (scale > 1f) { scale = 1f; off = Offset.Zero } else scale = 2.5f })
        }.pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
                scale = (scale * zoom).coerceIn(1f, 6f)
                if (scale == 1f) { off = Offset.Zero; dragY += pan.y; if (kotlin.math.abs(dragY) > 380f) { dragY = 0f; Nav.pop() } } else off += pan
            }
        }.graphicsLayer(scaleX = sc, scaleY = sc, translationX = off.x, translationY = off.y + dragY, alpha = 1f - (kotlin.math.abs(dragY) / 900f).coerceIn(0f, 0.6f)), contentScale = ContentScale.Fit)
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton({ scope.launch { localCopy(src)?.let { share(ctx, it) } } }) { Icon(Icons.Outlined.Share, null, tint = Color.White) }
            IconButton({ scope.launch { val f = localCopy(src); val ok = f != null && saveToGallery(ctx, f); Toast.makeText(ctx, if (ok) L("Saved to gallery") else L("Could not save"), Toast.LENGTH_SHORT).show() } }) {
                Icon(Icons.Outlined.Download, null, tint = Color.White)
            }
            // ⋮ menu: make a sticker from what is on screen (like WhatsApp), saved to the sticker drawer
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, null, tint = Color.White) }
                DropdownMenu(menu, { menu = false }, containerColor = Color(0xFF1C1C1E)) {
                    val isVideo = src.substringBefore('?').let { it.endsWith(".mp4") || it.endsWith(".webm") || it.endsWith(".thumb.jpg") }
                    fun makeSticker(animated: Boolean) {
                        menu = false
                        scope.launch {
                            val f = localCopy(if (animated) src.replace(".thumb.jpg", ".mp4") else src)
                            val b = if (f == null) null else withContext(Dispatchers.IO) {
                                val u = Uri.fromFile(f)
                                (if (animated) AnimatedStickerMaker.make(ctx, u, true) else StickerMaker.make(ctx, u, true, StickerMaker.AUTO))?.also { StickerMaker.save(it) }
                            }
                            Toast.makeText(ctx, if (b != null) L("Sticker saved") else L("Could not make sticker"), Toast.LENGTH_SHORT).show()
                        }
                    }
                    if (!isVideo) DropdownMenuItem(text = { Text(L("Make sticker"), color = Color.White) }, onClick = { makeSticker(false) },
                        leadingIcon = { Icon(Icons.Outlined.StickyNote2, null, tint = Color.White) })
                    if (isVideo) DropdownMenuItem(text = { Text(L("Make video sticker"), color = Color.White) }, onClick = { makeSticker(true) },
                        leadingIcon = { Icon(Icons.Outlined.PlayArrow, null, tint = Color.White) })
                    DropdownMenuItem(text = { Text(L("Share"), color = Color.White) }, onClick = { menu = false; scope.launch { localCopy(src)?.let { share(ctx, it) } } },
                        leadingIcon = { Icon(Icons.Outlined.Share, null, tint = Color.White) })
                }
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
    val mv by Engine.mediaVersion.collectAsState()
    val name = md.dur.substringBefore('|').ifBlank { "file" }
    val size = md.dur.substringAfter('|', "")
    val ext = name.substringAfterLast('.', "").lowercase()
    val f = remember(md.src, mv) { Engine.mediaFile(md.src)?.takeIf { it.length() > 0 } }
    var waiting by remember(md.src) { mutableStateOf(false) }
    var openAfter by remember(md.src) { mutableStateOf(false) }
    // first-page preview: the sender's thumbnail, or our own render of the PDF once it's here
    val thumb = remember(md.src, mv, f != null) { fileThumb(md.src, f, ext) }
    fun open(file: java.io.File) {
        val uri = FileProvider.getUriForFile(ctx, "app.booper.files", file)
        val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Toast.makeText(ctx, L("No app can open this file"), Toast.LENGTH_SHORT).show() }
    }
    LaunchedEffect(f != null, waiting) {
        if (f != null) { waiting = false; if (openAfter) { openAfter = false; open(f) } }
        else if (waiting) { kotlinx.coroutines.delay(120_000); if (waiting) { waiting = false; Toast.makeText(ctx, L("Download failed"), Toast.LENGTH_SHORT).show() } }
    }
    fun fetch(thenOpen: Boolean) { waiting = true; openAfter = thenOpen; Native.downloadMedia(Ui.chatKey, md.src) }
    Column(Modifier.padding(vertical = 2.dp).widthIn(max = 300.dp).clip(shape).background(bg)
        .combinedClickable(onClick = { if (f != null) open(f) else if (!waiting) fetch(true) }, onLongClick = onLong)) {
        if (thumb != null) androidx.compose.foundation.Image(thumb, null, Modifier.fillMaxWidth().heightIn(max = 170.dp).background(Color.White), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                if (waiting) CircularProgressIndicator(Modifier.size(24.dp), color = fg, strokeWidth = 2.5.dp)
                else Icon(Icons.Outlined.Description, null, tint = fg, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(name, color = fg, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(if (waiting) L("Downloading…") + (if (size.isNotBlank()) " · $size" else "")
                    else listOf(ext.uppercase().ifBlank { null }, size.ifBlank { null }).filterNotNull().joinToString(" · "), color = fg.copy(alpha = 0.65f), fontSize = 13.sp)
            }
            Spacer(Modifier.width(6.dp))
            // save to the phone's Download folder
            IconButton({
                if (f == null) { if (!waiting) fetch(false); Toast.makeText(ctx, L("Downloading…"), Toast.LENGTH_SHORT).show() }
                else { val ok = saveToDownloads(ctx, f, name); Toast.makeText(ctx, if (ok) L("Saved to Download") else L("Couldn't save"), Toast.LENGTH_SHORT).show() }
            }, Modifier.size(36.dp)) { Icon(Icons.Outlined.Download, null, tint = fg, modifier = Modifier.size(22.dp)) }
        }
    }
}

private fun fileThumb(src: String, f: java.io.File?, ext: String): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val tf = java.io.File(Engine.mediaDir(), src.removePrefix("bm:") + ".thumb.jpg")
    if (!tf.exists() && f != null && ext == "pdf") {
        android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            android.graphics.pdf.PdfRenderer(pfd).use { r ->
                r.openPage(0).use { pg ->
                    val w = 600; val h = (w.toFloat() * pg.height / pg.width).toInt().coerceAtMost(1200)
                    val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                    b.eraseColor(android.graphics.Color.WHITE)
                    pg.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    tf.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
                }
            }
        }
    }
    if (tf.exists()) android.graphics.BitmapFactory.decodeFile(tf.absolutePath)?.asImageBitmap() else null
}.getOrNull()

/** Copies a received file into the phone's Download folder. */
fun saveToDownloads(ctx: Context, f: java.io.File, name: String): Boolean = runCatching {
    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
    if (Build.VERSION.SDK_INT >= 29) {
        val cv = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime)
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = ctx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: return false
        ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } } ?: return false
    } else {
        @Suppress("DEPRECATION") val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
        f.copyTo(java.io.File(dir, name), overwrite = true)
    }
    true
}.getOrDefault(false)

private fun pdfFirstPage(ctx: Context, u: Uri): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    ctx.contentResolver.openFileDescriptor(u, "r")?.use { pfd ->
        android.graphics.pdf.PdfRenderer(pfd).use { r -> r.openPage(0).use { pg ->
            val w = 900; val h = (w.toFloat() * pg.height / pg.width).toInt().coerceAtMost(1800)
            val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888); b.eraseColor(android.graphics.Color.WHITE)
            pg.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); b.asImageBitmap()
        } }
    }
}.getOrNull()

/** Recorder bar: live waveform + timer while recording; then play / length / delete before sending. */
@Composable
private fun VoiceComposer(rec: Boolean, wave: List<Float>, start: Long, secs: Long, file: File?, mod: Modifier, onCancel: () -> Unit) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(rec) { while (rec) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(200) } }
    val el = if (rec) (now - start) / 1000 else secs
    val playing = Voice.playing == "draft"
    Row(mod.padding(start = 6.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF1C1C1E)).padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onCancel, Modifier.size(36.dp)) { Icon(Icons.Outlined.Close, null, tint = Color.White) }
        if (!rec && file != null) IconButton({ Voice.toggle("draft", file) }, Modifier.size(36.dp)) {
            Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, tint = Color.White)
        } else Box(Modifier.padding(horizontal = 8.dp).size(10.dp).clip(CircleShape).background(Color(0xFFFF4D4D)))
        androidx.compose.foundation.Canvas(Modifier.weight(1f).height(30.dp).padding(horizontal = 4.dp)) {
            val bars = (size.width / 5.dp.toPx()).toInt().coerceAtLeast(8)
            val src = if (rec) wave.takeLast(bars) else List(bars) { i -> wave.getOrElse(i * wave.size / bars) { 0.1f } }
            val bw = 2.6.dp.toPx(); val gap = size.width / bars
            src.forEachIndexed { i, a ->
                val h = (kotlin.math.sqrt(a) * size.height).coerceAtLeast(3.dp.toPx())
                drawRoundRect(Color.White.copy(alpha = if (rec) 0.9f else 0.75f), topLeft = androidx.compose.ui.geometry.Offset(i * gap, (size.height - h) / 2),
                    size = androidx.compose.ui.geometry.Size(bw, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw / 2))
            }
        }
        Text("%d:%02d".format(el / 60, el % 60), color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
private fun DownloadDot(click: () -> Unit) {
    Box(Modifier.padding(horizontal = 10.dp).size(44.dp).clip(CircleShape).border(1.5.dp, Color.White.copy(alpha = 0.8f), CircleShape).clickable(onClick = click), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Download, null, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

/** 1–5 when the message is only emoji (shown big, without a bubble), else 0. */
fun emojiOnly(text: String): Int {
    val t = text.trim()
    if (t.isEmpty() || t.length > 60) return 0
    val bi = java.text.BreakIterator.getCharacterInstance(); bi.setText(t)
    var n = 0; var st = bi.first(); var en = bi.next()
    while (en != java.text.BreakIterator.DONE) {
        val g = t.substring(st, en)
        if (g.isBlank()) { st = en; en = bi.next(); continue }
        val cp = g.codePointAt(0)
        val emoji = cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF || cp in 0x2190..0x21FF || cp in 0x2300..0x23FF ||
            cp == 0x00A9 || cp == 0x00AE || cp == 0x203C || cp == 0x2049 || cp == 0x2122 || cp == 0x3030 || cp == 0x303D || g.contains('\uFE0F') || g.contains('\u20E3')
        if (!emoji) return 0
        if (++n > 5) return 0
        st = en; en = bi.next()
    }
    return n
}

/** Messages longer than this show as a text-file card with a preview; tap reads the whole text. */
private const val LONG_TEXT = 1200

@Composable
private fun LongTextCard(text: String, bg: Color, fg: Color, shape: Shape, onLong: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 2.dp).widthIn(max = 300.dp).clip(shape).background(bg)
        .combinedClickable(onClick = { open = true }, onLongClick = onLong).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Description, null, tint = fg, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(L("Long message"), color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("TXT · " + L("%d characters").format(text.length), color = fg.copy(alpha = 0.65f), fontSize = 12.sp)
            }
        }
        Text(text.take(400), color = fg.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(L("Tap to read"), color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
    }
    if (open) androidx.compose.ui.window.Dialog({ open = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ open = false }) { Icon(Icons.Outlined.Close, null, tint = Color.White) }
                Text(L("Long message"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            }
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(linkified(text), color = Color.White, fontSize = 16.sp, lineHeight = 23.sp,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp))
            }
        }
    }
}

/** WhatsApp view-once: one tap opens it, then it's gone. */
@Composable
private fun ViewOnceCard(msg: Message, bg: Color, fg: Color, shape: Shape, onLong: () -> Unit) {
    val ctx = LocalContext.current
    val mv by Engine.mediaVersion.collectAsState()
    val md = msg.media.firstOrNull()
    val video = md?.type == "video"
    val full = md?.let { if (video) it.src.replace(".thumb.jpg", ".mp4") else it.src }
    val ready = remember(full, mv) { full != null && Engine.mediaFile(full) != null && !Engine.isPreviewOnly(full) }
    val (label, sub) = when {
        msg.text == "vo:opened" -> L("Opened") to null
        md == null -> L("View-once message") to L("Waiting for your phone to send it")
        msg.out -> (if (video) L("Video") else L("Photo")) to L("View once")
        !ready -> (if (video) L("Video") else L("Photo")) to L("Downloading…")
        else -> (if (video) L("Video") else L("Photo")) to L("View once · tap to open")
    }
    LaunchedEffect(md?.src) { if (md != null && !msg.out && !ready) Native.downloadMedia(Ui.chatKey, md.src) }
    Row(Modifier.padding(vertical = 2.dp).clip(shape).background(bg)
        .combinedClickable(onClick = {
            if (md != null && !msg.out && msg.text != "vo:opened") {
                if (!ready) { Native.downloadMedia(Ui.chatKey, md.src); Toast.makeText(ctx, L("Downloading…"), Toast.LENGTH_SHORT).show() }
                else Native.openViewOnce(Ui.chatKey, msg) { if (video) Player.open(full!!) else Nav.push(Screen.MediaView(full!!)) }
            }
        }, onLongClick = onLong).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).clip(CircleShape).border(1.6.dp, fg.copy(alpha = if (msg.text == "vo:opened") 0.4f else 1f), CircleShape), contentAlignment = Alignment.Center) {
            if (md != null && !msg.out && !ready && msg.text != "vo:opened") CircularProgressIndicator(Modifier.size(18.dp), color = fg, strokeWidth = 2.dp)
            else Text("1", color = fg.copy(alpha = if (msg.text == "vo:opened") 0.4f else 1f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, color = fg.copy(alpha = if (msg.text == "vo:opened") 0.6f else 1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (sub != null) Text(sub, color = fg.copy(alpha = 0.6f), fontSize = 12.sp)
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
