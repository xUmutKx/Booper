@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.booper.ui

import kotlinx.coroutines.flow.first
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.VerticalSplit
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Poll
import app.booper.engine.VoiceText
import app.booper.engine.MsgTranslate
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Gif
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.KeyboardArrowUp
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
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.MotionPhotosOn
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
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.PhoneAndroid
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
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.paint
import androidx.compose.ui.text.withLink
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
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
import app.booper.engine.Split
import app.booper.engine.Notifier
import app.booper.service.ActionReceiver
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.math.roundToInt

private fun mediaModel(src0: String): Any? { val src = src0.substringBefore("#v="); return Engine.mediaFile(src) ?: src.takeIf { it.startsWith("http") } }

/** Shared player for voice messages: seek, speed, progress. */
/** The file of a voice message, fetched first when it is not here yet; Instagram gives an address, the others a name. */
internal suspend fun voiceFile(key: String, src: String): File? {
    if (!src.startsWith("http")) {
        Engine.mediaFile(src)?.let { return it }
        Native.downloadMedia(key, src)
        for (i in 0 until 60) { kotlinx.coroutines.delay(500); Engine.mediaFile(src)?.let { return it } }
        return null
    }
    val kept = File(Engine.mediaDir(), Engine.hash(src.substringBefore('?')) + ".m4a")
    if (kept.exists()) return kept
    return withContext(Dispatchers.IO) { runCatching {
        val part = File(kept.path + ".part")
        URL(src).openConnection().apply { connectTimeout = 12_000; readTimeout = 20_000 }.getInputStream().use { i -> part.outputStream().use { i.copyTo(it) } }
        kept.takeIf { part.renameTo(kept) }
    }.getOrNull() }
}

object Voice {
    private var mp: MediaPlayer? = null
    var playing by mutableStateOf<String?>(null)
    var current by mutableStateOf<String?>(null)
    var speed by mutableStateOf(1f)
    var paused by mutableStateOf(false)
    private var file: File? = null
    private var lastPos = 0
    /** The chat whose voice messages follow one another; "" plays just this one. */
    private var chat = ""
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)
    private var follow: kotlinx.coroutines.Job? = null
    private var quiet: kotlinx.coroutines.Job? = null
    fun start(id: String, f: File, key: String = "") {
        stop()
        runCatching {
            // goes on with the screen off
            mp = MediaPlayer().apply { setWakeMode(Engine.appContext(), android.os.PowerManager.PARTIAL_WAKE_LOCK); setDataSource(f.absolutePath)
                setOnCompletionListener { lastPos = 0; paused = true; playing = null; next(id) }; prepare(); applySpeed(this); start() }
            file = f; playing = id; current = id; paused = false; chat = key
            if (key.isNotEmpty()) { speed = app.booper.data.Extra.speed(key); mp?.let { applySpeed(it) } }
            if (app.booper.engine.Silence.skip && (mp?.duration ?: 0) > 15_000) quiet = scope.launch {
                val left = withContext(Dispatchers.Default) { app.booper.engine.Silence.find(f) }.toMutableList()
                // every pause is jumped over once, so going back to it still plays it
                while (left.isNotEmpty() && current == id) {
                    val p = mp ?: break
                    if (playing == id) runCatching {
                        val at = p.currentPosition
                        left.firstOrNull { (a, b) -> at in (a + 200)..(b - 400) }?.let { x -> left.remove(x); p.seekTo((x.second - 200).toLong(), MediaPlayer.SEEK_CLOSEST) }
                    }
                    kotlinx.coroutines.delay(80)
                }
            }
        }
    }
    /** The voice message after [id] in the same chat plays by itself. */
    private fun next(id: String) {
        val key = chat; if (key.isEmpty()) return
        // the phone must not fall asleep while the next one is fetched
        val awake = Engine.appContext().getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "booper:voice")
        follow = scope.launch {
            runCatching { awake.acquire(45_000) }
            try {
                val all = withContext(Dispatchers.Default) { app.booper.data.Timeline.merge(Store.linked(key).map { it to Store.messages.value[it].orEmpty() }) }
                val at = all.first.indexOfFirst { it.id == id }; if (at < 0) return@launch
                val n = all.first.drop(at + 1).firstOrNull { m -> !m.viewOnce && !m.deleted && m.media.any { it.type == "audio" } } ?: return@launch
                val f = voiceFile(all.second[n.id] ?: key, n.media.first { it.type == "audio" }.src) ?: return@launch
                if (current == id && playing == null) { follow = null; start(n.id, f, key) }
            } finally { runCatching { if (awake.isHeld) awake.release() } }
        }
    }
    private fun applySpeed(p: MediaPlayer) { runCatching { p.playbackParams = p.playbackParams.setSpeed(speed) } }
    fun toggle(id: String, f: File, key: String = "") {
        follow?.cancel(); follow = null
        if (current == id && mp != null) {
            val p = mp!!
            if (playing == id) { p.pause(); playing = null; paused = true } else { applySpeed(p); p.start(); playing = id; paused = false }
            return
        }
        start(id, f, key)
    }
    fun cycleSpeed() {
        speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; else -> 1f }
        if (chat.isNotEmpty()) app.booper.data.Extra.put("speed_$chat", speed)
        mp?.let { p -> if (playing != null) applySpeed(p) }
    }
    val label: String get() = when (speed) { 1f -> "1x"; 1.25f -> "1.25x"; 1.5f -> "1.5x"; else -> "2x" }
    fun position(id: String): Float { val p = mp ?: return 0f; if (current != id) return 0f; return runCatching { p.currentPosition.toFloat() / p.duration.coerceAtLeast(1) }.getOrDefault(0f) }
    fun millis(id: String): Int = if (current == id) runCatching { mp?.currentPosition ?: 0 }.getOrDefault(0) else 0
    fun total(id: String): Int = if (current == id) runCatching { mp?.duration ?: 0 }.getOrDefault(0) else 0
    fun seek(id: String, f: File, frac: Float, key: String = "") {
        if (current != id || mp == null) { start(id, f, key) }
        mp?.let { p -> runCatching { p.seekTo((p.duration * frac.coerceIn(0f, 1f)).toInt()) } }
    }
    fun stop() { follow?.cancel(); follow = null; quiet?.cancel(); quiet = null; runCatching { mp?.stop(); mp?.release() }; mp = null; playing = null; current = null; paused = false; chat = "" }
}

/** Where a chat was left: "p" a message and how far it was scrolled, or "e" the newest message of that time. */
private object LeftAt {
    private fun sp() = Engine.appContext().getSharedPreferences("places", 0)
    fun put(key: String, end: Boolean, id: String, off: Int) = sp().edit().putString(key, "${if (end) "e" else "p"}|$off|$id").apply()
    fun get(key: String): Triple<Boolean, Int, String>? = sp().getString(key, null)?.split('|', limit = 3)?.takeIf { it.size == 3 }?.let { Triple(it[0] == "e", it[1].toIntOrNull() ?: 0, it[2]) }
}

/** Ids of the messages among the last [unread] ones of others that mention me, the oldest first. */
fun waitingMentions(msgs: List<Message>, unread: Int): List<String> {
    if (unread <= 0) return emptyList()
    val out = ArrayList<String>(); var n = 0
    for (i in msgs.indices.reversed()) { val x = msgs[i]; if (x.out) continue; if (x.mention) out += x.id; if (++n >= unread) break }
    return out.reversed()
}

@Composable
fun ChatScreen(key: String) = ChatView(key, quick = false)

@Composable
fun ChatView(key: String, quick: Boolean, bubble: Boolean = false, split: Boolean = false, onClose: () -> Unit = { Nav.pop() }) {
    // merged chats: one timeline, the composer sends through the chosen network ("via")
    var via by remember(key) { mutableStateOf(Store.sendTarget(key)) }
    androidx.compose.runtime.CompositionLocalProvider(LocalChat provides via) { ChatViewInner(via, key, quick, bubble, split, onClose) { via = it } }
}

@Composable
private fun ChatViewInner(key: String, home: String, quick: Boolean, bubble: Boolean, split: Boolean, onClose: () -> Unit, onVia: (String) -> Unit) {
    val chatsAll by Store.chats.collectAsState()
    val chat = Store.chat(home) ?: Store.chat(key)
    val readOnly = chatsAll[key.substringBefore('|')]?.firstOrNull { it.key == key }?.readOnly == true
    val acc = Store.account(key.substringBefore('|'))
    val metaAll by Store.meta.collectAsState()
    val s by Prefs.s.collectAsState()
    val mv by Engine.mediaVersion.collectAsState()
    val m = metaAll[key] ?: ChatMeta()
    val links = remember(metaAll, home) { Store.linked(home) }
    val lists = messagesOf(links).mapIndexed { i, l -> links[i] to l }
    val timeline = remember(links, lists.map { it.second }) { app.booper.data.Timeline.merge(lists) }
    val msgs = timeline.first
    fun sk(x: Message) = timeline.second[x.id] ?: key
    // one entry per network: several ids of a person on the same network are a single chat
    val channels = remember(metaAll, home) { Store.channels(home) }
    var text by remember { mutableStateOf(Ui.drafts[key] ?: "") }
    // the field with its cursor; text set from elsewhere puts the cursor at the end
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    val typed = if (field.text == text) field else TextFieldValue(text, TextRange(text.length))
    fun put(v: TextFieldValue) { field = v; text = v.text }
    LaunchedEffect(key) { withContext(Dispatchers.IO) { Native.loadPeople(key) }; Native.nameOld(key.substringBefore('|'), key) }
    // TikTok videos sent in a chat are fetched when one is tapped, not ahead of time: that was half a gigabyte nobody watched
    // a chat that is sliding out must not take this back
    SideEffect { if (bubble || Engine.visibleChat == null || Engine.visibleChat == key) Ui.chatKey = key }
    var attach by remember { mutableStateOf(false) }
    // "Gallery" makes the pictures under the buttons tall instead of opening another screen
    var bigGrid by remember(attach) { mutableStateOf(false) }
    var burst by remember { mutableStateOf<String?>(null) }
    var callDlg by remember { mutableStateOf(false) }
    if (callDlg) CallDialog(key) { callDlg = false }
    var stickers by remember { mutableStateOf(false) }
    var previewAt by remember { mutableStateOf<Int?>(null) }
    var hideIn by remember { mutableStateOf<Uri?>(null) }
    var drawOn by remember { mutableStateOf<Uri?>(null) }
    var cutIn by remember { mutableStateOf<Uri?>(null) }
    var forward by remember { mutableStateOf<Message?>(null) }
    burst?.let { EmojiBurst(it) { burst = null } }
    // a message that is only a heart, a flame or the like, sent or just come in, fills the screen for a moment
    var greeted by remember(key) { mutableStateOf(msgs.lastOrNull()?.id) }
    var burstAt by remember(key) { mutableStateOf(0L) }
    // one that came while nobody looked plays when the chat is opened: once
    LaunchedEffect(key, msgs.isEmpty()) {
        val last = msgs.lastOrNull() ?: return@LaunchedEffect; if (quick) return@LaunchedEffect
        val seen = app.booper.data.Extra.long("burst_$key")
        val m0 = msgs.takeLast(30).lastOrNull { !it.out && it.media.isEmpty() && it.ts > seen && System.currentTimeMillis() - it.ts < 3 * 86_400_000L && burstOf(it.text) != null } ?: return@LaunchedEffect
        // the first time only what still counts as new is played, or old ones would come again after the update
        app.booper.data.Extra.put("burst_$key", last.ts.coerceAtLeast(m0.ts))
        if (seen == 0L && System.currentTimeMillis() - m0.ts > 86_400_000L) return@LaunchedEffect
        kotlinx.coroutines.delay(450); burstAt = System.currentTimeMillis(); burst = burstOf(m0.text)
    }
    LaunchedEffect(key, msgs.lastOrNull()?.id) {
        val n = msgs.lastOrNull() ?: return@LaunchedEffect
        val first = greeted == null; if (n.id == greeted) return@LaunchedEffect
        greeted = n.id
        // the id changes once more when the network has taken it
        if (first || quick || n.media.isNotEmpty() || (n.ts > 0 && System.currentTimeMillis() - n.ts > 60_000) || System.currentTimeMillis() - burstAt < 6000) return@LaunchedEffect
        burstOf(n.text)?.let { burstAt = System.currentTimeMillis(); burst = it; app.booper.data.Extra.put("burst_$key", n.ts) }
    }
    var emojis by remember { mutableStateOf(false) }
    var schedule by remember { mutableStateOf(false) }
    var holdSend by remember { mutableStateOf(false) }
    var splitting by remember { mutableStateOf(false) }
    var quotes by remember(key) { mutableStateOf(listOf<Message>()) }
    var replyIfSilent by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var issueFrom by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Message?>(null) }
    var heldPile by remember { mutableStateOf<List<Message>>(emptyList()) }
    val ticked = remember(key) { androidx.compose.runtime.mutableStateMapOf<String, Message>() }
    androidx.activity.compose.BackHandler(ticked.isNotEmpty()) { ticked.clear() }
    var reply by remember { mutableStateOf<Message?>(null) }
    // "Reply" pressed in the photo/video viewer
    LaunchedEffect(Ui.replyTo) { Ui.replyTo?.let { reply = it; Ui.replyTo = null } }
    var editing by remember { mutableStateOf<Message?>(null) }
    // the unsent text is kept while typing already, so it survives the app being closed; an edit of an old message is no draft
    LaunchedEffect(text, editing) { if (editing == null) { kotlinx.coroutines.delay(400); Ui.setDraft(key, text) } }
    DisposableEffect(key) { onDispose { if (editing == null) Ui.setDraft(key, text) } }
    var pending by remember(key) { mutableStateOf(app.booper.engine.AiDrafts.picked(key)) }
    // what was attached but not sent is still there the next time
    LaunchedEffect(key, pending) { withContext(Dispatchers.IO) { app.booper.engine.AiDrafts.keepPicked(key, pending) } }
    var hd by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf<String?>(null) }
    var recording by remember { mutableStateOf<MediaRecorder?>(null) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    GroupFacesFor(key)
    val list = rememberLazyListState()
    val firstUnread = remember(key) { chat?.unread ?: 0 }
    val opened = remember(key) { System.currentTimeMillis() - 5000 }
    var replied by remember(key) { mutableStateOf(false) }
    val camFile = remember { File(Engine.mediaDir(), "camera_${System.currentTimeMillis()}.jpg") }
    var recFile by remember { mutableStateOf(File(Engine.mediaDir(), "voice_${System.currentTimeMillis()}.ogg")) }
    val recWave = remember { androidx.compose.runtime.mutableStateListOf<Float>() }
    var recStart by remember { mutableStateOf(0L) }
    var recAac by remember { mutableStateOf(false) }
    var voiceDraft by remember { mutableStateOf<File?>(null) }
    var voiceSecs by remember { mutableStateOf(0L) }
    // the part of the recording that is sent, and the file it was already cut into
    var voicePart by remember { mutableStateOf(0f to 1f) }
    var voiceCut by remember { mutableStateOf<Pair<Pair<Float, Float>, File>?>(null) }
    /** What was recorded and not sent is written down: leaving the chat, a call or a crash does not lose it. */
    fun keepVoice(done: Boolean) = app.booper.data.Extra.put("voice_$key", org.json.JSONObject().put("f", recFile.name).put("s", voiceSecs).put("at", recStart).put("aac", recAac).put("done", done).put("w", org.json.JSONArray(recWave.map { (it * 100).toInt() })).toString())
    fun dropVoice() = app.booper.data.Extra.put("voice_$key", "")
    fun endRecording() {
        val r = recording ?: return
        runCatching { r.stop() }; r.release(); recording = null
        voiceSecs = ((System.currentTimeMillis() - recStart) / 1000).coerceAtLeast(1)
        voiceDraft = if (recFile.length() > 1000) recFile else null
        if (voiceDraft != null) keepVoice(true) else dropVoice()
    }
    LaunchedEffect(key) {
        if (recording != null || voiceDraft != null) return@LaunchedEffect
        val o = app.booper.data.Extra.text("voice_$key").takeIf { it.isNotEmpty() }?.let { runCatching { org.json.JSONObject(it) }.getOrNull() } ?: return@LaunchedEffect
        val f = File(Engine.mediaDir(), o.optString("f")); recAac = o.optBoolean("aac")
        // cut off by a crash: an OGG file can be played up to there, an M4A one has no end and cannot
        if (f.length() <= 1000 || (!o.optBoolean("done") && recAac)) { dropVoice(); return@LaunchedEffect }
        recFile = f; recStart = o.optLong("at")
        voiceSecs = if (o.optBoolean("done")) o.optLong("s", 1) else ((f.lastModified() - recStart) / 1000).coerceAtLeast(1)
        recWave.clear(); o.optJSONArray("w")?.let { w -> for (i in 0 until w.length()) recWave.add(w.optInt(i) / 100f) }
        voicePart = 0f to 1f; voiceCut = null; voiceDraft = f
    }
    // out of sight Android gives no sound to a recording: it ends there and waits to be sent
    val recView = androidx.compose.ui.platform.LocalView.current
    val recLife = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(recording != null) {
        val on = recording != null
        if (on) recView.keepScreenOn = true
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) endRecording() }
        if (on) recLife.lifecycle.addObserver(o)
        onDispose { if (on) { recLife.lifecycle.removeObserver(o); recView.keepScreenOn = false } }
    }
    DisposableEffect(key) { onDispose { endRecording() } }

    // beside the open list the words of the whole app would change: only the keyboard follows there
    if (!quick && !split && !Nav.wide) DisposableEffect(m.lang) { chatLang = m.lang; onDispose { chatLang = "" } }
    DisposableEffect(key) {
        if (!bubble) Engine.visibleChat = key
        Engine.openChat(key)
        Store.linked(key).forEach { k -> if (k != key) { Engine.openChat(k); Engine.closeChat(k) } }
        Engine.seen(key, keepNotice = bubble)
        onDispose {
            // with two panes the next chat is already open by now
            if (!bubble) Engine.leftChat(key)
            Voice.stop()
            Store.editMeta(key) { it.copy(lastSeenMsg = Store.messages.value[key]?.lastOrNull()?.id ?: it.lastSeenMsg) }
            Engine.closeChat(key)
            if (!quick && !bubble) app.booper.engine.AutoArchive.onLeave(key, replied)
        }
    }
    // back from another app: what came in the meantime is read now (a locked app takes this screen away first)
    val front by Engine.front.collectAsState()
    if (bubble) DisposableEffect(key, recLife) {
        fun fold() = Engine.bubbleUp.update { it - key }
        val o = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) Engine.bubbleUp.update { it + key } else if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) fold()
        }
        recLife.lifecycle.addObserver(o)
        onDispose { recLife.lifecycle.removeObserver(o); fold() }
    }
    val up by Engine.bubbleUp.collectAsState()
    val here = if (bubble) key in up else remember(front, up) { Engine.isOpen(key) }
    LaunchedEffect(key, here) { if (here) { kotlinx.coroutines.delay(400); if (Engine.isOpen(key)) Engine.seen(key, keepNotice = bubble) } }
    var newBelow by remember { mutableStateOf(0) }
    // unread messages that mention me, the oldest first: those waiting when the chat was opened and what comes meanwhile
    val mentions = remember(key) { androidx.compose.runtime.mutableStateListOf<String>() }
    val mentionsKnown = remember(key) { HashSet<String>() }
    var mentionsRead by remember(key) { mutableStateOf(false) }
    if (chat?.group == true) LaunchedEffect(key, msgs.size) {
        if (msgs.isEmpty()) return@LaunchedEffect
        if (!mentionsRead) { mentionsRead = true; val w = waitingMentions(msgs, firstUnread); mentionsKnown += msgs.map { it.id }; mentions.addAll(w) }
        else msgs.takeLast(50).forEach { x -> if (mentionsKnown.add(x.id) && x.mention && !x.out && x.ts >= opened) mentions.add(x.id) }
    }
    var seek by remember { mutableStateOf<Message?>(null) }
    var lastSize by remember { mutableStateOf(msgs.size) }
    var lastId by remember { mutableStateOf(msgs.lastOrNull()?.id) }
    // "continue where I left off": false until the list stands at the old place, nothing else may scroll before that
    val keep = s.keepPlace && !quick
    var placed by remember { mutableStateOf(!keep || Ui.jump.isNotEmpty()) }
    LaunchedEffect(msgs.size) {
        val added = msgs.size - lastSize; lastSize = msgs.size
        // older ones that came in at the top move nothing
        val newest = msgs.lastOrNull()?.id; val same = newest == lastId; lastId = newest
        if (same) return@LaunchedEffect
        // older pages are coming in to find a quoted message: that has its own place to scroll to
        if (seek != null || !placed) return@LaunchedEffect
        if (list.firstVisibleItemIndex < 3) { newBelow = 0; list.animateScrollToItem(0) }
        else if (added in 1..3 && msgs.lastOrNull()?.out == true) { newBelow = 0; list.animateScrollToItem(0) }
        else if (added in 1..50 && msgs.lastOrNull()?.out == false) newBelow += added
    }
    val web = acc?.network?.kind == Kind.WEB
    LaunchedEffect(list) { androidx.compose.runtime.snapshotFlow { list.firstVisibleItemIndex }.collect { if (it < 2) newBelow = 0 } }
    LaunchedEffect(mv, msgs.size, m.gallery) { if (m.gallery) withContext(Dispatchers.IO) { exportChatMedia(ctx, home) } }
    // older messages are asked for some way before the top is reached, so scrolling does not stop there
    val nearTop by remember { androidx.compose.runtime.derivedStateOf { list.layoutInfo.let { l -> l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - if (web) 1 else 15 } } }
    val olderNow = links.map { Native.older[it] }
    LaunchedEffect(nearTop, msgs.size, olderNow, placed) { if (nearTop && placed && msgs.size >= (if (web) 20 else 1)) { kotlinx.coroutines.delay(300); Engine.loadMoreAll(home) } }

    // opened from the bookmarks: go to that message
    LaunchedEffect(Ui.jump) { val id = Ui.jump; if (id.isNotEmpty()) { kotlinx.coroutines.delay(350); seek = Message("", false, "", replyId = id); Ui.jump = "" } }
    // a tap on a quoted message goes to the original
    var flash by remember { mutableStateOf("") }
    val byId = remember(msgs) { msgs.associateBy { it.id } }
    fun quotedOf(x: Message, all: List<Message>): Message? = all.firstOrNull { x.replyId.isNotEmpty() && it.id == x.replyId }
        ?: x.quoted.trim().takeIf { it.isNotEmpty() && x.replyId.isEmpty() }?.let { q -> all.lastOrNull { it.ts < x.ts && it.id != x.id && it.text.isNotBlank() && (it.text.trim() == q || (q.length > 20 && it.text.trim().startsWith(q.trimEnd('…', '.')))) } }

    var large by remember { mutableStateOf<Triple<Uri, String, Long>?>(null) }
    /** Those of the picked pictures and videos that can be opened only once. */
    var single by remember(key) { mutableStateOf(setOf<Uri>()) }
    /** Which picture of the gallery an edited one was made from. */
    var madeFrom by remember(key) { mutableStateOf(mapOf<Uri, Uri>()) }
    fun swap(old: Uri, new: Uri, mime: String) { madeFrom = madeFrom + (new to (madeFrom[old] ?: old)); pending = pending.map { if (it.first == old) new to mime else it }; if (old in single) single = single - old + new }
    fun queue(uri: Uri, mime: String? = null) { pending = pending + (uri to mime) }
    large?.let { (uri, mime, size) ->
        val video = mime.removePrefix("doc:").startsWith("video/")
        AlertDialog(onDismissRequest = { large = null }, title = { Text(L("Large file")) },
            text = { Text(L("It is too big for one message and can go in %d parts.").format(Split.parts(key, size)) + if (video) "\n" + L("A video is cut into parts that each play by themselves.") else "") },
            confirmButton = { TextButton({
                large = null; replied = true
                val name = displayName(ctx, uri)
                if (!video) Split.send(ctx, key, uri, name, size)
                else scope.launch {
                    Toast.makeText(ctx, L("Cutting the video…"), Toast.LENGTH_SHORT).show()
                    val clip = withContext(Dispatchers.IO) { VideoCut.info(ctx, uri) }
                    if (clip == null) { Split.send(ctx, key, uri, name, size); return@launch }
                    // cuts fall on whole frames, so one spare part leaves room
                    val n = Split.parts(key, size) + 1
                    for (i in 0 until n) {
                        val f = VideoCut.run(ctx, uri, clip, clip.ms * i / n, clip.ms * (i + 1) / n, 0, 0) {}
                        if (f == null || f.length() > Split.limit(key)) { Split.send(ctx, key, uri, name, size); break }
                        Native.sendStream(key, "video/mp4", "video_${i + 1}.mp4", "${i + 1}/$n") { f.inputStream() }.join(); f.delete()
                    }
                }
            }) { Text(L("Send")) } },
            dismissButton = { TextButton({ large = null }) { Text(L("Cancel")) } })
    }
    fun sendBytes(uri: Uri, forcedMime: String? = null, caption: String = text.trim(), once: Boolean = false, answer: String = "") = scope.launch {
        val cr = ctx.contentResolver
        val mime = forcedMime ?: cr.getType(uri) ?: "application/octet-stream"
        // too large for one message: offered in parts, before it is read into memory
        val whole = withContext(Dispatchers.IO) { Split.size(ctx, uri) }
        if (whole > Split.limit(key)) {
            if (acc?.network?.kind == app.booper.data.Kind.NATIVE) large = Triple(uri, mime, whole)
            else Toast.makeText(ctx, L("File too large"), Toast.LENGTH_SHORT).show()
            return@launch
        }
        if (!mime.startsWith("image/") && acc?.network?.kind == app.booper.data.Kind.NATIVE) {
            val app = ctx.applicationContext
            Native.sendStream(key, mime, withContext(Dispatchers.IO) { displayName(ctx, uri) }, caption, once, answer) { app.contentResolver.openInputStream(uri) }; replied = true
            return@launch
        }
        val read = withContext(Dispatchers.IO) { try { cr.openInputStream(uri)?.use { it.readBytes() } } catch (e: OutOfMemoryError) { null } }
        if (read == null) { Toast.makeText(ctx, L("File too large"), Toast.LENGTH_SHORT).show(); return@launch }
        var bytes: ByteArray = read
        var outMime = mime
        if (!hd && mime.startsWith("image/") && !mime.contains("gif")) {
            // SD: 1280px JPEG, upright. A live photo keeps the short video behind it.
            withContext(Dispatchers.IO) {
                runCatching {
                    val small = app.booper.engine.Upright.jpeg(bytes, 1280, 78) ?: return@runCatching
                    val all = small + ((if (acc?.network == Network.WHATSAPP && !once) app.booper.engine.Upright.clip(bytes) else null) ?: ByteArray(0))
                    if (all.size < bytes.size) { bytes = all; outMime = "image/jpeg" }
                }
            }
        }
        if (bytes.size > 90 * 1024 * 1024) { Toast.makeText(ctx, L("File too large"), Toast.LENGTH_SHORT).show(); return@launch }
        val name = displayName(ctx, uri).let { if (outMime != mime && outMime == "image/jpeg") it.substringBeforeLast('.') + ".jpg" else it }
        Engine.sendFile(key, name, outMime, bytes, caption, once = once, replyTo = answer); replied = true
    }
    LaunchedEffect(key) {
        // content shared into Booper from another app: it waits in the box, sending is a press of its own
        Ui.share?.let { sh ->
            Ui.share = null
            if (sh.text.isNotBlank()) text = sh.text
            sh.uris.forEach { queue(it) }
        }
    }
    var newPoll by remember { mutableStateOf(false) }
    if (newPoll) PollDialog({ newPoll = false }) { q, o, multi ->
        newPoll = false; replied = true
        Native.sendPoll(key, q, o, multi) { err -> if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_LONG).show() }
    }
    var newEvent by remember { mutableStateOf(false) }
    if (newEvent) EventDialog({ newEvent = false }) { name, about, place, at ->
        newEvent = false; replied = true
        val plain = listOf(L("Event") + ": " + name, java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(at)), place, about).filter { it.isNotBlank() }.joinToString("\n")
        Native.sendEvent(key, name, about, place, at, plain) { err -> if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_LONG).show() }
    }
    var locSheet by remember { mutableStateOf(false) }
    if (locSheet) LocationSheet(key, acc?.network == Network.WHATSAPP || acc?.network == Network.TELEGRAM) { locSheet = false }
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
    val pickGif = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) { queue(u, "image/gif"); previewAt = pending.size - 1 } }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> l.forEach { u -> queue(u, "doc:" + (ctx.contentResolver.getType(u) ?: "application/octet-stream")) } }
    val camUri = remember { FileProvider.getUriForFile(ctx, "app.booper.files", camFile) }
    val takePic = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) { queue(camUri, "image/jpeg"); previewAt = pending.size - 1 } }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) takePic.launch(camUri) }
    fun camera() {
        attach = false
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) takePic.launch(camUri) else camPerm.launch(Manifest.permission.CAMERA)
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (!it || !micFree(ctx)) micBlocked(ctx) }
    fun toggleRecord() {
        val r = recording
        // stop ends the recording into a preview (play / delete / send); nothing goes out until send
        if (r != null) { endRecording(); return }
        voiceDraft = null; recWave.clear(); voicePart = 0f to 1f; voiceCut = null; recStart = System.currentTimeMillis()
        if (!micFree(ctx)) { micPerm.launch(Manifest.permission.RECORD_AUDIO); return }
        runCatching {
            val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            // Instagram takes AAC only
            recAac = acc?.network == Network.INSTAGRAM || Build.VERSION.SDK_INT < 29
            if (!recAac) { rec.setOutputFormat(MediaRecorder.OutputFormat.OGG); rec.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS) }
            else { rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC) }
            rec.setAudioChannels(1); rec.setAudioSamplingRate(48000); rec.setAudioEncodingBitRate(32000)
            // a file of its own each time: the last one may still be on its way out
            recFile = File(Engine.mediaDir(), "voice_${System.currentTimeMillis()}.ogg")
            rec.setOnErrorListener { _, _, _ -> endRecording() }
            rec.setOutputFile(recFile.absolutePath); rec.prepare(); rec.start(); recording = rec; keepVoice(false)
            scope.launch { while (recording === rec) { recWave.add((runCatching { rec.maxAmplitude }.getOrDefault(0) / 32767f).coerceIn(0f, 1f)); kotlinx.coroutines.delay(80) } }
        }.onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_SHORT).show() }
    }
    fun cancelVoice() {
        recording?.let { runCatching { it.stop() }; it.release() }; recording = null; dropVoice()
        Voice.stop(); voiceDraft = null; recWave.clear(); Ui.viewOnce = false
    }
    /** Hands over the part between the two handles; the recording itself stays, so they can be moved back. */
    fun withVoice(then: (File) -> Unit) {
        val f = voiceDraft ?: return; val p = voicePart
        if (p.first <= 0f && p.second >= 1f) { then(f); return }
        voiceCut?.takeIf { it.first == p && it.second.exists() }?.let { then(it.second); return }
        val ms = if (recWave.isNotEmpty()) recWave.size * 80L else voiceSecs * 1000
        scope.launch {
            val g = withContext(Dispatchers.IO) { app.booper.engine.VoiceCut.cut(f, p.first, p.second, maxOf(ms, voiceSecs * 1000)) }
            if (voiceDraft != f || voicePart != p) return@launch
            if (g == null) Toast.makeText(ctx, L("Could not trim. Nothing was sent."), Toast.LENGTH_SHORT).show() else { voiceCut = p to g; then(g) }
        }
    }
    /** The message being answered, when it belongs to the account that sends. */
    fun answered() = reply?.takeIf { sk(it).substringBefore('|') == key.substringBefore('|') }?.id ?: ""
    fun sendVoice() {
        Voice.stop()
        if (acc?.network == Network.INSTAGRAM && !recAac) { Toast.makeText(ctx, L("Record it again for Instagram"), Toast.LENGTH_SHORT).show(); return }
        withVoice { f ->
            // how loud it was, for the drawing of the wave
            val w = recWave.toList().let { l -> l.subList((l.size * voicePart.first).toInt().coerceIn(0, l.size), (l.size * voicePart.second).toInt().coerceIn(0, l.size).coerceAtLeast((l.size * voicePart.first).toInt().coerceIn(0, l.size))) }
            // ten times a second, which is how Instagram draws it
            val levels = org.json.JSONArray((0 until (w.size * 8 / 10).coerceAtLeast(1)).map { i -> "%.3f".format(java.util.Locale.US, w.getOrElse(i * 10 / 8) { 0.1f }).toDouble() })
            if (acc?.network == Network.INSTAGRAM) {
                Engine.sendFile(key, "voice.m4a", "audio/mp4", f.readBytes(), "", levels.toString(), replyTo = answered())
            } else Engine.sendFile(key, "voice.ogg", "audio/ogg; codecs=opus", f.readBytes(), "", if (acc?.network == Network.WHATSAPP && w.isNotEmpty()) levels.toString() else "", once = Ui.viewOnce, replyTo = answered())
            Ui.viewOnce = false; reply = null
            voiceDraft = null; recWave.clear(); dropVoice()
        }
    }

    val focus = remember { FocusRequester() }
    val aside = rememberKeyboardAside(focus)
    val phone = remember { PhoneCamera() }
    androidx.activity.compose.BackHandler(attach) { attach = false }
    fun send() {
        val t = text.trim()
        editing?.let { em -> if (t.isNotEmpty()) Native.editMsg(sk(em), em.id, t); editing = null; text = ""; return }
        if (pending.isNotEmpty()) {
            val once = single; single = emptySet()
            val to = answered()
            pending.forEachIndexed { i, (u, m) -> sendBytes(u, m, if (i == 0) t else "", u in once, if (i == 0) to else "") }
            pending = emptyList(); text = ""; reply = null; if (attach) { attach = false; aside.back() }; return
        }
        if (t.isEmpty()) return
        if (quotes.isNotEmpty()) {
            val cited = quotes.joinToString("\n") { "> " + it.text.replace('\n', ' ').take(120) }
            quotes = emptyList()
            Engine.send(key, "$cited\n$t"); replied = true; text = ""; reply = null; Ui.setDraft(key, ""); return
        }
        Engine.send(key, t, answered()); replied = true
        text = ""; reply = null; Ui.setDraft(key, "")
    }

    val kb = LocalSoftwareKeyboardController.current
    var entered by remember { mutableStateOf(!quick) }
    LaunchedEffect(Unit) { entered = true; if (quick) { kotlinx.coroutines.delay(250); runCatching { focus.requestFocus(); kb?.show() } } }
    // replying to or editing a message: the keyboard opens at once so you can type
    LaunchedEffect(reply, editing) { if (reply != null || editing != null) { kotlinx.coroutines.delay(200); runCatching { focus.requestFocus(); kb?.show() } } }
    val enter by animateFloatAsState(if (entered) 1f else 0f, tween(380, easing = FastOutSlowInEasing), label = "enter")
    val wall = if (m.wall != 0L) m.wall.color() else if (s.chatWallpaper != 0L) s.chatWallpaper.color() else MaterialTheme.colorScheme.background
    // the chat's own picture, else its own colour, else what all chats have
    val wallImg = remember(s.wallpaperImage, m.wallImage, m.wall) { m.wallImage.ifBlank { if (m.wall != 0L) "" else s.wallpaperImage }.takeIf { it.isNotBlank() }?.let { File(ctx.filesDir, it) }?.takeIf { it.exists() } }
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = enter; translationY = (1f - enter) * 90f }.background(if (quick) Color.Black.copy(alpha = 0.92f) else wall)
        .let { if (wallImg != null && !quick) it.paint(coil.compose.rememberAsyncImagePainter(wallImg), contentScale = ContentScale.Crop) else it }
        .drawBehind { if (s.wallDim > 0f && !quick) drawRect(Color.Black.copy(alpha = s.wallDim.coerceAtMost(0.9f))) }.statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!quick) IconButton(onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, Modifier.size(28.dp)) } else Spacer(Modifier.width(48.dp))
            if (search != null) {
                TextField(search!!, { search = it }, Modifier.weight(1f), placeholder = { Text(L("Search in chat")) }, singleLine = true,
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent))
                IconButton({ search = null }) { Icon(Icons.Outlined.Close, null) }
            } else {
                Row(Modifier.weight(1f).clip(CircleShape).clickable { if (!quick) Nav.push(Screen.ChatInfo(key)) }, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (quick) Arrangement.Center else Arrangement.Start) {
                    val head = if (mv >= 0) chat?.avatarSrc() else null
                    // the picture is the way to the person's story while there is one
                    val tales = if (quick || chat?.group == true) emptyList() else storiesWith(links + key)
                    var tale by remember { mutableStateOf<List<StoryGroup>?>(null) }
                    tale?.let { l -> StoryViewer(l, 0) { tale = null } }
                    var big by remember { mutableStateOf(false) }
                    if (big && chat != null && head != null) FaceFly(chat, head, null, { Nav.push(Screen.ChatInfo(key)) }) { big = false }
                    Box {
                        Box(Modifier.clip(CircleShape).combinedClickable(onLongClick = { if (!quick && head != null) big = true }) { if (quick) return@combinedClickable; if (tales.isNotEmpty()) tale = tales else if (head != null) Nav.push(Screen.MediaView(head)) else Nav.push(Screen.ChatInfo(key)) }) {
                            if (chat?.group == true && head == null) GroupHead(chat.key, 38.dp) else Avatar(head, chat?.name() ?: "", 38.dp, badge = false)
                        }
                        if (tales.isNotEmpty()) Box(Modifier.matchParentSize().storyEdge(tales.any { !it.seen }))
                        if (chat?.group != true) OnlineDot(links, 12.dp, Modifier.align(Alignment.TopEnd))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(chat?.name()?.let { app.booper.engine.Contacts.name(it) } ?: L("Chat"), fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (chat?.group != true) seenText(links)?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                    }
                }
                if (quick) IconButton(onClose) { Icon(Icons.Outlined.Close, null, Modifier.size(24.dp)) }
                else {
                    IconButton({ callDlg = true }) { Icon(Icons.Outlined.Call, null, Modifier.size(22.dp)) }
                    IconButton({ Nav.push(Screen.ChatInfo(key)) }) { Icon(Icons.Outlined.Info, null, Modifier.size(22.dp)) }
                }
            }
        }
        val shown = if (search.isNullOrBlank()) msgs else msgs.filter { !it.viewOnce && it.text.contains(search!!, true) }
        val rev = shown.asReversed()
        // "New" sits above the oldest unread *incoming* message; never on my own messages, and gone once I've replied
        // photos that came together are one entry (not while searching: every hit has to show)
        val (rows, stacks) = remember(rev, s.photoStack, search) {
            if (s.photoStack && search == null) photoStacks(rev) { sk(it).substringBefore('|') } else rev to emptyMap<String, List<Message>>()
        }
        val newDividerAt = remember(firstUnread, rev.size) {
            if (firstUnread <= 0 || rev.firstOrNull()?.out != false) null
            else {
                var n = 0; var at: String? = null
                for (x in rev) { if (x.out) break; n++; at = x.id; if (n >= firstUnread) break }
                at
            }
        }
        LaunchedEffect(links) { withContext(Dispatchers.IO) { links.forEach { app.booper.engine.ChatNotes.load(it) } } }
        // in a search only the hits are shown
        val notes = if (search != null || quick || !app.booper.engine.ChatNotes.shown) emptyList() else links.flatMap { app.booper.engine.ChatNotes.of(it) }
        val rowsNow by androidx.compose.runtime.rememberUpdatedState(rows to stacks)
        val msgsNow by androidx.compose.runtime.rememberUpdatedState(msgs)
        fun leave() {
            if (!keep || !placed || search != null) return
            val typing = if (Native.typingNow.containsKey(key)) 1 else 0
            val i = list.firstVisibleItemIndex - typing
            if (i < 3) msgsNow.lastOrNull()?.let { LeftAt.put(home, true, it.id, 0) }
            else rowsNow.first.getOrNull(i)?.let { LeftAt.put(home, false, it.id, list.firstVisibleItemScrollOffset) }
        }
        // left through the back button, or the app was put away and may be closed there
        DisposableEffect(home) { onDispose { leave() } }
        LaunchedEffect(front > 0) { if (front <= 0) leave() }
        LaunchedEffect(home) {
            if (placed) return@LaunchedEffect
            try {
                val (end, off, id) = LeftAt.get(home) ?: return@LaunchedEffect
                var tries = 0
                while (true) {
                    val i = rowsNow.first.indexOfFirst { r -> r.id == id || rowsNow.second[r.id]?.any { it.id == id } == true }
                    if (i >= 0) {
                        val at = i + if (Native.typingNow.containsKey(key)) 1 else 0
                        // read to the end last time: the last read message goes near the top, what is new follows below it
                        if (!end) list.scrollToItem(at, off) else if (i > 0) { list.scrollToItem(at, -list.layoutInfo.viewportSize.height * 2 / 3); if (list.firstVisibleItemIndex > 2) newBelow = list.firstVisibleItemIndex }
                        break
                    }
                    // not loaded yet; a finger on the list ends the search
                    if (tries++ >= 12 || list.isScrollInProgress || list.firstVisibleItemIndex > 2) break
                    if (tries % 4 == 0) Engine.loadMore(home)
                    kotlinx.coroutines.delay(250)
                }
            } finally { placed = true }
        }
        LaunchedEffect(seek) {
            val from = seek ?: return@LaunchedEffect
            if (search != null) { search = null; kotlinx.coroutines.delay(150) }
            var tries = 0
            // a finger on the list, or a tap on another quote, ends this one
            try { while (true) {
                val t = quotedOf(from, msgsNow)
                val at = if (t == null) -1 else rowsNow.first.indexOfFirst { r -> r.id == t.id || rowsNow.second[r.id]?.any { it.id == t.id } == true }
                if (t != null && at >= 0) {
                    list.animateScrollToItem(at + if (Native.typingNow.containsKey(key)) 1 else 0, -list.layoutInfo.viewportSize.height / 3)
                    flash = t.id; kotlinx.coroutines.delay(1500); flash = ""; break
                }
                // older than what is loaded: fetch a few pages
                val n = msgsNow.size
                if (tries++ < 8) { Engine.loadMore(sk(from)); var w = 0; while (msgsNow.size == n && w++ < 20) kotlinx.coroutines.delay(250) }
                if (msgsNow.size == n) { Toast.makeText(ctx, L("The original message is not on this phone"), Toast.LENGTH_SHORT).show(); break }
            } } finally { if (seek == from) { seek = null; flash = "" } }
        }
        if (!quick) {
            LaunchedEffect(key) { app.booper.engine.Pins.refresh(key) }
            LaunchedEffect(key) { while (true) { kotlinx.coroutines.delay(15_000); if (Engine.looking(key)) Usage.add(key, 15) } }
            ChatClockLine(key)
            var pinAt by remember(key) { mutableStateOf(0) }
            val pins = Store.linked(key).flatMap { k -> app.booper.data.Extra.pins(k).map { k to it } }
            if (pins.isNotEmpty()) {
                val (pk, id) = pins[pins.size - 1 - (pinAt % pins.size)]
                val m0 = msgs.firstOrNull { it.id == id }
                val look = app.booper.data.Extra.text("pin_look"); var pick by remember { mutableStateOf(false) }
                androidx.compose.material3.DropdownMenu(pick, { pick = false }, containerColor = Color.Black, border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF333333))) { pinLooks().forEach { (k, n) ->
                    androidx.compose.material3.DropdownMenuItem({ Text((if (k == look) "✓ " else "") + n) }, { pick = false; app.booper.data.Extra.put("pin_look", k) }) } }
                Row((if (look.isEmpty()) Modifier.fillMaxWidth().background(Color(0xFF101012)) else Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black).bubbleFx(pinSettings(look, s), RoundedCornerShape(16.dp)).border(0.8.dp, Color(0xFF2C2C2E), RoundedCornerShape(16.dp)))
                    .combinedClickable(onLongClick = { pick = true }) { if (m0 != null) seek = m0; pinAt++ }.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.PushPin, null, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                    Text(m0?.text?.ifBlank { L("Attachment") } ?: L("Pinned message"), Modifier.weight(1f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
                    if (pins.size > 1) Text("${pinAt % pins.size + 1}/${pins.size}", Modifier.padding(horizontal = 8.dp), fontSize = 11.sp, color = Color.Gray)
                    Icon(Icons.Outlined.Close, L("Unpin message"), Modifier.size(18.dp).clickable { app.booper.engine.Pins.set(pk, id, m0?.out == true, false) }, tint = Color.Gray)
                }
            }
            val later = app.booper.data.Extra.later(key)
            if (later.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(L("Reply later") + " (${later.size})", Modifier.weight(1f).clickable { msgs.firstOrNull { it.id == later.first() }?.let { seek = it } }, fontSize = 12.sp, color = Color.Gray)
                Text(L("Done"), Modifier.clickable { app.booper.data.Extra.toggle("later_$key", later.first()) }.padding(4.dp), fontSize = 12.sp, color = Color.Gray)
            }
        }
        if (ticked.isNotEmpty()) {
            var sure by remember { mutableStateOf(false) }
            val clip = androidx.compose.ui.platform.LocalClipboardManager.current
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ ticked.clear() }) { Icon(Icons.Outlined.Close, L("Cancel"), tint = Color.White) }
                Text("${ticked.size}", Modifier.weight(1f), fontSize = 18.sp, color = Color.White)
                IconButton({ clip.setText(androidx.compose.ui.text.AnnotatedString(ticked.values.sortedBy { it.ts }.map { it.text }.filter { it.isNotBlank() }.joinToString("\n\n"))); ticked.clear() }) { Icon(Icons.Outlined.ContentCopy, L("Copy"), tint = Color.White) }
                IconButton({ sure = true }) { Icon(Icons.Outlined.Delete, L("Delete"), tint = Color.White) }
            }
            if (sure) androidx.compose.material3.AlertDialog({ sure = false }, containerColor = Color.Black, title = { Text(L("Delete for me") + " (${ticked.size})?") },
                confirmButton = { androidx.compose.material3.TextButton({ ticked.values.toList().forEach { Native.deleteMsg(sk(it), it.id, false) }; ticked.clear(); sure = false }) { Text(L("Delete")) } },
                dismissButton = { androidx.compose.material3.TextButton({ sure = false }) { Text(L("Cancel")) } })
        }
        if (!quick) HumanLines(links.mapTo(HashSet()) { it.substringBefore('|') })
        Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize().vScrollbar(list).let { if (quick) it else it.bgAnimation(if (m.anim > 0) m.anim - 1 else s.bgAnim) }.shoulderFilter(), state = list, reverseLayout = true, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
            if (Native.typingNow.containsKey(key)) item(key = "typing") {
                Box(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(18.dp)).background(s.bubbleIn.color()).padding(horizontal = 16.dp, vertical = 13.dp)) {
                    val what = Native.typingWho[key]
                    if (what == null || (what.first.isBlank() && !what.second)) TypingDots(s.bubbleInText.color().copy(alpha = 0.8f))
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        if (what.second) Icon(Icons.Outlined.Mic, null, Modifier.size(18.dp), tint = s.bubbleInText.color()) else TypingDots(s.bubbleInText.color().copy(alpha = 0.8f))
                        Text(Native.typingWords(key), Modifier.padding(start = 9.dp), fontSize = 14.sp, color = s.bubbleInText.color())
                    }
                }
            }
            // a stack keeps the key of its first picture, so it stays put while more arrive
            val keyed = rows.let { l -> val seen = HashMap<String, Int>(); l.map { x -> val id = stacks[x.id]?.first()?.id ?: x.id; val c = (seen[id] ?: 0) + 1; seen[id] = c; id + "#" + c } }
            itemsIndexed(rows, key = { i, _ -> keyed[i] }) { i, msg ->
                val older = rows.getOrNull(i + 1)
                val grouped = older != null && older.out == msg.out && older.sender == msg.sender && (msg.ts - older.ts) < 5 * 60_000
                val fresh = remember { msg.out && i == 0 && System.currentTimeMillis() - msg.ts < 2500 }
                val pop = remember { androidx.compose.animation.core.Animatable(if (fresh) 0f else 1f) }
                LaunchedEffect(Unit) { if (fresh) pop.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
                val at = notes.takeIf { it.isNotEmpty() && msg.ts > 0 }
                // what happened after the newest message stands below it
                if (at != null && i == 0) NoteLines(at.filter { it.ts > msg.ts })
                val lit = flash.isNotEmpty() && (flash == msg.id || stacks[msg.id]?.any { it.id == flash } == true)
                Box(Modifier.background(if (lit) Color.White.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(16.dp)).graphicsLayer { alpha = pop.value; translationY = (1f - pop.value) * 70.dp.toPx(); val sc = 0.88f + 0.12f * pop.value; scaleX = sc; scaleY = sc; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f) }
                    .animateItem(fadeInSpec = tween(320), fadeOutSpec = tween(180), placementSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))) {
                    val stack = stacks[msg.id]
                    // while ticking, a tap anywhere on the message ticks it and does nothing else
                    if (ticked.isNotEmpty()) Box(Modifier.matchParentSize().zIndex(1f).background(if (msg.id in ticked) Color.White.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(16.dp))
                        .clickable { val all = stack ?: listOf(msg); if (msg.id in ticked) all.forEach { ticked.remove(it.id) } else all.forEach { ticked[it.id] = it } })
                    if (stack != null) PhotoStack(stack, msg.out, chat?.group == true && !msg.out, msg.sender.takeIf { chat?.group == true && !msg.out && !app.booper.engine.Contacts.isLid(it) }.orEmpty(), mv, s.obscureAll || m.obscure, key, msg.time, { heldPile = stack; selected = msg }) { reply = msg }
                    else Bubble(if (msg.quoted.isBlank() && msg.replyId.isNotEmpty()) msg.copy(quoted = byId[msg.replyId]?.let { o -> if (o.viewOnce) L("View-once message") else o.text.ifBlank { when (o.media.firstOrNull()?.type) { "image" -> L("Photo"); "video" -> L("Video"); "audio" -> L("Voice message"); "file" -> L("File"); "sticker" -> L("Sticker"); else -> "" } } }.orEmpty().ifBlank { L("Message") }) else msg, m, s, grouped, rows.getOrNull(i - 1).let { nw -> nw == null || nw.out != msg.out || nw.sender != msg.sender || (nw.ts - msg.ts) >= 5 * 60_000 }, chat?.group == true, msg.id in m.bookmarks, quick, mv, onLong = { selected = msg }, onReply = { reply = msg }, net = Store.account(sk(msg).substringBefore('|'))?.network, chatKey = sk(msg), onQuote = { seek = msg }) }
                if (at != null) (older?.ts ?: (msg.ts - 24 * 3600_000L)).let { from -> NoteLines(at.filter { it.ts > from && it.ts <= msg.ts }) }
                if (msg.id == newDividerAt || stacks[msg.id]?.any { it.id == newDividerAt } == true) NewDivider()
                if (s.timeSeparators && msg.date.isNotBlank() && (older == null || older.date != msg.date)) DateHeader(dateLabel(msg.date))
                val from = Store.account(sk(msg).substringBefore('|'))
                if (channels.size > 1 && (older == null || Store.account(sk(older).substringBefore('|'))?.network != from?.network)) from?.let { a ->
                    Text(a.network.title, Modifier.fillMaxWidth().padding(vertical = 6.dp), fontSize = 11.sp, color = Color.Gray, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            if (msgs.isNotEmpty() && olderNow.any { it == 1 || it == 3 }) item(key = "older") {
                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    if (olderNow.any { it == 1 }) WaitRing(Modifier.size(22.dp), strokeWidth = 2.dp)
                    else TextButton({ Engine.loadMoreAll(home, true) }) { Text(if (links.any { Native.older[it] == 3 && Store.account(it.substringBefore('|'))?.network == Network.WHATSAPP }) L("Your phone did not send older messages. Open WhatsApp there and tap here") else L("Older messages did not load. Tap to try again"), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                }
            }
            if (msgs.isEmpty()) item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (acc?.network?.kind == Kind.WEB) TextButton({ Engine.openChat(key); Nav.push(Screen.Login(acc.id)) }) { Text(L("Open this chat as a web page")) }
                Text(if (acc?.loggedIn == true || acc?.network?.kind == Kind.AI) L("No messages yet") else L("Account not connected"),
                    Modifier.fillMaxWidth().padding(40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        // a mention that was on the screen is not missed any more
        LaunchedEffect(list, mentions.isEmpty()) {
            if (mentions.isNotEmpty()) androidx.compose.runtime.snapshotFlow { list.layoutInfo.visibleItemsInfo.map { it.key } }.collect { ks ->
                if (placed) ks.forEach { k -> (k as? String)?.substringBeforeLast('#')?.let { mentions.remove(it) } }
            }
        }
        // scrolled up: new messages don't pull the chat down; this button does, with how many came in
        val away by remember { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex > 2 } }
        if (mentions.isNotEmpty()) Box(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = if (away) 70.dp else 12.dp)) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).border(0.8.dp, Color.White.copy(alpha = 0.15f), CircleShape)
                .clickable { mentions.firstOrNull()?.let { id -> mentions.remove(id); seek = Message("", false, "", replyId = id) } }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.AlternateEmail, L("Next mention"), tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Box(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-6).dp).clip(CircleShape).background(Color.White).padding(horizontal = 6.dp, vertical = 1.dp)) {
                Text("${mentions.size}", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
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
        val strip = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(pending.size) { if (pending.size > 1) strip.animateScrollToItem(pending.lastIndex) }
        if (pending.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp), state = strip, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(pending.size) { i ->
                Box(Modifier.size(74.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E)).clickable { previewAt = i }) {
                    val pm = pending[i].second ?: ctx.contentResolver.getType(pending[i].first) ?: ""
                    if (pending[i].first in single) OnceMark(Modifier.align(Alignment.BottomStart).zIndex(1f))
                    if (acc?.network == Network.WHATSAPP && pending[i].first !in single && isLive(pending[i].first, pm)) LiveMark(Modifier.align(Alignment.BottomEnd).zIndex(1f), 18.dp)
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
                WholeScreen()
                val pager = androidx.compose.foundation.pager.rememberPagerState(start.coerceIn(0, pending.size - 1)) { pending.size }
                Column(Modifier.fillMaxSize().background(Color.Black)) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ pending = pending.filter { it.first != camUri }; camFile.delete(); previewAt = null }) { Icon(Icons.Outlined.Close, null, tint = Color.White) }
                        Text("${pager.currentPage + 1} / ${pending.size}", color = Color.White, modifier = Modifier.weight(1f).padding(start = 6.dp), fontSize = 18.sp)
                        pending.getOrNull(pager.currentPage)?.let { (u, mm) -> (mm ?: ctx.contentResolver.getType(u) ?: "").let { t ->
                            if (t.startsWith("image/") && "gif" !in t) {
                                IconButton({ drawOn = u }) { Icon(Icons.Outlined.Edit, L("Draw and write"), tint = Color.White) }
                                IconButton({ hideIn = u }) { Icon(Icons.Outlined.BlurOn, L("Hide parts"), tint = Color.White) }
                            } else if (t.startsWith("video/")) IconButton({ cutIn = u }) { Icon(Icons.Outlined.ContentCut, L("Trim video"), tint = Color.White) }
                        } }
                        IconButton({ val k = pager.currentPage.coerceAtMost(pending.lastIndex); pending = pending.filterIndexed { j, _ -> j != k }; if (pending.isEmpty()) previewAt = null }) { Icon(Icons.Outlined.Delete, null, tint = Color.White) }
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
                                if (pending[i].first in single) OnceMark(Modifier.align(Alignment.BottomStart).zIndex(1f))
                                if (acc?.network == Network.WHATSAPP && pending[i].first !in single && isLive(pending[i].first, pm)) LiveMark(Modifier.align(Alignment.TopEnd).zIndex(1f), 16.dp)
                                if (!pm.startsWith("doc:") && (pm.startsWith("image/") || pm.startsWith("video/"))) AsyncImage(pending[i].first, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Icon(Icons.Outlined.Description, null, Modifier.align(Alignment.Center), tint = Color.White)
                            }
                        }
                    }
                    TagList(key, typed) { put(it) }
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (hd) "HD" else "SD", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF2A2A2A)).clickable { hd = !hd }.padding(horizontal = 18.dp, vertical = 14.dp))
                        Spacer(Modifier.width(6.dp))
                        if (acc?.network == Network.WHATSAPP || acc?.network == Network.TELEGRAM) pending.getOrNull(pager.currentPage)?.let { (u, mm) ->
                            val t = mm ?: ctx.contentResolver.getType(u) ?: ""
                            // only the picture that is looked at, the others stay as they are
                            if (t.startsWith("image/") || t.startsWith("video/")) OnceButton(48.dp, u in single) { single = if (u in single) single - u else single + u }
                        }
                        Spacer(Modifier.width(6.dp))
                        TextField(typed, { put(it) }, Modifier.weight(1f), placeholder = { Text(L("Add a caption")) }, maxLines = 4,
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
        drawOn?.let { u -> DrawPhotoDialog(u, { drawOn = null }) { n -> swap(u, n, "image/jpeg"); drawOn = null } }
        cutIn?.let { u -> VideoCutDialog(u, { cutIn = null }) { n -> swap(u, n, "video/mp4"); cutIn = null } }
        forward?.let { f -> val from = sk(f); ChatPicker(L("Forward"), L("Send"), sending = true, onDismiss = { forward = null }) { to -> forward = null; ForwardTo.run(from, f, to) } }
        hideIn?.let { u -> HidePartsDialog(u, { hideIn = null }) { n -> swap(u, n, "image/jpeg"); hideIn = null } }
        if (acc?.network?.kind == Kind.AI) { val busy by app.booper.engine.Ai.writing.collectAsState()
            if (key in busy) Text(L("Stop"), Modifier.align(Alignment.CenterHorizontally).padding(4.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).clickable { app.booper.engine.Ai.stop(key) }.padding(horizontal = 22.dp, vertical = 9.dp), color = Color.White, fontSize = 15.sp) }
        if (readOnly) Text(L("You cannot post here"), Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp).clip(RoundedCornerShape(22.dp))
            .border(1.dp, Color(0xFF3A3A3C), RoundedCornerShape(22.dp)).padding(vertical = 12.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!readOnly && previewAt == null) TagList(key, typed) { put(it) }
        if (!readOnly && quotes.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(L("%d messages quoted").format(quotes.size), Modifier.weight(1f), fontSize = 13.sp, color = Color.Gray)
            IconButton({ quotes = emptyList() }, Modifier.size(28.dp)) { Icon(Icons.Outlined.Close, null) }
        }
        if (!readOnly && text.any { it == '*' || it == '_' || it == '~' }) Text(L("*bold*   _italic_   **italic**   ~struck~"), Modifier.padding(horizontal = 24.dp), fontSize = 10.sp, color = Color.Gray)
        if (!readOnly) reply?.let { r ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(16.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Outlined.Reply, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(r.text.ifBlank { L("Photo") }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton({ reply = null }, Modifier.size(28.dp)) { Icon(Icons.Outlined.Close, null) }
            }
        }
        if (!readOnly) Row(Modifier.fillMaxWidth().let { if (!attach && !emojis && !stickers && aside.hold == 0) it.navigationBarsPadding() else it }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(if (attach) Color.White else Color.Transparent).clickable { attach = !attach; emojis = false; stickers = false; if (attach) aside.hide() else aside.back() }, contentAlignment = Alignment.Center) {
                Icon(if (attach) Icons.Outlined.Close else Icons.Outlined.Add, null, Modifier.size(24.dp), tint = if (attach) Color.Black else MaterialTheme.colorScheme.onSurface)
            }
            // merged across networks: a small arrow picks where to send, shown as icons only
            if (channels.size > 1) {
                var viaMenu by remember { mutableStateOf(false) }
                Box {
                    Box(Modifier.size(width = 26.dp, height = 42.dp).clip(RoundedCornerShape(13.dp)).clickable { viaMenu = true }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.KeyboardArrowUp, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
                    }
                    DropdownMenu(viaMenu, { viaMenu = false }, Modifier.width(64.dp), containerColor = Color.Black, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)), shadowElevation = 0.dp, tonalElevation = 0.dp) {
                        channels.forEach { k ->
                            val a = Store.account(k.substringBefore('|')) ?: return@forEach
                            val on = k.substringBefore('|') == key.substringBefore('|')
                            Box(Modifier.fillMaxWidth().clickable { viaMenu = false; onVia(k) }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                Box(Modifier.clip(RoundedCornerShape(12.dp)).border(if (on) 2.dp else 0.dp, if (on) Color.White else Color.Transparent, RoundedCornerShape(12.dp)).padding(3.dp)) {
                                    NetTile(a.network, 32.dp, a.id)
                                }
                            }
                        }
                    }
                }
            }
            if (recording != null || voiceDraft != null) {
                VoiceComposer(recording != null, recWave, recStart, voiceSecs, voiceDraft, Modifier.weight(1f), voicePart, onPart = { Voice.stop(); voicePart = it },
                    onPlay = { withVoice { f -> Voice.toggle("draft", f) } }, onCancel = { cancelVoice() })
            } else PasteTarget(::queue, Modifier.weight(1f)) { TextField(typed, { put(it); Native.typing(key, it.text.isNotBlank()) }, Modifier.fillMaxWidth().heightIn(max = 170.dp).focusRequester(focus),
                placeholder = { Text(L("Send a %s message").format(acc?.network?.title ?: ""), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp) },
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                maxLines = 6,
                keyboardOptions = KeyboardOptions(imeAction = if (s.enterToSend) ImeAction.Send else ImeAction.Default, hintLocales = m.lang.takeIf { it.isNotEmpty() }?.let { androidx.compose.ui.text.intl.LocaleList(it) }),
                keyboardActions = KeyboardActions(onSend = { send() })) }
            if (voiceDraft != null && recording == null) {
                if (acc?.network == Network.WHATSAPP || acc?.network == Network.TELEGRAM) { OnceButton(40.dp, Ui.viewOnce) { Ui.viewOnce = !Ui.viewOnce }; Spacer(Modifier.width(6.dp)) }
                Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White).clickable { sendVoice() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.ArrowUpward, null, tint = Color.Black, modifier = Modifier.size(24.dp))
                }
            } else if (text.isBlank() && pending.isEmpty()) {
                if (s.cameraButton && recording == null) IconButton({ camera() }) { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(22.dp)) }
                IconButton({ toggleRecord() }) { Icon(if (recording != null) Icons.Outlined.Stop else Icons.Outlined.Mic, null, Modifier.size(22.dp)) }
                if (s.archiveInComposer && !quick) IconButton({ Store.editMeta(key) { it.copy(archived = true) }; onClose() }) { Icon(Icons.Outlined.Archive, null) }
            } else {
                SendButton(s.sendStyle, onLong = { if (acc?.network == Network.WHATSAPP || acc?.network == Network.TELEGRAM) holdSend = true else schedule = true }) { send() }
            }
        }
        AsideRoom(aside, attach && !readOnly, false) {
        LazyRow(Modifier.navigationBarsPadding().padding(bottom = 14.dp), contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item { AttachBtn(Icons.Outlined.MotionPhotosOn, L("Camera")) { phone.open(ctx) } }
            item { AttachBtn(Icons.Outlined.PhotoLibrary, L("Gallery")) { aside.hold = 0; bigGrid = !bigGrid } }
            item { AttachBtn(Icons.Outlined.LocationOn, L("Location")) { attach = false; locSheet = true } }
            if (acc?.network == Network.WHATSAPP || acc?.network == Network.TELEGRAM) item { AttachBtn(Icons.Outlined.Poll, L("Poll")) { attach = false; newPoll = true } }
            item { AttachBtn(Icons.Outlined.Event, L("Event")) { attach = false; newEvent = true } }
            item { AttachBtn(Icons.Outlined.StickyNote2, L("Stickers")) { attach = false; stickers = true } }
            if (acc?.network == Network.WHATSAPP || acc?.network == Network.TELEGRAM || acc?.network == Network.DISCORD || acc?.network == Network.SIGNAL)
                item { AttachBtn(Icons.Outlined.Gif, L("GIF")) { attach = false; pickGif.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.SingleMimeType("image/gif"))) } }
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
        }
        // the grid stays open: what is chosen stands above the text at once, a tap there opens it for changes
        if (aside.room) RecentMedia(bigGrid, pending.map { madeFrom[it.first] ?: it.first }, phone, { camera() }, { attach = false; aside.back() }) { add, drop ->
            pending = pending.filter { (madeFrom[it.first] ?: it.first) !in drop } + add
        }
        }
        if (stickers && !readOnly) Box(Modifier.navigationBarsPadding()) { StickerPanel(key) { stickers = false } }
        androidx.activity.compose.BackHandler(emojis) { emojis = false }
        if (emojis && !readOnly) EmojiKeys(Modifier.navigationBarsPadding()) { e -> text += e }
    }

    selected?.let { msg ->
        val clip = LocalClipboardManager.current
        var delMenu by remember(msg.id) { mutableStateOf(false) }
        var morePick by remember(msg.id) { mutableStateOf(false) }
        val close = { selected = null }
        // held as a pile, everything done here is done with all of it
        val pile = heldPile.takeIf { p -> p.size > 1 && p.any { it.id == msg.id } }
        val whole = if (pile != null) msg.copy(media = pile.flatMap { it.media }) else msg
        androidx.compose.ui.window.Dialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            // Beeper-style: blurred backdrop, the message, a compact reaction pill and a narrow menu on the message's side
            val dv = androidx.compose.ui.platform.LocalView.current
            SideEffect {
                (dv.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { w ->
                    w.setDimAmount(0f)
                    // nothing is typed here: an open keyboard stays as it is, and the chat behind does not move
                    w.addFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
                    if (Build.VERSION.SDK_INT >= 31) { w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND); w.attributes = w.attributes.apply { blurBehindRadius = 60 } }
                }
            }
            val side = if (msg.out) Alignment.End else Alignment.Start
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { close() }, contentAlignment = Alignment.Center) {
                // a screen that is wider than high has no room for the menu under the message: it stands beside it. Whatever is too long scrolls, nothing is pressed together
                val beside = maxWidth > maxHeight && maxWidth >= 500.dp
                val high = maxHeight
                @Composable fun Held(m: Modifier) = Column(m, horizontalAlignment = side) {
                    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()), horizontalAlignment = side) {
                    val pm = msg.media.firstOrNull { it.type == "image" || it.type == "video" || it.type == "sticker" }
                    if (pm != null && whole.media.size > 1) HeldPile(whole) { close(); Nav.push(Screen.PhotoStack(stackItems(pile ?: listOf(msg)))) }
                    else if (pm != null) Box(Modifier.widthIn(max = 330.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, Color(0xFF3A3A3C), RoundedCornerShape(22.dp))
                        .clickable { close(); openChatMedia(key, pm.src) }) {
                        val model = mediaModel(pm.src)
                        if (model != null) AsyncImage(model, null, Modifier.widthIn(max = 330.dp).heightIn(max = 380.dp), contentScale = ContentScale.Fit)
                        if (pm.type == "video") Box(Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(36.dp))
                        }
                    }
                    if (msg.text.isNotBlank() || pm == null) Box(Modifier.padding(top = if (pm != null) 6.dp else 0.dp).widthIn(max = 330.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black).border(1.dp, Color(0xFF3A3A3C), RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 9.dp)) {
                        Text(shortText(msg.text).ifBlank { if (msg.media.isNotEmpty()) L("Attachment") else "" }, maxLines = 8, overflow = TextOverflow.Ellipsis, fontSize = s.msgFontSize.sp, lineHeight = (s.msgFontSize * 1.25f).sp, color = Color.White)
                    }
                    }
                    var info by remember(msg.id) { mutableStateOf(false) }
                    Box {
                        Row(if (msg.out) Modifier.clip(RoundedCornerShape(10.dp)).clickable { info = true } else Modifier, verticalAlignment = Alignment.CenterVertically) {
                            Text(listOf(if (msg.date.isNotBlank()) dateLabel(msg.date) else "", msg.time).filter { it.isNotBlank() }.joinToString(" ") + (if (acc?.network == Network.WHATSAPP && !msg.out) app.booper.engine.ChatNotes.device(msg.id).let { if (it.isEmpty()) "" else " · ≈ $it" } else ""), Modifier.padding(horizontal = 6.dp, vertical = 4.dp), fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f), letterSpacing = 0.3.sp)
                            if (msg.out) { Ticks(msg.seen || msg.delivered, if (msg.seen) Color.White else Color(0xFF6B6B70)); Spacer(Modifier.width(6.dp)) }
                        }
                        ReceiptMenu(msg, sk(msg), info) { info = false }
                    }
                    Row(Modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black).padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        s.emojis().forEach { e ->
                            Text(e, fontSize = 22.sp, modifier = Modifier.clip(CircleShape).clickable { Engine.react(sk(msg), msg.id, e); burst = e; close() }.padding(horizontal = 5.dp, vertical = 4.dp))
                        }
                        Box(Modifier.padding(horizontal = 4.dp).size(28.dp).clip(CircleShape).clickable { morePick = !morePick }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.AddCircleOutline, null, Modifier.size(24.dp), tint = Color.White)
                        }
                    }
                }
                @Composable fun Choices(m: Modifier) = Column(m.width(218.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                        // a long press on a row opens all of them, each with an eye
                        var choosing by remember { mutableStateOf(false) }
                        @Composable fun row(id: String, icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
                            val off = id in MessageMenu.hidden()
                            if (choosing) PopRow(if (off) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, text, faint = off) { MessageMenu.show(id, off) }
                            else if (!off) PopRow(icon, text, onLong = { choosing = true }, onClick = onClick)
                        }
                        val native = acc?.network?.kind == Kind.NATIVE
                        val canDelAll = native && msg.out && acc?.network != Network.INSTAGRAM
                        if (delMenu) {
                            if (canDelAll) PopRow(Icons.Outlined.Delete, L("Delete for everyone"), danger = true) { (pile ?: listOf(msg)).forEach { Native.deleteMsg(sk(it), it.id, true) }; close() }
                            PopRow(Icons.Outlined.DeleteOutline, L("Delete for me") + if (pile != null) " (${pile.size})" else "", danger = true) { (pile ?: listOf(msg)).forEach { Native.deleteMsg(sk(it), it.id, false) }; close() }
                            PopRow(Icons.Outlined.Close, L("Cancel")) { delMenu = false }
                        } else {
                            row("select", Icons.Outlined.CheckCircle, L("Select")) { (pile ?: listOf(msg)).forEach { ticked[it.id] = it }; close() }
                            // replying is a swipe; the row is only there for those who turned the swipe off
                            if (!s.swipeReply) PopRow(Icons.AutoMirrored.Outlined.Reply, L("Reply")) { reply = msg; close() }
                            if (msg.out && native && acc?.network != Network.INSTAGRAM && msg.text.isNotBlank() && pollOf(msg.text) == null && placeOf(msg.text) == null) row("edit", Icons.Outlined.Edit, L("Edit")) { editing = msg; text = msg.text; close() }
                            if (msg.media.isNotEmpty()) row("download", Icons.Outlined.Download, L("Download")) { val k = sk(msg); close(); feedScope.launch { saveMessageMedia(ctx, k, whole) } }
                            if (msg.text.isNotBlank()) row("copy", Icons.Outlined.ContentCopy, L("Copy")) {
                                val plain = app.booper.engine.Clean.text(msg.text)
                                val by = if (msg.out) L("You") else msg.sender.ifBlank { Store.chat(key)?.name().orEmpty() }
                                clip.setText(AnnotatedString(if (app.booper.data.Extra.flag("copySign")) "$plain\n($by, ${if (msg.ts > 0) stamp(msg.ts) else msg.time})" else plain)); close()
                            }
                            val pinned = msg.id in app.booper.data.Extra.pins(sk(msg))
                            row("pin", Icons.Outlined.PushPin, if (pinned) L("Unpin message") else L("Pin message")) { app.booper.engine.Pins.set(sk(msg), msg.id, msg.out, !pinned); close() }
                            if (msg.text.isNotBlank()) row("quote", Icons.Outlined.FormatQuote, L("Add to reply")) { quotes = quotes + msg; close() }
                            if (msg.text.isNotBlank() && !msg.viewOnce) row("ai", Icons.Outlined.AutoAwesome, L("Ask AI")) { ask = msg.text to false; close() }
                            if (msg.text.isNotBlank() && !msg.viewOnce) row("notes", Icons.Outlined.Description, L("Save to my notes")) { Notes.add(msg.text); Toast.makeText(ctx, L("Saved"), Toast.LENGTH_SHORT).show(); close() }
                            if (msg.text.isNotBlank() && !msg.viewOnce && app.booper.engine.GitHub.me != null) row("issue", Icons.Outlined.BugReport, L("Open a GitHub issue")) { issueFrom = msg.text; close() }
                            if (app.booper.data.Extra.flag("replyLater") && !msg.out) row("later", Icons.Outlined.AccessTime, L("Reply later")) { app.booper.data.Extra.toggle("later_$key", msg.id); close() }
                            if (MsgTranslate.enabled && msg.text.isNotBlank() && !msg.viewOnce && placeOf(msg.text) == null) {
                                if (msg.id in MsgTranslate.shown) row("translate", Icons.Outlined.Translate, L("Hide translation")) { MsgTranslate.shown.remove(msg.id); close() }
                                else row("translate", Icons.Outlined.Translate, L("Translate")) { MsgTranslate.run(msg.id, msg.text); close() }
                            }
                            if (!msg.viewOnce && !msg.deleted) row("forward", Icons.AutoMirrored.Outlined.Forward, L("Forward")) { forward = whole; close() }
                            if (choosing) PopRow(Icons.Outlined.Check, L("Done")) { choosing = false }
                            else PopRow(Icons.Outlined.Delete, L("Delete"), danger = true, onLong = { choosing = true }) { delMenu = true }
                            row("unread", Icons.Outlined.MarkChatUnread, L("Mark as Unread")) { Store.editMeta(key) { it.copy(markedUnread = true) }; close(); onClose() }
                            msg.media.firstOrNull { it.type == "sticker" }?.let { st -> row("sticker", Icons.Outlined.Download, L("Save sticker")) {
                                val f = Engine.mediaFile(st.src)
                                if (f != null) { runCatching { f.copyTo(java.io.File(Engine.stickerDir(), "sv_" + f.name.substringAfterLast('/').let { n -> if (n.endsWith(".webp")) n else "$n.webp" }), overwrite = true) }; Toast.makeText(ctx, L("Sticker saved"), Toast.LENGTH_SHORT).show() }
                                else Toast.makeText(ctx, L("Download the sticker first"), Toast.LENGTH_SHORT).show()
                                close()
                            } }
                            val starred = Store.stars.value.any { it.msg.id == msg.id }
                            row("star", if (starred) Icons.Outlined.Star else Icons.Outlined.StarBorder, if (starred) L("Unstar") else L("Star")) {
                                Store.star(key, msg); close()
                            }
                            if (msg.media.isNotEmpty() && !msg.viewOnce) row("share", Icons.Outlined.Share, L("Share")) { val k = sk(msg); close(); scope.launch { shareMessageMedia(ctx, k, whole) } }
                        }
                    }
                if (beside) Row(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp, side), Alignment.CenterVertically) {
                    if (msg.out) Choices(Modifier)
                    Held(Modifier.weight(1f, false))
                    if (!msg.out) Choices(Modifier)
                } else Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalAlignment = side) {
                    Held(Modifier.weight(1f, false))
                    Spacer(Modifier.height(8.dp))
                    if (!morePick) Choices(Modifier.heightIn(max = high * 0.62f)) else Spacer(Modifier.height(330.dp))
                }
                // where a keyboard would be: every emoji there is
                if (morePick) EmojiKeys(Modifier.align(Alignment.BottomCenter).clickable(enabled = false) {}.navigationBarsPadding()) { e -> Engine.react(sk(msg), msg.id, e); burst = e; close() }
            }
        }
    }
    ask?.let { (t, draft) -> AskDialog(t, draft, use = { out -> text = out }) { ask = null } }
    issueFrom?.let { t -> IssueFromText(t) { issueFrom = null } }
    if (splitting) SplitDialog(text.trim(), acc?.network?.textLimit ?: 20000, { splitting = false }) { l ->
        text = ""; Ui.setDraft(key, "")
        scope.launch { l.forEachIndexed { i, p -> if (i > 0) kotlinx.coroutines.delay(700); Engine.send(key, p) } }
    }
    // the times stand behind one row, or the list is all about deleting
    var gone by remember(holdSend) { mutableStateOf(false) }
    if (holdSend) AlertDialog(onDismissRequest = { holdSend = false }, confirmButton = {}, modifier = Modifier.border(1.dp, Color(0xFF3A3A3C), RoundedCornerShape(28.dp)), shape = RoundedCornerShape(28.dp),
        title = { Text(if (gone) L("Delete for everyone after") else L("Send")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            @Composable fun row(t: String, go: () -> Unit) = Text(t, Modifier.fillMaxWidth().clickable { holdSend = false; go() }.padding(vertical = 11.dp), fontSize = 16.sp)
            if (!gone) {
                row(L("Send later")) { schedule = true }
                if (text.length > 200 && editing == null) row(L("Split into several messages…")) { splitting = true }
                if (text.isNotBlank()) row(L("Improve with AI")) { ask = text to true }
                if (text.trim().split(Regex("\\n\\s*\\n")).size > 1) row(L("Send each paragraph on its own")) {
                    val parts = text.trim().split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
                    text = ""; Ui.setDraft(key, "")
                    scope.launch { parts.forEachIndexed { i, p -> if (i > 0) kotlinx.coroutines.delay(700); Engine.send(key, p) } }
                }
                if (acc?.network?.kind == Kind.NATIVE && Store.chat(key)?.group != true) row(L("Send when they are online")) {
                    val t = text.trim()
                    if (t.isNotEmpty()) { app.booper.engine.Later.whenOnline(key, t); text = ""; Toast.makeText(ctx, L("It goes when they come online"), Toast.LENGTH_SHORT).show() }
                }
                if (editing == null) Text(L("Delete after sending…"), Modifier.fillMaxWidth().clickable { gone = true }.padding(vertical = 11.dp), fontSize = 16.sp)
            } else listOf(1L to L("1 minute"), 60L to L("1 hour"), 480L to L("8 hours"), 1440L to L("1 day"), 2880L to L("2 days")).forEach { (min, label) ->
                row(label) {
                    val t = text.trim(); val files = pending.isNotEmpty()
                    if (editing == null && (files || t.isNotEmpty())) { send(); app.booper.engine.Expire.watch(key, if (files) "" else app.booper.engine.Clean.text(t), files, min * 60_000L) }
                }
            }
        }
    })
    if (schedule) TimePickDialog(L("Send later"), { schedule = false }, extra = {
        Row(Modifier.fillMaxWidth().clickable { replyIfSilent = !replyIfSilent }, verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(replyIfSilent, { replyIfSilent = it })
            Text(L("Cancel if they reply first"), fontSize = 14.sp)
        }
    }) { t ->
        val sc = Scheduled(UUID.randomUUID().toString().take(8), key, text.trim(), t)
        Store.schedule(sc); Notifier.alarm(t, ActionReceiver.SEND_LATER, sc.id, sc.id.hashCode()); text = ""
        if (replyIfSilent) app.booper.engine.Later.unlessReply(sc.id)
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
internal fun AttachBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(22.dp)); Spacer(Modifier.height(4.dp)); Text(label, fontSize = 11.sp, maxLines = 1)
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
private fun NoteLines(l: List<app.booper.engine.ChatNote>) {
    if (l.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var all by remember(l.first().ts) { mutableStateOf(false) }
        (if (all || l.size <= 4) l else l.takeLast(3)).forEach { x ->
            Text(app.booper.engine.ChatNotes.words(x) + " · " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(x.ts)), Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 4.dp),
                fontSize = 12.sp, lineHeight = 16.sp, color = Color(0xFFB4B6BC), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (!all && l.size > 4) Text("+" + (l.size - 3), Modifier.clip(RoundedCornerShape(12.dp)).clickable { all = true }.padding(horizontal = 14.dp, vertical = 4.dp), fontSize = 12.sp, color = Color(0xFFB4B6BC))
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
    Network.MESSENGER -> 0xFF0A7CFF; Network.DISCORD -> 0xFF4752C4; Network.TIKTOK -> 0xFFD8264A; Network.SIGNAL -> 0xFF2C6BED
    else -> n.color
}

private val urlRe = Regex("""https?://[^\s]+""")
private val linkRe = Regex("""(https?://|www\.)[^\s]+|(?<![\w@])(chat\.whatsapp\.com|t\.me|wa\.me)/[^\s]+""")

/** Text with tappable links (opens in the browser / the right app, invite links join inside Booper). */
@Composable
fun linkified(t: String, chatKey: String = ""): androidx.compose.ui.text.AnnotatedString {
    val people = if (chatKey.isEmpty() || '@' !in t) emptyList() else Native.people[chatKey].orEmpty()
    val col = MaterialTheme.colorScheme.primary
    return remember(t, col, people) {
        androidx.compose.ui.text.buildAnnotatedString {
            var i = 0
            val tags = tagsIn(t, people)
            // plain text up to [to], with the people named in it: a tap opens their info
            fun plain(to: Int) {
                tags.filter { it.from >= i && it.to <= to }.forEach { g ->
                    append(t.substring(i, g.from))
                    val style = androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)
                    if (g.person.me) { pushStyle(style); append("@" + g.person.name); pop() }
                    else withLink(androidx.compose.ui.text.LinkAnnotation.Clickable("person", androidx.compose.ui.text.TextLinkStyles(style.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))) {
                        openPerson(chatKey.substringBefore('|'), g.person.name, g.person.id, g.person.phone, chatKey)
                    }) { append("@" + g.person.name) }
                    i = g.to
                }
                append(t.substring(i, to)); i = to
            }
            linkRe.findAll(t).forEach { mt ->
                plain(mt.range.first)
                val raw = mt.value.trimEnd('.', ',', ')', '!', '?', ';', ':')
                val url = if (raw.startsWith("http")) raw else "https://$raw"
                withLink(androidx.compose.ui.text.LinkAnnotation.Clickable(url, androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = col, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))) {
                    if (inviteNetwork(url) != null) Ui.joinLink = url
                    else visitLink(url)
                }) { append(raw) }
                append(mt.value.substring(raw.length))
                i = mt.range.last + 1
            }
            plain(t.length)
        }.let { marked(it) }
    }
}

private val markRe = Regex("""(?<![\p{L}\p{N}*_~])(\*\*|\*|_|~)(?=\S)([^\n]{1,300}?)(?<=\S)\1(?![\p{L}\p{N}*_~])""")

/** Text between the marks is shown in that style, the marks themselves are left out. Links keep their place. */
internal fun marked(a: androidx.compose.ui.text.AnnotatedString): androidx.compose.ui.text.AnnotatedString {
    val found = markRe.findAll(a.text).filter { m -> a.getLinkAnnotations(m.range.first, m.range.last + 1).isEmpty() }.toList()
    if (found.isEmpty()) return a
    return androidx.compose.ui.text.buildAnnotatedString {
        var at = 0
        found.forEach { m ->
            append(a.subSequence(at, m.range.first))
            val mark = m.groupValues[1]
            pushStyle(when (mark) {
                "*" -> androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)
                "~" -> androidx.compose.ui.text.SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
                else -> androidx.compose.ui.text.SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
            })
            append(a.subSequence(m.range.first + mark.length, m.range.last + 1 - mark.length))
            pop()
            at = m.range.last + 1
        }
        append(a.subSequence(at, a.length))
    }
}

@Composable
private fun Bubble(msg: Message, m: ChatMeta, s0: Settings, grouped: Boolean, lastOfRun: Boolean, group: Boolean, bookmarked: Boolean, quick: Boolean, mv: Int,
                   onLong: () -> Unit, onReply: () -> Unit, net: Network? = null, chatKey: String = LocalChat.current.ifEmpty { Ui.chatKey }, onQuote: () -> Unit = {}) {
    val hap = LocalHapticFeedback.current
    // a pinned one may look different from the rest
    val pinLook = if (msg.id in app.booper.data.Extra.pins(chatKey)) app.booper.data.Extra.text("pin_look") else ""
    val s = pinSettings(pinLook, s0)
    val solid = if (pinLook == "black") Color.Black else if (msg.out) (if (m.bubbleColor != 0L) m.bubbleColor else if (s.nativeColors && net != null) nativeBubble(net) else s.bubbleOut).color() else (if (m.bubbleIn != 0L) m.bubbleIn else s.bubbleIn).color()
    val glass = app.booper.data.Extra.flag("glass")
    val bg = solid.copy(alpha = if (pinLook == "black") 1f else if (glass) 0f else s.bubbleAlpha.coerceIn(0.1f, 1f))
    // a bubble that is seen through has its writing picked against what shows behind it
    val behind = bg.compositeOver(if (m.wall != 0L) m.wall.color() else if (s.chatWallpaper != 0L) s.chatWallpaper.color() else MaterialTheme.colorScheme.background)
    val fg = if (pinLook == "black") Color.White else (if (msg.out) s.bubbleOutText else s.bubbleInText).color().let { if ((if (msg.out) m.bubbleColor else m.bubbleIn) != 0L) readable(it, behind) else if (glass || s.bubbleAlpha < 0.7f) readable(it, behind) else it }
    val shape = bubbleShape(msg.out, s.bubbleRadius, s.bubbleTails, grouped)
    val obscure = s.obscureAll || m.obscure
    var reveal by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val ctx = LocalContext.current
    // posts of a channel have no writer of their own
    val gIn = group && !msg.out && !(msg.sender.isBlank() && (chatKey.endsWith("@newsletter") || Store.chat(chatKey)?.readOnly == true))
    Box(Modifier.fillMaxWidth()) {
    val far = with(androidx.compose.ui.platform.LocalDensity.current) { 46.dp.toPx() }
    val reply by androidx.compose.runtime.rememberUpdatedState(onReply)
    val back = rememberCoroutineScope()
    val p = (kotlin.math.abs(drag) / far).coerceIn(0f, 1f)
    if (p > 0.05f) Icon(Icons.AutoMirrored.Outlined.Reply, null, Modifier.align(if (msg.out) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 14.dp)
        .size((14 + 12 * p).dp).graphicsLayer { alpha = p; scaleX = 0.6f + 0.4f * p; scaleY = 0.6f + 0.4f * p }, tint = if (p >= 1f) Color.White else Color.Gray)
    if (gIn && !grouped) {
        val nm = msg.sender.takeIf { it.isNotBlank() && !app.booper.engine.Contacts.isLid(it) } ?: "?"
        Box(Modifier.padding(start = 6.dp, top = 14.dp).size(28.dp).clip(CircleShape).background(Color.Black)
            // the coloured ring only stands in for a missing picture
            .then(if (Native.senderAvatars[nm] == null) Modifier.border(1.dp, nameColor(nm).copy(alpha = 0.8f), CircleShape) else Modifier)
            .clickable { Nav.push(Screen.Face(chatKey.substringBefore('|'), nm, group = chatKey, msg = msg.id)) }, contentAlignment = Alignment.Center) {
            Text(nm.trimStart('~', '+', ' ').take(1).uppercase().ifBlank { "?" }, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
            Native.senderAvatars[nm]?.let { AsyncImage(it, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop) }
        }
    }
    Column(Modifier.fillMaxWidth().padding(start = if (gIn) 40.dp else 0.dp).padding(top = if (grouped) 2.dp else 6.dp)
        .offset { IntOffset(drag.roundToInt(), 0) }
        .let { mod ->
            if (s.swipeReply) mod.pointerInput(msg.id) {
                var home: kotlinx.coroutines.Job? = null
                fun release() { home = back.launch { androidx.compose.animation.core.animate(drag, 0f) { v, _ -> drag = v } } }
                // drag the message towards the middle: past the mark it buzzes, and letting go there replies to it
                sideways(can = { if (msg.out) it < 0 else it > 0 }, onStart = { home?.cancel() }, onEnd = { if (kotlin.math.abs(drag) >= far) reply(); release() }, onCancel = { release() }) { _, d ->
                    val was = kotlin.math.abs(drag) >= far
                    drag = (drag + d * 0.6f).coerceIn(if (msg.out) -far * 1.6f else 0f, if (msg.out) 0f else far * 1.6f)
                    if (!was && kotlin.math.abs(drag) >= far && s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            } else mod
        },
        horizontalAlignment = if (msg.out) Alignment.End else Alignment.Start) {
        if (group && !msg.out && !grouped && msg.sender.isNotBlank() && !app.booper.engine.Contacts.isLid(msg.sender))
            Text(msg.sender, fontSize = 14.sp, color = nameColor(msg.sender), modifier = Modifier.clickable { openPerson(chatKey.substringBefore('|'), msg.sender, group = chatKey, msg = msg.id) }.padding(start = 16.dp, bottom = 3.dp), fontWeight = FontWeight.SemiBold)
        if (msg.fwd > 0) Row(Modifier.padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Outlined.Forward, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text((if (msg.fwd >= 5) L("Forwarded many times") else L("Forwarded")) + if (msg.fwdFrom.isNotBlank()) " · " + msg.fwdFrom else "", Modifier.padding(start = 4.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val quotedMsg = if (msg.quoted.isBlank()) null else remember(msg.quoted, msg.replyId) { Store.messages.value[chatKey].orEmpty().let { l -> l.firstOrNull { msg.replyId.isNotEmpty() && it.id == msg.replyId } ?: l.firstOrNull { it.out && it.text.trim() == msg.quoted.trim() } } }
        // what they answer of mine stands on my side, above their answer
        val quoteApart = msg.quoted.isNotBlank() && (msg.text.isBlank() || (!msg.out && quotedMsg?.out == true))
        if (quoteApart) QuoteBox(msg.quoted, quotedMsg, mv, Modifier.align(if (msg.out || quotedMsg?.out == true) Alignment.End else Alignment.Start).padding(horizontal = 8.dp, vertical = 2.dp).widthIn(max = 300.dp), onQuote)
        val upl = msg.id.startsWith("pending_") && !msg.id.startsWith("pending_w") && !msg.text.startsWith("⚠")
        Box(contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = if (msg.out) Alignment.End else Alignment.Start) {
        if (msg.viewOnce) ViewOnceCard(chatKey, msg, bg, fg, shape, onLong)
        if (!msg.viewOnce) msg.media.forEach { md ->
            if (md.type == "audio") {
                VoiceBubble(msg.id, chatKey, md.src, md.dur, bg, fg, shape, onLong)
                VoiceText.shown[msg.id]?.let { t -> if (!obscure || reveal) SideNote(t) { VoiceText.dismiss(msg.id) } }
            }
            else if (md.type == "file") FileCard(md, bg, fg, shape, onLong)
            else {
                // groups: a preview until it is tapped
                val low = remember(md.src, mv) { md.type == "image" && Engine.isPreview(md.src) }
                val model = remember(md.src, mv) { Engine.sharp(md.src) } ?: mediaModel(md.src)
                // WhatsApp's own preview is tiny: on Wi-Fi a clear one is fetched while it is looked at
                if (low && (!obscure || reveal)) LaunchedEffect(md.src) { if (Native.freeNet()) Native.sharpen(chatKey, md.src) }
                var loading by remember(md.src, low) { mutableStateOf(false) }
                if (loading) LaunchedEffect(md.src) { kotlinx.coroutines.delay(30_000); loading = false }
                // on Wi-Fi a photo that is looked at comes in full by itself
                if (low && s.autoPhotos) LaunchedEffect(md.src) { kotlinx.coroutines.delay(300); if (Native.freeNet()) { loading = true; Native.downloadMedia(chatKey, md.src) } }
                // a new file under the same name has to be read again, or the small preview stays
                val stamp = remember(md.src, mv) { (model as? File)?.lastModified() ?: 0L }
                val wide = remember(md.src, stamp, low, model) { if (low && model is File) android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { android.graphics.BitmapFactory.decodeFile(model.path, it) }.outWidth else 0 }
                Box(Modifier.padding(vertical = 2.dp).widthIn(max = 300.dp).clip(RoundedCornerShape(s.bubbleRadius.dp))
                    .combinedClickable(onClick = {
                        if (obscure && !reveal) { reveal = true }
                        else if (low) { if (!loading) { loading = true; Native.downloadMedia(chatKey, md.src) } }
                        else openChatMedia(chatKey, md.src)
                    }, onLongClick = onLong)) {
                    // photos and videos get their real shape up front: WhatsApp's small preview would otherwise show tiny
                    val sized = md.type != "sticker" && (md.type == "video" || (md.w > 0 && md.h > 0))
                    val ratio = if (md.w > 0 && md.h > 0) (md.w.toFloat() / md.h).coerceIn(0.56f, 1.9f) else 0.75f
                    if (model != null && mv >= 0) androidx.compose.runtime.key(low, stamp) { AsyncImage(model, null, (if (sized) Modifier.width(260.dp).aspectRatio(ratio) else Modifier.widthIn(max = 300.dp).heightIn(max = if (md.type == "sticker") 170.dp else 440.dp))
                        .let { if (obscure && !reveal && Build.VERSION.SDK_INT >= 31) it.blur(24.dp) else if (low && wide < 300 && Build.VERSION.SDK_INT >= 31) it.blur(3.dp) else it }, contentScale = if (sized) ContentScale.Crop else ContentScale.Fit, filterQuality = androidx.compose.ui.graphics.FilterQuality.High) }
                    else { var asked by remember(md.src) { mutableStateOf(false) }
                    Row(Modifier.background(MaterialTheme.colorScheme.surfaceVariant).clickable {
                        asked = true; Native.downloadMedia(chatKey, md.src)
                    }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        // pictures and stickers fetch themselves when they scroll into view (no toast); the preview replaces this chip when ready
                        var tried by remember(md.src) { mutableStateOf(false) }
                        LaunchedEffect(md.src, mv) { if (!tried && md.type != "video" && s.autoPhotos && (md.type == "sticker" || !Engine.tapToLoad(chatKey)) && !md.src.startsWith("bm:pending_")) { tried = true; asked = true; Native.downloadMedia(chatKey, md.src) } }
                        // nothing came: stop spinning, a tap tries again
                        LaunchedEffect(asked) { if (asked) { kotlinx.coroutines.delay(20_000); asked = false } }
                        if (asked) WaitRing(Modifier.size(22.dp), strokeWidth = 2.dp) else Icon(Icons.Outlined.Download, null, Modifier.size(24.dp))
                        Text(when (md.type) { "video" -> L("Video"); "sticker" -> L("Sticker"); else -> L("Photo") }, Modifier.padding(start = 10.dp), fontSize = 15.sp)
                    } }
                    if (md.live()) LiveMark(Modifier.align(Alignment.TopEnd))
                    if (low) Box(Modifier.align(Alignment.Center).size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                        if (loading) WaitRing(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp)
                        else Icon(Icons.Outlined.Download, L("Download"), tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    if (md.type == "video") Box(Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                }
            }
        }
        if (msg.id.startsWith("pending_w")) Text(L("Sending… tap to cancel") + app.booper.engine.Outbox.why[msg.id]?.let { "\n$it" }.orEmpty(), Modifier.clickable { Native.cancelUpload(chatKey, msg.id) }.padding(horizontal = 14.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        }
        if (upl) Box(Modifier.size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f)).clickable { Native.cancelUpload(chatKey, msg.id) }, contentAlignment = Alignment.Center) {
            WaitRing(Modifier.size(48.dp), color = Color.White, strokeWidth = 3.dp)
            Icon(Icons.Outlined.Close, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        }
        val poll = remember(msg.text, msg.viewOnce) { if (msg.viewOnce) null else pollOf(msg.text) }
        // blurred chats keep the position hidden as well
        val place = remember(msg.text, msg.viewOnce, obscure) { if (msg.viewOnce || obscure) null else placeOf(msg.text) }
        val emojis = if (msg.viewOnce || msg.quoted.isNotBlank()) 0 else emojiOnly(msg.text)
        if (emojis > 0) Text(msg.text.trim(), fontSize = when (emojis) { 1 -> 64.sp; 2, 3 -> 48.sp; else -> 38.sp }, lineHeight = when (emojis) { 1 -> 72.sp; 2, 3 -> 56.sp; else -> 46.sp },
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp).combinedClickable(onClick = {}, onLongClick = { if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); onLong() }))
        else if (poll != null) PollCard(chatKey, msg, poll, bg, fg, shape, onLong)
        else if (place != null) PlaceCard(chatKey, msg, place, bg, fg, shape, onLong)
        else if (!msg.viewOnce && msg.text.isNotBlank()) {
            val url = if (s.linkPreviews) urlRe.find(msg.text)?.value else null
            val og = url?.let { linkLook(it) }
            // a message that is only a link stands as its picture; the address comes out with a long press
            var address by remember(msg.id) { mutableStateOf(false) }
            val bare = og != null && msg.text.trim() == url && !address
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.widthIn(max = 330.dp).clip(shape).background(bg).bubbleFx(s, shape).glassEdge(shape).let { if (s.bubbleBorder) it.border(0.8.dp, Color.White.copy(alpha = 0.28f), shape) else it }
                    .combinedClickable(onClick = { if (obscure) reveal = !reveal }, onDoubleClick = doubleTap(msg, chatKey, onReply), onLongClick = { if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); onLong() })) {
                    // the replied-to message sits inside the bubble; mine is labelled "You"
                    if (msg.quoted.isNotBlank() && !quoteApart) QuoteBox(msg.quoted, quotedMsg, mv, Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp), onQuote)
                    if (url != null && og != null) LinkCard(url, og) { if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); address = true; onLong() }
                    var expanded by remember(msg.id) { mutableStateOf(false) }
                    var overflow by remember(msg.id) { mutableStateOf(false) }
                    val maxL = if (expanded || s.collapseLines <= 0) Int.MAX_VALUE else s.collapseLines
                    if (!bare) Text(if (obscure && !reveal) androidx.compose.ui.text.AnnotatedString(msg.text) else linkified(msg.text, chatKey), color = fg, fontSize = s.msgFontSize.sp, lineHeight = (s.msgFontSize * 1.25f).sp, maxLines = maxL, overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow || (it.lineCount >= maxL && maxL != Int.MAX_VALUE && it.didOverflowHeight) },
                        modifier = Modifier.padding(start = 13.dp, end = 13.dp, top = 7.dp, bottom = if (overflow || expanded) 2.dp else 7.dp)
                            .let { if (obscure && !reveal && Build.VERSION.SDK_INT >= 31) it.blur(8.dp) else it })
                    if (overflow || expanded) Text(if (expanded) L("Show less") else L("Show more"), color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(start = 13.dp, end = 13.dp, bottom = 8.dp, top = 4.dp))
                }
            }
        }
        if (!msg.viewOnce && (!obscure || reveal)) MsgTranslate.shown[msg.id]?.let { t -> SideNote(t.ifEmpty { L("Translating…") }) { MsgTranslate.shown.remove(msg.id) } }
        if (msg.deleted || msg.edits.isNotEmpty()) Row(Modifier.padding(horizontal = 10.dp, vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (msg.deleted) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(14.dp), tint = Color(0xFFF2A7A7))
                Text(L("Deleted by the sender"), Modifier.padding(start = 3.dp), fontSize = 11.sp, color = Color(0xFFF2A7A7))
            }
            if (msg.edits.isNotEmpty()) {
                var before by remember(msg.id) { mutableStateOf(false) }
                Box {
                    Text(L("Edited"), Modifier.clip(RoundedCornerShape(10.dp)).clickable { before = true }.padding(vertical = 3.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DropdownMenu(before && (!obscure || reveal), { before = false }, shape = RoundedCornerShape(20.dp), containerColor = Color.Black, tonalElevation = 0.dp, border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3A3A3C))) {
                        Column(Modifier.widthIn(max = 300.dp).padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(L("Before the edit"), fontSize = 12.sp, color = Color(0xFFB0B0B4))
                            msg.edits.forEach { old -> Text(old, fontSize = 14.sp, lineHeight = 19.sp, color = Color.White) }
                        }
                    }
                }
            }
        }
        if (msg.reactions.isNotBlank() || bookmarked || (msg.time.isNotBlank() && lastOfRun)) Row(Modifier.padding(horizontal = 10.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            if (bookmarked) Icon(Icons.Outlined.Bookmark, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
            if (msg.reactions.isNotBlank()) Reacted(msg, Store.isCrowd(chatKey))
            // the time and the ticks stand under the last of a run only
            if (msg.time.isNotBlank() && lastOfRun) {
                // a tap on the ticks tells when it was delivered and read
                var info by remember(msg.id) { mutableStateOf(false) }
                Box {
                    // over a moving background the time stands on a dark patch, or it is lost against the light
                    val lively = app.booper.data.Prefs.s.collectAsState().value.bgAnim != 0
                    // in a group the messages of the others tell as well who is known to have seen them; the ticks look the other way
                    val theirs = app.booper.data.Extra.flag("othersTicks") && !msg.out && msg.sender.isNotBlank() && remember(chatKey) { othersSeen(chatKey) } && othersKnown(msg, chatKey)
                    Row((if (msg.out || theirs) Modifier.clip(RoundedCornerShape(10.dp)).clickable { info = true }.padding(vertical = 3.dp) else Modifier)
                        .let { if (lively) it.background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(10.dp)).padding(horizontal = 6.dp) else it }, verticalAlignment = Alignment.CenterVertically) {
                        if (theirs) { Box(Modifier.graphicsLayer { scaleX = -1f }) { Ticks(true, Color(0xFF6B6B70)) }; Spacer(Modifier.width(4.dp)) }
                        if (lastOfRun) Text(msg.time, fontSize = 11.sp, color = if (lively) Color(0xFFD5D5D8) else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (msg.out) Ticks(msg.seen || msg.delivered, if (msg.seen) Color.White else Color(0xFF6B6B70))
                        // they listened to it, or opened what can be seen once
                        if (msg.out && msg.heard > 0) Icon(if (msg.viewOnce) Icons.Outlined.Visibility else Icons.Outlined.Headphones, if (msg.viewOnce) L("Opened at") else L("Listened at"), Modifier.padding(start = 4.dp).size(14.dp), tint = Color.White)
                    }
                    if (msg.out || theirs) ReceiptMenu(msg, chatKey, info) { info = false }
                }
            }
        }
    }
    }
}

/** Plays a single video inside the app: streamed http(s) urls ("thumb#v=url" for Instagram) or downloaded files. */
internal fun openVideo(ctx: Context, src: String) { Nav.push(Screen.Video(src)) }

@Composable
private fun VoiceBubble(id: String, key: String, src: String, dur: String, bg: Color, fg: Color, shape: Shape, onLong: () -> Unit) {
    // Instagram gives an address: it is fetched once and then played from here
    val kept = remember(src) { if (src.startsWith("http")) File(Engine.mediaDir(), Engine.hash(src.substringBefore('?')) + ".m4a") else null }
    var got by remember(src) { mutableStateOf(kept?.exists() == true) }
    var fetching by remember(src) { mutableStateOf(false) }
    val vs = rememberCoroutineScope()
    val f = if (kept != null) kept.takeIf { got } else Engine.mediaFile(src)
    val playing = Voice.playing == id
    val active = Voice.current == id
    val ctx = LocalContext.current
    var full by remember { mutableStateOf(false) }
    val bars = remember(id) { val r = java.util.Random(id.hashCode().toLong()); List(64) { 0.2f + r.nextFloat() * 0.8f } }
    var prog by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, active) { while (active) { prog = Voice.position(id); kotlinx.coroutines.delay(80) }; if (!active) prog = 0f }
    if (full && f != null) VoiceFull(id, key, f, bars, dur) { full = false }
    fun play() {
        when {
            f != null -> Voice.toggle(id, f, key)
            kept != null -> if (!fetching) {
                fetching = true
                vs.launch {
                    val ok = voiceFile(key, src) != null
                    fetching = false; got = ok
                    if (ok) Voice.toggle(id, kept, key) else Toast.makeText(ctx, L("Download failed"), Toast.LENGTH_SHORT).show()
                }
            }
            else -> { Native.downloadMedia(Ui.chatKey, src) }
        }
    }
    Row(Modifier.padding(vertical = 2.dp).fillMaxWidth(0.86f).widthIn(max = 340.dp).clip(shape).background(bg).bubbleFx(app.booper.data.Prefs.s.collectAsState().value, shape).glassEdge(shape)
        .combinedClickable(onClick = { play() }, onLongClick = { if (f != null) full = true else onLong() }).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (fetching) WaitRing(Modifier.padding(4.dp).size(24.dp), color = fg, strokeWidth = 2.dp)
        else Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, tint = fg, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(8.dp))
        // waveform: tap or drag to jump
        Waveform(bars, if (active) prog else 0f, fg, Modifier.weight(1f).height(36.dp)) { fr -> if (f != null) Voice.seek(id, f, fr, key) }
        Spacer(Modifier.width(8.dp))
        val left = if (active && Voice.total(id) > 0) Voice.total(id) - Voice.millis(id) else 0
        Text(if (active && left > 0) "%d:%02d".format(left / 60000, left / 1000 % 60) else dur.ifBlank { "--:--" }, color = fg, fontSize = 15.sp)
        if (active) Text(Voice.label, maxLines = 1, softWrap = false, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(10.dp)).background(fg.copy(alpha = 0.18f)).clickable { Voice.cycleSpeed() }.padding(horizontal = 8.dp, vertical = 4.dp))
        // writes the message out as text
        if (f != null) Icon(Icons.Outlined.ClosedCaption, L("Voice to text"), Modifier.padding(start = 6.dp).clip(CircleShape).clickable { VoiceText.run(id, f) }.padding(3.dp).size(22.dp), tint = fg)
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
private fun VoiceFull(id: String, key: String, f: File, bars: List<Float>, dur: String, onClose: () -> Unit) {
    var prog by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) { prog = Voice.position(id); kotlinx.coroutines.delay(60) } }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Waveform(bars, prog, Color.White, Modifier.fillMaxWidth().height(110.dp)) { fr -> Voice.seek(id, f, fr, key) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                val t = Voice.total(id).takeIf { it > 0 }
                Text("%d:%02d".format(Voice.millis(id) / 60000, Voice.millis(id) / 1000 % 60), color = Color(0xFFAAAAAA), fontSize = 13.sp)
                Text(t?.let { "%d:%02d".format(it / 60000, it / 1000 % 60) } ?: dur, color = Color(0xFFAAAAAA), fontSize = 13.sp)
            }
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(Voice.label, maxLines = 1, softWrap = false, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2A2A)).clickable { Voice.cycleSpeed() }.padding(horizontal = 14.dp, vertical = 8.dp))
                Box(Modifier.size(64.dp).clip(CircleShape).background(Color.White).clickable { Voice.toggle(id, f, key) }, contentAlignment = Alignment.Center) {
                    Icon(if (Voice.playing == id) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(40.dp))
                }
                val vctx = LocalContext.current
                IconButton({
                    val ok = saveFile(vctx, f, "Booper_voice_${System.currentTimeMillis()}.ogg", "audio/ogg")
                    Toast.makeText(vctx, if (ok) L("Saved to Downloads") else L("Could not save"), Toast.LENGTH_SHORT).show()
                }) { Icon(Icons.Outlined.Download, L("Download"), tint = Color.White) }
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

/** What a page says of itself for a preview; null while it is not known, or when it says nothing. */
@Composable
private fun linkLook(url: String): Og? {
    val og by produceState(initialValue = ogCache[url], url) {
        if (!ogCache.containsKey(url)) { val r = withContext(Dispatchers.IO) { fetchOg(url) }; ogCache[url] = r; value = r }
    }
    return og
}

@Composable
private fun LinkCard(url: String, o: Og, onLong: () -> Unit) {
    Column(Modifier.widthIn(max = 330.dp).combinedClickable(onLongClick = onLong) { visitLink(url) }) {
        if (o.image.isNotBlank()) AsyncImage(o.image, null, Modifier.widthIn(max = 330.dp).heightIn(max = 220.dp).background(Color.Black), contentScale = ContentScale.Crop)
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 8.dp)) {
            Text(o.title, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (o.desc.isNotBlank()) Text(o.desc, fontSize = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            Text(o.site, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** A green dot at the edge of a person's picture while they are online. */
@Composable
internal fun OnlineDot(keys: List<String>, size: androidx.compose.ui.unit.Dp, modifier: Modifier) {
    if (keys.any { Native.presence[it]?.first == true }) Box(modifier.size(size).clip(CircleShape).background(Color.Black).padding(2.dp).clip(CircleShape).background(Color(0xFF25D366)))
}

/** "online" or when they were last here, from whichever id of the person tells it; null when nothing is known. */
private fun seenText(keys: List<String>): String? {
    val all = keys.mapNotNull { Native.presence[it] }
    if (all.any { it.first }) return L("online")
    val t = all.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: return null
    return L("last seen") + " " + stamp(t)
}

/** Own notification sound and vibration of one chat. */
@Composable
private fun ChatSoundDialog(key: String, m: ChatMeta, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    fun save(f: (ChatMeta) -> ChatMeta) = Store.linked(key).forEach { k -> Store.editMeta(k, f) }
    fun hear(p: String) { if (p != "none") runCatching { android.media.RingtoneManager.getRingtone(ctx, if (p.isEmpty()) Notifier.soundUri() else Notifier.soundUri(p)).play() } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            @Suppress("DEPRECATION") val u = r.data?.getParcelableExtra<Uri>(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            val v = u?.toString() ?: "none"
            save { it.copy(sound = v) }; hear(v)
        }
    }
    val own = m.sound !in listOf("", "booper", "default", "none")
    @Composable fun line(text: String, on: Boolean, click: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = click).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.RadioButton(on, null, colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = Color.White)); Spacer(Modifier.width(12.dp)); Text(text)
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(L("Sound and vibration")) }, confirmButton = { TextButton(onDismiss) { Text(L("Close")) } }, text = {
        Column {
            listOf("" to L("Like the other chats"), "booper" to "Booper", "default" to L("System default"), "none" to L("Silent")).forEach { (v, n) -> line(n, m.sound == v) { save { it.copy(sound = v) }; hear(v) } }
            line(if (own) L("Choose from device") + ": " + Notifier.soundLabel(m.sound) else L("Choose from device") + "…", own) {
                pick.launch(Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_NOTIFICATION)
                    .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true).putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, if (own) Uri.parse(m.sound) else null as Uri?))
            }
            Text(L("Vibration"), Modifier.padding(top = 10.dp, bottom = 6.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(L("Default"), L("Short"), L("Long"), L("Three times"), L("Off"), L("Heartbeat"), "SOS", L("Long then short")).forEachIndexed { i, n -> Pill(n, m.vibrate == i) { save { it.copy(vibrate = i) } } }
            }
        }
    })
}

private fun groupPeople(o: org.json.JSONObject): List<GroupPerson> {
    val ps = o.optJSONArray("people")
    return (0 until (ps?.length() ?: 0)).map { i -> ps!!.getJSONObject(i).let {
        GroupPerson(it.optString("id"), app.booper.engine.Contacts.name(it.optString("name").ifBlank { "+" + it.optString("phone") }), it.optString("phone"), it.optBoolean("admin"), it.optBoolean("me"))
    } }.sortedWith(compareByDescending<GroupPerson> { it.me }.thenByDescending { it.admin }.thenBy { it.name.lowercase() })
}

@Composable
fun ChatInfoScreen(key: String, from: Screen.Person? = null) {
    if (Store.account(key.substringBefore('|'))?.network?.kind == Kind.AI) { AiInfoScreen(key); return }
    val c = Store.chat(key)
    val acc = Store.account(key.substringBefore('|'))
    val metaAll by Store.meta.collectAsState()
    val m = metaAll[key] ?: ChatMeta()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var dlg by remember { mutableStateOf("") }
    val mv by Engine.mediaVersion.collectAsState()
    val title = c?.title ?: key
    val netName = acc?.network?.title ?: ""
    var exporting by remember { mutableStateOf(false) }
    val exportChat = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { u ->
        if (u != null) scope.launch(Dispatchers.IO) { ctx.contentResolver.openOutputStream(u, "wt")?.use { it.write(ChatExport.text(key, title, netName).toByteArray()) } }
    }
    val exportZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u ->
        if (u != null) {
            Toast.makeText(ctx, L("Exporting…"), Toast.LENGTH_SHORT).show()
            // it goes on when this screen is left
            val app = ctx.applicationContext
            feedScope.launch {
                val r = kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { ChatExport.zip(app, key, title, netName, u) { _, _ -> } } }
                Toast.makeText(app, r.fold({ if (it == 0) L("Exported") else L("Exported. %d files were not on this phone.").format(it) }, { L("Could not export") + ": " + it.message }), Toast.LENGTH_LONG).show()
            }
        }
    }
    val exportName = title.replace(Regex("[^\\p{L}\\p{N} ._-]"), "")
    if (exporting) androidx.compose.material3.AlertDialog({ exporting = false }, containerColor = Color.Black, title = { Text(L("Export chat"), color = Color.White) }, text = {
        Column {
            MenuRow(Icons.Outlined.PhotoLibrary, L("ZIP with photos and files"), sub = L("A page that looks like the chat, and a text file")) { exporting = false; exportZip.launch("$exportName.zip") }
            MenuRow(Icons.Outlined.Description, L("Text only"), sub = L("File names stand where the pictures were")) { exporting = false; exportChat.launch("$exportName.txt") }
        }
    }, confirmButton = { androidx.compose.material3.TextButton({ exporting = false }) { Text(L("Cancel")) } })
    val exportPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        if (u != null) {
            Toast.makeText(ctx, L("Making the PDF…"), Toast.LENGTH_SHORT).show()
            // goes on when this screen is left
            Thread {
                val list = app.booper.data.Timeline.merge(Store.linked(key).map { k -> k to Store.messages.value[k].orEmpty() }).first
                val ok = runCatching { ctx.contentResolver.openOutputStream(u)!!.use { o ->
                    app.booper.engine.ChatPdf(app.booper.engine.Contacts.name(c?.name() ?: ""), "${acc?.network?.title ?: ""} · ${list.size} · " + java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(java.util.Date()), c?.group == true).write(list, o)
                } }.isSuccess
                android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(ctx.applicationContext, if (ok) L("PDF saved") else L("Could not make the PDF"), Toast.LENGTH_LONG).show() }
            }.start()
        }
    }
    var callDlg2 by remember { mutableStateOf(false) }
    if (callDlg2) CallDialog(key) { callDlg2 = false }
    // what was shown last time is there at once, so the page does not jump when you come back from a member
    val last = remember(key) { runCatching { org.json.JSONObject(GroupPages.details[key] ?: "{}") }.getOrDefault(org.json.JSONObject()) }
    var gDesc by remember { mutableStateOf(last.optString("description")) }
    var gPeople by remember { mutableStateOf(groupPeople(last)) }
    var gName by remember { mutableStateOf("") }
    var gAdmin by remember { mutableStateOf(false) }
    var gAnnounce by remember { mutableStateOf(false) }
    var gLocked by remember { mutableStateOf(false) }
    var gVer by remember { mutableStateOf(0) }
    var gEdit by remember { mutableStateOf("") }        // "name" | "topic" | "add"
    var gLink by remember { mutableStateOf<String?>(null) }
    val groupOk = c?.group == true && (acc?.network == Network.WHATSAPP || acc?.network == Network.TELEGRAM || acc?.network == Network.SIGNAL)
    // WhatsApp lets every member edit name/description unless "only admins can edit" is on
    val canEdit = gAdmin || ((acc?.network == Network.WHATSAPP || acc?.network == Network.SIGNAL) && !gLocked)
    fun gRun(action: String, arg: String = "", done: (String) -> Unit = { gVer++ }) = scope.launch {
        val res = withContext(Dispatchers.IO) { runCatching { Native.groupAction(key, action, arg) } }
        res.onSuccess { done(it) }.onFailure { Toast.makeText(ctx, L("Failed") + ": " + (it.message ?: ""), Toast.LENGTH_LONG).show() }
    }
    val showPeople = GroupPages.open[key] == true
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
                val json = Native.groupDetails(key)
                if (json != "{}") GroupPages.details[key] = json
                val o = org.json.JSONObject(json)
                val l = groupPeople(o)
                withContext(Dispatchers.Main) {
                    gDesc = o.optString("description"); gPeople = l; gName = o.optString("name"); gAdmin = o.optBoolean("iAmAdmin")
                    gAnnounce = o.optBoolean("announce"); gLocked = o.optBoolean("locked")
                }
            }
        }
    }
    if (gEdit == "add" && acc != null) AddMembers(acc, key, gPeople.flatMap { p -> listOf(p.id, p.id.substringBefore('@'), p.phone.filter { it.isDigit() }) }.filter { it.isNotBlank() }.toSet()) { changed -> gEdit = ""; if (changed) gVer++ }
    else if (gEdit.isNotEmpty()) {
        var v by remember(gEdit) { mutableStateOf(when (gEdit) { "name" -> gName.ifBlank { c?.title ?: "" }; "topic" -> gDesc; else -> "" }) }
        AlertDialog(onDismissRequest = { gEdit = "" },
            title = { Text(when (gEdit) { "name" -> L("Group name"); else -> L("Description") }) },
            text = {
                Column {
                    OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth(), singleLine = gEdit != "topic", maxLines = if (gEdit == "topic") 8 else 1)
                }
            },
            confirmButton = { TextButton({
                val a = gEdit; val t = v.trim(); gEdit = ""
                gRun(a, t) { if (a == "name") Store.setChatField(key) { ch -> ch.copy(title = t) }; gVer++ }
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
    // the page of one person keeps asking whether they are online
    if (c != null && !c.group && acc?.network?.native == true) DisposableEffect(key) {
        val job = scope.launch { while (true) { app.booper.engine.Engine.front.first { it > 0 }; kotlinx.coroutines.delay(800); Native.lookOnline(key); kotlinx.coroutines.delay(30_000) } }
        onDispose { job.cancel(); if (Engine.visibleChat != key) Native.close(key) }
    }
    val off = app.booper.data.Prefs.s.collectAsState().value.infoHidden.split(',').toSet()
    androidx.compose.runtime.CompositionLocalProvider(LocalTight provides true) {
    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding(), state = GroupPages.scroll.getOrPut(key) { androidx.compose.foundation.lazy.LazyListState() }, horizontalAlignment = Alignment.CenterHorizontally, contentPadding = PaddingValues(bottom = 40.dp)) {
        // holding a row hides it here and for all other chats; Settings has the list to bring it back
        fun row(id: String, always: Boolean = false, content: @Composable () -> Unit) { if (always || id !in off) item { Column(Modifier.onHold { hideInfo(id); Toast.makeText(ctx, L("Hidden. Settings, Customize, Chat info rows brings it back"), Toast.LENGTH_LONG).show() }) { content() } } }
        item { Row(Modifier.fillMaxWidth().padding(10.dp)) { IconButton({ Nav.pop() }) { Icon(Icons.Outlined.Close, null, Modifier.size(24.dp)) } } }
        item {
            Box {
                val avs = (if (mv >= 0) c?.avatarSrc() else null) ?: from?.let { MemberPics.byId[it.id] ?: Native.senderAvatars[it.name] }
                // the small picture is there at once; the sharp one is asked for and lies itself over it
                var large by remember(key) { mutableStateOf<String?>(null) }
                LaunchedEffect(key) {
                    if (c?.group != true && (acc?.network == Network.WHATSAPP || acc?.network == Network.TELEGRAM) && Engine.avatarOverride(key) == null)
                        large = largeFace(Screen.Face(acc.id, from?.name ?: c?.title.orEmpty(), from?.id?.ifBlank { null } ?: key.substringAfter('|'), from?.group.orEmpty(), from?.msg.orEmpty()))
                }
                Box(Modifier.clip(CircleShape).clickable {
                    // all photos: the ones chosen here, then the network's own
                    val l = (Engine.photos(key) + listOfNotNull(large ?: c?.avatar ?: avs)).distinct().map { GalleryItem(it, Engine.mediaFile(it)?.let { x -> Engine.isClip(x) } == true) }
                    if (l.isNotEmpty()) Nav.push(Screen.Gallery(l, 0)) else dlg = if (c?.group == true) "icon" else "face"
                }) {
                    if (c?.group == true && avs == null) GroupHead(c.key, 88.dp) else Avatar(avs, c?.name() ?: "", 88.dp, badge = false)
                    large?.let { l -> (if (l.startsWith("http")) l else Engine.mediaFile(l))?.let { coil.compose.AsyncImage(it, null, Modifier.size(88.dp).clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop) } }
                }
                if (c?.group != true) OnlineDot(Store.linked(key), 20.dp, Modifier.align(Alignment.TopEnd))
                // the network is told by its mark, not in words
                acc?.let { NetBadge(it.network, Modifier.align(Alignment.BottomStart).offset(x = (-4).dp, y = 4.dp), 30.dp) }
                Box(Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp).size(30.dp).clip(CircleShape).background(Color.White)
                    .clickable { dlg = "photos" }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.PhotoCamera, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.padding(horizontal = 24.dp).clip(RoundedCornerShape(14.dp)).clickable { dlg = "nick" }.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                // as wide as the pencil on the other side, so that the name stands in the middle
                Spacer(Modifier.width(28.dp))
                Text(c?.name() ?: "", Modifier.weight(1f, false), fontSize = 22.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Outlined.Edit, L("Nickname"), Modifier.padding(start = 10.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val digits = c?.id?.substringBefore("@").orEmpty()
            val number = if (acc?.network == Network.WHATSAPP && digits.isNotEmpty() && digits.all(Char::isDigit) && c?.group != true) "+$digits" else null
            val subClip = LocalClipboardManager.current
            if (number != null) Text(number, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 4.dp).clickable {
                subClip.setText(androidx.compose.ui.text.AnnotatedString(number)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show() })
            // which account it is matters only where there are several of the network
            val several = Store.accounts.collectAsState().value.count { it.enabled && it.network == acc?.network } > 1
            if (several) Text(acc?.name.orEmpty(), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            if (c?.group != true) seenText(Store.linked(key))?.let { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)) {
                if (from != null) Column(Modifier.weight(1f).clickable { Nav.openChat(key) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.Mail, null, Modifier.size(24.dp)); Spacer(Modifier.height(8.dp)); Text(L("Message"), fontSize = 13.sp)
                }
                Column(Modifier.weight(1f).clickable { callDlg2 = true }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.Call, null, Modifier.size(24.dp)); Spacer(Modifier.height(8.dp)); Text(L("Call"), fontSize = 13.sp)
                }
                Column(Modifier.weight(1f).clickable { dlg = "info" }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.AccountCircle, null, Modifier.size(24.dp)); Spacer(Modifier.height(8.dp)); Text(L("Info"), fontSize = 13.sp)
                }
                if ("search" !in off) Column(Modifier.weight(1f).onHold { hideInfo("search") }.clickable { Nav.push(Screen.ChatMedia(key)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.Search, null, Modifier.size(24.dp)); Spacer(Modifier.height(8.dp)); Text(L("Search"), fontSize = 13.sp)
                }
                if (groupOk && "invite" !in off) Column(Modifier.weight(1f).clickable { gRun("invite") { gLink = it } }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.Link, null, Modifier.size(24.dp)); Spacer(Modifier.height(8.dp)); Text(L("Invite link"), fontSize = 13.sp)
                }
                // saved or not, the system editor lets you add the number as a new contact or to an existing one
                if (chatPhone(c) != null) {
                    val cx = LocalContext.current
                    Column(Modifier.weight(1f).clickable { c?.let { addToContacts(cx, it) } }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.PersonAdd, null, Modifier.size(24.dp)); Spacer(Modifier.height(8.dp)); Text(L("Save"), fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
        // near the top, so that it is found
        if (acc?.network == Network.WHATSAPP) {
            app.booper.engine.ChatNotes.timer(key)?.takeIf { it > 0 }?.let { t -> row("timer") { MenuRow(Icons.Outlined.AccessTime, L("Disappearing messages"), sub = app.booper.engine.ChatNotes.span(t)) {} } }
            val last = if (c?.group == true) null else Store.messages.value[key]?.lastOrNull { !it.out }
            val dev = last?.let { app.booper.engine.ChatNotes.device(it.id) }.orEmpty()
            if (dev.isNotEmpty()) row("device") { MenuRow(Icons.Outlined.PhoneAndroid, L("Last wrote from: %s").format(dev), sub = L("A guess by the shape of the message's number")) {} }
        }
        row("look") { MenuRow(Icons.Outlined.FormatPaint, L("Look of this chat"), sub = L("Bubble colors and background")) { dlg = "look" } }
        if (from != null && from.iAmAdmin && from.id.isNotBlank()) {
            fun member(action: String) = scope.launch {
                withContext(Dispatchers.IO) { runCatching { Native.groupAction(from.group, action, from.id) } }
                    .onSuccess { Nav.pop() }.onFailure { Toast.makeText(ctx, L("Failed") + ": " + (it.message ?: ""), Toast.LENGTH_LONG).show() }
            }
            item { MenuRow(Icons.Outlined.Shield, if (from.admin) L("Dismiss as admin") else L("Make group admin")) { member(if (from.admin) "demote" else "promote") } }
            item { MenuRow(Icons.Outlined.PersonRemove, L("Remove from group")) { member("remove") } }
        }
        if (groupOk) {
            if (gPeople.isNotEmpty()) item {
                MenuRow(Icons.Outlined.Group, L("People") + " (${gPeople.size})", trailing = { Row(verticalAlignment = Alignment.CenterVertically) { if (!showPeople) FaceStack(acc?.id.orEmpty(), gPeople); Icon(if (showPeople) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.padding(start = 6.dp)) } }) { GroupPages.open[key] = !showPeople }
            }
            if (showPeople) {
                item { OutlinedTextField(pq, { pq = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, placeholder = { Text(L("Search")) }, shape = RoundedCornerShape(24.dp)) }
                items(gPeople.filter { pq.isBlank() || it.name.contains(pq, true) || it.phone.contains(pq) }) { gp ->
                    val nm = if (gp.me) L("You") else gp.name; val ph = gp.phone; val adm = gp.admin
                    Row(Modifier.fillMaxWidth().clickable(enabled = !gp.me) { openPerson(acc?.id.orEmpty(), gp.name, gp.id, gp.phone, key, gp.admin, gAdmin) }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.clip(CircleShape).clickable(enabled = !gp.me) { Nav.push(Screen.Face(acc?.id.orEmpty(), gp.name, gp.id, key)) }) { MemberFace(acc?.id.orEmpty(), gp.id, gp.name, 40, nameColor(nm)) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(nm, fontSize = 16.sp); if (ph.isNotBlank() && ph != nm.removePrefix("+")) Text("+$ph", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (adm) Text(L("Admin"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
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
                        // 3 lines first, "Read more" for the whole description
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
            if (gAdmin) item { MenuRow(Icons.Outlined.PersonAdd, L("Add members")) { gEdit = "add" } }
            if (acc?.network == Network.WHATSAPP && gAdmin) {
                item { MenuRow(Icons.Outlined.Campaign, L("Only admins can send messages"), trailing = { BSwitch(gAnnounce) { v -> gAnnounce = v; gRun("announce", if (v) "1" else "0") } }) {
                    gAnnounce = !gAnnounce; gRun("announce", if (gAnnounce) "1" else "0") } }
                item { MenuRow(Icons.Outlined.Lock, L("Only admins can edit group info"), trailing = { BSwitch(gLocked) { v -> gLocked = v; gRun("locked", if (v) "1" else "0") } }) {
                    gLocked = !gLocked; gRun("locked", if (gLocked) "1" else "0") } }
            }
        }
        // merged people: the switch belongs to their TikTok chat
        Store.linked(key).firstOrNull { k -> Store.account(k.substringBefore('|'))?.network == app.booper.data.Network.TIKTOK && Store.chat(k)?.group != true }?.let { k -> row("streak") {
            var on by remember(k) { mutableStateOf(app.booper.engine.Streak.text(k)) }
            var ask by remember { mutableStateOf(false) }
            fun put(t: String) { app.booper.engine.Streak.set(k, t); on = t }
            MenuRow(Icons.Outlined.LocalFireDepartment, L("Keep the TikTok streak"), sub = if (on.isBlank()) L("Writes once a day when you have not") else L("Every day") + ": " + on, trailing = { BSwitch(on.isNotBlank()) { v -> if (v) ask = true else put("") } }) { ask = true }
            if (ask) {
                var t by remember { mutableStateOf(on.ifBlank { "🔥" }) }
                AlertDialog(onDismissRequest = { ask = false }, title = { Text(L("Keep the TikTok streak")) },
                    text = { Column { Text(L("Sent from noon on, only on days you have not written yourself. The streak also needs an answer from the other side."), fontSize = 13.sp); OutlinedTextField(t, { t = it }, singleLine = true) } },
                    confirmButton = { TextButton({ put(t.trim()); ask = false }) { Text(L("Save")) } }, dismissButton = { TextButton({ ask = false }) { Text(L("Cancel")) } })
            }
        } }
        row("note") { MenuRow(Icons.Outlined.Description, L("Private note"), sub = m.note.takeIf { it.isNotBlank() }?.let { if (it.length > 160) it.take(160) + "…" else it }) { dlg = "note" } }
        row("stats") { MenuRow(Icons.Outlined.BarChart, L("Chat statistics")) { Nav.push(Screen.ChatStats(key)) } }
        if (!m.hidden && (Panes.on || app.booper.data.Prefs.v.secondChat)) row("beside") {
            var pick by remember { mutableStateOf(false) }
            MenuRow(Icons.Outlined.VerticalSplit, L("Open beside another chat")) { pick = true }
            if (pick) ChatPicker(L("Second chat"), "", without = Store.linked(key).toSet() + key, single = true, onDismiss = { pick = false }) { to -> pick = false; openBeside(key, to.first()) }
        }
        row("media") {
            fun flip() { Store.editMeta(key) { it.copy(gallery = !it.gallery) }; if (Store.meta(key).gallery) scope.launch(Dispatchers.IO) { exportChatMedia(ctx, key) } }
            MenuRow(Icons.Outlined.PhotoLibrary, L("Media visibility"), trailing = { BSwitch(m.gallery) { flip() } }) { flip() }
        }
        row("bookmarks") { MenuRow(Icons.Outlined.Bookmark, L("Bookmarks"), trailing = { Icon(Icons.Outlined.ChevronRight, null) }) { Nav.push(Screen.Starred(key)) } }
        row("mute") { val silent = m.muted || (key.endsWith("@newsletter") && Store.chat(key)?.mutedRemote == true)
        MenuRow(if (silent) Icons.Outlined.Notifications else Icons.Outlined.NotificationsOff, if (silent) L("Unmute") else L("Mute")) { Store.editMeta(key) { it.copy(muted = !silent) }; if (silent && key.endsWith("@newsletter")) app.booper.engine.Native.channelSound(key) } }
        if (c?.group == true && acc?.network?.native == true) row("mentions", m.mentions) {
            SwitchRow(Icons.Outlined.AlternateEmail, L("Only when I am mentioned"), L("This group notifies only when you are named or someone answers you"), m.mentions) { v -> Store.linked(key).forEach { k -> Store.editMeta(k) { it.copy(mentions = v, muted = if (v) false else it.muted) } } }
        }
        if (c != null && !c.group && acc?.network?.native == true) row("online", m.watch) {
            SwitchRow(Icons.Outlined.Visibility, L("Tell me when online"),
                if (acc.network == Network.WHATSAPP) L("WhatsApp only tells this to those who are online themselves: you look online while this is on, and your phone's WhatsApp may stay silent") else L("If the person lets you see it"), m.watch) { v ->
                Store.linked(key).forEach { k -> Store.editMeta(k) { it.copy(watch = v) }; Native.watch(k.substringBefore('|')) }
            }
        }
        row("sound") { MenuRow(Icons.Outlined.MusicNote, L("Sound and vibration"), sub = if (m.sound.isEmpty() && m.vibrate == 0) L("Like the other chats") else listOfNotNull(m.sound.ifBlank { null }?.let { Notifier.soundLabel(it) },
            L("Vibration").takeIf { m.vibrate != 0 }).joinToString(" · ")) { dlg = "sound" } }
        row("lang", m.lang.isNotEmpty()) {
            var pick by remember { mutableStateOf(false) }
            MenuRow(Icons.Outlined.Translate, L("Language of this chat"), sub = if (m.lang.isEmpty()) L("Phone's language") else app.booper.engine.MsgTranslate.name(m.lang)) { pick = true }
            if (pick) LanguageDialog(L("Language of this chat"), listOf("" to L("Phone's language")) + app.booper.engine.MsgTranslate.languages(), m.lang, { pick = false }) { v -> editPerson(key) { it.copy(lang = v) }; pick = false }
        }
        if (app.booper.data.Extra.flag("miniTools")) row("tools") {
            var open by remember { mutableStateOf(false) }
            MenuRow(Icons.Outlined.Casino, L("Mini tools"), sub = listOf(countdownLine(key), app.booper.data.Extra.text("urgent_$key")).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { L("Countdown, urgent word, random pick and more") }) { open = true }
            if (open) ToolsSheet(key, if (c?.group != true) emptyList() else (Native.people[key].orEmpty().filter { !it.me }.map { it.name }.ifEmpty { Store.messages.value[key].orEmpty().filter { !it.out }.map { it.sender } }).filter { it.isNotBlank() }.distinct()) { open = false }
        }
        if (app.booper.data.Extra.flag("showZone")) row("zone") {
            val z = app.booper.data.Extra.text("zone_$key")
            MenuRow(Icons.Outlined.AccessTime, L("Time zone"), sub = z.substringAfter('/').replace('_', ' ').ifEmpty { L("None") }) {
                val all = listOf("") + zones
                app.booper.data.Extra.put("zone_$key", all[(all.indexOf(z) + 1) % all.size])
            }
        }
        row("home") { MenuRow(Icons.Outlined.PushPin, L("Add to the home screen")) { pinShortcut(ctx, key) } }
        row("bubble") { MenuRow(Icons.Outlined.ChatBubbleOutline, L("Bubble"), sub = listOf(L("Default"), L("Always"), L("Never"))[m.bubble.coerceIn(0, 2)]) {
            Store.editMeta(key) { it.copy(bubble = (it.bubble + 1) % 3) }
        } }
        if (c?.group != true) row("merge") {
            val others = Store.channels(key).filter { Store.account(it.substringBefore('|'))?.network != acc?.network }
            MenuRow(Icons.AutoMirrored.Outlined.CallMerge, L("Merge with…"), sub = others.mapNotNull { k -> Store.account(k.substringBefore('|'))?.network?.title }.joinToString(", ").ifBlank { null }) { dlg = "merge" }
        }
        if (Store.channels(key).size > 1) row("unmerge") { MenuRow(Icons.AutoMirrored.Outlined.CallSplit, L("Unmerge")) { Store.unmerge(key) } }
        item { Spacer(Modifier.height(18.dp)) }
        if (c?.group == true && acc?.network?.kind == Kind.NATIVE && acc.network != Network.INSTAGRAM) row("leave") {
            MenuRow(Icons.AutoMirrored.Outlined.ExitToApp, L("Leave group / channel")) { Native.leave(key); Store.editMeta(key) { it.copy(archived = true) }; Nav.pop() }
        }
        row("sysnotif") { MenuRow(Icons.Outlined.Notifications, L("System notification settings")) {
            ctx.startActivity(Intent(SysSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(SysSettings.EXTRA_CHANNEL_ID, Notifier.channel(key)))
        } }
        row("obscure") { MenuRow(Icons.Outlined.VisibilityOff, L("Obscure Messages"), trailing = { BSwitch(m.obscure) { v -> Store.editMeta(key) { it.copy(obscure = v) } } }) { Store.editMeta(key) { it.copy(obscure = !it.obscure) } } }
        row("remind", m.reminderAt > 0) { MenuRow(Icons.Outlined.AccessTime, if (m.reminderAt > 0) L("Remove reminder") else L("Remind me")) {
            if (m.reminderAt > 0) Store.editMeta(key) { it.copy(reminderAt = 0) } else { dlg = "remind" } } }
        row("labels") { MenuRow(Icons.AutoMirrored.Outlined.Label, L("Labels")) { dlg = "labels" } }
        row("lock") { MenuRow(Icons.Outlined.Lock, L("Chat lock"), trailing = { BSwitch(m.locked) { v -> Nav.auth(L("Chat lock")) { Store.editMeta(key) { it.copy(locked = v) } } } }) {
            Nav.auth(L("Chat lock")) { Store.editMeta(key) { it.copy(locked = !it.locked) } } } }
        row("vault", m.hidden) { MenuRow(Icons.Outlined.VisibilityOff, if (m.hidden) L("Take out of the vault") else L("Move to hidden vault"), sub = L("Appears nowhere and sends no notifications")) {
            if (m.hidden) HiddenVault.hide(key, false) else { val had = HiddenVault.hasPin; HiddenVault.put(key); if (had) Nav.home() } } }
        row("pdf") { MenuRow(Icons.Outlined.PictureAsPdf, L("Export as PDF"), sub = L("With bubbles and photos, to read or print")) { exportPdf.launch(((c?.name() ?: "chat").replace(Regex("[^\\p{L}\\p{N} ._-]"), "") + ".pdf")) } }
        row("export") { MenuRow(Icons.Outlined.Download, L("Export chat"), sub = L("With photos and files, or as text")) { exporting = true } }
    }
    }
    when (dlg) {
        "remind" -> TimePickDialog(L("Remind me"), { dlg = "" }) { t -> Store.editMeta(key) { it.copy(reminderAt = t) }; Notifier.alarm(t, ActionReceiver.REMIND, key, key.hashCode() + 11) }
        "labels" -> LabelPicker(key) { dlg = "" }
        "merge" -> MergePicker(key) { dlg = "" }
        "sound" -> ChatSoundDialog(key, m) { dlg = "" }
        "icon" -> GroupIconPicker(key) { dlg = "" }
        "face" -> FacePicker(key, c?.name().orEmpty(), { dlg = "photos" }) { dlg = "" }
        "look" -> LookSheet(key, m) { dlg = "" }
        "note" -> NoteSheet(key, m.note) { dlg = "" }
        "photos" -> PhotosSheet(key, if (c?.group == true) ({ dlg = "icon" }) else null, if (c?.group == true) null else ({ dlg = "face" }), forAll = groupOk && canEdit && acc?.network != Network.SIGNAL) { dlg = "" }
        "nick" -> NickSheet(key, m.nick, c?.title ?: "", if (groupOk && canEdit) ({ n -> gRun("name", n) { Store.setChatField(key) { ch -> ch.copy(title = n) }; editPerson(key) { it.copy(nick = "") }; Toast.makeText(ctx, L("Group name changed"), Toast.LENGTH_SHORT).show(); gVer++ } }) else null) { dlg = "" }
        "info" -> AlertDialog(onDismissRequest = { dlg = "" }, confirmButton = { TextButton({ dlg = "" }) { Text(L("Close")) } }, title = { Text(c?.title ?: "") }, text = {
            Text("${acc?.network?.title} · ${acc?.name}\nID: ${c?.id}\n${L("Messages stored")}: ${Store.messages.value[key]?.size ?: 0}")
        })
    }
}

private fun hideInfo(id: String) = app.booper.data.Prefs.update { it.copy(infoHidden = (it.infoHidden.split(',').filter { x -> x.isNotBlank() } + id).distinct().joinToString(",")) }

/** Holding what is inside runs [act], and lifting the finger then does not count as a tap. */
@Composable
fun Modifier.onHold(act: () -> Unit): Modifier {
    val hap = androidx.compose.ui.platform.LocalHapticFeedback.current
    val a by androidx.compose.runtime.rememberUpdatedState(act)
    return pointerInput(Unit) {
        val first = androidx.compose.ui.input.pointer.PointerEventPass.Initial
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false, pass = first)
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) { val c = awaitPointerEvent(first).changes.firstOrNull { it.id == d.id } ?: break; if (!c.pressed || (c.position - d.position).getDistance() > viewConfiguration.touchSlop) break }
                true
            }
            if (ended == null) {
                hap.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); a()
                do { val e = awaitPointerEvent(first); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
            }
        }
    }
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
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color.Black, shape = RoundedCornerShape(24.dp),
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
fun SendLaterScreen() {
    val sched by Store.scheduled.collectAsState()
    SubPage(L("Send Later")) {
        if (sched.isEmpty()) item { Text(L("No scheduled messages. Type a message in a chat and tap the clock."), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(sched.filter { !Store.meta(it.chatKey).hidden }, key = { it.id }) { sc ->
            MenuRow(Icons.Outlined.Update, sc.text, sub = "${Store.chat(sc.chatKey)?.name() ?: "?"} · ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(sc.at))}",
                trailing = { IconButton({ Store.unschedule(sc.id) }) { Icon(Icons.Outlined.Delete, null) } }) { Nav.openChat(sc.chatKey) }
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
    // read again whenever a download lands, so the card knows the file is here
    val f = remember(md.src, mv) { Engine.mediaFile(md.src)?.takeIf { it.length() > 0 } }
    var waiting by remember(md.src) { mutableStateOf(false) }
    var openAfter by remember(md.src) { mutableStateOf(false) }
    // its first page; until that is there the small picture the sender's phone put along
    val small = remember(md.src, mv) { fileThumb(md.src) }
    val thumb = docPage(f, ext) ?: small
    LaunchedEffect(f != null, waiting) {
        if (f != null) { waiting = false; if (openAfter) { openAfter = false; openFile(ctx, f, name) } }
        else if (waiting) { kotlinx.coroutines.delay(120_000); if (waiting) { waiting = false; Toast.makeText(ctx, L("Download failed"), Toast.LENGTH_SHORT).show() } }
    }
    val here = LocalChat.current.ifEmpty { Ui.chatKey }
    fun fetch(thenOpen: Boolean) { waiting = true; openAfter = thenOpen; Native.downloadMedia(here, md.src) }
    fun stop() { waiting = false; openAfter = false; Native.cancelDownload(md.src) }
    // one of the numbered parts of a larger file: a tap brings them all and puts them together
    val piece = remember(name) { Joined.of(name) }
    val whole = "join|" + md.src; val joining = Brings.busy.containsKey(whole)
    // a document that is not too large comes by itself on Wi-Fi, so that one sees what it is
    LaunchedEffect(md.src) { if (f == null && DocPreview.can(ext) && fewMb(size) && Native.freeNet() && docsAsked.add(md.src)) { kotlinx.coroutines.delay(400); Native.downloadMedia(here, md.src) } }
    Column(Modifier.padding(vertical = 2.dp).widthIn(max = 330.dp).then(if (thumb != null || DocPreview.can(ext)) Modifier.fillMaxWidth() else Modifier).clip(shape).background(bg).bubbleFx(app.booper.data.Prefs.s.collectAsState().value, shape).glassEdge(shape)
        .combinedClickable(onClick = { if (piece != null) Brings.keep(ctx, whole, piece.first) { Joined.whole(here, md.src, piece.first) } else if (f != null) openFile(ctx, f, name) else if (waiting) stop() else fetch(true) }, onLongClick = onLong)) {
        if (thumb != null) androidx.compose.foundation.Image(thumb, null, Modifier.fillMaxWidth().aspectRatio((thumb.width.toFloat() / thumb.height).coerceIn(1.2f, 2.4f)).background(Color.White), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                if (waiting || joining) WaitRing(Modifier.size(24.dp), color = fg, strokeWidth = 2.5.dp)
                else Icon(Icons.Outlined.Description, null, tint = fg, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(name, color = fg, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(if (joining) L("Putting the parts together…") else if (piece != null && !waiting) L("Part %d").format(piece.second) + (if (size.isNotBlank()) " · $size" else "") + " · " + L("Tap to join") else if (waiting) L("Downloading…") + (if (size.isNotBlank()) " · $size" else "")
                    else listOf(ext.uppercase().ifBlank { null }, size.ifBlank { null }).filterNotNull().joinToString(" · "), color = fg.copy(alpha = 0.65f), fontSize = 13.sp)
            }
            Spacer(Modifier.width(6.dp))
            // save to the phone's Download folder
            IconButton({
                if (f == null) { if (waiting) stop() else fetch(false) }
                else { val ok = saveToDownloads(ctx, f, name); Toast.makeText(ctx, if (ok) L("Saved to Download") else L("Couldn't save"), Toast.LENGTH_SHORT).show() }
            }, Modifier.size(36.dp)) { Icon(if (waiting && f == null) Icons.Outlined.Close else Icons.Outlined.Download, if (waiting && f == null) L("Cancel") else null, tint = fg, modifier = Modifier.size(22.dp)) }
        }
    }
}

private fun fileThumb(src: String): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    File(Engine.mediaDir(), src.removePrefix("bm:") + ".thumb.jpg").takeIf { it.exists() }?.let { android.graphics.BitmapFactory.decodeFile(it.absolutePath)?.asImageBitmap() }
}.getOrNull()
/** Documents that were fetched for their preview while Booper runs; once is enough. */
private val docsAsked: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
/** "1.2 MB" and the like: up to 20 MB; a size that is not known is not fetched. */
private fun fewMb(size: String): Boolean {
    val n = Regex("[0-9]+(?:[.,][0-9]+)?").find(size)?.value?.replace(',', '.')?.toFloatOrNull() ?: return false
    return when { size.contains("GB", true) -> false; size.contains("MB", true) -> n <= 20f; else -> true }
}

/** Copies a received file into the phone's Download folder. */
fun saveToDownloads(ctx: Context, f: File, name: String): Boolean = putInDownloads(ctx, f, name) != null

/** Like [saveToDownloads]: the address of the copy, null when it did not work. */
internal fun putInDownloads(ctx: Context, f: File, name: String): Uri? = runCatching {
    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
    if (Build.VERSION.SDK_INT >= 29) {
        val cv = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime)
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = ctx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: return null
        // half a file is worse than none
        try { ctx.contentResolver.openOutputStream(uri)!!.use { out -> f.inputStream().use { it.copyTo(out) } } } catch (e: Exception) { runCatching { ctx.contentResolver.delete(uri, null, null) }; throw e }
        uri
    } else {
        @Suppress("DEPRECATION") val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
        Uri.fromFile(f.copyTo(File(dir, name), overwrite = true))
    }
}.getOrNull()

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

/** Turns "view once" on or off for one thing that is about to be sent. */
@Composable
private fun OnceButton(size: androidx.compose.ui.unit.Dp, on: Boolean, turn: () -> Unit) {
    val ctx = LocalContext.current
    Box(Modifier.size(size).clip(CircleShape).background(if (on) Color.White else Color(0xFF2A2A2A)).clickable {
        turn()
        Toast.makeText(ctx, L(if (!on) "Can be opened only once" else "View once is off"), Toast.LENGTH_SHORT).show()
    }, contentAlignment = Alignment.Center) { Text("1", color = if (on) Color.Black else Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}

/** On a picked picture: it can be opened only once. */
@Composable
private fun OnceMark(m: Modifier) = Box(m.padding(3.dp).size(18.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
    Text("1", color = Color.Black, fontSize = 11.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold)
}

/** View-once photo, video or voice message, sent or received: a tap opens it, as often as wanted. */
@Composable
private fun ViewOnceCard(chatKey: String, msg: Message, bg: Color, fg: Color, shape: Shape, onLong: () -> Unit) {
    val ctx = LocalContext.current
    val mv by Engine.mediaVersion.collectAsState()
    val md = msg.media.firstOrNull()
    val video = md?.type == "video"
    val full = md?.let { if (video) it.src.replace(".thumb.jpg", ".mp4") else it.src }
    val sound = md?.type == "audio"
    // the small preview that comes with it does not count
    val ready = remember(full, mv) { full != null && (Engine.fullFile(full)?.length() ?: 0) > 0 }
    val kind = if (video) L("Video") else if (sound) L("Voice message") else L("Photo")
    val opened = msg.text == "vo:opened"
    val words = msg.text.takeIf { it.startsWith("vo:text:") }?.removePrefix("vo:text:")
    var reading by remember(msg.id) { mutableStateOf<String?>(null) }
    val (label, sub) = when {
        opened -> L("Opened") to null
        words != null -> L("Message") to L("View once · tap to open")
        md == null -> L("View-once message") to L("Open it on your phone")
        !ready && !msg.out -> kind to L("Downloading…")
        else -> kind to L("View once · tap to open")
    }
    LaunchedEffect(md?.src) { if (md != null && !msg.out && !ready) Native.downloadMedia(chatKey, md.src) }
    reading?.let { t -> AlertDialog(onDismissRequest = { reading = null }, confirmButton = { TextButton({ reading = null }) { Text(L("Close")) } },
        title = { Text(L("View-once message")) }, text = { Text(t, Modifier.verticalScroll(rememberScrollState()), fontSize = 17.sp) }, properties = androidx.compose.ui.window.DialogProperties(securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn)) }
    Row(Modifier.padding(vertical = 2.dp).clip(shape).background(bg).bubbleFx(app.booper.data.Prefs.s.collectAsState().value, shape).glassEdge(shape)
        .combinedClickable(onClick = {
            if (words != null) Native.openViewOnce(chatKey, msg) { reading = words }
            else if (opened) Toast.makeText(ctx, L("This one is no longer on the phone"), Toast.LENGTH_SHORT).show()
            else if (md == null) Toast.makeText(ctx, if (Native.linkedAsPhone(chatKey.substringBefore('|'))) L("WhatsApp did not send this one here. Open it on your phone.")
                else L("WhatsApp only sends these to phones. Log out of this account, then link it again with \"Receive view-once messages\" on."), Toast.LENGTH_LONG).show()
            if (md != null && !opened) {
                if (!ready) { Native.downloadMedia(chatKey, md.src); Toast.makeText(ctx, L("Downloading…"), Toast.LENGTH_SHORT).show() }
                else Native.openViewOnce(chatKey, msg) { if (sound) Engine.fullFile(full!!)?.let { Voice.start(msg.id, it) } else if (video) openVideo(ctx, full!!) else Nav.push(Screen.MediaView(full!!)) }
            }
        }, onLongClick = onLong).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        // what I sent myself is no secret to me
        if (msg.out && ready && !sound && md != null) { AsyncImage(remember(md.src, mv) { Engine.fullFile(md.src) }, null, Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop); Spacer(Modifier.width(10.dp)) }
        Box(Modifier.size(30.dp).clip(CircleShape).border(1.6.dp, fg.copy(alpha = if (opened) 0.4f else 1f), CircleShape), contentAlignment = Alignment.Center) {
            if (md != null && !msg.out && !ready && !opened) WaitRing(Modifier.size(18.dp), color = fg, strokeWidth = 2.dp)
            else Text("1", color = fg.copy(alpha = if (opened) 0.4f else 1f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = fg.copy(alpha = if (opened) 0.6f else 1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (!opened) Icon(Icons.Outlined.Visibility, L("View once"), Modifier.padding(start = 6.dp).size(16.dp), tint = fg.copy(alpha = 0.7f))
            }
            if (sub != null) Text(sub, color = fg.copy(alpha = 0.6f), fontSize = 12.sp)
        }
    }
}

/** Recorder bar: live waveform + timer while recording; then play / length / delete before sending. */
@Composable
private fun VoiceComposer(rec: Boolean, wave: List<Float>, start: Long, secs: Long, file: File?, mod: Modifier, part: Pair<Float, Float>, onPart: (Pair<Float, Float>) -> Unit, onPlay: () -> Unit, onCancel: () -> Unit) {
    val now2 by androidx.compose.runtime.rememberUpdatedState(part)
    val move by androidx.compose.runtime.rememberUpdatedState(onPart)
    val canCut = !rec && file != null && secs >= 2
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(rec) { while (rec) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(200) } }
    val el = if (rec) (now - start) / 1000 else (secs * (part.second - part.first)).toLong().coerceAtLeast(1)
    val playing = Voice.playing == "draft"
    Row(mod.padding(start = 6.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF1C1C1E)).padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onCancel, Modifier.size(36.dp)) { Icon(Icons.Outlined.Close, null, tint = Color.White) }
        if (!rec && file != null) IconButton(onPlay, Modifier.size(36.dp)) {
            Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, tint = Color.White)
        } else Box(Modifier.padding(horizontal = 8.dp).size(10.dp).clip(CircleShape).background(Color(0xFFFF4D4D)))
        androidx.compose.foundation.Canvas(Modifier.weight(1f).height(38.dp).padding(horizontal = 8.dp).pointerInput(canCut, secs) {
            if (!canCut) return@pointerInput
            // the handle nearest to the finger moves; a second always stays
            val least = (1f / secs).coerceAtMost(1f); var left = true
            detectHorizontalDragGestures(onDragStart = { o -> val x = o.x / size.width; left = kotlin.math.abs(x - now2.first) <= kotlin.math.abs(x - now2.second) }) { ch, _ ->
                ch.consume()
                val x = (ch.position.x / size.width).coerceIn(0f, 1f); val p = now2
                move(if (left) x.coerceAtMost(p.second - least).coerceAtLeast(0f) to p.second else p.first to x.coerceAtLeast(p.first + least).coerceAtMost(1f))
            }
        }) {
            val bars = (size.width / 5.dp.toPx()).toInt().coerceAtLeast(8)
            val src = if (rec) wave.takeLast(bars) else List(bars) { i -> wave.getOrElse(i * wave.size / bars) { 0.1f } }
            val bw = 2.6.dp.toPx(); val gap = size.width / bars
            src.forEachIndexed { i, a ->
                val h = (kotlin.math.sqrt(a) * size.height).coerceAtLeast(3.dp.toPx())
                drawRoundRect(Color.White.copy(alpha = if (rec) 0.9f else if (i / bars.toFloat() in part.first..part.second) 0.85f else 0.22f), topLeft = androidx.compose.ui.geometry.Offset(i * gap, (size.height - h) / 2),
                    size = androidx.compose.ui.geometry.Size(bw, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw / 2))
            }
            if (canCut) listOf(part.first, part.second).forEach { p ->
                drawRoundRect(Color.White, topLeft = androidx.compose.ui.geometry.Offset(p * size.width - 2.dp.toPx(), 0f), size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
            }
        }
        Text("%d:%02d".format(el / 60, el % 60), color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

internal val textExts = setOf("txt", "log", "md", "csv", "json", "xml", "srt", "vtt", "ini", "conf", "yml", "yaml", "toml", "properties", "eml", "ics", "vcf",
    "kt", "kts", "java", "js", "ts", "css", "py", "go", "sh", "sql", "tex", "bib")

/** Text, saved pages, PDFs, pictures and archives open inside Booper, everything else in the app the phone has for it. */
internal fun openFile(ctx: Context, f: File, name: String) {
    val ext = name.substringAfterLast('.', "").lowercase()
    if (ext in textExts) { Nav.push(Screen.TextFile(f.absolutePath, name)); return }
    if (ownViewer(name)) { Nav.push(Screen.FileView(f.absolutePath, name)); return }
    openOutside(ctx, f, name)
}

/** The app the phone has for this kind of file; [at] is its public copy, when there is one. */
internal fun openOutside(ctx: Context, f: File, name: String, at: Uri? = null) {
    runCatching {
        val uri = at ?: FileProvider.getUriForFile(ctx, "app.booper.files", f)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeOf(name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Toast.makeText(ctx, L("No app can open this file"), Toast.LENGTH_SHORT).show() }
}

/** WhatsApp-style drawn check marks: one for sent, two overlapping for delivered/read. */
/** Black popup at the ticks: when a message was sent, delivered and read. */
/** The message an answer belongs to; a photo, video or sticker shows itself instead of its name. */
@Composable
private fun QuoteBox(text: String, orig: Message?, mv: Int, modifier: Modifier, onQuote: () -> Unit) {
    val md = orig?.takeIf { !it.viewOnce && !it.deleted }?.media?.firstOrNull { it.type == "image" || it.type == "video" || it.type == "sticker" }
    val pic = remember(md?.src, mv) { md?.let { mediaModel(it.src) } }
    Row(modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(10.dp)).clickable { onQuote() }.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f, fill = false)) {
            Text(if (orig?.out == true) L("You") else orig?.sender.orEmpty().ifBlank { L("Reply") }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            val words = if (pic != null) orig?.text.orEmpty() else text
            if (words.isNotBlank()) Text(words, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White.copy(alpha = 0.9f))
        }
        if (pic != null) Box(Modifier.padding(start = 10.dp).size(56.dp).clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            AsyncImage(pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (md?.type == "video") Icon(Icons.Outlined.PlayArrow, null, tint = Color.White)
        }
    }
}

/** A translation or the words of a voice message, under the message it belongs to; a tap takes it away. */
@Composable
private fun SideNote(text: String, onClose: () -> Unit) {
    Text(text, Modifier.padding(top = 3.dp).widthIn(max = 330.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black).border(1.dp, Color(0xFF3A3A3C), RoundedCornerShape(16.dp))
        .clickable(onClick = onClose).padding(horizontal = 13.dp, vertical = 8.dp), fontSize = 14.sp, lineHeight = 19.sp, color = Color.White)
}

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
@OptIn(ExperimentalFoundationApi::class)
internal fun PopRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, danger: Boolean = false, faint: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = if (danger) Color(0xFFF2A7A7) else if (faint) Color(0xFF7A7A7E) else Color.White
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = onLong, onClick = onClick).padding(horizontal = 20.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontSize = 16.sp, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(icon, null, Modifier.size(21.dp), tint = c)
    }
}

/** [alias]: the name they gave themselves, when the address book has another one. */
data class GroupPerson(val id: String, val name: String, val phone: String, val admin: Boolean, val me: Boolean, val alias: String = "")

@Composable
private fun CallDialog(key: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val acc = Store.account(key.substringBefore('|'))
    val phone = if (acc?.network == Network.WHATSAPP && !Store.isCrowd(key)) app.booper.engine.Calls.number(key) else null
    val here = if (acc?.network == Network.WHATSAPP) app.booper.engine.Voip.target(key) else null
    CornerMenu(onDismiss) {
        Column {
            if (acc?.network == Network.WHATSAPP && Store.chat(key)?.group == true) {
                val scope = rememberCoroutineScope()
                val pkg = app.booper.engine.Calls.whatsApp(ctx)
                if (pkg == null) Text(L("Group calls need the WhatsApp app"))
                else CallRow(Icons.Outlined.Call, L("WhatsApp group call")) {
                    scope.launch {
                        val link = withContext(Dispatchers.IO) { runCatching { Native.groupAction(key, "invite") } }
                        onDismiss()
                        link.onSuccess { l -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                            .onFailure { e -> Toast.makeText(ctx.applicationContext, e.message, Toast.LENGTH_LONG).show() }
                    }
                }
            } else if (here != null) {
                CallRow(Icons.Outlined.Call, L("Voice call")) { onDismiss(); app.booper.engine.Calls.start(ctx, key, false) }
                CallRow(Icons.Outlined.Videocam, L("Video call")) { onDismiss(); app.booper.engine.Calls.start(ctx, key, true) }
                if (phone != null && app.booper.engine.Calls.whatsApp(ctx) != null) {
                    CallRow(Icons.Outlined.Chat, L("Voice in WhatsApp")) { onDismiss(); app.booper.engine.Calls.official(ctx, key, false) }
                    CallRow(Icons.Outlined.Chat, L("Video in WhatsApp")) { onDismiss(); app.booper.engine.Calls.official(ctx, key, true) }
                }
                if (phone != null) CallRow(Icons.Outlined.Call, L("Phone call")) {
                    onDismiss(); runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            } else if (phone != null) {
                CallRow(Icons.Outlined.Chat, L("Voice call")) { onDismiss(); app.booper.engine.Calls.start(ctx, key, false) }
                CallRow(Icons.Outlined.Videocam, L("Video call")) { onDismiss(); app.booper.engine.Calls.start(ctx, key, true) }
                CallRow(Icons.Outlined.Call, L("Phone call")) {
                    onDismiss(); runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            } else if (WebCallActivity.can(key)) {
                CallRow(Icons.Outlined.Call, L("Voice call")) { onDismiss(); app.booper.engine.Calls.start(ctx, key, false) }
                CallRow(Icons.Outlined.Videocam, L("Video call")) { onDismiss(); app.booper.engine.Calls.start(ctx, key, true) }
            } else if (acc?.network?.kind == Kind.WEB) {
                CallRow(Icons.Outlined.Call, L("Call")) { onDismiss(); Engine.call(key) }
            } else Text(L("Calls open in the official app"), Modifier.padding(horizontal = 18.dp, vertical = 13.dp), color = Color.White, fontSize = 15.sp)
        }
    }
}

@Composable
private fun CallRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(21.dp), tint = Color.White); Spacer(Modifier.width(14.dp))
        Text(text, fontSize = 16.sp, color = Color.White, maxLines = 1, softWrap = false)
    }

/** A small menu that grows out of the top right corner, below the bar of the chat. */
@Composable
private fun CornerMenu(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { open = true }
    val p by animateFloatAsState(if (open) 1f else 0f, spring(dampingRatio = 0.78f, stiffness = 520f), label = "corner")
    val edge = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.roundToPx() to 60.dp.roundToPx() }
    val bar = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(androidx.compose.ui.platform.LocalDensity.current)
    val place = remember(edge, bar) { object : androidx.compose.ui.window.PopupPositionProvider {
        override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize, layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize) =
            androidx.compose.ui.unit.IntOffset(windowSize.width - popupContentSize.width - edge.first, bar + edge.second)
    } }
    androidx.compose.ui.window.Popup(place, onDismissRequest = onDismiss, properties = androidx.compose.ui.window.PopupProperties(focusable = true)) {
        Box(Modifier.graphicsLayer { transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0f); scaleX = 0.55f + 0.45f * p; scaleY = 0.55f + 0.45f * p; alpha = p.coerceIn(0f, 1f) }
            .width(androidx.compose.foundation.layout.IntrinsicSize.Max).clip(RoundedCornerShape(22.dp)).background(Color(0xFF161618)).border(1.dp, Color(0xFF2C2C2E), RoundedCornerShape(22.dp)).padding(vertical = 6.dp)) { content() }
    }
}

private fun pinShortcut(ctx: android.content.Context, key: String) {
    val name = Store.chat(key)?.name()?.ifBlank { null } ?: "Booper"
    val sc = androidx.core.content.pm.ShortcutInfoCompat.Builder(ctx, "home_" + key.hashCode()).setShortLabel(name.take(25))
        .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(ctx, app.booper.R.mipmap.ic_default))
        .setIntent(android.content.Intent(ctx, MainActivity::class.java).setAction(android.content.Intent.ACTION_VIEW).putExtra("chat", key)).build()
    if (!runCatching { androidx.core.content.pm.ShortcutManagerCompat.requestPinShortcut(ctx, sc, null) }.getOrDefault(false))
        Toast.makeText(ctx, L("This launcher does not take shortcuts"), Toast.LENGTH_LONG).show()
}

/** What two taps on a message do, when something was chosen. */
@Composable
private fun doubleTap(msg: Message, chatKey: String, reply: () -> Unit): (() -> Unit)? {
    val clip = LocalClipboardManager.current
    return when (app.booper.data.Extra.text("doubleTap")) {
        "react" -> ({ app.booper.data.Prefs.v.emojis().firstOrNull()?.let { Engine.react(chatKey, msg.id, it) }; Unit })
        "reply" -> reply
        "copy" -> ({ clip.setText(androidx.compose.ui.text.AnnotatedString(msg.text)) })
        else -> null
    }
}

/** See-through bubbles are told apart by a line in the accent colour. */
@Composable
internal fun Modifier.glassEdge(shape: androidx.compose.ui.graphics.Shape): Modifier =
    if (app.booper.data.Extra.flag("glass")) border(1.dp, Color((app.booper.data.Prefs.s.collectAsState().value.accent or 0xFF000000).toInt()).copy(alpha = 0.75f), shape) else this

/** The reactions under a message. In a group the first name stands beside them; a tap lists who reacted with what. */
@Composable
private fun Reacted(msg: Message, crowd: Boolean) {
    var open by remember(msg.id) { mutableStateOf(false) }
    fun name(r: app.booper.data.Reactor) = if (r.mine) L("You") else r.who
    val known = msg.reactors.filter { name(it).isNotBlank() }
    Box {
        Row(Modifier.padding(end = 6.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(enabled = known.isNotEmpty()) { open = true }.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(msg.reactions, fontSize = 15.sp, maxLines = 1)
            val more = msg.reactors.size - 1
            if (crowd && known.isNotEmpty()) Text(name(known.last()).substringBefore(' ').take(14) + if (more > 0) " +$more" else "", Modifier.padding(start = 5.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            else if (more > 0) Text("${more + 1}", Modifier.padding(start = 5.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
        }
        DropdownMenu(open, { open = false }, containerColor = Color.Black, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)), shadowElevation = 0.dp, tonalElevation = 0.dp) {
            known.forEach { r -> Row(Modifier.widthIn(min = 160.dp, max = 280.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(r.emoji, fontSize = 20.sp); Spacer(Modifier.width(12.dp)); Text(name(r), color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
            val rest = msg.reactors.size - known.size
            if (rest > 0) Text("+$rest", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = Color(0xFF9A9A9E), fontSize = 14.sp)
        }
    }
}
