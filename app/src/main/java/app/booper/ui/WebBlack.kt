package app.booper.ui

import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebView

/** A light page is turned around, its pictures turned back, so that white is black; the dark greys of a dark one become black, also of what it draws later. */
private const val BLACK = "(function(){if(window.__booperBlack){if(window.__booperCheck)__booperCheck();return}if(!document.documentElement)return;window.__booperBlack=1;" +
    "var cx,seen={};function rgb(c){if(!c||c.indexOf('rgb')===0)return c;if(seen[c])return seen[c];cx=cx||document.createElement('canvas').getContext('2d',{willReadFrequently:true});cx.clearRect(0,0,1,1);cx.fillStyle='#000';cx.fillStyle=c;cx.fillRect(0,0,1,1);var p=cx.getImageData(0,0,1,1).data;return seen[c]='rgba('+p[0]+', '+p[1]+', '+p[2]+', '+(p[3]/255)+')'}" +
    "function lum(c){c=rgb(c);var m=/rgba?\\((\\d+), (\\d+), (\\d+)(?:, ([\\d.]+))?/.exec(c);return m&&(m[4]===undefined||+m[4]>0.1)?(+m[1]*0.3+ +m[2]*0.59+ +m[3]*0.11):-1}" +
    "function turn(){if(window.__booperTurned||!document.body)return;var b=lum(getComputedStyle(document.body).backgroundColor);if(b<0)b=lum(getComputedStyle(document.documentElement).backgroundColor);" +
    "if(b<0)b=lum(getComputedStyle(document.body).color)>140?0:255;if(b<160)return;window.__booperTurned=1;var s=document.createElement('style');" +
    "s.textContent='html{filter:invert(1) hue-rotate(180deg)!important;background:#fff!important}img,video,picture,canvas,iframe,[style*=\"background-image\"]{filter:invert(1) hue-rotate(180deg)!important}picture img{filter:none!important}';" +
    "document.documentElement.appendChild(s)}turn();setTimeout(turn,1200);setTimeout(turn,4000);" +
    // a check for a person: its white box is turned around too, its pictures keep their colours, or the puzzle could not be told apart. Only looks change.
    "window.__booperCheck=function(){var d=document;if(!d.getElementById('booperCheck')){var s=d.createElement('style');s.id='booperCheck';var a='iframe[src*=\"recaptcha\"][src*=\"anchor\"],iframe[src*=\"hcaptcha.com\"][src*=\"checkbox\"]',i='invert(1) hue-rotate(180deg)!important';" +
    "s.textContent='[data-booper-black]{filter:'+i+'}[data-booper-black] :is(img,canvas,video,[style*=\"background-image\"]){filter:'+i+'}'+(window.__booperTurned?a+'{filter:none!important}.captcha_verify_container,[id^=\"captcha-verify-container\"],.captcha-verify-container{background-color:rgba(255,255,255,.9)!important}':a+'{filter:'+i+'}');d.documentElement.appendChild(s)}" +
    "if(window.__booperTurned)return;[].forEach.call(d.querySelectorAll('.captcha_verify_container,[id^=\"captcha-verify-container\"],.captcha-verify-container'),function(c){if(c.querySelector('[data-booper-black]')||c.closest('[data-booper-black]'))return;" +
    "var l=[c].concat([].slice.call(c.getElementsByTagName('*'),0,80));for(var k=0;k<l.length;k++){var r=l[k].getBoundingClientRect();if(r.width>=200&&r.height>=150&&!/^(IMG|CANVAS|VIDEO|IFRAME)$/.test(l[k].tagName)&&lum(getComputedStyle(l[k]).backgroundColor)>160){l[k].setAttribute('data-booper-black','');break}}})};" +
    "function f(e){if(window.__booperTurned)return;var m=/rgba?\\((\\d+), (\\d+), (\\d+)(?:, ([\\d.]+))?/.exec(rgb(getComputedStyle(e).backgroundColor));" +
    "if(m&&(m[4]===undefined||+m[4]>0.9)&&Math.max(+m[1],+m[2],+m[3])<=52)e.style.setProperty('background-color','#000','important')}" +
    "function all(r,n){if(r.nodeType!==1)return;f(r);var l=r.getElementsByTagName('*');for(var i=0;i<l.length&&i<n;i++)f(l[i])}" +
    "var q=[],t=0;new MutationObserver(function(a){a.forEach(function(m){[].forEach.call(m.addedNodes,function(n){q.push(n)})});" +
    "if(!t)t=setTimeout(function(){t=0;q.splice(0).slice(-40).forEach(function(e){all(e,120)})},600)}).observe(document.documentElement,{childList:true,subtree:true});" +
    "document.documentElement.style.colorScheme='dark';all(document.documentElement,2500);__booperCheck()})()"

/** claude.ai draws with colours of its own names: the dark set, its grounds black, there before the page draws. Runs on claude.ai only. */
internal const val CLAUDE_BLACK = "(function(){if(!/(^|\\.)claude\\.ai$/.test(location.hostname)||window.__booperNight)return;window.__booperNight=1;" +
    "function go(){var d=document.documentElement;if(!d)return setTimeout(go,0);" +
    "function dark(){if(d.getAttribute('data-mode')!=='dark')d.setAttribute('data-mode','dark');if(!d.classList.contains('dark'))d.classList.add('dark');if(d.classList.contains('light'))d.classList.remove('light')}dark();new MutationObserver(dark).observe(d,{attributes:true,attributeFilter:['data-mode','class']});" +
    "var s=document.createElement('style');s.textContent=':root,[data-mode],[data-theme],.dark{color-scheme:dark!important;--bg-000:0 0% 0%!important;--bg-100:0 0% 0%!important;--bg-200:0 0% 0%!important;--bg-300:0 0% 0%!important;--bg-400:0 0% 0%!important;--bg-500:0 0% 0%!important}html,body{background:#000!important}';" +
    "d.appendChild(s);" +
    // whatever its colours are called: every dark ground among the page's own names becomes black, also after it changes its look
    "var o=document.createElement('style'),seen='',cx;d.appendChild(o);" +
    "function tone(v){v=v.trim();var t=/^[\\d.]+(deg)? +[\\d.]+% +[\\d.]+%$/.test(v);cx=cx||document.createElement('canvas').getContext('2d',{willReadFrequently:true});var c=t?'hsl('+v+')':v;if(!window.CSS||!CSS.supports('color',c)||/^(inherit|initial|unset|currentcolor|transparent)$/i.test(c))return null;" +
    "cx.clearRect(0,0,1,1);cx.fillStyle='#000';cx.fillStyle=c;cx.fillRect(0,0,1,1);var p=cx.getImageData(0,0,1,1).data;return p[3]>229&&Math.max(p[0],p[1],p[2])<=56?(t?'0 0% 0%':'#000'):null}" +
    "function names(){if(!d.computedStyleMap)return;var r='',l=document.body?[d,document.body]:[d];o.disabled=true;l.forEach(function(e){try{e.computedStyleMap().forEach(function(v,k){if(k.indexOf('--')||!/bg|background|surface|canvas|sidebar|panel|page|base|ground/i.test(k)||/text|fg|foreground|border|ring|shadow|on-/i.test(k))return;var b=tone(String(v[0]));if(b&&r.indexOf(k+':')<0)r+=k+':'+b+'!important;'})}catch(x){}});o.disabled=false;" +
    "if(r&&r!==seen){seen=r;o.textContent=':root,body,[data-mode],[data-theme],.dark{'+r+'}'}}" +
    "document.addEventListener('DOMContentLoaded',names);window.addEventListener('load',function(){names();setTimeout(names,1500);setTimeout(names,5000)});if(document.readyState!=='loading'){names();setTimeout(names,1500)}}go()})()"

internal fun WebView.blackClaude() {
    if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)) androidx.webkit.WebViewCompat.addDocumentStartJavaScript(this, CLAUDE_BLACK, setOf("https://claude.ai", "https://*.claude.ai"))
}

internal fun WebView.blacken() {
    setBackgroundColor(android.graphics.Color.BLACK)
    // where nothing can run before the page, and on the account's own page
    evaluateJavascript(CLAUDE_BLACK, null); evaluateJavascript(BLACK, null)
}

/** What a page offers to download lands on the phone: by address with the page's sign-in, or out of the page's own memory. */
internal object PageSaves { fun WebView.saves(accId: String, from: String) = this.saves(accId, from, true) }

internal fun WebView.saves(accId: String = "", from: String = "", signed: Boolean = false) = setDownloadListener { url, agent, disposition, mime, _ ->
    val ctx = context.applicationContext
    val name = URLUtil.guessFileName(url, disposition, mime)
    fun failed() = Toast.makeText(ctx, L("Download failed"), Toast.LENGTH_SHORT).show()
    // the account's own cookies, each host its own: Android's downloader knows neither
    if (signed && url.startsWith("https://")) {
        Toast.makeText(ctx, L("Downloading to Download: %s").format(name), Toast.LENGTH_LONG).show()
        Thread {
            val f = java.io.File(ctx.cacheDir, "signed" + System.nanoTime())
            val got = runCatching { app.booper.engine.Signed.get(accId, url, f, from, agent ?: app.booper.engine.Engine.MOBILE_UA) }.getOrNull()
            // a page instead of the file: the address wanted a sign-in
            val ok = got != null && !(got.mime == "text/html" && mime != "text/html") && runCatching {
                val type = got.mime.ifBlank { mime.orEmpty() }
                saveFile(ctx, f, URLUtil.guessFileName(url, got.disposition.ifBlank { disposition }, type), type.ifBlank { "application/octet-stream" }) }.getOrDefault(false)
            f.delete()
            post { if (ok) Toast.makeText(ctx, L("Saved to Download") + ": " + name, Toast.LENGTH_LONG).show() else failed() }
        }.start()
    }
    else if (url.startsWith("http")) runCatching {
        val r = android.app.DownloadManager.Request(android.net.Uri.parse(url)).setTitle(name).setMimeType(mime)
            .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name)
        CookieManager.getInstance().getCookie(url)?.let { r.addRequestHeader("Cookie", it) }
        agent?.let { r.addRequestHeader("User-Agent", it) }
        ctx.getSystemService(android.app.DownloadManager::class.java).enqueue(r)
        Toast.makeText(ctx, L("Downloading to Download: %s").format(name), Toast.LENGTH_LONG).show()
    }.onFailure { failed() }
    else {
        // a blob or data address only the page itself can read
        evaluateJavascript("(function(u){window.__booperBlob='';fetch(u).then(function(r){return r.blob()}).then(function(b){var f=new FileReader();" +
            "f.onload=function(){window.__booperBlob=f.result};f.readAsDataURL(b)}).catch(function(){window.__booperBlob='x'})})(" + org.json.JSONObject.quote(url) + ")", null)
        var tries = 0
        fun look() {
            evaluateJavascript("window.__booperBlob||''") { r ->
                val v = r.orEmpty().trim('"')
                when {
                    v.startsWith("data:") -> {
                        evaluateJavascript("window.__booperBlob=''", null)
                        val ok = runCatching {
                            val f = java.io.File(ctx.cacheDir, "download").apply { writeBytes(android.util.Base64.decode(v.substringAfter(','), android.util.Base64.DEFAULT)) }
                            saveFile(ctx, f, name, mime?.takeIf { it.isNotBlank() } ?: v.substringAfter("data:").substringBefore(';'))
                        }.getOrDefault(false)
                        if (ok) Toast.makeText(ctx, L("Downloading to Download: %s").format(name), Toast.LENGTH_LONG).show() else failed()
                    }
                    v == "x" || ++tries > 100 -> failed()
                    else -> postDelayed({ look() }, 300)
                }
            }
        }
        look()
    }
}
