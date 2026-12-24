package app.booper.ui

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.engine.Engine

/**
 * A question asked of Gemini without any account: a page with its own storage, emptied on the way in and on the way out.
 * Google still receives what is typed and where it comes from.
 */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
fun PrivateAskScreen() {
    val ctx = LocalContext.current
    fun empty() = runCatching {
        androidx.webkit.ProfileStore.getInstance().getOrCreateProfile("acc_private").apply { cookieManager.removeAllCookies(null); cookieManager.flush(); webStorage.deleteAllData() }
    }
    // without a storage of its own the page would see the Google sign-ins of this phone's app: then it is not opened
    val web = remember {
        WebView(ctx).takeIf { empty(); Engine.useProfile(it, "private") }?.apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            settings.userAgentString = Engine.MOBILE_UA
            webViewClient = WebViewClient()
            loadUrl("https://gemini.google.com/app")
        }
    }
    DisposableEffect(Unit) { onDispose { web?.clearCache(true); web?.destroy(); empty() } }
    BackHandler { if (web?.canGoBack() == true) web.goBack() else Nav.pop() }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        OfflineLine()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
            Text(L("Gemini without an account"), color = Color.White, fontSize = 16.sp)
        }
        if (web != null) AndroidView({ web }, Modifier.weight(1f).fillMaxWidth())
        else Text(L("This phone's WebView cannot keep this apart from your accounts. Update Android System WebView."), Modifier.padding(24.dp), color = Color.White)
    }
}
