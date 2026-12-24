package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import app.booper.engine.Engine
import app.booper.engine.Split
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Account
import app.booper.data.Chat
import app.booper.data.ChatMeta
import app.booper.data.Kind
import app.booper.data.Store

private val Grey = Color(0xFF9A9A9E)

/** Whom to send what another app shared: any number of chats are marked, and nothing leaves before the button below is pressed. */
@Composable
internal fun ShareToScreen() {
    val accounts by Store.accounts.collectAsState()
    val chats by Store.chats.collectAsState()
    val meta by Store.meta.collectAsState()
    val msgs by Store.messages.collectAsState()
    val ctx = LocalContext.current
    var words by rememberSaveable { mutableStateOf("") }
    var only by rememberSaveable { mutableStateOf("") }
    val picked = remember { mutableStateListOf<String>().apply { Ui.sharePick?.let { add(it) }; Ui.sharePick = null } }
    // the list as it is when this opens: the latest talked to must not move away from under the finger
    val items = remember(Ui.share) { mutableStateListOf<android.net.Uri>().apply { addAll(Ui.share?.uris.orEmpty()) } }
    var note by remember(Ui.share) { mutableStateOf(Ui.share?.text.orEmpty()) }
    fun assistant(a: Account) = a.network.kind == Kind.AI || a.network in aiSites
    val people = accounts.filter { it.enabled && !assistant(it) }
    val list = remember(accounts, chats, meta, words, only) {
        val ids = people.map { it.id }.filter { only.isEmpty() || it == only }.toSet()
        val q = words.trim()
        filterChats(if (q.isNotEmpty()) "all" else if (only.isNotEmpty()) "acc:$only" else "inbox", chats.filterKeys { it in ids }.values.flatten(), meta, System.currentTimeMillis(), false, q).filter { !it.readOnly && !isStoryChat(it.id) }
    }
    fun last(c: Chat) = maxOf(if (c.order > 1_000_000_000_000L) c.order else 0L, msgs[c.key]?.lastOrNull()?.ts ?: 0L)
    val recent = remember(words.isBlank(), only, accounts, chats.size) { if (words.isBlank()) list.filter { last(it) > 0 }.sortedByDescending { last(it) }.take(10) else emptyList() }
    val rest = list - recent.toSet()
    fun cancel() { Ui.share = null; if (Nav.top == Screen.ShareTo) Nav.pop() }
    // a name that was looked for and marked: the box is free for the next one
    fun pick(k: String) { if (k in picked) picked.remove(k) else picked.add(k); words = "" }
    val ready = picked.isNotEmpty() && (items.isNotEmpty() || note.isNotBlank())
    fun send() {
        if (!ready) return
        val to = picked.toList()
        ShareSend.run(items.toList(), note.trim(), to)
        cancel()
        if (to.size == 1) Nav.openChat(to[0])
    }
    androidx.activity.compose.BackHandler { if (words.isNotEmpty()) words = "" else cancel() }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ cancel() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
            Text(L("Choose a chat to share") + if (picked.isNotEmpty()) " · ${picked.size}" else "", Modifier.padding(start = 6.dp), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(words, { words = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp), singleLine = true, placeholder = { Text(L("Search chats")) }, shape = RoundedCornerShape(24.dp),
            leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(20.dp)) },
            trailingIcon = { if (words.isNotEmpty()) IconButton({ words = "" }) { Icon(Icons.Outlined.Close, L("Close"), Modifier.size(20.dp)) } })
        if (picked.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(picked.toList(), key = { it }) { k ->
                val c = Store.chat(k) ?: return@items
                Row(Modifier.clip(CircleShape).border(1.dp, Color(0xFF3A3A3C), CircleShape).clickable { picked.remove(k) }.padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Face(c, meta[k] ?: ChatMeta(), 28)
                    Text(c.name(), Modifier.padding(start = 6.dp, end = 6.dp), color = Color.White, fontSize = 13.sp, maxLines = 1)
                    Icon(Icons.Outlined.Close, L("Remove"), Modifier.size(14.dp), tint = Grey)
                }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun chip(on: Boolean, name: String, icon: @Composable () -> Unit, click: () -> Unit) =
                Row(Modifier.clip(CircleShape).background(if (on) Color.White else Color.Black).border(1.dp, if (on) Color.White else Color(0xFF333336), CircleShape).clickable(onClick = click).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    icon(); Text(name, color = if (on) Color.Black else Color.White, fontSize = 13.sp, maxLines = 1)
                }
            chip(only.isEmpty(), L("All"), {}) { only = "" }
            if (accounts.any { it.enabled && assistant(it) }) chip(false, L("AI"), { Icon(Icons.Outlined.AutoAwesome, null, Modifier.padding(end = 6.dp).size(16.dp), tint = Color.White) }) { Nav.push(Screen.AiAll) }
            if (people.size > 1) people.forEach { a -> chip(only == a.id, a.name, { NetTile(a.network, 18.dp, a.id); Spacer(Modifier.width(6.dp)) }) { only = if (only == a.id) "" else a.id } }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 12.dp)) {
            @Composable fun person(c: Chat) = Row(Modifier.fillMaxWidth().clickable { pick(c.key) }.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    Face(c, meta[c.key] ?: ChatMeta(), 48)
                    if (c.key in picked) Box(Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Check, null, Modifier.size(15.dp), tint = Color.Black) }
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(c.name(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Store.account(c.accountId)?.name.orEmpty(), color = Grey, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (recent.isNotEmpty()) {
                item(key = "recent") { Text(L("Recent"), Modifier.padding(start = 18.dp, top = 4.dp, bottom = 2.dp), color = Grey, fontSize = 13.sp) }
                items(recent, key = { it.key }) { person(it) }
                if (rest.isNotEmpty()) item(key = "others") { Text(L("All chats"), Modifier.padding(start = 18.dp, top = 10.dp, bottom = 2.dp), color = Grey, fontSize = 13.sp) }
            }
            items(rest, key = { it.key }) { person(it) }
            if (list.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { Text(L("No chats"), color = Grey) } }
        }
        if (items.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items.toList()) { u ->
                Box(Modifier.size(74.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E))) {
                    val type = remember(u) { ctx.contentResolver.getType(u).orEmpty() }
                    if (type.startsWith("image/") || type.startsWith("video/")) AsyncImage(u, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Description, null, tint = Color.White)
                        Text(remember(u) { displayName(ctx, u) }, color = Grey, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                    Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f)).clickable { items.remove(u) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Close, L("Remove"), Modifier.size(14.dp), tint = Color.White)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
            TextField(note, { note = it }, Modifier.weight(1f), placeholder = { Text(if (items.isEmpty()) L("Message") else L("Add a caption")) }, maxLines = 4, shape = RoundedCornerShape(22.dp),
                colors = TextFieldDefaults.colors(focusedContainerColor = Color(0xFF1C1C1E), unfocusedContainerColor = Color(0xFF1C1C1E), focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedTextColor = Color.White, unfocusedTextColor = Color.White))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(56.dp).clip(CircleShape).background(if (ready) Color.White else Color(0xFF2A2A2A)).clickable(enabled = ready) { send() }, contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.Send, L("Send"), Modifier.size(28.dp), tint = if (ready) Color.Black else Grey)
            }
        }
    }
}

/** Sends what was shared to every chat that was marked; it goes on when the screen is left. */
private object ShareSend {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    fun run(uris: List<android.net.Uri>, note: String, to: List<String>) = scope.launch {
        val ctx = Engine.appContext()
        var failed = false
        for (key in to.map { Store.sendTarget(it) }) {
            val net = Store.account(key.substringBefore('|'))?.network
            if (uris.isEmpty()) Engine.send(key, note)
            for ((i, u) in uris.withIndex()) {
                val done = runCatching {
                    val name = displayName(ctx, u)
                    var mime = ctx.contentResolver.getType(u) ?: mimeOf(name)
                    val size = withContext(Dispatchers.IO) { Split.size(ctx, u) }
                    if (size > Split.limit(key)) {
                        if (net?.kind != Kind.NATIVE) error("too large")
                        Split.send(ctx, key, u, name, size).join()
                    } else {
                        var bytes = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(u)!!.use { it.readBytes() } }
                        var called = name
                        // WhatsApp pictures are JPEG
                        if (net == app.booper.data.Network.WHATSAPP && (mime == "image/heic" || mime == "image/heif")) withContext(Dispatchers.IO) { fromHeic(bytes) }?.let { bytes = it; mime = "image/jpeg"; called = name.substringBeforeLast('.') + ".jpg" }
                        Engine.sendFile(key, called, mime, bytes, if (i == 0) note else "")
                    }
                }.isSuccess
                if (!done) failed = true
                delay(200)
            }
            // a web page shows one chat at a time: the next may only open when this one has left
            delay(if (net?.kind == Kind.WEB) 6500L else 500L)
        }
        if (failed) Toast.makeText(ctx, L("Not sent"), Toast.LENGTH_LONG).show() else if (to.size > 1) Toast.makeText(ctx, L("Sent to %d chats").format(to.size), Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun Face(c: Chat, m: ChatMeta, size: Int) {
    val net = Store.account(c.accountId)?.network
    if (c.group && c.avatarSrc() == null) GroupHead(c.key, size.dp) else Avatar(c.avatarSrc(), c.name(), size.dp, net, m.locked, true, c.accountId)
}
