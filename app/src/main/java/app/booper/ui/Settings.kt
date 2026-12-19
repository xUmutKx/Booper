package app.booper.ui

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as SysSettings
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Photo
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
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.KeyboardReturn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
private fun Header(t: String) = Text(t, Modifier.padding(start = 30.dp, top = 22.dp, bottom = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)

private fun set(f: (Settings) -> Settings) = Prefs.update(f)

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val s by Prefs.s.collectAsState()
    var lang by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) ctx.contentResolver.openOutputStream(u)?.use { it.write(Prefs.v.toJson().toString(2).toByteArray()) }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) runCatching { Prefs.import(ctx.contentResolver.openInputStream(u)!!.bufferedReader().readText()) }
            .onSuccess { Toast.makeText(ctx, L("Settings imported"), Toast.LENGTH_SHORT).show() }
    }
    var q by remember { mutableStateOf("") }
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
        item { MenuRow(Icons.Outlined.Person, L("Accounts"), sub = "${Store.accounts.value.size} · " + L("unlimited per network")) { Nav.push(Screen.Accounts) } }
        item { MenuRow(Icons.Outlined.Palette, L("Appearance"), sub = L("Theme, AMOLED, accent color, bubbles")) { Nav.push(Screen.Appearance) } }
        item { MenuRow(Icons.Outlined.Tune, L("Customize"), sub = L("Swipe actions, inbox layout, composer")) { Nav.push(Screen.Customize) } }
        item { MenuRow(Icons.Outlined.Apps, L("App icon")) { Nav.push(Screen.AppIcon) } }
        item { MenuRow(Icons.Outlined.Language, L("Language"), sub = listOf(L("System"), "English", "Türkçe")[s.lang]) { lang = true } }
        item { MenuRow(Icons.Outlined.Notifications, L("Notifications"), sub = L("Keywords, noisy mode, quick reply, DND")) { Nav.push(Screen.Notifications) } }
        item { MenuRow(Icons.Outlined.Lock, L("Privacy & lock"), sub = L("App lock, chat lock, incognito")) { Nav.push(Screen.Privacy) } }
        item { MenuRow(Icons.Outlined.Storage, L("Storage"), sub = L("Per-network data, cache cleanup")) { Nav.push(Screen.Storage) } }
        item { MenuRow(Icons.Outlined.Science, L("Labs")) { Nav.push(Screen.Labs) } }
        item { MenuRow(Icons.Outlined.Upload, L("Export settings")) { export.launch("booper-settings.json") } }
        item { MenuRow(Icons.Outlined.Download, L("Import settings")) { importer.launch(arrayOf("application/json", "*/*")) } }
        item { MenuRow(Icons.Outlined.Info, L("About"), sub = "Booper ${BuildConfig.VERSION_NAME} · GPL-3.0") { Nav.push(Screen.About) } }
    }
    if (lang) AlertDialog(onDismissRequest = { lang = false }, confirmButton = { TextButton({ lang = false }) { Text(L("Close")) } }, title = { Text(L("Language")) }, text = {
        Column { listOf(L("System"), "English", "Türkçe").forEachIndexed { i, n ->
            Text(n, Modifier.fillMaxWidth().clickable { set { it.copy(lang = i) }; lang = false; Nav.activity?.recreate() }.padding(vertical = 14.dp), fontSize = 18.sp,
                fontWeight = if (s.lang == i) FontWeight.Bold else FontWeight.Normal)
        } }
    })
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
    SubPage(L("Accounts"), actions = { IconButton({ add = true }) { Icon(Icons.Outlined.PersonAdd, null) } }) {
        items(accounts, key = { it.id }) { a ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NetTile(a.network, 40.dp, a.id); Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("${kindLabel(a.network.kind)} · " + (status[a.id] ?: if (a.loggedIn) L("Connected") else L("Login required")), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    BSwitch(a.enabled) { v ->
                        Store.updateAccount(a.copy(enabled = v))
                        if (a.network.kind == Kind.WEB) { if (v) Engine.ensure(a.copy(enabled = true)) else Engine.stop(a.id) } else if (v) Native.connect(a.id)
                    }
                }
                Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ Nav.push(Screen.Login(a.id)) }) { Text(if (a.loggedIn) L("Connection") else L("Log in")) }
                    TextButton({ if (a.network.native) Native.connect(a.id) else Engine.reload(a.id) }) { Text(L("Reconnect")) }
                    TextButton({ Engine.logout(a.id); Store.updateAccount(a.copy(loggedIn = false)) }) { Text(L("Log out")) }
                    TextButton({ iconFor = a.id; pickIcon.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(L("Icon")) }
                    if (Engine.avatarOverride("acc|${a.id}") != null) TextButton({ Engine.setAvatarOverride("acc|${a.id}", null) }) { Text(L("Reset icon")) }
                    TextButton({ confirm = a.id }) { Text(L("Remove"), color = Color(0xFFFF5A5A)) }
                }
            }
        }
        item { MenuRow(Icons.Outlined.PersonAdd, L("Add account")) { add = true } }
        item {
            MenuRow(Icons.Outlined.BatteryAlert, L("Disable battery optimisation"), sub = L("Recommended to stay connected in the background")) {
                runCatching { ctx.startActivity(Intent(SysSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) }
            }
        }
    }
    if (add) AlertDialog(onDismissRequest = { add = false }, confirmButton = { TextButton({ add = false }) { Text(L("Close")) } }, title = { Text(L("Choose network")) }, text = {
        LazyColumn {
            listOf(Kind.NATIVE, Kind.WEB, Kind.AI).forEach { k ->
                item { Text(kindLabel(k), color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)) }
                items(Network.entries.filter { it.kind == k }) { n ->
                    val blocked = n.kind == Kind.WEB && !Engine.multiProfile && accounts.any { it.network == n }
                    Row(Modifier.fillMaxWidth().clickable(enabled = !blocked) {
                        add = false; val a = Store.addAccount(n)
                        if (n.kind == Kind.WEB) Engine.ensure(a)
                        SyncService.start(ctx); Nav.push(Screen.Login(a.id, fresh = true))
                    }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        NetTile(n, 32.dp); Spacer(Modifier.width(14.dp))
                        Text(n.title, fontSize = 17.sp, color = if (blocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    }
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
    DisposableEffect(accId) { onDispose { if (fresh && Store.account(accId)?.loggedIn != true) { Engine.logout(accId); Store.removeAccount(accId) } } }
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
private fun Hint(t: String) = Text(t, Modifier.padding(horizontal = 28.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, lineHeight = 21.sp)

@Composable
private fun NativeLogin(accId: String) {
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
    val ctx = LocalContext.current
    LaunchedEffect(ev.type) { if (ev.type == "done") { Toast.makeText(ctx, L("Connected") + " ✓", Toast.LENGTH_SHORT).show(); Nav.home() } }
    SubPage(acc.network.title) {
        item {
            Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                NetTile(acc.network, 56.dp); Spacer(Modifier.width(16.dp))
                Column { Text(acc.name, fontSize = 22.sp); Text(status[accId] ?: if (acc.loggedIn) L("Connected") else L("Login required"), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (ev.type == "error") item { Text("⚠️ " + ev.text, Modifier.padding(horizontal = 28.dp), color = Color(0xFFFF6B6B)) }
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
                    item { Button({ Native.whatsappPhone(accId, phone) }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(L("Get pairing code")) } }
                }
            }
            Network.TELEGRAM -> {
                when (ev.type) {
                    "need_code" -> {
                        item { Hint(L("Telegram sent a login code to your Telegram app (or SMS).")) }
                        item { Field(code, L("Code"), KeyboardType.Number) { code = it } }
                        item { Button({ Native.telegramCode(accId, code) }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(L("Sign in")) } }
                    }
                    "need_password" -> {
                        item { Hint(L("Two-step verification is on. Enter your Telegram cloud password.")) }
                        item { TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://telegram.org/faq#q-i-forgot-my-password-what-do-i-do"))) }, Modifier.padding(horizontal = 16.dp)) { Text(L("Forgot password?")) } }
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
                        item { Field(user, L("Username, e-mail or phone")) { user = it } }
                        item { Field(pw, L("Password"), KeyboardType.Password, true) { pw = it } }
                        item { Button({ Native.instagram(accId, user.trim(), pw) }, Modifier.padding(horizontal = 24.dp, vertical = 10.dp).fillMaxWidth()) { Text(L("Log in")) } }
                        item {
                            Row(Modifier.padding(horizontal = 16.dp)) {
                                TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/accounts/password/reset/"))) }) { Text(L("Forgot password?")) }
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
            else -> {}
        }
    }
}

@Composable
private fun AiSetup(accId: String) {
    val acc = Store.account(accId)!!
    var key by remember { mutableStateOf(acc.key) }
    var model by remember { mutableStateOf(acc.model.ifBlank { acc.network.defaultModel }) }
    val ctx = LocalContext.current
    val keyUrl = when (acc.network) { Network.CHATGPT -> "https://platform.openai.com/api-keys"; Network.CLAUDE -> "https://console.anthropic.com/settings/keys"; else -> "https://aistudio.google.com/apikey" }
    SubPage(acc.network.title) {
        item { Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) { NetTile(acc.network, 56.dp); Spacer(Modifier.width(16.dp)); Text(acc.name, fontSize = 22.sp) } }
        item { Hint(L("Messages go from your phone straight to the provider with your own key. The key is stored only on this device.")) }
        item { TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(keyUrl))) }, Modifier.padding(horizontal = 16.dp)) { Text(L("Get an API key")) } }
        item { Field(key, "API key", secret = true) { key = it } }
        item { Field(model, L("Model")) { model = it } }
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
fun WebScreen(accId: String) {
    val acc = Store.account(accId) ?: run { Nav.pop(); return }
    val status by Store.status.collectAsState()
    val accounts by Store.accounts.collectAsState()
    val ctx = LocalContext.current
    val loggedIn = accounts.firstOrNull { it.id == accId }?.loggedIn == true
    DisposableEffect(accId) { onDispose { Engine.detach(accId) } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            NetTile(acc.network, 28.dp); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(acc.name, fontSize = 18.sp)
                Text(status[accId] ?: "", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton({ Engine.reload(accId) }) { Icon(Icons.Outlined.Refresh, null) }
        }
        if (loggedIn) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF16C47F)).clickable { Nav.home() }.padding(14.dp)) {
            Text(L("Connected — tap to go to your inbox"), color = Color.Black, fontWeight = FontWeight.SemiBold)
        }
        AndroidView({ c -> FrameLayout(c).also { Engine.attach(accId, it, ctx) } }, Modifier.fillMaxSize())
    }
}

@Composable
fun AppearanceScreen() {
    val s by Prefs.s.collectAsState()
    var pick by remember { mutableStateOf("") }
    SubPage(L("Appearance")) {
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
        item { SwitchRow(Icons.Outlined.ChatBubbleOutline, L("Bubble tails"), null, s.bubbleTails) { v -> set { it.copy(bubbleTails = v) } } }
        item { PreviewBubbles(s) }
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
    SubPage(L("Customize")) {
        item { Header(L("Swipe actions")) }
        item { MenuRow(Icons.Outlined.Swipe, L("Swipe right"), sub = actionLabel(s.swipeRight)) { swipe = "r" } }
        item { MenuRow(Icons.Outlined.Swipe, L("Swipe left"), sub = actionLabel(s.swipeLeft)) { swipe = "l" } }
        item { Header(L("Inbox")) }
        item { SwitchRow(Icons.Outlined.FavoriteBorder, L("Favorites row"), L("Pinned chats as big avatars on top"), s.showFavorites) { v -> set { it.copy(showFavorites = v) } } }
        item { SwitchRow(Icons.Outlined.ViewAgenda, L("Compact list"), null, s.compact) { v -> set { it.copy(compact = v) } } }
        item { SwitchRow(Icons.Outlined.HorizontalRule, L("Dividers"), null, s.dividers) { v -> set { it.copy(dividers = v) } } }
        item { SwitchRow(Icons.Outlined.Badge, L("Network badges on avatars"), null, s.netBadges) { v -> set { it.copy(netBadges = v) } } }
        item { SwitchRow(Icons.Outlined.Person, L("Sender dots in previews"), null, s.senderDots) { v -> set { it.copy(senderDots = v) } } }
        item {
            Column(Modifier.padding(horizontal = 32.dp)) {
                Text(L("Avatar size") + ": ${s.avatarSize} dp")
                BSlider(s.avatarSize.toFloat(), { v -> set { it.copy(avatarSize = v.toInt()) } }, 40f..76f)
            }
        }
        item { Header(L("Chat")) }
        item { SwitchRow(Icons.Outlined.CameraAlt, L("Camera button in composer"), null, s.cameraButton) { v -> set { it.copy(cameraButton = v) } } }
        item { SwitchRow(Icons.Outlined.Link, L("Link previews"), null, s.linkPreviews) { v -> set { it.copy(linkPreviews = v) } } }
        item { SwitchRow(Icons.Outlined.Event, L("Date separators"), null, s.timeSeparators) { v -> set { it.copy(timeSeparators = v) } } }
        item { SwitchRow(Icons.Outlined.Reply, L("Swipe message to reply"), null, s.swipeReply) { v -> set { it.copy(swipeReply = v) } } }
        item { SwitchRow(Icons.Outlined.TextFields, L("Send long texts as .txt"), L("When a message exceeds the network's limit"), s.longAsFile) { v -> set { it.copy(longAsFile = v) } } }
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
        title = { Text(if (swipe == "r") L("Swipe right") else L("Swipe left")) }, text = {
            Column { swipeActions.forEach { a -> Row(Modifier.fillMaxWidth().clickable { set { if (swipe == "r") it.copy(swipeRight = a) else it.copy(swipeLeft = a) }; swipe = "" }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(actionIcon(a), null, tint = actionColor(a)); Spacer(Modifier.width(14.dp)); Text(actionLabel(a), fontSize = 17.sp)
            } } }
        })
}

@Composable
private fun Dot(c: Long) = Box(Modifier.size(28.dp).clip(CircleShape).background(if (c == 0L) Color.Transparent else c.color()).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))

@Composable
private fun PreviewBubbles(s: Settings) {
    Column(Modifier.fillMaxWidth().padding(20.dp).clip(RoundedCornerShape(20.dp)).background(if (s.chatWallpaper != 0L) s.chatWallpaper.color() else MaterialTheme.colorScheme.background)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)).padding(14.dp)) {
        Text(L("Hey! This is an incoming message"), color = s.bubbleInText.color(), fontSize = s.msgFontSize.sp, modifier = Modifier.clip(RoundedCornerShape(s.bubbleRadius.dp)).background(s.bubbleIn.color()).padding(horizontal = 16.dp, vertical = 10.dp))
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Text(L("And this one is outgoing ✨"), color = s.bubbleOutText.color(), fontSize = s.msgFontSize.sp, modifier = Modifier.clip(RoundedCornerShape(s.bubbleRadius.dp)).background(s.bubbleOut.color()).padding(horizontal = 16.dp, vertical = 10.dp))
        }
    }
}

@Composable
fun NotificationsScreen() {
    val s by Prefs.s.collectAsState()
    val ctx = LocalContext.current
    var kw by remember { mutableStateOf(false) }
    SubPage(L("Notifications")) {
        item { SwitchRow(Icons.Outlined.Notifications, L("Notifications"), null, s.notifications) { v -> set { it.copy(notifications = v) } } }
        item { SwitchRow(Icons.Outlined.ChatBubbleOutline, L("Message preview"), null, s.notifPreview) { v -> set { it.copy(notifPreview = v) } } }
        item { SwitchRow(Icons.Outlined.Reply, L("Quick reply popup"), L("Tapping a notification opens a floating reply window"), s.quickReply) { v -> set { it.copy(quickReply = v) } } }
        item { SwitchRow(Icons.Outlined.Sync, L("Background connection"), L("Keeps networks connected without Google services"), s.backgroundSync) { v ->
            set { it.copy(backgroundSync = v) }; if (v) SyncService.start(ctx) else SyncService.stop(ctx) } }
        item {
            Column(Modifier.padding(horizontal = 32.dp)) {
                Text(L("Sync interval") + ": ${s.syncIntervalSec} s")
                BSlider(s.syncIntervalSec.toFloat(), { v -> set { it.copy(syncIntervalSec = v.toInt()) } }, 2f..30f)
            }
        }
        item { MenuRow(Icons.Outlined.Key, L("Notification keywords"), sub = s.keywords.ifBlank { L("None") }) { kw = true } }
        item { SwitchRow(Icons.Outlined.RecordVoiceOver, L("Noisy mode"), L("Read notifications out loud"), s.noisyMode) { v -> set { it.copy(noisyMode = v) } } }
        if (s.showBypassDnd) item { SwitchRow(Icons.Outlined.DoNotDisturbOn, L("Bypass Do Not Disturb"), null, s.bypassDnd) { v -> set { it.copy(bypassDnd = v) } } }
        item { MenuRow(Icons.Outlined.Notifications, L("System notification settings")) {
            ctx.startActivity(Intent(SysSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName)) } }
    }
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
    SubPage(L("Privacy & lock")) {
        item { SwitchRow(Icons.Outlined.Fingerprint, L("App lock"), L("Biometrics / screen lock when opening"), s.appLock) { v -> Nav.auth(L("App lock")) { set { it.copy(appLock = v) } } } }
        if (s.appLock) item {
            Column(Modifier.padding(horizontal = 32.dp)) {
                Text(L("Lock after") + ": ${s.appLockTimeoutSec} s")
                BSlider(s.appLockTimeoutSec.toFloat(), { v -> set { it.copy(appLockTimeoutSec = v.toInt()) } }, 0f..600f)
            }
        }
        item { SwitchRow(Icons.Outlined.Lock, L("Chat lock"), L("Open locked chats with biometrics"), s.chatLock) { v -> set { it.copy(chatLock = v) } } }
        item { SwitchRow(Icons.Outlined.VisibilityOff, L("Incognito mode"), L("No read receipts until you mark a chat read"), s.incognito) { v -> set { it.copy(incognito = v) } } }
        item { SwitchRow(Icons.Outlined.Contrast, L("Blur all messages"), null, s.obscureAll) { v -> set { it.copy(obscureAll = v) } } }
        item { SwitchRow(Icons.Outlined.Screenshot, L("Block screenshots"), null, s.secureScreen) { v -> set { it.copy(secureScreen = v) } } }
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

@Composable
fun StorageScreen() {
    val accounts by Store.accounts.collectAsState()
    val ctx = LocalContext.current
    var tick by remember { mutableLongStateOf(0L) }
    var sizes by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    LaunchedEffect(tick) {
        sizes = withContext(Dispatchers.IO) {
            val m = HashMap<String, Long>()
            m["webview"] = Engine.webviewTotal()
            m["media"] = Engine.dirSize(Engine.mediaDir())
            m["store"] = Store.storeBytes()
            m["core"] = Engine.dirSize(java.io.File(ctx.filesDir, "core"))
            m["apk"] = runCatching { java.io.File(ctx.applicationInfo.sourceDir).length() }.getOrDefault(0)
            m["lib"] = runCatching { java.io.File(ctx.applicationInfo.nativeLibraryDir).listFiles()?.sumOf { it.length() } ?: 0L }.getOrDefault(0)
            accounts.forEach { a ->
                m["acc:" + a.id] = when (a.network.kind) {
                    Kind.WEB -> Engine.profileSize(a.id)
                    Kind.NATIVE -> java.io.File(ctx.filesDir, "core").listFiles()?.filter { it.name.contains(a.id) }?.sumOf { it.length() } ?: 0
                    Kind.AI -> 0
                } + (Engine.mediaDir().listFiles()?.filter { it.name.contains(a.id) }?.sumOf { it.length() } ?: 0)
            }
            m
        }
    }
    val total = listOf("apk", "webview", "media", "store", "core").sumOf { sizes[it] ?: 0 }
    SubPage(L("Storage"), actions = { IconButton({ tick++ }) { Icon(Icons.Outlined.Refresh, null) } }) {
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(20.dp)) {
                Text(bytes(total), fontSize = 36.sp, fontWeight = FontWeight.Bold)
                Text(L("Total (app + data)"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                val parts = listOf(L("App (APK)") to (sizes["apk"] ?: 0), L("Native sessions") to (sizes["core"] ?: 0), L("Web sessions") to (sizes["webview"] ?: 0),
                    L("Media cache") to (sizes["media"] ?: 0), L("Message database") to (sizes["store"] ?: 0))
                val cols = listOf(Color(0xFF4B6BFF), Color(0xFFE1306C), Color(0xFF16C47F), Color(0xFFFF7A1A), Color(0xFF9B4DFF))
                Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp))) {
                    parts.forEachIndexed { i, p -> if (p.second > 0 && total > 0) Box(Modifier.weight(p.second.toFloat() / total).fillMaxSize().background(cols[i])) }
                }
                Spacer(Modifier.height(10.dp))
                parts.forEachIndexed { i, p ->
                    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(cols[i])); Spacer(Modifier.width(8.dp))
                        Text(p.first, Modifier.weight(1f)); Text(bytes(p.second))
                    }
                }
            }
        }
        item { Header(L("Per account")) }
        items(accounts, key = { it.id }) { a ->
            MenuRow(Icons.Outlined.Cloud, a.name, sub = "${a.network.title} · ${bytes(sizes["acc:" + a.id] ?: 0)}", trailing = {
                if (a.network.kind == Kind.WEB) TextButton({ Engine.clearWebCache(a.id); tick++ }) { Text(L("Clear cache")) }
            }) {}
        }
        item { Header(L("Cleanup")) }
        item { MenuRow(Icons.Outlined.Photo, L("Clear media cache"), sub = bytes(sizes["media"] ?: 0)) { Engine.clearMedia(); tick++ } }
        item { MenuRow(Icons.Outlined.Delete, L("Clear message cache"), sub = L("Messages are re-synced from the networks")) { Store.clearCache(); tick++ } }
        item { Header(L("Why is Beeper 250 MB?")) }
        item { Hint(L("Booper native core") + ": " + bytes(sizes["lib"] ?: 0) + " (WhatsApp + Telegram + Instagram)") }
        items(beeperLibs) { (n, mb) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 3.dp)) {
                Text(n, Modifier.weight(1f), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                Text("%.2f MB".format(mb), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            }
        }
        item { Hint(L("libgojni.so bundles ~20 Go bridges (WhatsApp, Telegram, Signal, Meta, Google Messages, Discord, Slack, X, LinkedIn, WeChat, Viber, KakaoTalk…). The rest is ffmpeg/HEIF codecs, ML Kit barcode, emoji font and Sentry.")) }
    }
}

val iconSpecs = listOf("Default" to (0xFF000000 to 0xFFFFFFFF), "Amoled" to (0xFF000000 to 0xFFFFFFFF), "Light" to (0xFFFFFFFF to 0xFF2E5BFF), "Mono" to (0xFFFFFFFF to 0xFF000000),
    "Red" to (0xFFFF2D55 to 0xFFFFFFFF), "Purple" to (0xFF9B4DFF to 0xFFFFFFFF), "Green" to (0xFF16C47F to 0xFF000000), "Sunset" to (0xFFFF7A1A to 0xFFFFFFFF))

@Composable
fun AppIconScreen() {
    val s by Prefs.s.collectAsState()
    val ctx = LocalContext.current
    SubPage(L("App icon")) {
        item { Text(L("Pick an icon"), Modifier.padding(start = 28.dp, bottom = 12.dp), fontSize = 22.sp) }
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
        item {
            Column(Modifier.padding(26.dp)) {
                Text("Booper", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text(L("Version") + " ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Native.version(), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                Spacer(Modifier.height(16.dp))
                Text(L("A free and open source (GPL-3.0) unified messenger that runs entirely on your phone: no server, no Google Play Services. WhatsApp, Telegram and Instagram connect natively through an in-app Go core; networks without any open protocol run in a hidden session behind the same native UI. Not affiliated with Beeper."))
                Spacer(Modifier.height(16.dp))
                TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/xUmutKx/Booper"))) }) { Text("github.com/xUmutKx/Booper") }
            }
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
        Triple(L("App text scale"), ap, Screen.Appearance), Triple(L("Bubble tails"), ap, Screen.Appearance),
        Triple(L("Swipe right"), cu, Screen.Customize), Triple(L("Swipe left"), cu, Screen.Customize), Triple(L("Favorites row"), cu, Screen.Customize),
        Triple(L("Compact list"), cu, Screen.Customize), Triple(L("Dividers"), cu, Screen.Customize), Triple(L("Network badges on avatars"), cu, Screen.Customize),
        Triple(L("Avatar size"), cu, Screen.Customize), Triple(L("Camera button in composer"), cu, Screen.Customize), Triple(L("Link previews"), cu, Screen.Customize),
        Triple(L("Date separators"), cu, Screen.Customize), Triple(L("Swipe message to reply"), cu, Screen.Customize), Triple(L("Send button"), cu, Screen.Customize),
        Triple(L("Send long texts as .txt"), cu, Screen.Customize), Triple(L("Collapse long messages after"), cu, Screen.Customize),
        Triple(L("App icon"), L("Settings"), Screen.AppIcon), Triple(L("Language"), L("Settings"), Screen.Settings),
        Triple(L("Notifications"), no, Screen.Notifications), Triple(L("Quick reply popup"), no, Screen.Notifications), Triple(L("Notification keywords"), no, Screen.Notifications),
        Triple(L("Noisy mode"), no, Screen.Notifications), Triple(L("Background connection"), no, Screen.Notifications), Triple(L("Sync interval"), no, Screen.Notifications),
        Triple(L("App lock"), pr, Screen.Privacy), Triple(L("Chat lock"), pr, Screen.Privacy), Triple(L("Incognito mode"), pr, Screen.Privacy),
        Triple(L("Blur all messages"), pr, Screen.Privacy), Triple(L("Block screenshots"), pr, Screen.Privacy),
        Triple(L("Storage"), st, Screen.Storage), Triple(L("Clear media cache"), st, Screen.Storage),
        Triple(L("Advanced haptic feedback"), lb, Screen.Labs), Triple(L("Enter to send"), lb, Screen.Labs), Triple(L("Archive in composer"), lb, Screen.Labs),
        Triple(L("Send Later"), L("Spaces"), Screen.SendLater), Triple(L("About"), L("Settings"), Screen.About)
    )
}
