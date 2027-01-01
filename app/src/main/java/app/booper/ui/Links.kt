package app.booper.ui

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ContentCopy
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.data.Network
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import app.booper.data.Store
import app.booper.engine.Engine

/** A link that was tapped inside Booper: its own screen for it where there is one, else whatever the phone opens it with. */
internal fun visitLink(url: String) {
    val clean = app.booper.engine.Clean.url(url)
    if (!openLink(clean, home = false)) runCatching { Engine.appContext().startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(clean)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The number behind the letters in the address of an Instagram post; those of private ones carry more after the first eleven. */
private fun igNumber(code: String): String? {
    val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    var n = java.math.BigInteger.ZERO
    for (c in code.take(11)) { val i = letters.indexOf(c); if (i < 0) return null; n = n.multiply(64.toBigInteger()).add(i.toBigInteger()) }
    return n.toString().takeIf { code.isNotEmpty() }
}

/** A short TikTok address says which video only when it is asked; then it is opened like the long one. */
private fun tiktokShort(link: String, home: Boolean) = feedScope.launch {
    val long = withContext(Dispatchers.IO) { runCatching {
        val c = java.net.URL(link).openConnection() as java.net.HttpURLConnection
        c.instanceFollowRedirects = false; c.connectTimeout = 8000; c.readTimeout = 8000; c.setRequestProperty("User-Agent", Engine.MOBILE_UA)
        try { c.getHeaderField("Location").orEmpty() } finally { c.disconnect() }
    }.getOrDefault("") }
    if (long.startsWith("https://") && "/video/" in long) openLink(long, home) else {
        if (home) Nav.home(); Nav.push(Screen.Link(link, Store.accounts.value.firstOrNull { it.network == Network.TIKTOK && it.enabled }?.id.orEmpty()))
    }
}

/**
 * A link of one of the networks, from anywhere on the phone: shown in Booper.
 * [home]: it came from outside, and what was open before is left.
 */
internal fun openLink(link: String, home: Boolean = true): Boolean {
    fun fresh() { if (home) Nav.home() }
    val u = Uri.parse(link)
    val host = u.host.orEmpty().removePrefix("www.").removePrefix("m.")
    fun on(vararg h: String) = h.any { host == it || host.endsWith(".$it") }
    // whatsapp://chat?code=… is the same invite as the web address
    if (u.scheme == "whatsapp") {
        u.getQueryParameter("code")?.let { fresh(); Ui.joinLink = "https://chat.whatsapp.com/$it"; return true }
    }
    if (u.scheme == "whatsapp" || host == "wa.me" || host == "api.whatsapp.com") {
        val number = (u.getQueryParameter("phone") ?: u.pathSegments.firstOrNull().orEmpty()).filter { it.isDigit() }
        val acc = Store.accounts.value.firstOrNull { it.network == Network.WHATSAPP && it.enabled && it.loggedIn }
        if (acc == null || number.length < 7) return false
        val key = "${acc.id}|$number@s.whatsapp.net"
        u.getQueryParameter("text")?.let { if (Ui.drafts[key].isNullOrBlank()) Ui.setDraft(key, it) }
        fresh(); Nav.openChat(key); return true
    }
    // GitHub opens on Booper's own pages when an account is signed in there
    if (on("github.com") && gitOpen(link)) return true
    postOf(link)?.let { (src, id) -> fresh(); Nav.push(Screen.PostPage(src, id)); return true }
    if (inviteNetwork(link) != null) { fresh(); Ui.joinLink = link; return true }
    val path = u.pathSegments
    // one Reddit post with its comments, on a page of Booper's own
    if (host == "redd.it" && path.size == 1 || on("reddit.com") && ("comments" in path || path.size >= 4 && path[0] == "r" && path[2] == "s")) {
        fresh(); Nav.push(Screen.PostPage("rs", if (host == "redd.it") "https://redd.it/" + path[0] else "https://www.reddit.com" + u.encodedPath)); return true
    }
    if (on("instagram.com")) socialAcc(Network.INSTAGRAM)?.id?.let { acc ->
        val at = path.indexOfFirst { it == "p" || it == "reel" || it == "reels" || it == "tv" }
        val post = if (at in 0..1) path.getOrNull(at + 1)?.let { igNumber(it) } else null
        val who = when { path.size == 1 -> path[0]; path.size >= 2 && path[0] == "stories" -> path[1]; else -> "" }
        if (post != null) { fresh(); Nav.push(Screen.IgPost(acc, post)); return true }
        if (who.isNotEmpty() && who !in setOf("explore", "reels", "direct", "accounts", "about", "highlights", "p", "reel", "tv") && who.all { it.isLetterOrDigit() || it == '.' || it == '_' }) { fresh(); Nav.push(Screen.IgProfile(acc, who)); return true }
    }
    if (on("tiktok.com")) {
        if (host.startsWith("vm.") || host.startsWith("vt.") || path.firstOrNull() == "t") { tiktokShort(link, home); return true }
        val video = path.getOrNull(path.indexOf("video") + 1)?.takeIf { "video" in path && it.isNotEmpty() && it.all { c -> c.isDigit() } }
        if (video != null) { fresh(); Nav.push(Screen.Gallery(listOf(GalleryItem("#v=https://www.tiktok.com/embed/v2/$video", true, link = link)), 0)); return true }
    }
    if (on("reddit.com", "redd.it")) { fresh(); Nav.push(Screen.Look((u.encodedPath.orEmpty()).trimStart('/'))); return true }
    val net = when { on("instagram.com") -> Network.INSTAGRAM; on("tiktok.com") -> Network.TIKTOK; on("x.com", "twitter.com", "bsky.app", "pixiv.net", "tumblr.com") -> Network.TWITTER; on("discord.com", "discordapp.com") -> Network.DISCORD; else -> return false }
    fresh(); Nav.push(Screen.Link(link, if (net == Network.TWITTER && !on("x.com", "twitter.com")) "" else Store.accounts.value.firstOrNull { it.network == net && it.enabled }?.id.orEmpty()))
    return true
}

/** Lets a page be zoomed by hand though it forbids it; [wide]: laid out as on a computer, so that what it hides on a phone is there. */
private fun WebView.roomy(wide: Boolean) = evaluateJavascript("(function(w){window.__booperWide=w;function set(){var d=document,m=d.querySelector('meta[name=viewport]');if(!m){if(!window.__booperWide||!d.head)return;m=d.createElement('meta');m.name='viewport';d.head.appendChild(m)}" +
    "var c=window.__booperWide?'width=1100':m.content.replace(/[,;]?\\s*(user-scalable|maximum-scale|minimum-scale)\\s*=\\s*[^,;]+/gi,'').replace(/^[\\s,;]+/,'');if(m.content!==c)m.content=c}set();" +
    "if(!window.__booperRoomy&&document.head){window.__booperRoomy=1;new MutationObserver(set).observe(document.head,{childList:true,subtree:true,attributes:true,attributeFilter:['content']})}})(" + wide + ")", null)

/** A page with the sign-in of [accId], there as long as the screen that asked for it. */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun rememberLinkWeb(url: String, accId: String, wide: androidx.compose.runtime.State<Boolean>): WebView {
    val ctx = LocalContext.current
    // Duet has no page for phones: there claude.ai shows its ordinary start
    val claude = url.startsWith("https://claude.ai/"); val duet = url.startsWith("https://claude.ai/duet")
    val waiting = remember(url) { arrayOfNulls<android.webkit.ValueCallback<Array<Uri>>>(1) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents()) { l -> waiting[0]?.onReceiveValue(l.toTypedArray()); waiting[0] = null }
    val web = remember(url, accId) {
        WebView(ctx).apply {
            if (accId.isNotEmpty()) Engine.useProfile(this, accId)
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            settings.userAgentString = if (duet || wide.value) Engine.DESKTOP_UA else Engine.MOBILE_UA
            if (claude) blackClaude()
            settings.useWideViewPort = true; settings.loadWithOverviewMode = true; settings.builtInZoomControls = true; settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                override fun onReceivedError(v: WebView, r: android.webkit.WebResourceRequest, e: android.webkit.WebResourceError) = v.trouble(r, e)
                // the sites send to their own apps with addresses of their own: the page stays here
                override fun shouldOverrideUrlLoading(v: WebView, r: android.webkit.WebResourceRequest) = r.url.scheme != "https" && r.url.scheme != "http"
                override fun onPageCommitVisible(v: WebView, u: String) { v.roomy(wide.value); if (claude) v.blacken() }
                override fun onPageFinished(v: WebView, u: String) { v.roomy(wide.value); v.blacken(); through(u) }
                override fun doUpdateVisitedHistory(v: WebView, u: String?, again: Boolean) = through(u.orEmpty())
                private var gone = false
                private fun through(u: String) { if (!gone && Sites.arrived(url, u)) { gone = true; Toast.makeText(ctx, L("Signed in"), Toast.LENGTH_SHORT).show(); post { Nav.pop() } } }
            }
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onShowFileChooser(v: WebView, cb: android.webkit.ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                    waiting[0]?.onReceiveValue(null); waiting[0] = cb
                    return runCatching { pick.launch("*/*") }.onFailure { waiting[0] = null }.isSuccess
                }
            }
            blacken()
            holdLinks(); saves()
            loadUrl(url)
        }
    }
    DisposableEffect(web) { onDispose { waiting[0]?.onReceiveValue(null); waiting[0] = null; web.destroy() } }
    return web
}

/** Shows the page; it may have stood elsewhere before. */
@Composable
internal fun WebPane(web: WebView, m: Modifier) { CalmWhenStill(web); AndroidView({ (web.parent as? android.view.ViewGroup)?.removeView(web); web }, m) }

/** While nobody touches the screen the page's animations wait: a spinner on a page in sight had the whole window drawn 60 times a second. */
@Composable
internal fun CalmWhenStill(web: WebView?) {
    if (web != null) androidx.compose.runtime.LaunchedEffect(web) { try { app.booper.engine.Heat.still.collect { Engine.calm(web, it) } } finally { Engine.calm(web, false) } }
}

/** Back, forward, anew, and the page as on a computer. */
@Composable
internal fun WebKeys(web: WebView, duet: Boolean, wide: androidx.compose.runtime.MutableState<Boolean>) {
    IconButton({ if (web.canGoBack()) web.goBack() }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, L("Previous page"), tint = Color.White) }
    IconButton({ if (web.canGoForward()) web.goForward() }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, L("Next page"), tint = Color.White) }
    IconButton({ web.reload() }) { Icon(Icons.Outlined.Refresh, L("Refresh"), tint = Color.White) }
    IconButton({
        wide.value = !wide.value
        if (!duet) web.settings.userAgentString = if (wide.value) Engine.DESKTOP_UA else Engine.MOBILE_UA
        web.reload()
    }) { Icon(if (wide.value) Icons.Outlined.PhoneAndroid else Icons.Outlined.Computer, if (wide.value) L("Phone page") else L("Computer page"), tint = Color.White) }
}

/** One page of a link, with the sign-in of that network's account where its page has one. */
@Composable
fun LinkScreen(url: String, accId: String) {
    val ctx = LocalContext.current
    val wide = remember(url) { mutableStateOf(false) }
    val web = rememberLinkWeb(url, accId, wide)
    var typing by remember(url) { mutableStateOf(false) }
    if (typing) {
        var to by remember { mutableStateOf(web.url ?: url) }
        fun go() { val t = to.trim(); if (t.isNotEmpty()) web.loadUrl(if ("://" in t) t.replace("http://", "https://") else "https://$t"); typing = false }
        AlertDialog({ typing = false }, containerColor = Color.Black, title = { Text(L("Address")) },
            text = { OutlinedTextField(to, { to = it }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Go),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { go() })) },
            confirmButton = { TextButton({ go() }) { Text(L("OK")) } }, dismissButton = { TextButton({ typing = false }) { Text(L("Cancel")) } })
    }
    BackHandler { if (web.canGoBack()) web.goBack() else Nav.pop() }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
            Text(url.substringAfter("://"), Modifier.weight(1f).clickable { typing = true }, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            WebKeys(web, url.startsWith("https://claude.ai/duet"), wide)
            IconButton({ copyLink(ctx, web.url ?: url) }) { Icon(Icons.Outlined.ContentCopy, L("Copy link"), tint = Color.White) }
            IconButton({ shareLink(ctx, web.url ?: url) }) { Icon(Icons.Outlined.Share, L("Share"), tint = Color.White) }
        }
        WebPane(web, Modifier.weight(1f).fillMaxWidth())
    }
}

/** The dot's place in ChatGPT's side bar; it has no address that is written down anywhere, and phones get no page for it. */
private const val DOT = "(function(){var no=/three|more|menu|option|close/i;var l=[].slice.call(document.querySelectorAll('a[href],button,[role=button]'));" +
    "var a=l.find(function(e){return /^\\/dots?(\\/|\\?|$)/i.test((e.getAttribute('href')||'').replace(/^https:\\/\\/chatgpt\\.com/,''))})||" +
    "l.find(function(e){var t=(e.getAttribute('aria-label')||'')+' '+(e.getAttribute('data-testid')||'').replace(/[-_]/g,' ');return /(^|\\s)dots?(\\s|$)/i.test(t)&&!no.test(t)})||" +
    "l.find(function(e){return /^((your|my|meet|create|open)( your)? )?dots?$/i.test((e.textContent||'').trim())});" +
    "if(!a)return '';a.click();return 'y'})()"

/** ChatGPT's page for computers in this account, taken to its dot. */
@Composable
internal fun DotScreen(accId: String) {
    val wide = remember { mutableStateOf(true) }; val web = rememberLinkWeb("https://chatgpt.com/", accId, wide)
    var note by remember { mutableStateOf(L("Looking for your dot…")) }
    LaunchedEffect(web) {
        for (i in 0 until 25) {
            kotlinx.coroutines.delay(1000)
            val got = kotlinx.coroutines.suspendCancellableCoroutine { c -> web.evaluateJavascript(DOT) { r -> if (c.isActive) c.resumeWith(Result.success(r)) } }
            if (got == "\"y\"") { note = ""; return@LaunchedEffect }
        }
        note = L("No dot was found in the side bar. ChatGPT gives it to paid plans; if you have one, open it from the page.")
    }
    BackHandler { if (web.canGoBack()) web.goBack() else Nav.pop() }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
            Text("Dot", Modifier.weight(1f), color = Color.White, fontSize = 18.sp)
            WebKeys(web, false, wide)
        }
        if (note.isNotBlank()) Text(note, Modifier.fillMaxWidth().clickable { note = "" }.padding(horizontal = 16.dp, vertical = 8.dp), color = Color(0xFF9A9AA0), fontSize = 13.sp)
        WebPane(web, Modifier.weight(1f).fillMaxWidth())
    }
}
