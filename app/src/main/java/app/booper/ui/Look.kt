package app.booper.ui

import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.data.Extra

private val looks = listOf("old.reddit.com" to "https://old.reddit.com", "reddit.com" to "https://www.reddit.com", "redlib" to "https://redlib.catsarch.com")

/** A web page of Reddit, or of a free viewer of it. It is let go of when left, so that it holds no memory. */
@Composable
fun LookScreen(path: String) = LookPane(path, Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) { Nav.pop() }

/** [back] is null where the page stands inside another screen. */
@Composable
internal fun LookPane(path: String, mod: Modifier, back: (() -> Unit)?) {
    val ctx = LocalContext.current
    val at = Extra.text("redditLook", looks[0].second)
    var subs by remember { mutableStateOf(false) }
    var deep by remember { mutableStateOf(false) }
    val web = remember {
        WebView(ctx).apply {
            // with the sign-in of the Reddit account in use: signed out, Reddit shows next to nothing
            redditAcc()?.let { app.booper.engine.Engine.useProfile(this, it) }
            settings.userAgentString = app.booper.engine.Engine.MOBILE_UA
            holdLinks()
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            settings.useWideViewPort = true; settings.loadWithOverviewMode = true; settings.builtInZoomControls = true; settings.displayZoomControls = false
            webViewClient = object : WebViewClient() { override fun onReceivedError(v: WebView, r: android.webkit.WebResourceRequest, e: android.webkit.WebResourceError) = v.trouble(r, e)
                override fun doUpdateVisitedHistory(v: WebView, u: String?, again: Boolean) { deep = v.canGoBack() } }
        }
    }
    DisposableEffect(at) { web.loadUrl(at + "/" + path); onDispose { } }
    DisposableEffect(Unit) { onDispose { web.destroy() } }
    BackHandler(back != null || deep) { if (web.canGoBack()) web.goBack() else back?.invoke() }
    Column(mod) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (back != null) IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
            IconButton({ copyLink(ctx, web.url ?: "$at/$path") }) { Icon(Icons.Outlined.ContentCopy, L("Copy link"), tint = Color.White) }
            IconButton({ shareLink(ctx, web.url ?: "$at/$path") }) { Icon(Icons.Outlined.Share, L("Share"), tint = Color.White) }
            FilterChip(false, { subs = true }, { Text(L("My subreddits")) })
            looks.forEach { (name, url) -> FilterChip(at == url, { Extra.put("redditLook", url) }, { Text(name) }) }
            // any other viewer, by its address
            val own = Extra.text("redditOwn")
            if (own.isNotBlank()) FilterChip(at == own, { Extra.put("redditLook", own) }, { Text(own.substringAfter("//")) })
        }
        AndroidView({ web }, Modifier.weight(1f).fillMaxWidth())
        if (subs) SubList({ subs = false }) { n -> subs = false; web.loadUrl("$at/r/$n") }
    }
}

/** The subreddits kept on this phone, name to "is mature": the joined ones as last read, and those added by hand. */
internal fun keptSubs(): Map<String, Boolean> = (Extra.text("redditMine") + "," + Extra.text("redditAdded")).split(',').filter { it.isNotBlank() }.associate { it.removeSuffix("!") to it.endsWith("!") }
internal fun keepSubs(l: Map<String, Boolean>) = Extra.put("redditMine", l.entries.joinToString(",") { it.key + if (it.value) "!" else "" })

@Composable
private fun SubList(done: () -> Unit, open: (String) -> Unit) {
    val ctx = LocalContext.current
    var typed by remember { mutableStateOf("") }
    var viewer by remember { mutableStateOf(Extra.text("redditOwn")) }
    var turn by remember { mutableStateOf(0) }
    val all = remember(turn) { keptSubs().keys.sorted() }
    AlertDialog(done, containerColor = Color.Black, title = { Text(L("My subreddits")) },
        confirmButton = { TextButton(done) { Text(L("Close")) } },
        dismissButton = { TextButton({
            ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, all.joinToString("\n") { "r/$it" }), null))
        }) { Text(L("Share the list")) } },
        text = {
            Column {
                OutlinedTextField(typed, { typed = it }, singleLine = true, placeholder = { Text(L("Add a subreddit")) }, trailingIcon = { TextButton({
                    val n = typed.trim().removePrefix("/").removePrefix("r/")
                    if (Regex("[A-Za-z0-9_]{2,30}").matches(n)) { Extra.put("redditAdded", (Extra.text("redditAdded").split(',') + n.lowercase()).filter { it.isNotBlank() }.distinct().joinToString(",")); typed = ""; turn++ }
                }) { Text("+") } })
                OutlinedTextField(viewer, { viewer = it; val v = it.trim().trimEnd('/'); Extra.put("redditOwn", if (v.startsWith("https://")) v else "") }, singleLine = true, placeholder = { Text(L("Another viewer (https://…)")) })
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(all) { n -> Row(Modifier.fillMaxWidth().clickable { open(n) }.padding(vertical = 12.dp)) { Text("r/$n", color = Color.White) } }
                }
                if (all.isEmpty()) Text(L("They are saved here once Reddit has been read while signed in, or add them by hand."), color = Color.Gray)
            }
        })
}
