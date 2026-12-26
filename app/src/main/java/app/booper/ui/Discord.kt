package app.booper.ui

import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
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
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.runtime.collectAsState
import app.booper.data.Store
import app.booper.engine.DiscordWeb
import app.booper.engine.Engine
import app.booper.engine.Native
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Signs in on Discord's own page (password, QR, two-step and captcha all work there), then hands the session to the core. */
@Composable
fun DiscordLoginPage(accId: String, start: String, onClose: () -> Unit) {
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
                    app.booper.engine.Clean.answer(r)?.let { return it }
                    if (!done && r.url.host == "discord.com" && r.url.path.orEmpty().startsWith("/api/"))
                        r.requestHeaders.entries.firstOrNull { it.key.equals("Authorization", true) }?.value?.let { t -> main.post { found(t) } }
                    return null
                }
                override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest) = !r.url.toString().startsWith("http")
                override fun onPageFinished(view: WebView, url: String?) { if (url.orEmpty().contains("/channels/")) look() }
            }
            page = w
            DiscordWeb.ready { if (page === w) { w.loadUrl(start); w.requestFocus() } }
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

/** Discord inside Social: servers down the left side, the private chats or the channels of the chosen server beside them. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun DiscordPane(accId: String, modifier: Modifier) {
    val ctx = LocalContext.current
    val chats by Store.chats.collectAsState()
    val meta by Store.meta.collectAsState()
    var friends by remember { mutableStateOf(dcSeen[accId]?.first.orEmpty()) }
    var servers by remember { mutableStateOf(dcSeen[accId]?.second.orEmpty()) }
    var picked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    var join by remember { mutableStateOf(false) }
    var invite by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(accId, tick) {
        for (i in 0 until 8) {
            val o = withContext(Dispatchers.IO) { runCatching { JSONObject(Native.discordPlaces(accId)) }.getOrNull() }
            fun rows(a: org.json.JSONArray?) = (0 until (a?.length() ?: 0)).map { k -> a!!.getJSONObject(k).let { DcRow(it.optString("id"), it.optString("name"), it.optString("icon"), it.optBoolean("on"), it.optString("group")) } }
            val f = rows(o?.optJSONArray("friends")); val a = o?.optJSONArray("servers")
            val s = (0 until (a?.length() ?: 0)).map { k -> a!!.getJSONObject(k).let { DcServer(it.optString("id"), it.optString("name"), it.optString("icon"), rows(it.optJSONArray("channels"))) } }
            if (f.isNotEmpty() || s.isNotEmpty()) { friends = f; servers = s; dcSeen[accId] = f to s; break }
            delay(1500)
        }
    }
    fun go(server: String, id: String) = Native.discordOpen(accId, server, id) { err, chat -> if (err != null) Toast.makeText(ctx, L(err), Toast.LENGTH_LONG).show() else Nav.openChat("$accId|$chat") }
    if (join) {
        var link by remember { mutableStateOf("") }
        androidx.compose.material3.AlertDialog(onDismissRequest = { join = false }, title = { Text(L("Join a server")) },
            text = { OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("discord.gg/…") }) },
            confirmButton = { androidx.compose.material3.TextButton({ val t = link.trim(); invite = if (inviteNetwork(t) == app.booper.data.Network.DISCORD) t else "https://discord.gg/" + t.substringAfterLast('/'); join = false }, enabled = link.isNotBlank()) { Text(L("Next")) } },
            dismissButton = { androidx.compose.material3.TextButton({ join = false }) { Text(L("Cancel")) } })
    }
    invite?.let { l -> InviteSheet(l) { invite = null; tick++ } }
    val server = servers.firstOrNull { it.id == picked }
    Row(modifier.fillMaxWidth()) {
        androidx.compose.foundation.lazy.LazyColumn(Modifier.width(68.dp), horizontalAlignment = Alignment.CenterHorizontally, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            item(key = "dm") {
                Box(Modifier.size(48.dp).clip(if (server == null) RoundedCornerShape(16.dp) else CircleShape).background(Color(0xFF5865F2)).clickable { picked = "" }, contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Outlined.Chat, L("Private chats"), tint = Color.White)
                }
            }
            items(servers.size, key = { servers[it].id }) { i ->
                val s = servers[i]; val k = "dc:" + s.id
                // held: the server gets a lock, or loses it
                Box(Modifier.combinedClickable(onLongClick = { Places.flip(k); if (Places.closed(k) && picked == s.id) picked = "" }) { Places.enter(k) { picked = s.id } }) {
                    Box(if (picked == s.id) Modifier.border(2.dp, Color.White, CircleShape).padding(3.dp) else Modifier) { Avatar(s.icon.ifBlank { null }, s.name, if (picked == s.id) 42.dp else 48.dp, badge = false) }
                    if (Places.locked(k)) Icon(Icons.Outlined.Lock, L("Locked"), Modifier.align(Alignment.BottomEnd).size(18.dp).clip(CircleShape).background(Color.Black).padding(2.dp), tint = Color.White)
                }
            }
            item(key = "join") { Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF1E1E1E)).clickable { join = true }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Add, L("Join a server"), tint = Color.White) } }
        }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 4.dp, bottom = 80.dp)) {
            if (server != null && !Places.closed("dc:" + server.id)) {
                item { Text(server.name, Modifier.padding(horizontal = 12.dp, vertical = 10.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                // a group is closed until it is tapped; how many are unread stands beside it
                val rows = ArrayList<Any>(); var last = ""
                server.channels.forEach { c -> if (c.group.isNotBlank() && c.group != last) rows.add(c.group); last = c.group; if (c.group.isBlank() || "${server.id}/${c.group}" in dcOpen) rows.add(c) }
                items(rows.size, key = { i -> (rows[i] as? DcRow)?.let { "c" + it.id } ?: "g$i${rows[i]}" }) { i ->
                    val c = rows[i] as? DcRow
                    if (c == null) { val g = rows[i] as String; val k = "${server.id}/$g"; val ids = server.channels.filter { it.group == g }.mapTo(HashSet()) { "$accId|s${server.id}_${it.id}" }
                        Folded(g.uppercase(), k in dcOpen, chats[accId].orEmpty().filter { it.key in ids }.sumOf { it.unread }) { if (!dcOpen.remove(k)) dcOpen.add(k) }
                        return@items }
                    val key = "$accId|s${server.id}_${c.id}"
                    Column(Modifier.fillMaxWidth()) {
                        // held: only this channel is locked, like any other chat
                        Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = {
                            val on = !Store.meta(key).locked
                            if (on) { Store.editMeta(key) { it.copy(locked = true) }; Toast.makeText(ctx, L("Locked"), Toast.LENGTH_SHORT).show() } else Nav.auth(L("Chat lock")) { Store.editMeta(key) { it.copy(locked = false) } }
                        }) { go(server.id, c.id) }.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (meta[key]?.locked == true) Icons.Outlined.Lock else Icons.Outlined.Tag, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(8.dp))
                            Text(c.name, Modifier.weight(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val n = chats[accId]?.firstOrNull { it.key == key }?.unread ?: 0
                            if (n > 0) Text("$n", Modifier.clip(CircleShape).background(Color(0xFFF23F43)).padding(horizontal = 7.dp, vertical = 1.dp), fontSize = 12.sp, color = Color.White)
                        }
                    }
                }
            } else {
                // the channels that were opened have an id of their own kind; everything else is a private chat
                val dms = chats[accId].orEmpty().filter { !Regex("s\\d+_\\d+").matches(it.id) && meta[it.key]?.hidden != true }.sortedByDescending { it.order }
                item { Text(L("Private chats"), Modifier.padding(horizontal = 12.dp, vertical = 10.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold) }
                items(dms.size, key = { "d" + dms[it].id }) { i ->
                    val c = dms[i]; val shut = meta[c.key]?.locked == true
                    Row(Modifier.fillMaxWidth().clickable { Nav.openChat(c.key) }.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(c.avatarSrc(), c.name(), 44.dp, badge = false, obscure = shut); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name(), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (shut) L("Locked") else c.preview, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (c.unread > 0) Text("${c.unread}", Modifier.clip(CircleShape).background(Color(0xFFF23F43)).padding(horizontal = 7.dp, vertical = 1.dp), fontSize = 12.sp, color = Color.White)
                    }
                }
                val names = dms.map { it.title }.toSet(); val rest = friends.filter { it.name !in names }
                if (rest.isNotEmpty()) item(key = "friends") { Folded(L("Friends") + " · ${rest.size}", "friends" in dcOpen, 0) { if (!dcOpen.remove("friends")) dcOpen.add("friends") } }
                if ("friends" in dcOpen) items(rest.size, key = { "f" + rest[it].id }) { i ->
                    val f = rest[i]
                    Row(Modifier.fillMaxWidth().clickable { go("", f.id) }.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(f.icon.ifBlank { null }, f.name, 40.dp, badge = false); Spacer(Modifier.width(12.dp))
                        Text(f.name, Modifier.weight(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (f.on) Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF16C47F)))
                    }
                }
            }
        }
    }
}
/** The line of a part that can be folded away. */
@Composable
private fun Folded(name: String, open: Boolean, unread: Int, turn: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = turn).padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (!open && unread > 0) Text("$unread", Modifier.clip(CircleShape).background(Color(0xFFF23F43)).padding(horizontal = 7.dp, vertical = 1.dp), fontSize = 12.sp, color = Color.White)
    Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}
/** The groups that were opened, as long as the app runs. */
private val dcOpen = androidx.compose.runtime.mutableStateListOf<String>()
/** Friends and servers as last read, so the page is not empty while it asks again. */
private val dcSeen = HashMap<String, Pair<List<DcRow>, List<DcServer>>>()
