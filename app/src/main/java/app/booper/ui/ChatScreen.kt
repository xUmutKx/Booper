@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.booper.ui

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings as SysSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.FormatPaint
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowDown
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Reply
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import app.booper.data.ChatMeta
import app.booper.data.Media
import app.booper.data.Message
import app.booper.data.Prefs
import app.booper.data.Scheduled
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Notifier
import app.booper.service.ActionReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.util.UUID

private fun mediaModel(src: String): Any? = Engine.mediaFile(src) ?: src.takeIf { it.startsWith("http") }

@Composable
fun ChatScreen(key: String) {
    val chat = Store.chat(key)
    val acc = Store.account(key.substringBefore('|'))
    val msgsAll by Store.messages.collectAsState()
    val metaAll by Store.meta.collectAsState()
    val s by Prefs.s.collectAsState()
    val mv by Engine.mediaVersion.collectAsState()
    val m = metaAll[key] ?: ChatMeta()
    val msgs = msgsAll[key].orEmpty()
    var text by remember { mutableStateOf("") }
    var attach by remember { mutableStateOf(false) }
    var schedule by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Message?>(null) }
    var reply by remember { mutableStateOf<Message?>(null) }
    var search by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val firstUnreadIdx = remember(key) { chat?.unread ?: 0 }

    DisposableEffect(key) {
        Engine.visibleChat = key
        Engine.openChat(key)
        Notifier.cancel(key)
        Store.editMeta(key) { it.copy(markedUnread = false) }
        onDispose {
            Engine.visibleChat = null
            Store.editMeta(key) { it.copy(lastSeenMsg = Store.messages.value[key]?.lastOrNull()?.id ?: it.lastSeenMsg) }
            Engine.closeChat(key)
        }
    }
    LaunchedEffect(msgs.size) { if (list.firstVisibleItemIndex < 3) list.animateScrollToItem(0) }
    LaunchedEffect(list.canScrollForward, msgs.size) { if (!list.canScrollForward && msgs.isNotEmpty()) Engine.loadMore(key) }

    fun sendBytes(uri: Uri) = scope.launch {
        val cr = ctx.contentResolver
        val mime = cr.getType(uri) ?: "application/octet-stream"
        val bytes = withContext(Dispatchers.IO) { cr.openInputStream(uri)?.use { it.readBytes() } } ?: return@launch
        if (bytes.size > 60 * 1024 * 1024) { Toast.makeText(ctx, "Dosya çok büyük (60 MB sınırı)", Toast.LENGTH_SHORT).show(); return@launch }
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        Engine.sendFile(key, name, mime, bytes, text); text = ""
    }
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) sendBytes(u) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) sendBytes(u) }

    fun send() {
        val t = text.trim(); if (t.isEmpty()) return
        Engine.send(key, if (reply != null) "> ${reply!!.text.take(80)}\n$t" else t)
        text = ""; reply = null
        if (s.archiveInComposer) {} // handled by explicit button
    }

    val wall = if (s.chatWallpaper != 0L) s.chatWallpaper.color() else MaterialTheme.colorScheme.background
    Column(Modifier.fillMaxSize().background(wall).statusBarsPadding().imePadding()) {
        // top bar
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            if (search != null) {
                TextField(search!!, { search = it }, Modifier.weight(1f), placeholder = { Text("Sohbette ara") }, singleLine = true,
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent))
                IconButton({ search = null }) { Icon(Icons.Outlined.Close, null) }
            } else {
                Row(Modifier.weight(1f).clickable { Nav.push(Screen.ChatInfo(key)) }, verticalAlignment = Alignment.CenterVertically) {
                    Avatar(chat?.avatar, chat?.title ?: "", 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(chat?.title ?: "Sohbet", fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(acc?.name ?: "", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton({ Engine.call(key); Nav.push(Screen.Web(key.substringBefore('|'))) }) { Icon(Icons.Outlined.Call, null) }
                IconButton({ Nav.push(Screen.ChatInfo(key)) }) { Icon(Icons.Outlined.Info, null) }
            }
        }
        val shown = if (search.isNullOrBlank()) msgs else msgs.filter { it.text.contains(search!!, true) }
        val rev = shown.asReversed()
        val newIdx = if (firstUnreadIdx > 0) firstUnreadIdx - 1 else -1
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, reverseLayout = true, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
            itemsIndexed(rev, key = { i, x -> x.id + "#" + i }) { i, msg ->
                val prev = rev.getOrNull(i + 1)
                Bubble(msg, m, s.obscureAll, prev?.out == msg.out && prev.sender == msg.sender, chat?.group == true || msg.sender.isNotBlank() && !msg.out && msgs.map { it.sender }.distinct().size > 2,
                    bookmarked = msg.id in m.bookmarks, onLong = { selected = msg }, mv = mv)
                if (i == newIdx) NewDivider()
            }
            if (msgs.isEmpty()) item {
                Text(if (acc?.loggedIn == true) "Mesajlar yükleniyor…" else "Hesap bağlı değil", Modifier.fillMaxWidth().padding(40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        reply?.let { r ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Reply, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(r.text, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton({ reply = null }, Modifier.size(28.dp)) { Icon(Icons.Outlined.Close, null) }
            }
        }
        // composer
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(if (attach) Color.White else Color.Transparent).clickable { attach = !attach }, contentAlignment = Alignment.Center) {
                Icon(if (attach) Icons.Outlined.Close else Icons.Outlined.Add, null, Modifier.size(30.dp), tint = if (attach) Color.Black else MaterialTheme.colorScheme.onSurface)
            }
            TextField(text, { text = it }, Modifier.weight(1f).heightIn(max = 160.dp), placeholder = { Text("${acc?.network?.title ?: ""} mesajı gönder", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
                singleLine = false, maxLines = 6,
                keyboardOptions = KeyboardOptions(imeAction = if (s.enterToSend) ImeAction.Send else ImeAction.Default),
                keyboardActions = KeyboardActions(onSend = { send() }))
            if (text.isBlank()) {
                IconButton({ Toast.makeText(ctx, "Sesli mesaj: yol haritasında (web kaydedici köprüsü)", Toast.LENGTH_SHORT).show() }) { Icon(Icons.Outlined.Mic, null, Modifier.size(28.dp)) }
                if (s.archiveInComposer) IconButton({ Store.editMeta(key) { it.copy(archived = true) }; Nav.pop() }) { Icon(Icons.Outlined.Archive, null) }
            } else {
                IconButton({ schedule = true }) { Icon(Icons.Outlined.Update, "Sonra gönder", Modifier.size(26.dp)) }
                IconButton({ send() }) { Icon(Icons.AutoMirrored.Outlined.Send, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary) }
            }
        }
        if (attach) LazyRow(Modifier.navigationBarsPadding().padding(bottom = 12.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            item { AttachBtn(Icons.Outlined.PhotoLibrary, "Galeri") { attach = false; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) } }
            item { AttachBtn(Icons.Outlined.Folder, "Dosyalar") { attach = false; pickFile.launch(arrayOf("*/*")) } }
            item { AttachBtn(Icons.Outlined.EmojiEmotions, "Emoji") { text += "😊" } }
            item { AttachBtn(Icons.Outlined.OpenInBrowser, "Web'de aç") { attach = false; Nav.push(Screen.Web(key.substringBefore('|'))) } }
        }
    }

    selected?.let { msg ->
        val clip = LocalClipboardManager.current
        ModalBottomSheet({ selected = null }) {
            Column(Modifier.padding(bottom = 24.dp)) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    listOf("❤️", "😂", "👍", "😮", "😢", "🙏", "🔥").forEach { e ->
                        Text(e, fontSize = 30.sp, modifier = Modifier.clickable { Engine.react(key, msg.id, e); selected = null })
                    }
                }
                MenuRow(Icons.Outlined.Reply, "Yanıtla") { reply = msg; selected = null }
                MenuRow(Icons.Outlined.ContentCopy, "Kopyala") { clip.setText(AnnotatedString(msg.text)); selected = null }
                MenuRow(if (msg.id in m.bookmarks) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, if (msg.id in m.bookmarks) "Yer iminden çıkar" else "Yer imi ekle") {
                    Store.editMeta(key) { if (msg.id in it.bookmarks) it.copy(bookmarks = it.bookmarks - msg.id) else it.copy(bookmarks = it.bookmarks + msg.id) }; selected = null
                }
                MenuRow(Icons.Outlined.Share, "Paylaş") { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg.text), null)); selected = null }
            }
        }
    }
    if (schedule) TimePickDialog("Sonra gönder", { schedule = false }) { t ->
        val sc = Scheduled(UUID.randomUUID().toString().take(8), key, text.trim(), t)
        Store.schedule(sc); Notifier.alarm(t, ActionReceiver.SEND_LATER, sc.id, sc.id.hashCode()); text = ""
        Toast.makeText(ctx, "Zamanlandı", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun AttachBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(34.dp)); Spacer(Modifier.height(6.dp)); Text(label, fontSize = 16.sp)
    }
}

@Composable
private fun NewDivider() {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
        Text("Yeni", Modifier.padding(horizontal = 14.dp), fontWeight = FontWeight.Bold)
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun Bubble(msg: Message, m: ChatMeta, obscureAll: Boolean, grouped: Boolean, showSender: Boolean, bookmarked: Boolean, onLong: () -> Unit, mv: Int) {
    val s = Prefs.v
    val hap = LocalHapticFeedback.current
    val bg = if (msg.out) (if (m.bubbleColor != 0L) m.bubbleColor else s.bubbleOut).color() else s.bubbleIn.color()
    val fg = if (msg.out) s.bubbleOutText.color() else s.bubbleInText.color()
    val r = s.bubbleRadius.dp
    val obscure = obscureAll || m.obscure
    var reveal by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = if (grouped) 3.dp else 10.dp), horizontalAlignment = if (msg.out) Alignment.End else Alignment.Start) {
        if (showSender && !grouped && msg.sender.isNotBlank()) Text(msg.sender, fontSize = 13.sp, color = palette[(msg.sender.hashCode() and 0x7fffffff) % palette.size], modifier = Modifier.padding(start = 14.dp, bottom = 2.dp))
        if (msg.quoted.isNotBlank()) Text(msg.quoted, fontSize = 13.sp, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp))
        msg.media.forEach { md ->
            val model = mediaModel(md.src)
            Box(Modifier.padding(vertical = 2.dp).widthIn(max = 290.dp).clip(RoundedCornerShape(r))
                .combinedClickable(onClick = { if (obscure && !reveal) { reveal = true } else { Nav.push(Screen.MediaView(md.src)) } }, onLongClick = onLong)) {
                if (model != null && mv >= 0) AsyncImage(model, null, Modifier.widthIn(max = 290.dp).heightIn(max = if (md.type == "sticker") 160.dp else 420.dp)
                    .let { if (obscure && !reveal && Build.VERSION.SDK_INT >= 31) it.blur(24.dp) else it }, contentScale = ContentScale.Fit)
                else Box(Modifier.size(220.dp, 160.dp).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Text(if (md.type == "video") "🎬" else "🖼️", fontSize = 32.sp) }
            }
        }
        if (msg.text.isNotBlank()) {
            Box(Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(r)).background(bg)
                .combinedClickable(onClick = { if (obscure) reveal = !reveal }, onLongClick = { if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); onLong() })
                .padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(msg.text, color = fg, fontSize = 18.sp, modifier = if (obscure && !reveal && Build.VERSION.SDK_INT >= 31) Modifier.blur(8.dp) else Modifier)
            }
        }
        Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (bookmarked) Icon(Icons.Outlined.Bookmark, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
            if (msg.reactions.isNotBlank()) Text(msg.reactions, fontSize = 14.sp, modifier = Modifier.padding(end = 6.dp))
            if (!grouped && msg.time.isNotBlank()) Text(msg.time, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ChatInfoScreen(key: String) {
    val c = Store.chat(key)
    val acc = Store.account(key.substringBefore('|'))
    val metaAll by Store.meta.collectAsState()
    val m = metaAll[key] ?: ChatMeta()
    val ctx = LocalContext.current
    var dlg by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally, contentPadding = PaddingValues(bottom = 40.dp)) {
        item { Row(Modifier.fillMaxWidth().padding(8.dp)) { IconButton({ Nav.pop() }) { Icon(Icons.Outlined.Close, null) } } }
        item {
            Avatar(c?.avatar, c?.title ?: "", 110.dp, acc?.network)
            Spacer(Modifier.height(16.dp))
            Text(c?.title ?: "", fontSize = 34.sp)
            Text("${acc?.network?.title ?: ""} · ${acc?.name ?: ""}", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(vertical = 26.dp), horizontalArrangement = Arrangement.spacedBy(60.dp)) {
                Column(Modifier.clickable { Engine.call(key); Nav.push(Screen.Web(key.substringBefore('|'))) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.Call, null, Modifier.size(30.dp)); Spacer(Modifier.height(10.dp)); Text("Ara", fontSize = 18.sp)
                }
                Column(Modifier.clickable { Engine.openChat(key); Nav.push(Screen.Web(key.substringBefore('|'))) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.AccountCircle, null, Modifier.size(30.dp)); Spacer(Modifier.height(10.dp)); Text("Bilgi", fontSize = 18.sp)
                }
            }
        }
        item { MenuRow(Icons.Outlined.Search, "Arama & Medya") { Nav.pop() } }
        item { MenuRow(Icons.Outlined.Bookmark, "Yer imleri", sub = "${m.bookmarks.size} mesaj") { dlg = "bm" } }
        item { MenuRow(if (m.muted) Icons.Outlined.Notifications else Icons.Outlined.NotificationsOff, if (m.muted) "Sesi aç" else "Sessize al") { Store.editMeta(key) { it.copy(muted = !it.muted) } } }
        item { MenuRow(Icons.Outlined.Bedtime, if (m.snoozeUntil > System.currentTimeMillis()) "Ertelemeyi kaldır" else "Ertele") {
            if (m.snoozeUntil > System.currentTimeMillis()) Store.editMeta(key) { it.copy(snoozeUntil = 0) } else { dlg = "snooze" } } }
        item { MenuRow(Icons.Outlined.AccessTime, if (m.reminderAt > 0) "Hatırlatıcıyı kaldır" else "Hatırlat") {
            if (m.reminderAt > 0) Store.editMeta(key) { it.copy(reminderAt = 0) } else { dlg = "remind" } } }
        item { MenuRow(Icons.Outlined.FormatPaint, "Görünüm", sub = "Bu sohbetin baloncuk rengi") { dlg = "color" } }
        item { MenuRow(Icons.AutoMirrored.Outlined.Label, "Etiketler") { dlg = "labels" } }
        item { MenuRow(Icons.Outlined.KeyboardDoubleArrowDown, if (m.lowPriority) "Düşük öncelikten çıkar" else "Düşük önceliğe taşı") { Store.editMeta(key) { it.copy(lowPriority = !it.lowPriority) } } }
        item { MenuRow(Icons.Outlined.Archive, if (m.archived) "Arşivden çıkar" else "Arşivle") { Store.editMeta(key) { it.copy(archived = !it.archived) } } }
        item { SwitchRow(Icons.Outlined.Lock, "Sohbet kilidi", "Açmak için biyometri", m.locked) { v -> Nav.auth("Sohbet kilidi") { Store.editMeta(key) { it.copy(locked = v) } } } }
        item { MenuRow(Icons.Outlined.Notifications, "Sistem bildirim ayarları") {
            ctx.startActivity(Intent(SysSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName)
                .putExtra(SysSettings.EXTRA_CHANNEL_ID, Notifier.CH_MSG))
        } }
        item { SwitchRow(Icons.Outlined.VisibilityOff, "Mesajları gizle", "Dokununca görünür", m.obscure) { v -> Store.editMeta(key) { it.copy(obscure = v) } } }
        item { MenuRow(Icons.Outlined.OpenInBrowser, "Web istemcisinde aç") { Engine.openChat(key); Nav.push(Screen.Web(key.substringBefore('|'))) } }
    }
    when (dlg) {
        "snooze" -> TimePickDialog("Ertele", { dlg = "" }) { t -> Store.editMeta(key) { it.copy(snoozeUntil = t) } }
        "remind" -> TimePickDialog("Hatırlat", { dlg = "" }) { t -> Store.editMeta(key) { it.copy(reminderAt = t) }; Notifier.alarm(t, ActionReceiver.REMIND, key, key.hashCode() + 11) }
        "labels" -> LabelPicker(key) { dlg = "" }
        "color" -> ColorPickDialog("Baloncuk rengi", m.bubbleColor, { dlg = "" }) { c -> Store.editMeta(key) { it.copy(bubbleColor = c) } }
        "bm" -> AlertDialog(onDismissRequest = { dlg = "" }, confirmButton = { TextButton({ dlg = "" }) { Text("Kapat") } }, title = { Text("Yer imleri") }, text = {
            val ms = Store.messages.value[key].orEmpty().filter { it.id in m.bookmarks }
            LazyColumn { items(ms) { Text(it.text.ifBlank { "🖼️" }, Modifier.padding(vertical = 8.dp)) }; if (ms.isEmpty()) item { Text("Yer imi yok") } }
        })
    }
}

val swatches = listOf(0xFF1C1C1E, 0xFF2E5BFF, 0xFF4B6BFF, 0xFF0B84FF, 0xFF16C47F, 0xFF25D366, 0xFF9B4DFF, 0xFFE1306C,
    0xFFFF2D55, 0xFFFF7A1A, 0xFFF2B705, 0xFF2EC4B6, 0xFF3A3A3C, 0xFF000000, 0xFFFFFFFF, 0xFF5E5CE6)

@Composable
fun ColorPickDialog(title: String, current: Long, onDismiss: () -> Unit, allowReset: Boolean = true, onPick: (Long) -> Unit) {
    var hex by remember { mutableStateOf(if (current != 0L) "%08X".format(current) else "") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        confirmButton = { TextButton({ hex.toLongOrNull(16)?.let { onPick(if (hex.length <= 6) it or 0xFF000000 else it) }; onDismiss() }) { Text("Uygula") } },
        dismissButton = { if (allowReset) TextButton({ onPick(0); onDismiss() }) { Text("Varsayılan") } },
        text = {
            Column {
                swatches.chunked(8).forEach { row ->
                    Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { c -> Box(Modifier.size(30.dp).clip(CircleShape).background(c.color()).clickable { onPick(c); onDismiss() }) }
                    }
                }
                TextField(hex, { hex = it.uppercase().filter { ch -> ch.isDigit() || ch in 'A'..'F' }.take(8) }, label = { Text("HEX (RRGGBB)") }, singleLine = true)
            }
        })
}

@Composable
fun MediaViewer(src: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(mediaModel(src), null, Modifier.fillMaxSize().pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ -> scale = (scale * zoom).coerceIn(1f, 6f); off = if (scale == 1f) Offset.Zero else off + pan }
        }.graphicsLayer(scaleX = scale, scaleY = scale, translationX = off.x, translationY = off.y), contentScale = ContentScale.Fit)
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton({ scope.launch { localCopy(ctx, src)?.let { share(ctx, it) } } }) { Icon(Icons.Outlined.Share, null, tint = Color.White) }
            IconButton({ scope.launch { val f = localCopy(ctx, src); val ok = f != null && saveToGallery(ctx, f); Toast.makeText(ctx, if (ok) "Galeriye kaydedildi" else "Kaydedilemedi", Toast.LENGTH_SHORT).show() } }) {
                Icon(Icons.Outlined.Download, null, tint = Color.White)
            }
        }
    }
}

private suspend fun localCopy(ctx: Context, src: String): File? = withContext(Dispatchers.IO) {
    Engine.mediaFile(src) ?: runCatching {
        val f = File(Engine.mediaDir(), Engine.hash(src) + ".bin"); if (!f.exists()) URL(src).openStream().use { i -> f.outputStream().use { i.copyTo(it) } }; f
    }.getOrNull()
}

private fun share(ctx: Context, f: File) {
    val uri = FileProvider.getUriForFile(ctx, "app.booper.files", f)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, uri)
        .also { it.clipData = ClipData.newRawUri("", uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}

private suspend fun saveToGallery(ctx: Context, f: File): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Booper_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Booper")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)!!
        ctx.contentResolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
        true
    }.getOrDefault(false)
}

@Composable
fun SendLaterScreen() {
    val sched by Store.scheduled.collectAsState()
    SubPage("Sonra Gönder") {
        if (sched.isEmpty()) item { Text("Zamanlanmış mesaj yok. Sohbette metin yazıp ⏱ simgesine bas.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(sched, key = { it.id }) { sc ->
            MenuRow(Icons.Outlined.Update, sc.text, sub = "${Store.chat(sc.chatKey)?.title ?: "?"} · ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(sc.at))}",
                trailing = { IconButton({ Store.unschedule(sc.id) }) { Icon(Icons.Outlined.Delete, null) } }) { Nav.openChat(sc.chatKey) }
        }
    }
}
