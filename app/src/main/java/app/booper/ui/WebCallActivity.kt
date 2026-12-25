package app.booper.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Engine

/**
 * A call over the network's own website, inside Booper: Telegram Web and instagram.com can call from a browser. The page is
 * signed in once and stays so. It calls the person of the chat by pressing the page's own button.
 */
class WebCallActivity : ComponentActivity() {
    private lateinit var box: FrameLayout
    private val pages = ArrayList<WebView>()
    private var waiting: PermissionRequest? = null
    private var pressed = false
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        waiting?.let { if (r.values.any { ok -> ok }) allow(it) else it.deny() }; waiting = null
    }
    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun allow(r: PermissionRequest) {
        val l = r.resources.filter { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE && has(Manifest.permission.RECORD_AUDIO) || it == PermissionRequest.RESOURCE_VIDEO_CAPTURE && has(Manifest.permission.CAMERA) }
        if (l.isEmpty()) r.deny() else r.grant(l.toTypedArray())
    }
    private fun ours(host: String?) = host != null && listOf("telegram.org", "instagram.com", "facebook.com").any { host == it || host.endsWith(".$it") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val key = intent.getStringExtra("chat").orEmpty(); val video = intent.getBooleanExtra("video", false)
        val acc = Store.account(key.substringBefore('|'))
        if (acc == null) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.BLACK; window.navigationBarColor = Color.BLACK
        volumeControlStream = android.media.AudioManager.STREAM_VOICE_CALL
        val id = key.substringAfter('|')
        val tg = acc.network == Network.TELEGRAM
        val url = if (tg) "https://web.telegram.org/a/#" + id.filter { it.isDigit() } else "https://www.instagram.com/direct/t/$id/?hl=en"
        val px = resources.displayMetrics.density
        fun button(t: String, tap: () -> Unit) = TextView(this).apply { text = t; setTextColor(Color.WHITE); textSize = 15f; setPadding((14 * px).toInt(), (12 * px).toInt(), (14 * px).toInt(), (12 * px).toInt()); setOnClickListener { tap() } }
        box = FrameLayout(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK); fitsSystemWindows = true
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(button("✕  " + L("End the call")) { finish() })
                addView(android.view.View(context), LinearLayout.LayoutParams(0, 1, 1f))
                addView(button(L("Call")) { pressed = false; press(pages.first(), tg, video) })
            })
            addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (pages.size > 1) drop(pages.last()) else if (pages.firstOrNull()?.canGoBack() == true && !pressed) pages.first().goBack() else finish() }
        })
        // the core keeps Telegram's sign-in for itself, the site needs one of its own
        if (tg && !app.booper.data.Extra.flag("tgweb_${acc.id}")) android.widget.Toast.makeText(this, L("Sign in here once, then calls start from Booper"), android.widget.Toast.LENGTH_LONG).show()
        val w = page(acc.id, tg)
        w.loadUrl(url)
        val need = listOfNotNull(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA.takeIf { video }).filter { !has(it) }
        if (need.isNotEmpty()) ask.launch(need.toTypedArray())
        press(w, tg, video)
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private fun page(accId: String, tg: Boolean): WebView {
        val w = WebView(this)
        Engine.useProfile(w, accId)
        w.setBackgroundColor(Color.BLACK)
        w.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; databaseEnabled = true; mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = true; setSupportMultipleWindows(true)
            useWideViewPort = true; loadWithOverviewMode = true; builtInZoomControls = true; displayZoomControls = false
            // Instagram has its call buttons on the site for computers only
            userAgentString = if (tg) Engine.MOBILE_UA else Engine.DESKTOP_UA
        }
        runCatching { Engine.cookies(accId).setAcceptThirdPartyCookies(w, true) }
        w.webViewClient = object : WebViewClient() {
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: android.webkit.WebResourceError) = v.trouble(r, e)
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.scheme != "https"
            override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { finish(); return true }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(r: PermissionRequest) {
                if (!ours(r.origin?.host)) { r.deny(); return }
                val need = r.resources.mapNotNull { when (it) { PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Manifest.permission.RECORD_AUDIO; PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Manifest.permission.CAMERA; else -> null } }.filter { !has(it) }
                if (need.isEmpty()) allow(r) else { waiting = r; ask.launch(need.toTypedArray()) }
            }
            // Instagram opens the call in a window of its own
            override fun onCreateWindow(v: WebView, dialog: Boolean, gesture: Boolean, m: android.os.Message): Boolean {
                val n = page(accId, tg); (m.obj as WebView.WebViewTransport).webView = n; m.sendToTarget(); return true
            }
            override fun onCloseWindow(v: WebView) { if (v === pages.firstOrNull()) finish() else drop(v) }
        }
        pages.add(w); box.addView(w, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return w
    }
    private fun drop(w: WebView) { pages.remove(w); box.removeView(w); w.destroy() }

    /** Presses the page's call button as soon as it is there; while the page asks for the sign-in it waits. */
    private fun press(w: WebView, tg: Boolean, video: Boolean, tries: Int = 0) {
        if (pressed || isFinishing || w !in pages || tries > 400) return
        // the button stands in the bar above the chat, or in the menu that opens there
        val js = if (tg) """(function(v){var mid=document.querySelector('#MiddleColumn');if(!mid)return 0;
var see=function(i){var r=i.getBoundingClientRect();return r.width>0&&r.right>0&&r.left<innerWidth};
var bar=function(n){return [].slice.call(mid.querySelectorAll('i.icon-'+n)).filter(function(i){return see(i)&&i.getBoundingClientRect().top<130})};
var menu=document.querySelector('.HeaderMenuContainer');var n=v?'video-outlined':'phone';
var all=(menu?[].slice.call(menu.querySelectorAll('i.icon-'+n)).filter(see):[]).concat(bar(n));
if(all.length){all[0].click();return 1}
var m=bar('more').pop();if(m&&!menu&&!window.__bm){window.__bm=1;setTimeout(function(){window.__bm=0},4000);m.click()}return m?2:0})($video)"""
        else """(function(v){var n=v?['Video call','Görüntülü arama']:['Audio call','Voice call','Sesli arama'];
for(var k=0;k<n.length;k++){var i=document.querySelector('svg[aria-label="'+n[k]+'"]');if(i){var b=i.closest('[role=button],button,a')||i.parentElement;b.click();return 1}}return document.querySelector('input[name=username],input[name=password]')?0:2})($video)"""
        w.postDelayed({
            if (w in pages) w.evaluateJavascript(js) { r ->
                if (r == "1" || r == "2") app.booper.data.Extra.set("tgweb_" + intent.getStringExtra("chat").orEmpty().substringBefore('|'), true)
                if (r == "1") pressed = true else press(w, tg, video, tries + 1)
            }
        }, if (tries == 0) 1500 else 700)
    }

    /** Another person is called while this one is open. */
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); if (intent.getStringExtra("chat") != this.intent.getStringExtra("chat")) { setIntent(intent); recreate() } }

    override fun onDestroy() { super.onDestroy(); pages.toList().forEach { it.destroy() }; pages.clear() }

    companion object {
        fun can(key: String) = !Store.isCrowd(key) && Store.account(key.substringBefore('|'))?.network.let { it == Network.TELEGRAM || it == Network.INSTAGRAM }
        fun call(c: Context, key: String, video: Boolean) = c.startActivity(Intent(c, WebCallActivity::class.java).putExtra("chat", key).putExtra("video", video).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
