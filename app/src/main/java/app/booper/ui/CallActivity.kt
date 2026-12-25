package app.booper.ui

import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.DataSaverOn
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import app.booper.service.ActionReceiver
import app.booper.R
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import androidx.activity.compose.BackHandler
import android.util.Rational
import android.content.res.Configuration
import android.app.RemoteAction
import android.app.PictureInPictureParams
import android.app.PendingIntent
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import app.booper.data.Prefs
import app.booper.engine.CallCam
import app.booper.engine.CallEye
import app.booper.engine.Voip
import app.booper.go.mobile.Mobile
import kotlinx.coroutines.delay

/** The screen of a call that runs in Booper; also comes up over the lock screen when it rings. */
class CallActivity : FragmentActivity() {
    private var after: (() -> Unit)? = null
    private var small by mutableStateOf(false)
    private var cam: CallCam? = null
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val go = after; after = null
        if (r.isNotEmpty() && r.values.all { it }) go?.invoke()
        else { Toast.makeText(this, L("Calls need the microphone, video calls also the camera"), Toast.LENGTH_LONG).show(); if (Voip.now.value.let { it == null || it.step == Voip.Step.ENDED }) finish() }
    }
    /** Runs [go] once the microphone, and with [video] the camera, may be used. */
    private fun allowed(video: Boolean, go: () -> Unit) {
        val need = (listOf(Manifest.permission.RECORD_AUDIO) + if (video) listOf(Manifest.permission.CAMERA) else emptyList()).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) go() else { after = go; ask.launch(need.toTypedArray()) }
    }
    private fun answer() { val l = Voip.now.value ?: return; if (l.step == Voip.Step.RINGING) allowed(l.video) { Voip.answer() } }

    private val busy get() = Voip.now.value.let { it != null && it.step != Voip.Step.ENDED && it.step != Voip.Step.RINGING }
    private val canShrink by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
    private fun params(): PictureInPictureParams {
        val l = Voip.now.value
        fun act(icon: Int, text: String, what: String, n: Int) = RemoteAction(android.graphics.drawable.Icon.createWithResource(this, icon), text, text,
            PendingIntent.getBroadcast(this, n, Intent(this, ActionReceiver::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        return PictureInPictureParams.Builder().setAspectRatio(Rational(3, 4)).setActions(listOf(
            act(if (l?.muted == true) R.drawable.ic_mic_off else R.drawable.ic_mic, L("Mute"), ActionReceiver.CALL_MUTE, 44),
            act(R.drawable.ic_call_end, L("Hang up"), ActionReceiver.HANGUP, 43)))
            .apply { if (Build.VERSION.SDK_INT >= 31) { setAutoEnterEnabled(busy); setSeamlessResizeEnabled(false) } }.build()
    }
    /** Into the small window; where there is none the call goes on in the background. */
    private fun shrink() { if (!canShrink || !runCatching { enterPictureInPictureMode(params()) }.getOrDefault(false)) moveTaskToBack(true) }
    override fun onUserLeaveHint() { super.onUserLeaveHint(); if (Build.VERSION.SDK_INT < 31 && busy && canShrink && after == null) runCatching { enterPictureInPictureMode(params()) } }
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) { super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig); small = isInPictureInPictureMode }

    private fun take(i: Intent) {
        // opened from the recent apps: that must not call anyone again
        if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) { i.removeExtra("chat"); i.removeExtra("answer") }
        val key = i.getStringExtra("chat"); val yes = i.getBooleanExtra("answer", false)
        i.removeExtra("chat"); i.removeExtra("answer")
        if (key != null) { val video = i.getBooleanExtra("video", false); allowed(video) { Voip.start(key, video) } } else if (yes) answer()
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); take(intent) }
    override fun onStart() { super.onStart(); Voip.screen(true); cam?.rest(false) }
    override fun onStop() { super.onStop(); Voip.screen(false); cam?.rest(true) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val starts = intent.hasExtra("chat") && savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
        if (!starts) intent.removeExtra("chat")
        // the last call is over and nothing new begins
        if (!starts && Voip.now.value.let { it == null || it.step == Voip.Step.ENDED }) { finishAndRemoveTask(); return }
        if (starts && Voip.now.value?.step == Voip.Step.ENDED) Voip.now.value = null
        take(intent)
        // also while the screen is not visible: the ended call leaves the recent apps, and the small window has the right buttons
        lifecycleScope.launch { Voip.now.collectLatest { l ->
            if (l == null) return@collectLatest
            if (canShrink) runCatching { setPictureInPictureParams(params()) }
            if (l.step == Voip.Step.ENDED) { delay(1400); finishAndRemoveTask() }
        } }
        setContent {
            val s by Prefs.s.collectAsState()
            val l by Voip.now.collectAsState()
            BooperTheme(s) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    l?.let { c ->
                        val runs = c.step != Voip.Step.ENDED && c.step != Voip.Step.RINGING
                        BackHandler(runs && !small) { shrink() }
                        CallView(c, small, onAnswer = { answer() }, onCamera = { if (c.camera) Voip.camera(false) else allowed(true) { Voip.camera(true) } }, onShrink = { shrink() }, onCam = { cam = it })
                    }
                }
            }
        }
    }
    companion object {
        fun call(c: Context, key: String, video: Boolean) = c.startActivity(Intent(c, CallActivity::class.java).putExtra("chat", key).putExtra("video", video).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
private fun Round(icon: ImageVector, text: String, on: Boolean = false, color: Color? = null, onClick: () -> Unit) =
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(62.dp).clip(CircleShape).background(color ?: if (on) Color.White else Color(0xCC2A2A2C)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(icon, text, Modifier.size(28.dp), tint = if (color == null && on) Color.Black else Color.White)
        }
        Text(text, Modifier.padding(top = 6.dp), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1)
    }

@Composable
private fun Small(icon: ImageVector, text: String, on: Boolean = false, onClick: () -> Unit) =
    Box(Modifier.size(42.dp).clip(CircleShape).background(if (on) Color.White else Color(0x99101012)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, text, Modifier.size(22.dp), tint = if (on) Color.Black else Color.White)
    }

@Composable
private fun CallView(l: Voip.Live, small: Boolean, onAnswer: () -> Unit, onCamera: () -> Unit, onShrink: () -> Unit, onCam: (CallCam?) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var front by remember { mutableStateOf(true) }
    var cam by remember { mutableStateOf<CallCam?>(null) }
    val live = l.step == Voip.Step.ACTIVE
    val busy = l.step == Voip.Step.CALLING || l.step == Voip.Step.CONNECTING || live
    val may = ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val saver by Voip.saver.collectAsState()
    val opened by Voip.opened.collectAsState()
    val held = live && l.seen && saver == 2 && !opened // their picture waits for a tap
    val sees = live && l.seen && !held
    var tools by remember { mutableStateOf(true) }
    var touched by remember { mutableStateOf(0) }
    var sheet by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    var whole by remember { mutableStateOf(false) }
    // over a picture the buttons go away by themselves
    LaunchedEffect(sees, tools, touched, sheet) { if (sees && tools && !sheet) { delay(4500); tools = false } }
    val shown = !small && (tools || !sees)
    // against the ear the screen goes dark
    DisposableEffect(busy && !l.speaker && !l.camera && !small) {
        val near = if (busy && !l.speaker && !l.camera && !small) runCatching { ctx.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "booper:ear").apply { acquire(4 * 3600_000L) } }.getOrNull() else null
        onDispose { runCatching { if (near?.isHeld == true) near.release() } }
    }
    // the camera rests while this screen cannot be seen, see onStop
    DisposableEffect(l.camera && busy && may) {
        val c = if (l.camera && busy && may) CallCam(ctx.applicationContext, front, Voip.plan.value) { f, ms ->
            Voip.now.value?.let { n -> if (n.step == Voip.Step.ACTIVE && n.camera) runCatching { Mobile.callShow(n.acc, n.id, f, ms.toLong()) } }
        }.also { it.start(); Voip.onWhole = { it.whole() } } else null
        cam = c; onCam(c)
        onDispose { if (c != null) { Voip.onWhole = null; c.stop() }; cam = null; onCam(null) }
    }
    val plan by Voip.plan.collectAsState()
    LaunchedEffect(cam, plan) { cam?.plan(plan) }
    // what was coded before the call began is of no use to the other side
    LaunchedEffect(live, cam) { if (live) cam?.whole() }

    Box(Modifier.fillMaxSize().pointerInput(sees) { detectTapGestures(onDoubleTap = { if (sees) whole = !whole }) { touched++; if (sees) tools = !tools } }) {
        if (live) key(l.id) { Eye(l, sees, whole, Modifier.fillMaxSize().clipToBounds()) }
        if (shown && sees) {
            Box(Modifier.fillMaxWidth().height(150.dp).background(Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent))))
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(200.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000)))))
        }
        if (small) {
            if (!sees) Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(l.avatar, l.name, 64.dp, badge = false); Spacer(Modifier.height(8.dp))
                Text(l.name, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Clock(l, 12)
            }
        } else if (shown) Column(Modifier.fillMaxWidth().systemBarsPadding().padding(top = if (sees) 12.dp else 70.dp, start = if (sees) 60.dp else 24.dp, end = if (sees) 60.dp else 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!sees) { Avatar(l.avatar, l.name, 132.dp, badge = false); Spacer(Modifier.height(22.dp)) }
            Text(l.name, color = Color.White, fontSize = if (sees) 18.sp else 28.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = if (sees) 1 else 2, overflow = TextOverflow.Ellipsis)
            Clock(l, 16)
            if (live && l.quiet) Text(L("Their microphone is off"), Modifier.padding(top = 4.dp), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            if (held) Row(Modifier.padding(top = 26.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).clickable { Voip.open(true); tools = true; touched++ }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Videocam, null, Modifier.size(20.dp), tint = Color.White); Spacer(Modifier.width(10.dp)); Text(L("Tap to load the video"), color = Color.White, fontSize = 14.sp)
            }
        }
        // oneself
        cam?.let { c -> if (l.camera && !small) key(c) {
            AndroidView({ x -> TextureView(x).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var s: Surface? = null
                    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) { s = Surface(t); c.preview(s) }
                    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) {}
                    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { c.preview(null); return true }
                    override fun onSurfaceTextureUpdated(t: SurfaceTexture) {}
                }
            } }, Modifier.align(Alignment.BottomEnd).systemBarsPadding().padding(end = 16.dp, bottom = if (shown) 150.dp else 20.dp).size(108.dp, 144.dp).clip(RoundedCornerShape(14.dp)))
        } }
        if (!small && info) NetInfo(Modifier.align(Alignment.CenterStart).padding(start = 12.dp), plan.takeIf { l.camera })
        if (shown && busy) {
            // red while the call is recorded; the choice holds for the next calls
            val rec by app.booper.engine.CallRec.on.collectAsState()
            val want = app.booper.engine.CallRec.wanted
            Row(Modifier.align(Alignment.TopStart).systemBarsPadding().padding(top = 8.dp, start = 12.dp).height(42.dp).clip(CircleShape).background(Color(0x99101012)).clickable { touched++; app.booper.engine.CallRec.toggle(l.name) }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(if (rec || want) Color(0xFFE5393A) else Color(0xFF8A8A8E)))
                if (rec) Text("REC", Modifier.padding(start = 7.dp), color = Color.White, fontSize = 13.sp)
            }
        }
        if (shown && busy) Row(Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(top = 8.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Small(Icons.Outlined.DataSaverOn, L("Data saver"), saver > 0) { sheet = true }
            Small(Icons.Outlined.PictureInPictureAlt, L("Small window"), onClick = onShrink)
        }
        if (shown) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().systemBarsPadding().padding(bottom = 34.dp, start = 12.dp, end = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            when {
                l.step == Voip.Step.RINGING -> {
                    Round(Icons.Outlined.CallEnd, L("Decline"), color = Color(0xFFE5393A)) { Voip.decline() }
                    Round(if (l.video) Icons.Outlined.Videocam else Icons.Outlined.Call, L("Answer"), color = Color(0xFF25A556), onClick = onAnswer)
                }
                busy -> {
                    Round(Icons.AutoMirrored.Outlined.VolumeUp, L("Speaker"), l.speaker) { touched++; Voip.speaker() }
                    if (live || l.video) Round(if (l.camera) Icons.Outlined.Videocam else Icons.Outlined.VideocamOff, L("Camera"), l.camera) { touched++; onCamera() }
                    if (l.camera) Round(Icons.Outlined.Cameraswitch, L("Turn")) { touched++; front = !front; cam?.flip() }
                    Round(if (l.muted) Icons.Outlined.MicOff else Icons.Outlined.Mic, L("Mute"), l.muted) { touched++; Voip.mute() }
                    Round(Icons.Outlined.CallEnd, L("Hang up"), color = Color(0xFFE5393A)) { Voip.hangup() }
                }
            }
        }
    }
    if (sheet && !small && busy) CallSheet(opened, info, { info = it }) { sheet = false }
}

@Composable
private fun Clock(l: Voip.Live, size: Int) {
    val live = l.step == Voip.Step.ACTIVE
    var secs by remember { mutableStateOf(0L) }
    LaunchedEffect(live, l.since) { while (live) { secs = (System.currentTimeMillis() - l.since) / 1000; delay(500) } }
    Text(if (live) (if (secs >= 3600) "%d:".format(secs / 3600) else "") + "%02d:%02d".format(secs / 60 % 60, secs % 60) else Voip.words(l), Modifier.padding(top = 6.dp), color = Color.White.copy(alpha = 0.75f), fontSize = size.sp)
}

/** Saving data, how sharp the own picture is, and the technical panel. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CallSheet(opened: Boolean, info: Boolean, onInfo: (Boolean) -> Unit, close: () -> Unit) {
    val saver by Voip.saver.collectAsState()
    val quality by Voip.quality.collectAsState()
    @Composable fun pick(title: String, sub: String, names: List<String>, now: Int, on: (Int) -> Unit) {
        Text(title, Modifier.padding(top = 14.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(sub, Modifier.padding(top = 2.dp, bottom = 10.dp), fontSize = 12.5.sp, color = Color(0xFF9A9A9E))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { names.forEachIndexed { i, n -> Pill(n, now == i) { on(i) } } }
    }
    ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            pick(L("Data saver"), when (saver) { 1 -> L("Your picture is sent small and with fewer frames"); 2 -> L("Their video loads only when you tap it, yours is sent very small"); else -> L("Nothing is held back") },
                listOf(L("Off"), L("Mini"), L("Maximum")), saver) { Voip.saver(it) }
            if (saver == 2 && opened) Pill(L("Stop loading the video"), false) { Voip.open(false); close() }
            pick(L("Picture quality"), if (saver > 0) L("Used again when the data saver is off") else if (quality == 0) L("Follows your connection during the call") else L("How sharp the others see you"),
                listOf(L("Automatic"), L("Low"), L("Medium"), L("High")), quality) { Voip.quality(it) }
            Row(Modifier.fillMaxWidth().padding(top = 18.dp).clickable { onInfo(!info) }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(L("Technical info"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text(L("Data used, loss and delay on the call screen"), fontSize = 12.5.sp, color = Color(0xFF9A9A9E)) }
                BSwitch(info) { onInfo(it) }
            }
        }
    }
}

@Composable
private fun NetInfo(mod: Modifier, plan: Voip.Plan?) {
    val n by Voip.net.collectAsState()
    fun pc(v: Int) = if (v < 0) "–" else "$v%"
    Column(mod.clip(RoundedCornerShape(12.dp)).background(Color(0xB3000000)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val x = n
        val rows = if (x == null) listOf(L("Measuring…") to "") else listOfNotNull(
            L("Received") to "${bytes(x.down)} · ${x.downNow} kbit/s", L("Sent") to "${bytes(x.up)} · ${x.upNow} kbit/s",
            L("Delay") to if (x.rtt > 0) "${x.rtt} ms" else "–", L("Voice loss") to pc(x.voiceLoss), L("Video loss, in") to pc(x.lossIn), L("Video loss, out") to pc(x.lossOut),
            L("Their picture") to "${x.frames} fps", plan?.let { L("Your picture") to "${it.w}×${it.h} · ${it.bits / 1000} kbit/s · ${it.fps} fps" })
        rows.forEach { (a, b) -> Row { Text(a, Modifier.width(112.dp), color = Color.White.copy(alpha = 0.65f), fontSize = 11.5.sp); Text(b, color = Color.White, fontSize = 11.5.sp) } }
    }
}

/** The camera of the other side: fills the screen, with [whole] nothing of it is cut off. */
@Composable
private fun Eye(l: Voip.Live, show: Boolean, whole: Boolean, mod: Modifier) {
    var dim by remember { mutableStateOf(480 to 640) }
    // the surface outlives the view: a new decoder would have to wait for the next whole picture
    val tex = remember { SurfaceTexture(false) }
    val eye = remember { val s = Surface(tex); CallEye(l.acc, l.id, s) { w, h -> dim = w to h } to s }
    DisposableEffect(Unit) { val th = eye.first.start(); onDispose { eye.first.stop(); Thread { runCatching { th.join(1500) }; runCatching { eye.second.release() }; runCatching { tex.release() } }.start() } }
    LaunchedEffect(show) { eye.first.shown = show }
    if (show) BoxWithConstraints(mod, contentAlignment = Alignment.Center) {
        val side = l.turn % 2 == 1
        val asp = (if (side) dim.second.toFloat() / dim.first else dim.first.toFloat() / dim.second).coerceIn(0.2f, 5f)
        val w = if ((maxWidth / asp <= maxHeight) == whole) maxWidth else maxHeight * asp
        val h = w / asp
        AndroidView({ x -> TextureView(x).apply {
            setSurfaceTexture(tex)
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean = false
                override fun onSurfaceTextureUpdated(t: SurfaceTexture) {}
            }
        } }, Modifier.rotate(l.turn * -90f).requiredSize(if (side) h else w, if (side) w else h))
    }
}
