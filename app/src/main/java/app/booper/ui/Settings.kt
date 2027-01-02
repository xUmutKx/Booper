package app.booper.ui

import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SpaceBar
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.VerticalSplit
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.ui.graphics.asImageBitmap
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as SysSettings
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Login
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Reply
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.KeyboardReturn
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.BuildConfig
import app.booper.data.Kind
import app.booper.data.Network
import app.booper.data.Prefs
import app.booper.data.Settings
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.LoginEvent
import app.booper.engine.Native
import app.booper.engine.Notifier
import app.booper.service.SyncService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SubPage(title: String, actions: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(title, fontSize = 22.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
            actions()
        }
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 48.dp), content = content)
    }
}

@Composable
internal fun Header(t: String) = Text(t, Modifier.padding(start = 30.dp, top = 22.dp, bottom = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)

private fun set(f: (Settings) -> Settings) = Prefs.update(f)

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val s by Prefs.s.collectAsState()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) ctx.contentResolver.openOutputStream(u)?.use { it.write(Prefs.v.toJson().toString(2).toByteArray()) }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) runCatching { Prefs.import(ctx.contentResolver.openInputStream(u)!!.bufferedReader().readText()) }
            .onSuccess { Toast.makeText(ctx, L("Settings imported"), Toast.LENGTH_SHORT).show() }
    }
    val backupOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u ->
        if (u != null) Thread { val r = runCatching { app.booper.engine.Backup.export(ctx, u) }
            android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(ctx, if (r.isSuccess) L("Backup saved") else r.exceptionOrNull()?.message, Toast.LENGTH_LONG).show() } }.start()
    }
    var lockedFile by remember { mutableStateOf<Uri?>(null) }
    fun restore(u: Uri, pass: String?) {
        Thread { val r = runCatching { if (pass == null) app.booper.engine.Backup.import(ctx, u) else app.booper.engine.Backup.import(ctx, u, pass) }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                Toast.makeText(ctx, if (r.isSuccess) L("Backup restored, restarting") else L(r.exceptionOrNull()?.message ?: "Error"), Toast.LENGTH_LONG).show()
                if (r.isSuccess) { ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)); Runtime.getRuntime().exit(0) }
            } }.start()
    }
    val backupIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { if (runCatching { app.booper.engine.Backup.encrypted(ctx, u) }.getOrDefault(false)) lockedFile = u else restore(u, null) }
    }
    lockedFile?.let { u -> BackupPasswordDialog({ lockedFile = null }) { p -> lockedFile = null; restore(u, p) } }
    var q by remember { mutableStateOf("") }
    var backups by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val index = remember(s.lang) { settingsIndex() }
    SubPage(L("Settings")) {
        item {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), singleLine = true,
                placeholder = { Text(L("Search settings")) }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = RoundedCornerShape(28.dp))
        }
        if (q.isNotBlank()) {
            val hits = index.filter { it.first.contains(q, true) || it.second.contains(q, true) }
            items(hits) { (t, where, scr) -> MenuRow(Icons.Outlined.Search, t, sub = where) { Nav.push(scr) } }
            if (hits.isEmpty()) item { Hint(L("No results")) }
            return@SubPage
        }
        item { MenuRow(Icons.Outlined.Person, L("Accounts"), sub = "${Store.accounts.value.size}") { Nav.push(Screen.Accounts) } }
        item { MenuRow(Icons.Outlined.Palette, L("Appearance"), sub = L("Theme, AMOLED, accent color, bubbles")) { Nav.push(Screen.Appearance) } }
        item { MenuRow(Icons.Outlined.Tune, L("Customize"), sub = L("Bottom bar, app icon, language, swipes, inbox")) { Nav.push(Screen.Customize) } }
        item { MenuRow(Icons.Outlined.Notifications, L("Notifications"), sub = L("Keywords, noisy mode, quick reply, DND")) { Nav.push(Screen.Notifications) } }
        item { MenuRow(Icons.Outlined.Lock, L("Privacy & lock"), sub = L("App lock, chat lock, incognito")) { Nav.push(Screen.Privacy) } }
        item { MenuRow(Icons.Outlined.Storage, L("Storage"), sub = L("Per-network data, cache cleanup")) { Nav.push(Screen.Storage) } }
        item { MenuRow(Icons.Outlined.BarChart, L("Data use"), sub = L("How much internet each network used")) { Nav.push(Screen.DataUse) } }
        item { MenuRow(Icons.Outlined.Speed, L("Heat and load"), sub = L("What keeps the phone at work while Booper is open")) { Nav.push(Screen.HeatUse) } }
        item { MenuRow(Icons.Outlined.Science, L("Labs")) { Nav.push(Screen.Labs) } }
        // export, backup and restore are needed once in a while: they open out of one row
        item { MenuRow(Icons.Outlined.Backup, L("Backup and restore"), trailing = { Icon(if (backups) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null) }) { backups = !backups } }
        if (backups) {
            item { MenuRow(Icons.Outlined.Upload, L("Export settings")) { export.launch("booper-settings.json") } }
            item { MenuRow(Icons.Outlined.Download, L("Import settings")) { importer.launch(arrayOf("application/json", "*/*")) } }
            item { MenuRow(Icons.Outlined.Upload, L("Back up all data"), sub = L("Accounts, sessions, chats and settings (.zip)")) { backupOut.launch("booper-backup.zip") } }
            item { AutoBackupRow() }
            item { MenuRow(Icons.Outlined.Download, L("Restore backup")) { backupIn.launch(arrayOf("application/zip", "*/*")) } }
        }
        item { MenuRow(Icons.Outlined.BugReport, L("Crash log"), sub = L("View, copy or share error logs")) { Nav.push(Screen.CrashLog) } }
        item { MenuRow(Icons.Outlined.Info, L("About"), sub = "Booper ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · GPL-3.0") { Nav.push(Screen.About) } }
    }
}

/** A small icon button that names itself when it is held. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun TipButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color = Color.Unspecified, onClick: () -> Unit) {
    androidx.compose.material3.TooltipBox(androidx.compose.material3.TooltipDefaults.rememberPlainTooltipPositionProvider(),
        { PlainTooltip { Text(label) } }, androidx.compose.material3.rememberTooltipState()) {
        IconButton(onClick, Modifier.size(36.dp)) { Icon(icon, label, Modifier.size(20.dp), tint = if (tint == Color.Unspecified) androidx.compose.material3.LocalContentColor.current else tint) }
    }
}

@Composable
fun AccountsScreen() {
    val accounts by Store.accounts.collectAsState()
    val status by Store.status.collectAsState()
    var add by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    var iconFor by remember { mutableStateOf<String?>(null) }
    val pickIcon = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        val id = iconFor
        if (u != null && id != null) ctx.contentResolver.openInputStream(u)?.use { Engine.setAvatarOverride("acc|$id", it.readBytes()) }
    }
    val folds = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    var bsky by remember { mutableStateOf(false) }
    if (bsky) BskyLogin { if (Bsky.me != null) app.booper.data.Extra.set("page_bs", true); bsky = false }
    var lemmy by remember { mutableStateOf(false) }
    var git by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<String?>(null) }
    rename?.let { id ->
        val a = accounts.firstOrNull { it.id == id }
        var typed by remember(id) { mutableStateOf(a?.name.orEmpty()) }
        val wa = a?.network == Network.WHATSAPP && a.loggedIn
        var there by remember(id) { mutableStateOf(wa) }
        val ctx = LocalContext.current
        AlertDialog(onDismissRequest = { rename = null }, title = { Text(L("Rename")) },
            text = {
                Column {
                    OutlinedTextField(typed, { typed = it }, singleLine = true)
                    if (wa) Row(Modifier.fillMaxWidth().clickable { there = !there }.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(there, { there = it })
                        Text(L("Change my name on WhatsApp too"), fontSize = 14.sp)
                    }
                }
            },
            confirmButton = { TextButton({
                val n = typed.trim()
                if (a != null && n.isNotEmpty()) {
                    Store.updateAccount(a.copy(name = n, custom = true))
                    if (there) app.booper.engine.Native.setMyName(a.id, n.take(25)) { e ->
                        Toast.makeText(ctx, if (e == null) L("Name changed on WhatsApp") else L("WhatsApp did not take the name") + ": " + e, Toast.LENGTH_LONG).show()
                    }
                }
                rename = null
            }) { Text(L("Save")) } },
            dismissButton = { TextButton({ rename = null }) { Text(L("Cancel")) } })
    }
    var help by remember { mutableStateOf(false) }
    val isMain = { a: app.booper.data.Account -> a.network.kind == Kind.NATIVE || a.network == Network.TIKTOK }
    SubPage(L("Accounts"), actions = { IconButton({ add = true }) { Icon(Icons.Outlined.PersonAdd, null) } }) {
        fun fold(k: String, name: String, n: Int) = item(key = "fold$k") {
            Row(Modifier.fillMaxWidth().clickable { folds[k] = folds[k] != true }.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$name ($n)", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(if (folds[k] == true) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
            }
        }
        fun cards(list: List<app.booper.data.Account>) = items(list, key = { it.id }) { a ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NetTile(a.network, 32.dp, a.id); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f).clickable { rename = a.id }) {
                        Text(a.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        val mail = accountMail(a)
                        if (mail.isNotEmpty() && mail != a.name) Text(mail, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(status[a.id] ?: if (a.loggedIn) L("Connected") else L("Login required"), fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    BSwitch(a.enabled) { v ->
                        Store.updateAccount(a.copy(enabled = v))
                        if (a.network.kind == Kind.WEB) { if (v) Engine.ensure(a.copy(enabled = true)) else Engine.stop(a.id) } else if (v) Native.connect(a.id)
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TipButton(if (a.loggedIn) Icons.Outlined.Link else Icons.Outlined.Login, L("Connection")) { Nav.push(Screen.Login(a.id)) }
                    TipButton(Icons.Outlined.Refresh, L("Reconnect")) { if (a.network.native) Native.connect(a.id) else Engine.reload(a.id) }
                    TipButton(Icons.Outlined.Logout, L("Log out")) { Engine.logout(a.id); Store.updateAccount(a.copy(loggedIn = false)) }
                    TipButton(Icons.Outlined.Edit, L("Rename")) { rename = a.id }
                    TipButton(Icons.Outlined.Image, L("Change icon")) { iconFor = a.id; pickIcon.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    if (Engine.avatarOverride("acc|${a.id}") != null) TipButton(Icons.Outlined.RestartAlt, L("Reset icon")) { Engine.setAvatarOverride("acc|${a.id}", null) }
                    TipButton(Icons.Outlined.Delete, L("Remove"), Color(0xFFFF5A5A)) { confirm = a.id }
                }
            }
        }
        cards(accounts.filter(isMain))
        // the parts below are closed until they are tapped
        val ofAi = { a: app.booper.data.Account -> a.network in aiSites || a.network.kind == Kind.AI }
        val ofSocial = { a: app.booper.data.Account -> a.network == Network.REDDIT || a.network == Network.TWITTER }
        val social = accounts.filter(ofSocial); val others = accounts.filter { !isMain(it) && !ofAi(it) && !ofSocial(it) }; val assistants = accounts.filter(ofAi)
        val sites = listOf("bs", "tb", "px").flatMap { k -> val l = siteUsers(k); if (l.isEmpty() && app.booper.data.Extra.flag("page_$k")) listOf(Triple(k, "", null)) else l.map { (n, out) -> Triple(k, n, out) } }
        val inSocial = social.size + sites.size + app.booper.engine.GitHub.accounts.size + Lemmy.accounts.size
        if (inSocial > 0) fold("social", L("Social"), inSocial)
        if (folds["social"] == true) {
        cards(social)
        items(sites, key = { "site" + it.first + it.second }) { (k, n, out) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(enabled = out == null) { if (k == "bs") bsky = true else siteLogin(k) }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(androidx.compose.ui.res.painterResource(postMark(k)), null, Modifier.size(32.dp).padding(2.dp), tint = markColor())
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(postNets.first { it.first == k }.second, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (out == null) L("Tap to sign in") else n, fontSize = 12.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ if (out != null) out() else app.booper.data.Extra.set("page_$k", false) }) { Icon(if (out != null) Icons.Outlined.Logout else Icons.Outlined.Delete, if (out != null) L("Sign out") else L("Remove"), tint = Color(0xFFFF5A5A)) }
            }
        }
        items(app.booper.engine.GitHub.accounts, key = { "git" + it.user }) { a ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { git = true }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(androidx.compose.ui.res.painterResource(app.booper.R.drawable.ic_net_github), null, Modifier.size(32.dp).padding(2.dp), tint = markColor())
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(a.user, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("GitHub", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(Lemmy.accounts, key = { "lemmy" + it.user }) { a ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { lemmy = true }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(androidx.compose.ui.res.painterResource(app.booper.R.drawable.ic_net_lemmy), null, Modifier.size(32.dp).padding(2.dp), tint = markColor())
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(a.user, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(if (a.stale) L("Sign in again") else if (a.user == Lemmy.user) L("Shown in Social") else L("Connected"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        }
        if (others.isNotEmpty()) fold("others", L("Other networks"), others.size)
        if (folds["others"] == true) cards(others)
        if (assistants.isNotEmpty()) fold("ai", L("AI"), assistants.size)
        if (folds["ai"] == true) cards(assistants)
        item { MenuRow(Icons.Outlined.PersonAdd, L("Add account")) { add = true } }
        item { MenuRow(Icons.Outlined.Key, L("Create or get back an account"), sub = "WhatsApp, Telegram, Discord, Instagram, TikTok, Snapchat, Reddit, Lemmy") { help = true } }
        item {
            MenuRow(Icons.Outlined.BatteryAlert, L("Disable battery optimisation"), sub = L("Recommended to stay connected in the background")) {
                runCatching { ctx.startActivity(Intent(SysSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) }
            }
        }
    }
    if (lemmy) LemmyDialog { lemmy = false; add = false }
    if (help) AccountHelpDialog { help = false }
    if (git) GitAccounts { git = false; add = false }
    if (add) AlertDialog(onDismissRequest = { add = false }, confirmButton = { TextButton({ add = false }) { Text(L("Close")) } }, title = { Text(L("Choose network")) }, text = {
        val open = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
        var find by remember { mutableStateOf("") }
        fun hit(name: String) = find.isBlank() || name.contains(find.trim(), true)
        val main = Network.entries.filter { it.kind == Kind.NATIVE || it == Network.TIKTOK }
        @Composable fun NetRow(n: Network) {
            val blocked = n.kind == Kind.WEB && !Engine.multiProfile && accounts.any { it.network == n }
            Row(Modifier.fillMaxWidth().clickable(enabled = !blocked) {
                add = false; val a = Store.addAccount(n)
                if (n.kind == Kind.WEB) Engine.ensure(a)
                SyncService.start(ctx); Nav.push(Screen.Login(a.id, fresh = true))
            }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                NetTile(n, 26.dp); Spacer(Modifier.width(14.dp))
                Column {
                    Text(n.title, fontSize = 17.sp, color = if (blocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    if (n.kind == Kind.AI) Text(if (n == Network.OPENCODE) L("API key or Go subscription") else L("With an API key"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        @Composable fun SiteRow(mark: Int, name: String, tap: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = tap).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(androidx.compose.ui.res.painterResource(mark), null, Modifier.size(26.dp).padding(1.dp), tint = markColor()); Spacer(Modifier.width(14.dp)); Text(name, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
        }
        // read by everyone: its page in Social opens at once
        fun guest(k: String) {
            add = false
            if (k == "lm") Lemmy.shown = true else app.booper.data.Extra.set("page_$k", true)
            // a page that was locked asks for its lock here too
            Places.enter("page:$k") {
                FeedCache.query.value = ""; FeedCache.typed.value = ""; FeedCache.searching.value = false
                FeedCache.src.value = k; rsp().edit().putString("feedSrc", k).apply(); app.booper.data.Extra.set("hide_$k", false); Nav.home(); Nav.push(Screen.Feed)
            }
        }
        Column {
        OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(L("Search")) }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = RoundedCornerShape(28.dp))
        LazyColumn {
            items(main.filter { hit(it.title) }) { n -> NetRow(n) }
            // a search looks into the closed parts too
            fun shows(k: String) = find.isNotBlank() || open[k] == true
            fun part(k: String, name: String) = if (find.isNotBlank()) Unit else item(key = "part$k") {
                Row(Modifier.fillMaxWidth().clickable { open[k] = open[k] != true }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                    Icon(if (open[k] == true) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                }
            }
            val free = listOf("rs" to "Reddit", "lm" to "Lemmy", "bs" to "Bluesky", "tw" to "X", "tb" to "Tumblr", "px" to "Pixiv", "wk" to "Wikipedia").filter { hit(it.second) }
            part("free", L("No account needed"))
            if (shows("free")) items(free, key = { "free" + it.first }) { (k, n) -> SiteRow(if (k == "lm") app.booper.R.drawable.ic_net_lemmy else postMark(k), if (find.isBlank()) n else n + " · " + L("No account needed")) { guest(k) } }
            part("social", L("Social"))
            if (shows("social")) {
            items(listOf(Network.REDDIT, Network.TWITTER).filter { hit(it.title) }) { n -> NetRow(n) }
            items(listOf("bs", "tb", "px").filter { k -> hit(postNets.first { it.first == k }.second) }) { k ->
                Row(Modifier.fillMaxWidth().clickable { add = false; if (k == "bs") bsky = true else siteLogin(k) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(androidx.compose.ui.res.painterResource(postMark(k)), null, Modifier.size(26.dp).padding(1.dp), tint = markColor()); Spacer(Modifier.width(14.dp)); Text(postNets.first { it.first == k }.second, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            if (hit("Lemmy")) item {
                Row(Modifier.fillMaxWidth().clickable { lemmy = true }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(androidx.compose.ui.res.painterResource(app.booper.R.drawable.ic_net_lemmy), null, Modifier.size(26.dp).padding(1.dp), tint = markColor()); Spacer(Modifier.width(14.dp)); Text("Lemmy", fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            if (hit("GitHub")) item {
                Row(Modifier.fillMaxWidth().clickable { git = true }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(androidx.compose.ui.res.painterResource(app.booper.R.drawable.ic_net_github), null, Modifier.size(26.dp).padding(1.dp), tint = markColor()); Spacer(Modifier.width(14.dp)); Text("GitHub", fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            }
            part("others", L("Other networks"))
            if (shows("others")) items(Network.entries.filter { it.kind == Kind.WEB && it !in main && it !in aiSites && it != Network.REDDIT && it != Network.TWITTER && hit(it.title) }) { n -> NetRow(n) }
            part("ai", L("AI"))
            if (shows("ai")) {
                items(aiSites.filter { hit(it.title) }) { n -> NetRow(n) }
                if (find.isBlank()) item { Text(kindLabel(Kind.AI), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) }
                items(Network.entries.filter { it.kind == Kind.AI && hit(it.title) }) { n -> NetRow(n) }
            }
        }
        }
    })
    confirm?.let { id ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text(L("Remove account?")) }, text = { Text(L("The session, cookies and local cache are deleted from this device.")) },
            confirmButton = { TextButton({ Engine.logout(id); Store.removeAccount(id); confirm = null }) { Text(L("Remove")) } },
            dismissButton = { TextButton({ confirm = null }) { Text(L("Cancel")) } })
    }
}

fun kindLabel(k: Kind) = when (k) { Kind.NATIVE -> L("Native (on-device protocol)"); Kind.WEB -> L("Web session (no open protocol)"); Kind.AI -> L("AI assistant (your API key)") }

/** Login entry point: native forms for WhatsApp/Telegram/Instagram, key form for AI, official page for web networks. */
@Composable
fun LoginScreen(accId: String, fresh: Boolean = false) {
    val acc = Store.account(accId) ?: run { Nav.pop(); return }
    // leaving a brand-new account without finishing login removes it again
    DisposableEffect(accId) { onDispose { if (fresh && Store.account(accId)?.loggedIn != true && Nav.stack.none { it == Screen.Login(accId, true) }) { Engine.logout(accId); Store.removeAccount(accId) } } }
    when (acc.network.kind) {
        Kind.WEB -> WebScreen(accId)
        Kind.AI -> AiSetup(accId)
        Kind.NATIVE -> NativeLogin(accId)
    }
}

@Composable
private fun Field(v: String, label: String, kb: KeyboardType = KeyboardType.Text, secret: Boolean = false, onChange: (String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(v, onChange, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = kb),
        visualTransformation = if (secret && !show) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        trailingIcon = if (secret) ({ IconButton({ show = !show }) { Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null) } }) else null)
}

@Composable
internal fun Hint(t: String) = Text(t, Modifier.padding(horizontal = 28.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, lineHeight = 21.sp)

@Composable
private fun NativeLogin(accId: String) {
    var asPhone by remember { mutableStateOf(false) }
    val acc = Store.account(accId)!!
    val events by Native.login.collectAsState()
    val ev = events[accId] ?: LoginEvent("idle")
    val status by Store.status.collectAsState()
    var phone by remember { mutableStateOf("+90") }
    var code by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var apiId by remember { mutableStateOf("") }
    var apiHash by remember { mutableStateOf("") }
    var advanced by remember { mutableStateOf(false) }
    // it may have been opened to make an account, or to get one back
    var startAt by remember { mutableStateOf(AccountHelp.take()) }
    var igWeb by remember { mutableStateOf(startAt.isNotBlank()) }
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    if (igWeb) { if (acc.network == Network.DISCORD) DiscordLoginPage(accId, startAt.ifBlank { "https://discord.com/login" }) { igWeb = false; startAt = "" } else IgWebLogin(accId, startAt.ifBlank { "https://www.instagram.com/accounts/login/" }) { igWeb = false; startAt = "" }; return }
    val ctx = LocalContext.current
    LaunchedEffect(ev.type) { if (ev.type == "done") { Toast.makeText(ctx, L("Connected") + " ✓", Toast.LENGTH_SHORT).show(); Nav.home() } }
    SubPage(acc.network.title) {
        item {
            Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                NetTile(acc.network, 56.dp); Spacer(Modifier.width(16.dp))
                Column { Text(acc.name, fontSize = 22.sp); Text(status[accId] ?: if (acc.loggedIn) L("Connected") else L("Login required"), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (ev.type == "error") item { Text(L(ev.text), Modifier.padding(horizontal = 28.dp), color = Color(0xFFFF6B6B)) }
        if (ev.type == "busy") item { Hint(L("Working…")) }
        when (acc.network) {
            Network.WHATSAPP -> {
                if (ev.type == "code") {
                    item { Hint(L("Open WhatsApp on your phone › Settings › Linked devices › Link a device › Link with phone number instead, and enter:")) }
                    item {
                        Text(ev.text.uppercase(), Modifier.fillMaxWidth().padding(24.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(vertical = 26.dp), fontSize = 40.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                    }
                    item { Hint(L("Waiting for WhatsApp to confirm… your chats sync automatically after linking.")) }
                } else {
                    item { Hint(L("Booper links as a companion device. Enter your WhatsApp phone number to get an 8-character pairing code.")) }
                    item { Field(phone, L("Phone number with country code"), KeyboardType.Phone) { phone = it } }
                    item { SwitchRow(Icons.Outlined.Visibility, L("Receive view-once messages"), L("Experimental: links as an Android phone, because WhatsApp does not send them to computers. WhatsApp may refuse; then turn this off and try again."), asPhone) { asPhone = it } }
                    item { Button({ Native.whatsappPhone(accId, phone, asPhone) }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(L("Get pairing code")) } }
                }
            }
            Network.TELEGRAM -> {
                when (ev.type) {
                    "need_code" -> {
                        item { Hint(L("Telegram sent a login code to your Telegram app (or SMS).")) }
                        item { Field(code, L("Code"), KeyboardType.Number) { code = it } }
                        item { Button({ Native.telegramCode(accId, code) }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(L("Sign in")) } }
                    }
                    "need_name" -> {
                        item { Hint(L("There is no Telegram account with this number yet. With a name it is made now; Telegram's terms of service apply.")) }
                        item { Field(first, L("First name")) { first = it } }
                        item { Field(last, L("Last name (optional)")) { last = it } }
                        item { Button({ Native.telegramSignUp(accId, first.trim(), last.trim()) }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth(), enabled = first.isNotBlank()) { Text(L("Create an account")) } }
                    }
                    "need_recovery" -> {
                        item { Hint(L("Telegram sent a code to your recovery e-mail address") + ": " + ev.text + "\n" + L("With it the password is taken away and you are signed in; set a new one afterwards.")) }
                        item { Field(code, L("Code")) { code = it } }
                        item { Button({ Native.telegramRecover(accId, code.trim()) }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth(), enabled = code.isNotBlank()) { Text(L("Confirm")) } }
                    }
                    "need_password" -> {
                        item { Hint(L("Two-step verification is on. Enter your Telegram cloud password.")) }
                        item { TextButton({ code = ""; Native.telegramForgot(accId) }, Modifier.padding(horizontal = 16.dp)) { Text(L("Forgot password?")) } }
                        item { Field(pw, L("Password"), KeyboardType.Password, true) { pw = it } }
                        item { Button({ Native.telegramPassword(accId, pw) }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(L("Sign in")) } }
                    }
                    else -> {
                        val builtIn = BuildConfig.TG_API_ID > 0
                        item { Hint(L("Enter your phone number. Telegram sends a login code to your Telegram app.")) }
                        item { Field(phone, L("Phone number with country code"), KeyboardType.Phone) { phone = it } }
                        if (!builtIn || advanced) {
                            item { Hint(L("Own API credentials (optional): my.telegram.org › API development tools.")) }
                            item { Field(apiId, "api_id", KeyboardType.Number) { apiId = it } }
                            item { Field(apiHash, "api_hash") { apiHash = it } }
                        }
                        item {
                            Button({
                                val id = apiId.toLongOrNull()?.takeIf { apiHash.isNotBlank() }
                                Native.telegramStart(accId, id ?: BuildConfig.TG_API_ID, if (id != null) apiHash.trim() else BuildConfig.TG_API_HASH, phone)
                            }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(L("Send code")) }
                        }
                        if (builtIn && !advanced) item { TextButton({ advanced = true }, Modifier.padding(horizontal = 16.dp)) { Text(L("Advanced")) } }
                    }
                }
            }
            Network.INSTAGRAM -> {
                when (ev.type) {
                    "need_code", "need_challenge" -> {
                        item { Hint(if (ev.type == "need_challenge") L("Instagram wants to confirm it's you. Enter the security code it sent by e-mail/SMS (or approve the login in the Instagram app, then enter any code you received).") else ev.text) }
                        item { Field(code, L("Code"), KeyboardType.Number) { code = it } }
                        item { Button({ Native.instagramCode(accId, code, ev.type == "need_challenge") }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(L("Confirm")) } }
                    }
                    else -> {
                        item { Hint(L("Log in with your Instagram username and password. 2FA is supported.")) }
                        item { OutlinedButton({ igWeb = true }, Modifier.padding(horizontal = 24.dp, vertical = 4.dp).fillMaxWidth()) { Text(L("Log in with instagram.com (if the app says out of date)")) } }
                        item { Field(user, L("Username, e-mail or phone")) { user = it } }
                        item { Field(pw, L("Password"), KeyboardType.Password, true) { pw = it } }
                        item { Button({ Native.instagram(accId, user.trim(), pw) }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(L("Log in")) } }
                        item {
                            Row(Modifier.padding(horizontal = 16.dp)) {
                                TextButton({ startAt = AccountHelp.of("instagram")!!.lost; igWeb = true }) { Text(L("Forgot password?")) }
                                TextButton({ startAt = AccountHelp.of("instagram")!!.make; igWeb = true }) { Text(L("Create an account")) }
                                TextButton({ advanced = !advanced }) { Text(L("Advanced")) }
                            }
                        }
                        if (advanced) {
                            item { Hint(L("If Instagram says the app is out of date, paste a newer Instagram Android User-Agent here.")) }
                            item { var ua by remember { mutableStateOf(Prefs.v.igUserAgent) }; Field(ua, "User-Agent") { ua = it; Prefs.update { s -> s.copy(igUserAgent = it) } } }
                        }
                    }
                }
            }
            Network.DISCORD -> {
                item { Hint(L("You sign in on Discord's own page; after that Booper talks to Discord by itself, without the page. It is made to connect without a VPN where Discord is blocked.")) }
                item { Hint(L("Discord does not allow other apps for normal accounts and can close an account for it. It rarely does so for ordinary chatting, but use an account you could do without if that worries you.")) }
                item { Button({ igWeb = true }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(if (acc.loggedIn) L("Sign in again") else L("Log in with Discord")) } }
                if (!acc.loggedIn) item { TextButton({ startAt = AccountHelp.of("discord")!!.make; igWeb = true }, Modifier.padding(horizontal = 16.dp)) { Text(L("Create an account")) } }
                if (acc.loggedIn) item { OutlinedButton({ Nav.push(Screen.Discord(accId)) }, Modifier.padding(horizontal = 24.dp).fillMaxWidth()) { Text(L("Friends and servers")) } }
            }
            Network.SIGNAL -> {
                if (ev.type == "qr" && ev.text == "scanned") item { Hint(L("Scanned. Confirm on your phone; Booper is being linked…")) }
                else if (ev.type == "qr") {
                    item { SignalCode(ev.text) }
                    item { Hint(L("In the Signal app: Settings › Linked devices › Link new device, then scan this code. It changes every 45 seconds.")) }
                    item { Hint(L("Signal is on this same phone? It only takes the code through the camera: photograph this screen with another phone (or share the picture to a computer) and scan it from there right away.")) }
                    item { Hint(L("If Signal asks, choose to transfer your message history: that is the only way older messages get here.")) }
                    item { TextButton({ Native.signalStop(accId) }, Modifier.padding(horizontal = 16.dp)) { Text(L("Cancel")) } }
                } else if (!acc.loggedIn) {
                    item { Hint(L("Booper is linked as another device of your Signal account, like Signal Desktop. The Signal app stays as it is.")) }
                    item { Button({ Native.signalQr(accId) }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(L("Show linking code")) } }
                }
            }
            else -> {}
        }
        // these two are made on the phone's own app only, a linked device cannot do it
        if (!acc.loggedIn && (acc.network == Network.WHATSAPP || acc.network == Network.SIGNAL)) item { TextButton({ AccountHelp.app(ctx, acc.network.id) }, Modifier.padding(horizontal = 16.dp)) { Text(L("No account yet, or lost it? Open the app") + ": " + acc.network.title) } }
    }
}

/** Signal's linking code, with a button that shares it as a picture. */
@Composable
private fun SignalCode(code: String) {
    val ctx = LocalContext.current
    val png = remember(code) { Native.qrPicture(code) } ?: return
    val bmp = remember(png) { android.graphics.BitmapFactory.decodeByteArray(png, 0, png.size) } ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.Image(bmp.asImageBitmap(), null, Modifier.size(300.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(8.dp),
            filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
        TextButton({
            runCatching {
                val f = java.io.File(Engine.mediaDir(), "signal-code.png").apply { writeBytes(png) }
                val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "app.booper.files", f)
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .apply { clipData = android.content.ClipData.newRawUri(null, uri) }, null))
            }
        }) { Text(L("Share the code as a picture")) }
    }
}

@Composable
private fun AiSetup(accId: String) {
    val acc = Store.account(accId)!!
    var key by remember { mutableStateOf(acc.key) }
    var model by remember { mutableStateOf(acc.model.ifBlank { acc.network.defaultModel }) }
    val ctx = LocalContext.current
    val keyUrl = when (acc.network) { Network.CHATGPT -> "https://platform.openai.com/api-keys"; Network.CLAUDE -> "https://console.anthropic.com/settings/keys"; Network.JULES -> "https://jules.google.com/settings/api"; Network.OPENCODE -> "https://opencode.ai/console"; else -> "https://aistudio.google.com/apikey" }
    SubPage(acc.network.title) {
        item { Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) { NetTile(acc.network, 56.dp); Spacer(Modifier.width(16.dp)); Text(acc.name, fontSize = 22.sp) } }
        item { Hint(L("Messages go from your phone straight to the provider with your own key. The key is stored only on this device.")) }
        item { TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(keyUrl))) }, Modifier.padding(horizontal = 16.dp)) { Text(L("Get an API key")) } }
        item { Field(key, "API key", secret = true) { key = it } }
        item { Field(model, L("Model")) { model = it } }
        if (acc.network == Network.OPENCODE) {
            item { SwitchRow(Icons.Outlined.Check, L("Go subscription"), L("On: the key belongs to OpenCode Go. Off: pay as you go"), app.booper.engine.OpenCode.go(accId)) { app.booper.engine.OpenCode.setGo(accId, it) } }
            item { Hint(L("Choose a GitHub repository in the chat's info and it can read it, write to a branch of its own and open pull requests. Its free models only work in OpenCode's own program.")) }
            item { Header(L("OpenCode on your computer")) }
            item { var link by remember { mutableStateOf(app.booper.data.Extra.text("oc_site_$accId")) }
                Hint(L("Run \"opencode pair --remote\" on the computer and put the link here; its own page opens in Booper."))
                Field(link, L("Link")) { link = it }
                TextButton({ val u = Uri.parse(link.trim()); if (u.scheme == "https" && !u.host.isNullOrBlank()) { app.booper.data.Extra.put("oc_site_$accId", "https://" + u.authority + "/"); Nav.push(Screen.Link(link.trim(), accId)) } else Toast.makeText(ctx, L("The link has to begin with https://"), Toast.LENGTH_LONG).show() }, Modifier.padding(horizontal = 16.dp)) { Text(L("Open")) } }
        }
        item {
            Button({
                Store.updateAccount(acc.copy(key = key.trim(), model = model.trim(), loggedIn = key.isNotBlank()))
                Store.setStatus(accId, L("Connected"))
                if (Store.chats.value[accId].isNullOrEmpty()) app.booper.engine.Ai.newChat(Store.account(accId)!!)
                Nav.home()
            }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(L("Save")) }
        }
    }
}

/** Official login page for networks with no open protocol (TikTok, Messenger, Reddit, …). After login it runs hidden. */
@Composable
fun WebScreen(accId: String, title: String = "") {
    val acc = Store.account(accId) ?: run { Nav.pop(); return }
    val status by Store.status.collectAsState()
    val accounts by Store.accounts.collectAsState()
    val ctx = LocalContext.current
    val loggedIn = accounts.firstOrNull { it.id == accId }?.loggedIn == true
    DisposableEffect(accId) { onDispose { Engine.detach(accId); if (acc.network.native) Engine.stop(accId) } }
    // logged in on the touch login page: switch to the desktop client right away (inbox/DMs only exist there)
    // an assistant opens by itself as soon as the sign-in is through
    val before = remember(accId) { loggedIn }
    LaunchedEffect(loggedIn) { if (loggedIn && !before && title.isBlank() && acc.network in aiSites) { kotlinx.coroutines.delay(1200); if (Nav.stack.lastOrNull().let { it == Screen.Login(accId, true) || it == Screen.Login(accId) || it == Screen.Web(accId) }) Nav.replace(aiHome(acc.network, accId)) } }
    var refused by remember(accId) { mutableStateOf(false) }
    var box by remember(accId) { mutableStateOf(false) }
    BackAfterCheck(accId)
    val google = acc.network == Network.GEMINI_WEB
    // a page that did not come is asked for again when the connection becomes another one
    val net by netTurn.collectAsState()
    LaunchedEffect(net) { if (accId in Engine.unreached) { kotlinx.coroutines.delay(1200); Engine.reload(accId) } }
    // the page shown is made black, again after each new one
    LaunchedEffect(accId) { var n = 0; while (true) { Engine.session(accId)?.web?.let { it.blacken(); it.saves() }; kotlinx.coroutines.delay(if (++n < 12) 250 else 1500) } }
    if (!loggedIn && acc.network in aiSites) LaunchedEffect(accId) { while (true) { kotlinx.coroutines.delay(1000); val u = Engine.session(accId)?.web?.url.orEmpty(); refused = "accounts.google.com" in u && ("/rejected" in u || "disallowed_useragent" in u) } }
    LaunchedEffect(loggedIn) { if (loggedIn && Engine.isMobile(accId)) { kotlinx.coroutines.delay(1500); Engine.toggleMobile(accId) } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            NetTile(acc.network, 28.dp); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title.ifBlank { acc.name }, fontSize = 18.sp, maxLines = 1)
                Text(status[accId] ?: "", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // the mail, for a code or a link, without leaving the page
            IconButton({ box = !box }) { Icon(Icons.Outlined.Mail, L("Mail"), tint = if (box) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current) }
            // its messages exist only on the computer's page, everything else is easier to use on the phone's
            if (acc.network == Network.TIKTOK) { var phone by remember(accId, loggedIn) { mutableStateOf(!loggedIn) }
                IconButton({ phone = !phone; Engine.toggleMobile(accId) }) { Icon(if (phone) Icons.Outlined.Computer else Icons.Outlined.PhoneAndroid, if (phone) L("Computer page (messages)") else L("Phone page")) } }
            IconButton({ Engine.reload(accId) }) { Icon(Icons.Outlined.Refresh, null) }
        }
        if (loggedIn && title.isBlank()) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF16C47F)).clickable { if (acc.network in aiSites) Nav.replace(aiHome(acc.network, accId)) else Nav.home() }.padding(14.dp)) {
            Text(if (acc.network in aiSites) L("Connected") else L("Connected — tap to go to your inbox"), color = Color.Black, fontWeight = FontWeight.SemiBold)
        }
        val help = AccountHelp.of(acc.network.id)
        LaunchedEffect(accId) { AccountHelp.take().let { if (it.isNotBlank()) { kotlinx.coroutines.delay(400); Engine.openSign(accId, it) } } }
        if (!loggedIn && title.isBlank() && help != null) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ Engine.openSign(accId, help.make) }) { Text(L("Create an account")) }
            TextButton({ Engine.openSign(accId, help.lost) }) { Text(L("Get an account back")) }
        }
        if (refused && !google) Hint(L("Google does not allow this sign-in inside other apps. Go back and sign in with your e-mail address instead."))
        if (!loggedIn && google) {
            if (refused) Hint(L("Google refused this sign-in. If the account is signed in under Mail in Booper, use that one."))
            OutlinedButton({ if (Engine.borrowGoogle(accId)) Engine.openPage(accId, "/app?hl=en") else Toast.makeText(ctx, L("No Google account is signed in under Mail on Gmail's own page"), Toast.LENGTH_LONG).show() }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) { Text(L("Use the Google account from Mail")) }
        }
        CalmWhenStill(Engine.session(accId)?.web)
        AndroidView({ c -> FrameLayout(c).also { it.setBackgroundColor(android.graphics.Color.BLACK); Engine.attach(accId, it, ctx) } }, Modifier.weight(1f).fillMaxWidth().background(Color.Black))
        if (box) LoginMail(accId, true) else if (!loggedIn && title.isBlank()) LoginMail(accId)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AppearanceScreen() {
    val s by Prefs.s.collectAsState()
    var pick by remember { mutableStateOf("") }
    val actx = LocalContext.current
    val wallPick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) runCatching {
            val name = "wallpaper_${System.currentTimeMillis()}.jpg"
            actx.contentResolver.openInputStream(u)?.use { i -> java.io.File(actx.filesDir, name).outputStream().use { i.copyTo(it) } }
            if (s.wallpaperImage.isNotBlank()) java.io.File(actx.filesDir, s.wallpaperImage).delete()
            set { it.copy(wallpaperImage = name) }
        }
    }
    SubPage(L("Appearance")) {
        // what all chats look like, seen while it is being changed
        // it stays on top while the rest scrolls, so every choice is seen at once
        stickyHeader { Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(start = 20.dp, end = 20.dp, bottom = 10.dp)) { ChatPreview(s, null, Modifier.fillMaxWidth().height(280.dp)) } }
        item { Header(L("Themes")) }
        item { ThemeRow({ it.wall == s.chatWallpaper && it.mine == s.bubbleOut && it.theirs == s.bubbleIn && it.anim == s.bgAnim }) { t -> set { t.on(it) } } }
        item { MenuRow(Icons.Outlined.ChatBubbleOutline, L("A look for one chat"), sub = L("Its own colors, picture and animation")) { pick = "chat" } }
        item { ExtraRows("look") }
        item { Header(L("Theme")) }
        item {
            Row(Modifier.padding(horizontal = 26.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(L("System"), L("Light"), L("Dark")).forEachIndexed { i, n -> Pill(n, s.themeMode == i) { set { it.copy(themeMode = i) } } }
            }
        }
        item { SwitchRow(Icons.Outlined.DarkMode, L("AMOLED black"), L("Pure #000 background"), s.amoled) { v -> set { it.copy(amoled = v) } } }
        if (Build.VERSION.SDK_INT >= 31) item { SwitchRow(Icons.Outlined.ColorLens, "Material You", L("Dynamic colors from your wallpaper"), s.dynamicColor) { v -> set { it.copy(dynamicColor = v) } } }
        item { MenuRow(Icons.Outlined.Palette, L("Accent color"), trailing = { Dot(s.accent) }) { pick = "accent" } }
        item { Header(L("Chat")) }
        item { MenuRow(Icons.Outlined.ChatBubbleOutline, L("Outgoing bubble"), trailing = { Dot(s.bubbleOut) }) { pick = "bo" } }
        item { MenuRow(Icons.Outlined.ChatBubbleOutline, L("Incoming bubble"), trailing = { Dot(s.bubbleIn) }) { pick = "bi" } }
        item { MenuRow(Icons.Outlined.TextFields, L("Outgoing text color"), trailing = { Dot(s.bubbleOutText) }) { pick = "bot" } }
        item { MenuRow(Icons.Outlined.TextFields, L("Incoming text color"), trailing = { Dot(s.bubbleInText) }) { pick = "bit" } }
        item { MenuRow(Icons.Outlined.Wallpaper, L("Chat background"), trailing = { Dot(s.chatWallpaper) }) { pick = "wp" } }
        item { MenuRow(Icons.Outlined.Image, L("Wallpaper image"), sub = if (s.wallpaperImage.isBlank()) L("None") else L("Set")) {
            wallPick.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
        if (s.wallpaperImage.isNotBlank()) item { MenuRow(Icons.Outlined.Delete, L("Remove wallpaper image")) {
            java.io.File(actx.filesDir, s.wallpaperImage).delete(); set { it.copy(wallpaperImage = "") } } }
        item { SwitchRow(Icons.Outlined.ColorLens, L("Use native network colors"), L("Outgoing bubbles take WhatsApp green, Telegram blue…"), s.nativeColors) { v -> set { it.copy(nativeColors = v) } } }
        item { SwitchRow(Icons.Outlined.ChatBubbleOutline, L("Bubble border"), L("Thin outline around messages"), s.bubbleBorder) { v -> set { it.copy(bubbleBorder = v) } } }
        item { SwitchRow(Icons.Outlined.Visibility, L("Ticks on others' group messages"), L("A tap tells who wrote something after it. The network does not tell who has read it."), app.booper.data.Extra.flag("othersTicks")) { v -> app.booper.data.Extra.set("othersTicks", v) } }
        item { SwitchRow(Icons.Outlined.Search, L("Search everything"), L("Also Low Priority"), app.booper.data.Extra.flag("search_all")) { v -> app.booper.data.Extra.set("search_all", v) } }
        item { SwitchRow(Icons.Outlined.Search, L("Search AI chats too"), L("Otherwise only the ones you pinned or put in the inbox"), app.booper.data.Extra.flag("search_ai")) { v -> app.booper.data.Extra.set("search_ai", v) } }
        item { SwitchRow(Icons.Outlined.ChatBubbleOutline, L("See-through bubbles"), L("Only a line in the accent colour; in AI chats too"), app.booper.data.Extra.flag("glass")) { v -> app.booper.data.Extra.set("glass", v) } }
        item {
            Column(Modifier.padding(horizontal = 32.dp, vertical = 8.dp)) {
                Text(L("Group icons"))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(L("Outlined"), L("Filled"), L("Stacked"), L("Tiles"), L("Minimal")).forEachIndexed { i, n ->
                        androidx.compose.material3.FilterChip(s.groupStyle == i, { set { it.copy(groupStyle = i) } }, { Text(n) })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10 to L("White"), 0 to L("Vivid"), 1 to L("Pastel"), 2 to L("Neon"), 3 to L("Mono"), 4 to L("Blue"), 5 to L("Violet"), 6 to L("Rose"), 7 to L("Amber"), 8 to L("Green"), 9 to L("Teal")).forEach { (i, n) ->
                        androidx.compose.material3.FilterChip(s.groupPalette == i, { set { it.copy(groupPalette = i) } }, { Text(n) })
                    }
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(3) { k -> GroupCollage(listOf("Mirza", "Gamze", "Nora", "Ali").drop(k).take(4 - k).ifEmpty { listOf("Ali") }, 52.dp) }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 32.dp, vertical = 8.dp)) {
                Text(L("Background animation"))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    bgNames().forEachIndexed { i, n ->
                        if (n.isNotEmpty()) androidx.compose.material3.FilterChip(s.bgAnim == i || (i == 2 && s.bgAnim == 7), { set { it.copy(bgAnim = i) } }, { Text(n) })
                    }
                }
                Text(L("Animation speed") + ": " + "%.2f".format(s.bgSpeed) + "x")
                BSlider(s.bgSpeed, { v -> set { it.copy(bgSpeed = v) } }, 0.25f..2f)
                if (s.bgAnim == 2 || s.bgAnim == 7) {
                    Text(L("Black hole color"))
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(0xFFFDF1DF, 0xFFFFFFFF, 0L, 0xFF7FB8FF, 0xFFC59CFF, 0xFFFF6A55, 0xFF7DFFB0, 0xFFFF8AC8, 0xFF7DF0FF).forEach { c ->
                            Box(Modifier.size(34.dp).clip(CircleShape).background((if (c == 0L) 0xFFF2B45A else c).color()).border(if (s.holeTint == c) 3.dp else 1.dp, if (s.holeTint == c) Color(0xFF3D7BFF) else Color(0xFF444444), CircleShape).clickable { set { it.copy(holeTint = c) } })
                        }
                    }
                    Text(L("Black hole size") + ": " + (s.holeSize * 100).toInt() + "%")
                    BSlider(s.holeSize, { v -> set { it.copy(holeSize = v) } }, 0.4f..1.2f)
                    Text(L("Black hole brightness") + ": " + (s.bgLight * 100).toInt() + "%")
                    BSlider(s.bgLight, { v -> set { it.copy(bgLight = v) } }, 0.2f..1f)
                }
                Text(L("Background darkness") + ": " + (s.wallDim * 100).toInt() + "%")
                BSlider(s.wallDim, { v -> set { it.copy(wallDim = v) } }, 0f..0.85f)
            }
        }
        item {
            Column(Modifier.padding(horizontal = 32.dp, vertical = 8.dp)) {
                Text(L("Bubble style"))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(L("Plain"), L("Gradient"), L("Glass"), L("Neon edge")).forEachIndexed { i, n -> androidx.compose.material3.FilterChip(s.bubbleLook == i, { set { it.copy(bubbleLook = i) } }, { Text(n) }) }
                }
                Text(L("Bubble animation"))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(L("Off"), L("Shine"), L("Rainbow edge"), L("Breathing edge")).forEachIndexed { i, n -> androidx.compose.material3.FilterChip(s.bubbleMotion == i, { set { it.copy(bubbleMotion = i) } }, { Text(n) }) }
                }
                Text(L("Pinned messages"))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val look = app.booper.data.Extra.text("pin_look")
                    pinLooks().forEach { (k, n) -> androidx.compose.material3.FilterChip(look == k, { app.booper.data.Extra.put("pin_look", k) }, { Text(n) }) }
                }
                Text(L("Bubble opacity") + ": " + (s.bubbleAlpha * 100).toInt() + "%")
                BSlider(s.bubbleAlpha, { v -> set { it.copy(bubbleAlpha = v) } }, 0.15f..1f)
            }
        }
        item {
            Column(Modifier.padding(horizontal = 32.dp)) {
                Text(L("Bubble corners") + ": ${s.bubbleRadius} dp")
                BSlider(s.bubbleRadius.toFloat(), { v -> set { it.copy(bubbleRadius = v.toInt()) } }, 4f..30f)
                Text(L("Message text size") + ": ${s.msgFontSize} sp")
                BSlider(s.msgFontSize.toFloat(), { v -> set { it.copy(msgFontSize = v.toInt()) } }, 13f..24f)
                Text(L("App text scale") + ": " + "%.2f".format(s.fontScale) + "x")
                BSlider(s.fontScale, { v -> set { it.copy(fontScale = v) } }, 0.8f..1.3f)
            }
        }
        item { SwitchRow(Icons.Outlined.AutoAwesome, L("Show AI chats in the inbox too"), L("Off: Claude, ChatGPT and Gemini chats are on the AI screens only"), AiInbox.show) { v -> AiInbox.show = v } }
        item { SwitchRow(Icons.Outlined.AutoAwesome, L("AI chats look like normal chats"), L("Claude, ChatGPT and Gemini with bubbles in your colors instead of their own look"), s.aiBubbles) { v -> set { it.copy(aiBubbles = v) } } }
        item { SwitchRow(Icons.Outlined.ChatBubbleOutline, L("Bubble tails"), null, s.bubbleTails) { v -> set { it.copy(bubbleTails = v) } } }
    }
    if (pick == "chat") ChatPickSheet({ pick = "chat:$it" }) { pick = "" }
    if (pick.startsWith("chat:")) {
        val key = pick.removePrefix("chat:")
        val all by Store.meta.collectAsState()
        LookSheet(key, all[key] ?: app.booper.data.ChatMeta()) { pick = "" }
    }
    when (pick) {
        "accent" -> ColorPickDialog(L("Accent color"), s.accent, { pick = "" }, false) { c -> set { it.copy(accent = c) } }
        "bo" -> ColorPickDialog(L("Outgoing bubble"), s.bubbleOut, { pick = "" }, false) { c -> set { it.copy(bubbleOut = c) } }
        "bi" -> ColorPickDialog(L("Incoming bubble"), s.bubbleIn, { pick = "" }, false) { c -> set { it.copy(bubbleIn = c) } }
        "bot" -> ColorPickDialog(L("Outgoing text color"), s.bubbleOutText, { pick = "" }, false) { c -> set { it.copy(bubbleOutText = c) } }
        "bit" -> ColorPickDialog(L("Incoming text color"), s.bubbleInText, { pick = "" }, false) { c -> set { it.copy(bubbleInText = c) } }
        "wp" -> ColorPickDialog(L("Chat background"), s.chatWallpaper, { pick = "" }) { c -> set { it.copy(chatWallpaper = c) } }
    }
}

@Composable
fun CustomizeScreen() {
    val s by Prefs.s.collectAsState()
    var swipe by remember { mutableStateOf("") }
    var menuPick by remember { mutableStateOf(false) }
    var infoPick by remember { mutableStateOf(false) }
    if (infoPick) AlertDialog(onDismissRequest = { infoPick = false }, confirmButton = { TextButton({ infoPick = false }) { Text(L("Done")) } },
        title = { Text(L("Chat info rows")) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val hidden = s.infoHidden.split(',').filter { it.isNotBlank() }.toSet()
                listOf("note" to "Private note", "stats" to "Chat statistics", "bookmarks" to "Bookmarks", "online" to "Tell me when online", "lang" to "Language of this chat",
                    "timer" to "Disappearing messages", "device" to "Device they wrote from",
                    "sysnotif" to "System notification settings", "remind" to "Remind me", "labels" to "Labels",
                    "vault" to "Move to hidden vault", "pdf" to "Export as PDF", "beside" to "Open beside another chat", "search" to "Search & Media", "media" to "Media visibility",
                    "mute" to "Mute", "mentions" to "Only when I am mentioned", "sound" to "Sound and vibration", "look" to "Look of this chat", "bubble" to "Bubble", "merge" to "Merge with…", "unmerge" to "Unmerge",
                    "invite" to "Invite link", "leave" to "Leave group / channel", "obscure" to "Obscure Messages", "lock" to "Chat lock", "export" to "Export chat", "streak" to "Keep the TikTok streak").forEach { (id, name) ->
                    fun flip() = set { it.copy(infoHidden = (if (id in hidden) hidden - id else hidden + id).joinToString(",")) }
                    Row(Modifier.fillMaxWidth().clickable { flip() }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(L(name), Modifier.weight(1f), fontSize = 16.sp)
                        androidx.compose.material3.Checkbox(id !in hidden, { flip() })
                    }
                }
            }
        })
    if (menuPick) MenuPicker { menuPick = false }
    SubPage(L("Customize")) {
        item { SmallRows() }
        item { ExtraRows("customize") }
        item { Header(L("Swipe actions")) }
        item { SwitchRow(Icons.Outlined.Swipe, L("Swipe sideways to change the page"), L("Off: a chat has an action on both sides"), s.swipePages) { v -> Prefs.update { it.copy(swipePages = v) } } }
        if (s.swipePages) item { MenuRow(Icons.Outlined.Swipe, L("Swipe right"), sub = actionLabel(s.rowRight)) { swipe = "rr" } }
        else {
            item { MenuRow(Icons.Outlined.Swipe, L("Swipe right"), sub = actionLabel(s.swipeRight)) { swipe = "r" } }
            item { MenuRow(Icons.Outlined.Swipe, L("Swipe left"), sub = actionLabel(s.swipeLeft)) { swipe = "l" } }
        }
        item { MenuRow(Icons.Outlined.Swipe, L("Favorite pulled up"), sub = actionLabel(s.favUp)) { swipe = "fu" } }
        item { MenuRow(Icons.Outlined.Swipe, L("Favorite pulled down"), sub = actionLabel(s.favDown)) { swipe = "fd" } }
        item { Header(L("Inbox")) }
        item { MenuRow(Icons.Outlined.MoreHoriz, L("Long-press menu"), sub = L("Which actions appear when a chat is held")) { menuPick = true } }
        item { MenuRow(Icons.Outlined.MoreHoriz, L("Chat info rows"), sub = L("Holding a row on that page hides it too")) { infoPick = true } }
        item { SwitchRow(Icons.Outlined.VerticalSplit, L("Open beside another chat"), L("Adds it to chat info: two chats on the screen at once"), s.secondChat) { v -> set { it.copy(secondChat = v) } } }
        item { SwitchRow(Icons.Outlined.ViewAgenda, L("Recap"), L("A line on top of the inbox; made on this phone, nothing is sent"), Recap.on) { Recap.on = it } }
        item { MenuRow(Icons.Outlined.ViewAgenda, L("Open the recap"), sub = L("Who wrote what, and about what")) { Nav.push(Screen.Recap) } }
        item { SwitchRow(Icons.Outlined.FavoriteBorder, L("Favorites row"), L("Pinned chats as big avatars on top"), s.showFavorites) { v -> set { it.copy(showFavorites = v) } } }
        if (s.showFavorites) item { SwitchRow(Icons.Outlined.ViewAgenda, L("Favorites in one row"), L("Off: two rows when there are more than 4"), s.favRows == 1) { v -> set { it.copy(favRows = if (v) 1 else 0) } } }
        item { SwitchRow(Icons.Outlined.Link, L("Merge chats automatically"), L("Link the same person's chats on different networks by name"), s.autoMerge) { v -> set { it.copy(autoMerge = v) } } }
        item { SwitchRow(Icons.Outlined.ViewAgenda, L("Compact list"), null, s.compact) { v -> set { it.copy(compact = v) } } }
        item { SwitchRow(Icons.Outlined.HorizontalRule, L("Dividers"), null, s.dividers) { v -> set { it.copy(dividers = v) } } }
        item { SwitchRow(Icons.Outlined.Badge, L("Network badges on avatars"), null, s.netBadges) { v -> set { it.copy(netBadges = v) } } }
        item { SwitchRow(Icons.Outlined.Person, L("Sender dots in previews"), null, s.senderDots) { v -> set { it.copy(senderDots = v) } } }
        item { SwitchRow(Icons.Outlined.Folder, L("Folders above the inbox"), L("Work, family, school… Hold a folder to choose its chats"), s.folderBar) { v -> set { it.copy(folderBar = v) } } }
        item { SwitchRow(Icons.Outlined.RestartAlt, L("Continue where I left off"), L("A chat opens at the place you were reading; the arrow at the bottom right goes to the newest message"), s.keepPlace) { v -> set { it.copy(keepPlace = v) } } }
        item {
            var skip by remember { mutableStateOf(app.booper.engine.Silence.skip) }
            SwitchRow(Icons.Outlined.MusicNote, L("Skip silence"), L("Long pauses in voice messages are jumped over"), skip) { v -> skip = v; app.booper.engine.Silence.skip = v }
        }
        item { Header(L("Auto-archive")) }
        item {
            Column(Modifier.padding(horizontal = 32.dp, vertical = 6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(L("Off"), L("After reading"), L("After replying")).forEachIndexed { i, n -> Pill(n, s.autoArchive == i) { set { it.copy(autoArchive = i) } } }
                }
                if (s.autoArchive != 0) {
                    Text(L("Delay") + ": " + if (s.autoArchiveMin == 0) L("Immediately") else "${s.autoArchiveMin} " + L("min"), Modifier.padding(top = 10.dp))
                    BSlider(s.autoArchiveMin.toFloat(), { v -> set { it.copy(autoArchiveMin = v.toInt()) } }, 0f..60f)
                    Text(L("Archived chats come back to the inbox on the next incoming message."), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            val wctx = LocalContext.current
            MenuRow(Icons.Outlined.Widgets, L("Home screen widget"), sub = L("Your newest chats on the home screen")) {
                val ok = runCatching { android.appwidget.AppWidgetManager.getInstance(wctx).requestPinAppWidget(android.content.ComponentName(wctx, app.booper.service.ChatWidget::class.java), null, null) }.getOrDefault(false)
                if (!ok) Toast.makeText(wctx, L("Add it from your home screen: long-press, Widgets, Booper"), Toast.LENGTH_LONG).show()
            }
        }
        item { Header(L("Inbox visibility per network")) }
        Network.entries.filter { it.kind != Kind.AI }.forEach { n ->
            item(key = "nv" + n.name) {
                val mode = s.netMode(n)
                MenuRow(Icons.Outlined.Inbox, n.title, sub = listOf(L("All chats"), L("Only DMs"), L("None"))[mode]) { set { it.withNetMode(n, (mode + 1) % 3) } }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 32.dp)) {
                Text(L("Avatar size") + ": ${s.avatarSize} dp")
                BSlider(s.avatarSize.toFloat(), { v -> set { it.copy(avatarSize = v.toInt()) } }, 40f..76f)
            }
        }
        item { Header(L("Chat")) }
        item { SwitchRow(Icons.Outlined.CameraAlt, L("Camera button in composer"), null, s.cameraButton) { v -> set { it.copy(cameraButton = v) } } }
        item { SwitchRow(Icons.Outlined.Link, L("Link previews"), null, s.linkPreviews) { v -> set { it.copy(linkPreviews = v) } } }
        item { Header(L("Message menu")) }
        item { androidx.compose.material3.TextButton({ MessageMenu.showAll() }, Modifier.padding(horizontal = 12.dp)) { Text(L("Show all")) } }
        items(MessageMenu.rows.size) { i ->
            val (id, name) = MessageMenu.rows[i]
            Row(Modifier.fillMaxWidth().clickable { MessageMenu.show(id, id in MessageMenu.hidden()) }.padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(L(name), Modifier.weight(1f), fontSize = 16.sp)
                androidx.compose.material3.Switch(id !in MessageMenu.hidden(), { MessageMenu.show(id, it) })
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)) {
                Text(L("People without a photo"), fontSize = 16.sp)
                Row(Modifier.padding(top = 8.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    listOf(L("Letters") to app.booper.engine.Faces.LETTERS, L("Simple") to app.booper.engine.Faces.SIMPLE, L("Colour") to app.booper.engine.Faces.COLOUR, L("Drawn") to app.booper.engine.Faces.DRAWN)
                        .forEach { (n, v) -> Pill(n, app.booper.engine.Faces.style == v) { app.booper.engine.Faces.style = v } }
                }
                // what the chosen style looks like
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                    listOf("Ada", "Bora", "Cem", "Deniz", "Ece").forEach { Avatar(null, it, 44.dp) }
                }
            }
        }
        item {
            val store = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("booper", 0)
            var on by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(store.getBoolean("socialTiktok", false)) }
            SwitchRow(Icons.Outlined.PlayCircle, L("TikTok videos in Social"), null, on) { v -> on = v; store.edit().putBoolean("socialTiktok", v).apply() }
        }
        item { SwitchRow(Icons.Outlined.Event, L("Date separators"), null, s.timeSeparators) { v -> set { it.copy(timeSeparators = v) } } }
        item { SwitchRow(Icons.Outlined.Reply, L("Swipe message to reply"), null, s.swipeReply) { v -> set { it.copy(swipeReply = v) } } }
        item {
            var on by remember { mutableStateOf(app.booper.engine.MsgTranslate.enabled) }
            var service by remember { mutableStateOf(app.booper.engine.MsgTranslate.service) }
            var pick by remember { mutableStateOf(false) }
            var cur by remember { mutableStateOf(app.booper.engine.MsgTranslate.target) }
            Column {
            SwitchRow(Icons.Outlined.Translate, L("Translate messages"), L("Online: a message you translate is sent to the service chosen here"), on) { v -> on = v; app.booper.engine.MsgTranslate.enabled = v }
            if (on) Row(Modifier.padding(horizontal = 32.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Google", "MyMemory").forEachIndexed { i, n -> Pill(n, service == i) { service = i; app.booper.engine.MsgTranslate.service = i } }
            }
            if (on) MenuRow(Icons.Outlined.Translate, L("Translate messages into"), sub = if (cur.isBlank()) L("Phone's language") else app.booper.engine.MsgTranslate.name(cur)) { pick = true }
            if (pick) LanguageDialog(L("Translate messages into"), listOf("" to L("Phone's language")) + app.booper.engine.MsgTranslate.languages(), cur, { pick = false }) { app.booper.engine.MsgTranslate.target = it; cur = it; pick = false }
            }
        }
        item {
            var open by remember { mutableStateOf(false) }
            MenuRow(Icons.Outlined.ClosedCaption, L("Voice to text"), sub = L("Language, speech models and who writes it out")) { open = true }
            if (open) VoiceTextDialog { open = false }
        }
        item {
            Column(Modifier.padding(horizontal = 32.dp, vertical = 8.dp)) {
                Text(L("Collapse long messages after") + ": " + if (s.collapseLines == 0) L("Never") else "${s.collapseLines} " + L("lines"))
                BSlider(s.collapseLines.toFloat(), { v -> set { it.copy(collapseLines = v.toInt()) } }, 0f..12f, steps = 11)
            }
        }
        item {
            Column(Modifier.padding(horizontal = 32.dp, vertical = 8.dp)) {
                Text(L("Send button"))
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(L("White"), L("Accent"), L("Plain")).forEachIndexed { i, n -> Pill(n, s.sendStyle == i) { set { it.copy(sendStyle = i) } } }
                }
            }
        }
    }
    if (swipe.isNotEmpty()) AlertDialog(onDismissRequest = { swipe = "" }, confirmButton = { TextButton({ swipe = "" }) { Text(L("Close")) } },
        title = { Text(when (swipe) { "l" -> L("Swipe left"); "fu" -> L("Favorite pulled up"); "fd" -> L("Favorite pulled down"); else -> L("Swipe right") }) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) { (if (swipe.startsWith("f")) favActions else swipeActions).forEach { a -> Row(Modifier.fillMaxWidth().clickable { val w = swipe; set { when (w) { "r" -> it.copy(swipeRight = a); "l" -> it.copy(swipeLeft = a); "rr" -> it.copy(rowRight = a); "fu" -> it.copy(favUp = a); else -> it.copy(favDown = a) } }; swipe = "" }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(actionIcon(a), null, tint = actionColor(a)); Spacer(Modifier.width(14.dp)); Text(actionLabel(a), fontSize = 17.sp)
            } } }
        })
}

@Composable
internal fun LanguageDialog(title: String, options: List<Pair<String, String>>, current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color.Black, title = { Text(title) }, confirmButton = { TextButton(onDismiss) { Text(L("Close")) } }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            options.forEach { (code, name) -> Text(name, Modifier.fillMaxWidth().clickable { onPick(code) }.padding(vertical = 12.dp), fontSize = 16.sp,
                fontWeight = if (code == current) FontWeight.Bold else FontWeight.Normal, color = if (code == current) Color.White else Color(0xFFB0B0B4)) }
        }
    })
}

@Composable
private fun Dot(c: Long) = Box(Modifier.size(28.dp).clip(CircleShape).background(if (c == 0L) Color.Transparent else c.color()).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))

/** By number; "" is one that is now the same as another (7 was a second black hole). */
internal fun bgNames() = listOf(L("Off"), L("Cherry blossoms"), L("Black hole"), L("Snow"), L("Hearts"), L("Stars"), L("Bubbles"), "", L("Sakura tree"), L("Shooting stars"), L("Aurora"), L("Fireflies"), L("Supernova"))

/** A small chat drawn with the look in use: the settings of all chats, or with [m] one chat's own. */
@Composable
internal fun ChatPreview(s: Settings, m: app.booper.data.ChatMeta?, modifier: Modifier) {
    val ctx = LocalContext.current
    val wall = if (m != null && m.wall != 0L) m.wall.color() else if (s.chatWallpaper != 0L) s.chatWallpaper.color() else MaterialTheme.colorScheme.background
    val name = m?.wallImage.orEmpty().ifBlank { if (m != null && m.wall != 0L) "" else s.wallpaperImage }
    val picture = remember(name) { name.takeIf { it.isNotBlank() }?.let { java.io.File(ctx.filesDir, it) }?.takeIf { it.exists() } }
    val anim = if (m != null && m.anim > 0) m.anim - 1 else s.bgAnim
    val mine = if (m != null && m.bubbleColor != 0L) m.bubbleColor else s.bubbleOut
    val theirs = if (m != null && m.bubbleIn != 0L) m.bubbleIn else s.bubbleIn
    val shape = RoundedCornerShape(20.dp)
    Box(modifier.clip(shape).background(wall).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)) {
        if (picture != null) coil.compose.AsyncImage(picture, null, Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        if (s.wallDim > 0f) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = s.wallDim.coerceAtMost(0.9f))))
        Column(Modifier.matchParentSize().bgAnimation(anim).padding(14.dp), verticalArrangement = Arrangement.Bottom) {
            @Composable fun bubble(t: String, paper: Long, ink: Color) = Text(t, color = ink, fontSize = s.msgFontSize.sp,
                modifier = Modifier.clip(RoundedCornerShape(s.bubbleRadius.dp)).background(paper.color().copy(alpha = s.bubbleAlpha.coerceIn(0.1f, 1f))).bubbleFx(s, RoundedCornerShape(s.bubbleRadius.dp)).padding(horizontal = 16.dp, vertical = 10.dp))
            // a colour chosen for one chat gets writing that can be read on it
            bubble(L("Hey! This is an incoming message"), theirs, if (theirs == s.bubbleIn) s.bubbleInText.color() else readable(s.bubbleInText.color(), theirs.color()))
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                bubble(L("And this one is outgoing ✨"), mine, if (mine == s.bubbleOut) s.bubbleOutText.color() else readable(s.bubbleOutText.color(), mine.color()))
            }
        }
    }
}

@Composable
fun NotificationsScreen() {
    val s by Prefs.s.collectAsState()
    val ctx = LocalContext.current
    var kw by remember { mutableStateOf(false) }
    var soundDlg by remember { mutableStateOf(false) }
    var sound by remember { mutableStateOf(Notifier.currentSound()) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            val u = r.data?.getParcelableExtra<Uri>(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            val v = u?.toString() ?: "none"
            Notifier.setSound(ctx, v); sound = v
            u?.let { runCatching { android.media.RingtoneManager.getRingtone(ctx, it).play() } }
        }
    }
    SubPage(L("Notifications")) {
        item { SwitchRow(Icons.Outlined.Notifications, L("Notifications"), null, s.notifications) { v -> set { it.copy(notifications = v) } } }
        item { BackChoices() }
        item { SwitchRow(Icons.Outlined.ChatBubbleOutline, L("Message preview"), null, s.notifPreview) { v -> set { it.copy(notifPreview = v) } } }
        item { SwitchRow(Icons.Outlined.AlternateEmail, L("Mentions always notify"), L("@you, @all and @everyone ring even in muted or Low Priority groups"), s.mentionAlways) { v -> set { it.copy(mentionAlways = v) } } }
        item { SwitchRow(Icons.Outlined.ViewAgenda, L("Custom notification layout"), L("Booper's own layout instead of Android's conversation style"), s.customNotif) { v -> set { it.copy(customNotif = v) } } }
        if (s.customNotif) item { SwitchRow(Icons.Outlined.OpenInFull, L("Detailed pop-up"), L("Off: brief, in the style your phone is set to. On: Booper's own large one; Samsung's Brief style may not show it."), s.popDetailed) { v -> set { it.copy(popDetailed = v) } } }
        item {
            // read again when coming back from Android's settings
            val front by Engine.front.collectAsState()
            val bad = remember(front) { Notifier.popProblem() }
            MenuRow(Icons.Outlined.Notifications, L("Pop-ups on the phone"), sub = when (bad) { 1 -> L("Notifications of Booper are off on this phone. Tap to turn them on."); 2 -> L("Pop-ups are turned off for the Messages channel. Tap to turn them on."); else -> L("Brief or detailed for Booper alone, in the phone's settings") }) {
                runCatching { ctx.startActivity(if (bad == 2) Intent(SysSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(SysSettings.EXTRA_CHANNEL_ID, Notifier.CH_MSG)
                    else Intent(SysSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName)) }
            }
        }
        item {
            val c = androidx.compose.ui.platform.LocalContext.current
            var mode by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(app.booper.engine.Popup.mode) }
            val front by Engine.front.collectAsState()
            val allowed = androidx.compose.runtime.remember(front, mode) { SysSettings.canDrawOverlays(c) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)) {
                Text(L("Booper's own small pop-up"), fontSize = 16.sp)
                Text(if (mode > 0 && !allowed) L("Allow Booper to display over other apps, or it cannot show") else L("For phones that hold pop-ups back while a game or video fills the screen"), fontSize = 13.sp)
                Row(Modifier.padding(top = 8.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    listOf(L("Off"), L("In full screen"), L("Over every app")).forEachIndexed { i, n -> Pill(n, mode == i) {
                        mode = i; app.booper.engine.Popup.mode = i
                        if (i > 0 && !SysSettings.canDrawOverlays(c)) runCatching { c.startActivity(Intent(SysSettings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + c.packageName))) }
                    } }
                }
            }
        }
        item { SwitchRow(Icons.Outlined.RadioButtonUnchecked, L("White ring around the network logo"), null, s.netRing) { v -> set { it.copy(netRing = v) } } }
        item {
            var v by remember(s.quickEmojis) { mutableStateOf(s.quickEmojis) }
            androidx.compose.material3.OutlinedTextField(v, { t -> v = t; if (t.isNotBlank()) set { it.copy(quickEmojis = t) } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                singleLine = true, label = { Text(L("Quick emojis (space between)")) })
        }
        item { SwitchRow(Icons.Outlined.PhotoLibrary, L("Photo stacks"), L("Photos sent together show as one pile"), s.photoStack) { v -> set { it.copy(photoStack = v) } } }
        item { SwitchRow(Icons.Outlined.Reply, L("Quick reply popup"), L("Tapping a notification opens a floating reply window"), s.quickReply) { v -> set { it.copy(quickReply = v) } } }
        item { SwitchRow(Icons.Outlined.Keyboard, L("Inline reply in notification"), L("Off: Reply opens Booper's black reply window"), s.inlineReply) { v -> set { it.copy(inlineReply = v) } } }
        item { SwitchRow(Icons.Outlined.Sync, L("Background connection"), L("Keeps networks connected without Google services"), s.backgroundSync) { v ->
            set { it.copy(backgroundSync = v) }; if (v) SyncService.start(ctx) else SyncService.stop(ctx); app.booper.service.MailJob.plan(ctx) } }
        item { SwitchRow(Icons.Outlined.BatterySaver, L("Save battery in the background"), L("Networks that run as web pages (TikTok, Reddit…) are looked at every 3 minutes, Instagram every 90 seconds. Others arrive at once."), s.webSaver) { v ->
            set { it.copy(webSaver = v) }; if (!v) app.booper.engine.Engine.wakeWeb() } }
        item { SwitchRow(Icons.Outlined.Link, L("Open links in Booper"), L("Android asks you to switch the addresses on: tap, then Add link"), false) {
            runCatching { ctx.startActivity(android.content.Intent(if (android.os.Build.VERSION.SDK_INT >= 31) android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS else android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName))) }
        } }
        item {
            Column(Modifier.padding(horizontal = 32.dp)) {
                Text(L("Sync interval") + ": ${s.syncIntervalSec} s")
                BSlider(s.syncIntervalSec.toFloat(), { v -> set { it.copy(syncIntervalSec = v.toInt()) } }, 2f..30f)
            }
        }
        item {
            // read again when coming back from Android's settings
            val front by app.booper.engine.Engine.front.collectAsState()
            val on = remember(front) { app.booper.service.QuietKeep.allowed(ctx) }
            SwitchRow(Icons.Outlined.VisibilityOff, L("Hide from \"active apps\""), L("Android keeps Booper connected through notification access instead of a visible service. Booper reads no notifications. Needs the battery exception too."), on) {
                val pm = ctx.getSystemService(android.os.PowerManager::class.java)
                if (!on && !pm.isIgnoringBatteryOptimizations(ctx.packageName)) runCatching { ctx.startActivity(Intent(SysSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:${ctx.packageName}"))) }
                else runCatching { ctx.startActivity(Intent(SysSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 27) item {
            val front by app.booper.engine.Engine.front.collectAsState()
            val on = remember(front) { app.booper.service.AppBell.allowed(ctx) }
            SwitchRow(Icons.Outlined.NotificationsActive, L("Official apps wake Booper"), L("Where Claude, TikTok, Messenger, X or Gmail is installed too, its notification tells Booper to look at once, and hidden pages run less. Booper sees which app it came from, and does not read title or text. Android asks for the permission."), on) {
                if (!on) app.booper.service.AppBell.offer(ctx, true)
                runCatching { ctx.startActivity(Intent(SysSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            }
        }
        item { MenuRow(Icons.Outlined.NotificationsOff, L("Hide connection notification"), L("Android keeps Booper connected; turn the \"Background connection\" channel off to hide its notification")) {
            ctx.startActivity(Intent(SysSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(SysSettings.EXTRA_CHANNEL_ID, Notifier.CH_SYNC)) } }
        item { MenuRow(Icons.Outlined.MusicNote, L("Notification sound"), sub = Notifier.soundLabel(sound)) { soundDlg = true } }
        item {
            var on by remember { mutableStateOf(app.booper.engine.MailWatch.enabled) }
            SwitchRow(Icons.Outlined.Mail, L("New mail"), L("For this alone Booper need not stay connected: Android wakes it at the pause chosen below. Works with an app password or Gmail's own page."), on) { v -> on = v; app.booper.engine.MailWatch.enabled = v; app.booper.service.MailJob.plan(ctx) }
            var every by remember { mutableStateOf(app.booper.engine.MailWatch.minutes) }
            var pick by remember { mutableStateOf(false) }
            fun label(n: Int) = if (n == 0) L("While the chats are connected: every minute") else L("Every %d minutes").format(n)
            if (on) MenuRow(Icons.Outlined.Mail, L("How often mail is looked for"), sub = label(every)) { pick = true }
            if (pick) LanguageDialog(L("How often mail is looked for"), listOf(0, 15, 30, 60, 180).map { "$it" to label(it) }, "$every", { pick = false }) { v -> every = v.toInt(); app.booper.engine.MailWatch.minutes = every; app.booper.service.MailJob.plan(ctx); pick = false }
        }
        if (Store.accounts.value.any { it.network in setOf(Network.CLAUDE_WEB, Network.CHATGPT_WEB, Network.GEMINI_WEB) }) item { AiLiveRows() }
        item { MenuRow(Icons.Outlined.Key, L("Notification keywords"), sub = s.keywords.ifBlank { L("None") }) { kw = true } }
        item {
            var ask by remember { mutableStateOf(false) }
            MenuRow(Icons.Outlined.Key, L("Ready answers in notifications"), sub = app.booper.engine.Notifier.words().joinToString(", ")) { ask = true }
            if (ask) {
                var t by remember { mutableStateOf(app.booper.engine.Notifier.words().joinToString(", ")) }
                AlertDialog(onDismissRequest = { ask = false }, title = { Text(L("Ready answers in notifications")) }, text = { OutlinedTextField(t, { t = it }, singleLine = true) },
                    confirmButton = { TextButton({ app.booper.data.Extra.put("quickWords", t.trim()); ask = false }) { Text(L("Save")) } })
            }
        }
        item { SwitchRow(Icons.Outlined.Key, L("Emojis on notification buttons"), L("Off: plain signs, a tick, a cross and a heart"), app.booper.data.Extra.flag("emojiButtons")) { app.booper.data.Extra.set("emojiButtons", it) } }
        item { SwitchRow(Icons.Outlined.Key, L("Hide content on the lock screen"), L("Only \"New message\" shows while the phone is locked"), app.booper.data.Extra.flag("hideOnLock")) { app.booper.data.Extra.set("hideOnLock", it) } }
        item { SwitchRow(Icons.Outlined.Key, L("Missed call reminder"), L("Half an hour after a missed call"), app.booper.data.Extra.flag("callReminder")) { app.booper.data.Extra.set("callReminder", it) } }
        item {
            var d by remember { mutableStateOf(app.booper.engine.Nudge.days) }
            var pick by remember { mutableStateOf(false) }
            fun label(n: Int) = if (n == 0) L("Off") else L("After %d days").format(n)
            MenuRow(Icons.Outlined.Person, L("Remind me of people"), sub = label(d) + " · " + L("When you have not written with someone for a while; one person a day at most")) { pick = true }
            if (pick) LanguageDialog(L("Remind me of people"), listOf(0, 14, 30, 60, 90).map { "$it" to label(it) }, "$d", { pick = false }) { v -> d = v.toInt(); app.booper.engine.Nudge.days = d; pick = false }
        }
        item { SwitchRow(Icons.Outlined.RecordVoiceOver, L("Noisy mode"), L("Read notifications out loud"), s.noisyMode) { v -> set { it.copy(noisyMode = v) } } }
        if (s.showBypassDnd) item { SwitchRow(Icons.Outlined.DoNotDisturbOn, L("Bypass Do Not Disturb"), null, s.bypassDnd) { v -> set { it.copy(bypassDnd = v) } } }
        item { MenuRow(Icons.Outlined.Notifications, L("System notification settings")) {
            ctx.startActivity(Intent(SysSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName)) } }
    }
    if (soundDlg) AlertDialog(onDismissRequest = { soundDlg = false }, title = { Text(L("Notification sound")) },
        text = {
            Column {
                listOf("" to "Booper", "default" to L("System default"), "none" to L("Silent")).forEach { (v, label) ->
                    Row(Modifier.fillMaxWidth().clickable {
                        Notifier.setSound(ctx, v); sound = v; soundDlg = false
                        if (v != "none") runCatching { android.media.RingtoneManager.getRingtone(ctx, Notifier.soundUri()).play() }
                    }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(sound == v, null, colors = RadioButtonDefaults.colors(selectedColor = Color.White)); Spacer(Modifier.width(12.dp)); Text(label)
                    }
                }
                Row(Modifier.fillMaxWidth().clickable {
                    soundDlg = false
                    pick.launch(Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_NOTIFICATION)
                        .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                        .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Notifier.soundUri()))
                }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(sound !in listOf("", "default", "none"), null, colors = RadioButtonDefaults.colors(selectedColor = Color.White)); Spacer(Modifier.width(12.dp))
                    Text(if (sound !in listOf("", "default", "none")) L("Choose from device") + ": " + Notifier.soundLabel(sound) else L("Choose from device") + "…")
                }
            }
        }, confirmButton = { TextButton({ soundDlg = false }) { Text(L("Close")) } })
    if (kw) {
        var t by remember { mutableStateOf(s.keywords) }
        AlertDialog(onDismissRequest = { kw = false }, title = { Text(L("Notification keywords")) },
            text = { OutlinedTextField(t, { t = it }, label = { Text(L("comma separated")) }) },
            confirmButton = { TextButton({ set { it.copy(keywords = t) }; kw = false }) { Text(L("Save")) } })
    }
}

@Composable
fun PrivacyScreen() {
    val s by Prefs.s.collectAsState()
    var enc by remember { mutableStateOf(false) }
    if (enc) AlertDialog(onDismissRequest = { enc = false }, title = { Text(L("Encryption")) }, confirmButton = { TextButton({ enc = false }) { Text(L("Close")) } }, text = {
        Text(L("Files copied off this phone cannot be read without it: no other app, computer or person has the key.\n\nNot covered: photos, videos and voice messages in the cache, WhatsApp's connection data and the cookies of web pages. Android keeps other apps away from these. A virus with full control over a rooted phone can read whatever you can read while Booper is open; only a clean phone helps against that."))
    })
    SubPage(L("Privacy & lock")) {
        item { SwitchRow(Icons.Outlined.Fingerprint, L("App lock"), L("Biometrics / screen lock when opening"), s.appLock) { v -> Nav.auth(L("App lock")) { set { it.copy(appLock = v) } } } }
        item {
            PatternLock.load()
            var setup by remember { mutableStateOf(false) }
            if (setup) PatternSetup({ setup = false }) { setup = false }
            Column(Modifier.padding(horizontal = 30.dp, vertical = 8.dp)) {
                Text(L("Unlock with"), fontSize = 15.sp)
                @Composable fun way(t: String, sub: String, chosen: Boolean, pick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = pick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(chosen, pick, colors = RadioButtonDefaults.colors(selectedColor = Color.White))
                    Column { Text(t, fontSize = 14.sp); Text(sub, fontSize = 12.sp, color = Color(0xFF9A9A9E)) }
                }
                // the old lock stays until the new pattern was drawn twice the same
                way(L("Android's lock"), L("Fingerprint, PIN or the phone's pattern"), !PatternLock.on) { if (PatternLock.on) Nav.auth(L("Unlock with")) { PatternLock.off() } }
                way(L("Booper pattern"), L("Its own pattern in the middle of the lock screen; Android's lock stays under it"), PatternLock.on) { if (!PatternLock.on) Nav.auth(L("Booper pattern")) { setup = true } }
                if (PatternLock.on) Text(L("Change pattern"), Modifier.padding(start = 48.dp, top = 2.dp).clickable { Nav.auth(L("Change pattern")) { setup = true } }.padding(vertical = 6.dp), fontSize = 14.sp, color = Color.White)
            }
        }
        if (s.appLock) item {
            Column(Modifier.padding(horizontal = 32.dp)) {
                Text(L("Lock after") + ": ${s.appLockTimeoutSec} s")
                BSlider(s.appLockTimeoutSec.toFloat(), { v -> set { it.copy(appLockTimeoutSec = v.toInt()) } }, 0f..600f)
            }
        }
        item { SwitchRow(Icons.Outlined.Lock, L("Chat lock"), L("Open locked chats with biometrics"), s.chatLock) { v -> set { it.copy(chatLock = v) } } }
        item { SwitchRow(Icons.Outlined.VisibilityOff, L("Tell WhatsApp what I read"), L("Off: they do not see blue ticks from you, and the chat stays unread on your phone"), app.booper.data.Extra.flag("wa_seen")) { v -> app.booper.data.Extra.set("wa_seen", v) } }
        item { SwitchRow(Icons.Outlined.VisibilityOff, L("Tell Instagram what I read"), L("Off: they do not see \"seen\" from you"), app.booper.data.Extra.flag("ig_seen")) { v -> app.booper.data.Extra.set("ig_seen", v) } }
        item { SwitchRow(Icons.Outlined.VisibilityOff, L("Incognito mode"), L("No read receipts until you mark a chat read"), s.incognito) { v -> set { it.copy(incognito = v) } } }
        item { SwitchRow(Icons.Outlined.Contrast, L("Blur all messages"), null, s.obscureAll) { v -> set { it.copy(obscureAll = v) } } }
        item { SwitchRow(Icons.Outlined.Screenshot, L("Block screenshots"), null, s.secureScreen) { v -> set { it.copy(secureScreen = v) } } }
        item { SwitchRow(Icons.Outlined.VisibilityOff, L("Appear offline on WhatsApp"), L("Booper does not send that you are online, and still asks who else is. WhatsApp may not answer while you are offline."), app.booper.data.Extra.flag("invisible", true)) { app.booper.data.Extra.set("invisible", it); app.booper.engine.Native.applyAutoDownload() } }
        item { SwitchRow(Icons.Outlined.Info, L("Events in WhatsApp chats"), L("Who joined, left or became an admin, changed settings and security codes"), app.booper.engine.ChatNotes.shown) { app.booper.engine.ChatNotes.shown = it } }
        item { SwitchRow(Icons.Outlined.VisibilityOff, L("Hide that you are typing"), null, app.booper.data.Extra.flag("hideTyping")) { app.booper.data.Extra.set("hideTyping", it) } }
        item { SwitchRow(Icons.Outlined.Contrast, L("Shoulder surfing filter"), L("In chats only the lines around your finger can be read"), app.booper.data.Extra.flag("shoulder")) { app.booper.data.Extra.set("shoulder", it) } }
        item { SwitchRow(Icons.Outlined.Lock, L("Shake to lock"), L("Three hard shakes; unlocks with biometrics"), app.booper.data.Extra.flag("shakeLock")) { app.booper.data.Extra.set("shakeLock", it) } }
        item {
            var keep by remember { mutableStateOf(Store.keepDeleted) }
            SwitchRow(Icons.Outlined.Delete, L("Keep deleted messages"), L("What others take back stays here, marked as deleted"), keep) { v -> keep = v; Store.keepDeleted = v }
        }
        item {
            var place by remember { mutableStateOf(Store.hidePlace) }
            SwitchRow(Icons.Outlined.VisibilityOff, L("Remove location from photos"), L("Where a photo or video was taken is not sent along"), place) { v -> place = v; Store.hidePlace = v }
        }
        item { MenuRow(Icons.Outlined.Lock, L("Hidden vault"), sub = L("Chats that appear nowhere and send no notifications; opens with its own PIN")) { HiddenVault.ask = "" } }
        item { MenuRow(Icons.Outlined.Key, L("Encryption"), sub = L("On. Messages, sessions and passwords are stored encrypted; the key is in the phone's secure hardware.")) { enc = true } }
        item { MenuRow(Icons.Outlined.VisibilityOff, L("Reddit filter"), sub = L("Blocked words and people; opens with your lock")) { Nav.auth(L("Reddit filter")) { Nav.push(Screen.RedditFilter) } } }
    }
}

@Composable
fun LabsScreen() {
    val s by Prefs.s.collectAsState()
    SubPage(L("Labs")) {
        item { Text(L("Experimental features. They may change or be removed."), Modifier.fillMaxWidth().padding(16.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)).padding(16.dp)) }
        item { SwitchRow(Icons.Outlined.Vibration, L("Advanced haptic feedback"), null, s.haptics) { v -> set { it.copy(haptics = v) } } }
        item { SwitchRow(Icons.Outlined.Fingerprint, L("App lock"), null, s.appLock) { v -> Nav.auth(L("App lock")) { set { it.copy(appLock = v) } } } }
        item { SwitchRow(Icons.Outlined.Lock, L("Chat lock"), null, s.chatLock) { v -> set { it.copy(chatLock = v) } } }
        item {
            Column(Modifier.padding(horizontal = 30.dp, vertical = 8.dp)) {
                Text(L("Ask for unlock"), fontSize = 15.sp)
                listOf(L("Once until the app is closed"), L("After the timeout below"), L("Every time the app opens")).forEachIndexed { i, t ->
                    Row(Modifier.fillMaxWidth().clickable { set { it.copy(lockMode = i) } }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(s.lockMode == i, { set { it.copy(lockMode = i) } }, colors = RadioButtonDefaults.colors(selectedColor = Color.White))
                        Text(t, fontSize = 14.sp)
                    }
                }
                if (s.lockMode == 1) {
                    Text(L("Lock after") + ": ${s.appLockTimeoutSec} s", fontSize = 14.sp)
                    BSlider(s.appLockTimeoutSec.toFloat(), { v -> set { it.copy(appLockTimeoutSec = v.toInt()) } }, 0f..600f)
                }
            }
        }
        item { SwitchRow(Icons.Outlined.ChatBubbleOutline, L("Chat bubbles"), L("Floating conversation bubbles from notifications"), s.bubbles) { v -> set { it.copy(bubbles = v) } } }
        item { SwitchRow(Icons.Outlined.Image, L("Big photos in notifications"), L("No bubble button on those"), s.bigPhoto) { v -> set { it.copy(bigPhoto = v) } } }
        item { SwitchRow(Icons.Outlined.Sell, L("Network icon on notifications"), L("WhatsApp, Telegram and the like, also on bubbles"), s.netBadge) { v -> set { it.copy(netBadge = v) } } }
        item { SwitchRow(Icons.Outlined.Fingerprint, L("Lock in bubbles"), L("Off: bubbles open without asking"), s.lockBubbles) { v -> set { it.copy(lockBubbles = v) } } }
        item { SwitchRow(Icons.Outlined.Archive, L("Archive in composer"), null, s.archiveInComposer) { v -> set { it.copy(archiveInComposer = v) } } }
        item { SwitchRow(Icons.Outlined.DoNotDisturbOn, L("Show bypass DND toggle"), null, s.showBypassDnd) { v -> set { it.copy(showBypassDnd = v) } } }
        item { SwitchRow(Icons.Outlined.FavoriteBorder, L("Flippy reactions"), null, s.flippyReactions) { v -> set { it.copy(flippyReactions = v) } } }
        item { SwitchRow(Icons.Outlined.KeyboardReturn, L("Enter to send"), null, s.enterToSend) { v -> set { it.copy(enterToSend = v) } } }
        item { SwitchRow(Icons.Outlined.RecordVoiceOver, L("Noisy mode"), null, s.noisyMode) { v -> set { it.copy(noisyMode = v) } } }
        item { SwitchRow(Icons.Outlined.CalendarMonth, L("Jump to date"), null, s.jumpToDate) { v -> set { it.copy(jumpToDate = v) } } }
        item { SwitchRow(Icons.Outlined.Image, L("Auto-download media"), null, s.autoLoadMedia) { v -> set { it.copy(autoLoadMedia = v) } } }
    }
}

/** Reference: Beeper 4.69.0 arm64 native libraries, measured from the APK (MB). */
val beeperLibs = listOf("libgojni.so" to 131.66, "libavcodec.so" to 7.46, "libbarhopper_v3.so" to 4.72, "libaom.so" to 4.48, "libtextclassifier3_jni_tclib.so" to 3.51,
    "libcoder.so" to 1.95, "libx265.so" to 1.87, "libheif.so" to 1.81, "libavformat.so" to 1.71, "libc++_shared.so" to 1.20, "libde265.so" to 1.17, "libsentry.so" to 0.81,
    "libopuscodec.so" to 0.70, "librlottie.so" to 0.68, "libdav1d.so" to 0.68, "libswscale.so" to 0.66, "libffmpegkit.so" to 0.57, "libavutil.so" to 0.56, "libjlottie.so" to 0.42,
    "libavfilter.so" to 0.30, "+ 11 small libs" to 0.34)

private fun isLink(f: java.io.File) = java.nio.file.Files.isSymbolicLink(f.toPath())

/** Files with exactly the same content: copy -> the oldest one, which is kept. Only files of equal length are read. */
private fun sameFiles(l: List<java.io.File>): Map<java.io.File, java.io.File> {
    val out = LinkedHashMap<java.io.File, java.io.File>()
    fun sum(f: java.io.File) = java.security.MessageDigest.getInstance("SHA-256").let { d -> f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }; d.digest().joinToString("") { "%02x".format(it) } }
    l.filter { it.length() > 0 }.groupBy { it.length() }.values.filter { it.size > 1 }.forEach { g ->
        g.groupBy { f -> runCatching { sum(f) }.getOrDefault(f.path) }.values.filter { it.size > 1 }.forEach { same ->
            val keep = same.minByOrNull { it.lastModified() }!!
            same.forEach { if (it != keep) out[it] = keep }
        }
    }
    return out
}

/** Kept outside the screen: looking at a picture and coming back loses neither the place nor what was ticked. */
private object StorageUi {
    var browse by mutableStateOf<String?>(null)
    var sel by mutableStateOf(setOf<String>())
    var sort by mutableStateOf("new")
    var cats by mutableStateOf<List<Cat>>(emptyList())
}

private data class Cat(val name: String, val color: Color, val bytes: Long, val files: List<java.io.File>)

@Composable
fun StorageScreen() {
    val accounts by Store.accounts.collectAsState()
    val st by Prefs.s.collectAsState()
    val ctx = LocalContext.current
    var tick by remember { mutableLongStateOf(0L) }
    var cats by StorageUi::cats
    var caches by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var other by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    // which kinds of media and which caches are ticked
    var tick1 by remember { mutableStateOf(setOf<String>()) }
    var tick2 by remember { mutableStateOf<Set<String>?>(null) }
    var askMedia by remember { mutableStateOf(false) }
    var askMessages by remember { mutableStateOf(false) }
    var browse by StorageUi::browse
    var big by remember { mutableStateOf<List<java.io.File>>(emptyList()) }
    // copies of a picture that is kept once
    var twins by remember { mutableStateOf<Map<java.io.File, java.io.File>?>(null) }
    LaunchedEffect(tick) {
        withContext(Dispatchers.IO) {
            val everything = Engine.mediaDir().listFiles()?.filter { f -> !isLink(f).also { l -> if (l && !f.exists()) f.delete() } }.orEmpty()
            val tiktok = everything.filter { it.name.startsWith("tt_") }
            val media = everything - tiktok.toSet()
            fun pick(f: (String) -> Boolean) = media.filter { f(it.name) }
            val photos = pick { it.endsWith(".jpg") || it.endsWith(".webp") || it.endsWith(".png") || it.endsWith(".bin") }.filterNot { it.name.contains(".thumb") }
            val videos = pick { it.endsWith(".mp4") || it.contains(".thumb") }
            big = (videos + tiktok).filter { it.length() > 8L shl 20 }.sortedByDescending { it.length() }
            val voice = pick { it.endsWith(".ogg") || it.endsWith(".m4a") }
            val files = media - photos.toSet() - videos.toSet() - voice.toSet()
            cats = listOf(
                Cat(L("Photos"), Color(0xFF4B6BFF), photos.sumOf { it.length() }, photos),
                Cat(L("Videos"), Color(0xFFE1306C), videos.sumOf { it.length() }, videos),
                Cat(L("TikTok videos"), Color(0xFF25F4EE), tiktok.sumOf { it.length() }, tiktok),
                Cat(L("Voice messages"), Color(0xFF16C47F), voice.sumOf { it.length() }, voice),
                Cat(L("Files"), Color(0xFFFF7A1A), files.sumOf { it.length() }, files)
            )
            caches = Engine.cacheParts().map { (n, l) -> n to l.sumOf { Engine.dirSize(it) } }
            other = mapOf(
                "apk" to runCatching { java.io.File(ctx.applicationInfo.sourceDir).length() }.getOrDefault(0),
                "core" to Engine.dirSize(java.io.File(ctx.filesDir, "core")),
                "web" to Engine.webviewTotal(),
                "db" to Store.storeBytes(),
                "lib" to runCatching { java.io.File(ctx.applicationInfo.nativeLibraryDir).listFiles()?.sumOf { it.length() } ?: 0L }.getOrDefault(0)
            )
            twins = sameFiles(everything.filter { f -> listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".mp4").any { f.name.endsWith(it) } && !f.name.contains(".thumb") && !Engine.isPreview("bm:" + f.name) })
        }
    }
    if (browse == "big") { MediaBrowser(L("Big videos"), big, { browse = null; tick++ }); return }
    if (browse == "twins") {
        val t = twins.orEmpty()
        MediaBrowser(L("Duplicates"), t.keys.toList(), { browse = null; tick++ }) { f ->
            // the copy gives its space back but still shows in its chat: it points to the one that is kept
            val keep = t[f]
            if (f.delete() && keep != null) runCatching { android.system.Os.symlink(keep.absolutePath, f.absolutePath) }
        }
        return
    }
    browse?.let { nm -> cats.firstOrNull { it.name == nm }?.let { c -> MediaBrowser(c.name, c.files, { browse = null; tick++ }) ; return } }
    val mediaTotal = cats.sumOf { it.bytes }
    val cacheTotal = caches.sumOf { it.second }
    val own = (other["core"] ?: 0L) + (other["web"] ?: 0L) + (other["db"] ?: 0L)
    val total = mediaTotal + cacheTotal + own
    val cacheColor = Color(0xFF8A8A8E); val ownColor = Color(0xFF9B4DFF)
    @Composable fun tickRow(on: Boolean, color: Color, name: String, sub: String, enabled: Boolean, flip: () -> Unit, end: @Composable () -> Unit = {}) =
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = flip).padding(start = 6.dp, end = 10.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(on, { flip() }, enabled = enabled, colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = Color.White, checkmarkColor = Color.Black))
            Box(Modifier.size(10.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(name, fontSize = 16.sp); Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            end()
        }
    @Composable fun card(title: String, about: String, content: @Composable () -> Unit) =
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp).clip(RoundedCornerShape(24.dp)).background(Color.Black).border(1.dp, Color(0xFF2E2E30), RoundedCornerShape(24.dp)).padding(vertical = 14.dp)) {
            Text(title, Modifier.padding(horizontal = 20.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(about, Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 8.dp), fontSize = 13.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    @Composable fun act(text: String, on: Boolean, click: () -> Unit) =
        Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp).clip(RoundedCornerShape(16.dp)).background(if (on) Color.White else Color(0xFF1C1C1E)).clickable(enabled = on, onClick = click).padding(14.dp), contentAlignment = Alignment.Center) {
            Text(text, color = if (on) Color.Black else Color.Gray, fontWeight = FontWeight.SemiBold)
        }
    SubPage(L("Storage"), actions = { IconButton({ tick++ }) { Icon(Icons.Outlined.Refresh, null) } }) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(bytes(total), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Text(L("used by Booper"), Modifier.padding(start = 10.dp, bottom = 5.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // one bar: media by kind, the cache, and what is really needed
                Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(14.dp).clip(CircleShape).background(Color(0xFF1C1C1E)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    (cats.map { it.bytes to it.color } + listOf(cacheTotal to cacheColor, own to ownColor)).filter { it.first > total / 200 && it.first > 0 }.forEach { (b, c) -> Box(Modifier.weight(b.toFloat()).fillMaxHeight().background(c)) }
                }
                Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    listOf(L("Media") to mediaTotal, L("Cache") to cacheTotal, L("Messages & sessions") to own).forEach { (n, b) -> Text("$n ${bytes(b)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        item {
            card(L("Media"), L("Photos, videos and voice messages of your chats. Tick whole kinds, or open one to choose single files.")) {
                cats.forEach { c ->
                    tickRow(c.name in tick1, c.color, c.name, "${c.files.size} · ${bytes(c.bytes)}", c.files.isNotEmpty(), { tick1 = if (c.name in tick1) tick1 - c.name else tick1 + c.name }) {
                        if (c.files.isNotEmpty()) TextButton({ StorageUi.sel = emptySet(); StorageUi.sort = "new"; browse = c.name }) { Text(L("Choose")) }
                    }
                }
                val b = cats.filter { it.name in tick1 }.sumOf { it.bytes }
                act(if (working) L("Working…") else if (tick1.isEmpty()) L("Delete selected") else L("Delete selected") + " · " + bytes(b), tick1.isNotEmpty() && !working) { askMedia = true }
            }
        }
        item {
            card(L("Cache"), L("Only what can be loaded again. Your chats, media and sign-ins stay.")) {
                // everything is ticked until something is taken out
                val on = tick2 ?: caches.map { it.first }.toSet()
                caches.forEach { (n, b) -> tickRow(n in on, cacheColor, L(n), bytes(b), true, { tick2 = if (n in on) on - n else on + n }) }
                val b = caches.filter { it.first in on }.sumOf { it.second }
                act(if (working) L("Working…") else L("Clear cache") + " · " + bytes(b), on.isNotEmpty() && b > 0 && !working) {
                    working = true
                    scope.launch { try { Engine.clearCache(on) } finally { working = false; tick++ } }
                }
            }
        }
        item {
            card(L("Messages & sessions"), L("The chats on this phone and your sign-ins.")) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(bytes(own), Modifier.weight(1f), fontSize = 16.sp)
                    TextButton({ askMessages = true }) { Text(L("Delete saved messages"), color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        item { Header(L("Clean up")) }
        item { MenuRow(Icons.Outlined.Videocam, L("Big videos"), sub = if (big.isEmpty()) L("None") else "${big.size} · ${bytes(big.sumOf { it.length() })}") { if (big.isNotEmpty()) { StorageUi.sel = emptySet(); StorageUi.sort = "big"; browse = "big" } } }
        item { MenuRow(Icons.Outlined.PhotoLibrary, L("Duplicates"), sub = twins.let { t -> if (t == null) L("Looking…") else if (t.isEmpty()) L("None") else "${t.size} · ${bytes(t.keys.sumOf { it.length() })} · " + L("one of each stays") }) { twins?.takeIf { it.isNotEmpty() }?.let { t -> StorageUi.sel = t.keys.map { it.name }.toSet(); StorageUi.sort = "big"; browse = "twins" } } }
        item { Header(L("Keep media")) }
        item {
            Row(Modifier.padding(horizontal = 26.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3 to L("3 days"), 7 to L("1 week"), 30 to L("1 month"), 0 to L("Forever")).forEach { (d, n) -> Pill(n, st.keepMediaDays == d) { set { it.copy(keepMediaDays = d) } } }
            }
        }
        item { Hint(L("Older media is removed from this device automatically; it stays on the network and can be downloaded again.")) }
        item { Header(L("TikTok videos kept on this device")) }
        item {
            var lim by remember { mutableStateOf(ttLimit()) }
            Row(Modifier.padding(horizontal = 26.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(256 to "256 MB", 1024 to "1 GB", 3072 to "3 GB", 0 to L("No limit")).forEach { (n, t) -> Pill(t, lim == n) { lim = n; setTtLimit(n); tick++ } }
            }
        }
        item { Hint(L("A video that was watched once opens at once from here. When the space is full the oldest ones go first.")) }
        item { Header(L("Automatic media download")) }
        item { SwitchRow(Icons.Outlined.Photo, L("Photos"), null, st.autoPhotos) { v -> set { it.copy(autoPhotos = v) } } }
        item { SwitchRow(Icons.Outlined.Movie, L("Videos"), null, st.autoVideos) { v -> set { it.copy(autoVideos = v) } } }
        item { SwitchRow(Icons.Outlined.Mic, L("Voice messages"), null, st.autoAudio) { v -> set { it.copy(autoAudio = v) } } }
        item { SwitchRow(Icons.Outlined.Groups, L("Photos and videos in groups"), L("Off: on Wi-Fi photos you look at still load in full; on mobile data a preview, tap to load it"), st.autoGroups) { v -> set { it.copy(autoGroups = v) } } }
        item { SwitchRow(Icons.Outlined.Wifi, L("Only on Wi-Fi"), L("Don't auto-download on mobile data"), st.wifiOnly) { v -> set { it.copy(wifiOnly = v) } } }
        item { SwitchRow(Icons.Outlined.Wifi, L("Not while roaming"), null, app.booper.data.Extra.flag("noRoaming")) { app.booper.data.Extra.set("noRoaming", it); app.booper.engine.Native.applyAutoDownload() } }
        item { SwitchRow(Icons.Outlined.Wifi, L("Not below 20% battery"), null, app.booper.data.Extra.flag("noLowBattery")) { app.booper.data.Extra.set("noLowBattery", it); app.booper.engine.Native.applyAutoDownload() } }
        item { SwitchRow(Icons.Outlined.Wifi, L("Sort saved files into folders"), L("Downloads/Booper/PDF, Documents, Archives and so on"), app.booper.data.Extra.flag("fileFolders")) { app.booper.data.Extra.set("fileFolders", it) } }
        item { Header(L("Media visibility")) }
        item { SwitchRow(Icons.Outlined.Image, L("Save to gallery"), L("Only what people send you on WhatsApp; groups stay out unless you turn it on in the group"), st.saveToGallery) { v -> set { it.copy(saveToGallery = v) } } }
        item { Header(L("Per account")) }
        items(accounts, key = { it.id }) { a ->
            MenuRow(Icons.Outlined.Cloud, a.name, sub = a.network.title, trailing = {
                if (a.network.kind == Kind.WEB) TextButton({ Engine.clearWebCache(a.id); tick++ }) { Text(L("Clear cache")) }
            }) {}
        }
    }
    if (askMedia) {
        val l = cats.filter { it.name in tick1 }
        AlertDialog(onDismissRequest = { askMedia = false }, containerColor = Color.Black, title = { Text(L("Delete selected") + "?") },
            text = { Text(l.joinToString("\n") { "${it.name}: ${it.files.size} · ${bytes(it.bytes)}" } + "\n\n" + L("They are deleted from this phone. The people you chat with keep theirs.")) },
            confirmButton = { TextButton({
                askMedia = false; working = true
                scope.launch { try { withContext(Dispatchers.IO) { l.forEach { c -> c.files.forEach { it.delete() } } } } finally { tick1 = emptySet(); working = false; Engine.mediaVersion.value++; tick++ } }
            }) { Text(L("Delete")) } },
            dismissButton = { TextButton({ askMedia = false }) { Text(L("Cancel")) } })
    }
    if (askMessages) AlertDialog(onDismissRequest = { askMessages = false }, containerColor = Color.Black, title = { Text(L("Delete saved messages") + "?") },
        text = { Text(L("All messages kept on this phone are deleted. Older ones may not come back.")) },
        confirmButton = { TextButton({ askMessages = false; Store.clearCache(); tick++ }) { Text(L("Delete")) } },
        dismissButton = { TextButton({ askMessages = false }) { Text(L("Cancel")) } })
}

val iconSpecs = listOf("Default" to (0xFF000000 to 0xFFFFFFFF), "Amoled" to (0xFF000000 to 0xFFFFFFFF), "Light" to (0xFFFFFFFF to 0xFF2E5BFF), "Mono" to (0xFFFFFFFF to 0xFF000000),
    "Red" to (0xFFFF2D55 to 0xFFFFFFFF), "Purple" to (0xFF9B4DFF to 0xFFFFFFFF), "Green" to (0xFF16C47F to 0xFF000000), "Sunset" to (0xFFFF7A1A to 0xFFFFFFFF))

@Composable
fun AppIconScreen() {
    val s by Prefs.s.collectAsState()
    val ctx = LocalContext.current
    SubPage(L("App icon")) {
        item { Text(L("Pick an icon"), Modifier.padding(start = 28.dp, bottom = 12.dp), fontSize = 22.sp) }
        item {
            SwitchRow(Icons.Outlined.VisibilityOff, L("Show as \"Notes\""), L("Another name and icon on the home screen"), app.booper.data.Extra.flag("asNotes")) { on ->
                val pm = ctx.packageManager
                (iconSpecs.map { it.first } + "Notes").forEach { n ->
                    pm.setComponentEnabledSetting(ComponentName(ctx, "app.booper.Icon$n"),
                        if (n == (if (on) "Notes" else s.icon.ifBlank { "Default" })) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                }
                app.booper.data.Extra.set("asNotes", on)
            }
        }
        iconSpecs.chunked(4).forEach { row ->
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { (name, c) ->
                        Box(Modifier.size(80.dp).clip(RoundedCornerShape(24.dp)).border(if (s.icon == name) 3.dp else 0.dp, Color.White, RoundedCornerShape(24.dp))
                            .padding(5.dp).clip(RoundedCornerShape(20.dp)).background(c.first.color()).clickable {
                                val pm = ctx.packageManager
                                iconSpecs.forEach { (n, _) ->
                                    pm.setComponentEnabledSetting(ComponentName(ctx, "app.booper.Icon$n"),
                                        if (n == name) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                                }
                                pm.setComponentEnabledSetting(ComponentName(ctx, "app.booper.IconNotes"), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                                app.booper.data.Extra.set("asNotes", false)
                                set { it.copy(icon = name) }
                                Toast.makeText(ctx, L("Icon changed (the launcher updates in a few seconds)"), Toast.LENGTH_SHORT).show()
                            }, contentAlignment = Alignment.Center) {
                            val outline = name == "Default"
                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.booper.R.drawable.fg_default), null, Modifier.size(80.dp),
                                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(c.second.color())); return@Box
                            Box(Modifier.size(36.dp, 32.dp).clip(RoundedCornerShape(16.dp)).let { if (outline) it.border(3.dp, c.second.color(), RoundedCornerShape(16.dp)) else it.background(c.second.color()) },
                                contentAlignment = Alignment.Center) {
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { repeat(2) { Box(Modifier.size(6.dp).clip(CircleShape).background(if (outline) c.second.color() else c.first.color())) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AboutScreen() {
    val ctx = LocalContext.current
    SubPage(L("About")) {
        item { SparkleLogo() }
        item {
            Column(Modifier.padding(26.dp)) {
                Text("Booper", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text(L("Version") + " ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Native.version(), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                Spacer(Modifier.height(16.dp))
                Text(L("A free and open source (GPL-3.0) unified messenger that runs entirely on your phone: no server, no Google Play Services. WhatsApp, Telegram, Instagram, Signal and Discord connect natively through an in-app Go core; networks without any open protocol run in a hidden session behind the same native UI. Not affiliated with Beeper."))
                Spacer(Modifier.height(16.dp))
                TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/xUmutKx/Booper"))) }) { Text("github.com/xUmutKx/Booper") }
            }
        }
        item {
            val u = app.booper.engine.Updater
            MenuRow(Icons.Outlined.Download, L("Check for updates"), sub = if (u.checking) L("Working…") else u.found?.let { L("New version of Booper") + " " + it.tag }) {
                val h = android.os.Handler(android.os.Looper.getMainLooper())
                u.check(true) { t -> if (t.isNotBlank()) h.post { Toast.makeText(ctx, L(t), Toast.LENGTH_SHORT).show() } }
            }
        }
        item { SwitchRow(Icons.Outlined.Sync, L("Tell me about new versions"), L("Asks GitHub every few hours"), app.booper.engine.Updater.enabled) { v -> app.booper.engine.Updater.enabled = v } }
    }
}

/** About-screen logo: twinkling sparkles behind it; grab and fling it around, it springs back. */
@Composable
private fun SparkleLogo() {
    val scope = rememberCoroutineScope()
    val off = remember { androidx.compose.animation.core.Animatable(androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.geometry.Offset.VectorConverter) }
    var held by remember { mutableStateOf(false) }
    val scale by androidx.compose.animation.core.animateFloatAsState(if (held) 1.15f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f), label = "logo")
    val turn = turning(4200); val round = turning(24000)
    val stars = remember { val r = java.util.Random(7); List(34) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat(), 0.5f + r.nextFloat()) } }
    Box(Modifier.fillMaxWidth().height(250.dp), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val phase = turn.value; val spin = round.value * 360f
            val c = center + off.value * 0.35f
            // soft glow
            drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), c, size.minDimension * 0.42f), size.minDimension * 0.42f, c)
            stars.forEach { st ->
                val tw = ((kotlin.math.sin((phase + st[2]) * 2 * Math.PI) + 1) / 2).toFloat()
                val ang = Math.toRadians((st[0] * 360 + spin * (if (st[2] > 0.5f) 1 else -1)).toDouble())
                val rad = size.minDimension * (0.2f + st[1] * 0.32f)
                val p = androidx.compose.ui.geometry.Offset(c.x + (kotlin.math.cos(ang) * rad).toFloat(), c.y + (kotlin.math.sin(ang) * rad).toFloat())
                val sz = (2.5f + 5f * st[3]) * tw * density
                val a = 0.25f + 0.75f * tw
                // four-point sparkle
                drawLine(Color.White.copy(alpha = a), p.copy(x = p.x - sz), p.copy(x = p.x + sz), 1.2f * density)
                drawLine(Color.White.copy(alpha = a), p.copy(y = p.y - sz), p.copy(y = p.y + sz), 1.2f * density)
                drawCircle(Color.White.copy(alpha = a), sz * 0.28f, p)
            }
        }
        Box(Modifier
            .graphicsLayer { translationX = off.value.x; translationY = off.value.y; scaleX = scale; scaleY = scale; rotationZ = off.value.x / 18f }
            .size(132.dp).clip(RoundedCornerShape(34.dp)).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(34.dp))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { held = true },
                    onDragEnd = { held = false; scope.launch { off.animateTo(androidx.compose.ui.geometry.Offset.Zero, androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 260f)) } },
                    onDragCancel = { held = false; scope.launch { off.animateTo(androidx.compose.ui.geometry.Offset.Zero, androidx.compose.animation.core.spring(dampingRatio = 0.35f)) } }
                ) { ch, d -> ch.consume(); scope.launch { off.snapTo(off.value + d) } }
            }, contentAlignment = Alignment.Center) {
            Icon(androidx.compose.ui.res.painterResource(app.booper.R.drawable.fg_default), null, Modifier.size(128.dp), tint = Color.White)
        }
    }
}

/** Searchable index: (setting, section, destination). */
private fun settingsIndex(): List<Triple<String, String, Screen>> {
    val ap = L("Appearance"); val cu = L("Customize"); val no = L("Notifications"); val pr = L("Privacy & lock"); val lb = L("Labs"); val st = L("Storage")
    return listOf(
        Triple(L("Accounts"), L("Settings"), Screen.Accounts), Triple(L("Add account"), L("Accounts"), Screen.Accounts),
        Triple(L("Theme"), ap, Screen.Appearance), Triple(L("AMOLED black"), ap, Screen.Appearance), Triple("Material You", ap, Screen.Appearance),
        Triple(L("Accent color"), ap, Screen.Appearance), Triple(L("Outgoing bubble"), ap, Screen.Appearance), Triple(L("Incoming bubble"), ap, Screen.Appearance),
        Triple(L("Chat background"), ap, Screen.Appearance), Triple(L("Bubble corners"), ap, Screen.Appearance), Triple(L("Message text size"), ap, Screen.Appearance),
        Triple(L("Font"), ap, Screen.Appearance), Triple(L("One-hand mode"), ap, Screen.Customize), Triple(L("Bottom bar"), cu, Screen.Customize), Triple(L("Double tap on a message"), ap, Screen.Customize),
        Triple(L("Reply later"), ap, Screen.Customize), Triple(L("Show their time zone"), ap, Screen.Customize), Triple(L("Weekly card"), ap, Screen.Usage), Triple(L("My notes"), ap, Screen.Notes),
        Triple(L("App text scale"), ap, Screen.Appearance), Triple(L("Bubble tails"), ap, Screen.Appearance),
        Triple(L("Swipe right"), cu, Screen.Customize), Triple(L("Swipe left"), cu, Screen.Customize), Triple(L("Favorites row"), cu, Screen.Customize),
        Triple(L("Compact list"), cu, Screen.Customize), Triple(L("Dividers"), cu, Screen.Customize), Triple(L("Network badges on avatars"), cu, Screen.Customize),
        Triple(L("Avatar size"), cu, Screen.Customize), Triple(L("Camera button in composer"), cu, Screen.Customize), Triple(L("Link previews"), cu, Screen.Customize),
        Triple(L("Date separators"), cu, Screen.Customize), Triple(L("Swipe message to reply"), cu, Screen.Customize), Triple(L("Send button"), cu, Screen.Customize),
        Triple(L("Send long texts as .txt"), cu, Screen.Customize), Triple(L("Collapse long messages after"), cu, Screen.Customize),
        Triple(L("App icon"), cu, Screen.AppIcon), Triple(L("Language"), cu, Screen.Customize),
        Triple(L("Notifications"), no, Screen.Notifications), Triple(L("Nothing in the background"), no, Screen.Notifications), Triple(L("Quick reply popup"), no, Screen.Notifications), Triple(L("Notification keywords"), no, Screen.Notifications),
        Triple(L("Noisy mode"), no, Screen.Notifications), Triple(L("Remind me of people"), no, Screen.Notifications), Triple(L("Car mode"), L("Spaces"), Screen.Car), Triple(L("On this day"), L("Spaces"), Screen.Past), Triple(L("Background connection"), no, Screen.Notifications), Triple(L("Sync interval"), no, Screen.Notifications),
        Triple(L("App lock"), pr, Screen.Privacy), Triple(L("Chat lock"), pr, Screen.Privacy), Triple(L("Incognito mode"), pr, Screen.Privacy),
        Triple(L("Hidden vault"), pr, Screen.Privacy), Triple(L("Remove location from photos"), pr, Screen.Privacy), Triple(L("Skip silence"), cu, Screen.Customize), Triple(L("Continue where I left off"), cu, Screen.Customize), Triple(L("Favorite pulled up"), cu, Screen.Customize), Triple(L("Favorite pulled down"), cu, Screen.Customize), Triple(L("Bookmarks"), L("Spaces"), Screen.Starred("")), Triple(L("Encryption"), pr, Screen.Privacy), Triple(L("Blur all messages"), pr, Screen.Privacy), Triple(L("Block screenshots"), pr, Screen.Privacy),
        Triple(L("Data use"), L("Settings"), Screen.DataUse), Triple(L("Heat and load"), L("Settings"), Screen.HeatUse), Triple(L("Storage"), st, Screen.Storage), Triple(L("Clear media cache"), st, Screen.Storage),
        Triple(L("Advanced haptic feedback"), lb, Screen.Labs), Triple(L("Enter to send"), lb, Screen.Labs), Triple(L("Archive in composer"), lb, Screen.Labs),
        Triple(L("Send Later"), L("Spaces"), Screen.SendLater), Triple(L("About"), L("Settings"), Screen.About)
    )
}


@Composable
fun CrashLogScreen() {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(L("Loading…")) }
    LaunchedEffect(Unit) { text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.booper.engine.Backup.report(ctx) } }
    SubPage(L("Crash log")) {
        item {
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill(L("Copy"), false) {
                    (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("booper log", text))
                }
                Pill(L("Share"), false) {
                    val f = java.io.File(ctx.filesDir, "booper-log.txt").apply { writeText(text) }
                    val u = androidx.core.content.FileProvider.getUriForFile(ctx, "app.booper.files", f)
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
                }
                Pill(L("Clear"), false) { app.booper.engine.Backup.crashFile(ctx).delete(); text = "" }
            }
        }
        item { Text(text, Modifier.padding(16.dp), fontSize = 11.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, lineHeight = 14.sp) }
    }
}


/** Logs in on instagram.com in a normal WebView, then hands the sessionid cookie to the native core. */
@Composable
fun IgWebLogin(accId: String, start: String, onClose: () -> Unit) {
    var wv by remember { mutableStateOf<android.webkit.WebView?>(null) }
    var done by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Log in on instagram.com, then tap Done"), Modifier.weight(1f), fontSize = 14.sp)
            Button({
                val c = Engine.cookies(accId).getCookie("https://www.instagram.com") ?: ""
                val sid = c.split(";").map { it.trim() }.firstOrNull { it.startsWith("sessionid=") }?.removePrefix("sessionid=")
                if (sid.isNullOrBlank()) Toast.makeText(wv?.context ?: Engine.appContext(), L("Not logged in yet"), Toast.LENGTH_SHORT).show()
                else { Native.instagramSession(accId, sid); onClose() }
            }) { Text(L("Done")) }
        }
        AndroidView({ c -> android.webkit.WebView(c).also { w ->
            // its own cookies: another Instagram account's sign-in must not be taken for this one
            Engine.useProfile(w, accId)
            Engine.forgetCookies(accId, "https://www.instagram.com")
            w.layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            w.setBackgroundColor(android.graphics.Color.WHITE)
            w.settings.apply {
                javaScriptEnabled = true; domStorageEnabled = true; databaseEnabled = true
                loadWithOverviewMode = true; useWideViewPort = true; mediaPlaybackRequiresUserGesture = false
                javaScriptCanOpenWindowsAutomatically = true
                userAgentString = Engine.MOBILE_UA
            }
            // Meta blocks logins from embedded browsers that announce themselves with X-Requested-With.
            runCatching { if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(w.settings, emptySet()) }
            Engine.cookies(accId).apply { setAcceptCookie(true); setAcceptThirdPartyCookies(w, true) }
            w.isFocusable = true; w.isFocusableInTouchMode = true
            w.webChromeClient = android.webkit.WebChromeClient()
            w.webViewClient = object : android.webkit.WebViewClient() {
                override fun onPageFinished(view: android.webkit.WebView?, url: String?) {
                    // Finish by itself as soon as Instagram sets the session cookie.
                    val ck = Engine.cookies(accId).getCookie("https://www.instagram.com") ?: ""
                    val sid = ck.split(";").map { it.trim() }.firstOrNull { it.startsWith("sessionid=") }?.removePrefix("sessionid=")
                    if (!sid.isNullOrBlank() && !done) { done = true; Native.instagramSession(accId, sid); onClose() }
                }
            }
            w.loadUrl(start); w.requestFocus(); wv = w
        } }, Modifier.fillMaxSize())
    }
}


/** The files of one kind: a tap ticks, holding and sliding ticks many, the small arrows open a file. */
@Composable
private fun MediaBrowser(title: String, filesIn: List<java.io.File>, onClose: () -> Unit, remove: (java.io.File) -> Unit = { it.delete() }) {
    var gone by remember { mutableStateOf(setOf<String>()) }
    var sel by StorageUi::sel
    var sort by StorageUi::sort
    var ask by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    fun close() { sel = emptySet(); onClose() }
    androidx.activity.compose.BackHandler { if (sel.isNotEmpty()) sel = emptySet() else close() }
    // size and date are read once, not again for every tile
    val info = remember(filesIn) { filesIn.map { Triple(it, it.length(), it.lastModified()) } }
    val files = remember(info, gone, sort) { info.filter { it.first.name !in gone }.let { l -> when (sort) { "big" -> l.sortedByDescending { it.second }; "old" -> l.sortedBy { it.third }; else -> l.sortedByDescending { it.third } } } }
    // the tiles with a line for every month in between; a line's name begins with a slash, no file's does
    val month = remember { java.text.SimpleDateFormat("LLLL yyyy", java.util.Locale.getDefault()) }
    val groups = remember(files, sort) { if (sort == "big") emptyMap() else files.groupBy { "/" + month.format(java.util.Date(it.third)) } }
    val cells: List<Pair<String, Triple<java.io.File, Long, Long>?>> = remember(files, groups) {
        if (groups.isEmpty()) files.map { it.first.name to it } else groups.flatMap { (m, l) -> listOf(m to null) + l.map { it.first.name to it } }
    }
    val names = remember(files) { files.map { it.first.name }.toSet() }
    val picked = files.filter { it.first.name in sel }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (sel.isEmpty()) close() else sel = emptySet() }) { Icon(if (sel.isEmpty()) Icons.AutoMirrored.Outlined.ArrowBack else Icons.Outlined.Close, null) }
            Column(Modifier.weight(1f)) {
                Text(if (sel.isEmpty()) title else "${picked.size} ${L("selected")}", fontSize = 19.sp, fontWeight = FontWeight.Medium)
                Text(if (sel.isEmpty()) "${files.size} · ${bytes(files.sumOf { it.second })}" else bytes(picked.sumOf { it.second }), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton({ sel = if (picked.size == files.size) emptySet() else names }) { Text(if (picked.size == files.size && files.isNotEmpty()) L("Select none") else L("Select all")) }
        }
        Row(Modifier.padding(start = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("new" to L("Newest"), "old" to L("Oldest"), "big" to L("Biggest")).forEach { (k, n) -> Pill(n, sort == k) { sort = k } }
        }
        val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(3),
            Modifier.weight(1f).fillMaxWidth().dragSelect(grid, { cells.map { it.first } }, { sel }) { n -> sel = n.filterTo(HashSet()) { !it.startsWith("/") } },
            state = grid, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            items(cells.size, key = { cells[it].first }, span = { androidx.compose.foundation.lazy.grid.GridItemSpan(if (cells[it].second == null) maxLineSpan else 1) }) { i ->
                val (name, cell) = cells[i]
                if (cell == null) {
                    val mine = groups[name].orEmpty().map { it.first.name }.toSet(); val on = mine.isNotEmpty() && sel.containsAll(mine)
                    Row(Modifier.fillMaxWidth().clickable { sel = if (on) sel - mine else sel + mine }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name.drop(1), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        TickMark(on)
                    }
                    return@items
                }
                val f = cell.first; val on = name in sel
                Box(Modifier.aspectRatio(1f).background(Color(0xFF111111)).clickable { sel = if (on) sel - name else sel + name }, contentAlignment = Alignment.Center) {
                    // a ticked one steps back a little, so it is plain which ones go
                    Box(Modifier.fillMaxSize().padding(if (on) 12.dp else 0.dp).clip(RoundedCornerShape(if (on) 12.dp else 0.dp)), contentAlignment = Alignment.Center) { FileThumb(f) }
                    Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { TickMark(on) }
                    Text(bytes(cell.second), Modifier.align(Alignment.BottomStart).padding(5.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 5.dp, vertical = 1.dp), fontSize = 11.sp, color = Color.White)
                    Icon(Icons.Outlined.OpenInFull, L("Open"), Modifier.align(Alignment.BottomEnd).clickable {
                        val video = name.endsWith(".mp4")
                        if (video || listOf(".jpg", ".jpeg", ".png", ".webp", ".gif").any { name.endsWith(it) }) Nav.push(Screen.Gallery(listOf(GalleryItem("bm:$name", video)), 0)) else openFile(ctx, f, name)
                    }.padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(5.dp).size(14.dp), tint = Color.White)
                }
            }
        }
        if (picked.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(14.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).clickable(enabled = !busy) { ask = true }.padding(15.dp), contentAlignment = Alignment.Center) {
            Text(if (busy) L("Working…") else L("Delete") + " · ${picked.size} · " + bytes(picked.sumOf { it.second }), color = Color.Black, fontWeight = FontWeight.SemiBold)
        }
    }
    if (ask) AlertDialog(onDismissRequest = { ask = false }, containerColor = Color.Black, title = { Text(L("Delete selected") + "?") }, text = { Text("${picked.size} · ${bytes(picked.sumOf { it.second })}") },
        confirmButton = { TextButton({
            ask = false; busy = true
            val l = picked.map { it.first }
            scope.launch { try { withContext(Dispatchers.IO) { l.forEach { remove(it) } } } finally { gone = gone + l.map { it.name }; sel = emptySet(); busy = false; Engine.mediaVersion.value++ } }
        }) { Text(L("Delete")) } }, dismissButton = { TextButton({ ask = false }) { Text(L("Cancel")) } })
}

@Composable
private fun TickMark(on: Boolean) = Box(Modifier.size(24.dp).clip(CircleShape).background(if (on) Color.White else Color.Black.copy(alpha = 0.45f)).border(1.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
    if (on) Icon(Icons.Outlined.Check, null, Modifier.size(17.dp), tint = Color.Black)
}

/** What each network, the mail and GitHub do once Booper is out of sight. */
@Composable
private fun BackChoices() {
    val accounts by app.booper.data.Store.accounts.collectAsState()
    val pages = setOf(app.booper.data.Network.CLAUDE_WEB, app.booper.data.Network.CHATGPT_WEB, app.booper.data.Network.GEMINI_WEB)
    val nets = accounts.filter { it.enabled }.map { it.network }.distinct()
    val web = nets.filter { it.kind == app.booper.data.Kind.WEB && it !in pages }
    val rest = app.booper.engine.Rest
    SwitchRow(Icons.Outlined.PowerSettingsNew, L("Nothing in the background"), L("A minute after you leave Booper everything stops: connections, web pages, mail, Claude and the service. No notifications until you open it again."), rest.all) { v -> app.booper.data.Extra.set("rest_all", v); rest.changed() }
    if (web.isNotEmpty()) Column(Modifier.padding(horizontal = 32.dp, vertical = 8.dp)) {
        Text(L("Web pages that sleep while Booper is open"))
        Text(L("A chosen one is only opened for a look every few minutes, or when you open a chat of it. Saves memory; its messages come later."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            web.forEach { n -> val k = "sleep_" + n.id; val on = app.booper.data.Extra.flag(k); androidx.compose.material3.FilterChip(on, { app.booper.data.Extra.set(k, !on) }, { Text(n.title) }) }
        }
    }
    if (rest.all) return
    val turns = listOf("" to L("In turns"), "open" to L("Only while open"), "keep" to L("Always"))
    val two = listOf("" to L("Always"), "open" to L("Only while open"))
    val rows = buildList {
        add(Triple(rest.MAIL, L("Mail"), two))
        if (app.booper.engine.GitHub.on) add(Triple(rest.GIT, "GitHub", two))
        nets.filter { it.native || it in pages }.forEach { add(Triple(it.id, it.title, two)) }
        if (web.isNotEmpty()) add(Triple("all", L("Web networks"), turns))
        web.forEach { add(Triple(it.id, it.title, turns)) }
    }
    Column(Modifier.padding(horizontal = 32.dp, vertical = 8.dp)) {
        Text(L("In the background"))
        Text(L("Only while open: stops a few minutes after you leave, and no notifications from it until you come back."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        rows.forEach { (id, title, choices) ->
            val key = "bg_$id"; val on = app.booper.data.Extra.text(key)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, Modifier.width(96.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                choices.forEach { (v, name) -> androidx.compose.material3.FilterChip(on == v, { app.booper.data.Extra.put(key, v); rest.changed() }, { Text(name) }) }
            }
        }
    }
}
