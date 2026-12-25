package app.booper.ui

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.widget.Toast

internal fun copyLink(c: Context, url: String) {
    c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("link", url))
    Toast.makeText(c, L("Link copied"), Toast.LENGTH_SHORT).show()
}
internal fun shareLink(c: Context, url: String) {
    runCatching { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** What can be done with a link that is held. */
private fun linkMenu(v: WebView, url: String) {
    val c = v.context
    AlertDialog.Builder(c, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(url.take(160))
        .setItems(arrayOf(L("Open"), L("Copy link"), L("Share"), L("Open in the browser"))) { _, i -> when (i) {
            0 -> v.loadUrl(url)
            1 -> copyLink(c, url)
            2 -> shareLink(c, url)
            else -> runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } }.show()
}

/** A link in this page that is held can be opened, copied or shared. Other text can be marked as always. */
internal fun WebView.holdLinks() = setOnLongClickListener {
    val hit = hitTestResult
    when (hit.type) {
        WebView.HitTestResult.SRC_ANCHOR_TYPE -> { hit.extra?.takeIf { it.startsWith("http") }?.let { linkMenu(this, it); true } ?: false }
        // a picture inside a link: where it leads has to be asked for
        WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
            val back = object : android.os.Handler(android.os.Looper.getMainLooper()) {
                override fun handleMessage(m: android.os.Message) { (m.data.getString("url") ?: hit.extra)?.takeIf { it.startsWith("http") }?.let { linkMenu(this@holdLinks, it) } }
            }
            requestFocusNodeHref(back.obtainMessage()); true
        }
        WebView.HitTestResult.IMAGE_TYPE -> { hit.extra?.takeIf { it.startsWith("http") }?.let { linkMenu(this, it); true } ?: false }
        else -> false
    }
}
