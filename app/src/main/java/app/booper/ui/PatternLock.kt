package app.booper.ui

import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.booper.engine.Engine
import app.booper.engine.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Booper's own pattern, in place of Android's lock: that one sometimes does not come up at all and keeps the app shut.
 * Only a salted hash of the pattern is kept. Android's lock stays one tap away under the pattern, so a forgotten pattern shuts nobody out.
 */
object PatternLock {
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    /** Chosen and set: every unlock asks for the pattern. */
    var on by mutableStateOf(false)
        private set
    private var read = false
    fun load() { if (!read) { read = true; on = sp().getBoolean("patternOn", false) && !sp().getString("patternHash", "").isNullOrEmpty() } }
    private fun words(dots: List<Int>) = "booper-pattern:" + dots.joinToString("-")
    /** Slow on purpose: off the main thread. */
    fun set(dots: List<Int>) {
        val salt = Vault.random(16)
        sp().edit().putString("patternHash", Base64.encodeToString(Vault.key(words(dots), salt), Base64.NO_WRAP)).putString("patternSalt", Base64.encodeToString(salt, Base64.NO_WRAP)).putBoolean("patternOn", true).apply()
        read = true; on = true
    }
    fun off() { sp().edit().putBoolean("patternOn", false).remove("patternHash").remove("patternSalt").apply(); read = true; on = false }
    fun check(dots: List<Int>): Boolean = runCatching {
        val want = Base64.decode(sp().getString("patternHash", ""), Base64.NO_WRAP); val salt = Base64.decode(sp().getString("patternSalt", ""), Base64.NO_WRAP)
        want.isNotEmpty() && java.security.MessageDigest.isEqual(Vault.key(words(dots), salt), want)
    }.getOrDefault(false)

    /** What waits for the pattern: the title above it and what follows it. */
    var ask by mutableStateOf<Pair<String, () -> Unit>?>(null)
}

/** Three by three dots; a finger draws through them. What was drawn comes out when the finger lifts. */
@Composable
internal fun PatternPad(wrong: Boolean, modifier: Modifier = Modifier, done: (List<Int>) -> Unit) {
    val dots = remember { mutableStateListOf<Int>() }
    var finger by remember { mutableStateOf<Offset?>(null) }
    val ink = if (wrong) Color(0xFFFF5C6E) else Color.White
    Canvas(modifier.size(280.dp).pointerInput(Unit) {
        val cell = size.width / 3f
        fun at(o: Offset): Int? {
            val c = (o.x / cell).toInt(); val r = (o.y / cell).toInt()
            if (c !in 0..2 || r !in 0..2) return null
            val mid = Offset(cell * (c + 0.5f), cell * (r + 0.5f))
            return if ((o - mid).getDistance() < cell * 0.34f) r * 3 + c else null
        }
        fun add(i: Int) {
            if (i in dots) return
            // a dot passed over on the way between two others is taken along, as Android does
            dots.lastOrNull()?.let { l -> val mr = (l / 3 + i / 3); val mc = (l % 3 + i % 3); if (mr % 2 == 0 && mc % 2 == 0) { val m = mr / 2 * 3 + mc / 2; if (m != l && m != i && m !in dots) dots.add(m) } }
            dots.add(i)
        }
        detectDragGestures(
            onDragStart = { o -> dots.clear(); finger = o; at(o)?.let(::add) },
            onDragEnd = { finger = null; val l = dots.toList(); if (l.isNotEmpty()) done(l) },
            onDragCancel = { finger = null; dots.clear() },
        ) { c, _ -> c.consume(); finger = c.position; at(c.position)?.let(::add) }
    }) {
        val cell = size.width / 3f
        fun mid(i: Int) = Offset(cell * (i % 3 + 0.5f), cell * (i / 3 + 0.5f))
        val line = 5.dp.toPx()
        for (k in 1 until dots.size) drawLine(ink.copy(alpha = 0.7f), mid(dots[k - 1]), mid(dots[k]), line, StrokeCap.Round)
        val f = finger; if (f != null && dots.isNotEmpty()) drawLine(ink.copy(alpha = 0.45f), mid(dots.last()), f, line, StrokeCap.Round)
        for (i in 0 until 9) {
            val on = i in dots
            drawCircle(if (on) ink else Color.White.copy(alpha = 0.55f), if (on) 11.dp.toPx() else 7.dp.toPx(), mid(i))
            if (on) drawCircle(ink.copy(alpha = 0.18f), 30.dp.toPx(), mid(i))
        }
    }
    // a drawing that was turned down is cleared a moment later
    LaunchedEffect(wrong) { if (wrong) { delay(700); dots.clear() } }
}

/** Over everything while something waits for the pattern: Booper's sign, the title, and the dots in the middle of the screen. */
@Composable
internal fun PatternGate() {
    PatternLock.load()
    val (title, ok) = PatternLock.ask ?: return
    val scope = rememberCoroutineScope()
    var wrong by remember(title) { mutableStateOf(false) }
    var busy by remember(title) { mutableStateOf(false) }
    var fails by remember(title) { mutableIntStateOf(0) }
    BackHandler { PatternLock.ask = null }
    fun pass() { PatternLock.ask = null; ok() }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectDragGestures { c, _ -> c.consume() } }.clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(painterResource(app.booper.R.drawable.fg_default), null, Modifier.size(64.dp), tint = Color.White)
            Spacer(Modifier.height(10.dp))
            Text(title, color = Color.White, fontSize = 20.sp)
            Spacer(Modifier.height(6.dp))
            Text(when { busy -> L("Checking…"); wrong -> L("Wrong pattern, try again"); else -> L("Draw your pattern") }, color = if (wrong) Color(0xFFFF5C6E) else Color(0xFF9A9A9E), fontSize = 14.sp)
            Spacer(Modifier.height(24.dp))
            PatternPad(wrong) { l ->
                if (busy) return@PatternPad
                if (l.size < 4) { wrong = true; scope.launch { delay(700); wrong = false }; return@PatternPad }
                busy = true
                scope.launch {
                    val right = withContext(Dispatchers.Default) { PatternLock.check(l) }
                    busy = false
                    if (right) pass() else { fails++; wrong = true; delay(700); wrong = false }
                }
            }
            Spacer(Modifier.height(24.dp))
            // Android's own lock is always there as well: a forgotten pattern does not shut the app
            Text(L("Use Android's lock instead"), Modifier.clip(RoundedCornerShape(12.dp)).clickable { Nav.systemAuth(title) { pass() } }.padding(12.dp),
                color = if (fails >= 3) Color.White else Color(0xFF9A9A9E), fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}

/** A new pattern: drawn twice, and only kept when both match. Nothing changes before that. */
@Composable
internal fun PatternSetup(close: () -> Unit, saved: () -> Unit) {
    var first by remember { mutableStateOf<List<Int>?>(null) }
    var wrong by remember { mutableStateOf(false) }
    var say by remember { mutableStateOf(L("Draw a pattern through at least 4 dots")) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(L("Booper pattern"), color = Color.White, fontSize = 22.sp)
                Spacer(Modifier.height(8.dp))
                Text(say, Modifier.padding(horizontal = 32.dp), color = if (wrong) Color(0xFFFF5C6E) else Color(0xFF9A9A9E), fontSize = 14.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(24.dp))
                PatternPad(wrong) { l ->
                    if (busy) return@PatternPad
                    val f = first
                    when {
                        l.size < 4 -> { say = L("At least 4 dots"); wrong = true; scope.launch { delay(700); wrong = false } }
                        f == null -> { first = l; wrong = false; say = L("Draw the same pattern again") }
                        f != l -> { first = null; say = L("The two did not match. Draw a new pattern"); wrong = true; scope.launch { delay(700); wrong = false } }
                        else -> { busy = true; say = L("Saving…"); scope.launch { withContext(Dispatchers.Default) { PatternLock.set(l) }; busy = false; saved() } }
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(L("Cancel"), Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = close).padding(12.dp), color = Color(0xFF9A9A9E), fontSize = 15.sp)
            }
        }
    }
}
