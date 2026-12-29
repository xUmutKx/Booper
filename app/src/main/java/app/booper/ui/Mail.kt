package app.booper.ui

import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.AllInbox
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Language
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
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
        fun open(): app.booper.engine.MailBox = if (page >= 0) app.booper.engine.GmailPage(page, user) else ImapSession(imap, user, pass)
        /** Blocks; not on the main thread. */
        fun send(to: String, cc: String, subject: String, body: String, replyId: String) {
            if (page >= 0) app.booper.engine.GmailPage(page).send(to, cc, subject, body) else MailSmtp.send(smtp, user, pass, to, cc, subject, body, replyId)
        }
    }
    /** The round letters: black, or a color of its own for every sender. */
    private val tinted by lazy { mutableStateOf(sp().getBoolean("mailTint", false)) }
    var tint: Boolean get() = tinted.value; set(v) { tinted.value = v; sp().edit().putBoolean("mailTint", v).apply() }
    /** All inboxes in one list. */
    var all: Boolean get() = sp().getBoolean("mailAll", false); set(v) { sp().edit().putBoolean("mailAll", v).apply() }
    /** Mail services used through their own page. */
    var webs: List<String> get() = sp().getString("mailWebs", "").orEmpty().split('\n').filter { it.isNotBlank() }; set(v) { sp().edit().putString("mailWebs", v.distinct().joinToString("\n")).apply() }
    /** Senders whose pictures are always loaded. */
    fun picsFrom(addr: String) = !app.booper.data.Extra.flag("mailPicsAsk") || addr.lowercase() in sp().getStringSet("mailPics", emptySet()).orEmpty()
    fun allowPics(addr: String) = sp().edit().putStringSet("mailPics", sp().getStringSet("mailPics", emptySet()).orEmpty() + addr.lowercase()).apply()

    /** Google accounts taken out of the app; Google itself still has them signed in as long as another one is used. */
    private var left: Set<String> get() = sp().getStringSet("mailLeft", emptySet()).orEmpty(); set(v) { sp().edit().putStringSet("mailLeft", v).apply() }
    /**
     * Google accounts signed in on the mail page become accounts of the app; true when there is one. [asked]: the user is just
     * adding one, so the new one is opened, and one that was taken out may come back.
     */
    suspend fun adopt(asked: Boolean): Boolean {
        val found = app.booper.engine.GmailPage.accounts()
        if (found.isEmpty()) return false
        // known ones may have moved to another place
        found.forEach { placed(it.second, it.first) }
        val old = accounts().map { it.user.lowercase() }.toSet()
        val new = found.filter { it.second.lowercase() !in old }
        val fresh = new.filter { it.second.lowercase() !in left }.ifEmpty { if (asked) new else emptyList() }.map { Account(it.second, "", "gmail:${it.first}", "gmail") }
        if (fresh.isEmpty()) return true
        left = left - fresh.map { it.user.lowercase() }.toSet()
        keep(accounts() + fresh)
        if (asked || user.isBlank()) { web = ""; keepWeb = false; all = false; use(fresh.first()) }
        return true
    }
    /** Where Google keeps this account now. */
    fun placed(name: String, n: Int) {
        val a = account(name)?.takeIf { it.page >= 0 && it.page != n } ?: return
        keep(accounts().map { if (it.user.equals(a.user, true)) it.copy(imap = "gmail:$n") else it })
        if (a.user.equals(user, true)) imap = "gmail:$n"
    }
    /** Every signed-in address; the one in use is also kept in [user], [pass], [imap] and [smtp]. */
    fun accounts(): List<Account> {
        val saved = runCatching { org.json.JSONArray(sp().getString("mailAccounts", "[]")) }.getOrNull()?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { Account(it.getString("u"), app.booper.engine.Safe.unlock(it.getString("p")), it.getString("i"), it.getString("s")) }
        }.orEmpty()
        return if (configured && saved.none { it.user.equals(user, true) }) listOf(Account(user, pass, imap, smtp)) + saved else saved
    }
    /** Goes up when an account comes or goes, so the screens follow. */
    var version by androidx.compose.runtime.mutableIntStateOf(0)
    private fun keep(l: List<Account>) { store(l); version++ }
    private fun store(l: List<Account>) = sp().edit().putString("mailAccounts", org.json.JSONArray().also { a ->
        l.forEach { a.put(org.json.JSONObject().put("u", it.user).put("p", app.booper.engine.Safe.lock(it.pass)).put("i", it.imap).put("s", it.smtp)) }
    }.toString()).apply()
    fun account(name: String): Account? = accounts().firstOrNull { it.user.equals(name, true) }
    private fun use(a: Account?) { user = a?.user.orEmpty(); pass = a?.pass.orEmpty(); if (a != null) { imap = a.imap; smtp = a.smtp } }
    fun select(name: String) { val a = account(name) ?: return; if (!a.user.equals(user, true)) { keep(accounts()); use(a) } }
    fun add(a: Account) {
        val was = account(a.user)?.let { it.page >= 0 } == true
        // the same address over another way: the mails have other numbers there
        if (account(a.user)?.let { (it.page >= 0) != (a.page >= 0) } == true) { slots.remove(a.user.lowercase())?.let { s -> MailBoxes.scope.launch { s.lock.withLock { s.box?.close(); s.box = null } } }; MailBoxes.drop(a.user); MailBoxes.folder = "INBOX"; bar = listOf("INBOX") }
        keep(accounts().filterNot { it.user.equals(a.user, true) } + a); web = ""; keepWeb = false; use(a)
        if (was && a.page < 0) endGoogle()
    }
    /** The Google session is shared by its accounts and goes when none of them needs it. */
    private fun endGoogle() {
        if (accounts().any { it.page >= 0 }) return
        android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching {
            if (webs.isEmpty()) Engine.cookies(MAIL_PROFILE).removeAllCookies(null) else listOf("https://mail.google.com/mail/", "https://accounts.google.com/").forEach { Engine.forgetCookies(MAIL_PROFILE, it) }
            Toast.makeText(Engine.appContext(), L("The app password is used now, the Google sign-in is no longer needed"), Toast.LENGTH_LONG).show()
        } }
    }
    fun signOut(name: String) {
        val a = account(name) ?: return
        val rest = accounts().filterNot { it.user.equals(a.user, true) }
        keep(rest)
        if (a.user.equals(user, true)) use(rest.firstOrNull())
        if (rest.size < 2) all = false
        if (a.page >= 0) left = left + a.user.lowercase()
        MailBoxes.scope.launch { slots.remove(a.user.lowercase())?.let { s -> s.lock.withLock { s.box?.close(); s.box = null } } }
        MailBoxes.drop(a.user)
        // the Google session is shared by its accounts and goes with the last one
        if (a.page >= 0 && rest.none { it.page >= 0 }) android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching {
            if (webs.isEmpty()) Engine.cookies(MAIL_PROFILE).removeAllCookies(null) else listOf("https://mail.google.com/mail/", "https://accounts.google.com/").forEach { Engine.forgetCookies(MAIL_PROFILE, it) }
        } }
    }
    /** Signs in once to see that the address and password work, then keeps them. */
    suspend fun tryAdd(a: Account) = withContext(Dispatchers.IO) {
        val s = ImapSession(a.imap, a.user, a.pass)
        try { s.connect() } finally { s.close() }
        add(a)
    }
    /** The open connection of one account; one thing at a time goes over it. */
    private class Slot { val lock = Mutex(); var box: app.booper.engine.MailBox? = null; @Volatile var used = 0L }
    private val slots = java.util.concurrent.ConcurrentHashMap<String, Slot>()
    /** A Gmail page is a whole web page and takes memory: no more than two at once, however many accounts there are. */
    private val gmailRoom = Semaphore(2)

    /** Runs [f] on the connection of [who], which is opened when needed, and once more when it went stale. */
    suspend fun <T> run(who: String, f: (app.booper.engine.MailBox) -> T): T = withContext(Dispatchers.IO) {
        val a = account(who) ?: throw java.io.IOException(L("Sign in again"))
        val slot = slots.getOrPut(a.user.lowercase()) { Slot() }
        suspend fun go(): T = slot.lock.withLock {
            if (a.page >= 0 && slot.box == null) slots.values.filter { it !== slot && it.box is app.booper.engine.GmailPage }.sortedByDescending { it.used }.drop(1).forEach { shut(it) }
            try {
                val old = slot.box
                val s = old ?: a.open().also { n -> try { n.connect() } catch (e: Exception) { n.close(); throw e }; slot.box = n }
                try { f(s) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                    if (old == null) throw e // it was just opened: opening it again changes nothing
                    if (s !is app.booper.engine.GmailPage || e.message == L("Gmail did not answer")) s.close()
                    s.connect(); f(s)
                }
            } finally { slot.used = System.currentTimeMillis() }
        }
        try { if (a.page >= 0) gmailRoom.withPermit { go() } else go() }
        // nobody used it for a while: closed. Gmail's page goes much sooner: it works on by itself as long as it is there
        finally { val rest = if (a.page >= 0) 4 * 60_000L else 20 * 60_000L; MailBoxes.scope.launch { kotlinx.coroutines.delay(rest); if (System.currentTimeMillis() - slot.used >= rest - 500) shut(slot) } }
    }
    /** The app is away: no page and no connection stays open behind it. */
    fun rest() = slots.values.forEach { shut(it) }
    private fun shut(s: Slot) { if (s.lock.tryLock()) try { s.box?.close(); s.box = null } finally { s.lock.unlock() } }
}

private fun folderIcon(f: MailFolder): ImageVector = when (f.use) {
    "Inbox" -> Icons.Outlined.Inbox; "Sent" -> Icons.AutoMirrored.Outlined.Send; "Trash" -> Icons.Outlined.Delete; "Junk" -> Icons.Outlined.ReportGmailerrorred
    "Drafts" -> Icons.Outlined.Drafts; "All" -> Icons.Outlined.Archive; "Flagged" -> Icons.Outlined.Star; else -> Icons.AutoMirrored.Outlined.Label
}

private fun folderTitle(f: MailFolder) = when (f.use) { "Inbox" -> L("Inbox"); "Sent" -> L("Sent"); "Trash" -> L("Trash"); "Junk" -> L("Spam"); "Drafts" -> L("Drafts"); "All" -> L("All mail"); "Flagged" -> L("Starred"); else -> f.name }

/** Mails always say the clock too; where only the day is known it stays at the day. */
private fun mailTime(t: Long): String {
    val day = stamp(t); if (day.isEmpty() || ':' in day) return day
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(t))
    return if (clock == "00:00") day else "$day, $clock"
}

private val mailColors = listOf(0xFF8E8E93, 0xFF6F7BC9, 0xFF4F93A8, 0xFFB07F5F, 0xFF5E9A70, 0xFFA86FA6, 0xFFB8606A, 0xFF9A8A3F, 0xFF5B84C4, 0xFF7C6BB0)
private fun mailColor(name: String) = Color(mailColors[Math.floorMod(name.trim().lowercase().hashCode(), mailColors.size)])

@Composable
private fun Letter(name: String, size: Int, onClick: (() -> Unit)? = null) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(if (MailStore.tint) mailColor(name) else Color.Black).then(if (MailStore.tint) Modifier else Modifier.border(edge, CircleShape)).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier), contentAlignment = Alignment.Center) {
        Text((name.firstOrNull { it.isLetterOrDigit() } ?: '?').uppercase(), color = Color.White, fontSize = (size * 0.45f).sp)
    }
}

private val edge = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF333333))

private var googleLooked = false

@Composable
fun MailScreen() {
    var web by remember { mutableStateOf(MailStore.web) }
    var user by remember { mutableStateOf(if (MailStore.configured) MailStore.user else "") }
    var adding by remember { mutableStateOf(false) }
    fun refresh() { web = MailStore.web; user = if (MailStore.configured) MailStore.user else ""; adding = false }
    fun openWeb(u: String) { MailStore.web = u; MailStore.keepWeb = true; MailStore.webs += u; refresh() }
    // a Google page that was open before gives way to the app's own screens, unless the page was chosen on purpose
    if (web.isNotBlank() && !adding && (MailStore.keepWeb || "google" !in web)) { Amoled { androidx.compose.runtime.key(web) { WebMailScreen(web, ::openWeb) { MailStore.web = ""; MailStore.keepWeb = false; refresh() } } }; return }
    // a Google sign-in made earlier on the mail page is enough: nothing to set up
    var looking by remember { mutableStateOf(user.isBlank()) }
    LaunchedEffect(Unit) {
        // the other Google accounts of the same sign-in are found once a start, without anybody waiting
        if (looking || (!googleLooked && MailStore.accounts().any { it.page >= 0 })) { runCatching { MailStore.adopt(false) }; googleLooked = true; if (looking) { looking = false; refresh() } }
    }
    Amoled {
        if (looking) Tabbed("mail") { Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp) } }
        else if (user.isBlank() || adding) {
            androidx.activity.compose.BackHandler(adding) { adding = false }
            Tabbed("mail") { MailSetup({ adding = false }, ::openWeb) { refresh() } }
        } else Tabbed("mail") { MailInbox(user, { adding = true }, ::openWeb) { refresh() } }
    }
}

private class MailRow(val acc: String, val folder: String, val h: MailHead)

@OptIn(ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun MailInbox(user: String, add: () -> Unit, openWeb: (String) -> Unit, changed: () -> Unit) {
    val scope = rememberCoroutineScope()
    val people = remember(user, MailStore.version) { MailStore.accounts() }
    var all by remember { mutableStateOf(MailStore.all && people.size > 1) }
    if (all && people.size < 2) all = false
    var folders by remember(user) { mutableStateOf(MailBoxes.folders(user)) }
    var counts by remember(user) { mutableStateOf(mapOf<String, Int>()) }
    val folder = if (all) "INBOX" else MailBoxes.folder
    var editBar by remember { mutableStateOf(false) }
    var barKeys by remember { mutableStateOf(MailStore.bar) }
    var accounts by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<MailRow>?>(null) }
    var hitErr by remember { mutableStateOf("") }
    var pulling by remember { mutableStateOf(false) }
    var whoAgain by remember { mutableStateOf("") }
    var signingIn by remember { mutableStateOf(false) }
    val drawer = androidx.compose.material3.rememberDrawerState(androidx.compose.material3.DrawerValue.Closed)
    val state = MailBoxes.state
    fun top() { state.requestScrollToItem(0) }
    fun show(acc: String?, f: String = "INBOX") {
        searching = false; typed = ""; query = ""
        all = acc == null; MailStore.all = acc == null; MailBoxes.folder = f; top()
        if (acc != null && !acc.equals(user, true)) { MailStore.select(acc); changed() }
    }

    val boxes = remember(all, user, folder, people) { if (all) people.map { MailBoxes.of(it.user, "INBOX") } else listOf(MailBoxes.of(user, folder)) }
    if (signingIn) androidx.compose.ui.window.Dialog({ signingIn = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        GmailConnect({ signingIn = false }, whoAgain) { signingIn = false; MailBoxes.scope.launch { boxes.forEach { b -> launch { MailBoxes.refresh(b, true) } } } }
    }
    // what is known is there at once; the servers are asked behind it, and again now and then
    LaunchedEffect(boxes) {
        while (true) {
            // never while the app is away: the look for new mail has its own, lighter way
            Engine.front.first { it > 0 }
            boxes.forEach { b -> launch { MailBoxes.refresh(b) } }
            kotlinx.coroutines.delay(20_000L)
        }
    }
    LaunchedEffect(user) {
        if (folders.isEmpty() || MailBoxes.foldersOld(user)) runCatching { MailBoxes.readFolders(user) }.onSuccess { if (it.isNotEmpty()) folders = it }
    }
    LaunchedEffect(query, all, user) {
        hits = null; hitErr = ""
        if (query.isBlank()) return@LaunchedEffect
        val got = java.util.Collections.synchronizedList(ArrayList<MailRow>())
        kotlinx.coroutines.coroutineScope { boxes.forEach { b -> launch {
            runCatching { MailStore.run(b.acc) { it.search(b.folder, query) } }.onSuccess { l -> got += l.map { MailRow(b.acc, b.folder, it) }; hits = got.toList().distinctBy { it.acc + it.h.uid }.sortedByDescending { it.h.date } }
                .onFailure { hitErr = it.message ?: "Error" }
        } } }
        if (hits == null) hits = emptyList()
    }
    LaunchedEffect(drawer.isOpen) {
        if (!drawer.isOpen || all) return@LaunchedEffect
        folders.filter { it.use in setOf("Inbox", "Drafts", "Junk", "Trash", "Important") }.forEach { f ->
            runCatching { MailStore.run(user) { it.unseenCount(f.raw) } }.onSuccess { counts = counts + (f.raw to it) }
        }
    }
    // several inboxes in one: shown only as far back as every one of them is loaded, so nothing slips in between later
    fun cut() = if (boxes.size < 2) 0L else boxes.filter { it.more.value && it.heads.value.isNotEmpty() }.maxOfOrNull { it.oldest() } ?: 0L
    val listed by remember(boxes) { androidx.compose.runtime.derivedStateOf {
        val from = cut()
        boxes.flatMap { b -> b.heads.value.filter { from == 0L || it.date >= from || it.date == 0L }.map { MailRow(b.acc, b.folder, it) } }.sortedByDescending { it.h.date }
    } }
    val rows = if (query.isNotBlank()) hits.orEmpty() else listed
    val busy = if (query.isNotBlank()) hits == null else boxes.any { it.busy.value }
    // mails picked to act on together
    fun id(r: MailRow) = r.acc + "\n" + r.folder + "\n" + r.h.uid
    var picked by remember(boxes, query) { mutableStateOf(emptySet<String>()) }
    var erase by remember { mutableStateOf(false) }
    val chosen = rows.filter { id(it) in picked }
    val inTrash = !all && folders.firstOrNull { it.raw == folder }?.use == "Trash"
    fun remove(archive: Boolean) {
        chosen.forEach { MailBoxes.remove(it.acc, it.folder, it.h.uid, archive) }
        hits = hits?.filter { id(it) !in picked }
        picked = emptySet()
    }
    if (erase) AlertDialog(onDismissRequest = { erase = false }, containerColor = Color.Black, title = { Text(L("Delete for good?")) }, text = { Text("${chosen.size}") },
        confirmButton = { TextButton({ erase = false; remove(false) }) { Text(L("Delete")) } }, dismissButton = { TextButton({ erase = false }) { Text(L("Cancel")) } })
    LaunchedEffect(state, boxes, query) {
        if (query.isNotBlank()) return@LaunchedEffect
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 10 && listed.isNotEmpty() }.collect { near ->
            if (!near) return@collect
            val had = listed.size
            for (i in 0 until 5) {
                val c = cut()
                val go = boxes.filter { it.more.value && it.err.value.isBlank() && (boxes.size < 2 || it.heads.value.isEmpty() || it.oldest() >= c) }
                if (go.isEmpty() || listed.size > had + 10) break
                kotlinx.coroutines.coroutineScope { go.forEach { launch { MailBoxes.next(it) } } }
                kotlinx.coroutines.delay(300)
            }
        }
    }
    // new mail at the top is seen at once by who is at the top; without this the list would stay on the mail it was on
    val newest = rows.firstOrNull()?.let { it.acc + it.h.uid }
    remember(newest) { androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { if (state.firstVisibleItemIndex == 0) state.requestScrollToItem(0) } }
    val cur = folders.firstOrNull { it.raw == folder }
    androidx.activity.compose.BackHandler(searching) { searching = false; typed = ""; query = "" }
    androidx.activity.compose.BackHandler(picked.isNotEmpty()) { picked = emptySet() }
    androidx.activity.compose.BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    val grey = Color(0xFF9E9E9E)
    val pick = Color(0xFF1C1C1C)

    androidx.compose.material3.ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        androidx.compose.material3.ModalDrawerSheet(Modifier.width(300.dp), drawerShape = androidx.compose.ui.graphics.RectangleShape, drawerContainerColor = Color.Black, drawerContentColor = Color.White, drawerTonalElevation = 0.dp) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(end = 12.dp, bottom = 16.dp)) {
                Text(L("Mail"), Modifier.padding(20.dp), fontSize = 22.sp)
                @Composable fun entry(on: Boolean, icon: @Composable () -> Unit, name: String, count: Int, click: () -> Unit) =
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)).background(if (on) pick else Color.Transparent)
                        .clickable { click(); scope.launch { drawer.close() } }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { icon() }
                        Text(name, Modifier.weight(1f).padding(start = 18.dp), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (count > 0) Text(if (count > 99) "99+" else "$count", fontSize = 13.sp)
                    }
                val webs = MailStore.webs
                if (people.size + webs.size > 1) {
                    fun unread(a: MailStore.Account) = MailBoxes.of(a.user, "INBOX").heads.value.count { it.unread }
                    if (people.size > 1) entry(all, { Icon(Icons.Outlined.AllInbox, null) }, L("All inboxes"), people.sumOf { unread(it) }) { show(null) }
                    people.forEach { a -> entry(!all && a.user.equals(user, true) && folder == "INBOX", { Letter(a.user, 26) }, a.user, unread(a)) { show(a.user) } }
                    webs.forEach { u -> entry(false, { Icon(Icons.Outlined.Language, null) }, webMails.firstOrNull { it.second == u }?.first ?: u, 0) { openWeb(u) } }
                    androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color(0xFF2A2A2A))
                    Text(user, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), fontSize = 13.sp, color = grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                folders.sortedBy { f -> listOf("Inbox", "Flagged", "Important", "Sent", "Drafts", "All", "Junk", "Trash").indexOf(f.use).let { if (it < 0) 99 else it } }.forEach { f ->
                    entry(!all && f.raw == folder, { Icon(folderIcon(f), null) }, folderTitle(f), counts[f.raw] ?: 0) { show(user, f.raw) }
                }
                Row(Modifier.fillMaxWidth().clickable { editBar = true }.padding(horizontal = 20.dp, vertical = 14.dp)) { Icon(Icons.Outlined.Tune, null); Text(L("Edit bottom panel"), Modifier.padding(start = 20.dp), fontSize = 16.sp) }
                Row(Modifier.fillMaxWidth().clickable { MailStore.tint = !MailStore.tint }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Palette, null); Text(L("Color by sender"), Modifier.weight(1f).padding(start = 20.dp), fontSize = 16.sp); BSwitch(MailStore.tint) { MailStore.tint = it }
                }
            }
        }
    }) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (picked.isNotEmpty()) {
                        IconButton({ picked = emptySet() }) { Icon(Icons.Outlined.Close, L("Cancel")) }
                        Text("${chosen.size}", Modifier.weight(1f).padding(start = 8.dp), fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        IconButton({ picked = rows.mapTo(HashSet()) { id(it) } }) { Icon(Icons.Outlined.SelectAll, L("Select all")) }
                        IconButton({
                            val read = chosen.any { it.h.unread }
                            chosen.forEach { r -> MailBoxes.edit(r.acc, r.folder, r.h.uid) { it.copy(unread = !read) }; MailBoxes.act(r.acc, r.folder, r.h.uid) { it.flag(r.folder, r.h.uid, "Seen", read) } }
                            picked = emptySet()
                        }) { Icon(if (chosen.any { it.h.unread }) Icons.Outlined.MarkEmailRead else Icons.Outlined.MarkEmailUnread, L("Read")) }
                        if (!inTrash) IconButton({ remove(true) }) { Icon(Icons.Outlined.Archive, L("Archive")) }
                        IconButton({ if (inTrash) erase = true else remove(false) }) { Icon(Icons.Outlined.Delete, L("Delete")) }
                    } else if (searching) {
                        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                        IconButton({ searching = false; typed = ""; query = "" }) { Icon(Icons.Outlined.Close, null) }
                        OutlinedTextField(typed, { typed = it }, Modifier.weight(1f).focusRequester(focus), singleLine = true, shape = CircleShape, placeholder = { Text(L("Search in mail")) },
                            keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { query = typed.trim() }))
                    } else {
                        IconButton({ scope.launch { drawer.open() } }) { Icon(Icons.Outlined.Menu, null) }
                        Text(L("Search in mail"), Modifier.weight(1f).clickable { searching = true }.padding(vertical = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 18.sp)
                        Box(Modifier.padding(end = 6.dp)) { Letter(user, 38) { accounts = true } }
                    }
                }
                Row(Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (all) L("All inboxes") else cur?.let { folderTitle(it) } ?: L("Inbox"), Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    if (busy && rows.isNotEmpty()) Text(L("Updating…"), fontSize = 12.sp, color = grey)
                }
                (if (query.isNotBlank()) listOf("" to hitErr) else boxes.map { it.acc to it.err.value }).filter { it.second.isNotBlank() }.forEach { (acc, e) ->
                    val signIn = L("Sign in to Gmail again") in e
                    Text((if (boxes.size > 1 && acc.isNotBlank() && acc !in e) "$acc: " else "") + e + if (signIn) " · " + L("Tap to sign in") else "",
                        Modifier.fillMaxWidth().clickable(enabled = signIn) { whoAgain = acc; signingIn = true }.padding(horizontal = 18.dp, vertical = 6.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                }
                androidx.compose.material3.pulltorefresh.PullToRefreshBox(pulling, {
                    pulling = true
                    scope.launch { try { kotlinx.coroutines.coroutineScope { boxes.forEach { b -> launch { MailBoxes.refresh(b, true) } } } } finally { pulling = false } }
                }, Modifier.weight(1f)) {
                    LazyColumn(Modifier.fillMaxSize().dragSelect(state, rows.map { id(it) }, picked) { picked = it }, state = state, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 90.dp)) {
                        itemsIndexed(rows, key = { _, m -> m.acc + "\n" + m.folder + "\n" + m.h.uid }) { _, m ->
                            val h = m.h
                            val strong = if (h.unread) FontWeight.Bold else FontWeight.Normal
                            val ink = if (h.unread) Color.White else grey
                            val on = id(m) in picked
                            Row(Modifier.fillMaxWidth().background(if (on) pick else Color.Transparent).clickable {
                                if (picked.isNotEmpty()) { picked = if (on) picked - id(m) else picked + id(m); return@clickable }
                                if (h.unread) MailBoxes.opened(m.acc, m.folder, h.uid)
                                Nav.push(Screen.MailView(m.folder, h.uid, h.from, h.subject, h.date, m.acc))
                            }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                                Box(Modifier.padding(top = 4.dp)) {
                                    if (on) Box(Modifier.size(42.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Check, null, tint = Color.Black) }
                                    else Letter(h.from, 42)
                                }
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
                                            MailBoxes.edit(m.acc, m.folder, h.uid) { it.copy(starred = !h.starred) }
                                            MailBoxes.act(m.acc, m.folder, h.uid) { it.flag(m.folder, h.uid, "Flagged", !h.starred) }
                                        }, tint = if (h.starred) Color(0xFFFFC107) else grey)
                                    }
                                    // whose inbox it came to
                                    if (all) Text(m.acc, fontSize = 12.sp, color = if (MailStore.tint) mailColor(m.acc) else grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        // a wheel only while there is nothing to look at, or at the very end
                        if (busy && !pulling) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp, color = Color.White) } }
                        if (!busy && rows.isEmpty() && boxes.all { it.err.value.isBlank() }) item { Text(L("Nothing here"), Modifier.fillMaxWidth().padding(40.dp), color = grey) }
                    }
                }
                // pinned folders: a bar only once there is more than the inbox to switch between
                val pinned = if (all) emptyList() else barKeys.mapNotNull { k -> folders.firstOrNull { it.raw == k } }
                if (pinned.size > 1) Row(Modifier.fillMaxWidth().background(Color.Black).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    pinned.forEach { f ->
                        Row(Modifier.clip(RoundedCornerShape(18.dp)).background(if (folder == f.raw) pick else Color.Transparent)
                            .combinedClickable(onClick = { show(user, f.raw) }, onLongClick = { editBar = true }).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(folderIcon(f), null, Modifier.size(22.dp))
                            if (folder == f.raw) Text(folderTitle(f), Modifier.padding(start = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            val lift = if (!all && barKeys.size > 1) 66.dp else 14.dp
            // only the pencil, black like the rest: the white button with its word was far too loud
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = lift).size(52.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                .clickable { Nav.push(Screen.MailCompose("", "", "", "")) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Edit, L("Compose"), Modifier.size(22.dp), tint = Color.White)
            }
        }
    }
    var leave by remember { mutableStateOf<String?>(null) }
    if (accounts) androidx.compose.material3.ModalBottomSheet({ accounts = false }, containerColor = Color.Black, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            if (people.size > 1) Row(Modifier.fillMaxWidth().clickable { accounts = false; show(null) }.padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.AllInbox, null) }; Text(L("All inboxes"), Modifier.weight(1f).padding(start = 16.dp), fontSize = 16.sp); if (all) Icon(Icons.Outlined.Check, null)
            }
            people.forEach { a ->
                Row(Modifier.fillMaxWidth().clickable { accounts = false; show(a.user) }.padding(start = 24.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Letter(a.user, 38); Text(a.user, Modifier.weight(1f).padding(start = 16.dp), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!all && a.user.equals(user, true)) Icon(Icons.Outlined.Check, null)
                    IconButton({ leave = a.user }) { Icon(Icons.AutoMirrored.Outlined.Logout, L("Sign out"), tint = grey) }
                }
            }
            Row(Modifier.fillMaxWidth().clickable { accounts = false; add() }.padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Add, null) }; Text(L("Add another account"), Modifier.padding(start = 16.dp), fontSize = 16.sp) }
        }
    }
    leave?.let { a ->
        AlertDialog(onDismissRequest = { leave = null }, containerColor = Color.Black, title = { Text(L("Sign out")) }, text = { Text(a) },
            confirmButton = { TextButton({ leave = null; accounts = false; MailStore.signOut(a); MailBoxes.folder = "INBOX"; changed() }) { Text(L("Sign out")) } }, dismissButton = { TextButton({ leave = null }) { Text(L("Cancel")) } })
    }
    if (editBar) AlertDialog(onDismissRequest = { editBar = false }, containerColor = Color.Black, title = { Text(L("Edit bottom panel")) },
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
private fun GmailConnect(close: () -> Unit, /** The address that has to sign in once more. */ again: String = "", done: () -> Unit) {
    var web by remember { mutableStateOf<android.webkit.WebView?>(null) }
    var refused by remember { mutableStateOf(false) }
    var landed by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler { if (web?.canGoBack() == true) web?.goBack() else close() }
    LaunchedEffect(web) {
        val w = web ?: return@LaunchedEffect
        val known = MailStore.accounts().map { it.user.lowercase() }.toSet()
        var looked = 0
        while (true) {
            kotlinx.coroutines.delay(700)
            val u = android.net.Uri.parse(w.url.orEmpty())
            refused = u.host == "accounts.google.com" && ("/rejected" in u.path.orEmpty() || "disallowed_useragent" in u.toString())
            if (u.host != "mail.google.com") { landed = false; continue }
            landed = true
            Engine.cookies(MAIL_PROFILE).flush()
            val any = runCatching { MailStore.adopt(true) }.getOrDefault(false)
            // the account just added may take a moment to show up; signing in to one that is here already is fine too
            if (any && (MailStore.accounts().any { it.user.lowercase() !in known } || ++looked >= 3)) { done(); break }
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
                    w.settings.useWideViewPort = true; w.settings.loadWithOverviewMode = true
                    w.fill()
                    w.webViewClient = BlackPage()
                    val go = "continue=" + android.net.Uri.encode("https://mail.google.com/mail/")
                    w.loadUrl("https://accounts.google.com/" + if (MailStore.accounts().any { it.page >= 0 }) "AddSession?" + (if (again.isBlank()) "" else "Email=" + android.net.Uri.encode(again) + "&") + go else "ServiceLogin?service=mail&$go")
                    web = w
                }
            }, onRelease = { it.destroy() }, modifier = Modifier.fillMaxSize())
            if (landed) Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp) }
        }
    }
}

@Composable
private fun MailSetup(back: () -> Unit, openWeb: (String) -> Unit, done: () -> Unit) {
    val ctx = LocalContext.current
    var gmail by remember { mutableStateOf(false) }
    if (gmail) { GmailConnect({ gmail = false }, done = done); return }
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
        Row(verticalAlignment = Alignment.CenterVertically) { if (MailStore.configured) IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }; Text(L("Mail"), fontSize = 22.sp, fontWeight = FontWeight.Medium) }
        Box(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { gmail = true }.padding(16.dp), contentAlignment = Alignment.Center) {
            Text(L("Connect Gmail"), color = Color.Black, fontWeight = FontWeight.SemiBold)
        }
        Text(L("Or with an app password"), Modifier.padding(top = 24.dp), fontWeight = FontWeight.SemiBold)
        Text(L("The fastest and lightest way, for Gmail too: no page of Google is needed, mail comes directly. Google gives an app password when two-step sign-in is on."), Modifier.padding(top = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton({ runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://myaccount.google.com/apppasswords"))) } }) { Text(L("Get an app password from Google")) }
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

private val mailLink = Regex("""https?://[^\s<>"']+|[\w.+-]+@[\w-]+(?:\.[\w-]+)+""")
private fun escaped(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

/** A mail that is dark by its own design keeps its colours. */
private fun ownDark(html: String): Boolean {
    val c = Regex("""(?is)<body\b[^>]*?(?:bgcolor\s*=\s*["']?|background(?:-color)?\s*:\s*)#([0-9a-f]{6}|[0-9a-f]{3})\b""").find(html)?.groupValues?.get(1) ?: return false
    val x = (if (c.length == 3) c.map { "$it$it" }.joinToString("") else c).toInt(16)
    return ((x shr 16) * 299 + (x shr 8 and 255) * 587 + (x and 255) * 114) / 1000 < 90
}

/**
 * The page a mail is shown on. Light mails are turned black while their pictures keep their colours, and what some mails do to
 * their own page (a fixed height, a hidden overflow) is taken back, because it stops the scrolling.
 */
internal fun mailPage(b: MailBody): String {
    val text = b.html.isBlank()
    // the mail's own dark version would be turned light again
    val body = if (text) "<div style='white-space:pre-wrap'>" + buildString {
        var at = 0
        mailLink.findAll(b.text).forEach { m -> append(escaped(b.text.substring(at, m.range.first))); val u = m.value.trimEnd('.', ',', ')', ';'); append("<a href=\"" + escaped(if ("://" in u) u else "mailto:$u").replace("\"", "%22") + "\">" + escaped(u) + "</a>" + escaped(m.value.substring(u.length))); at = m.range.last + 1 }
        append(escaped(b.text.substring(at)))
    } + "</div>" else b.html.replace("prefers-color-scheme", "x-color-scheme", true)
    val turn = "filter:invert(1) hue-rotate(180deg)"
    val dark = if (!text && ownDark(b.html)) "html{background:#000}" else "html{background:#fff!important;$turn}img,video,[background],[style*=\"background-image\"],[style*=\"url(\"]{$turn}" +
        "[background] img,[style*=\"background-image\"] img,[style*=\"url(\"] img{filter:none}"
    return "<!DOCTYPE html><meta name='viewport' content='width=device-width,initial-scale=1'><style>$dark" +
        "html,body{height:auto!important;min-height:0!important;max-height:none!important;overflow:visible!important;position:static!important}" +
        "body{margin:0!important;padding:10px 14px 28px!important;color:#111;font-family:sans-serif;font-size:16px;line-height:1.45;overflow-wrap:anywhere}" +
        "img{max-width:100%!important;height:auto!important}pre{white-space:pre-wrap}a{color:#0b57d0}</style>" + body
}

@Composable
fun MailViewScreen(acc: String, folder: String, uid: Long, from: String, subject: String, date: Long) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var body by remember { mutableStateOf<MailBody?>(null) }
    var err by remember { mutableStateOf("") }
    var pics by remember { mutableStateOf(false) }
    var getting by remember { mutableStateOf("") }
    // the head makes room while a long mail is read
    var slim by remember { mutableStateOf(false) }
    LaunchedEffect(uid) {
        fun seen() {
            if (folder == "INBOX") app.booper.engine.Notifier.mailGone("i$acc:$uid")
            if (!MailBoxes.wasUnread(acc, folder, uid)) return // nothing to tell the server
            MailBoxes.edit(acc, folder, uid) { it.copy(unread = false) }
            MailBoxes.act(acc, folder, uid) { it.flag(folder, uid, "Seen", true) }
        }
        fun put(b: MailBody) { pics = MailStore.picsFrom(app.booper.engine.splitAddr(b.replyTo).second); body = b }
        val old = MailBoxes.kept(acc, folder, uid)
        if (old != null) { put(old); seen() }
        else runCatching { MailBoxes.body(acc, folder, uid) }.onSuccess { put(it); seen() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; err = it.message ?: "Error" }
    }
    // it is gone from the list at once, the server follows
    fun act(f: (app.booper.engine.MailBox) -> Unit) { MailBoxes.edit(acc, folder, uid) { null }; MailBoxes.act(acc, folder, uid, f); Nav.pop() }
    Amoled {
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(if (slim) subject else "", Modifier.weight(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton({ act { it.move(folder, uid, null) } }) { Icon(Icons.Outlined.Archive, null) }
            IconButton({ MailBoxes.remove(acc, folder, uid, false); Nav.pop() }) { Icon(Icons.Outlined.Delete, null) }
            IconButton({ MailBoxes.edit(acc, folder, uid) { it.copy(unread = true) }; MailBoxes.act(acc, folder, uid) { it.flag(folder, uid, "Seen", false) }; Nav.pop() }) { Icon(Icons.Outlined.MarkEmailUnread, null) }
        }
        val b = body
        androidx.compose.animation.AnimatedVisibility(!slim) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text(subject, fontSize = 21.sp, fontWeight = FontWeight.Medium, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Letter(from, 38)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(from, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text((b?.let { app.booper.engine.splitAddr(it.replyTo).second + " · " } ?: "") + mailTime(date), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (MailStore.accounts().size > 1) Text("→ $acc", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (b != null && !pics && Regex("(?i)(src|background)\\s*=\\s*[\"']?https?:|url\\([\"']?https?:").containsMatchIn(b.html)) Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Text(L("Show pictures"), Modifier.clickable { pics = true }.padding(end = 20.dp, top = 8.dp, bottom = 6.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                    Text(L("Always from this sender"), Modifier.clickable { MailStore.allowPics(app.booper.engine.splitAddr(b.replyTo).second); pics = true }.padding(top = 8.dp, bottom = 6.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                }
                if (b != null && b.attachments.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    b.attachments.forEach { name ->
                        Row(Modifier.clip(RoundedCornerShape(14.dp)).border(edge, RoundedCornerShape(14.dp)).clickable(enabled = getting.isBlank()) {
                            getting = name; val from = Nav.stack.lastOrNull()
                            feedScope.launch {
                                runCatching {
                                    val files = (b.files.ifEmpty { MailBoxes.body(acc, folder, uid).files })
                                    val f = files.firstOrNull { it.name == name } ?: error(L("The file could not be fetched"))
                                    withContext(Dispatchers.IO) { MailBoxes.attachment(name).apply { writeBytes(f.bytes) } }
                                }.onSuccess { if (Nav.stack.lastOrNull() == from) openFile(ctx, it, name) }.onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_LONG).show() }
                                getting = ""
                            }
                        }.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.AttachFile, null, Modifier.size(18.dp)); Text(if (getting == name) "…" else name, Modifier.padding(start = 6.dp).widthIn(max = 220.dp), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (err.isNotBlank()) Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            else if (b == null) androidx.compose.material3.CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), strokeWidth = 2.dp, color = Color.White)
            else {
                val page = remember(b) { mailPage(b) }
                // the page scrolls by itself, however long it is; wide ones are fitted and can be zoomed
                AndroidView(factory = { c -> android.webkit.WebView(c).apply {
                    layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.apply {
                        javaScriptEnabled = false; allowFileAccess = false; allowContentAccess = false
                        useWideViewPort = true; loadWithOverviewMode = true; setSupportZoom(true); builtInZoomControls = true; displayZoomControls = false
                    }
                    webViewClient = object : android.webkit.WebViewClient() {
                        override fun onPageCommitVisible(v: android.webkit.WebView, u: String?) { v.postDelayed({ v.alpha = 1f }, 60) }
                        override fun onPageFinished(v: android.webkit.WebView, u: String?) { v.alpha = 1f }
                        override fun shouldOverrideUrlLoading(v: android.webkit.WebView, r: android.webkit.WebResourceRequest): Boolean {
                            runCatching { c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, r.url)) }; return true
                        }
                    }
                    setOnScrollChangeListener { v, _, y, _, _ ->
                        // only when enough is left to scroll without the head, or it would come and go
                        @Suppress("DEPRECATION") val room = ((v as android.webkit.WebView).contentHeight * v.scale).toInt() - v.height
                        if (y > 80 && room > v.height) slim = true else if (y <= 0) slim = false
                    }
                } }, update = { w ->
                    val want = page to pics
                    if (w.tag != want) { w.tag = want; w.settings.blockNetworkImage = !pics; w.settings.blockNetworkLoads = !pics; w.alpha = 0f; w.loadDataWithBaseURL(null, page, "text/html", "utf-8", null); w.postDelayed({ w.alpha = 1f }, 1500) }
                }, onRelease = { it.destroy() }, modifier = Modifier.fillMaxSize())
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun quote() = "\n\n> " + (b?.text?.replace("\n", "\n> ").orEmpty())
            val re = if (subject.startsWith("Re:", true)) subject else "Re: $subject"
            MailPill(L("Reply")) { Nav.push(Screen.MailCompose(app.booper.engine.splitAddr(b?.replyTo ?: "").second, "", re, quote(), b?.messageId.orEmpty(), acc)) }
            MailPill(L("Reply all")) {
                val all = listOf(b?.replyTo.orEmpty(), b?.to.orEmpty()).joinToString(",").split(',').map { app.booper.engine.splitAddr(it).second }.filter { it.contains("@") && !it.equals(acc, true) }.distinct().joinToString(", ")
                Nav.push(Screen.MailCompose(all, "", re, quote(), b?.messageId.orEmpty(), acc))
            }
            MailPill(L("Forward")) { Nav.push(Screen.MailCompose("", "", if (subject.startsWith("Fwd:", true)) subject else "Fwd: $subject", "\n\n---------- Forwarded ----------\n" + from + "\n\n" + (b?.text.orEmpty()), "", acc)) }
        }
    }
    }
}

@Composable
private fun MailPill(label: String, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(22.dp)).background(Color(0xFF2B2B2E)).clickable { onClick() }.padding(horizontal = 18.dp, vertical = 14.dp)) { Text(label, fontSize = 15.sp) }
}

@Composable
fun MailComposeScreen(to0: String, cc0: String, subject0: String, body0: String, replyId: String = "", acc0: String = "") {
    var acc by remember { mutableStateOf(acc0.ifBlank { MailStore.user }) }
    var pickAcc by remember { mutableStateOf(false) }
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
                    runCatching { withContext(Dispatchers.IO) { (MailStore.account(acc) ?: error(L("Sign in again"))).send(to.trim(), cc0, subject, body, replyId) } }
                        .onSuccess { Toast.makeText(ctx, L("Sent"), Toast.LENGTH_SHORT).show(); Nav.pop() }
                        .onFailure { err = it.message ?: "Error" }
                    busy = false
                }
            }) { Icon(Icons.AutoMirrored.Outlined.Send, null) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Box {
                Row(Modifier.fillMaxWidth().clickable(enabled = MailStore.accounts().size > 1) { pickAcc = true }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(L("From"), Modifier.padding(end = 14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant); Letter(acc, 26); Text(acc, Modifier.padding(start = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                androidx.compose.material3.DropdownMenu(pickAcc, { pickAcc = false }, containerColor = Color.Black, border = edge) {
                    MailStore.accounts().forEach { a -> androidx.compose.material3.DropdownMenuItem({ Text(a.user) }, { acc = a.user; pickAcc = false }, leadingIcon = { Letter(a.user, 26) }) }
                }
            }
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
