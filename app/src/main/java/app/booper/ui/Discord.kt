package app.booper.ui

import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.engine.DiscordWeb
import app.booper.engine.Engine
import app.booper.engine.Native
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Signs in on Discord's own page (password, QR, two-step and captcha all work there), then hands the session to the core. */
@Composable
fun DiscordLoginPage(accId: String, onClose: () -> Unit) {
    var page by remember { mutableStateOf<WebView?>(null) }
    var done by remember { mutableStateOf(false) }
    val main = remember { Handler(Looper.getMainLooper()) }
    fun found(t: String) {
        val token = t.trim().trim('"')
        if (done || token.length < 40 || ' ' in token) return
        done = true
        Native.discord(accId, token); onClose()
    }
    // the page keeps it out of its own reach; a fresh frame still sees the storage
    fun look() = page?.evaluateJavascript("(function(){try{var f=document.createElement('iframe');document.body.appendChild(f);var t=f.contentWindow.localStorage.getItem('token');f.remove();return t||''}catch(e){return ''}})()") { r ->
        found(runCatching { org.json.JSONArray("[$r]").optString(0) }.getOrDefault(""))
    }
    LaunchedEffect(page) { while (page != null && !done) { delay(2500); if (page?.url.orEmpty().contains("/channels/")) look() } }
    DisposableEffect(Unit) { onDispose { page?.apply { (parent as? ViewGroup)?.removeView(this); destroy() } } }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Log in on discord.com; Booper goes on by itself"), Modifier.weight(1f), fontSize = 14.sp)
            IconButton({ page?.reload() }) { Icon(Icons.Outlined.Refresh, L("Refresh")) }
        }
        AndroidView({ c -> WebView(c).also { w ->
            Engine.useProfile(w, accId)
            w.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            w.setBackgroundColor(android.graphics.Color.BLACK)
            w.settings.apply {
                javaScriptEnabled = true; domStorageEnabled = true; databaseEnabled = true
                loadWithOverviewMode = true; useWideViewPort = true
                userAgentString = Engine.DESKTOP_UA
            }
            Engine.cookies(accId).apply { setAcceptCookie(true); setAcceptThirdPartyCookies(w, true) }
            w.isFocusable = true; w.isFocusableInTouchMode = true
            w.webChromeClient = android.webkit.WebChromeClient()
            w.webViewClient = object : android.webkit.WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, r: WebResourceRequest): WebResourceResponse? {
                    if (!done && r.url.host == "discord.com" && r.url.path.orEmpty().startsWith("/api/"))
                        r.requestHeaders.entries.firstOrNull { it.key.equals("Authorization", true) }?.value?.let { t -> main.post { found(t) } }
                    return null
                }
                override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest) = !r.url.toString().startsWith("http")
                override fun onPageFinished(view: WebView, url: String?) { if (url.orEmpty().contains("/channels/")) look() }
            }
            page = w
            DiscordWeb.ready { if (page === w) { w.loadUrl("https://discord.com/login"); w.requestFocus() } }
        } }, Modifier.fillMaxSize())
    }
}

private class DcRow(val id: String, val name: String, val icon: String, val on: Boolean, val group: String)
private class DcServer(val id: String, val name: String, val icon: String, val channels: List<DcRow>)

/** Friends and servers of a Discord account; a tap opens the private chat or the channel as a normal Booper chat. */
@Composable
fun DiscordScreen(accId: String) {
    val ctx = LocalContext.current
    var friends by remember { mutableStateOf(listOf<DcRow>()) }
    var servers by remember { mutableStateOf(listOf<DcServer>()) }
    var loading by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    var q by remember { mutableStateOf("") }
    var open by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(tick) {
        loading = true
        // right after the start the list is still on its way
        for (i in 0 until 8) {
            val o = withContext(Dispatchers.IO) { runCatching { JSONObject(Native.discordPlaces(accId)) }.getOrNull() }
            fun rows(a: org.json.JSONArray?) = (0 until (a?.length() ?: 0)).map { k -> a!!.getJSONObject(k).let { DcRow(it.optString("id"), it.optString("name"), it.optString("icon"), it.optBoolean("on"), it.optString("group")) } }
            friends = rows(o?.optJSONArray("friends"))
            val s = o?.optJSONArray("servers")
            servers = (0 until (s?.length() ?: 0)).map { k -> s!!.getJSONObject(k).let { DcServer(it.optString("id"), it.optString("name"), it.optString("icon"), rows(it.optJSONArray("channels"))) } }
            if (friends.isNotEmpty() || servers.isNotEmpty()) break
            delay(1500)
        }
        loading = false
    }
    fun go(server: String, id: String) = Native.discordOpen(accId, server, id) { err, chat ->
        if (err != null) Toast.makeText(ctx, L(err), Toast.LENGTH_LONG).show() else { Nav.pop(); Nav.openChat("$accId|$chat") }
    }
    SubPage("Discord", actions = {
        IconButton({ tick++ }) { Icon(Icons.Outlined.Refresh, L("Refresh")) }
        IconButton({ Engine.openUrl(accId, "https://discord.com/channels/@me"); Nav.push(Screen.Web(accId, "Discord")) }) { Icon(Icons.Outlined.OpenInBrowser, L("Open Discord's page")) }
    }) {
        item { OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), singleLine = true, placeholder = { Text(L("Search")) }, shape = RoundedCornerShape(24.dp)) }
        if (friends.isEmpty() && servers.isEmpty()) item {
            Text(if (loading) L("Loading…") else L("Nothing here"), Modifier.fillMaxWidth().padding(30.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val fr = friends.filter { q.isBlank() || it.name.contains(q, true) }
        if (fr.isNotEmpty()) item { Header(L("Friends")) }
        items(fr.size, key = { "f" + fr[it].id }) { i ->
            val f = fr[i]
            Row(Modifier.fillMaxWidth().clickable { go("", f.id) }.padding(horizontal = 22.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    Avatar(f.icon.ifBlank { null }, f.name, 42.dp, badge = false)
                    if (f.on) Box(Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape).background(Color.Black).padding(2.dp).clip(CircleShape).background(Color(0xFF16C47F)))
                }
                Spacer(Modifier.width(14.dp))
                Text(f.name, Modifier.weight(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (f.on) Text(L("online"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (servers.isNotEmpty()) item { Header(L("Servers")) }
        servers.forEach { s ->
            val hits = s.channels.filter { q.isBlank() || it.name.contains(q, true) || s.name.contains(q, true) }
            if (hits.isEmpty()) return@forEach
            val shown = s.id in open || q.isNotBlank()
            item(key = "s" + s.id) {
                Row(Modifier.fillMaxWidth().clickable { open = if (s.id in open) open - s.id else open + s.id }.padding(horizontal = 22.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(s.icon.ifBlank { null }, s.name, 42.dp, badge = false)
                    Spacer(Modifier.width(14.dp))
                    Text(s.name, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(if (shown) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                }
            }
            if (shown) items(hits.size, key = { "c" + hits[it].id }) { i ->
                val c = hits[i]
                Column(Modifier.fillMaxWidth().clickable { go(s.id, c.id) }.padding(start = 76.dp, end = 22.dp)) {
                    if (c.group.isNotBlank() && hits.getOrNull(i - 1)?.group != c.group) Text(c.group, Modifier.padding(top = 10.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Tag, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(8.dp))
                        Text(c.name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
