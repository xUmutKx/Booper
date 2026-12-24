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

/** Whether the microphone may really be used: Android can take it back while the permission still looks given. */
internal fun micFree(ctx: android.content.Context): Boolean {
    if (ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
    if (android.os.Build.VERSION.SDK_INT < 29) return true
    val mode = ctx.getSystemService(android.app.AppOpsManager::class.java).unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_RECORD_AUDIO, android.os.Process.myUid(), ctx.packageName)
    return mode != android.app.AppOpsManager.MODE_IGNORED && mode != android.app.AppOpsManager.MODE_ERRORED
}
/** Says that the microphone is blocked and opens the page where it is allowed. */
internal fun micBlocked(ctx: android.content.Context) {
    android.widget.Toast.makeText(ctx, L("The microphone is blocked. Permissions > Microphone > Allow while using the app."), android.widget.Toast.LENGTH_LONG).show()
    runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
