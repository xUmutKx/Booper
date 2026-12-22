package app.booper.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Chat
import app.booper.data.Message
import app.booper.data.Network
import app.booper.data.Store
import app.booper.data.Timeline
import app.booper.engine.Contacts
import app.booper.engine.Engine
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val anyLink = Regex("""(https?://|www\.)\S+""")

/** "Search & Media": everything of a chat, searchable: photos and videos, files, links, voice messages, text. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatMediaScreen(key: String) {
    val all by Store.messages.collectAsState()
    val mv by Engine.mediaVersion.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var q by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val links = Store.linked(key)
    val lists = links.map { it to all[it].orEmpty() }
    val merged = remember(lists.map { it.second }) { Timeline.merge(lists) }
    val msgs = merged.first.asReversed()
    fun match(m: Message, extra: String = "") = q.isBlank() || m.text.contains(q, true) || m.sender.contains(q, true) || extra.contains(q, true)
    fun source(m: Message) = merged.second[m.id] ?: key
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            OutlinedTextField(q, { q = it }, Modifier.weight(1f).padding(end = 10.dp), placeholder = { Text(L("Search in chat")) }, singleLine = true, shape = RoundedCornerShape(24.dp))
        }
        Row(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(L("Media"), L("Files"), L("Links"), L("Voice"), L("Messages")).forEachIndexed { i, n -> FilterChip(tab == i, { tab = i }, { Text(n, fontSize = 12.sp) }) }
        }
        if (tab == 0) {
            val media = msgs.flatMap { m -> m.media.filter { (it.type == "image" || it.type == "video") && match(m) }.map { m to it } }
            if (media.isEmpty()) Empty()
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(media.size) { i ->
                    val (_, md) = media[i]
                    val src = md.src.substringBefore("#v=")
                    val model: Any? = if (mv >= 0) Engine.mediaFile(src) ?: src.takeIf { it.startsWith("http") } else null
                    Box(Modifier.aspectRatio(1f).background(Color(0xFF111111)).clickable { openChatMedia(key, md.src) }, contentAlignment = Alignment.Center) {
                        if (model != null) AsyncImage(model, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(Icons.Outlined.Download, null, tint = Color.Gray)
                        if (md.type == "video") Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
            }
        } else {
            val rows: List<Pair<Message, String>> = when (tab) {
                1 -> msgs.flatMap { m -> m.media.filter { it.type == "file" }.map { m to it.dur.substringBefore('|') } }
                2 -> msgs.flatMap { m -> anyLink.findAll(m.text).map { m to it.value }.toList() }
                3 -> msgs.filter { m -> m.media.any { it.type == "audio" } }.map { it to L("Voice message") }
                else -> if (q.isBlank()) emptyList() else msgs.filter { it.text.isNotBlank() }.map { it to it.text }
            }.filter { match(it.first, it.second) }
            if (rows.isEmpty()) Empty(if (tab == 4 && q.isBlank()) L("Type to search messages") else L("Nothing here"))
            LazyColumn(Modifier.fillMaxSize()) {
                items(rows) { (m, label) ->
                    Row(Modifier.fillMaxWidth().combinedClickable(onClick = {
                        when (tab) {
                            1 -> scope.launch {
                                val md = m.media.first { it.type == "file" }
                                val f = Engine.mediaFile(md.src)
                                if (f == null) { Native.downloadMedia(source(m), md.src); Toast.makeText(ctx, L("Downloading…"), Toast.LENGTH_SHORT).show() }
                                else openFile(ctx, f, label.ifBlank { "file" })
                            }
                            2 -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (label.startsWith("http")) label else "https://$label"))) }
                            3 -> scope.launch { val md = m.media.first { it.type == "audio" }; Engine.mediaFile(md.src)?.let { Voice.toggle(m.id, it) } ?: Native.downloadMedia(source(m), md.src) }
                            else -> {}
                        }
                    }, onLongClick = { if (m.media.isNotEmpty()) scope.launch { saveMessageMedia(ctx, source(m), m) } }).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(label, fontSize = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(listOf(if (m.out) L("You") else m.sender, m.date, m.time).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (m.media.isNotEmpty()) IconButton({ scope.launch { saveMessageMedia(ctx, source(m), m) } }) { Icon(Icons.Outlined.Download, L("Download")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Empty(text: String = L("Nothing here")) {
    Text(text, Modifier.fillMaxWidth().padding(40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

/** Tapping a name or picture: the person's info page, or a small profile when there is no chat with them yet. */
fun openPerson(accId: String, name: String, id: String = "", phone: String = "", group: String = "", admin: Boolean = false, iAmAdmin: Boolean = false) {
    val digits = (phone.ifBlank { name.takeIf { n -> n.none { it.isLetter() } }.orEmpty() }).filter { it.isDigit() }
    val chat = Store.chats.value[accId].orEmpty().firstOrNull { c ->
        !c.group && (c.id == id || (digits.length >= 10 && c.id.substringBefore('@').endsWith(digits.takeLast(10))) || Contacts.name(c.title) == Contacts.name(name))
    }
    if (chat != null && !iAmAdmin) Nav.push(Screen.ChatInfo(chat.key))
    else Nav.push(Screen.Person(accId, name, id, digits, group, admin, iAmAdmin, chat?.key.orEmpty()))
}

@Composable
fun PersonScreen(p: Screen.Person) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val acc = Store.account(p.accId)
    val chat = p.chatKey.takeIf { it.isNotBlank() }?.let { Store.chat(it) }
    fun admin(action: String) = scope.launch {
        withContext(Dispatchers.IO) { runCatching { Native.groupAction(p.group, action, p.id) } }
            .onSuccess { Nav.pop() }.onFailure { Toast.makeText(ctx, L("Failed") + ": " + (it.message ?: ""), Toast.LENGTH_LONG).show() }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(4.dp)) { IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) } }
        // group members that WhatsApp shows by a hidden id: look up the real number
        var phone by remember(p) { mutableStateOf(p.phone) }
        LaunchedEffect(p) { if (phone.isBlank() && acc?.network == Network.WHATSAPP) withContext(Dispatchers.IO) { Native.lidPhone(p.accId, p.id) }.takeIf { it.length >= 8 }?.let { phone = it } }
        val pic = chat?.avatarSrc() ?: Native.senderAvatars[p.name]
        Box(Modifier.clip(androidx.compose.foundation.shape.CircleShape).clickable { pic?.let { Nav.push(Screen.MediaView(it)) } }) { Avatar(pic, p.name, 96.dp, badge = false) }
        Spacer(Modifier.height(14.dp))
        Text(p.name, fontSize = 22.sp)
        Text(acc?.network?.title.orEmpty() + if (acc != null) " · " + acc.name else "", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (phone.isNotBlank()) Text("+" + phone, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        val cid = chat?.id ?: if (acc?.network == Network.WHATSAPP && phone.length >= 10) phone + "@s.whatsapp.net" else p.id
        if (cid.isNotBlank()) MenuRow(Icons.Outlined.Mail, L("Message")) {
            val k = "${p.accId}|$cid"
            if (Store.chat(k) == null) Store.addChat(Chat(p.accId, cid, p.name, "", "", 0, null, false, false, System.currentTimeMillis()))
            Nav.openChat(k)
        }
        if (phone.isNotBlank()) {
            MenuRow(Icons.Outlined.Call, L("Call")) { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+" + phone))) } }
            MenuRow(Icons.Outlined.ContentCopy, L("Copy number")) { clip.setText(AnnotatedString("+" + phone)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show() }
            if (Contacts.name("+" + phone) == Contacts.fmt("+" + phone)) MenuRow(Icons.Outlined.PersonAdd, L("Add to contacts"), sub = "+" + phone) {
                val i = Intent(Intent.ACTION_INSERT_OR_EDIT).setType(android.provider.ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                    .putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, "+" + phone)
                p.name.takeIf { n -> n.any { it.isLetter() } }?.let { i.putExtra(android.provider.ContactsContract.Intents.Insert.NAME, it) }
                runCatching { ctx.startActivity(i) }
            }
        } else Text(L("Number not available"), Modifier.padding(top = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (p.iAmAdmin && p.id.isNotBlank()) {
            MenuRow(Icons.Outlined.Shield, if (p.admin) L("Dismiss as admin") else L("Make group admin")) { admin(if (p.admin) "demote" else "promote") }
            MenuRow(Icons.Outlined.PersonRemove, L("Remove from group")) { admin("remove") }
        }
        if (chat != null) MenuRow(Icons.Outlined.Description, L("Chat info")) { Nav.push(Screen.ChatInfo(chat.key)) }
    }
}

/** "Media visibility": downloaded photos, videos and files of the chat are also put where the gallery sees them. */
fun exportChatMedia(ctx: android.content.Context, key: String) {
    val sp = ctx.getSharedPreferences("exported", 0)
    val done = sp.getStringSet(key, emptySet()).orEmpty().toMutableSet()
    var changed = false
    Store.linked(key).flatMap { Store.messages.value[it].orEmpty() }.forEach { m ->
        m.media.filter { it.type == "image" || it.type == "video" || it.type == "file" }.forEach { md ->
            if (m.out || md.src in done) return@forEach
            val f = Engine.mediaFile(if (md.type == "video") md.src.substringBefore("#v=").replace(".thumb.jpg", ".mp4") else md.src) ?: return@forEach
            val name = if (md.type == "file") md.dur.substringBefore('|').ifBlank { "file" } else "Booper_${m.ts}_${done.size}." + if (md.type == "video") "mp4" else "jpg"
            if (saveFile(ctx, f, name, mimeOf(name))) { done.add(md.src); changed = true }
        }
    }
    if (changed) sp.edit().putStringSet(key, done).apply()
}
