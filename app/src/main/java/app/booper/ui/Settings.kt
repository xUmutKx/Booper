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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Brightness4
import androidx.compose.material.icons.outlined.Chat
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
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.KeyboardReturn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.RoundedCorner
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.BuildConfig
import app.booper.data.Network
import app.booper.data.Prefs
import app.booper.data.Settings
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.service.SyncService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SubPage(title: String, actions: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(title, fontSize = 24.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
            actions()
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp), content = content)
    }
}

@Composable
private fun Header(t: String) = Text(t, Modifier.padding(start = 30.dp, top = 22.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)

private fun set(f: (Settings) -> Settings) = Prefs.update(f)

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) ctx.contentResolver.openOutputStream(u)?.use { it.write(Prefs.v.toJson().toString(2).toByteArray()) }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) runCatching { Prefs.import(ctx.contentResolver.openInputStream(u)!!.bufferedReader().readText()) }
            .onSuccess { Toast.makeText(ctx, "Ayarlar içe aktarıldı", Toast.LENGTH_SHORT).show() }
    }
    SubPage("Ayarlar") {
        item { MenuRow(Icons.Outlined.Person, "Hesaplar", sub = "${Store.accounts.value.size} hesap · ağ başına sınırsız") { Nav.push(Screen.Accounts) } }
        item { MenuRow(Icons.Outlined.Palette, "Görünüm", sub = "Tema, AMOLED, vurgu rengi, baloncuklar") { Nav.push(Screen.Appearance) } }
        item { MenuRow(Icons.Outlined.Apps, "Uygulama simgesi") { Nav.push(Screen.AppIcon) } }
        item { MenuRow(Icons.Outlined.Notifications, "Bildirimler", sub = "Anahtar kelimeler, sesli mod, DND") { Nav.push(Screen.Notifications) } }
        item { MenuRow(Icons.Outlined.Lock, "Gizlilik & kilit", sub = "Uygulama kilidi, sohbet kilidi, gizli mod") { Nav.push(Screen.Privacy) } }
        item { MenuRow(Icons.Outlined.Storage, "Depolama", sub = "Ağ başına veri, önbellek temizleme") { Nav.push(Screen.Storage) } }
        item { MenuRow(Icons.Outlined.Science, "Labs") { Nav.push(Screen.Labs) } }
        item { MenuRow(Icons.Outlined.Upload, "Ayarları dışa aktar") { export.launch("booper-settings.json") } }
        item { MenuRow(Icons.Outlined.Download, "Ayarları içe aktar") { importer.launch(arrayOf("application/json", "*/*")) } }
        item { MenuRow(Icons.Outlined.Info, "Hakkında", sub = "Booper ${BuildConfig.VERSION_NAME} · GPL-3.0 · FOSS") { Nav.push(Screen.About) } }
    }
}

@Composable
fun AccountsScreen() {
    val accounts by Store.accounts.collectAsState()
    val status by Store.status.collectAsState()
    var add by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    SubPage("Hesaplar", actions = { IconButton({ add = true }) { Icon(Icons.Outlined.PersonAdd, null) } }) {
        if (!Engine.multiProfile) item {
            Text("Bu cihazın WebView sürümü çoklu profil desteklemiyor: her ağdan 1 hesap. Android System WebView'i güncelle (110+).",
                Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }
        items(accounts, key = { it.id }) { a ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NetBadge(a.network, size = 36.dp); Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(status[a.id] ?: if (a.loggedIn) "Bağlı" else "Giriş gerekli", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.material3.Switch(a.enabled, { v -> Store.updateAccount(a.copy(enabled = v)); if (v) Engine.ensure(a.copy(enabled = true)) else Engine.stop(a.id) })
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ Nav.push(Screen.Web(a.id)) }) { Text(if (a.loggedIn) "Web" else "Giriş yap") }
                    TextButton({ Engine.reload(a.id) }) { Text("Yenile") }
                    TextButton({ Engine.logout(a.id); Store.updateAccount(a.copy(loggedIn = false)) }) { Text("Çıkış") }
                    TextButton({ confirm = a.id }) { Text("Sil", color = Color(0xFFFF5A5A)) }
                }
            }
        }
        item { MenuRow(Icons.Outlined.PersonAdd, "Hesap ekle") { add = true } }
        item {
            MenuRow(Icons.Outlined.BatteryAlert, "Pil optimizasyonunu kapat", sub = "Arka planda bağlı kalmak için önerilir") {
                runCatching { ctx.startActivity(Intent(SysSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) }
            }
        }
    }
    if (add) AlertDialog(onDismissRequest = { add = false }, confirmButton = { TextButton({ add = false }) { Text("Kapat") } }, title = { Text("Ağ seç") }, text = {
        LazyColumn {
            items(Network.entries) { n ->
                val blocked = !Engine.multiProfile && accounts.any { it.network == n }
                Row(Modifier.fillMaxWidth().clickable(enabled = !blocked) {
                    add = false; val a = Store.addAccount(n); Engine.ensure(a); SyncService.start(ctx); Nav.push(Screen.Web(a.id))
                }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    NetBadge(n, size = 30.dp); Spacer(Modifier.width(14.dp))
                    Text(n.title, fontSize = 17.sp, color = if (blocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    })
    confirm?.let { id ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text("Hesap silinsin mi?") }, text = { Text("Oturum, çerezler ve yerel önbellek bu cihazdan silinir.") },
            confirmButton = { TextButton({ Engine.logout(id); Store.removeAccount(id); confirm = null }) { Text("Sil") } },
            dismissButton = { TextButton({ confirm = null }) { Text("İptal") } })
    }
}

/** Visible WebView: login (QR / password), calls, anything the native UI doesn't cover yet. */
@Composable
fun WebScreen(accId: String) {
    val acc = Store.account(accId) ?: run { Nav.pop(); return }
    val status by Store.status.collectAsState()
    val ctx = LocalContext.current
    DisposableEffect(accId) { onDispose { Engine.detach(accId) } }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            NetBadge(acc.network, size = 26.dp); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(acc.name, fontSize = 18.sp)
                Text(status[accId] ?: "", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton({ Engine.reload(accId) }) { Icon(Icons.Outlined.Refresh, null) }
        }
        AndroidView({ c -> FrameLayout(c).also { Engine.attach(accId, it, ctx) } }, Modifier.fillMaxSize())
    }
}

@Composable
fun AppearanceScreen() {
    val s by Prefs.s.collectAsState()
    var pick by remember { mutableStateOf("") }
    SubPage("Görünüm") {
        item { Header("Tema") }
        item {
            Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Sistem", "Açık", "Koyu").forEachIndexed { i, n ->
                    Text(n, Modifier.clip(RoundedCornerShape(20.dp)).background(if (s.themeMode == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { set { it.copy(themeMode = i) } }.padding(horizontal = 18.dp, vertical = 10.dp),
                        color = if (s.themeMode == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        item { SwitchRow(Icons.Outlined.DarkMode, "AMOLED siyah", "Saf #000 arka plan", s.amoled) { v -> set { it.copy(amoled = v) } } }
        if (Build.VERSION.SDK_INT >= 31) item { SwitchRow(Icons.Outlined.ColorLens, "Material You", "Duvar kağıdından dinamik renk", s.dynamicColor) { v -> set { it.copy(dynamicColor = v) } } }
        item { MenuRow(Icons.Outlined.Palette, "Vurgu rengi", trailing = { Dot(s.accent) }) { pick = "accent" } }
        item { Header("Sohbet") }
        item { MenuRow(Icons.Outlined.Chat, "Giden baloncuk", trailing = { Dot(s.bubbleOut) }) { pick = "bo" } }
        item { MenuRow(Icons.Outlined.Chat, "Gelen baloncuk", trailing = { Dot(s.bubbleIn) }) { pick = "bi" } }
        item { MenuRow(Icons.Outlined.TextFields, "Giden yazı rengi", trailing = { Dot(s.bubbleOutText) }) { pick = "bot" } }
        item { MenuRow(Icons.Outlined.TextFields, "Gelen yazı rengi", trailing = { Dot(s.bubbleInText) }) { pick = "bit" } }
        item { MenuRow(Icons.Outlined.Wallpaper, "Sohbet arka planı", trailing = { Dot(s.chatWallpaper) }) { pick = "wp" } }
        item {
            Column(Modifier.padding(horizontal = 30.dp)) {
                Text("Baloncuk köşesi: ${s.bubbleRadius} dp")
                Slider(s.bubbleRadius.toFloat(), { v -> set { it.copy(bubbleRadius = v.toInt()) } }, valueRange = 4f..28f)
                Text("Yazı boyutu: ${"%.2f".format(s.fontScale)}x")
                Slider(s.fontScale, { v -> set { it.copy(fontScale = v) } }, valueRange = 0.8f..1.3f)
            }
        }
        item { PreviewBubbles(s) }
        item { Header("Inbox") }
        item { SwitchRow(Icons.Outlined.FavoriteBorder, "Favoriler satırı", "Sabitlenen sohbetler üstte büyük", s.showFavorites) { v -> set { it.copy(showFavorites = v) } } }
        item { SwitchRow(Icons.Outlined.FormatSize, "Sıkı liste", null, s.compact) { v -> set { it.copy(compact = v) } } }
    }
    when (pick) {
        "accent" -> ColorPickDialog("Vurgu rengi", s.accent, { pick = "" }, false) { c -> set { it.copy(accent = c) } }
        "bo" -> ColorPickDialog("Giden baloncuk", s.bubbleOut, { pick = "" }, false) { c -> set { it.copy(bubbleOut = c) } }
        "bi" -> ColorPickDialog("Gelen baloncuk", s.bubbleIn, { pick = "" }, false) { c -> set { it.copy(bubbleIn = c) } }
        "bot" -> ColorPickDialog("Giden yazı", s.bubbleOutText, { pick = "" }, false) { c -> set { it.copy(bubbleOutText = c) } }
        "bit" -> ColorPickDialog("Gelen yazı", s.bubbleInText, { pick = "" }, false) { c -> set { it.copy(bubbleInText = c) } }
        "wp" -> ColorPickDialog("Arka plan", s.chatWallpaper, { pick = "" }) { c -> set { it.copy(chatWallpaper = c) } }
    }
}

@Composable
private fun Dot(c: Long) = Box(Modifier.size(28.dp).clip(CircleShape).background(if (c == 0L) Color.Transparent else c.color()).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))

@Composable
private fun PreviewBubbles(s: Settings) {
    Column(Modifier.fillMaxWidth().padding(20.dp).clip(RoundedCornerShape(20.dp)).background(if (s.chatWallpaper != 0L) s.chatWallpaper.color() else MaterialTheme.colorScheme.background)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)).padding(14.dp)) {
        Text("Selam! Bu gelen mesaj", color = s.bubbleInText.color(), modifier = Modifier.clip(RoundedCornerShape(s.bubbleRadius.dp)).background(s.bubbleIn.color()).padding(horizontal = 16.dp, vertical = 10.dp))
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Text("Bu da giden mesaj ✨", color = s.bubbleOutText.color(), modifier = Modifier.clip(RoundedCornerShape(s.bubbleRadius.dp)).background(s.bubbleOut.color()).padding(horizontal = 16.dp, vertical = 10.dp))
        }
    }
}

@Composable
fun NotificationsScreen() {
    val s by Prefs.s.collectAsState()
    val ctx = LocalContext.current
    var kw by remember { mutableStateOf(false) }
    SubPage("Bildirimler") {
        item { SwitchRow(Icons.Outlined.Notifications, "Bildirimler", null, s.notifications) { v -> set { it.copy(notifications = v) } } }
        item { SwitchRow(Icons.Outlined.Chat, "Mesaj önizlemesi", null, s.notifPreview) { v -> set { it.copy(notifPreview = v) } } }
        item { SwitchRow(Icons.Outlined.Sync, "Arka plan bağlantısı", "Google servisleri olmadan anlık mesaj için kalıcı bildirim", s.backgroundSync) { v ->
            set { it.copy(backgroundSync = v) }; if (v) SyncService.start(ctx) else SyncService.stop(ctx) } }
        item {
            Column(Modifier.padding(horizontal = 30.dp)) {
                Text("Senkron aralığı: ${s.syncIntervalSec} sn (pil ↔ hız)")
                Slider(s.syncIntervalSec.toFloat(), { v -> set { it.copy(syncIntervalSec = v.toInt()) } }, valueRange = 2f..30f)
            }
        }
        item { MenuRow(Icons.Outlined.Key, "Bildirim anahtar kelimeleri", sub = s.keywords.ifBlank { "Yok" }) { kw = true } }
        item { SwitchRow(Icons.Outlined.RecordVoiceOver, "Sesli mod", "Bildirimleri sesli oku (TTS)", s.noisyMode) { v -> set { it.copy(noisyMode = v) } } }
        if (s.showBypassDnd) item { SwitchRow(Icons.Outlined.DoNotDisturbOn, "Rahatsız Etmeyin'i aş", "Tüm mesajlar önemli kanaldan gelir", s.bypassDnd) { v -> set { it.copy(bypassDnd = v) } } }
        item { MenuRow(Icons.Outlined.Notifications, "Sistem bildirim ayarları") {
            ctx.startActivity(Intent(SysSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName)) } }
    }
    if (kw) {
        var t by remember { mutableStateOf(s.keywords) }
        AlertDialog(onDismissRequest = { kw = false }, title = { Text("Anahtar kelimeler") },
            text = { OutlinedTextField(t, { t = it }, label = { Text("virgülle ayır: acil, umut, yemek") }) },
            confirmButton = { TextButton({ set { it.copy(keywords = t) }; kw = false }) { Text("Kaydet") } })
    }
}

@Composable
fun PrivacyScreen() {
    val s by Prefs.s.collectAsState()
    SubPage("Gizlilik & kilit") {
        item { SwitchRow(Icons.Outlined.Fingerprint, "Uygulama kilidi", "Açılışta biyometri / ekran kilidi", s.appLock) { v -> Nav.auth("Uygulama kilidi") { set { it.copy(appLock = v) } } } }
        if (s.appLock) item {
            Column(Modifier.padding(horizontal = 30.dp)) {
                Text("Kilitlenme süresi: ${s.appLockTimeoutSec} sn")
                Slider(s.appLockTimeoutSec.toFloat(), { v -> set { it.copy(appLockTimeoutSec = v.toInt()) } }, valueRange = 0f..600f)
            }
        }
        item { SwitchRow(Icons.Outlined.Lock, "Sohbet kilidi", "Kilitli sohbetleri biyometriyle aç", s.chatLock) { v -> set { it.copy(chatLock = v) } } }
        item { SwitchRow(Icons.Outlined.VisibilityOff, "Gizli mod", "Okundu bilgisi için sohbet arka planda açılmaz; sadece sen açınca okunur", s.incognito) { v -> set { it.copy(incognito = v) } } }
        item { SwitchRow(Icons.Outlined.Contrast, "Tüm mesajları bulanıklaştır", null, s.obscureAll) { v -> set { it.copy(obscureAll = v) } } }
        item { SwitchRow(Icons.Outlined.Screenshot, "Ekran görüntüsünü engelle", "FLAG_SECURE", s.secureScreen) { v -> set { it.copy(secureScreen = v) } } }
    }
}

@Composable
fun LabsScreen() {
    val s by Prefs.s.collectAsState()
    SubPage("Labs") {
        item {
            Text("Deneysel özellikler. Değişebilir, kaldırılabilir.", Modifier.fillMaxWidth().padding(16.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)).padding(16.dp))
        }
        item { SwitchRow(Icons.Outlined.Vibration, "Gelişmiş titreşim", null, s.haptics) { v -> set { it.copy(haptics = v) } } }
        item { SwitchRow(Icons.Outlined.Fingerprint, "Uygulama kilidi", null, s.appLock) { v -> Nav.auth("Uygulama kilidi") { set { it.copy(appLock = v) } } } }
        item { SwitchRow(Icons.Outlined.Lock, "Sohbet kilidi", null, s.chatLock) { v -> set { it.copy(chatLock = v) } } }
        item { SwitchRow(Icons.Outlined.Archive, "Yazma alanında Arşivle", null, s.archiveInComposer) { v -> set { it.copy(archiveInComposer = v) } } }
        item { SwitchRow(Icons.Outlined.DoNotDisturbOn, "DND aşma seçeneğini göster", null, s.showBypassDnd) { v -> set { it.copy(showBypassDnd = v) } } }
        item { SwitchRow(Icons.Outlined.FavoriteBorder, "Flippy tepkiler", null, s.flippyReactions) { v -> set { it.copy(flippyReactions = v) } } }
        item { SwitchRow(Icons.Outlined.KeyboardReturn, "Enter ile gönder", null, s.enterToSend) { v -> set { it.copy(enterToSend = v) } } }
        item { SwitchRow(Icons.Outlined.RecordVoiceOver, "Sesli mod", null, s.noisyMode) { v -> set { it.copy(noisyMode = v) } } }
        item { SwitchRow(Icons.Outlined.CalendarMonth, "Tarihe atla", null, s.jumpToDate) { v -> set { it.copy(jumpToDate = v) } } }
        item { SwitchRow(Icons.Outlined.Image, "Medyayı otomatik yükle", null, s.autoLoadMedia) { v -> set { it.copy(autoLoadMedia = v) } } }
    }
}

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
            m["cache"] = Engine.dirSize(ctx.cacheDir)
            m["apk"] = runCatching { java.io.File(ctx.applicationInfo.sourceDir).length() }.getOrDefault(0)
            accounts.forEach { a -> m["acc:" + a.id] = Engine.profileSize(a.id) }
            m
        }
    }
    val total = (sizes["webview"] ?: 0) + (sizes["cache"] ?: 0) + (sizes["store"] ?: 0) + (sizes["apk"] ?: 0)
    SubPage("Depolama", actions = { IconButton({ tick++ }) { Icon(Icons.Outlined.Refresh, null) } }) {
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(20.dp)) {
                Text(bytes(total), fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text("Toplam (uygulama + veriler)", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                val parts = listOf("Uygulama (APK)" to (sizes["apk"] ?: 0), "Web oturumları" to (sizes["webview"] ?: 0), "Medya önbelleği" to (sizes["media"] ?: 0), "Mesaj veritabanı" to (sizes["store"] ?: 0))
                val cols = listOf(Color(0xFF4B6BFF), Color(0xFF16C47F), Color(0xFFFF7A1A), Color(0xFF9B4DFF))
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
        item { Header("Ağ başına") }
        items(accounts, key = { it.id }) { a ->
            MenuRow(Icons.Outlined.Cloud, a.name, sub = "${a.network.title} · ${bytes(sizes["acc:" + a.id] ?: 0)}", trailing = {
                TextButton({ Engine.clearWebCache(a.id); tick++ }) { Text("Önbelleği temizle") }
            }) {}
        }
        item { Header("Temizlik") }
        item { MenuRow(Icons.Outlined.Photo, "Medya önbelleğini temizle", sub = bytes(sizes["media"] ?: 0)) { Engine.clearMedia(); tick++ } }
        item { MenuRow(Icons.Outlined.Delete, "Mesaj önbelleğini temizle", sub = "Mesajlar ağdan tekrar okunur") { Store.clearCache(); tick++ } }
        item {
            Text("Not: Beeper 4.69 APK'sının ~218 MB'ı arm64 native kütüphaneler: libgojni.so tek başına 138 MB (WhatsApp/Telegram/Signal/Meta vb. Go köprüleri cihaza gömülü), " +
                "ffmpeg/x265/aom/heif codec'leri ~20 MB, 10 MB emoji fontu, ML Kit barkod modelleri ve Sentry. Booper native kütüphane taşımaz; ağların kendi web istemcilerini sistem WebView'i ile çalıştırır.",
                Modifier.padding(20.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

val iconSpecs = listOf("Default" to (0xFF2E5BFF to 0xFFFFFFFF), "Amoled" to (0xFF000000 to 0xFFFFFFFF), "Light" to (0xFFFFFFFF to 0xFF2E5BFF), "Mono" to (0xFFFFFFFF to 0xFF000000),
    "Red" to (0xFFFF2D55 to 0xFFFFFFFF), "Purple" to (0xFF9B4DFF to 0xFFFFFFFF), "Green" to (0xFF16C47F to 0xFF000000), "Sunset" to (0xFFFF7A1A to 0xFFFFFFFF))

@Composable
fun AppIconScreen() {
    val s by Prefs.s.collectAsState()
    val ctx = LocalContext.current
    SubPage("Uygulama simgesi") {
        item { Text("Simge seç", Modifier.padding(start = 24.dp, bottom = 12.dp), fontSize = 20.sp) }
        iconSpecs.chunked(4).forEach { row ->
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { (name, c) ->
                        Box(Modifier.size(78.dp).clip(RoundedCornerShape(22.dp)).border(if (s.icon == name) 3.dp else 0.dp, Color.White, RoundedCornerShape(22.dp))
                            .padding(5.dp).clip(RoundedCornerShape(18.dp)).background(c.first.color()).clickable {
                                val pm = ctx.packageManager
                                iconSpecs.forEach { (n, _) ->
                                    pm.setComponentEnabledSetting(ComponentName(ctx, "app.booper.Icon$n"),
                                        if (n == name) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                                }
                                set { it.copy(icon = name) }
                                Toast.makeText(ctx, "Simge değişti (başlatıcı birkaç saniye içinde günceller)", Toast.LENGTH_SHORT).show()
                            }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(34.dp, 30.dp).clip(RoundedCornerShape(16.dp)).background(c.second.color()), contentAlignment = Alignment.Center) {
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { repeat(2) { Box(Modifier.size(6.dp).clip(CircleShape).background(c.first.color())) } }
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
    SubPage("Hakkında") {
        item {
            Column(Modifier.padding(24.dp)) {
                Text("Booper", fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text("Sürüm ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Text("Tamamen cihazda çalışan, sunucusuz, Google Play Servisleri gerektirmeyen açık kaynak (GPL-3.0) birleşik mesajlaşma istemcisi. " +
                    "Her hesap, ağın resmi web istemcisini gizli bir WebView'de çalıştırır; Booper sohbetleri ve mesajları oradan okuyup yerel arayüzde gösterir. " +
                    "Hiçbir veri üçüncü bir sunucuya gitmez. Beeper ile bağlantısı yoktur.")
                Spacer(Modifier.height(16.dp))
                TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/xUmutKx/Booper"))) }) { Text("github.com/xUmutKx/Booper") }
            }
        }
    }
}
