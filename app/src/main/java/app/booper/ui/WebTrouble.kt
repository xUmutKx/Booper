package app.booper.ui

import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

/** Why a page did not come, in plain words. */
internal fun webTrouble(code: Int): String = when (code) {
    WebViewClient.ERROR_HOST_LOOKUP -> L("This connection does not find the site. The internet may be off, or the network or its DNS blocks the site.")
    WebViewClient.ERROR_CONNECT, WebViewClient.ERROR_TIMEOUT, WebViewClient.ERROR_IO -> L("The site does not answer on this connection.")
    else -> L("The page could not be loaded.")
}

/** Puts a black page in the place of the system's white one; its button tries again. */
internal fun WebView.trouble(r: WebResourceRequest, e: WebResourceError) {
    if (!r.isForMainFrame) return
    val url = r.url.toString(); fun safe(s: String) = android.text.TextUtils.htmlEncode(s)
    val page = """<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><body style="margin:0;background:#000;color:#fff;font:16px sans-serif;display:flex;min-height:100vh;align-items:center;justify-content:center;text-align:center">
<div style="padding:28px;max-width:420px"><div style="font-size:20px;font-weight:600">${safe(r.url.host.orEmpty())}</div><p style="color:#b5b5ba;line-height:1.45">${safe(webTrouble(e.errorCode))}</p>
<a href="${safe(url)}" style="display:inline-block;margin-top:8px;padding:11px 22px;border-radius:99px;background:#fff;color:#000;text-decoration:none">${safe(L("Try again"))}</a><p style="color:#5f5f66;font-size:12px">${safe(e.description?.toString().orEmpty())}</p></div>"""
    // after this call is over: the system still puts its own page there
    post { runCatching { loadDataWithBaseURL(url, page, "text/html", "utf-8", url) } }
}
