@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.booper.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.BarChart
import app.booper.engine.LocalGroups
import app.booper.engine.LocalGroup
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Call
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.zIndex
import androidx.compose.material3.RadioButton
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowDown
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Chat
import app.booper.data.ChatMeta
import app.booper.data.Kind
import app.booper.data.Network
import app.booper.data.Prefs
import app.booper.data.Settings
import app.booper.data.Store
import app.booper.engine.Ai
import app.booper.engine.Engine
import app.booper.engine.Notifier
import app.booper.service.ActionReceiver
import kotlinx.coroutines.delay
import java.util.Calendar

object Ui {
    var space by mutableStateOf("inbox")
    var filter by mutableStateOf("all")
    var chatKey = ""
    /** The next photo, video or voice message can be opened only once. */
    var viewOnce by mutableStateOf(false)
    /** A message the next chat that opens scrolls to. */
    var jump by mutableStateOf("")
    /** Unsent texts, chat -> text; on disk too, so they are still there after the app was closed. */
    private fun draftPrefs() = Engine.appContext().getSharedPreferences("drafts", 0)
    val draftAt = androidx.compose.runtime.mutableStateMapOf<String, Long>()
    val drafts: androidx.compose.runtime.snapshots.SnapshotStateMap<String, String> by lazy {
        androidx.compose.runtime.mutableStateMapOf<String, String>().apply {
            draftPrefs().all.forEach { (k, v) -> (v as? String)?.split('\u0001', limit = 2)?.takeIf { it.size == 2 }?.let { put(k, app.booper.engine.Safe.unlock(it[1])); draftAt[k] = it[0].toLongOrNull() ?: 0L } }
        }
    }
    fun setDraft(key: String, text: String) {
        if (text == drafts[key].orEmpty()) return
        if (text.isBlank()) { drafts.remove(key); draftAt.remove(key); draftPrefs().edit().remove(key).apply(); return }
        val t = System.currentTimeMillis()
        drafts[key] = text; draftAt[key] = t; draftPrefs().edit().putString(key, "$t\u0001${app.booper.engine.Safe.lock(text)}").apply()
    }
    var replyTo by androidx.compose.runtime.mutableStateOf<app.booper.data.Message?>(null)
    val listState = androidx.compose.foundation.lazy.LazyListState()
    var query by mutableStateOf("")
    var searching by mutableStateOf(false)
    var sheetFor by mutableStateOf<String?>(null)
    val selected = androidx.compose.runtime.mutableStateListOf<String>()
    /** What the list shows at the moment, for "select all". */
    var listed: List<String> = emptyList()
    fun toggle(k: String) { if (k in selected) selected.remove(k) else selected.add(k) }
    var labelDialog by mutableStateOf(false)
    var newChat by mutableStateOf(false)
    var joinLink by mutableStateOf<String?>(null)
    private val shared = mutableStateOf<ShareData?>(null)
    /** Already marked on the page for choosing: the person picked in the system's share menu. */
    var sharePick: String? = null
    /** Waits for a chat to be chosen; once it is taken or called off, the page for choosing goes too. */
    var share: ShareData?
        get() = shared.value
        set(v) { shared.value = v; if (v == null) Nav.mainStack.remove(Screen.ShareTo) }
}

/** Content shared into Booper from another app (share sheet). */
data class ShareData(val text: String, val uris: List<android.net.Uri>)

fun spaceTitle(space: String): String = when {
    space == "inbox" -> L("Inbox"); space == "archive" -> L("Archive"); space == "lowp" -> L("Low Priority"); space == "snoozed" -> L("Snoozed")
    space == "reminders" -> L("Reminders"); space == "requests" -> L("Requests"); space == "locked" -> L("Locked"); space == HiddenVault.SPACE -> L("Hidden vault")
    space.startsWith("acc:") -> Store.account(space.drop(4))?.name ?: L("Account")
    space.startsWith("label:") -> Store.labels.value.firstOrNull { it.id == space.drop(6) }?.name ?: L("Label")
    else -> space
}

/** Digits of a phone number in international form (05555555555, +90 555 555 55 55 and 905555555555 all give 905555555555). */
fun normDigits(s: String): String {
    var d = s.filter { it.isDigit() }
    if (d.startsWith("00")) d = d.drop(2)
    else if (d.length == 11 && d.startsWith("0")) d = "90" + d.drop(1)
    else if (d.length == 10 && d.startsWith("5")) d = "90$d"
    return d
}

private val phoneRe = Regex("""^\+?[\d\s()\-]{7,}$""")

fun filterChats(space: String, all: List<Chat>, meta: Map<String, ChatMeta>, now: Long, unreadOnly: Boolean, q: String): List<Chat> {
    fun m(c: Chat) = meta[c.key] ?: ChatMeta()
    // one id of a merged person in Low Priority puts the whole person there
    val lowLinks = meta.values.filter { it.lowPriority && it.link.isNotBlank() }.map { it.link }.toSet()
    return all.asSequence().filter { c ->
        val x = m(c).let { x -> if (!x.lowPriority && x.link in lowLinks) x.copy(lowPriority = true) else x }; val snoozed = x.snoozeUntil > now
        // opened only for its info page, nothing written yet
        if (c.order < 0 && c.preview.isBlank() && !x.pinned && q.isBlank()) return@filter false
        if (c.preview.isBlank() && (c.time.isBlank() || c.time.startsWith("01.01.1970")) && c.title.removePrefix("+").let { t -> t.length >= 5 && t.all { it.isDigit() } } && !x.pinned && space == "inbox" && q.isBlank()) return@filter false
        if (isStoryChat(c.id)) return@filter false
        val searching = q.isNotBlank()
        // what is in the vault is seen in the vault only
        if (x.hidden != (space == HiddenVault.SPACE) || (space == HiddenVault.SPACE && HiddenVault.decoy)) return@filter false
        // a search leaves out Low Priority and the AI chats that are not in the inbox, unless it is told to look everywhere
        // one account's own list holds all of its chats, and a search there stays in it
        val one = space.startsWith("acc:")
        if (searching && space != "lowp" && !one && !searched(c, x)) return@filter false
        val base = (searching && !one) || when {
            space == "inbox" -> (c.key in AiInbox.kept || !AiInbox.away(c.accountId)) && !x.archived && !x.lowPriority && !snoozed && !x.hidden && (Store.account(c.accountId)?.network?.let { n -> app.booper.data.Prefs.v.netMode(n) } ?: 0).let { v -> v == 0 || (v == 1 && !c.group) }
            space == "archive" -> x.archived && !x.lowPriority
            space == "lowp" -> x.lowPriority
            space == "snoozed" -> snoozed && !x.lowPriority
            space == "reminders" -> x.reminderAt > 0
            space == "requests" -> (phoneRe.matches(c.title) || c.title.endsWith(" · Request")) && !x.archived && !x.lowPriority
            space == "locked" -> x.locked
            space == "all" -> true
            space.startsWith("acc:") -> c.accountId == space.drop(4)
            space.startsWith("label:") -> space.drop(6) in x.labels
            else -> true
        }
        base && (!unreadOnly || c.unread > 0 || x.markedUnread) &&
            (q.isBlank() || c.title.contains(q, true) || x.nick.contains(q, true) || (!x.locked && c.preview.contains(q, true)) ||
                app.booper.engine.Contacts.name(c.title).contains(q, true) || c.id.contains(q, true) ||
                (q.count { it.isDigit() } >= 4 && normDigits(q).let { nq -> nq.isNotEmpty() && (normDigits(c.title).contains(nq) || normDigits(c.id.substringBefore('@')).contains(nq)) }))
    }.toList().map { it to (if (it.time.isBlank() && it.order <= 0L) 0L else if (it.order > 1_000_000_000_000L) it.order else timeRank(it.time, it.order)) }
        .map { p -> if (p.first.id.startsWith("/c")) p.first to maxOf(p.second, ClaudeLast.at(p.first.accountId, p.first.id)) else p }
        // the archive: whatever was archived or wrote last is on top
        .map { p -> if (space == "archive" && q.isBlank()) p.first to maxOf(p.second, m(p.first).archivedAt) else p }
        .sortedWith(compareByDescending<Pair<Chat, Long>> { m(it.first).pinned }.thenByDescending { it.second }.thenBy { it.first.title }).map { it.first }
        .let { l ->
            // merged chats: one row per person, newest network on top, unread summed
            if (l.none { m(it).link.isNotBlank() }) return@let l
            val seen = HashSet<String>()
            l.mapNotNull { c ->
                val lk = m(c).link
                when {
                    lk.isBlank() -> c
                    !seen.add(lk) -> null
                    else -> {
                        val all = l.filter { m(it).link == lk }
                        // two ids on one network carry the same messages: count them once, and borrow the saved name and photo
                        val unread = all.groupBy { Store.account(it.accountId)?.network }.values.sumOf { g -> g.maxOf { it.unread.coerceAtLeast(0) } }
                        val named = all.firstOrNull { x -> app.booper.engine.Contacts.name(x.title).any { it.isLetter() } }
                        c.copy(unread = unread, title = if (app.booper.engine.Contacts.name(c.title).any { it.isLetter() }) c.title else named?.title ?: c.title,
                            avatar = c.avatar ?: all.firstNotNullOfOrNull { it.avatar })
                    }
                }
            }
        }
}

/** Swipe / quick actions. */
val swipeActions = listOf("archive", "mute", "pin", "read", "call", "video", "info", "lowp", "snooze", "none")
val favActions = listOf("call", "video", "info", "read", "mute", "pin", "archive", "locked", "none")
fun actionLabel(a: String) = when (a) {
    "archive" -> L("Archive"); "mute" -> L("Mute"); "pin" -> L("Pin"); "read" -> L("Read / unread")
    "lowp" -> L("Low Priority"); "snooze" -> L("Snooze 3 hours"); "call" -> L("Call"); "video" -> L("Video call"); "info" -> L("Chat info"); "locked" -> L("Locked chats"); else -> L("None")
}
fun actionIcon(a: String): ImageVector = when (a) {
    "archive" -> Icons.Outlined.Archive; "mute" -> Icons.Outlined.NotificationsOff; "pin" -> Icons.Outlined.PushPin
    "read" -> Icons.Outlined.MarkEmailRead; "lowp" -> Icons.Outlined.KeyboardDoubleArrowDown; "snooze" -> Icons.Outlined.Bedtime
    "call" -> Icons.Outlined.Call; "video" -> Icons.Outlined.Videocam; "info" -> Icons.Outlined.Info; "locked" -> Icons.Outlined.Lock; else -> Icons.Outlined.Close
}
fun actionColor(a: String) = when (a) {
    "archive" -> Color(0xFF2E7D5B); "mute" -> Color(0xFF5E5CE6); "pin" -> Color(0xFFB8860B); "read" -> Color(0xFF2E5BFF)
    "lowp" -> Color(0xFF6B6B70); "snooze" -> Color(0xFF8E44AD); "call", "video" -> Color(0xFF25A65B); "info", "locked" -> Color(0xFF6B6B70); else -> Color.DarkGray
}
/** Silent: muted here, or a channel muted in the account. */
private fun quiet(c: Chat) = Store.meta(c.key).muted || (c.key.endsWith("@newsletter") && c.mutedRemote)

fun runAction(a: String, c: Chat) {
    val k = c.key
    when (a) {
        "archive" -> Store.editMeta(k) { it.copy(archived = !it.archived) }
        "mute" -> if (quiet(c)) { Store.editMeta(k) { it.copy(muted = false) }; if (c.mutedRemote && k.endsWith("@newsletter")) app.booper.engine.Native.channelSound(k) } else Store.editMeta(k) { it.copy(muted = true) }
        "pin" -> Store.editMeta(k) { it.copy(pinned = !it.pinned) }
        "read" -> {
            // a merged person is read under every id; this is the "mark as read" that also counts in incognito mode
            val l = Store.linked(k)
            if (c.unread > 0 || l.any { Store.meta(it).markedUnread || (Store.chat(it)?.unread ?: 0) > 0 }) {
                l.forEach { x ->
                    if (Store.meta(x).markedUnread) Store.editMeta(x) { it.copy(markedUnread = false) }
                    if ((Store.chat(x)?.unread ?: 0) > 0) Engine.markRead(x)
                    Notifier.cancel(x)
                }
                Store.markSeen(l, true)
            } else Store.editMeta(k) { it.copy(markedUnread = true) }
        }
        "lowp" -> { val on = !Store.meta(k).lowPriority; Store.linked(k).forEach { x -> Store.editMeta(x) { it.copy(lowPriority = on, archived = false) } } }
        "snooze" -> Store.editMeta(k) { it.copy(snoozeUntil = System.currentTimeMillis() + 3 * 3_600_000L) }
        "call", "video" -> app.booper.engine.Calls.start(Nav.activity ?: Engine.appContext(), k, a == "video")
        "info" -> { val go = { Nav.push(Screen.ChatInfo(k)) }; if (Store.meta(k).locked && Prefs.v.chatLock) Nav.auth(L("Locked chat")) { go() } else go() }
        "locked" -> Nav.auth(L("Locked chats")) { Ui.space = "locked" }
    }
}

/** How far a row has to be slid before its action happens. */
private const val SWIPE_AT = 0.22f

@Composable
fun InboxScreen() {
    val pageCtx = androidx.compose.ui.platform.LocalContext.current
    val ringsOn by Prefs.s.collectAsState()
    if (ringsOn.inboxRings) RingsKeeper()
    val groups by LocalGroups.all.collectAsState()
    androidx.activity.compose.BackHandler(Ui.space == HiddenVault.SPACE) { HiddenVault.close() }
    // back from a space, locked chats among them, or from a filter returns to the inbox instead of leaving the app
    androidx.activity.compose.BackHandler((Ui.space != "inbox" || Ui.filter != "all") && Ui.space != HiddenVault.SPACE && Nav.mainStack.size <= 1) { Ui.space = "inbox"; Ui.filter = "all" }
    androidx.activity.compose.BackHandler(Ui.selected.isNotEmpty() || Ui.searching) { if (Ui.selected.isNotEmpty()) Ui.selected.clear() else { Ui.searching = false; Ui.query = "" } }
    val accounts by Store.accounts.collectAsState()
    val chatsMap by Store.chats.collectAsState()
    val meta by Store.meta.collectAsState()
    val status by Store.status.collectAsState()
    val s by Prefs.s.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    LaunchedEffect(Unit) { warmFeeds() }
    val enabledIds = accounts.filter { it.enabled }.map { it.id }.toSet()
    val all = chatsMap.filterKeys { it in enabledIds }.values.flatten()
    val folders by Store.labels.collectAsState()
    // a search looks at everything, inbox and archive together
    val everywhere = Ui.query.isNotBlank()
    val list = filterChats(Ui.space, all, meta, now, !everywhere && (Ui.filter == "unread" || Ui.filter == "unanswered"), Ui.query).let { l ->
        if (everywhere) l else when (Ui.filter) { "drafts" -> l.filter { Ui.drafts[it.key]?.isNotBlank() == true }; "groups" -> l.filter { it.group }; "dms" -> l.filter { !it.group }; else -> l }
    }
    val pinned = if (s.showFavorites && Ui.space == "inbox" && !Ui.searching) list.filter { meta[it.key]?.pinned == true }.sortedBy { meta[it.key]?.pinOrder ?: 0L } else emptyList()
    val rest = list - pinned.toSet()
    androidx.compose.runtime.SideEffect { Ui.listed = (pinned + rest).map { it.key } }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .let { if (Ui.sheetFor != null && Build.VERSION.SDK_INT >= 31) it.blur(18.dp) else it }.statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (Ui.searching) {
                val fr = remember { androidx.compose.ui.focus.FocusRequester() }
                val kb = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                LaunchedEffect(Unit) { fr.requestFocus(); kb?.show() }
                TextField(Ui.query, { Ui.query = it }, Modifier.weight(1f).focusRequester(fr), placeholder = { Text(if (Ui.space.startsWith("acc:")) L("Search in %s").format(spaceTitle(Ui.space)) else L("Search chats")) }, singleLine = true,
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent))
                IconButton({ Ui.searching = false; Ui.query = "" }) { Icon(Icons.Outlined.Close, null) }
            } else {
                val corner = app.booper.data.Extra.text("corner")
                val ctx = androidx.compose.ui.platform.LocalContext.current
                if (corner.isNotEmpty()) Box(Modifier.padding(end = 12.dp).clip(CircleShape).clickable { goShortcut(corner, ctx) { Nav.push(it) } }.padding(4.dp)) {
                    if (corner == "claude") NetBadge(app.booper.data.Network.CLAUDE_WEB, size = 28.dp)
                    else Icon(if (corner == "mail") Icons.Outlined.Mail else if (corner == "feed") Icons.Outlined.DynamicFeed else Icons.Outlined.AutoAwesome, L(barItems.first { it.first == corner }.second), Modifier.size(28.dp))
                }
                Box(Modifier.weight(1f)) {
                    var places by remember { mutableStateOf(false) }
                    var arrange by remember { mutableStateOf(false) }
                    val buzz = LocalHapticFeedback.current
                    fun change() { if (s.haptics) buzz.performHapticFeedback(HapticFeedbackType.LongPress); arrange = true; places = true }
                    Row(Modifier.clip(RoundedCornerShape(14.dp)).combinedClickable(onLongClick = { change() }) { arrange = false; places = true }, verticalAlignment = Alignment.CenterVertically) {
                        Text(spaceTitle(Ui.space), fontSize = 27.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(20.dp))
                    }
                    // chats and assistants: everything else stands behind the last line. Holding a line opens the changes to the list
                    DropdownMenu(places, { places = false; arrange = false }, containerColor = Color.Black, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3A3A3C))) {
                        val off = app.booper.data.Extra.text("places_off").split(',').filter { it.isNotEmpty() }.toSet()
                        val order = app.booper.data.Extra.text("places_order").split(',')
                        val here = accounts.filter { it.enabled }
                        fun assistant(a: app.booper.data.Account) = a.network in aiSites || a.network.kind == Kind.AI
                        val natural = listOf("inbox", "archive") + here.filter { !assistant(it) }.map { "acc:" + it.id } + here.filter { assistant(it) }.map { "acc:" + it.id }
                        val ids = order.filter { it in natural }.distinct().toMutableList()
                        // an account that is new since then goes behind the line it normally follows
                        natural.forEachIndexed { i, id -> if (id !in ids) ids.add(if (i == 0) 0 else ids.indexOf(natural[i - 1]) + 1, id) }
                        ids.filter { arrange || it !in off }.forEach { id -> androidx.compose.runtime.key(id) {
                            val a = here.firstOrNull { "acc:" + it.id == id }
                            val gone = id in off
                            Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = { change() }) {
                                if (arrange) return@combinedClickable
                                places = false
                                if (a != null && a.network in aiSites) Nav.push(aiScreen(a.network, a.id)) else { Ui.filter = "all"; Ui.query = ""; Ui.space = id }
                            }.padding(start = 12.dp, end = if (arrange) 2.dp else 16.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Row(Modifier.graphicsLayer { alpha = if (gone) 0.4f else 1f }.let { if (arrange) it.weight(1f) else it }, verticalAlignment = Alignment.CenterVertically) {
                                    if (a != null) NetTile(a.network, 24.dp, a.id) else Icon(if (id == "inbox") Icons.Outlined.Inbox else Icons.Outlined.Archive, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.width(12.dp))
                                    Text(a?.name ?: if (id == "inbox") L("Inbox") else L("Archive"), Modifier.widthIn(max = if (arrange) 130.dp else 220.dp), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (Ui.space == id) FontWeight.Bold else FontWeight.Normal)
                                }
                                if (arrange) {
                                    fun move(by: Int) { val l = ids.toMutableList(); val i = l.indexOf(id); val to = i + by; if (to in l.indices) { l.removeAt(i); l.add(to, id); app.booper.data.Extra.put("places_order", l.joinToString(",")) } }
                                    IconButton({ move(-1) }, Modifier.size(36.dp)) { Icon(Icons.Outlined.KeyboardArrowUp, L("Up")) }
                                    IconButton({ move(1) }, Modifier.size(36.dp)) { Icon(Icons.Outlined.KeyboardArrowDown, L("Down")) }
                                    // the inbox always stays
                                    if (id != "inbox") IconButton({ app.booper.data.Extra.put("places_off", (if (gone) off - id else off + id).joinToString(",")) }, Modifier.size(36.dp)) { Icon(if (gone) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (gone) L("Show") else L("Hide")) }
                                    else Spacer(Modifier.width(36.dp))
                                }
                            }
                        } }
                        if (arrange) DropdownMenuItem(leadingIcon = { Icon(Icons.Outlined.Check, null) }, text = { Text(L("Done"), fontSize = 17.sp) }, onClick = { arrange = false })
                        else DropdownMenuItem(leadingIcon = { Icon(Icons.Outlined.MoreHoriz, null) }, text = { Text(L("More"), fontSize = 17.sp) }, onClick = { places = false; Nav.push(Screen.Spaces) })
                    }
                }
                if (Ui.space.startsWith("acc:")) IconButton({ Ui.searching = true }) { Icon(Icons.Outlined.Search, L("Search")) }
                IconButton({ if (accounts.isEmpty()) Nav.push(Screen.Accounts) else Nav.push(Screen.NewChat) }) { Icon(Icons.Outlined.EditNote, L("New chat"), Modifier.size(30.dp)) }
            }
        }
        if (s.folderBar && !Ui.searching && accounts.isNotEmpty() && (Ui.space == "inbox" || Ui.space.startsWith("label:")))
            FolderBar(all, meta, folders)
        HumanLines()
        accounts.filter { it.enabled && !it.loggedIn && it.network.kind != Kind.AI && (it.network.kind != Kind.WEB || app.booper.engine.Engine.gaveUp(it.id)) }.forEach { a ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).clickable { Nav.push(Screen.Login(a.id)) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                NetTile(a.network, 32.dp, a.id); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.name, fontWeight = FontWeight.SemiBold)
                    Text(status[a.id] ?: L("Login required"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(L("Connect"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
        }
        if (accounts.isEmpty()) {
            Column(Modifier.fillMaxWidth().weight(1f).padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.booper.R.drawable.fg_default), null, Modifier.size(150.dp))
                Text(L("All your chats in one place"), fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Spacer(Modifier.height(30.dp))
                androidx.compose.material3.Button({ Nav.push(Screen.Accounts) }, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    contentPadding = PaddingValues(horizontal = 32.dp, vertical = 16.dp)) { Text(L("Add account"), fontSize = 18.sp) }
            }
        } else {
            // a list that fits stands still
            val more by remember { androidx.compose.runtime.derivedStateOf { Ui.listState.canScrollForward || Ui.listState.canScrollBackward } }
            LazyColumn(Modifier.weight(1f).vScrollbar(Ui.listState).pointerInput(Unit) {
            // a sideways swipe goes a page along: on the empty part of the list, or on the rows when they have no action of their own
            var dx = 0f
            sideways(onStart = { dx = 0f }, onEnd = {
                if (app.booper.data.Prefs.v.swipePages && !Ui.searching && Ui.selected.isEmpty()) {
                    if (kotlin.math.abs(dx) > 90.dp.toPx()) pageStep("", if (dx < 0) 1 else -1, pageCtx)
                }
            }) { _, d -> dx += d }
        }.pointerInput(Ui.selected.isNotEmpty()) {
            if (Ui.selected.isEmpty()) return@pointerInput
            val zone = 96.dp.toPx(); val slop = viewConfiguration.touchSlop
            val first = androidx.compose.ui.input.pointer.PointerEventPass.Initial
            fun keyAt(y: Float) = Ui.listState.layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }?.key?.let { it as? String }?.takeIf { '|' in it }
            awaitPointerEventScope { while (true) {
                val down = awaitFirstDown(requireUnconsumed = false, pass = first)
                // over the pictures, in a list too short to scroll, or after a short hold the finger selects; else it scrolls
                var select = down.position.x < zone || (!Ui.listState.canScrollForward && !Ui.listState.canScrollBackward)
                var moving = false; var scrolls = false
                val was = Ui.selected.toSet(); val from = keyAt(down.position.y); val add = from != null && from !in was
                while (true) {
                    val ev = awaitPointerEvent(first)
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) { if (moving) ch.consume(); break }
                    if (!moving && !scrolls && (ch.position - down.position).getDistance() > slop) { if (ch.uptimeMillis - down.uptimeMillis > 180) select = true; if (select && from != null) moving = true else scrolls = true }
                    if (!moving) continue
                    ev.changes.forEach { it.consume() }
                    // everything between the first row and the finger, so going back undoes it
                    val keys = Ui.listState.layoutInfo.visibleItemsInfo.mapNotNull { (it.key as? String)?.takeIf { k -> '|' in k } }
                    val a = keys.indexOf(from); val b = keys.indexOf(keyAt(ch.position.y) ?: keys.lastOrNull().takeIf { ch.position.y > size.height / 2 } ?: keys.firstOrNull())
                    if (b >= 0) {
                        val run = keys.subList(minOf(if (a < 0) b else a, b), maxOf(a, b) + 1).toSet()
                        val now = if (add) was + run else was - run
                        // the last one stays: without any the selection would end under the finger
                        if (now.isNotEmpty() && now != Ui.selected.toSet()) { Ui.selected.clear(); Ui.selected.addAll(now) }
                    }
                }
            } }
        }, state = Ui.listState, contentPadding = PaddingValues(bottom = 12.dp), userScrollEnabled = more) {
            if (Ui.space == HiddenVault.SPACE && Ui.query.isBlank()) item { MenuRow(Icons.Outlined.Lock, L("Decoy PIN"), sub = L("A second PIN that opens an empty vault")) { HiddenVault.askDecoy = true } }
            if (pinned.isNotEmpty()) item {
                val rows = if (s.favRows == 1 || pinned.size <= 4) 1 else 2
                val onMoveFav: (Int, Int) -> Unit = { from, to ->
                    val l = pinned.toMutableList(); val it2 = l.removeAt(from); l.add(to.coerceIn(0, l.size), it2)
                    l.forEachIndexed { i, x -> Store.editMeta(x.key) { m -> m.copy(pinOrder = i + 1L) } }
                }
                Box {
                    if (rows == 1) LazyRow(contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(pinned, key = { it.key }) { c -> Favorite(c, meta[c.key] ?: ChatMeta(), s, pinned.indexOf(c), 1, onMoveFav) }
                    } else androidx.compose.foundation.lazy.grid.LazyHorizontalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
                        Modifier.fillMaxWidth().height(262.dp), contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        gridItems(pinned, key = { it.key }) { c -> Favorite(c, meta[c.key] ?: ChatMeta(), s, pinned.indexOf(c), 2, onMoveFav) }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
            // what came in and is not read yet, told in one line; the whole of it is one tap away
            if (Recap.on && Ui.space == "inbox" && Ui.query.isBlank()) {
                val fresh = list.filter { it.unread > 0 && meta[it.key]?.locked != true && !app.booper.engine.Crowds.left(it.key) }
                if (fresh.isNotEmpty()) item(key = "recap") {
                    Row(Modifier.fillMaxWidth().clickable { Nav.push(Screen.Recap) }.padding(horizontal = 22.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Summarize, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(10.dp))
                        Text(L("Recap") + " · " + L("%d messages in %d chats").format(fresh.sumOf { it.unread }, fresh.size), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (Ui.query.isNotBlank()) {
                val nd = normDigits(Ui.query)
                val wa = accounts.firstOrNull { it.network == Network.WHATSAPP && it.loggedIn }
                if (wa != null && Ui.query.count { it.isDigit() } >= 8 && Ui.query.all { it.isDigit() || it in "+ ()-" } && list.none { normDigits(it.title) == nd || normDigits(it.id.substringBefore('@')) == nd }) item(key = "numrow") {
                    NewRow(Icons.Outlined.Mail, L("Message") + " +$nd · WhatsApp") {
                        val key = "${wa.id}|$nd@s.whatsapp.net"
                        if (Store.chat(key) == null) Store.addChat(Chat(wa.id, "$nd@s.whatsapp.net", "+$nd", "", "", 0, null, false, false, System.currentTimeMillis()))
                        Ui.searching = false; Ui.query = ""; Nav.openChat(key)
                    }
                }
            }
            // local groups stand among the chats, where the newest message of their members puts them
            if (groups.isNotEmpty() && Ui.space == "inbox" && Ui.query.isBlank() && Ui.filter == "all") {
                fun rank(c: Chat) = if (c.order > 1_000_000_000_000L) c.order else timeRank(c.time, c.order)
                val mixed = ArrayList<Any>(rest)
                groups.map { g -> g to (g.members.mapNotNull { Store.chat(it) }.maxOfOrNull { rank(it) } ?: 0L) }.sortedByDescending { it.second }.forEach { (g, at) ->
                    mixed.add(mixed.indexOfFirst { it is Chat && meta[it.key]?.pinned != true && rank(it) < at }.let { if (it < 0) mixed.size else it }, g) }
                items(mixed, key = { (it as? Chat)?.key ?: ("lg:" + (it as LocalGroup).id) }) { x -> Box(Modifier.animateItem()) { if (x is Chat) SwipeRow(x, meta[x.key] ?: ChatMeta(), s) else LocalGroupRow(x as LocalGroup) } }
            } else items(rest, key = { it.key }) { c -> Box(Modifier.animateItem()) { SwipeRow(c, meta[c.key] ?: ChatMeta(), s) } }
            if (Ui.searching && Ui.query.length >= 2 && Ui.space != HiddenVault.SPACE) messageHits(Store.messages.value.filterKeys { k -> if (Ui.space.startsWith("acc:")) k.startsWith(Ui.space.drop(4) + "|") && !Store.meta(k).hidden else Store.chat(k)?.let { searched(it, Store.meta(k)) } ?: !AiInbox.away(k.substringBefore('|')) }, Ui.query) { k -> Ui.searching = false; Ui.query = ""; Nav.openChat(k) }
            if (list.isEmpty()) item {
                Text(if (Ui.space == "requests") L("Message requests and chats from unknown numbers show up here.") else L("No chats here"),
                    Modifier.fillMaxWidth().padding(40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        }
        if (Ui.selected.isNotEmpty()) SelectBar() else BottomBar(Ui.filter != "all")
    }
    Ui.sheetFor?.let { ChatActions(it) }
    }
    if (Ui.labelDialog) CreateLabelDialog { Ui.labelDialog = false }
    if (Ui.newChat) NewChatDialog { Ui.newChat = false }
    Ui.joinLink?.takeIf { inviteNetwork(it) == null }?.let { JoinDialog(it) { Ui.joinLink = null } }
}

/** Join a WhatsApp/Telegram group or channel from an invite link. */
@Composable
fun JoinDialog(initial: String, onDismiss: () -> Unit) {
    val accounts by Store.accounts.collectAsState()
    var link by remember { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val net = when { "whatsapp.com" in link -> Network.WHATSAPP; "t.me" in link || "telegram.me" in link || link.startsWith("tg:") -> Network.TELEGRAM; else -> null }
    val acc = accounts.firstOrNull { it.network == net && it.loggedIn }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(L("Join with link")) }, text = {
        Column {
            OutlinedTextField(link, { link = it; if (inviteNetwork(it.trim()) != null) Ui.joinLink = it.trim() }, label = { Text("chat.whatsapp.com/… · t.me/… · discord.gg/…") }, singleLine = true)
            Spacer(Modifier.height(8.dp))
            Text(when { net == null -> L("Paste a WhatsApp or Telegram invite link"); acc == null -> L("No connected account for this network"); else -> acc.name },
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            err?.let { Text(it, color = Color(0xFFFF6B6B)) }
        }
    }, confirmButton = {
        TextButton({
            if (acc == null || busy) return@TextButton
            busy = true
            app.booper.engine.Native.join(acc.id, link.trim()) { e ->
                busy = false
                if (e != null) err = e else onDismiss()
            }
        }, enabled = acc != null && !busy) { Text(if (busy) L("Working…") else L("Join")) }
    }, dismissButton = { TextButton(onDismiss) { Text(L("Cancel")) } })
}

@Composable
fun NewChatDialog(onDismiss: () -> Unit) {
    val accounts by Store.accounts.collectAsState()
    var wa by remember { mutableStateOf<String?>(null) }
    var phone by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onDismiss) { Text(L("Cancel")) } }, title = { Text(if (wa == null) L("New chat") else "WhatsApp") }, text = {
        if (wa != null) Column {
            OutlinedTextField(phone, { phone = it }, label = { Text(L("Phone number with country code")) }, singleLine = true)
            TextButton({
                val d = phone.filter { it.isDigit() }
                if (d.length >= 8) {
                    val key = "$wa|$d@s.whatsapp.net"
                    if (Store.chat(key) == null) Store.addChat(Chat(wa!!, "$d@s.whatsapp.net", "+$d", "", "", 0, null, false, false, System.currentTimeMillis()))
                    onDismiss(); Nav.openChat(key)
                }
            }) { Text(L("Start chat")) }
        } else LazyColumn {
            item {
                Row(Modifier.fillMaxWidth().clickable { onDismiss(); Ui.joinLink = "" }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(30.dp)); Spacer(Modifier.width(14.dp)); Text(L("Join with link"), fontSize = 17.sp)
                }
            }
            items(accounts.filter { it.enabled }) { a ->
                Row(Modifier.fillMaxWidth().clickable {
                    when {
                        a.network.kind == Kind.AI -> { onDismiss(); Nav.openChat(Ai.newChat(a)) }
                        a.network == Network.WHATSAPP -> wa = a.id
                        a.network.kind == Kind.WEB -> { onDismiss(); Nav.push(Screen.Web(a.id)) }
                        else -> { onDismiss(); Ui.space = "acc:${a.id}"; Ui.searching = true }
                    }
                }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    NetTile(a.network, 30.dp); Spacer(Modifier.width(14.dp)); Text(a.name, fontSize = 17.sp)
                }
            }
        }
    })
}

@Composable
private fun Favorite(c: Chat, m: ChatMeta, s: Settings, index: Int, rows: Int, onMove: (Int, Int) -> Unit) {
    val acc = Store.account(c.accountId)
    var off by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val stepPx = with(androidx.compose.ui.platform.LocalDensity.current) { 98.dp.toPx() }
    val hap = LocalHapticFeedback.current
    // pulled up or down: an action each way, only when pulled far enough
    var pull by remember { mutableStateOf(0f) }
    val farPx = stepPx * 0.75f
    val act = if (pull < 0) s.favUp else s.favDown
    val cNow by androidx.compose.runtime.rememberUpdatedState(c)
    var big by remember(c.key) { mutableStateOf(false) }
    fun seeFace() = Store.meta(c.key).let { s.inboxRings && cNow.avatarSrc() != null && !it.locked && !it.obscure && !s.obscureAll && ringed(cNow) != null }
    if (big) c.avatarSrc()?.let { FaceFly(c, it, null, { Nav.push(Screen.ChatInfo(c.key)) }) { big = false } }
    Column(Modifier.width(84.dp).zIndex(if (dragging) 1f else 0f)
        .graphicsLayer { translationX = off; translationY = (pull * 0.35f).coerceIn(-40f, 40f); scaleX = if (dragging) 1.1f else 1f; scaleY = if (dragging) 1.1f else 1f; alpha = if (dragging) 0.9f else 1f }
        .clickable { Nav.openChat(c.key) }
        .pointerInput(c.key, s.favUp, s.favDown) {
            detectVerticalDragGestures(onDragStart = { pull = 0f }, onDragCancel = { pull = 0f }, onDragEnd = {
                val a = if (pull < 0) s.favUp else s.favDown; val go = Math.abs(pull) >= farPx
                pull = 0f; if (go) runAction(a, cNow)
            }) { ch, d ->
                ch.consume(); val was = Math.abs(pull) >= farPx; pull += d
                if (!was && Math.abs(pull) >= farPx && s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }
        .pointerInput(c.key, index, Panes.on) {
            // held sideways a favorite is carried into a column instead
            if (Panes.on) return@pointerInput
            // held on the face of someone with a story and let go: the picture
            var onFace = false
            detectDragGesturesAfterLongPress(
                onDragStart = { dragging = true; onFace = it.y < 80.dp.toPx() },
                onDrag = { ch, d -> ch.consume(); off += d.x },
                onDragEnd = {
                    val moved = Math.round(off / stepPx)
                    dragging = false
                    if (moved == 0 && Math.abs(off) < 20f) { if (onFace && seeFace()) big = true else Ui.sheetFor = c.key } else onMove(index, index + moved * rows)
                    off = 0f
                },
                onDragCancel = { dragging = false; off = 0f })
        },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.paneSource(Screen.Chat(c.key), c.name(), { Nav.openChat(c.key) }, { Ui.sheetFor = c.key }) { if (c.group && c.avatarSrc() == null) GroupDefault(44.dp) else Avatar(c.avatarSrc(), c.name(), 44.dp, acc?.network, m.locked, accId = c.accountId) }) {
            if (c.group && c.avatarSrc() == null) GroupDefault(80.dp) else Avatar(c.avatarSrc(), c.name(), 80.dp, null, m.locked)
            var tale by remember(c.key) { mutableStateOf(false) }
            if (tale) TaleOf(c) { tale = false }
            if (s.inboxRings) ringed(c)?.let { Box(Modifier.size(80.dp).storyEdge(it).then(if (m.locked) Modifier else Modifier.clip(CircleShape).clickable { tale = true })) }
            if (s.inboxRings && !m.locked) SongMark(c, 80.dp, Modifier.align(Alignment.TopCenter).offset(y = (-6).dp))
            if (c.unread > 0 || m.markedUnread) Box(Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(3.dp).clip(CircleShape).background(if (m.muted) Color.Black else MaterialTheme.colorScheme.onSurface).then(if (m.muted) Modifier.border(1.dp, Color.Gray, CircleShape) else Modifier))
            if (acc != null && s.netBadges) NetBadge(acc.network, Modifier.align(Alignment.BottomEnd), 24.dp, acc.id)
            val p = (Math.abs(pull) / farPx).coerceIn(0f, 1f)
            if (p > 0.15f && act != "none") Box(Modifier.size(80.dp).clip(CircleShape).background(if (p >= 1f) actionColor(act) else Color.Black.copy(alpha = 0.7f * p)), contentAlignment = Alignment.Center) {
                Icon(actionIcon(act), actionLabel(act), Modifier.size((22 + 12 * p).dp).graphicsLayer { alpha = p }, tint = Color.White)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(if (Math.abs(pull) >= farPx) actionLabel(act) else c.name(), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
    }
}

@Composable
private fun SwipeRow(c: Chat, m: ChatMeta, s: Settings) {
    val hap = LocalHapticFeedback.current
    // to the left goes to the archive (and back from it to the right); to the right is free in every other list
    if (s.swipePages) {
        if (Ui.space == "archive" || s.rowRight == "none") ChatRow(c, m, s) else PullRow(c, m, s)
        return
    }
    var rowWidth by remember { mutableStateOf(0) }
    val box = remember { arrayOfNulls<androidx.compose.material3.SwipeToDismissBoxState>(1) }
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        if (v != SwipeToDismissBoxValue.Settled && kotlin.math.abs(runCatching { box[0]?.requireOffset() }.getOrNull() ?: 0f) < rowWidth * SWIPE_AT) return@rememberSwipeToDismissBoxState false
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> { runAction(s.swipeRight, c); if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress) }
            SwipeToDismissBoxValue.EndToStart -> { runAction(s.swipeLeft, c); if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress) }
            else -> {}
        }
        false
    }, positionalThreshold = { it * SWIPE_AT })
    box[0] = state
    // a row only starts to move on a clearly sideways swipe, so scrolling does not drag it
    val base = androidx.compose.ui.platform.LocalViewConfiguration.current
    val firm = remember(base) { object : androidx.compose.ui.platform.ViewConfiguration by base { override val touchSlop: Float get() = base.touchSlop * 3f } }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalViewConfiguration provides firm) { SwipeToDismissBox(state, modifier = Modifier.onSizeChanged { rowWidth = it.width }, enableDismissFromStartToEnd = s.swipeRight != "none", enableDismissFromEndToStart = s.swipeLeft != "none",
        backgroundContent = {
            val dir = state.dismissDirection
            val act = if (dir == SwipeToDismissBoxValue.StartToEnd) s.swipeRight else s.swipeLeft
            // full as soon as letting go would do it
            val p = if (rowWidth == 0) 0f else (kotlin.math.abs(runCatching { state.requireOffset() }.getOrDefault(0f)) / (rowWidth * SWIPE_AT)).coerceIn(0f, 1f)
            val armed = p >= 1f
            val scale by androidx.compose.animation.core.animateFloatAsState(if (armed) 1.25f else 0.7f + 0.3f * p, label = "swipeIcon")
            val bg = Color.Black
            if (dir != SwipeToDismissBoxValue.Settled) Box(Modifier.fillMaxSize().background(bg).padding(horizontal = 30.dp),
                contentAlignment = if (dir == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(actionIcon(act), null, tint = Color.White, modifier = Modifier.size(26.dp).graphicsLayer(scaleX = scale, scaleY = scale))
                    Spacer(Modifier.height(4.dp))
                    Text(actionLabel(act), color = Color.White.copy(alpha = p.coerceIn(0.4f, 1f)), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }) { ChatRow(c, m, s) } }
}

/** A row that is pulled to the right for its action; a swipe to the left is left to the list. */
@Composable
private fun PullRow(c: Chat, m: ChatMeta, s: Settings) {
    val hap = LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var dx by remember { mutableStateOf(0f) }
    val far = with(androidx.compose.ui.platform.LocalDensity.current) { 96.dp.toPx() }
    val cNow by androidx.compose.runtime.rememberUpdatedState(c)
    Box(Modifier.pointerInput(c.key, s.rowRight) {
        fun back() { scope.launch { androidx.compose.animation.core.animate(dx, 0f) { v, _ -> dx = v } } }
        sideways(can = { it > 0 && Ui.selected.isEmpty() }, onEnd = { if (dx >= far) runAction(s.rowRight, cNow); back() }, onCancel = { back() }) { _, d ->
            val was = dx >= far
            dx = (dx + d).coerceIn(0f, far * 1.5f)
            if (!was && dx >= far && s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }) {
        val p = (dx / far).coerceIn(0f, 1f)
        if (dx > 0f) Row(Modifier.matchParentSize().background(if (p >= 1f) actionColor(s.rowRight) else Color.Black).padding(start = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(actionIcon(s.rowRight), actionLabel(s.rowRight), Modifier.size((20 + 8 * p).dp).graphicsLayer { alpha = p }, tint = Color.White)
        }
        Box(Modifier.graphicsLayer { translationX = dx }) { ChatRow(c, m, s) }
    }
}

/** The time beside a chat; what only the network's own words say ("Yesterday") is read back into a date first. */
private fun chatTime(c: Chat): String {
    val ai = if (c.id.startsWith("/c")) ClaudeLast.at(c.accountId, c.id) else 0L
    if (ai > maxOf(c.order, 1_000_000_000_000L)) return stamp(ai)
    if (c.time.isBlank()) return ""
    val at = if (c.order > 1_000_000_000_000L) c.order else timeRank(c.time, 0L)
    return if (at > 1_000_000_000_000L) stamp(at) else c.time
}

private val senderRe = Regex("""^([^:\n]{1,28}):\s+(.+)$""", RegexOption.DOT_MATCHES_ALL)


@Composable
fun ChatRow(c: Chat, m: ChatMeta, s: Settings) {
    val acc = Store.account(c.accountId)
    val unread = c.unread > 0 || m.markedUnread
    val hap = LocalHapticFeedback.current
    val av = if (s.compact) 46.dp else s.avatarSize.dp
    val mv by Engine.mediaVersion.collectAsState()
    // an unsent text shows in the row, except while its chat is open next to the list
    val draft = Ui.drafts[c.key]?.takeIf { it.isNotBlank() && !Engine.isOpen(c.key) }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
            .combinedClickable(onClick = { if (Ui.selected.isNotEmpty()) Ui.toggle(c.key) else Nav.openChat(c.key) },
                onLongClick = { if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); if (Ui.selected.isNotEmpty()) Ui.toggle(c.key) else Ui.sheetFor = c.key })
            .padding(start = 16.dp),
        verticalAlignment = Alignment.Top
    ) {
        val gsrc = if (mv >= 0) c.avatarSrc() else null
        // a tap on the picture shows it large, holding it opens the page about the chat; both grow out of it
        val spot = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
        val screen = androidx.compose.ui.platform.LocalView.current
        var big by remember(c.key) { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
        // a face with a ring opens the story, as in the chat itself
        var tale by remember(c.key) { mutableStateOf(false) }
        if (tale) TaleOf(c) { tale = false }
        fun place() = spot[0]?.takeIf { it.isAttached }?.let { l -> androidx.compose.ui.geometry.Rect(l.positionInWindow(), androidx.compose.ui.geometry.Size(l.size.width.toFloat(), l.size.height.toFloat())) }
        fun about() {
            val at = place()
            if (at == null || (m.locked && Prefs.v.chatLock)) runAction("info", c)
            else Nav.grow(Screen.ChatInfo(c.key), androidx.compose.ui.graphics.TransformOrigin((at.center.x / screen.width.coerceAtLeast(1)).coerceIn(0f, 1f), (at.center.y / screen.height.coerceAtLeast(1)).coerceIn(0f, 1f)))
        }
        fun tapFace() {
            if (Ui.selected.isNotEmpty()) { Ui.toggle(c.key); return }
            if (s.inboxRings && !m.locked && ringed(c) != null) { tale = true; return }
            val at = if (gsrc == null || m.locked || m.obscure || s.obscureAll) null else place()
            if (at != null) big = at else Nav.openChat(c.key)
        }
        // with a ring the tap belongs to the story, so holding shows the picture
        fun holdFace() {
            if (Ui.selected.isNotEmpty()) { Ui.toggle(c.key); return }
            val at = if (gsrc == null || m.locked || m.obscure || s.obscureAll || !s.inboxRings || ringed(c) == null) null else place()
            if (at != null) big = at else about()
        }
        big?.let { r -> if (gsrc != null) FaceFly(c, gsrc, r, { about() }) { big = null } }
        Box(Modifier.padding(top = if (s.compact) 8.dp else 11.dp).onGloballyPositioned { spot[0] = it }
            .combinedClickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = { tapFace() }, onLongClick = { if (s.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); holdFace() })
            .paneSource(Screen.Chat(c.key), app.booper.engine.Contacts.name(c.name()), { tapFace() }, { holdFace() }) { if (c.group && gsrc == null) GroupHead(c.key, 44.dp) else Avatar(gsrc, c.name(), 44.dp, acc?.network, m.locked, true, c.accountId) }) {
            if (c.group && gsrc == null) GroupHead(c.key, av)
            else Avatar(gsrc, c.name(), av, null, m.locked)
            if (s.inboxRings) ringed(c)?.let { Box(Modifier.matchParentSize().storyEdge(it)) }
            // above the ring, so that the network stays readable
            if (acc != null && s.netBadges && !(c.group && gsrc == null)) NetBadge(acc.network, Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp), (av * 0.414f).coerceAtLeast(18.dp), c.accountId)
            if (s.inboxRings && !m.locked) SongMark(c, av, Modifier.align(Alignment.TopCenter).offset(y = (-8).dp))
            if (!c.group) OnlineDot(listOf(c.key), 14.dp, Modifier.align(Alignment.TopEnd))
            if (c.key in Ui.selected) Icon(Icons.Outlined.CheckCircle, null, Modifier.align(Alignment.BottomStart).size(22.dp).clip(CircleShape).background(Color.Black), tint = Color.White)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Column(Modifier.padding(end = 16.dp, top = if (s.compact) 8.dp else 11.dp, bottom = if (s.compact) 8.dp else 11.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    if (m.pinned) Icon(Icons.Outlined.PushPin, null, Modifier.size(15.dp).padding(end = 3.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(app.booper.engine.Contacts.name(c.name()), Modifier.weight(1f, false), color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (unread) FontWeight.Medium else FontWeight.Normal)
                    if (m.muted || c.mutedRemote) Icon(Icons.Outlined.NotificationsOff, null, Modifier.padding(start = 8.dp).size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (m.locked) Icon(Icons.Outlined.Lock, null, Modifier.padding(start = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(if (draft != null) stamp(Ui.draftAt[c.key] ?: 0L) else chatTime(c), fontSize = 12.sp, letterSpacing = 0.3.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (unread) 1f else 0.85f))
                }
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.Top) {
                    val hidden = m.obscure || s.obscureAll
                    // merged chats: the row shows the newest message of all of them, the same one the chat ends with
                    val said = messagesOf(remember(c, m.link) { (listOf(c.key) + Store.linked(c.key)).distinct() })
                    val newest = remember(said) { said.asSequence().flatten().maxByOrNull { it.ts } }
                    // a reaction newer than the last message is what the row tells about
                    val note = (listOf(c.key) + Store.linked(c.key)).distinct().mapNotNull { Store.reactions[it] }.maxByOrNull { it.ts }
                    val ai = if (c.id.startsWith("/c")) ClaudeLast.of(c.accountId, c.id) else null
                    val pv = ai ?: remember(newest, c.key, c.preview, note) {
                        val last = newest
                        if (note != null && note.ts > (last?.ts ?: 0L)) note.text else if (last == null || last.ts <= 0) c.preview else {
                            val body = if (last.viewOnce) L("View-once message") else last.text.ifBlank { last.media.firstOrNull()?.let { md -> when (md.type) { "video" -> L("Video"); "audio" -> L("Voice message"); "sticker" -> L("Sticker"); "file" -> md.dur.substringBefore('|'); else -> L("Photo") } }.orEmpty() }
                            if (body.isBlank()) c.preview else if (last.out) L("You") + ": " + body else if (c.group && last.sender.isNotBlank()) last.sender + ": " + body else body
                        }
                    }
                    val reacted = note != null && pv == note.text
                    val mm = if (s.senderDots && !m.locked && !reacted) senderRe.find(app.booper.engine.Contacts.preview(pv))?.takeUnless { app.booper.engine.Contacts.isLid(it.groupValues[1]) } else null
                    val shownPreview = app.booper.engine.Contacts.preview(pv).let { p -> senderRe.find(p)?.takeIf { app.booper.engine.Contacts.isLid(it.groupValues[1]) }?.groupValues?.get(2) ?: p }
                    // my own last message tells how far it came without opening the chat
                    val mine = newest
                    if (ai == null && draft == null && !reacted && !m.locked && mine != null && mine.out && !mine.deleted && mine.ts > 0 && !mine.text.startsWith("\u26A0") && !c.id.endsWith("@newsletter")
                        && acc?.network?.kind == app.booper.data.Kind.NATIVE && !app.booper.engine.Native.typingNow.containsKey(c.key))
                        Box(Modifier.padding(top = 4.dp, end = 6.dp)) { Ticks(mine.seen || mine.delivered, if (mine.seen) MaterialTheme.colorScheme.onSurface else Color(0xFF6B6B70)) }
                    Row(Modifier.weight(1f).let { if (hidden && !m.locked && Build.VERSION.SDK_INT >= 31) it.blur(6.dp) else it }, verticalAlignment = Alignment.Top) {
                        // photos and stickers show themselves instead of their name
                        val typing = app.booper.engine.Native.typingNow.containsKey(c.key)
                        // the same newest message the row's text comes from (merged chats included); a caption does not hide the picture
                        // a reaction shows the picture or video it is about
                        val about = if (typing || hidden || m.locked) null else (if (reacted) said.firstNotNullOfOrNull { l -> l.firstOrNull { it.id == note?.msgId } } else newest)?.takeIf { !it.viewOnce && !it.deleted }
                        val md = about?.media?.firstOrNull { it.type == "image" || it.type == "sticker" || it.type == "video" }
                        val pic = md?.src?.substringBefore("#v=")
                        val thumb = if (pic != null && mv >= 0) Engine.mediaFile(pic) ?: pic.takeIf { it.startsWith("http") } else null
                        if (pic != null && md?.type != "video" && thumb == null && s.autoPhotos && !Engine.tapToLoad(c.key)) LaunchedEffect(pic) { app.booper.engine.Native.downloadMedia(c.key, pic) }
                        if (draft != null && !typing && !m.locked) Text(androidx.compose.ui.text.buildAnnotatedString {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = Color.White, fontWeight = FontWeight.Medium)); append(L("Draft") + ": "); pop(); append(draft.trim())
                        }, fontSize = 14.sp, lineHeight = 19.sp, maxLines = if (s.compact) 1 else 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f))
                        else PreviewText(if (app.booper.engine.Native.typingNow.containsKey(c.key)) app.booper.engine.Native.typingWords(c.key) else if (mm != null) "${mm.groupValues[1].trim()}: ${mm.groupValues[2]}" else if (reacted && thumb != null && about?.text.isNullOrBlank()) shownPreview.substringBeforeLast(" · ") else shownPreview,
                            m.locked, if (s.compact) 1 else 2, MaterialTheme.colorScheme.onSurface.copy(alpha = if (unread) 1f else 0.82f), thumb = thumb, video = md?.type == "video", after = reacted)
                    }
                    // someone called me by name in a group, and it is not read yet
                    if (c.group && c.unread > 0 && !m.locked && remember(said, c.unread) { waitingMentions(said[0], c.unread).isNotEmpty() })
                        Box(Modifier.padding(start = 8.dp, top = 2.dp).size(20.dp).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.onSurface, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.AlternateEmail, L("You were mentioned"), Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurface)
                        }
                    if (unread) Box(Modifier.padding(start = 8.dp, top = 2.dp).defaultMinSize(minWidth = 20.dp, minHeight = 20.dp).clip(CircleShape)
                        // muted chats: the count inverted, white on black, so it does not call for attention
                        .background(if (m.muted) Color.Black else MaterialTheme.colorScheme.onSurface).then(if (m.muted) Modifier.border(1.dp, Color.Gray.copy(alpha = 0.6f), CircleShape) else Modifier).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                        Text(if (c.unread > 0) c.unread.toString() else "", color = if (m.muted) Color.White else MaterialTheme.colorScheme.surface, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = androidx.compose.ui.text.TextStyle(platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)))
                    }
                }
                m.labels.mapNotNull { id -> Store.labels.value.firstOrNull { it.id == id } }.takeIf { it.isNotEmpty() }?.let { ls ->
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ls.forEach { l -> Text(l.name, fontSize = 11.sp, color = Color.White, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(l.color.color()).padding(horizontal = 7.dp, vertical = 1.dp)) }
                    }
                }
            }
            if (s.dividers) HorizontalDivider(thickness = 0.7.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun SelectBar() {
    var confirm by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ Ui.selected.clear() }) { Icon(Icons.Outlined.Close, null, Modifier.size(28.dp)) }
        Text("${Ui.selected.size}", fontSize = 20.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
        val whole = Ui.listed.isNotEmpty() && Ui.listed.all { it in Ui.selected }
        IconButton({ val l = Ui.listed; Ui.selected.clear(); if (!whole) Ui.selected.addAll(l) }) { Icon(Icons.Outlined.SelectAll, L("Select all"), Modifier.size(28.dp), tint = if (whole) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current) }
        // in the archive the same button brings them back
        val back = Ui.selected.all { Store.meta(it).archived }
        IconButton({
            Ui.selected.toList().forEach { k -> Store.editMeta(k) { it.copy(archived = !back) } }
            Ui.selected.clear()
        }) { Icon(if (back) Icons.Outlined.Unarchive else Icons.Outlined.Archive, L(if (back) "Unarchive" else "Archive"), Modifier.size(28.dp)) }
        IconButton({
            Ui.selected.toList().forEach { k -> Store.linked(k).forEach { x -> Store.editMeta(x) { it.copy(lowPriority = true, archived = false) } } }
            Ui.selected.clear()
        }) { Icon(Icons.Outlined.KeyboardDoubleArrowDown, L("Move to Low Priority"), Modifier.size(28.dp)) }
        IconButton({ confirm = true }) { Icon(Icons.Outlined.Delete, L("Delete chat"), Modifier.size(28.dp)) }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(L("Delete chat")) }, text = { Text("${Ui.selected.size}") },
        confirmButton = { TextButton({ Ui.selected.toList().forEach { Store.removeChat(it) }; Ui.selected.clear(); confirm = false }) { Text(L("Delete chat")) } },
        dismissButton = { TextButton({ confirm = false }) { Text(L("Cancel")) } })
}

@Composable
private fun BottomBar(unreadOnly: Boolean, here: String = "") {
    // from Mail or Social everything that belongs to the inbox goes there first
    fun inbox(f: () -> Unit) { if (here.isNotEmpty()) Nav.home(); f() }
    fun tab(name: String, s: Screen) { if (here == name) { if (name == "feed") FeedCache.home.intValue++; return }; if (here.isEmpty()) Nav.push(s) else Nav.replace(s) }
    var moved by remember { mutableFloatStateOf(0f) }
    val swipeCtx = androidx.compose.ui.platform.LocalContext.current
    // what a swipe opens comes in the way the finger went
    fun go(id: String, way: Int) = when (id) {
        "step" -> pageStep(here, way, swipeCtx)
        "inbox", "archive" -> inbox { Ui.searching = false; Ui.query = ""; Ui.selected.clear(); Ui.space = id }
        "search" -> inbox { Ui.searching = true }
        "settings" -> Nav.pushFrom(Screen.Settings, way)
        else -> goShortcut(id, swipeCtx) { Nav.pushFrom(it, way) }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    // in a narrow column the last two step aside instead of all of them becoming tiny; made wider, they come back
    val order = barOrder()
    val room = (maxWidth.value - 16f).coerceAtLeast(1f)
    val fit = if (room / order.size.coerceAtLeast(1) >= 40f || order.size <= 3) order.size else minOf(order.size - 2, (room / 40f).toInt()).coerceAtLeast(1)
    val pad by androidx.compose.animation.core.animateDpAsState((room / fit.coerceAtLeast(1) / 2 - 14).coerceIn(2f, 13f).dp, label = "bar")
    androidx.compose.runtime.CompositionLocalProvider(LocalBarPad provides pad) {
    Row(Modifier.fillMaxWidth().navigationBarsPadding().pointerInput(here) {
        sideways(onStart = { moved = 0f }, onEnd = {
            if (kotlin.math.abs(moved) > 48.dp.toPx()) go(barSwipe(if (moved < 0) "swipeL" else "swipeR"), if (moved < 0) 1 else -1)
        }) { _, d -> moved += d }
    }.pointerInput(here) {
        var up = 0f
        detectVerticalDragGestures(onDragStart = { up = 0f }, onDragEnd = { if (up < -36.dp.toPx()) go(barSwipe("swipeU"), 2) }) { _, d -> up += d }
    }.padding(horizontal = 8.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        var fm by remember { mutableStateOf(false) }
        var social by remember { mutableStateOf(false) }
        var ais by remember { mutableStateOf(false) }
        var choose by remember { mutableStateOf(false) }
        if (choose) BarDialog { choose = false }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        if (social) SocialSheet({ social = false }) { tab("feed", Screen.Feed) }
        order.forEachIndexed { at, id -> androidx.compose.animation.AnimatedVisibility(at < fit,
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandHorizontally() + androidx.compose.animation.scaleIn(),
            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkHorizontally() + androidx.compose.animation.scaleOut()) { when (id) {
            "filter" -> Box {
                BarBtn(Icons.Outlined.FilterList, unreadOnly) { fm = true }
                DropdownMenu(fm, { fm = false }, containerColor = Color.Black, shape = RoundedCornerShape(22.dp)) {
                    listOf("groups" to L("Groups"), "dms" to L("DMs"), "drafts" to L("Drafts"), "unanswered" to L("Unanswered"), "unread" to L("Unread"), "all" to L("All")).forEach { (k, n) ->
                        DropdownMenuItem(text = { Text(n, fontSize = 17.sp, fontWeight = if (Ui.filter == k) FontWeight.Bold else FontWeight.Normal) },
                            onClick = { fm = false; inbox { Ui.filter = k } })
                    }
                }
            }
            "inbox" -> BarBtn(Icons.Outlined.Inbox, here.isEmpty() && Ui.space == "inbox" && !Ui.searching) { inbox { Ui.searching = false; Ui.query = ""; Ui.selected.clear(); Ui.space = "inbox" } }
            "archive" -> BarBtn(Icons.Outlined.Archive, here.isEmpty() && Ui.space == "archive" && !Ui.searching) { inbox { Ui.searching = false; Ui.query = ""; Ui.selected.clear(); Ui.space = "archive" } }
            "mail" -> BarBtn(Icons.Outlined.Mail, here == "mail", onLong = { choose = true }) { tab("mail", Screen.Mail) }
            "feed" -> BarBtn(Icons.Outlined.DynamicFeed, here == "feed", onLong = { social = true }) { tab("feed", Screen.Feed) }
            "search" -> BarBtn(Icons.Outlined.Search, here.isEmpty() && Ui.searching) { if (here.isNotEmpty()) inbox { Ui.searching = true } else { Ui.searching = !Ui.searching; if (!Ui.searching) Ui.query = "" } }
            // a tap opens all of them; held, each by its own mark
            "ai" -> Box {
                BarBtn(Icons.Outlined.AutoAwesome, false, onLong = { ais = true }) { Nav.push(Screen.AiAll) }
                DropdownMenu(ais, { ais = false }, containerColor = Color.Black, shape = RoundedCornerShape(22.dp)) {
                    aiSites.forEach { n -> DropdownMenuItem(leadingIcon = { NetBadge(n, size = 24.dp) }, text = { Text(aiName(n), fontSize = 17.sp) }, onClick = { ais = false; openAi(n, ctx) }) }
                }
            }
            "claude" -> Box(Modifier.clip(RoundedCornerShape(26.dp)).combinedClickable(onLongClick = { choose = true }) { goShortcut("claude", ctx) { Nav.push(it) } }.padding(horizontal = barPad(), vertical = 12.dp)) { NetBadge(app.booper.data.Network.CLAUDE_WEB, size = 28.dp) }
            "settings" -> BarBtn(Icons.Outlined.Settings, false, onLong = { goShortcut("claude", ctx) { Nav.push(it) } }) { Nav.push(Screen.Settings) }
        } } }
    }
    } }
}

/** Mail and Social with the inbox's bar below them, so one is a tap away from the other. It steps aside for the keyboard. */
@Composable
internal fun Tabbed(here: String, content: @Composable () -> Unit) {
    val typing = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    // beside the inbox, or in a window of its own, there already is one, or none is wanted
    val bar = !Panes.on && !Nav.wide && !Nav.inBubble && !typing
    Column(Modifier.fillMaxSize().background(Color.Black).imePadding()) {
        Box(Modifier.weight(1f).fillMaxWidth().let { if (bar) it.consumeWindowInsets(WindowInsets.navigationBars) else it }.turnsPages(here)) { content() }
        if (bar) BottomBar(Ui.filter != "all", here)
    }
}

/** A sideways swipe that nothing on the page took for itself goes one page along, when that is switched on. */
@Composable
internal fun Modifier.turnsPages(here: String): Modifier {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return pointerInput(here) {
        var moved = 0f
        sideways(can = { !Nav.wide && app.booper.data.Prefs.v.swipePages }, onStart = { moved = 0f }, onEnd = { if (kotlin.math.abs(moved) > 90.dp.toPx()) pageStep(here, if (moved < 0) 1 else -1, ctx) }) { _, d -> moved += d }
    }
}

@Composable
private fun BarBtn(icon: ImageVector, selected: Boolean, dashed: Boolean = false, onLong: (() -> Unit)? = null, wide: androidx.compose.ui.unit.Dp = barPad(), onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(26.dp)).background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
        .let { if (dashed) it.dashedBorder(MaterialTheme.colorScheme.onSurfaceVariant, 26.dp) else it }
        .combinedClickable(onLongClick = onLong, onClick = onClick).padding(horizontal = wide, vertical = 12.dp)) { Icon(icon, null, Modifier.size(28.dp)) }
}
/** The room beside each sign of the bar: less when there are many, so that all of them fit. */
private val LocalBarPad = androidx.compose.runtime.compositionLocalOf { 13.dp }
@Composable
private fun barPad(): androidx.compose.ui.unit.Dp = LocalBarPad.current

fun snoozeOptions(): List<Pair<String, Long>> {
    val now = System.currentTimeMillis()
    fun at(daysAhead: Int, h: Int) = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, daysAhead); set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
    val tonight = at(0, 20).let { if (it < now) at(1, 20) else it }
    return listOf(L("In 1 hour") to now + 3_600_000, L("In 3 hours") to now + 10_800_000, L("Tonight 20:00") to tonight, L("Tomorrow 09:00") to at(1, 9), L("Next week") to at(7, 9))
}

/** When: the day and the time on one sheet, ready times in one line. A tap outside closes it. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TimePickDialog(title: String, onDismiss: () -> Unit, extra: @Composable () -> Unit = {}, onPick: (Long) -> Unit) {
    var own by remember { mutableStateOf(false) }
    if (own) { DateTimeDialog(onDismiss) { t -> onPick(t); onDismiss() }; return }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val soon = remember { Calendar.getInstance().apply { add(Calendar.MINUTE, 65); set(Calendar.MINUTE, get(Calendar.MINUTE) / 5 * 5) } }
    val days = remember { (0..13).map { d -> Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, d) } } }
    var day by remember { mutableIntStateOf(if (soon.get(Calendar.DAY_OF_YEAR) == days[0].get(Calendar.DAY_OF_YEAR)) 0 else 1) }
    var hour by remember { mutableIntStateOf(soon.get(Calendar.HOUR_OF_DAY)) }
    var minute by remember { mutableIntStateOf(soon.get(Calendar.MINUTE)) }
    val at = (days[day].clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    val name = java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault())
    fun dayName(i: Int) = if (i == 0) L("Today") else if (i == 1) L("Tomorrow") else name.format(days[i].time)
    fun pick(t: Long) { onPick(t); onDismiss() }
    androidx.compose.material3.ModalBottomSheet(onDismiss, containerColor = Color.Black, contentColor = Color.White, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontSize = 14.sp, color = Color(0xFF9A9A9E))
            Text(dayName(day) + " · " + "%02d:%02d".format(hour, minute), fontSize = 28.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
            @Composable fun chip(t: String, on: Boolean, click: () -> Unit) = Text(t, Modifier.clip(CircleShape).background(if (on) Color.White else Color(0xFF161616)).clickable(onClick = click).padding(horizontal = 14.dp, vertical = 9.dp),
                color = if (on) Color.Black else Color.White, fontSize = 14.sp, maxLines = 1, softWrap = false)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                days.indices.forEach { i -> chip(dayName(i), day == i) { day = i } }
                chip(L("Other day…"), false) { own = true }
            }
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TimeWheel(24, hour) { hour = it }
                Text(":", fontSize = 26.sp, modifier = Modifier.padding(horizontal = 14.dp))
                TimeWheel(60, minute) { minute = it }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val now = System.currentTimeMillis()
                chip(L("30 min"), false) { pick(System.currentTimeMillis() + 30 * 60_000L) }
                snoozeOptions().forEach { (n, t) -> chip(n, false) { pick(if (t - now < 4 * 3600_000L) System.currentTimeMillis() + (t - now) else t) } }
            }
            extra()
            Box(Modifier.fillMaxWidth().padding(top = 10.dp).clip(CircleShape).background(Color.White).clickable {
                if (at > System.currentTimeMillis()) pick(at) else Toast.makeText(ctx, L("Pick a time in the future"), Toast.LENGTH_SHORT).show()
            }.padding(vertical = 14.dp), contentAlignment = Alignment.Center) { Text(L("OK"), color = Color.Black, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
        }
    }
}

/** A column of numbers that turns: the one in the middle is taken. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TimeWheel(count: Int, value: Int, onValue: (Int) -> Unit) {
    val state = androidx.compose.foundation.lazy.rememberLazyListState(value)
    val cell = with(androidx.compose.ui.platform.LocalDensity.current) { 44.dp.roundToPx() }
    val middle by remember { androidx.compose.runtime.derivedStateOf { (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > cell / 2) 1 else 0).coerceIn(0, count - 1) } }
    LaunchedEffect(middle) { onValue(middle) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.foundation.lazy.LazyColumn(Modifier.height(132.dp).width(72.dp), state = state, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 44.dp),
        flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(state)) {
        items(count) { i ->
            Box(Modifier.fillMaxWidth().height(44.dp).clickable { scope.launch { state.animateScrollToItem(i) } }, contentAlignment = Alignment.Center) {
                Text("%02d".format(i), fontSize = if (i == middle) 30.sp else 20.sp, color = if (i == middle) Color.White else Color(0xFF66666A))
            }
        }
    }
}

/** A day and then a time, both ahead of now. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DateTimeDialog(onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val now = remember { Calendar.getInstance() }
    // the date picker counts in UTC days
    fun utc() = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    val today = remember { utc().apply { clear(); set(now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)) }.timeInMillis }
    val day = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = today, selectableDates = object : androidx.compose.material3.SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= today
    })
    val soon = remember { (now.clone() as Calendar).apply { add(Calendar.HOUR_OF_DAY, 1) } }
    val time = androidx.compose.material3.rememberTimePickerState(soon.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true)
    var second by remember { mutableStateOf(false) }
    if (!second) androidx.compose.material3.DatePickerDialog(onDismiss, { TextButton({ second = true }, enabled = day.selectedDateMillis != null) { Text(L("Next")) } },
        dismissButton = { TextButton(onDismiss) { Text(L("Cancel")) } }, colors = blackDates(), modifier = Modifier.border(1.dp, Color(0xFF242424), RoundedCornerShape(28.dp))) { androidx.compose.material3.DatePicker(day, colors = blackDates()) }
    else AlertDialog(onDismissRequest = onDismiss, containerColor = Color.Black, titleContentColor = Color.White, textContentColor = Color.White, modifier = Modifier.border(1.dp, Color(0xFF242424), RoundedCornerShape(28.dp)), confirmButton = { TextButton({
        val d = utc().apply { timeInMillis = day.selectedDateMillis ?: today }
        val t = Calendar.getInstance().apply { set(d.get(Calendar.YEAR), d.get(Calendar.MONTH), d.get(Calendar.DAY_OF_MONTH), time.hour, time.minute, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        if (t > System.currentTimeMillis()) onPick(t) else Toast.makeText(ctx, L("Pick a time in the future"), Toast.LENGTH_SHORT).show()
    }) { Text(L("OK")) } }, dismissButton = { TextButton({ second = false }) { Text(L("Back")) } }, text = { androidx.compose.material3.TimePicker(time, colors = androidx.compose.material3.TimePickerDefaults.colors(clockDialColor = Color(0xFF101010), clockDialUnselectedContentColor = Color.White, clockDialSelectedContentColor = Color.Black,
        selectorColor = Color.White, containerColor = Color.Black, timeSelectorSelectedContainerColor = Color.White, timeSelectorUnselectedContainerColor = Color(0xFF161616), timeSelectorSelectedContentColor = Color.Black, timeSelectorUnselectedContentColor = Color.White)) })
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun blackDates() = androidx.compose.material3.DatePickerDefaults.colors(containerColor = Color.Black, titleContentColor = Color(0xFF9A9AA0), headlineContentColor = Color.White, weekdayContentColor = Color(0xFF9A9AA0),
    subheadContentColor = Color.White, navigationContentColor = Color.White, yearContentColor = Color.White, currentYearContentColor = Color.White, selectedYearContentColor = Color.Black, selectedYearContainerColor = Color.White,
    dayContentColor = Color.White, disabledDayContentColor = Color(0xFF4A4A4E), selectedDayContentColor = Color.Black, selectedDayContainerColor = Color.White, todayContentColor = Color.White, todayDateBorderColor = Color.White, dividerColor = Color(0xFF242424))

/** One day, past or to come; the answer is its beginning. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DayDialog(title: String, start: Calendar, onDismiss: () -> Unit, onPick: (Calendar) -> Unit) {
    fun utc() = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    val day = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = remember { utc().apply { clear(); set(start.get(Calendar.YEAR), start.get(Calendar.MONTH), start.get(Calendar.DAY_OF_MONTH)) }.timeInMillis })
    androidx.compose.material3.DatePickerDialog(onDismiss, { TextButton({
        val d = utc().apply { timeInMillis = day.selectedDateMillis ?: return@TextButton }
        onPick((start.clone() as Calendar).apply { set(d.get(Calendar.YEAR), d.get(Calendar.MONTH), d.get(Calendar.DAY_OF_MONTH)) })
    }, enabled = day.selectedDateMillis != null) { Text(L("OK")) } }, dismissButton = { TextButton(onDismiss) { Text(L("Cancel")) } }, colors = blackDates(), modifier = Modifier.border(1.dp, Color(0xFF242424), RoundedCornerShape(28.dp))) {
        androidx.compose.material3.DatePicker(day, colors = blackDates(), title = { Text(title, Modifier.padding(start = 24.dp, top = 16.dp)) })
    }
}

/** What the long-press menu can offer: id, name, icon. Settings decide which of them appear. */
val chatMenuItems: List<Triple<String, String, ImageVector>> = listOf(
    Triple("select", "Select", Icons.Outlined.CheckCircle), Triple("pin", "Pin", Icons.Outlined.PushPin), Triple("mute", "Mute", Icons.Outlined.NotificationsOff),
    Triple("read", "Read / unread", Icons.Outlined.MarkEmailRead), Triple("delete", "Delete chat", Icons.Outlined.Delete), Triple("contact", "Add to contacts", Icons.Outlined.PersonAdd),
    Triple("lowp", "Low Priority", Icons.Outlined.KeyboardDoubleArrowDown), Triple("remind", "Remind Me", Icons.Outlined.AccessTime), Triple("snooze", "Snooze", Icons.Outlined.Bedtime),
    Triple("lock", "Lock chat", Icons.Outlined.Lock), Triple("vault", "Move to hidden vault", Icons.Outlined.VisibilityOff), Triple("unmerge", "Unmerge", Icons.AutoMirrored.Outlined.CallSplit),
    Triple("label", "Label", Icons.AutoMirrored.Outlined.Label))

/** The order the actions of the long-press menu are in, as the user arranged them. */
private object MenuOrder {
    private fun sp() = app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0)
    private var held by mutableStateOf<List<String>?>(null)
    private val rowIds = setOf("select", "pin", "mute", "read", "delete")
    fun isIcon(id: String) = id in rowIds
    var ids: List<String>
        get() {
            val kept = held ?: sp().getString("menuOrder", "").orEmpty().split(',').filter { it.isNotBlank() }
            val all = chatMenuItems.map { it.first }
            return kept.filter { it in all } + all.filter { it !in kept }
        }
        set(v) { held = v; sp().edit().putString("menuOrder", v.joinToString(",")).apply() }
    /** One place up or down among its own kind: the icons stay a row, the rest a list. */
    fun move(id: String, by: Int) {
        val group = ids.filter { isIcon(it) == isIcon(id) }
        val other = group.getOrNull(group.indexOf(id) + by) ?: return
        ids = ids.map { when (it) { id -> other; other -> id; else -> it } }
    }
}

/** Which actions the long-press menu of a chat has. */
@Composable
fun MenuPicker(close: () -> Unit) {
    val s by Prefs.s.collectAsState()
    AlertDialog(onDismissRequest = close, confirmButton = { TextButton(close) { Text(L("Done")) } }, title = { Text(L("Long-press menu")) }, text = {
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
            val hidden = s.menuHidden.split(',').filter { it.isNotBlank() }.toSet()
            val order = MenuOrder.ids
            listOf(true, false).forEach { icons ->
                Text(if (icons) L("Icon row") else L("List"), Modifier.padding(top = 6.dp, bottom = 2.dp), fontSize = 13.sp, color = Color.Gray)
                val group = order.filter { MenuOrder.isIcon(it) == icons }
                group.forEachIndexed { at, id ->
                    val item = chatMenuItems.first { it.first == id }
                    fun flip() = Prefs.update { it.copy(menuHidden = (if (id in hidden) hidden - id else hidden + id).joinToString(",")) }
                    Row(Modifier.fillMaxWidth().clickable { flip() }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(item.third, null, Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)); Text(L(item.second), Modifier.weight(1f), fontSize = 15.sp, maxLines = 2)
                        IconButton({ MenuOrder.move(id, -1) }, Modifier.size(34.dp), enabled = at > 0) { Icon(Icons.Outlined.KeyboardArrowUp, L("Up")) }
                        IconButton({ MenuOrder.move(id, 1) }, Modifier.size(34.dp), enabled = at < group.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, L("Down")) }
                        androidx.compose.material3.Checkbox(id !in hidden, { flip() })
                    }
                }
            }
        }
    })
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MenuIcon(name: String, icon: ImageVector, filled: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    Box(Modifier.size(56.dp).clip(CircleShape).combinedClickable(onLongClick = onLong, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (filled) Color.White else Color.Transparent), contentAlignment = Alignment.Center) {
            Icon(icon, name, Modifier.size(24.dp), tint = if (filled) Color.Black else Color.White)
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ChatActions(key: String) {
    val c = Store.chat(key) ?: run { Ui.sheetFor = null; return }
    val metaAll by Store.meta.collectAsState()
    val s by Prefs.s.collectAsState()
    val m = metaAll[key] ?: ChatMeta()
    var dlg by remember { mutableStateOf("") }
    val close = { Ui.sheetFor = null }
    val now = System.currentTimeMillis()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    androidx.activity.compose.BackHandler { close() }
    val unread = c.unread > 0 || m.markedUnread
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(interactionSource = null, indication = null) { close() }.statusBarsPadding().navigationBarsPadding()) {
        androidx.compose.animation.AnimatedVisibility(shown, enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.92f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.1f, 0f))) {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 14.dp, vertical = 70.dp)) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color.Black)) { ChatRow(c, m, s.copy(dividers = false)) }
                Spacer(Modifier.height(12.dp))
                val off = s.menuHidden.split(',').toSet()
                fun on(id: String) = id !in off
                var pick by remember { mutableStateOf(false) }
                if (pick) MenuPicker { pick = false }
                // holding any action arranges the menu
                val edit = { pick = true }
                val order = MenuOrder.ids.filter { on(it) }
                // what an icon says by itself is one row of icons; the rest are named
                Row(Modifier.clip(RoundedCornerShape(30.dp)).background(Color.Black).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    order.filter { MenuOrder.isIcon(it) }.forEach { id ->
                        when (id) {
                            "select" -> MenuIcon(L("Select"), Icons.Outlined.CheckCircle, onLong = edit) { Ui.selected.clear(); Ui.selected.add(key); close() }
                            "pin" -> MenuIcon(if (m.pinned) L("Unpin") else L("Pin"), Icons.Outlined.PushPin, filled = m.pinned, onLong = edit) { runAction("pin", c); close() }
                            "mute" -> MenuIcon(if (quiet(c)) L("Unmute") else L("Mute"), if (quiet(c)) Icons.Outlined.Notifications else Icons.Outlined.NotificationsOff, onLong = edit) {
                                val v = !quiet(c); Store.linked(key).forEach { x -> Store.editMeta(x) { it.copy(muted = v) }; if (!v && x.endsWith("@newsletter")) app.booper.engine.Native.channelSound(x) }; close()
                            }
                            "read" -> MenuIcon(if (unread) L("Mark as Read") else L("Mark as Unread"), if (unread) Icons.Outlined.MarkEmailRead else Icons.Outlined.MarkEmailUnread, onLong = edit) { runAction("read", c); close() }
                            "delete" -> MenuIcon(L("Delete chat"), Icons.Outlined.Delete, onLong = edit) { dlg = "delete" }
                        }
                    }
                }
                val list = order.filter { !MenuOrder.isIcon(it) && (it != "contact" || unsavedPhone(c) != null) && (it != "unmerge" || Store.channels(key).size > 1) }
                if (list.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Column(Modifier.fillMaxWidth(0.7f).clip(RoundedCornerShape(30.dp)).background(Color.Black).padding(vertical = 10.dp)) {
                        val cx = androidx.compose.ui.platform.LocalContext.current
                        list.forEach { id ->
                            when (id) {
                                "contact" -> MenuItem(L("Add to contacts"), Icons.Outlined.PersonAdd, onLong = edit) { addToContacts(cx, c); close() }
                                "lowp" -> MenuItem(if (m.lowPriority) L("Remove from Low Priority") else L("Move to Low Priority"), Icons.Outlined.KeyboardDoubleArrowDown, onLong = edit) { runAction("lowp", c); close() }
                                "remind" -> MenuItem(if (m.reminderAt > 0) L("Remove reminder") else L("Remind Me"), Icons.Outlined.AccessTime, onLong = edit) {
                                    if (m.reminderAt > 0) { Store.editMeta(key) { it.copy(reminderAt = 0) }; close() } else { dlg = "remind" }
                                }
                                "snooze" -> MenuItem(if (m.snoozeUntil > now) L("Unsnooze") else L("Snooze"), Icons.Outlined.Bedtime, onLong = edit) {
                                    if (m.snoozeUntil > now) { Store.editMeta(key) { it.copy(snoozeUntil = 0) }; close() } else { dlg = "snooze" }
                                }
                                "lock" -> MenuItem(if (m.locked) L("Unlock chat") else L("Lock chat"), if (m.locked) Icons.Outlined.LockOpen else Icons.Outlined.Lock, onLong = edit) {
                                    Nav.auth(L("Chat lock")) { Store.editMeta(key) { it.copy(locked = !it.locked) } }; close()
                                }
                                "vault" -> MenuItem(if (m.hidden) L("Take out of the vault") else L("Move to hidden vault"), Icons.Outlined.VisibilityOff, onLong = edit) { if (m.hidden) HiddenVault.hide(key, false) else HiddenVault.put(key); close() }
                                "unmerge" -> MenuItem(L("Unmerge"), Icons.AutoMirrored.Outlined.CallSplit, onLong = edit) { Store.unmerge(key); close() }
                                "label" -> MenuItem(L("Label"), Icons.AutoMirrored.Outlined.Label, chevron = true, onLong = edit) { dlg = "labels" }
                            }
                        }
                    }
                }
            }
        }
    }
    when (dlg) {
        "snooze" -> TimePickDialog(L("Snooze"), { dlg = "" }) { t -> Store.editMeta(key) { it.copy(snoozeUntil = t) }; close() }
        "remind" -> TimePickDialog(L("Remind Me"), { dlg = "" }) { t ->
            Store.editMeta(key) { it.copy(reminderAt = t) }; Notifier.alarm(t, ActionReceiver.REMIND, key, key.hashCode() + 11); close()
        }
        "labels" -> LabelPicker(key) { dlg = "" }
        "delete" -> AlertDialog(onDismissRequest = { dlg = "" }, title = { Text(L("Delete chat")) }, text = { Text(app.booper.engine.Contacts.name(c.name())) },
            confirmButton = { TextButton({ Store.removeChat(key); close() }) { Text(L("Delete chat")) } },
            dismissButton = { TextButton({ dlg = "" }) { Text(L("Cancel")) } })
        "merge" -> MergePicker(key) { dlg = ""; close() }
    }
}

/** Full-screen choice of the chats that belong to the same person; likely matches come first. */
@Composable
fun MergePicker(key: String, onDismiss: () -> Unit) {
    val me = Store.chat(key) ?: return onDismiss()
    val chatsMap by Store.chats.collectAsState()
    val accounts by Store.accounts.collectAsState()
    var q by remember { mutableStateOf("") }
    val already = remember(key) { Store.linked(key).toSet() - key }
    var sel by remember { mutableStateOf(already) }
    val cands = remember(chatsMap) { chatsMap.values.flatten().filter { !it.group && !isStoryChat(it.id) && it.key != key && !Store.meta(it.key).hidden } }
    val similar = remember(cands) { cands.associate { it.key to likeness(me, it) } }
    val shown = cands.filter { q.isBlank() || it.name().contains(q, true) || app.booper.engine.Contacts.name(it.name()).contains(q, true) || it.id.substringBefore('@').contains(q) }
        .sortedWith(compareByDescending<Chat> { it.key in already }.thenByDescending { similar[it.key] ?: 0 }.thenByDescending { it.order })
    androidx.compose.ui.window.Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onDismiss) { Icon(Icons.Outlined.Close, null, tint = Color.White) }
                Text(L("Merge with…"), Modifier.weight(1f).padding(start = 8.dp), fontSize = 20.sp, color = Color.White)
                TextButton({ Store.merge(sel + key); onDismiss() }, enabled = sel.any { it !in already }) { Text(L("Merge")) }
            }
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text(L("Search")) }, singleLine = true, shape = RoundedCornerShape(24.dp))
            LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
                items(shown, key = { it.key }) { c ->
                    val a = accounts.firstOrNull { it.id == c.accountId }
                    val on = c.key in sel
                    Row(Modifier.fillMaxWidth().clickable(enabled = c.key !in already) { sel = if (on) sel - c.key else sel + c.key }.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(c.avatarSrc(), app.booper.engine.Contacts.name(c.name()), 48.dp, a?.network, accId = a?.id)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(app.booper.engine.Contacts.name(c.name()), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp, color = Color.White,
                                fontWeight = if ((similar[c.key] ?: 0) > 0) FontWeight.SemiBold else FontWeight.Normal)
                            val num = c.id.takeIf { it.endsWith("@s.whatsapp.net") }?.substringBefore('@')
                            Text(listOfNotNull(num?.let { "+$it" }, a?.name).joinToString(" · "), fontSize = 12.sp, color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(if (on) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null, tint = if (on) Color.White else Color.Gray)
                    }
                }
            }
        }
    }
}

/** How likely two chats are the same person: same number, same name, shared name parts. */
private fun likeness(a: Chat, b: Chat): Int {
    fun name(c: Chat) = app.booper.engine.Contacts.name(c.name()).trim().lowercase()
    fun phone(c: Chat) = (c.id.substringBefore('@').takeIf { c.id.endsWith("@s.whatsapp.net") } ?: c.title.takeIf { t -> t.none { it.isLetter() } }.orEmpty())
        .filter { it.isDigit() }.takeLast(10)
    val pa = phone(a); val na = name(a); val nb = name(b)
    if (pa.length == 10 && pa == phone(b)) return 100
    if (na == nb) return 90
    fun parts(n: String) = n.split(' ', '.', '_', '-').filter { it.length >= 3 }.toSet()
    val shared = parts(na).intersect(parts(nb)).size
    return if (shared > 0) 40 + shared * 10 else if (na.length >= 4 && (na in nb || nb.length >= 4 && nb in na)) 30 else 0
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MenuItem(text: String, icon: ImageVector, chevron: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = onLong, onClick = onClick).padding(horizontal = 24.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontSize = 17.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(if (chevron) Icons.Outlined.KeyboardArrowRight else icon, null, Modifier.size(24.dp), tint = Color.White)
    }
}

@Composable
fun LabelPicker(key: String, onDismiss: () -> Unit) {
    val labels by Store.labels.collectAsState()
    val metaAll by Store.meta.collectAsState()
    val m = metaAll[key] ?: ChatMeta()
    AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onDismiss) { Text(L("Done")) } },
        dismissButton = { TextButton({ Ui.labelDialog = true }) { Text(L("New label")) } }, title = { Text(L("Labels")) }, text = {
            Column {
                if (labels.isEmpty()) Text(L("No labels yet"))
                labels.forEach { l ->
                    Row(Modifier.fillMaxWidth().clickable { Store.editMeta(key) { if (l.id in it.labels) it.copy(labels = it.labels - l.id) else it.copy(labels = it.labels + l.id) } },
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(l.id in m.labels, null); Box(Modifier.size(14.dp).clip(CircleShape).background(l.color.color())); Spacer(Modifier.width(10.dp)); Text(l.name)
                    }
                }
            }
        })
}

val labelColors = listOf(0xFF4B6BFF, 0xFFFF2D55, 0xFF16C47F, 0xFFF2B705, 0xFF9B4DFF, 0xFFFF7A1A, 0xFF2EC4B6, 0xFF8A8A8A)

@Composable
fun CreateLabelDialog(onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var col by remember { mutableLongStateOf(labelColors[0]) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(L("New Space / label")) },
        confirmButton = { TextButton({ if (name.isNotBlank()) { val l = Store.addLabel(name.trim(), col); Ui.space = "label:${l.id}" }; onDismiss() }) { Text(L("Create")) } },
        dismissButton = { TextButton(onDismiss) { Text(L("Cancel")) } },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text(L("Name")) }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    labelColors.forEach { c ->
                        Box(Modifier.size(28.dp).clip(CircleShape).background(c.color()).clickable { col = c }) {
                            if (c == col) Box(Modifier.align(Alignment.Center).size(10.dp).clip(CircleShape).background(Color.White))
                        }
                    }
                }
            }
        })
}

@Composable
fun SpacesScreen() {
    val accounts by Store.accounts.collectAsState()
    val labels by Store.labels.collectAsState()
    val chatsMap by Store.chats.collectAsState()
    val meta by Store.meta.collectAsState()
    var edit by remember { mutableStateOf(false) }
    val s by Prefs.s.collectAsState()
    val hidden = s.spaceHidden.split(',').filter { it.isNotBlank() }.toSet()
    val ids = remember(accounts, labels, s.spaceOrder, hidden, edit) {
        val all = listOf("inbox", "archive", "aiall") + aiSites.map { "ai:" + it.id } + listOf("past", "car", "label", "reminders", "later", "requests", "lowp") + accounts.filter { it.network !in aiSites }.map { "acc:" + it.id } + labels.map { "lab:" + it.id } + listOf("snoozed", "locked")
        val l = s.spaceOrder.split(',').filter { it in all }.distinct().toMutableList()
        // what is new since the order was chosen goes behind the row it normally follows
        all.forEachIndexed { i, id -> if (id !in l) l.add(if (i == 0) 0 else l.indexOf(all[i - 1]) + 1, id) }
        if (edit) l.toList() else l.filter { it == "inbox" || it !in hidden }
    }
    fun go(s: String) { Ui.space = s; Nav.pop() }
    fun unread(pred: (Chat) -> Boolean) = chatsMap.values.flatten().filter { pred(it) && (it.unread > 0 || meta[it.key]?.markedUnread == true) && meta[it.key]?.hidden != true && !isStoryChat(it.id) }
        .distinctBy { c -> meta[c.key]?.link?.ifBlank { null } ?: c.key }.size
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 130.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 10.dp, bottom = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ Nav.pop() }) { Icon(Icons.Outlined.Close, null, Modifier.size(24.dp)) }
                    Text(L("Spaces"), fontSize = 24.sp, modifier = Modifier.weight(1f).padding(start = 14.dp))
                    OutlinedButton({ edit = !edit }, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) { Text(if (edit) L("Done") else L("Edit"), fontSize = 14.sp) }
                    Spacer(Modifier.width(10.dp))
                    OutlinedButton({ Nav.push(Screen.Settings) }, contentPadding = PaddingValues(8.dp), modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.Settings, null, Modifier.size(20.dp)) }
                }
            }
            items(ids, key = { it }) { id -> Box(Modifier.animateItem()) {
                val gone = id in hidden
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).graphicsLayer { alpha = if (gone) 0.4f else 1f }) { SpaceRow(id, edit, ::go, ::unread) }
                    if (edit) {
                        fun move(by: Int) { val l = ids.toMutableList(); val i = l.indexOf(id); val to = i + by; if (to in l.indices) { l.removeAt(i); l.add(to, id); Prefs.update { it.copy(spaceOrder = l.joinToString(",")) } } }
                        IconButton({ move(-1) }, Modifier.size(38.dp)) { Icon(Icons.Outlined.KeyboardArrowUp, L("Up")) }
                        IconButton({ move(1) }, Modifier.size(38.dp)) { Icon(Icons.Outlined.KeyboardArrowDown, L("Down")) }
                        // the inbox always stays
                        if (id != "inbox") IconButton({ Prefs.update { it.copy(spaceHidden = (if (gone) hidden - id else hidden + id).joinToString(",")) } }, Modifier.size(38.dp)) { Icon(if (gone) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (gone) L("Show") else L("Hide")) }
                        else Spacer(Modifier.width(38.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                }
            } }
        }
        androidx.compose.material3.FloatingActionButton(onClick = { Ui.labelDialog = true; Nav.pop() }, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(22.dp).border(1.dp, Color(0xFF3A3A3A), CircleShape),
            containerColor = Color.Black, contentColor = Color.White, shape = CircleShape) { Icon(Icons.Outlined.Add, L("New Space"), Modifier.size(26.dp)) }
    }
}

/** One row of Spaces by its id. */
@Composable
private fun SpaceRow(id: String, edit: Boolean, go: (String) -> Unit, unread: ((Chat) -> Boolean) -> Int) {
    val accounts by Store.accounts.collectAsState()
    val meta by Store.meta.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var menu by remember { mutableStateOf(false) }
    when (id) {
        "inbox" -> MenuRow(Icons.Outlined.Inbox, L("Inbox"), selected = Ui.space == "inbox", trailing = { Count(unread { meta[it.key]?.archived != true && meta[it.key]?.lowPriority != true && !AiInbox.away(it.accountId) }) }) { go("inbox") }
        "archive" -> MenuRow(Icons.Outlined.Archive, L("Archive"), selected = Ui.space == "archive") { go("archive") }
        "aiall" -> MenuRow(Icons.Outlined.AutoAwesome, L("All AI chats")) { Nav.replace(Screen.AiAll) }
        "past" -> MenuRow(Icons.Outlined.History, L("On this day")) { Nav.replace(Screen.Past) }
        "car" -> MenuRow(Icons.Outlined.DirectionsCar, L("Car mode")) { Nav.replace(Screen.Car) }
        "label" -> MenuRow(Icons.Outlined.AddBox, L("Create Label")) { Ui.labelDialog = true; Nav.pop() }
        "reminders" -> MenuRow(Icons.Outlined.AccessTime, L("Reminders"), selected = Ui.space == "reminders") { go("reminders") }
        "later" -> { val sched by Store.scheduled.collectAsState(); MenuRow(Icons.Outlined.Update, L("Send Later"), trailing = { Count(sched.count { meta[it.chatKey]?.hidden != true }) }) { Nav.replace(Screen.SendLater) } }
        "requests" -> MenuRow(Icons.Outlined.Mail, L("Requests"), selected = Ui.space == "requests") { go("requests") }
        "lowp" -> MenuRow(Icons.Outlined.KeyboardDoubleArrowDown, L("Low Priority"), selected = Ui.space == "lowp") { go("lowp") }
        "snoozed" -> MenuRow(Icons.Outlined.Bedtime, L("Snoozed"), selected = Ui.space == "snoozed") { go("snoozed") }
        "locked" -> MenuRow(Icons.Outlined.Lock, L("Locked chats"), selected = Ui.space == "locked") { Nav.auth(L("Locked chats")) { go("locked") } }
        else -> if (id.startsWith("lab:")) {
            val labels by Store.labels.collectAsState()
            labels.firstOrNull { it.id == id.drop(4) }?.let { l -> MenuRow(Icons.AutoMirrored.Outlined.Label, l.name, selected = Ui.space == "label:${l.id}", trailing = {
                if (edit) IconButton({ Store.removeLabel(l.id); if (Ui.space == "label:${l.id}") Ui.space = "inbox" }) { Icon(Icons.Outlined.Delete, L("Delete")) }
                else Box(Modifier.size(14.dp).clip(CircleShape).background(l.color.color()))
            }) { go("label:${l.id}") } }
        } else {
            // an account, or one of the assistants with all its accounts
            val site = aiSites.firstOrNull { "ai:" + it.id == id }
            val a = if (site != null) aiAccount(site, accounts) else accounts.firstOrNull { it.id == id.drop(4) }
            if (site == null && a == null) return
            val net = site ?: a!!.network; val name = if (site != null) aiName(site) else a!!.name
            fun open() { if (site != null) openAi(site, ctx) else go("acc:${a!!.id}") }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(RoundedCornerShape(24.dp))
                .background(if (a != null && Ui.space == "acc:${a.id}") MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                .clickable { open() }.padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(if (site != null && a?.loggedIn == true) Modifier.paneSource(aiScreen(site, a.id), name, { open() }, { menu = true }) { NetTile(net, 34.dp) } else Modifier) { NetTile(net, 24.dp, a?.id) }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontSize = 17.sp)
                    if (site != null && a?.loggedIn != true) Text(L("Tap to sign in"), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (a != null) Count(unread { it.accountId == a.id })
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Outlined.MoreHoriz, null) }
                    DropdownMenu(menu, { menu = false }) {
                        if (site != null) {
                            accounts.filter { it.network == site }.forEach { x -> DropdownMenuItem({ Text(x.name) }, { menu = false; Nav.push(if (x.loggedIn) aiHome(site, x.id) else Screen.Login(x.id)) }, leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) }) }
                            DropdownMenuItem({ Text(L("Add another account")) }, { menu = false; addAi(site, ctx) }, leadingIcon = { Icon(Icons.Outlined.Add, null) })
                        }
                        if (a != null) {
                            if (site != null) DropdownMenuItem({ Text(L("Its chats in the inbox")) }, { menu = false; go("acc:${a.id}") }, leadingIcon = { Icon(Icons.Outlined.Inbox, null) })
                            DropdownMenuItem({ Text(L("Login / connection")) }, { menu = false; Nav.push(Screen.Login(a.id)) }, leadingIcon = { Icon(Icons.Outlined.OpenInBrowser, null) })
                            if (a.network == Network.DISCORD && a.loggedIn) DropdownMenuItem({ Text(L("Friends and servers")) }, { menu = false; Nav.push(Screen.Discord(a.id)) }, leadingIcon = { Icon(Icons.Outlined.Groups, null) })
                            DropdownMenuItem({ Text(L("Reconnect")) }, { menu = false; if (a.network.native) app.booper.engine.Native.connect(a.id) else Engine.reload(a.id) }, leadingIcon = { Icon(Icons.Outlined.Refresh, null) })
                            DropdownMenuItem({ Text(L("Accounts")) }, { menu = false; Nav.push(Screen.Accounts) }, leadingIcon = { Icon(Icons.Outlined.Person, null) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Count(n: Int) { if (n > 0) Text(n.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp)) }

/** New chat / search screen: frequently contacted, all chats, join by link, phone number, AI. */
@Composable
fun NewChatScreen() {
    val accounts by Store.accounts.collectAsState()
    val chatsMap by Store.chats.collectAsState()
    val msgs by Store.messages.collectAsState()
    var q by remember { mutableStateOf("") }
    val all = chatsMap.values.flatten().filter { !Store.meta(it.key).hidden }
    val lowLinks = all.map { Store.meta(it.key) }.filter { it.lowPriority }.map { it.link }.filter { it.isNotBlank() }.toSet()
    fun usual(c: Chat) = Store.meta(c.key).let { !it.lowPriority && !it.archived && it.link !in lowLinks } && (c.key in AiInbox.kept || !AiInbox.away(c.accountId))
    val frequent = remember(msgs.size) { all.filter { usual(it) }.sortedByDescending { msgs[it.key]?.count { m -> m.out } ?: 0 }.take(5) }
    val list = all.filter { c -> !isStoryChat(c.id) && (q.isNotBlank() || usual(c)) && (q.isBlank() || c.name().contains(q, true) || c.title.contains(q, true) || app.booper.engine.Contacts.name(c.title).contains(q, true) || Store.meta(c.key).nick.contains(q, true) ||
        (q.count { it.isDigit() } >= 4 && normDigits(q).let { n -> normDigits(c.title).contains(n) || normDigits(c.id.substringBefore('@')).contains(n) })) }.sortedByDescending { if (it.order > 1_000_000_000_000L) it.order else timeRank(it.time, it.order) }
    val digits = normDigits(q)
    val wa = accounts.firstOrNull { it.network == Network.WHATSAPP && it.loggedIn }
    val sg = accounts.filter { it.network == Network.SIGNAL && it.loggedIn && it.enabled }.map { it.id }
    val sgPeople by androidx.compose.runtime.produceState(emptyList<Pair<String, org.json.JSONObject>>(), sg) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { sg.flatMap { a -> app.booper.engine.Native.signalPeople(a).let { l -> (0 until l.length()).map { a to l.getJSONObject(it) } } } }
    }
    val sgCtx = androidx.compose.ui.platform.LocalContext.current
    fun sgOpen(acc: String, who: String) { app.booper.engine.Native.signalOpen(acc, who) { e, key -> if (e != null) Toast.makeText(sgCtx, L(e), Toast.LENGTH_LONG).show() else { Nav.pop(); Nav.openChat(key) } } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            TextField(q, { q = it }, Modifier.weight(1f), placeholder = { Text(L("Name or phone number"), fontSize = 20.sp) }, singleLine = true,
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
        }
        LazyColumn(Modifier.weight(1f)) {
            item { NewRow(Icons.Outlined.Group, L("Create group")) { Nav.replace(Screen.CreateGroup) } }
            accounts.filter { it.network in aiSites && it.loggedIn && it.enabled }.forEach { a -> item { NewRow(Icons.Outlined.AutoAwesome, a.name) { Nav.pop(); Nav.push(aiHome(a.network, a.id)) } } }
            accounts.filter { it.network == Network.DISCORD && it.loggedIn && it.enabled }.forEach { a -> item { NewRow(Icons.Outlined.Groups, L("Friends and servers") + " · " + a.name) { Nav.pop(); Nav.push(Screen.Discord(a.id)) } } }
            item { NewRow(Icons.Outlined.Add, L("Join with link")) { Nav.pop(); Ui.joinLink = q.takeIf { "/" in it } ?: "" } }
            if (q.isBlank() && Recap.on) item { NewRow(Icons.Outlined.Summarize, L("Recap")) { Nav.pop(); Nav.push(Screen.Recap) } }
            if (q.isBlank()) item { NewRow(Icons.Outlined.Description, L("My notes")) { Nav.pop(); Nav.push(Screen.Notes) } }
            if (q.isBlank()) item { NewRow(Icons.Outlined.BarChart, L("Weekly card")) { Nav.pop(); Nav.push(Screen.Usage) } }
            if (q.isBlank()) item { NewRow(Icons.Outlined.Campaign, L("Blast")) { Nav.pop(); Nav.push(Screen.Blast) } }
            if (q.isBlank()) item { NewRow(Icons.Outlined.Image, L("Social")) { Nav.pop(); Nav.push(Screen.Feed) } }
            if (q.isBlank()) item { NewRow(Icons.Outlined.Mail, L("Mail")) { Nav.pop(); Nav.push(Screen.Mail) } }
            if (q.isBlank()) item { NewRow(Icons.Outlined.Folder, L("Files")) { Nav.pop(); Nav.push(Screen.Files) } }
            if (wa != null && digits.length >= 8) item {
                NewRow(Icons.Outlined.Mail, L("Message") + " +$digits · WhatsApp") {
                    val key = "${wa.id}|$digits@s.whatsapp.net"
                    if (Store.chat(key) == null) Store.addChat(Chat(wa.id, "$digits@s.whatsapp.net", "+$digits", "", "", 0, null, false, false, System.currentTimeMillis()))
                    Nav.pop(); Nav.openChat(key)
                }
            }
            // Signal: people without a chat yet, and any phone number
            sgPeople.filter { (a, o) -> q.length >= 2 && o.optString("name").contains(q, true) && Store.chat("$a|" + o.getString("id")) == null }.take(20).forEach { (a, o) ->
                item { NewRow(Icons.Outlined.Mail, o.optString("name") + " · Signal") { sgOpen(a, o.getString("id")) } }
            }
            if (digits.length >= 8) sg.forEach { a -> item { NewRow(Icons.Outlined.Mail, L("Message") + " +$digits · Signal") { sgOpen(a, "+$digits") } } }
            accounts.filter { it.network.kind == Kind.AI && it.loggedIn }.forEach { a -> item { NewRow(Icons.Outlined.Add, L("New chat") + " · " + a.name) { Nav.pop(); Nav.openChat(Ai.newChat(a)) } } }
            if (q.isBlank() && frequent.isNotEmpty()) {
                item { Text(L("Frequently Contacted"), Modifier.padding(start = 24.dp, top = 18.dp, bottom = 6.dp), fontSize = 16.sp) }
                items(frequent, key = { "f" + it.key }) { c -> PickRow(c) }
            }
            item { Text(if (q.isBlank()) L("Inbox") else L("Chats"), Modifier.padding(start = 24.dp, top = 18.dp, bottom = 6.dp), fontSize = 16.sp) }
            items(if (q.isBlank()) list else list.take(30), key = { it.key }) { c -> PickRow(c) }
            if (q.length >= 2) messageHits(msgs, q) { k -> Nav.pop(); Nav.openChat(k) }
        }
    }
}

/** Messages of any chat (inbox or archive) that contain [q]. */
private fun androidx.compose.foundation.lazy.LazyListScope.messageHits(msgs: Map<String, List<app.booper.data.Message>>, q: String, open: (String) -> Unit) {
    val hits = msgs.entries.asSequence().filter { e -> Store.meta(e.key).let { !it.locked && !it.hidden } && !isStoryChat(e.key.substringAfter('|')) }
        .flatMap { (k, l) -> l.asSequence().filter { !it.viewOnce && (it.text.contains(q, true) || (q.none { c -> c.isLetterOrDigit() } && q in it.reactions)) }.map { k to it } }
        .sortedByDescending { it.second.ts }.take(60).toList()
    fileHits(msgs, q, open)
    if (hits.isEmpty()) return
    item(key = "mhead") { Text(L("Messages"), Modifier.padding(start = 24.dp, top = 18.dp, bottom = 6.dp), fontSize = 16.sp) }
    items(hits, key = { "m" + it.first + it.second.id }) { (k, m) ->
        val c = Store.chat(k)
        Row(Modifier.fillMaxWidth().clickable { open(k) }.padding(horizontal = 22.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(c?.avatarSrc(), c?.name() ?: "", 42.dp, Store.account(k.substringBefore('|'))?.network, accId = k.substringBefore('|'))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row { Text(c?.name() ?: "", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (m.ts > 0) stamp(m.ts) else m.date.ifBlank { m.time }, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text((if (m.out) L("You") + ": " else "") + m.text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Files of any chat whose name contains [q]: between the people and the messages. */
private fun androidx.compose.foundation.lazy.LazyListScope.fileHits(msgs: Map<String, List<app.booper.data.Message>>, q: String, open: (String) -> Unit) {
    val hits = msgs.entries.asSequence().filter { e -> Store.meta(e.key).let { !it.locked && !it.hidden } }
        .flatMap { (k, l) -> l.asSequence().filter { !it.viewOnce }.flatMap { m -> m.media.asSequence().filter { it.type == "file" && it.dur.substringBefore('|').contains(q, true) }.map { Triple(k, m, it) } } }
        .sortedByDescending { it.second.ts }.take(12).toList()
    if (hits.isEmpty()) return
    item(key = "fhead") { Text(L("Files"), Modifier.padding(start = 24.dp, top = 18.dp, bottom = 6.dp), fontSize = 16.sp) }
    items(hits, key = { "fl" + it.first + it.second.id + it.third.src }) { (k, m, md) ->
        // a tap opens the file itself, a long press its chat
        val ctx = androidx.compose.ui.platform.LocalContext.current; val scope = androidx.compose.runtime.rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = { open(k) }) { if (!busy) { busy = true; scope.launch { try { openChatFile(ctx, k, md) } finally { busy = false } } } }.padding(horizontal = 24.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (busy) WaitRing(Modifier.size(24.dp), strokeWidth = 2.dp) else Icon(Icons.Outlined.Description, null)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(md.dur.substringBefore('|'), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text((Store.chat(k)?.name() ?: "") + " · " + if (m.ts > 0) stamp(m.ts) else m.date, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NewRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0xFF1C1C1E)), contentAlignment = Alignment.Center) { Icon(icon, null) }
        Spacer(Modifier.width(16.dp)); Text(text, fontSize = 17.sp)
    }
}

@Composable
private fun PickRow(c: Chat) {
    val acc = Store.account(c.accountId)
    Row(Modifier.fillMaxWidth().clickable { Nav.pop(); Nav.openChat(c.key) }.padding(start = 22.dp, end = 18.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(c.avatarSrc(), c.name(), 52.dp, acc?.network, accId = c.accountId)
        Spacer(Modifier.width(16.dp))
        Text(c.name(), Modifier.weight(1f), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Outlined.Add, null, Modifier.size(26.dp).border(2.dp, Color.White, CircleShape).padding(2.dp))
    }
}


private val nameMark = Regex("""\{(isim|name)\}""", RegexOption.IGNORE_CASE)

/** Blast: send the same message to several chats at once (each gets its own copy). */
@Composable
fun BlastScreen() {
    val chatsMap by Store.chats.collectAsState()
    val accounts by Store.accounts.collectAsState()
    var q by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var sel by remember { mutableStateOf(setOf<String>()) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val live = accounts.filter { it.enabled }.map { it.id }.toSet()
    val all = chatsMap.filterKeys { it in live }.values.flatten().filter { !isStoryChat(it.id) && !Store.meta(it.key).hidden }
        .sortedByDescending { if (it.order > 1_000_000_000_000L) it.order else timeRank(it.time, it.order) }
    val shown = all.filter { q.isBlank() || it.name().contains(q, true) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Blast") + if (sel.isNotEmpty()) " · ${sel.size}" else "", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }
        TextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), placeholder = { Text(L("Search")) }, singleLine = true,
            colors = TextFieldDefaults.colors(focusedContainerColor = Color(0xFF1C1C1E), unfocusedContainerColor = Color(0xFF1C1C1E), focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
            shape = RoundedCornerShape(16.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.key }) { c ->
                Row(Modifier.fillMaxWidth().clickable { sel = if (c.key in sel) sel - c.key else sel + c.key }.padding(horizontal = 18.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.avatarSrc(), c.name(), 40.dp, Store.account(c.accountId)?.network, accId = c.accountId)
                    Spacer(Modifier.width(14.dp))
                    Text(c.name(), Modifier.weight(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Checkbox(c.key in sel, { sel = if (c.key in sel) sel - c.key else sel + c.key })
                }
            }
        }
        Text(L("Write {name} and each one gets their own first name"), Modifier.padding(horizontal = 18.dp, vertical = 2.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text(L("Message")) }, maxLines = 5,
                colors = TextFieldDefaults.colors(focusedContainerColor = Color(0xFF1C1C1E), unfocusedContainerColor = Color(0xFF1C1C1E), focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                shape = RoundedCornerShape(22.dp))
            Spacer(Modifier.width(8.dp))
            IconButton({
                val t = text.trim(); val to = sel.toList()
                if (t.isEmpty() || to.isEmpty()) return@IconButton
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { to.forEach { k ->
                    // each one is greeted by their own first name
                    val c = Store.chat(k); val who = c?.name()?.let { n -> app.booper.engine.Contacts.name(n).trim().split(' ').firstOrNull { w -> w.any { it.isLetter() } } }.orEmpty()
                    app.booper.engine.Engine.send(k, t.replace(nameMark, who).replace("  ", " ")); kotlinx.coroutines.delay(700) } }
                Toast.makeText(ctx, L("Sent to %d chats").format(to.size), Toast.LENGTH_SHORT).show()
                Nav.pop()
            }, enabled = text.isNotBlank() && sel.isNotEmpty()) { Icon(Icons.AutoMirrored.Outlined.Send, null) }
        }
    }
}

/** Whether a search shows [c]. A conversation with an assistant only when it was pinned or put into the inbox. */
private fun searched(c: Chat, x: ChatMeta): Boolean {
    val ai = Store.account(c.accountId)?.network?.let { it.kind == app.booper.data.Kind.AI || it in aiSites } == true
    if (ai && c.key !in AiInbox.kept && !x.pinned && !app.booper.data.Extra.flag("search_ai")) return false
    return app.booper.data.Extra.flag("search_all") || !x.lowPriority
}
