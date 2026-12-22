package app.booper.ui

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.engine.Engine

/** Mail through the provider's own page: the ordinary sign-in, so no app password is needed. */
internal val webMails = listOf(
    "Gmail" to "https://mail.google.com/mail/mu/mp/",
    "Outlook / Hotmail" to "https://outlook.live.com/mail/0/",
    "Microsoft 365" to "https://outlook.office.com/mail/",
    "Yahoo" to "https://mail.yahoo.com/",
    "iCloud" to "https://www.icloud.com/mail",
)

internal const val MAIL_PROFILE = "mail"

/** Mailto links and links to other apps leave; everything a sign-in may go through (a school's own login page too) stays. */
private fun openOutside(c: Context, u: Uri) = runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebMailScreen(url: String, onLeave: () -> Unit) {
    val ctx = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var canBack by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { l -> waiting?.onReceiveValue(l.toTypedArray()); waiting = null }
    BackHandler(canBack) { web?.goBack() }
    DisposableEffect(Unit) { onDispose { runCatching { Engine.cookies(MAIL_PROFILE).flush() } } }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Mail"), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
            IconButton({ web?.reload() }) { Icon(Icons.Outlined.Refresh, null) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Outlined.Settings, null) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(L("Start page")) }, { menu = false; web?.loadUrl(url) })
                    DropdownMenuItem({ Text(L("Another mail service")) }, { menu = false; onLeave() })
                    DropdownMenuItem({ Text(L("Sign out")) }, { menu = false; runCatching { Engine.cookies(MAIL_PROFILE).removeAllCookies(null) }; web?.clearCache(true); onLeave() })
                }
            }
        }
        if (progress in 1..99) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth())
        if (refused) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(L("Google does not accept a sign-in inside this app. Use an app password instead."), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
            TextButton(onLeave) { Text(L("App password")) }
        }
        AndroidView({ c ->
            WebView(c).also { w ->
                Engine.useProfile(w, MAIL_PROFILE)
                w.settings.apply {
                    javaScriptEnabled = true; domStorageEnabled = true; userAgentString = Engine.MOBILE_UA
                    useWideViewPort = true; loadWithOverviewMode = true; builtInZoomControls = true; displayZoomControls = false
                }
                Engine.cookies(MAIL_PROFILE).apply { setAcceptCookie(true); setAcceptThirdPartyCookies(w, true) }
                w.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                        if (r.url.scheme == "http" || r.url.scheme == "https") {
                            // links inside a mail are wrapped by the provider; they belong in the browser
                            val out = r.isForMainFrame && ((r.url.host == "www.google.com" && r.url.path == "/url") || r.url.host.orEmpty().endsWith("safelinks.protection.outlook.com"))
                            if (out) openOutside(c, r.url)
                            return out
                        }
                        openOutside(c, r.url); return true
                    }
                    override fun doUpdateVisitedHistory(v: WebView, u: String?, reload: Boolean) {
                        canBack = v.canGoBack()
                        refused = u != null && "accounts.google.com" in u && ("/rejected" in u || "disallowed_useragent" in u)
                    }
                }
                w.webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(v: WebView, p: Int) { progress = p }
                    override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                        waiting?.onReceiveValue(null); waiting = cb
                        return runCatching { pick.launch("*/*") }.onFailure { waiting = null }.isSuccess
                    }
                }
                w.setDownloadListener { u, agent, disposition, mime, _ ->
                    runCatching {
                        val name = android.webkit.URLUtil.guessFileName(u, disposition, mime)
                        val req = DownloadManager.Request(Uri.parse(u)).setMimeType(mime).setTitle(name).addRequestHeader("User-Agent", agent)
                            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                        Engine.cookies(MAIL_PROFILE).getCookie(u)?.let { req.addRequestHeader("Cookie", it) }
                        c.getSystemService(DownloadManager::class.java).enqueue(req)
                    }.onFailure { Toast.makeText(ctx, L("Download failed"), Toast.LENGTH_SHORT).show() }
                }
                w.loadUrl(url)
                web = w
            }
        }, Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(), onRelease = { it.destroy() })
    }
}
