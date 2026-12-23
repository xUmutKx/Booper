package app.booper.ui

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
    private var seen by mutableStateOf(false)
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

    private fun take(i: Intent) {
        val key = i.getStringExtra("chat"); val yes = i.getBooleanExtra("answer", false)
        i.removeExtra("chat"); i.removeExtra("answer")
        if (key != null) { val video = i.getBooleanExtra("video", false); allowed(video) { Voip.start(key, video) } } else if (yes) answer()
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); take(intent) }
    override fun onStart() { super.onStart(); seen = true }
    override fun onStop() { super.onStop(); seen = false }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val starts = intent.hasExtra("chat")
        // the last call is over and nothing new begins
        if (!starts && Voip.now.value.let { it == null || it.step == Voip.Step.ENDED }) { finish(); return }
        if (starts && Voip.now.value?.step == Voip.Step.ENDED) Voip.now.value = null
        take(intent)
        setContent {
            val s by Prefs.s.collectAsState()
            val l by Voip.now.collectAsState()
            BooperTheme(s) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    l?.let { c ->
                        CallView(c, seen, onAnswer = { answer() }, onCamera = { if (c.camera) Voip.camera(false) else allowed(true) { Voip.camera(true) } })
                        if (c.step == Voip.Step.ENDED) LaunchedEffect(Unit) { delay(1400); if (Voip.now.value?.step == Voip.Step.ENDED) finish() }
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
private fun CallView(l: Voip.Live, seen: Boolean, onAnswer: () -> Unit, onCamera: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var front by remember { mutableStateOf(true) }
    var cam by remember { mutableStateOf<CallCam?>(null) }
    val live = l.step == Voip.Step.ACTIVE
    val busy = l.step == Voip.Step.CALLING || l.step == Voip.Step.CONNECTING || live
    val may = ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val sees = live && l.seen
    // against the ear the screen goes dark
    DisposableEffect(busy && !l.speaker && !l.camera) {
        val near = if (busy && !l.speaker && !l.camera) runCatching { ctx.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "booper:ear").apply { acquire(4 * 3600_000L) } }.getOrNull() else null
        onDispose { runCatching { if (near?.isHeld == true) near.release() } }
    }
    // the camera runs only while this screen can be seen
    DisposableEffect(l.camera && busy && seen && may) {
        val c = if (l.camera && busy && seen && may) CallCam(ctx.applicationContext, front) { f, ms ->
            Voip.now.value?.let { n -> if (n.step == Voip.Step.ACTIVE && n.camera) runCatching { Mobile.callShow(n.acc, n.id, f, ms.toLong()) } }
        }.also { it.start(); Voip.onWhole = { it.whole() } } else null
        cam = c
        onDispose { if (c != null) { Voip.onWhole = null; c.stop() }; cam = null }
    }
    // what was coded before the call began is of no use to the other side
    LaunchedEffect(live, cam) { if (live) cam?.whole() }

    Box(Modifier.fillMaxSize()) {
        if (live) key(l.id) { Eye(l, seen, Modifier.fillMaxSize()) }
        Column(Modifier.fillMaxWidth().systemBarsPadding().padding(top = if (sees) 12.dp else 70.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!sees) { Avatar(l.avatar, l.name, 132.dp, badge = false); Spacer(Modifier.height(22.dp)) }
            Text(l.name, color = Color.White, fontSize = if (sees) 18.sp else 28.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2)
            var secs by remember { mutableStateOf(0L) }
            LaunchedEffect(live) { while (live) { secs = (System.currentTimeMillis() - l.since) / 1000; delay(500) } }
            Text(if (live) (if (secs >= 3600) "%d:".format(secs / 3600) else "") + "%02d:%02d".format(secs / 60 % 60, secs % 60) else Voip.words(l), Modifier.padding(top = 6.dp), color = Color.White.copy(alpha = 0.75f), fontSize = 16.sp)
            if (live && l.quiet) Text(L("Their microphone is off"), Modifier.padding(top = 4.dp), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
        }
        // oneself
        cam?.let { c -> if (l.camera) key(c) {
            AndroidView({ x -> TextureView(x).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var s: Surface? = null
                    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) { s = Surface(t); c.preview(s) }
                    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) {}
                    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { c.preview(null); return true }
                    override fun onSurfaceTextureUpdated(t: SurfaceTexture) {}
                }
            } }, Modifier.align(Alignment.BottomEnd).systemBarsPadding().padding(end = 16.dp, bottom = 150.dp).size(108.dp, 144.dp).clip(RoundedCornerShape(14.dp)))
        } }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().systemBarsPadding().padding(bottom = 34.dp, start = 12.dp, end = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            when {
                l.step == Voip.Step.RINGING -> {
                    Round(Icons.Outlined.CallEnd, L("Decline"), color = Color(0xFFE5393A)) { Voip.decline() }
                    Round(if (l.video) Icons.Outlined.Videocam else Icons.Outlined.Call, L("Answer"), color = Color(0xFF25A556), onClick = onAnswer)
                }
                busy -> {
                    Round(Icons.AutoMirrored.Outlined.VolumeUp, L("Speaker"), l.speaker) { Voip.speaker() }
                    if (live || l.video) Round(if (l.camera) Icons.Outlined.Videocam else Icons.Outlined.VideocamOff, L("Camera"), l.camera, onClick = onCamera)
                    if (l.camera) Round(Icons.Outlined.Cameraswitch, L("Turn")) { front = !front; cam?.flip() }
                    Round(if (l.muted) Icons.Outlined.MicOff else Icons.Outlined.Mic, L("Mute"), l.muted) { Voip.mute() }
                    Round(Icons.Outlined.CallEnd, L("Hang up"), color = Color(0xFFE5393A)) { Voip.hangup() }
                }
            }
        }
    }
}

/** The camera of the other side, as large as it fits. */
@Composable
private fun Eye(l: Voip.Live, seen: Boolean, mod: Modifier) {
    var dim by remember { mutableStateOf(480 to 640) }
    // the surface outlives the view: a new decoder would have to wait for the next whole picture
    val tex = remember { SurfaceTexture(false) }
    val eye = remember { val s = Surface(tex); CallEye(l.acc, l.id, s) { w, h -> dim = w to h } to s }
    DisposableEffect(Unit) { val th = eye.first.start(); onDispose { eye.first.stop(); Thread { runCatching { th.join(1500) }; runCatching { eye.second.release() }; runCatching { tex.release() } }.start() } }
    val show = l.seen
    LaunchedEffect(seen, show) { eye.first.shown = seen && show }
    if (show) BoxWithConstraints(mod, contentAlignment = Alignment.Center) {
        val side = l.turn % 2 == 1
        val asp = (if (side) dim.second.toFloat() / dim.first else dim.first.toFloat() / dim.second).coerceIn(0.2f, 5f)
        val w = if (maxWidth / asp <= maxHeight) maxWidth else maxHeight * asp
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
