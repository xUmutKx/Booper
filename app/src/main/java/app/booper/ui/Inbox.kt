@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.booper.ui

import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowDown
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Chat
import app.booper.data.ChatMeta
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Notifier
import app.booper.service.ActionReceiver
import kotlinx.coroutines.delay
import java.util.Calendar

object Ui {
    var space by mutableStateOf("inbox")
    var query by mutableStateOf("")
    var searching by mutableStateOf(false)
    var sheetFor by mutableStateOf<String?>(null)
    var labelDialog by mutableStateOf(false)
}

fun spaceTitle(space: String): String = when {
    space == "inbox" -> "Inbox"; space == "archive" -> "Arşiv"; space == "lowp" -> "Düşük Öncelik"; space == "snoozed" -> "Ertelenenler"
    space == "reminders" -> "Hatırlatıcılar"; space == "requests" -> "İstekler"; space == "locked" -> "Kilitli"
    space.startsWith("acc:") -> Store.account(space.drop(4))?.name ?: "Hesap"
    space.startsWith("label:") -> Store.labels.value.firstOrNull { it.id == space.drop(6) }?.name ?: "Etiket"
    else -> space
}

private val phoneRe = Regex("""^\+?[\d\s()\-]{7,}$""")

fun filterChats(space: String, all: List<Chat>, meta: Map<String, ChatMeta>, now: Long, unreadOnly: Boolean, q: String): List<Chat> {
    fun m(c: Chat) = meta[c.key] ?: ChatMeta()
    return all.asSequence().filter { c ->
        val x = m(c); val snoozed = x.snoozeUntil > now
        val base = when {
            space == "inbox" -> !x.archived && !x.lowPriority && !snoozed && !x.hidden
            space == "archive" -> x.archived
            space == "lowp" -> x.lowPriority && !x.archived
            space == "snoozed" -> snoozed
            space == "reminders" -> x.reminderAt > 0
            space == "requests" -> phoneRe.matches(c.title) && !x.archived
            space == "locked" -> x.locked
            space.startsWith("acc:") -> c.accountId == space.drop(4) && !x.archived && !x.hidden
            space.startsWith("label:") -> space.drop(6) in x.labels
            else -> true
        }
        base && (!unreadOnly || c.unread > 0 || x.markedUnread) &&
            (q.isBlank() || c.title.contains(q, true) || (!x.locked && c.preview.contains(q, true)))
    }.sortedWith(compareByDescending<Chat> { m(it).pinned }.thenByDescending { timeRank(it.time, it.order) }).toList()
}

@Composable
fun InboxScreen() {
    val accounts by Store.accounts.collectAsState()
    val chatsMap by Store.chats.collectAsState()
    val meta by Store.meta.collectAsState()
    val status by Store.status.collectAsState()
    val s by Prefs.s.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val enabledIds = accounts.filter { it.enabled }.map { it.id }.toSet()
    val all = chatsMap.filterKeys { it in enabledIds }.values.flatten()
    val list = filterChats(Ui.space, all, meta, now, s.unreadOnly, Ui.query)
    val pinned = if (s.showFavorites && Ui.space == "inbox" && !Ui.searching) list.filter { meta[it.key]?.pinned == true } else emptyList()
    val rest = list - pinned.toSet()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // header
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (Ui.searching) {
                TextField(Ui.query, { Ui.query = it }, Modifier.weight(1f), placeholder = { Text("Sohbetlerde ara") }, singleLine = true,
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent))
                IconButton({ Ui.searching = false; Ui.query = "" }) { Icon(Icons.Outlined.Close, null) }
            } else {
                Row(Modifier.weight(1f).clickable { Nav.push(Screen.Spaces) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(spaceTitle(Ui.space), fontSize = 30.sp, fontWeight = FontWeight.Medium)
                    Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(22.dp))
                }
                IconButton({ if (accounts.isEmpty()) Nav.push(Screen.Accounts) else Nav.push(Screen.Web((accounts.firstOrNull { "acc:${it.id}" == Ui.space } ?: accounts.first()).id)) }) {
                    Icon(Icons.Outlined.EditNote, "Yeni sohbet", Modifier.size(30.dp))
                }
            }
        }
        // connection banners
        accounts.filter { it.enabled && !it.loggedIn }.forEach { a ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).clickable { Nav.push(Screen.Web(a.id)) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                NetBadge(a.network, size = 28.dp); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.name, fontWeight = FontWeight.SemiBold)
                    Text(status[a.id] ?: "Giriş gerekli", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("Bağlan", color = MaterialTheme.colorScheme.primary)
            }
        }
        if (accounts.isEmpty()) {
            Column(Modifier.fillMaxWidth().weight(1f).padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Tüm sohbetlerin tek yerde", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Sunucu yok, Google servisleri yok. Hesaplar cihazında, ağların kendi web istemcileri üzerinden çalışır.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(24.dp))
                OutlinedButton({ Nav.push(Screen.Accounts) }) { Text("Hesap ekle") }
            }
        } else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
            if (pinned.isNotEmpty()) item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(pinned, key = { it.key }) { c -> Favorite(c, meta[c.key] ?: ChatMeta()) }
                }
                Spacer(Modifier.height(10.dp))
            }
            items(rest, key = { it.key }) { c -> ChatRow(c, meta[c.key] ?: ChatMeta(), s.compact, s.obscureAll) }
            if (list.isEmpty()) item {
                Text(if (Ui.space == "requests") "Bilinmeyen numaralardan gelen sohbetler burada görünür." else "Burada sohbet yok",
                    Modifier.fillMaxWidth().padding(40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        BottomBar(s.unreadOnly, s.compact)
    }
    Ui.sheetFor?.let { ChatActions(it) }
    if (Ui.labelDialog) CreateLabelDialog { Ui.labelDialog = false }
}

@Composable
private fun Favorite(c: Chat, m: ChatMeta) {
    val acc = Store.account(c.accountId)
    Column(Modifier.width(104.dp).combinedClickable(onClick = { Nav.openChat(c.key) }, onLongClick = { Ui.sheetFor = c.key }),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Avatar(c.avatar, c.title, 100.dp, null, m.locked)
            if (c.unread > 0 || m.markedUnread) Box(Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
            acc?.let { NetBadge(it.network, Modifier.align(Alignment.BottomEnd), 28.dp) }
        }
        Spacer(Modifier.height(6.dp))
        Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp)
    }
}

@Composable
fun ChatRow(c: Chat, m: ChatMeta, compact: Boolean, obscureAll: Boolean) {
    val acc = Store.account(c.accountId)
    val unread = c.unread > 0 || m.markedUnread
    val hap = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = { Nav.openChat(c.key) },
            onLongClick = { if (Prefs.v.haptics) hap.performHapticFeedback(HapticFeedbackType.LongPress); Ui.sheetFor = c.key })
            .padding(start = 18.dp, end = 18.dp, top = if (compact) 8.dp else 12.dp, bottom = if (compact) 8.dp else 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Avatar(c.avatar, c.title, if (compact) 44.dp else 60.dp, acc?.network, m.locked)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (m.pinned) Icon(Icons.Outlined.PushPin, null, Modifier.size(15.dp).padding(end = 3.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(c.title, Modifier.weight(1f, false), fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium)
                if (m.muted || c.mutedRemote) Icon(Icons.Outlined.NotificationsOff, null, Modifier.padding(start = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                if (m.locked) Icon(Icons.Outlined.Lock, null, Modifier.padding(start = 6.dp).size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f).widthIn(min = 8.dp))
                Text(c.time, fontSize = 14.sp, color = if (unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.Top) {
                val hidden = m.locked || m.obscure || obscureAll
                Text(if (m.locked) "🔒 Kilitli sohbet" else c.preview, Modifier.weight(1f).let { if (hidden && !m.locked && Build.VERSION.SDK_INT >= 31) it.blur(6.dp) else it },
                    fontSize = 16.sp, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
                    color = if (unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                if (unread) Box(Modifier.padding(start = 8.dp, top = 3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface).padding(horizontal = 8.dp, vertical = 1.dp)) {
                    Text(if (c.unread > 0) c.unread.toString() else " ", color = MaterialTheme.colorScheme.surface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            m.labels.mapNotNull { id -> Store.labels.value.firstOrNull { it.id == id } }.takeIf { it.isNotEmpty() }?.let { ls ->
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ls.forEach { l -> Text(l.name, fontSize = 11.sp, color = Color.White, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(l.color.color()).padding(horizontal = 6.dp, vertical = 1.dp)) }
                }
            }
        }
    }
}

@Composable
private fun BottomBar(unreadOnly: Boolean, compact: Boolean) {
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        BarBtn(Icons.Outlined.FilterList, unreadOnly) { Prefs.update { it.copy(unreadOnly = !it.unreadOnly) } }
        BarBtn(Icons.Outlined.Inbox, Ui.space == "inbox") { Ui.space = "inbox" }
        BarBtn(Icons.Outlined.Archive, Ui.space == "archive") { Ui.space = "archive" }
        BarBtn(Icons.Outlined.AddBox, false) { Ui.labelDialog = true }
        BarBtn(if (compact) Icons.Outlined.UnfoldMore else Icons.Outlined.UnfoldLess, false) { Prefs.update { it.copy(compact = !it.compact) } }
        BarBtn(Icons.Outlined.Search, Ui.searching) { Ui.searching = !Ui.searching; if (!Ui.searching) Ui.query = "" }
    }
}

@Composable
private fun BarBtn(icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(24.dp)).background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
        .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp)) { Icon(icon, null, Modifier.size(28.dp)) }
}

fun snoozeOptions(): List<Pair<String, Long>> {
    val now = System.currentTimeMillis()
    fun at(daysAhead: Int, h: Int) = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, daysAhead); set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
    val tonight = at(0, 20).let { if (it < now) at(1, 20) else it }
    return listOf("1 saat" to now + 3_600_000, "3 saat" to now + 10_800_000, "Bu akşam 20:00" to tonight, "Yarın 09:00" to at(1, 9), "1 hafta" to at(7, 9))
}

@Composable
fun TimePickDialog(title: String, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onDismiss) { Text("İptal") } }, title = { Text(title) }, text = {
        Column { snoozeOptions().forEach { (n, t) -> Text(n, Modifier.fillMaxWidth().clickable { onPick(t); onDismiss() }.padding(vertical = 14.dp), fontSize = 17.sp) } }
    })
}

@Composable
fun ChatActions(key: String) {
    val c = Store.chat(key) ?: run { Ui.sheetFor = null; return }
    val metaAll by Store.meta.collectAsState()
    val m = metaAll[key] ?: ChatMeta()
    var dlg by remember { mutableStateOf("") }
    val close = { Ui.sheetFor = null }
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(c.avatar, c.title, 44.dp, Store.account(c.accountId)?.network); Spacer(Modifier.width(14.dp))
                Text(c.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            MenuRow(Icons.Outlined.PushPin, if (m.pinned) "Sabitlemeyi kaldır" else "Sabitle") { Store.editMeta(key) { it.copy(pinned = !it.pinned) }; close() }
            MenuRow(if (c.unread > 0 || m.markedUnread) Icons.Outlined.MarkEmailRead else Icons.Outlined.MarkEmailUnread, if (c.unread > 0 || m.markedUnread) "Okundu işaretle" else "Okunmadı işaretle") {
                if (c.unread > 0 || m.markedUnread) { Store.editMeta(key) { it.copy(markedUnread = false) }; if (c.unread > 0 && !Prefs.v.incognito) Engine.markRead(key); Notifier.cancel(key) }
                else Store.editMeta(key) { it.copy(markedUnread = true) }
                close()
            }
            MenuRow(Icons.Outlined.Archive, if (m.archived) "Arşivden çıkar" else "Arşivle") { Store.editMeta(key) { it.copy(archived = !it.archived) }; close() }
            MenuRow(if (m.muted) Icons.Outlined.Notifications else Icons.Outlined.NotificationsOff, if (m.muted) "Sesi aç" else "Sessize al") { Store.editMeta(key) { it.copy(muted = !it.muted) }; close() }
            MenuRow(Icons.Outlined.KeyboardDoubleArrowDown, if (m.lowPriority) "Düşük öncelikten çıkar" else "Düşük önceliğe taşı") { Store.editMeta(key) { it.copy(lowPriority = !it.lowPriority) }; close() }
            MenuRow(Icons.Outlined.Bedtime, if (m.snoozeUntil > System.currentTimeMillis()) "Ertelemeyi kaldır" else "Ertele") {
                if (m.snoozeUntil > System.currentTimeMillis()) { Store.editMeta(key) { it.copy(snoozeUntil = 0) }; close() } else { dlg = "snooze" }
            }
            MenuRow(Icons.Outlined.AccessTime, if (m.reminderAt > 0) "Hatırlatıcıyı kaldır" else "Hatırlat") {
                if (m.reminderAt > 0) { Store.editMeta(key) { it.copy(reminderAt = 0) }; close() } else { dlg = "remind" }
            }
            MenuRow(Icons.AutoMirrored.Outlined.Label, "Etiketler") { dlg = "labels" }
            MenuRow(if (m.locked) Icons.Outlined.LockOpen else Icons.Outlined.Lock, if (m.locked) "Kilidi kaldır" else "Sohbeti kilitle") {
                Nav.auth("Sohbet kilidi") { Store.editMeta(key) { it.copy(locked = !it.locked) } }; close()
            }
            MenuRow(Icons.Outlined.VisibilityOff, if (m.hidden) "Göster" else "Inbox'tan gizle") { Store.editMeta(key) { it.copy(hidden = !it.hidden) }; close() }
            MenuRow(Icons.Outlined.OpenInBrowser, "Web'de aç") { close(); Engine.openChat(key); Nav.push(Screen.Web(c.accountId)) }
        }
    }
    when (dlg) {
        "snooze" -> TimePickDialog("Ertele", { dlg = "" }) { t -> Store.editMeta(key) { it.copy(snoozeUntil = t) }; close() }
        "remind" -> TimePickDialog("Hatırlat", { dlg = "" }) { t ->
            Store.editMeta(key) { it.copy(reminderAt = t) }; Notifier.alarm(t, ActionReceiver.REMIND, key, key.hashCode() + 11); close()
        }
        "labels" -> LabelPicker(key) { dlg = "" }
    }
}

@Composable
fun LabelPicker(key: String, onDismiss: () -> Unit) {
    val labels by Store.labels.collectAsState()
    val metaAll by Store.meta.collectAsState()
    val m = metaAll[key] ?: ChatMeta()
    AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onDismiss) { Text("Tamam") } },
        dismissButton = { TextButton({ Ui.labelDialog = true }) { Text("Yeni etiket") } }, title = { Text("Etiketler") }, text = {
            Column {
                if (labels.isEmpty()) Text("Henüz etiket yok")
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
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Etiket / Space oluştur") },
        confirmButton = { TextButton({ if (name.isNotBlank()) { val l = Store.addLabel(name.trim(), col); Ui.space = "label:${l.id}" }; onDismiss() }) { Text("Oluştur") } },
        dismissButton = { TextButton(onDismiss) { Text("İptal") } },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Ad") }, singleLine = true)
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
    val sched by Store.scheduled.collectAsState()
    var edit by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    fun go(s: String) { Ui.space = s; Nav.pop() }
    fun unread(pred: (Chat) -> Boolean) = chatsMap.values.flatten().count { pred(it) && it.unread > 0 }
    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ Nav.pop() }) { Icon(Icons.Outlined.Close, null) }
                    Text("Spaces", fontSize = 28.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    OutlinedButton({ edit = !edit }) { Text(if (edit) "Bitti" else "Düzenle") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton({ Nav.push(Screen.Settings) }, contentPadding = PaddingValues(12.dp)) { Icon(Icons.Outlined.Settings, null) }
                }
            }
            item { MenuRow(Icons.Outlined.Inbox, "Inbox", selected = Ui.space == "inbox", trailing = { Count(unread { meta[it.key]?.archived != true }) }) { go("inbox") } }
            item { MenuRow(Icons.Outlined.Archive, "Arşiv", selected = Ui.space == "archive") { go("archive") } }
            item { MenuRow(Icons.Outlined.AddBox, "Etiket oluştur") { Ui.labelDialog = true; Nav.pop() } }
            item { MenuRow(Icons.Outlined.AccessTime, "Hatırlatıcılar", selected = Ui.space == "reminders") { go("reminders") } }
            item { MenuRow(Icons.Outlined.Update, "Sonra Gönder", trailing = { Count(sched.size) }) { Nav.replace(Screen.SendLater) } }
            item { MenuRow(Icons.Outlined.Mail, "İstekler", selected = Ui.space == "requests") { go("requests") } }
            item { MenuRow(Icons.Outlined.KeyboardDoubleArrowDown, "Düşük Öncelik", selected = Ui.space == "lowp") { go("lowp") } }
            item { MenuRow(Icons.Outlined.Lock, "Kilitli sohbetler", selected = Ui.space == "locked") { Nav.auth("Kilitli sohbetler") { go("locked") } } }
            items(accounts, key = { "a" + it.id }) { a ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(RoundedCornerShape(22.dp))
                    .background(if (Ui.space == "acc:${a.id}") MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                    .clickable { go("acc:${a.id}") }.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    NetBadge(a.network, size = 30.dp); Spacer(Modifier.width(18.dp))
                    Text(a.name, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    Count(unread { it.accountId == a.id })
                    Box {
                        IconButton({ menuFor = a.id }) { Icon(Icons.Outlined.MoreHoriz, null) }
                        DropdownMenu(menuFor == a.id, { menuFor = null }) {
                            DropdownMenuItem({ Text("Web istemcisini aç") }, { menuFor = null; Nav.push(Screen.Web(a.id)) }, leadingIcon = { Icon(Icons.Outlined.OpenInBrowser, null) })
                            DropdownMenuItem({ Text("Yeniden bağlan") }, { menuFor = null; Engine.reload(a.id) }, leadingIcon = { Icon(Icons.Outlined.Refresh, null) })
                            DropdownMenuItem({ Text("Hesaplar") }, { menuFor = null; Nav.push(Screen.Accounts) }, leadingIcon = { Icon(Icons.Outlined.Settings, null) })
                        }
                    }
                }
            }
            items(labels, key = { "l" + it.id }) { l ->
                MenuRow(Icons.AutoMirrored.Outlined.Label, l.name, selected = Ui.space == "label:${l.id}", trailing = {
                    if (edit) IconButton({ Store.removeLabel(l.id); if (Ui.space == "label:${l.id}") Ui.space = "inbox" }) { Icon(Icons.Outlined.Delete, null) }
                    else Box(Modifier.size(14.dp).clip(CircleShape).background(l.color.color()))
                }) { go("label:${l.id}") }
            }
            item { MenuRow(Icons.Outlined.Bedtime, "Ertelenenler", selected = Ui.space == "snoozed") { go("snoozed") } }
            item { MenuRow(Icons.Outlined.Schedule, "Hesaplar & bağlantılar") { Nav.push(Screen.Accounts) } }
        }
        ExtendedFloatingActionButton(onClick = { Ui.labelDialog = true; Nav.pop() }, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
            icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Yeni Space") }, containerColor = Color.White, contentColor = Color.Black)
    }
}

@Composable
private fun Count(n: Int) { if (n > 0) Text(n.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp)) }
