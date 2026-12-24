package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
