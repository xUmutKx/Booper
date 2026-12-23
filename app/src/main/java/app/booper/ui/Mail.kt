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
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.automirrored.outlined.Logout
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
import androidx.compose.ui.focus.focusRequester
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
    val configured get() = user.isNotBlank() && (pass.isNotBlank() || imap.startsWith("gmail:"))
    /** The user chose to see the mail service's own page rather than the app's screens. */
    var keepWeb: Boolean get() = sp().getBoolean("mailWebKeep", false); set(v) { sp().edit().putBoolean("mailWebKeep", v).apply() }

    data class Account(val user: String, val pass: String, val imap: String, val smtp: String) {
        /** The account's place on Gmail's own page when it uses the ordinary Google sign-in, else -1. */
        val page: Int get() = if (imap.startsWith("gmail:")) imap.substringAfter(':').toIntOrNull() ?: 0 else -1
        fun open(): app.booper.engine.MailBox = if (page >= 0) app.booper.engine.GmailPage(page) else ImapSession(imap, user, pass)
        /** Blocks; not on the main thread. */
        fun send(to: String, cc: String, subject: String, body: String, replyId: String) {
            if (page >= 0) app.booper.engine.GmailPage(page).send(to, cc, subject, body) else MailSmtp.send(smtp, user, pass, to, cc, subject, body, replyId)
        }
    }
    /** Google accounts signed in on the mail page become accounts of the app; true when there is one. */
    suspend fun adopt(): Boolean {
        val found = app.booper.engine.GmailPage.accounts()
        if (found.isEmpty()) return false
        val old = accounts().map { it.user.lowercase() }.toSet()
        val fresh = found.filter { it.second.lowercase() !in old }
        // known ones may have moved to another place
        keep(accounts().map { a -> found.firstOrNull { a.page >= 0 && it.second.equals(a.user, true) }?.let { a.copy(imap = "gmail:${it.first}") } ?: a })
        account(user)?.let { if (it.imap != imap) use(it) }
        fresh.reversed().forEach { add(Account(it.second, "", "gmail:${it.first}", "gmail")) }
        return true
    }
    /** Every signed-in address; the one in use is also kept in [user], [pass], [imap] and [smtp]. */
    fun accounts(): List<Account> {
        val saved = runCatching { org.json.JSONArray(sp().getString("mailAccounts", "[]")) }.getOrNull()?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { Account(it.getString("u"), app.booper.engine.Safe.unlock(it.getString("p")), it.getString("i"), it.getString("s")) }
        }.orEmpty()
        return if (configured && saved.none { it.user.equals(user, true) }) listOf(Account(user, pass, imap, smtp)) + saved else saved
    }
    private fun keep(l: List<Account>) = sp().edit().putString("mailAccounts", org.json.JSONArray().also { a ->
        l.forEach { a.put(org.json.JSONObject().put("u", it.user).put("p", app.booper.engine.Safe.lock(it.pass)).put("i", it.imap).put("s", it.smtp)) }
    }.toString()).apply()
    fun account(name: String): Account? = accounts().firstOrNull { it.user.equals(name, true) }
    private fun use(a: Account?) { user = a?.user.orEmpty(); pass = a?.pass.orEmpty(); if (a != null) { imap = a.imap; smtp = a.smtp }; reset() }
    fun select(name: String) { val a = account(name) ?: return; if (!a.user.equals(user, true)) { keep(accounts()); use(a) } }
    fun add(a: Account) { keep(accounts().filterNot { it.user.equals(a.user, true) } + a); web = ""; keepWeb = false; use(a) }
    fun signOut() { val rest = accounts().filterNot { it.user.equals(user, true) }; val google = imap.startsWith("gmail:"); keep(rest); use(rest.firstOrNull())
        // the Google session is shared by its accounts and goes with the last one
        if (google && rest.none { it.page >= 0 }) android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching { Engine.cookies(MAIL_PROFILE).removeAllCookies(null) } } }
    /** Signs in once to see that the address and password work, then keeps them. */
    suspend fun tryAdd(a: Account) = withContext(Dispatchers.IO) {
        val s = ImapSession(a.imap, a.user, a.pass)
        try { s.connect() } finally { s.close() }
        add(a)
    }
    private var session: app.booper.engine.MailBox? = null
    fun session(): app.booper.engine.MailBox = session ?: Account(user, pass, imap, smtp).open().also { session = it }
    fun reset() { session?.close(); session = null }
    /** Runs [f] on the shared connection, reconnecting once if it went stale. */
    suspend fun <T> run(f: (app.booper.engine.MailBox) -> T): T = withContext(Dispatchers.IO) {
        val s = session()
        try { f(s) } catch (e: Exception) { runCatching { s.connect(); f(s) }.getOrElse { throw it } }
    }
    suspend fun <T> first(f: (app.booper.engine.MailBox) -> T): T = withContext(Dispatchers.IO) { val s = session(); s.connect(); f(s) }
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

@Composable
private fun Letter(name: String, size: Int, onClick: (() -> Unit)? = null) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(Color(mailColors[(name.firstOrNull()?.code ?: 0) % mailColors.size])).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier), contentAlignment = Alignment.Center) {
        Text((name.firstOrNull { it.isLetterOrDigit() } ?: '?').uppercase(), color = Color.White, fontSize = (size * 0.45f).sp)
    }
}

@Composable
fun MailScreen() {
    var web by remember { mutableStateOf(MailStore.web) }
    var user by remember { mutableStateOf(if (MailStore.configured) MailStore.user else "") }
    var adding by remember { mutableStateOf(false) }
    fun refresh() { web = MailStore.web; user = if (MailStore.configured) MailStore.user else ""; adding = false }
    // a Google page that was open before gives way to the app's own screens, unless the page was chosen on purpose
    if (web.isNotBlank() && !adding && (MailStore.keepWeb || "google" !in web)) { WebMailScreen(web) { MailStore.web = ""; MailStore.keepWeb = false; refresh() }; return }
    // a Google sign-in made earlier on the mail page is enough: nothing to set up
    var looking by remember { mutableStateOf(user.isBlank()) }
    LaunchedEffect(Unit) { if (looking) { runCatching { MailStore.adopt() }; looking = false; refresh() } }
    Amoled {
        if (looking) Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp) }
        else if (user.isBlank() || adding) {
            androidx.activity.compose.BackHandler(adding) { adding = false }
            MailSetup({ MailStore.web = it; MailStore.keepWeb = true; refresh() }) { refresh() }
        } else androidx.compose.runtime.key(user) { MailInbox({ adding = true }) { refresh() } }
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun MailInbox(add: () -> Unit, changed: () -> Unit) {
    val scope = rememberCoroutineScope()
    var folders by remember { mutableStateOf(listOf<MailFolder>()) }
    var counts by remember { mutableStateOf(mapOf<String, Int>()) }
    var folder by remember { mutableStateOf("INBOX") }
    val heads = remember { mutableStateListOf<MailHead>() }
    var low by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var more by remember { mutableStateOf(true) }
    var editBar by remember { mutableStateOf(false) }
    var barKeys by remember { mutableStateOf(MailStore.bar) }
    var accounts by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    val drawer = androidx.compose.material3.rememberDrawerState(androidx.compose.material3.DrawerValue.Closed)
    var turn by remember { mutableStateOf(0) }

    suspend fun load(reset: Boolean) {
        if (loading && !reset) return
        val mine = ++turn
        loading = true; err = ""
        val f = folder; val q = query
        runCatching { MailStore.run { if (q.isBlank()) it.page(f, if (reset) 0 else low) else it.search(f, q) to 1 } }.onSuccess { (l, lo) ->
            // another folder or search was asked for meanwhile
            if (mine != turn) return
            if (reset) heads.clear()
            heads.addAll(l.filter { n -> heads.none { it.uid == n.uid } }); low = lo; more = lo > 1
        }.onFailure { if (mine == turn) err = it.message ?: "Error" }
        if (mine == turn) loading = false
    }
    LaunchedEffect(Unit) {
        runCatching { MailStore.first { it.folders() } }.onSuccess { folders = it }.onFailure { err = it.message ?: "Error" }
    }
    LaunchedEffect(folder, query) { heads.clear(); load(true) }
    LaunchedEffect(drawer.isOpen) {
        if (!drawer.isOpen) return@LaunchedEffect
        folders.filter { it.use in setOf("Inbox", "Drafts", "Junk", "Trash", "Important") }.forEach { f ->
            runCatching { MailStore.run { it.unseenCount(f.raw) } }.onSuccess { counts = counts + (f.raw to it) }
        }
    }
    val state = rememberLazyListState()
    LaunchedEffect(state, heads.size) { snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { if (more && !loading && heads.isNotEmpty() && query.isBlank() && it >= heads.size - 3) load(false) } }
    val cur = folders.firstOrNull { it.raw == folder }
    androidx.activity.compose.BackHandler(searching) { searching = false; typed = ""; query = "" }
    androidx.activity.compose.BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    val grey = Color(0xFF9E9E9E)

    androidx.compose.material3.ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        androidx.compose.material3.ModalDrawerSheet(Modifier.width(300.dp), drawerContainerColor = Color(0xFF111111), drawerContentColor = Color.White) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(end = 12.dp, bottom = 16.dp)) {
                Text("Mail", Modifier.padding(20.dp), fontSize = 22.sp)
                folders.sortedBy { f -> listOf("Inbox", "Flagged", "Important", "Sent", "Drafts", "All", "Junk", "Trash").indexOf(f.use).let { if (it < 0) 99 else it } }.forEach { f ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)).background(if (f.raw == folder) Color(0xFF262626) else Color.Transparent)
                        .clickable { folder = f.raw; scope.launch { drawer.close() } }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(folderIcon(f), null)
                        Text(folderTitle(f), Modifier.weight(1f).padding(start = 20.dp), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        counts[f.raw]?.takeIf { it > 0 }?.let { Text(if (it > 99) "99+" else "$it", fontSize = 13.sp) }
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { editBar = true }.padding(horizontal = 20.dp, vertical = 14.dp)) { Icon(Icons.Outlined.Tune, null); Text(L("Edit bottom panel"), Modifier.padding(start = 20.dp), fontSize = 16.sp) }
            }
        }
    }) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (searching) {
                        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                        IconButton({ searching = false; typed = ""; query = "" }) { Icon(Icons.Outlined.Close, null) }
                        OutlinedTextField(typed, { typed = it }, Modifier.weight(1f).focusRequester(focus), singleLine = true, shape = CircleShape, placeholder = { Text(L("Search in mail")) },
                            keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { query = typed.trim() }))
                    } else {
                        IconButton({ scope.launch { drawer.open() } }) { Icon(Icons.Outlined.Menu, null) }
                        Text(L("Search in mail"), Modifier.weight(1f).clickable { searching = true }.padding(vertical = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 18.sp)
                        Box(Modifier.padding(end = 6.dp)) { Letter(MailStore.user, 38) { accounts = true } }
                    }
                }
                Text(cur?.let { folderTitle(it) } ?: L("Inbox"), Modifier.padding(start = 18.dp, top = 8.dp, bottom = 4.dp), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                if (err.isNotBlank()) Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                androidx.compose.material3.pulltorefresh.PullToRefreshBox(false, { scope.launch { load(true) } }, Modifier.weight(1f)) {
                    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 90.dp)) {
                        itemsIndexed(heads, key = { _, h -> folder + h.uid }) { _, h ->
                            val strong = if (h.unread) FontWeight.Bold else FontWeight.Normal
                            val ink = if (h.unread) Color.White else grey
                            Row(Modifier.fillMaxWidth().clickable {
                                if (h.unread) { val i = heads.indexOfFirst { it.uid == h.uid }; if (i >= 0) heads[i] = h.copy(unread = false) }
                                Nav.push(Screen.MailView(folder, h.uid, h.from, h.subject, h.date))
                            }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                                Box(Modifier.padding(top = 4.dp)) { Letter(h.from, 42) }
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(h.from, Modifier.weight(1f), fontWeight = strong, color = ink, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(mailTime(h.date), fontSize = 12.sp, fontWeight = strong, color = ink)
                                        if (h.unread) Box(Modifier.padding(start = 8.dp).size(8.dp).clip(CircleShape).background(Color(0xFFB0B0B0)))
                                    }
                                    Text(h.subject, fontWeight = strong, color = ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(h.snippet, Modifier.weight(1f), color = grey, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Icon(if (h.starred) Icons.Outlined.Star else Icons.Outlined.StarBorder, null, Modifier.padding(start = 8.dp).size(24.dp).clickable {
                                            val i = heads.indexOfFirst { it.uid == h.uid }; if (i >= 0) heads[i] = h.copy(starred = !h.starred)
                                            scope.launch { runCatching { MailStore.run { it.flag(folder, h.uid, "Flagged", !h.starred) } } }
                                        }, tint = if (h.starred) Color(0xFFFFC107) else grey)
                                    }
                                }
                            }
                        }
                        if (loading) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp) } }
                        if (!loading && heads.isEmpty() && err.isBlank()) item { Text(L("Nothing here"), Modifier.fillMaxWidth().padding(40.dp), color = grey) }
                    }
                }
                // pinned folders: a bar only once there is more than the inbox to switch between
                val pinned = barKeys.mapNotNull { k -> folders.firstOrNull { it.raw == k } }
                if (pinned.size > 1) Row(Modifier.fillMaxWidth().background(Color(0xFF111111)).navigationBarsPadding().horizontalScroll(rememberScrollState()).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    pinned.forEach { f ->
                        Row(Modifier.clip(RoundedCornerShape(18.dp)).background(if (folder == f.raw) Color.Black else Color.Transparent)
                            .combinedClickable(onClick = { folder = f.raw }, onLongClick = { editBar = true }).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(folderIcon(f), null, Modifier.size(22.dp))
                            if (folder == f.raw) Text(folderTitle(f), Modifier.padding(start = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            val lift = if (barKeys.size > 1) 76.dp else 20.dp
            Row(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = lift).clip(RoundedCornerShape(18.dp)).background(Color(0xFF1C1C1C))
                .clickable { Nav.push(Screen.MailCompose("", "", "", "")) }.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Edit, null); Text(L("Compose"), Modifier.padding(start = 10.dp), fontSize = 16.sp)
            }
        }
    }
    if (accounts) androidx.compose.material3.ModalBottomSheet({ accounts = false }, containerColor = Color.Black, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(MailStore.user, fontSize = 16.sp)
            Box(Modifier.padding(16.dp)) { Letter(MailStore.user, 76) }
            MailStore.accounts().filterNot { it.user.equals(MailStore.user, true) }.forEach { a ->
                Row(Modifier.fillMaxWidth().clickable { accounts = false; MailStore.select(a.user); changed() }.padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Letter(a.user, 32); Text(a.user, Modifier.padding(start = 18.dp), fontSize = 16.sp)
                }
            }
            Row(Modifier.fillMaxWidth().clickable { accounts = false; add() }.padding(horizontal = 24.dp, vertical = 14.dp)) { Icon(Icons.Outlined.Add, null); Text(L("Add another account"), Modifier.padding(start = 26.dp), fontSize = 16.sp) }
            Row(Modifier.fillMaxWidth().clickable { accounts = false; MailStore.signOut(); changed() }.padding(horizontal = 24.dp, vertical = 14.dp)) { Icon(Icons.AutoMirrored.Outlined.Logout, null); Text(L("Sign out"), Modifier.padding(start = 26.dp), fontSize = 16.sp) }
            Row(Modifier.fillMaxWidth().clickable { accounts = false; Nav.pop() }.padding(horizontal = 24.dp, vertical = 14.dp)) { Icon(Icons.Outlined.Close, null); Text(L("Close mail"), Modifier.padding(start = 26.dp), fontSize = 16.sp) }
        }
    }
    if (editBar) AlertDialog(onDismissRequest = { editBar = false }, title = { Text(L("Edit bottom panel")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(L("Pick the folders and labels shown in the bottom bar."), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                folders.forEach { f ->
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

/** Google's ordinary sign-in. Once it lands on Gmail, the signed-in accounts are taken over and the app shows their mail itself. */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GmailConnect(close: () -> Unit, done: () -> Unit) {
    var web by remember { mutableStateOf<android.webkit.WebView?>(null) }
    var refused by remember { mutableStateOf(false) }
    var landed by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler { if (web?.canGoBack() == true) web?.goBack() else close() }
    LaunchedEffect(web) {
        val w = web ?: return@LaunchedEffect
        val known = MailStore.accounts().map { it.user.lowercase() }.toSet()
        while (true) {
            kotlinx.coroutines.delay(700)
            val u = android.net.Uri.parse(w.url.orEmpty())
            refused = u.host == "accounts.google.com" && ("/rejected" in u.path.orEmpty() || "disallowed_useragent" in u.toString())
            if (u.host != "mail.google.com") { landed = false; continue }
            landed = true
            Engine.cookies(MAIL_PROFILE).flush()
            if (runCatching { MailStore.adopt() }.getOrDefault(false)) {
                // the account just added is the one to look at
                MailStore.accounts().firstOrNull { it.user.lowercase() !in known }?.let { MailStore.select(it.user) }
                done(); break
            }
            kotlinx.coroutines.delay(1500)
        }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(close) { Icon(Icons.Outlined.Close, null) }; Text(L("Connect Gmail"), fontSize = 20.sp) }
        if (refused) Text(L("Google does not accept a sign-in inside this app. Use an app password instead."), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.error)
        Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
            AndroidView(factory = { c ->
                android.webkit.WebView(c).also { w ->
                    Engine.useProfile(w, MAIL_PROFILE)
                    w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true
                    w.settings.userAgentString = Engine.MOBILE_UA
                    w.setBackgroundColor(android.graphics.Color.BLACK)
                    w.webViewClient = android.webkit.WebViewClient()
                    val go = "continue=" + android.net.Uri.encode("https://mail.google.com/mail/")
                    w.loadUrl("https://accounts.google.com/" + if (MailStore.accounts().any { it.page >= 0 }) "AddSession?$go" else "ServiceLogin?service=mail&$go")
                    web = w
                }
            }, onRelease = { it.destroy() }, modifier = Modifier.fillMaxSize())
            if (landed) Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp) }
        }
    }
}

@Composable
private fun MailSetup(openWeb: (String) -> Unit, done: () -> Unit) {
    var gmail by remember { mutableStateOf(false) }
    if (gmail) { GmailConnect({ gmail = false }, done); return }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var imap by remember { mutableStateOf("imap.gmail.com") }
    var smtp by remember { mutableStateOf("smtp.gmail.com") }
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
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }; Text(L("Mail"), fontSize = 22.sp, fontWeight = FontWeight.Medium) }
        Box(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { gmail = true }.padding(16.dp), contentAlignment = Alignment.Center) {
            Text(L("Connect Gmail"), color = Color.Black, fontWeight = FontWeight.SemiBold)
        }
        Text(L("Or with an app password"), Modifier.padding(top = 24.dp), fontWeight = FontWeight.SemiBold)
        OutlinedTextField(user, { user = it }, label = { Text(L("E-mail")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(pass, { pass = it }, label = { Text(L("App password")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), visualTransformation = PasswordVisualTransformation())
        OutlinedTextField(imap, { imap = it; manual = true }, label = { Text("IMAP") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        OutlinedTextField(smtp, { smtp = it; manual = true }, label = { Text("SMTP") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        if (err.isNotBlank()) Text(err, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error)
        Box(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF2B2B2E)).clickable(enabled = !busy) {
            busy = true; err = ""
            scope.launch {
                runCatching { MailStore.tryAdd(MailStore.Account(user.trim(), pass.replace(" ", ""), imap.trim(), smtp.trim())) }.onSuccess { done() }.onFailure { err = it.message ?: "Error" }
                busy = false
            }
        }.padding(16.dp), contentAlignment = Alignment.Center) { Text(if (busy) "…" else L("Connect"), fontWeight = FontWeight.SemiBold) }
        Text(L("Use the web page instead"), Modifier.padding(top = 24.dp), fontWeight = FontWeight.SemiBold)
        webMails.forEach { (name, url) ->
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF111111)).clickable { openWeb(url) }.padding(14.dp)) { Text(name, fontSize = 16.sp) }
        }
    }
}

@Composable
fun MailViewScreen(folder: String, uid: Long, from: String, subject: String, date: Long) {
    val scope = rememberCoroutineScope()
    var body by remember { mutableStateOf<MailBody?>(null) }
    var err by remember { mutableStateOf("") }
    var pics by remember { mutableStateOf(false) }
    LaunchedEffect(uid) {
        runCatching { MailStore.run { s -> val b = s.body(folder, uid); s.flag(folder, uid, "Seen", true); b } }.onSuccess { body = it; if (folder == "INBOX") app.booper.engine.Notifier.mailGone("i${MailStore.user}:$uid") }.onFailure { err = it.message ?: "Error" }
    }
    fun act(f: (app.booper.engine.MailBox) -> Unit) { scope.launch { runCatching { MailStore.run(f) }; Nav.pop() } }
    Amoled {
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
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
                    runCatching { withContext(Dispatchers.IO) { MailStore.Account(MailStore.user, MailStore.pass, MailStore.imap, MailStore.smtp).send(to.trim(), cc0, subject, body, replyId) } }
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
