package app.booper.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.ClaudeApp
import app.booper.engine.ClaudeWindow
import app.booper.engine.Engine
import app.booper.engine.Native
import app.booper.engine.Net
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The browsers Claude has open in these sessions; a tap shows one live. [busy]: they are at work, so it is worth looking again and again. */
@Composable
internal fun LiveBrowsers(app: ClaudeApp, org: String, sessions: List<String>, busy: Boolean) {
    var found by remember(app) { mutableStateOf<List<ClaudeWindow>>(emptyList()) }
    var shown by remember { mutableStateOf<ClaudeWindow?>(null) }
    val key = sessions.take(4)
    LaunchedEffect(app, key, busy) {
        // a session that has none, or an account that may not look, is not asked again
        val none = HashSet<String>()
        while (key.isNotEmpty()) {
            if (Engine.front.value > 0 && Net.on) {
                val l = ArrayList<ClaudeWindow>()
                for (s in key) if (s !in none) try { l += app.windows(s, org) } catch (e: CancellationException) { throw e } catch (e: ClaudeApp.Failed) { if (e.code in 400..499) none += s } catch (e: Throwable) {}
                found = l
            }
            if (!busy) break
            delay(12_000)
        }
        if (key.isEmpty()) found = emptyList()
    }
    found.forEach { w ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF0E0E0E)).border(1.dp, Color(0xFF232323), RoundedCornerShape(18.dp)).clickable { shown = w }.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Language, null, Modifier.size(20.dp), tint = Color.White); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(L("Claude's browser"), color = Color.White, fontSize = 15.sp); if (w.host.isNotBlank()) Text(w.host, color = Color(0xFF9A9A9E), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Box(Modifier.size(8.dp).background(Color(0xFF3FCB6B), CircleShape)); Spacer(Modifier.width(6.dp)); Text(L("Live"), color = Color.White, fontSize = 13.sp)
        }
    }
    shown?.let { LiveBrowser(app, org, it) { shown = null } }
}

@Composable
private fun LiveBrowser(app: ClaudeApp, org: String, w: ClaudeWindow, close: () -> Unit) {
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    var pic by remember { mutableStateOf<Bitmap?>(null) }
    var at by remember { mutableStateOf(w.host) }; var on by remember { mutableStateOf(false) }; var why by remember { mutableStateOf("") }
    val z = rememberZoom()
    LaunchedEffect(w) {
        var misses = 0
        while (true) {
            if (Engine.front.value <= 0) { delay(1000); continue }
            Net.until()
            try {
                app.watch(w, org, if (Native.freeNet()) 1080 else 720) { jpeg, url ->
                    val b = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) }
                    if (b != null) { pic = b; on = true; why = ""; misses = 0 }
                    if (url.isNotBlank()) at = url
                }
                misses++
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { misses++; why = e.message ?: L("Did not work") }
            on = false
            if (misses >= 6) { if (why.isBlank()) why = L("The browser shows no picture right now"); delay(20_000) } else delay(1000L * misses)
        }
    }
    androidx.compose.ui.window.Dialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        WholeScreen()
        Column(Modifier.fillMaxSize().background(Color.Black).padding(bars)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(CircleShape).background(Color(0xFF1E1E1E)).clickable(onClick = close), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(at.removePrefix("https://").removePrefix("http://").ifBlank { L("Claude's browser") }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(7.dp).background(if (on) Color(0xFF3FCB6B) else Color(0xFF6A6A6E), CircleShape)); Spacer(Modifier.width(6.dp)); Text(L(if (on) "Live" else "Connecting…"), color = Color(0xFF9A9A9E), fontSize = 13.sp) }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().zoomGestures(z, w).pointerInput(w) { detectTapGestures(onDoubleTap = { z.flip(it, size.width, size.height) }) }, contentAlignment = Alignment.Center) {
                pic?.let { androidx.compose.foundation.Image(it.asImageBitmap(), L("Claude's browser"), Modifier.fillMaxSize().zoomed(z), contentScale = ContentScale.Fit) }
                    ?: if (why.isBlank()) CircularProgressIndicator(color = Color.White) else Text(why, Modifier.padding(32.dp), color = Color(0xFF9A9A9E), fontSize = 14.sp)
            }
            // taking over is sealed between Claude's own page and its browser: the session's page is where it can be done
            TextButton({ close(); Nav.push(Screen.Link("https://claude.ai/code/session_" + w.session.removePrefix("cse_").removePrefix("session_"), app.accId)) }, Modifier.fillMaxWidth().padding(14.dp).clip(CircleShape).background(Color.White)) { Text(L("Take control on Claude's page"), color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}
