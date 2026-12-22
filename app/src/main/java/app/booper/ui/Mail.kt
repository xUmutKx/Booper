package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Drafts
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ReportGmailerrorred
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Outbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.engine.Engine
import app.booper.engine.ImapSession
import app.booper.engine.MailBody
import app.booper.engine.MailFolder
import app.booper.engine.MailHead
import app.booper.engine.MailSmtp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Direct IMAP/SMTP mail (Gmail with an app password, or any provider). Nothing goes through a server of ours. */
object MailStore {
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    var user: String get() = sp().getString("mailUser", "").orEmpty(); set(v) { sp().edit().putString("mailUser", v).apply() }
    var pass: String get() = app.booper.engine.Safe.unlock(sp().getString("mailPass", "").orEmpty()); set(v) { sp().edit().putString("mailPass", app.booper.engine.Safe.lock(v)).apply() }
    var imap: String get() = sp().getString("mailImap", "imap.gmail.com").orEmpty(); set(v) { sp().edit().putString("mailImap", v).apply() }
    var smtp: String get() = sp().getString("mailSmtp", "smtp.gmail.com").orEmpty(); set(v) { sp().edit().putString("mailSmtp", v).apply() }
    /** The editable bottom panel: folder names the user pinned. */
    var bar: List<String> get() = sp().getString("mailBar", "INBOX").orEmpty().split('\u0001').filter { it.isNotBlank() }; set(v) { sp().edit().putString("mailBar", v.joinToString("\u0001")).apply() }
    /** Start page of the mail service whose own site is used instead; "" for IMAP. */
    var web: String get() = sp().getString("mailWeb", "").orEmpty(); set(v) { sp().edit().putString("mailWeb", v).apply() }
    val configured get() = user.isNotBlank() && pass.isNotBlank()
    private var session: ImapSession? = null
    fun session(): ImapSession = session ?: ImapSession(imap, user, pass).also { session = it }
    fun reset() { session?.close(); session = null }
    /** Runs [f] on the shared connection, reconnecting once if it went stale. */
    suspend fun <T> run(f: (ImapSession) -> T): T = withContext(Dispatchers.IO) {
        val s = session()
        try { f(s) } catch (e: Exception) { runCatching { s.connect(); f(s) }.getOrElse { throw it } }
    }
    suspend fun <T> first(f: (ImapSession) -> T): T = withContext(Dispatchers.IO) { val s = session(); s.connect(); f(s) }
}

private fun folderIcon(f: MailFolder): ImageVector = when (f.use) {
    "Inbox" -> Icons.Outlined.Inbox; "Sent" -> Icons.AutoMirrored.Outlined.Send; "Trash" -> Icons.Outlined.Delete; "Junk" -> Icons.Outlined.ReportGmailerrorred
    "Drafts" -> Icons.Outlined.Drafts; "All" -> Icons.Outlined.Archive; "Flagged" -> Icons.Outlined.Star; else -> Icons.AutoMirrored.Outlined.Label
}

private fun folderTitle(f: MailFolder) = when (f.use) { "Inbox" -> L("Inbox"); "Sent" -> L("Sent"); "Trash" -> L("Trash"); "Junk" -> L("Spam"); "Drafts" -> L("Drafts"); "All" -> L("All mail"); "Flagged" -> L("Starred"); else -> f.name }

private fun mailTime(t: Long): String {
    if (t <= 0) return ""
    val now = System.currentTimeMillis()
    return if (now - t < 20 * 3600_000L) java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(t))
    else java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(t))
}

private val mailColors = listOf(0xFF8E8E93, 0xFF6F7BC9, 0xFF7FA6B6, 0xFFB07F5F, 0xFF6FA67F, 0xFFA86FA6)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MailScreen() {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(MailStore.configured) }
    var web by remember { mutableStateOf(MailStore.web) }
    if (web.isNotBlank()) { WebMailScreen(web) { MailStore.web = ""; web = "" }; return }
    if (!ready) { MailSetup({ MailStore.web = it; web = it }) { ready = true }; return }
    var folders by remember { mutableStateOf(listOf<MailFolder>()) }
    var folder by remember { mutableStateOf("INBOX") }
    val heads = remember { mutableStateListOf<MailHead>() }
    var low by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var more by remember { mutableStateOf(true) }
    var editBar by remember { mutableStateOf(false) }
    var barKeys by remember { mutableStateOf(MailStore.bar) }
    var menu by remember { mutableStateOf(false) }

    suspend fun load(reset: Boolean) {
        if (loading) return
        loading = true; err = ""
        runCatching { MailStore.run { it.page(folder, if (reset) 0 else low) } }.onSuccess { (l, lo) ->
            if (reset) heads.clear()
            heads.addAll(l.filter { n -> heads.none { it.uid == n.uid } }); low = lo; more = lo > 1
        }.onFailure { err = it.message ?: "Error" }
        loading = false
    }
    LaunchedEffect(Unit) {
        runCatching { MailStore.first { it.folders() } }.onSuccess { folders = it }.onFailure { err = it.message ?: "Error" }
        load(true)
    }
    LaunchedEffect(folder) { if (folders.isNotEmpty()) load(true) }
    val state = rememberLazyListState()
    LaunchedEffect(state, heads.size) { snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { if (more && heads.isNotEmpty() && it >= heads.size - 3) load(false) } }
    val cur = folders.firstOrNull { it.raw == folder }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
                Text(cur?.let { folderTitle(it) } ?: L("Inbox"), Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Medium)
                IconButton({ scope.launch { load(true) } }) { Icon(Icons.Outlined.Refresh, null) }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Outlined.Settings, null) }
                    androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                        androidx.compose.material3.DropdownMenuItem(text = { Text(MailStore.user) }, onClick = { menu = false })
                        androidx.compose.material3.DropdownMenuItem(text = { Text(L("Sign out")) }, onClick = { menu = false; MailStore.pass = ""; MailStore.reset(); ready = false })
                    }
                }
            }
            if (err.isNotBlank()) Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            LazyColumn(Modifier.weight(1f), state = state) {
                itemsIndexed(heads, key = { _, h -> folder + h.uid }) { _, h ->
                    Row(Modifier.fillMaxWidth().clickable {
                        if (h.unread) { val i = heads.indexOfFirst { it.uid == h.uid }; if (i >= 0) heads[i] = h.copy(unread = false) }
                        Nav.push(Screen.MailView(folder, h.uid, h.from, h.subject, h.date))
                    }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(46.dp).clip(CircleShape).background(Color(mailColors[(h.from.firstOrNull()?.code ?: 0) % mailColors.size])), contentAlignment = Alignment.Center) {
                            Text((h.from.firstOrNull { it.isLetterOrDigit() } ?: '?').uppercase(), color = Color.White, fontSize = 20.sp)
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(h.from, fontWeight = if (h.unread) FontWeight.Bold else FontWeight.Normal, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(h.subject, fontWeight = if (h.unread) FontWeight.SemiBold else FontWeight.Normal, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                color = if (h.unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(mailTime(h.date), fontSize = 12.sp, fontWeight = if (h.unread) FontWeight.Bold else FontWeight.Normal, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Icon(if (h.starred) Icons.Outlined.Star else Icons.Outlined.StarBorder, null, Modifier.padding(top = 8.dp).size(24.dp).clickable {
                                val i = heads.indexOfFirst { it.uid == h.uid }; if (i >= 0) heads[i] = h.copy(starred = !h.starred)
                                scope.launch { runCatching { MailStore.run { it.flag(folder, h.uid, "Flagged", !h.starred) } } }
                            }, tint = if (h.starred) Color(0xFFFFC107) else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (loading) item { Text("…", Modifier.fillMaxWidth().padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (!loading && heads.isEmpty() && err.isBlank()) item { Text(L("Nothing here"), Modifier.fillMaxWidth().padding(40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            // editable bottom panel: pinned folders / labels
            Row(Modifier.fillMaxWidth().background(Color(0xFF101010)).navigationBarsPadding().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                barKeys.mapNotNull { k -> folders.firstOrNull { it.raw == k } ?: if (k == "INBOX") MailFolder("INBOX", "Inbox", "Inbox") else null }.forEach { f ->
                    Row(Modifier.clip(RoundedCornerShape(18.dp)).background(if (folder == f.raw) Color(0xFF2B2B2E) else Color.Transparent)
                        .combinedClickable(onClick = { folder = f.raw }, onLongClick = { editBar = true }).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(folderIcon(f), null, Modifier.size(22.dp))
                        if (folder == f.raw) Text(folderTitle(f), Modifier.padding(start = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Icon(Icons.Outlined.Tune, null, Modifier.clip(CircleShape).clickable { editBar = true }.padding(10.dp).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 84.dp).navigationBarsPadding().clip(RoundedCornerShape(20.dp)).background(Color(0xFF2B2B2E))
            .clickable { Nav.push(Screen.MailCompose("", "", "", "")) }.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Edit, null); Text(L("Compose"), Modifier.padding(start = 10.dp), fontSize = 16.sp)
        }
    }
    if (editBar) AlertDialog(onDismissRequest = { editBar = false }, title = { Text(L("Edit bottom panel")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(L("Pick the folders and labels shown in the bottom bar."), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                (folders.ifEmpty { listOf(MailFolder("INBOX", "Inbox", "Inbox")) }).forEach { f ->
                    Row(Modifier.fillMaxWidth().clickable { barKeys = if (f.raw in barKeys) barKeys - f.raw else barKeys + f.raw }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(f.raw in barKeys, { barKeys = if (f.raw in barKeys) barKeys - f.raw else barKeys + f.raw })
                        Icon(folderIcon(f), null, Modifier.size(20.dp)); Text(folderTitle(f), Modifier.padding(start = 10.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton({ MailStore.bar = barKeys.ifEmpty { listOf("INBOX") }; barKeys = MailStore.bar; editBar = false }) { Text(L("Save")) } },
        dismissButton = { TextButton({ editBar = false }) { Text(L("Cancel")) } })
}

@Composable
private fun MailSetup(openWeb: (String) -> Unit, done: () -> Unit) {
    var user by remember { mutableStateOf(MailStore.user) }
    var pass by remember { mutableStateOf("") }
    var imap by remember { mutableStateOf(MailStore.imap) }
    var smtp by remember { mutableStateOf(MailStore.smtp) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var manual by remember { mutableStateOf(false) }
    // any domain: known providers first, then the public Thunderbird autoconfig database, then imap./smtp.<domain>
    LaunchedEffect(user) {
        val d = user.substringAfter('@', "").trim().lowercase()
        if (manual || !d.contains('.')) return@LaunchedEffect
        kotlinx.coroutines.delay(500)
        val r = withContext(kotlinx.coroutines.Dispatchers.IO) { mailAutoconfig(d) }
        imap = r.first; smtp = r.second
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }; Text(L("Mail"), fontSize = 22.sp, fontWeight = FontWeight.Medium) }
        Text(L("Sign in the usual way, no app password needed:"), Modifier.padding(top = 8.dp), fontWeight = FontWeight.SemiBold)
        webMails.forEach { (name, url) ->
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { openWeb(url) }.padding(14.dp)) { Text(name, fontSize = 16.sp) }
        }
        Text(L("School and work Google accounts: choose Gmail. Their own login page opens there."), Modifier.padding(top = 6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(L("Or with an app password"), Modifier.padding(top = 20.dp), fontWeight = FontWeight.SemiBold)
        Text(L("Gmail works without Google services: turn on 2-step verification, then create an app password at myaccount.google.com/apppasswords and paste it here. Booper talks to the mail server directly."),
            Modifier.padding(vertical = 12.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(user, { user = it }, label = { Text(L("E-mail")) }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(pass, { pass = it }, label = { Text(L("App password")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), visualTransformation = PasswordVisualTransformation())
        Text(L("Servers are found from your address. Edit only if needed:"), Modifier.padding(top = 10.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(imap, { imap = it; manual = true }, label = { Text("IMAP") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        OutlinedTextField(smtp, { smtp = it; manual = true }, label = { Text("SMTP") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        if (err.isNotBlank()) Text(err, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error)
        val dom = user.substringAfter('@', "").trim().lowercase()
        val microsoft = "office365" in imap || "outlook" in imap || (dom.isNotBlank() && listOf("outlook.", "hotmail.", "live.", "msn.").any { dom.startsWith(it) })
        val lctx = androidx.compose.ui.platform.LocalContext.current
        if (microsoft) Text(L("Microsoft (Outlook, Hotmail, Office 365) no longer accepts the account password over IMAP; choose Outlook or Microsoft 365 above instead."),
            Modifier.padding(top = 10.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            Text(L("School or work Google accounts (for example nku.edu.tr): the app password page only works if your school allows it. If it says it is not available, ask your IT office."),
                Modifier.padding(top = 10.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(L("No Google services are needed: verify with an SMS code or an authenticator app, in any browser."),
                Modifier.padding(top = 8.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf("1. Turn on 2-step verification" to "https://myaccount.google.com/signinoptions/two-step-verification",
                "2. Create an app password" to "https://myaccount.google.com/apppasswords").forEach { (label, url) ->
                Text(L(label), Modifier.padding(top = 4.dp).clickable {
                    runCatching { lctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                }.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
        Box(Modifier.padding(top = 18.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable(enabled = !busy) {
            busy = true; err = ""
            MailStore.user = user.trim(); MailStore.pass = pass.replace(" ", ""); MailStore.imap = imap.trim(); MailStore.smtp = smtp.trim(); MailStore.reset()
            scope.launch {
                runCatching { MailStore.first { it.folders() } }.onSuccess { done() }.onFailure { err = it.message ?: "Error"; MailStore.pass = "" }
                busy = false
            }
        }.padding(16.dp), contentAlignment = Alignment.Center) { Text(if (busy) "…" else L("Connect"), color = Color.Black, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
fun MailViewScreen(folder: String, uid: Long, from: String, subject: String, date: Long) {
    val scope = rememberCoroutineScope()
    var body by remember { mutableStateOf<MailBody?>(null) }
    var err by remember { mutableStateOf("") }
    var pics by remember { mutableStateOf(false) }
    LaunchedEffect(uid) {
        runCatching { MailStore.run { s -> val b = s.body(folder, uid); s.flag(folder, uid, "Seen", true); b } }.onSuccess { body = it; if (folder == "INBOX") app.booper.engine.Notifier.mailGone("i$uid") }.onFailure { err = it.message ?: "Error" }
    }
    fun act(f: (ImapSession) -> Unit) { scope.launch { runCatching { MailStore.run(f) }; Nav.pop() } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Spacer(Modifier.weight(1f))
            IconButton({ act { it.move(folder, uid, null) } }) { Icon(Icons.Outlined.Archive, null) }
            IconButton({ act { s -> val t = s.folders().firstOrNull { it.use == "Trash" }?.raw; s.move(folder, uid, t) } }) { Icon(Icons.Outlined.Delete, null) }
            IconButton({ act { it.flag(folder, uid, "Seen", false) } }) { Icon(Icons.Outlined.MarkEmailUnread, null) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text(subject, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 10.dp))
            Text(from, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            body?.let { Text(app.booper.engine.splitAddr(it.replyTo).second + " · " + mailTime(date), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp)) }
            if (err.isNotBlank()) Text(err, color = MaterialTheme.colorScheme.error)
            if (body == null && err.isBlank()) Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            body?.let { b ->
                if (b.html.isNotBlank()) {
                    Text(if (pics) L("Hide pictures") else L("Show pictures"), color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { pics = !pics }.padding(vertical = 6.dp))
                    val css = "<style>body{background:#000;color:#e6e6e6;font-family:sans-serif;font-size:15px;word-wrap:break-word}a{color:#8ab4f8}img{max-width:100%;height:auto}table{max-width:100%}</style><meta name='viewport' content='width=device-width,initial-scale=1'>"
                    AndroidView(factory = { c -> android.webkit.WebView(c).apply {
                        setBackgroundColor(android.graphics.Color.BLACK)
                        settings.javaScriptEnabled = false
                        webViewClient = object : android.webkit.WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: android.webkit.WebView, r: android.webkit.WebResourceRequest): Boolean {
                                runCatching { c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, r.url)) }; return true
                            }
                        }
                    } }, update = { w -> w.settings.blockNetworkImage = !pics; w.loadDataWithBaseURL(null, css + b.html, "text/html", "utf-8", null) }, modifier = Modifier.fillMaxWidth().height(520.dp))
                } else Text(linkifyMail(b.text), fontSize = 15.sp)
                b.attachments.forEach { Text(L("Attachment") + ": $it", Modifier.padding(top = 8.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        val b = body
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun quote() = "\n\n> " + (b?.text?.replace("\n", "\n> ").orEmpty())
            val re = if (subject.startsWith("Re:", true)) subject else "Re: $subject"
            MailPill(L("Reply")) { Nav.push(Screen.MailCompose(app.booper.engine.splitAddr(b?.replyTo ?: "").second, "", re, quote(), b?.messageId.orEmpty())) }
            MailPill(L("Reply all")) {
                val all = listOf(b?.replyTo.orEmpty(), b?.to.orEmpty()).joinToString(",").split(',').map { app.booper.engine.splitAddr(it).second }.filter { it.contains("@") && !it.equals(MailStore.user, true) }.distinct().joinToString(", ")
                Nav.push(Screen.MailCompose(all, "", re, quote(), b?.messageId.orEmpty()))
            }
            MailPill(L("Forward")) { Nav.push(Screen.MailCompose("", "", if (subject.startsWith("Fwd:", true)) subject else "Fwd: $subject", "\n\n---------- Forwarded ----------\n" + from + "\n\n" + (b?.text.orEmpty()))) }
        }
    }
}

private fun linkifyMail(t: String) = androidx.compose.ui.text.buildAnnotatedString { append(t) }

@Composable
private fun MailPill(label: String, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(22.dp)).background(Color(0xFF2B2B2E)).clickable { onClick() }.padding(horizontal = 18.dp, vertical = 14.dp)) { Text(label, fontSize = 15.sp) }
}

@Composable
fun MailComposeScreen(to0: String, cc0: String, subject0: String, body0: String, replyId: String = "") {
    var to by remember { mutableStateOf(to0) }
    var subject by remember { mutableStateOf(subject0) }
    var body by remember { mutableStateOf(body0) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Compose"), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
            IconButton({
                if (busy || !to.contains("@")) return@IconButton
                busy = true; err = ""
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { MailSmtp.send(MailStore.smtp, MailStore.user, MailStore.pass, to.trim(), cc0, subject, body, replyId) } }
                        .onSuccess { android.widget.Toast.makeText(ctx, L("Sent"), android.widget.Toast.LENGTH_SHORT).show(); Nav.pop() }
                        .onFailure { err = it.message ?: "Error" }
                    busy = false
                }
            }) { Icon(Icons.AutoMirrored.Outlined.Send, null) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            OutlinedTextField(to, { to = it }, label = { Text(L("To")) }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            OutlinedTextField(subject, { subject = it }, label = { Text(L("Subject")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            OutlinedTextField(body, { body = it }, label = { Text(L("Message")) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(360.dp))
            if (err.isNotBlank()) Text(err, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error)
        }
    }
}


private val knownMail = mapOf(
    "gmail.com" to ("imap.gmail.com" to "smtp.gmail.com"), "googlemail.com" to ("imap.gmail.com" to "smtp.gmail.com"),
    "outlook.com" to ("outlook.office365.com" to "smtp-mail.outlook.com"), "hotmail.com" to ("outlook.office365.com" to "smtp-mail.outlook.com"),
    "live.com" to ("outlook.office365.com" to "smtp-mail.outlook.com"), "msn.com" to ("outlook.office365.com" to "smtp-mail.outlook.com"),
    "yahoo.com" to ("imap.mail.yahoo.com" to "smtp.mail.yahoo.com"), "icloud.com" to ("imap.mail.me.com" to "smtp.mail.me.com"),
    "me.com" to ("imap.mail.me.com" to "smtp.mail.me.com"), "yandex.com" to ("imap.yandex.com" to "smtp.yandex.com"),
    "proton.me" to ("127.0.0.1" to "127.0.0.1"), "gmx.com" to ("imap.gmx.com" to "mail.gmx.com"), "zoho.com" to ("imap.zoho.com" to "smtp.zoho.com"))

/** IMAP and SMTP host for an e-mail domain (any domain: known provider, Thunderbird autoconfig, or imap./smtp. guess). */
private fun mailAutoconfig(domain: String): Pair<String, String> {
    knownMail[domain]?.let { return it }
    runCatching {
        val cn = java.net.URL("https://autoconfig.thunderbird.net/v1.1/$domain").openConnection() as java.net.HttpURLConnection
        cn.connectTimeout = 6000; cn.readTimeout = 6000
        if (cn.responseCode == 200) {
            val xml = cn.inputStream.bufferedReader().readText()
            fun host(kind: String, type: String): String? = Regex("<${kind}Server type=\"$type\">.*?<hostname>([^<]+)</hostname>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)?.trim()
            val i = host("incoming", "imap"); val o = host("outgoing", "smtp")
            if (i != null && o != null) return i to o
        }
    }
    // the domain's own mail servers (MX) tell who really runs it: school and company addresses on Google Workspace or Microsoft 365
    runCatching {
        val cn = java.net.URL("https://dns.google/resolve?name=$domain&type=MX").openConnection() as java.net.HttpURLConnection
        cn.connectTimeout = 6000; cn.readTimeout = 6000
        val mx = org.json.JSONObject(cn.inputStream.bufferedReader().readText()).optJSONArray("Answer")?.let { a -> (0 until a.length()).joinToString(" ") { a.getJSONObject(it).optString("data").lowercase() } }.orEmpty()
        when {
            "google.com" in mx || "googlemail.com" in mx -> return "imap.gmail.com" to "smtp.gmail.com"
            "outlook.com" in mx || "office365" in mx -> return "outlook.office365.com" to "smtp.office365.com"
            "yandex" in mx -> return "imap.yandex.com" to "smtp.yandex.com"
            "zoho" in mx -> return "imap.zoho.com" to "smtp.zoho.com"
        }
    }
    return "imap.$domain" to "smtp.$domain"
}
