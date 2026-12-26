package app.booper.ui

import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/** The dark greys of a page become black, also of what it draws later; a light page is darkened by Android's own means first. */
private const val BLACK = "(function(){if(window.__booperBlack||!document.documentElement)return;window.__booperBlack=1;" +
    "function f(e){var m=/rgba?\\((\\d+), (\\d+), (\\d+)(?:, ([\\d.]+))?/.exec(getComputedStyle(e).backgroundColor);" +
    "if(m&&(m[4]===undefined||+m[4]>0.9)&&Math.max(+m[1],+m[2],+m[3])<=52)e.style.setProperty('background-color','#000','important')}" +
    "function all(r,n){if(r.nodeType!==1)return;f(r);var l=r.getElementsByTagName('*');for(var i=0;i<l.length&&i<n;i++)f(l[i])}" +
    "var q=[],t=0;new MutationObserver(function(a){a.forEach(function(m){[].forEach.call(m.addedNodes,function(n){q.push(n)})});" +
    "if(!t)t=setTimeout(function(){t=0;q.splice(0).slice(-40).forEach(function(e){all(e,120)})},600)}).observe(document.documentElement,{childList:true,subtree:true});" +
    "document.documentElement.style.colorScheme='dark';all(document.documentElement,2500)})()"

internal fun WebView.blacken() {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) runCatching { WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, true) }
    setBackgroundColor(android.graphics.Color.BLACK)
    evaluateJavascript(BLACK, null)
}

/** What a page offers to download lands on the phone: by address with the page's sign-in, or out of the page's own memory. */
internal fun WebView.saves() = setDownloadListener { url, agent, disposition, mime, _ ->
    val ctx = context.applicationContext
    val name = URLUtil.guessFileName(url, disposition, mime)
    fun failed() = Toast.makeText(ctx, L("Download failed"), Toast.LENGTH_SHORT).show()
    if (url.startsWith("http")) runCatching {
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
