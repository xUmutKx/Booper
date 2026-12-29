package app.booper.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Person
import androidx.compose.foundation.background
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

/**
 * Run in the mail page: a light page is turned black (pictures keep their colours), the "get the app"
 * pages and strips are skipped or removed.
 */
private val MAIL_TIDY = """(function(){if(window.__bt)return;window.__bt=1;
var css='html.bdark{filter:invert(1) hue-rotate(180deg);background:#fff!important}html.bdark img,html.bdark video,html.bdark picture,html.bdark [style*="background-image"]{filter:invert(1) hue-rotate(180deg)}';
function lum(c){var m=/rgba?\(([^)]+)\)/.exec(c||'');if(!m)return -1;var p=m[1].split(',').map(Number);if(p.length>3&&p[3]==0)return -1;return (p[0]*299+p[1]*587+p[2]*114)/1000;}
function run(){var d=document.documentElement,b=document.body;if(!b)return;
if(!document.getElementById('bcss')){var s=document.createElement('style');s.id='bcss';s.textContent=css;(document.head||d).appendChild(s);}
var l=lum(getComputedStyle(b).backgroundColor);if(l<0)l=lum(getComputedStyle(d).backgroundColor);
var mid=document.elementFromPoint(innerWidth/2,innerHeight/2);while(mid&&lum(getComputedStyle(mid).backgroundColor)<0)mid=mid.parentElement;
var m=mid?lum(getComputedStyle(mid).backgroundColor):-1;if(m>=0)l=m;
var inv=l<0||l>140;d.classList.toggle('bdark',inv);
// nearly white (which turns nearly black) and dark grey areas both end up truly black
var big=b.querySelectorAll('div,main,section,header,footer,form,nav,ul,li,table,tr,td,c-wiz');
for(var k=-2,c=0;k<big.length&&c<1500;k++,c++){var e=k==-2?d:k==-1?b:big[k];var q=lum(getComputedStyle(e).backgroundColor);if(q<0)continue;
if(inv&&q>222&&q<255)e.style.setProperty('background-color','#fff','important');
else if(!inv&&q>0&&q<48&&(k<0||e.offsetWidth>innerWidth*0.5))e.style.setProperty('background-color','#000','important');}
var els=b.querySelectorAll('a,button,div[role=button],span');
for(var i=0;i<els.length;i++){var t=(els[i].textContent||'').trim();
if(/^(Web sürümünü kullanın|Use the web version|Use web version|I am not interested)${'$'}/i.test(t)){els[i].click();return;}
if(/^(Atla|Skip)${'$'}/.test(t)&&/(Ev adresi ayarlayın|Set a home address|Add a home address)/i.test(b.innerText)){els[i].click();return;}
if(/(Gmail uygulamasını deneyin|için Gmail|Gmail app for|Try the Gmail app|better experience)/i.test(t)&&t.length<160){var n=els[i];while(n.parentElement&&n.parentElement!==b&&n.parentElement.offsetHeight<innerHeight*0.25)n=n.parentElement;n.style.display='none';}}}
run();setInterval(run,700);})()"""

/** Shows a page only once it is black, so no white flashes up while it loads. */
internal open class BlackPage : WebViewClient() {
    private var turn = 0
    private fun show(v: WebView) { v.evaluateJavascript(MAIL_TIDY) { v.alpha = 1f } }
    override fun onPageStarted(v: WebView, u: String?, icon: android.graphics.Bitmap?) {
        v.alpha = 0f; val t = ++turn
        // whatever happens to the page, it is not hidden for long
        v.postDelayed({ if (t == turn) v.alpha = 1f }, 4000)
    }
    override fun onPageCommitVisible(v: WebView, u: String?) = show(v)
    override fun onPageFinished(v: WebView, u: String?) = show(v)
}
/** Without a size of its own a page counts its height as zero, and what it lays out by the height of the screen gets squeezed. */
internal fun WebView.fill() { layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT) }

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebMailScreen(url: String, open: (String) -> Unit, onLeave: () -> Unit) {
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

    Tabbed("mail") { Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(webMails.firstOrNull { it.second == url }?.first ?: L("Mail"), Modifier.weight(1f).padding(start = 14.dp), fontSize = 20.sp, fontWeight = FontWeight.Medium)
            IconButton({ web?.reload() }) { Icon(Icons.Outlined.Refresh, null) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Outlined.Settings, null) }
                DropdownMenu(menu, { menu = false }, containerColor = androidx.compose.ui.graphics.Color.Black) {
                    // the other accounts are one tap away here too
                    MailStore.accounts().forEach { a -> DropdownMenuItem({ Text(a.user) }, { menu = false; MailStore.all = false; MailStore.select(a.user); onLeave() }, leadingIcon = { Icon(Icons.Outlined.Person, null, Modifier.size(21.dp)) }) }
                    MailStore.webs.filter { it != url }.forEach { u -> DropdownMenuItem({ Text(webMails.firstOrNull { it.second == u }?.first ?: u) }, { menu = false; open(u) }, leadingIcon = { Icon(Icons.Outlined.Mail, null, Modifier.size(21.dp)) }) }
                    DropdownMenuItem({ Text(L("Start page")) }, { menu = false; web?.loadUrl(url) }, leadingIcon = { Icon(Icons.Outlined.Home, null, Modifier.size(21.dp)) })
                    if ("google" in url) DropdownMenuItem({ Text(L("Add another account")) }, { menu = false; web?.loadUrl("https://accounts.google.com/AddSession?continue=" + Uri.encode(url)) }, leadingIcon = { Icon(Icons.Outlined.PersonAdd, null, Modifier.size(21.dp)) })
                    DropdownMenuItem({ Text(L("Another mail service")) }, { menu = false; onLeave() }, leadingIcon = { Icon(Icons.Outlined.AlternateEmail, null, Modifier.size(21.dp)) })
                    DropdownMenuItem({ Text(L("Sign out")) }, { menu = false; 
                        // the other mail accounts live in the same browser and stay signed in
                        MailStore.webs = MailStore.webs - url
                        runCatching { if (MailStore.webs.isEmpty() && MailStore.accounts().none { it.page >= 0 }) Engine.cookies(MAIL_PROFILE).removeAllCookies(null) else if ("google" !in url) (listOf(url) + listOfNotNull(web?.url)).forEach { Engine.forgetCookies(MAIL_PROFILE, it) } }
                        onLeave() }, leadingIcon = { Icon(Icons.Outlined.Logout, null, Modifier.size(21.dp)) })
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
                w.fill()
                w.webViewClient = object : BlackPage() {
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
                        v.evaluateJavascript(MAIL_TIDY, null)
                        canBack = v.canGoBack()
                        refused = u != null && "accounts.google.com" in u && ("/rejected" in u || "disallowed_useragent" in u)
                    }
                }
                w.setBackgroundColor(android.graphics.Color.BLACK)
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
    } }
}
