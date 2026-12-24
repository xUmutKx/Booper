package app.booper.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup

/** The wheel of conversations that stands under the title while a finger on the title is pulled up or down. */
@Composable
internal fun SwitchWheel(names: List<String>, at: Int) {
    val pos by animateFloatAsState(at.toFloat(), spring(dampingRatio = 0.8f, stiffness = 500f), label = "wheel")
    val row = 46.dp
    val px = with(LocalDensity.current) { row.toPx() }
    val top = with(LocalDensity.current) { 60.dp.roundToPx() }
    Popup(Alignment.TopCenter, IntOffset(0, top)) {
        Box(Modifier.width(300.dp).height(row * 5).clip(RoundedCornerShape(24.dp)).background(Color.Black).border(1.dp, Color(0xFF2A2A2A), RoundedCornerShape(24.dp))) {
            // the frame the chosen one stands in
            Box(Modifier.offset(y = row * 2).padding(horizontal = 8.dp, vertical = 3.dp).fillMaxWidth().height(row - 6.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1B1B1D)).border(1.dp, Color.White, RoundedCornerShape(14.dp)))
            names.forEachIndexed { i, n ->
                val far = i - pos
                if (kotlin.math.abs(far) < 3f) Box(Modifier.fillMaxWidth().height(row).graphicsLayer {
                    translationY = (2 + far) * px
                    val d = kotlin.math.abs(far)
                    alpha = (1f - d * 0.33f).coerceIn(0f, 1f); scaleX = 1f - d * 0.07f; scaleY = scaleX
                }, contentAlignment = Alignment.Center) {
                    Text(n, Modifier.padding(horizontal = 22.dp), color = Color.White, fontSize = 17.sp, fontWeight = if (i == at) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** A line at the top while the phone has no internet. */
@Composable
internal fun OfflineLine() {
    val ctx = LocalContext.current.applicationContext
    val cm = remember { ctx.getSystemService(android.net.ConnectivityManager::class.java) }
    var on by remember { mutableStateOf(cm.activeNetwork != null) }
    DisposableEffect(cm) {
        val back = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: android.net.Network) { on = true }
            override fun onLost(n: android.net.Network) { on = false }
        }
        val set = runCatching { cm.registerDefaultNetworkCallback(back) }.isSuccess
        onDispose { if (set) runCatching { cm.unregisterNetworkCallback(back) } }
    }
    if (!on) Text(L("You're offline"), Modifier.fillMaxWidth().background(Color(0xFF2A2A2A)).padding(vertical = 5.dp), color = Color.White, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}
