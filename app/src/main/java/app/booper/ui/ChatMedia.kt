package app.booper.ui

import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Image
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.outlined.Search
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val anyLink = Regex("""(https?://|www\.)\S+""")

/** What the next opening of "Search & Media" starts with: the messages of one person. */
internal object ChatFind { var sender = "" }

private val asking = Regex("""\?|(?<![\p{L}])(mi|mı|mu|mü|misin|mısın|musun|müsün|miyiz|mıyız|değil mi)(?![\p{L}])""", RegexOption.IGNORE_CASE)
private fun isEmojiText(t: String) = t.isNotBlank() && t.none { it.isLetterOrDigit() } && t.codePoints().anyMatch { it >= 0x2190 }

/** "Search & Media": everything of a chat, searchable: photos and videos, files, links, voice messages, text. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatMediaScreen(key: String) {
    val all by Store.messages.collectAsState()
    val mv by Engine.mediaVersion.collectAsState()
    val preset = remember { ChatFind.sender.also { ChatFind.sender = "" } }
    var tab by remember { mutableIntStateOf(if (preset.isNotEmpty()) 4 else 0) }
    var q by remember { mutableStateOf("") }
    // filters chosen from the tags under the search field
    var by by remember { mutableStateOf(preset) }
    var only by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val links = Store.linked(key)
    val lists = links.map { it to all[it].orEmpty() }
    val merged = remember(lists.map { it.second }) { Timeline.merge(lists) }
    val msgs = merged.first.asReversed()
    // which days, and which kind of file
    var span by remember { mutableIntStateOf(0) }
    var from by remember { mutableStateOf(0L) }
    var until by remember { mutableStateOf(Long.MAX_VALUE) }
    var kind by remember { mutableIntStateOf(0) }
    var fetching by remember { mutableStateOf(false) }
    var dayFor by remember { mutableStateOf<Triple<String, java.util.Calendar, (java.util.Calendar) -> Unit>?>(null) }
    dayFor?.let { a -> androidx.compose.runtime.key(a) { DayDialog(a.first, a.second, { dayFor = null }) { d -> dayFor = null; a.third(d) } } }
    fun chooseSpan(i: Int) {
        val c = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
        fun pick(title: String, start: java.util.Calendar, done: (java.util.Calendar) -> Unit) { dayFor = Triple(title, start, done) }
        when (i) {
            0 -> { from = 0; until = Long.MAX_VALUE }
            1 -> { from = c.timeInMillis; until = Long.MAX_VALUE }
            2 -> { c.add(java.util.Calendar.DAY_OF_MONTH, -6); from = c.timeInMillis; until = Long.MAX_VALUE }
            3 -> { c.set(java.util.Calendar.DAY_OF_MONTH, 1); from = c.timeInMillis; until = Long.MAX_VALUE }
            4 -> { c.set(java.util.Calendar.DAY_OF_MONTH, 1); until = c.timeInMillis; c.add(java.util.Calendar.MONTH, -1); from = c.timeInMillis }
            5 -> { c.set(java.util.Calendar.DAY_OF_YEAR, 1); from = c.timeInMillis; until = Long.MAX_VALUE }
            else -> { pick(L("From"), c) { a -> pick(L("To"), a) { b -> b.add(java.util.Calendar.DAY_OF_MONTH, 1); from = minOf(a.timeInMillis, b.timeInMillis); until = maxOf(a.timeInMillis, b.timeInMillis); span = 6 } }; return }
        }
        span = i
    }
    fun day(m: Message): Long = if (m.ts > 0) m.ts else runCatching { java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.US).parse(m.date)?.time }.getOrNull() ?: 0L
    fun inSpan(m: Message) = span == 0 || day(m).let { it >= from && it < until }
    // a period that starts before the oldest message here: older ones are fetched until it is reached
    val have by rememberUpdatedState(merged.first)
    suspend fun older(): Boolean {
        val n = have.size
        links.forEach { Engine.loadMore(it) }
        for (i in 0 until 24) { kotlinx.coroutines.delay(250); if (have.size != n) return true }
        return false
    }
    LaunchedEffect(from) {
        if (from <= 0) return@LaunchedEffect
        fetching = true
        try { for (i in 0 until 20) { if ((have.firstOrNull()?.let { day(it) } ?: 0L) <= from || !older()) break } } finally { fetching = false }
    }
    fun match(m: Message, extra: String = "") = inSpan(m) && (by.isEmpty() || m.sender == by) && (when {
        only.isEmpty() -> true
        only == "questions" -> asking.containsMatchIn(m.text)
        only == "starred" -> links.any { m.id in Store.meta(it).bookmarks }
        else -> only in m.reactions
    }) && (q.isBlank() || m.text.contains(q, true) || m.sender.contains(q, true) || extra.contains(q, true))
    fun source(m: Message) = merged.second[m.id] ?: key
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            OutlinedTextField(q, { q = it }, Modifier.weight(1f).padding(end = 10.dp), placeholder = { Text(L("Search in chat")) }, singleLine = true, shape = RoundedCornerShape(24.dp))
        }
        // tags: what is filtering now, and what the typed word could filter by
        val tags = buildList<Pair<String, () -> Unit>> {
            val w = q.trim()
            if (w.length >= 2) {
                if (L("Questions").startsWith(w, true) || "questions".startsWith(w, true)) add(L("Questions") to { only = "questions"; q = ""; tab = 4 })
                if (L("Starred").startsWith(w, true) || "starred".startsWith(w, true)) add(L("Starred") to { only = "starred"; q = ""; tab = 4 })
                msgs.asSequence().map { it.sender }.filter { it.isNotBlank() && it.contains(w, true) }.distinct().take(3).forEach { n -> add(n to { by = n; q = ""; tab = 4 }) }
            }
            if (isEmojiText(w)) add(L("Reacted with") + " " + w to { only = w; q = ""; tab = 4 })
        }
        if (tags.isNotEmpty() || by.isNotEmpty() || only.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            @Composable fun tag(t: String, on: Boolean, go: () -> Unit) = Text(if (on) "$t  ×" else t, Modifier.clip(androidx.compose.foundation.shape.CircleShape)
                .background(if (on) Color.White else Color(0xFF1C1C1E)).clickable(onClick = go).padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 12.sp, color = if (on) Color.Black else Color.White, maxLines = 1)
            if (by.isNotEmpty()) tag(by, true) { by = "" }
            if (only.isNotEmpty()) tag(when (only) { "questions" -> L("Questions"); "starred" -> L("Starred"); else -> only }, true) { only = "" }
            tags.forEach { (t, go) -> tag(t, false, go) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(L("Media") to Icons.Outlined.Image, L("Files") to Icons.Outlined.Description, L("Links") to Icons.Outlined.Link, L("Voice") to Icons.Outlined.Mic,
                L("Messages") to Icons.Outlined.ChatBubbleOutline).forEachIndexed { i, (n, icon) -> FilterChip(tab == i, { tab = i }, { Icon(icon, n, Modifier.size(20.dp)) }) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(L("Any time"), L("Today"), L("Last 7 days"), L("This month"), L("Last month"), L("This year"), L("Pick dates")).forEachIndexed { i, n -> FilterChip(span == i, { chooseSpan(i) }, { Text(n, fontSize = 12.sp) }) }
        }
        if (span == 6) Text(java.text.DateFormat.getDateInstance().let { it.format(java.util.Date(from)) + " – " + it.format(java.util.Date(until - 1)) }, Modifier.padding(horizontal = 16.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (tab == 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(L("All"), "PDF", L("Documents"), L("Tables"), L("Archives"), L("Other")).forEachIndexed { i, n -> FilterChip(kind == i, { kind = i }, { Text(n, fontSize = 12.sp) }) }
        }
        Text(if (fetching) L("Fetching older messages…") else L("Search older messages"), Modifier.clickable(enabled = !fetching) {
            fetching = true
            scope.launch { val ok = older(); fetching = false; if (!ok) Toast.makeText(ctx, L("Nothing older came"), Toast.LENGTH_SHORT).show() }
        }.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
        if (tab == 0) {
            val media = msgs.flatMap { m -> m.media.filter { (it.type == "image" || it.type == "video") && match(m) }.map { m to it } }
            if (media.isEmpty()) Empty()
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(media.size) { i ->
                    val (_, md) = media[i]
                    val src = md.src.substringBefore("#v=")
                    val model: Any? = if (mv >= 0) Engine.mediaFile(src) ?: src.takeIf { it.startsWith("http") } else null
                    // a video without its still picture shows a frame of the video itself
                    val video = if (md.type == "video" && mv >= 0) Engine.mediaFile(src.replace(".thumb.jpg", ".mp4")) else null
                    Box(Modifier.aspectRatio(1f).background(Color(0xFF111111)).clickable { openChatMedia(key, md.src) }, contentAlignment = Alignment.Center) {
                        val file = model as? java.io.File ?: video
                        if (file != null) FileThumb(file)
                        else if (model != null) AsyncImage(model, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(Icons.Outlined.Download, null, tint = Color.Gray)
                        if (md.live()) LiveMark(Modifier.align(Alignment.TopEnd), 18.dp)
                        if (md.type == "video") Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
            }
        } else {
            val rows: List<Pair<Message, String>> = when (tab) {
                1 -> msgs.flatMap { m -> m.media.filter { it.type == "file" }.map { m to it.dur.substringBefore('|') } }.filter { kind == 0 || fileKind(it.second) == kind }
                2 -> msgs.flatMap { m -> anyLink.findAll(m.text).map { m to it.value }.toList() }
                3 -> msgs.filter { m -> m.media.any { it.type == "audio" } }.map { it to L("Voice message") }
                else -> if (q.isBlank() && by.isEmpty() && only.isEmpty()) emptyList() else msgs.filter { it.text.isNotBlank() }.map { it to it.text }
            }.filter { match(it.first, it.second) }
            if (rows.isEmpty()) Empty(if (tab == 4 && q.isBlank() && by.isEmpty() && only.isEmpty()) L("Type to search messages") else L("Nothing here"))
            LazyColumn(Modifier.fillMaxSize()) {
                items(rows) { (m, label) ->
                    Row(Modifier.fillMaxWidth().combinedClickable(onClick = {
                        when (tab) {
                            1 -> scope.launch {
                                val md = m.media.first { it.type == "file" }
                                val f = Engine.fullFile(md.src)
                                if (f == null) { Native.downloadMedia(source(m), md.src); Toast.makeText(ctx, L("Downloading…"), Toast.LENGTH_SHORT).show() }
                                else openFile(ctx, f, label.ifBlank { "file" })
                            }
                            2 -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (label.startsWith("http")) label else "https://$label"))) }
                            3 -> scope.launch { voiceFile(source(m), m.media.first { it.type == "audio" }.src)?.let { Voice.toggle(m.id, it) } ?: Toast.makeText(ctx, L("Download failed"), Toast.LENGTH_SHORT).show() }
                            else -> {}
                        }
                    }, onLongClick = { if (m.media.isNotEmpty()) feedScope.launch { saveMessageMedia(ctx, source(m), m) } }).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(label, fontSize = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(listOf(if (m.out) L("You") else m.sender, if (m.ts > 0) stamp(m.ts) else m.date.ifBlank { m.time }).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (m.media.isNotEmpty()) IconButton({ feedScope.launch { saveMessageMedia(ctx, source(m), m) } }) { Icon(Icons.Outlined.Download, L("Download")) }
                    }
                }
            }
        }
    }
}

/** 1 PDF, 2 documents, 3 tables, 4 archives, 5 anything else. */
internal fun fileKind(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
    "pdf" -> 1; "doc", "docx", "odt", "rtf", "txt", "md", "ppt", "pptx", "epub" -> 2; "xls", "xlsx", "csv", "ods" -> 3; "zip", "rar", "7z", "tar", "gz" -> 4; else -> 5
}

@Composable
private fun Empty(text: String = L("Nothing here")) {
    Text(text, Modifier.fillMaxWidth().padding(40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

/** Tapping a name or picture opens the person's full info page, also when there is no chat with them yet. */
fun openPerson(accId: String, name: String, id: String = "", phone: String = "", group: String = "", admin: Boolean = false, iAmAdmin: Boolean = false, msg: String = "") {
    var digits = (phone.ifBlank { name.takeIf { n -> n.none { it.isLetter() } }.orEmpty() }).filter { it.isDigit() }
    fun find(cid: String) = Store.chats.value[accId].orEmpty().firstOrNull { c ->
        !c.group && (c.id == cid || (digits.length >= 10 && c.id.substringBefore('@').endsWith(digits.takeLast(10))) || Contacts.name(c.title) == Contacts.name(name))
    }
    fun open(cid: String) {
        var chat = find(cid)
        val person = Screen.Person(accId, name, cid, digits, group, admin, iAmAdmin, chat?.key.orEmpty(), msg)
        // a hidden or locked chat does not give itself away here, and without an id there is nothing to open
        if (chat != null && Store.meta(chat.key).let { it.hidden || it.locked }) { Nav.push(person.copy(chatKey = "")); return }
        if (chat == null) {
            if (cid.isBlank()) { Nav.push(person); return }
            // kept out of the inbox (order below zero) until something is written there
            Store.addChat(Chat(accId, cid, name, "", "", 0, null, false, false, -1L))
            chat = Store.chat("$accId|$cid")
        }
        Nav.push(Screen.ChatInfo(chat?.key ?: "$accId|$cid", person))
    }
    val network = Store.account(accId)?.network
    if (find(id) != null) { open(id); return }
    CoroutineScope(Dispatchers.Main).launch {
        var cid = id
        if (network == Network.WHATSAPP || network == Network.TELEGRAM) withContext(Dispatchers.IO) {
            if (cid.isBlank() || digits.isBlank()) runCatching { org.json.JSONObject(Native.personCard(accId, group, msg, id, name)) }.getOrNull()?.let { o ->
                if (cid.isBlank()) cid = o.optString("id")
                if (digits.isBlank()) digits = o.optString("phone").filter { it.isDigit() }
            }
            if (network == Network.WHATSAPP && digits.isBlank() && cid.isNotBlank()) digits = runCatching { Native.lidPhone(accId, cid) }.getOrDefault("").filter { it.isDigit() }
        }
        open(if (network == Network.WHATSAPP && digits.length >= 10) "$digits@s.whatsapp.net" else cid)
    }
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
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(4.dp)) { IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) } }
        var phone by remember(p) { mutableStateOf(p.phone) }
        var card by remember(p) { mutableStateOf<org.json.JSONObject?>(null) }
        var looking by remember(p) { mutableStateOf(acc?.network == Network.WHATSAPP || acc?.network == Network.TELEGRAM) }
        LaunchedEffect(p) {
            if (looking) card = withContext(Dispatchers.IO) { runCatching { org.json.JSONObject(Native.personCard(p.accId, p.group, p.msg, p.id, p.name)) }.getOrNull() }
            card?.optString("phone")?.takeIf { it.length >= 8 }?.let { phone = it }
            // group members that WhatsApp shows by a hidden id: look up the real number
            if (phone.isBlank() && acc?.network == Network.WHATSAPP) withContext(Dispatchers.IO) { Native.lidPhone(p.accId, p.id) }.takeIf { it.length >= 8 }?.let { phone = it }
            looking = false
        }
        val small = MemberPics.byId[p.id] ?: chat?.avatarSrc() ?: Native.senderAvatars[p.name]
        val large = card?.optString("pic")?.takeIf { it.isNotBlank() }
        val pic = large ?: small
        Box(Modifier.clip(androidx.compose.foundation.shape.CircleShape).clickable { pic?.let { Nav.push(Screen.MediaView(it)) } }) {
            Avatar(small ?: large, p.name, 200.dp, badge = false)
            // the small picture is there at once, the sharp one lays itself over it
            if (large != null) (if (large.startsWith("http")) large else Engine.mediaFile(large))?.let { coil.compose.AsyncImage(it, null, Modifier.size(200.dp).clip(androidx.compose.foundation.shape.CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
        }
        Spacer(Modifier.height(14.dp))
        Text(p.name, fontSize = 22.sp)
        Text(acc?.network?.title.orEmpty() + if (acc != null) " · " + acc.name else "", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (phone.isNotBlank()) Text("+" + phone, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        card?.optString("about")?.takeIf { it.isNotBlank() }?.let { Text(it, Modifier.padding(start = 32.dp, end = 32.dp, top = 6.dp), fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        Spacer(Modifier.height(20.dp))
        val cid = chat?.id ?: card?.optString("id")?.takeIf { it.isNotBlank() } ?: if (acc?.network == Network.WHATSAPP && phone.length >= 10) phone + "@s.whatsapp.net" else p.id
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
        } else if (looking) androidx.compose.material3.CircularProgressIndicator(Modifier.padding(top = 8.dp).size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface)
        else if (acc?.network == Network.WHATSAPP) Text(L("Number not available"), Modifier.padding(top = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (p.iAmAdmin && p.id.isNotBlank()) {
            MenuRow(Icons.Outlined.Shield, if (p.admin) L("Dismiss as admin") else L("Make group admin")) { admin(if (p.admin) "demote" else "promote") }
            MenuRow(Icons.Outlined.PersonRemove, L("Remove from group")) { admin("remove") }
        }
        if (chat != null) MenuRow(Icons.Outlined.Description, L("Chat info")) { Nav.push(Screen.ChatInfo(chat.key)) }
        if (p.group.isNotBlank()) MenuRow(Icons.Outlined.Search, L("Their messages in this group")) { ChatFind.sender = p.name; Nav.push(Screen.ChatMedia(p.group)) }
    }
}

/** "Media visibility": downloaded photos, videos and files of the chat are also put where the gallery sees them. */
fun exportChatMedia(ctx: android.content.Context, key: String) {
    val sp = ctx.getSharedPreferences("exported", 0)
    val done = sp.getStringSet(key, emptySet()).orEmpty().toMutableSet()
    var changed = false
    Store.linked(key).flatMap { Store.messages.value[it].orEmpty() }.forEach { m ->
        m.media.filter { it.type == "image" || it.type == "video" || it.type == "file" }.forEach { md ->
            if (m.out || m.viewOnce || md.src in done) return@forEach
            val f = Engine.fullFile(if (md.type == "video") md.src.substringBefore("#v=").replace(".thumb.jpg", ".mp4") else md.src) ?: return@forEach
            val name = if (md.type == "file") md.dur.substringBefore('|').ifBlank { "file" } else "Booper_${m.ts}_${done.size}." + if (md.type == "video") "mp4" else "jpg"
            if (saveFile(ctx, f, name, mimeOf(name))) { done.add(md.src); changed = true }
        }
    }
    if (changed) sp.edit().putStringSet(key, done).apply()
}
