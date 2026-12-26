package app.booper.ui

import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/** The dark greys of a page become black, also of what it draws later; a light page is darkened by Android's own means first. */
private const val BLACK = "(function(){if(window.__booperBlack||!document.documentElement)return;window.__booperBlack=1;" +
    "function f(e){var m=/rgba?\\((\\d+), (\\d+), (\\d+)(?:, ([\\d.]+))?/.exec(getComputedStyle(e).backgroundColor);" +
    "if(m&&(m[4]===undefined||+m[4]>0.9)&&Math.max(+m[1],+m[2],+m[3])<=52)e.style.setProperty('background-color','#000','important')}" +
    "function all(r){if(r.nodeType!==1)return;f(r);var l=r.getElementsByTagName('*');for(var i=0;i<l.length&&i<4000;i++)f(l[i])}" +
    "var q=[],t=0;new MutationObserver(function(a){a.forEach(function(m){[].forEach.call(m.addedNodes,function(n){q.push(n)})});" +
    "if(!t)t=setTimeout(function(){t=0;q.splice(0).forEach(all)},300)}).observe(document.documentElement,{childList:true,subtree:true});" +
    "document.documentElement.style.colorScheme='dark';all(document.documentElement)})()"

internal fun WebView.blacken() {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) runCatching { WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, true) }
    setBackgroundColor(android.graphics.Color.BLACK)
    evaluateJavascript(BLACK, null)
}
