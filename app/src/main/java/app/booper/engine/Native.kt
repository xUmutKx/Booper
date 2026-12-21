package app.booper.engine

import android.content.Context
import app.booper.data.Chat
import app.booper.data.Media
import app.booper.data.Message
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.go.mobile.Listener
import app.booper.go.mobile.Mobile
import app.booper.ui.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Login progress events coming from the Go core (pairing code, QR, 2FA prompts…). */
data class LoginEvent(val type: String, val text: String = "")

/** Bridge to the in-process Go core (gomobile AAR). No WebView, no server. */
object Native : Listener {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val login = MutableStateFlow<Map<String, LoginEvent>>(emptyMap())
    @Volatile private var ready = false

    fun init(c: Context) {
        if (ready) return
        appCtx = c.applicationContext
        runCatching {
            java.util.TimeZone.getDefault().let { Mobile.setTimezone(it.id, (it.getOffset(System.currentTimeMillis()) / 1000).toLong()) }
            Mobile.init(File(c.filesDir, "core").absolutePath, Engine.mediaDir().absolutePath, this)
            ready = true
            runCatching { Mobile.instagramLocale(java.util.Locale.getDefault().toString()) }
            pushIgWebCookie()
            applyAutoDownload(); watchNetwork(); applyChatAuto()
            runCatching { Mail.start(c) }
        }.onFailure { android.util.Log.e("Booper", "core init", it) }
    }

    fun applyAutoDownload() = runCatching {
        val ok = !Prefs.v.wifiOnly || runCatching {
            val cm = Engine.appContext().getSystemService(android.net.ConnectivityManager::class.java)
            !cm.isActiveNetworkMetered
        }.getOrDefault(true)
        Prefs.v.let { Mobile.setAutoDownload(ok && it.autoPhotos, ok && it.autoVideos, ok && it.autoAudio) }
    }
    /** Pushes every chat's own media auto-download choice to the core. */
    fun applyChatAuto() = runCatching {
        Store.meta.value.forEach { (k, m) -> if (m.autoDl != 0) Mobile.setChatAutoDownload(k.substringBefore('|'), k.substringAfter('|'), m.autoDl.toLong()) }
    }
    fun setChatAuto(key: String, mode: Int) {
        Store.editMeta(key) { it.copy(autoDl = mode) }
        runCatching { Mobile.setChatAutoDownload(key.substringBefore('|'), key.substringAfter('|'), mode.toLong()) }
    }
    private var netWatch = false
    /** Re-evaluates the Wi-Fi-only rule whenever the active network changes. */
    fun watchNetwork() {
        if (netWatch) return; netWatch = true
        runCatching {
            Engine.appContext().getSystemService(android.net.ConnectivityManager::class.java).registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(n: android.net.Network, c: android.net.NetworkCapabilities) { applyAutoDownload() }
                override fun onLost(n: android.net.Network) { applyAutoDownload() }
            })
        }
    }

    /** WhatsApp-style "save incoming media to gallery". */
    private fun toGallery(key: String) {
        if (key.endsWith(".webp")) { // stickers go to Booper's own sticker collection, never the gallery
            runCatching { File(Engine.mediaDir(), key).takeIf { it.exists() }?.copyTo(File(Engine.stickerDir(), key), overwrite = true) }
            return
        }
        if (key.substringBefore('.') in voFiles) return
        if (!Prefs.v.saveToGallery || key.startsWith("camera_") || key.startsWith("voice_") || key.endsWith(".ogg") || key.contains(".thumb")) return
        val f = File(Engine.mediaDir(), key).takeIf { it.exists() } ?: return
        val video = key.endsWith(".mp4")
        runCatching {
            val cr = appCtx.contentResolver
            val cv = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "Booper_" + key.substringAfterLast('_'))
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else if (key.endsWith(".webp")) "image/webp" else "image/jpeg")
                if (android.os.Build.VERSION.SDK_INT >= 29) put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, (if (video) "Movies" else "Pictures") + "/Booper")
            }
            val uri = cr.insert(if (video) android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI else android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return
            cr.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o) } }
        }
    }
    private lateinit var appCtx: Context

    fun version(): String = runCatching { Mobile.version() }.getOrDefault("core not loaded")

    fun connectAll() = io.launch {
        Store.accounts.value.filter { it.enabled && it.network.native }.forEach { a -> runCatching { Mobile.connect(a.id, a.network.id) } }
    }
    fun connect(accId: String) = io.launch { Store.account(accId)?.let { runCatching { Mobile.connect(it.id, it.network.id) } } }

    private fun net(key: String) = Store.account(key.substringBefore('|'))?.network?.id ?: ""
    private fun chatId(key: String) = key.substringAfter('|')
    private fun setLogin(acc: String, e: LoginEvent) { login.value = login.value + (acc to e) }

    // ---- logins (each returns via login StateFlow / callback)
    fun whatsappPhone(acc: String, phone: String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.loginWhatsAppPhone(acc, phone) }
            .onSuccess { setLogin(acc, LoginEvent("code", it)) }
            .onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    fun whatsappQr(acc: String) = io.launch { runCatching { Mobile.loginWhatsAppQR(acc) }.onFailure { setLogin(acc, LoginEvent("error", it.message ?: "")) } }

    fun telegramStart(acc: String, apiId: Long, hash: String, phone: String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.configureTelegram(acc, apiId, hash); Mobile.telegramSendCode(acc, phone) }
            .onSuccess { setLogin(acc, LoginEvent("need_code")) }
            .onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    fun telegramCode(acc: String, code: String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.telegramSignIn(acc, code) }
            .onSuccess { setLogin(acc, LoginEvent(if (it == "password") "need_password" else "done")) }
            .onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    fun telegramPassword(acc: String, pw: String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.telegramPassword(acc, pw) }
            .onSuccess { setLogin(acc, LoginEvent("done")) }
            .onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    fun instagram(acc: String, user: String, pw: String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.instagramUserAgent(Prefs.v.igUserAgent) }
        runCatching { Mobile.instagramLogin(acc, user, pw) }.onSuccess { igResult(acc, it) }.onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    fun instagramSession(acc: String, sid: String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.instagramSession(acc, sid) }.onSuccess { igResult(acc, it) }.onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    fun instagramCode(acc: String, code: String, challenge: Boolean) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { if (challenge) Mobile.instagramChallenge(acc, code) else Mobile.instagramTwoFactor(acc, code) }
            .onSuccess { igResult(acc, it) }.onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    private fun igResult(acc: String, r: String) = setLogin(acc, when (r) {
        "ok" -> LoginEvent("done"); "2fa" -> LoginEvent("need_code", L("SMS code")); "2fa_totp" -> LoginEvent("need_code", L("Authenticator code"))
        else -> LoginEvent("need_challenge")
    })

    // ---- chat operations
    fun open(key: String) = io.launch {
        if (!Prefs.v.incognito) runCatching { Mobile.chatOpen(key.substringBefore('|'), net(key), chatId(key), true) }
        runCatching { Mobile.loadHistory(key.substringBefore('|'), net(key), chatId(key), 50L) }
        if (!Prefs.v.incognito) markRead(key)
    }
    val typingNow = androidx.compose.runtime.mutableStateMapOf<String, Long>()
    /** Message id -> (delivered at, read at), as seen by this device. */
    val receiptTimes = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long>>()
    /** Group member name -> profile photo URL. */
    val senderAvatars = androidx.compose.runtime.mutableStateMapOf<String, String>()
    private var lastTyping = 0L
    fun typing(key: String, on: Boolean) {
        val t = System.currentTimeMillis()
        if (on && t - lastTyping < 4000) return
        lastTyping = if (on) t else 0
        io.launch { runCatching { Mobile.typing(key.substringBefore('|'), net(key), chatId(key), on) } }
    }
    @android.annotation.SuppressLint("MissingPermission")
    fun shareLocation(key: String, live: Boolean) {
        val lm = appCtx.getSystemService(android.location.LocationManager::class.java)
        fun last() = runCatching { lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER) ?: lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER) }.getOrNull()
        io.launch {
            val acc = key.substringBefore('|'); val n = net(key); val cid = chatId(key)
            if (n != "whatsapp") { val l = last() ?: return@launch; Engine.send(key, "📍 https://maps.google.com/?q=${l.latitude},${l.longitude}"); return@launch }
            if (!live) { val l = last() ?: return@launch; runCatching { Mobile.sendLocation(acc, n, cid, l.latitude, l.longitude, false, 0L) }; return@launch }
            var seq = 1L
            val end = System.currentTimeMillis() + 15 * 60_000
            while (System.currentTimeMillis() < end) {
                val l = last()
                if (l != null) { runCatching { Mobile.sendLocation(acc, n, cid, l.latitude, l.longitude, true, seq) }; seq++ }
                kotlinx.coroutines.delay(30_000)
            }
        }
    }
    fun markRead(key: String) = io.launch { runCatching { Mobile.markRead(key.substringBefore('|'), net(key), chatId(key)) } }
    /** Older messages: the oldest one we already have is the anchor, so this also works right after an app restart. */
    fun loadMore(key: String) = io.launch {
        val o = Store.messages.value[key].orEmpty().firstOrNull { !it.id.startsWith("pending_") && !it.id.startsWith("local_") && it.ts > 0 }
        runCatching {
            if (o != null) Mobile.historyFrom(key.substringBefore('|'), net(key), chatId(key), o.id, o.out, o.ts, 50L)
            else Mobile.loadHistory(key.substringBefore('|'), net(key), chatId(key), 100L)
        }
    }
    fun react(key: String, msg: String, emoji: String) = io.launch {
        runCatching { Mobile.react(key.substringBefore('|'), net(key), chatId(key), msg, emoji) }
        Store.editMessage(key, msg) { it.copy(reactions = emoji) }
    }
    fun downloadMedia(key: String, src: String) = io.launch {
        val net = net(key)
        runCatching { Mobile.downloadMedia(key.substringBefore('|'), net, src.removePrefix("bm:").replace(".thumb.jpg", ".mp4")) }
    }
    fun createGroup(acc: String, name: String, members: String, done: (String?) -> Unit) = io.launch {
        val a = Store.account(acc) ?: return@launch
        val r = runCatching { Mobile.createGroup(acc, a.network.id, name, members) }
        kotlinx.coroutines.withContext(Dispatchers.Main) { done(r.exceptionOrNull()?.message) }
    }
    /** Instagram web login cookies -> core (feed/stories fall back to the web API with them). */
    fun pushIgWebCookie() = runCatching {
        val ck = android.webkit.CookieManager.getInstance().getCookie("https://www.instagram.com").orEmpty()
        if (ck.contains("sessionid=")) Store.accounts.value.filter { it.network == app.booper.data.Network.INSTAGRAM }.forEach { Mobile.instagramWebCookie(it.id, ck) }
    }
    fun igFeed(acc: String, maxId: String): String { pushIgWebCookie(); return Mobile.igFeed(acc, maxId) }
    /** Phone number behind a chat ("+90…"), "" when unknown. Call off the main thread. */
    fun phoneFor(key: String): String = runCatching { Mobile.phoneFor(key.substringBefore('|'), net(key), chatId(key)) }.getOrDefault("")
    /** Folds chats WhatsApp showed under a hidden LID into the person's phone-number chat. */
    fun foldLidChats(acc: String) = io.launch {
        val lids = Store.chats.value[acc].orEmpty().map { it.id }.filter { it.endsWith("@lid") }
        if (lids.isEmpty()) return@launch
        runCatching { val o = JSONObject(Mobile.resolveLIDs(acc, lids.joinToString(","))); o.keys().forEach { l -> Store.foldChat("$acc|$l", "$acc|${o.getString(l)}") } }
    }
    fun igStories(acc: String): String = runCatching { Mobile.igStories(acc) }.getOrDefault("[]")
    fun communities(acc: String): String = runCatching { Mobile.communities(acc, Store.account(acc)?.network?.id ?: "") }.getOrDefault("[]")
    fun groupDetails(key: String): String = runCatching { Mobile.groupDetails(key.substringBefore('|'), net(key), chatId(key)) }.getOrDefault("{}")
    /** Group management; returns "ok"/invite link, or throws with the network's error. */
    fun groupAction(key: String, action: String, arg: String = ""): String = Mobile.groupAction(key.substringBefore('|'), net(key), chatId(key), action, arg)
    fun leave(key: String) = io.launch { runCatching { Mobile.leaveChat(key.substringBefore('|'), net(key), chatId(key)) } }
    fun deleteMsg(key: String, id: String, remote: Boolean) = io.launch {
        if (remote) runCatching { Mobile.deleteMessage(key.substringBefore('|'), net(key), chatId(key), id) }
        Store.removeMessage(key, id)
    }
    fun editMsg(key: String, id: String, text: String) = io.launch {
        runCatching { Mobile.editMessage(key.substringBefore('|'), net(key), chatId(key), id, text) }
        Store.editMessage(key, id) { it.copy(text = text) }
    }
    /** Shows the message right away ("sending"); the server's copy replaces it, a failure stays visible with a retry. */
    fun send(key: String, text: String, replyTo: String = "") = io.launch {
        val pid = "local_" + System.currentTimeMillis()
        val q = if (replyTo.isNotBlank()) Store.messages.value[key]?.firstOrNull { it.id == replyTo } else null
        val now = System.currentTimeMillis()
        Store.mergeMessages(key, listOf(Message(pid, true, text, java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(now)),
            quoted = if (q == null) "" else q.text.ifBlank { if (q.media.isNotEmpty()) "📷" else "" }, quoteFrom = if (q?.out == true) "me" else q?.sender ?: "", quoteId = replyTo, ts = now, failed = "sending")))
        runCatching { Mobile.sendText(key.substringBefore('|'), net(key), chatId(key), text, replyTo) }
            .onSuccess { Store.removeMessage(key, pid) }
            .onFailure { e ->
                Store.editMessage(key, pid) { it.copy(failed = e.message?.ifBlank { null } ?: L("Send failed")) }
                Store.setStatus(key.substringBefore('|'), L("Send failed") + ": " + e.message)
            }
    }
    /** Sends a failed message again. */
    fun retry(key: String, m: Message) { Store.removeMessage(key, m.id); send(key, m.text, m.quoteId) }
    fun sendMedia(key: String, mime: String, name: String, data: ByteArray, caption: String) = io.launch {
        val vo = app.booper.ui.Ui.viewOnce && (net(key) == "whatsapp" || net(key) == "telegram") && (mime.startsWith("image/") || mime.startsWith("video/"))
        app.booper.ui.Ui.viewOnce = false
        // Show the message right away with an "Uploading…" label; the real one replaces it when the server confirms.
        val pid = "pending_" + System.currentTimeMillis()
        val ext = name.substringAfterLast('.', "bin").lowercase().take(5)
        val type = when { mime.startsWith("image/") -> "image"; mime.startsWith("video/") -> "file"; mime.startsWith("audio/") -> "audio"; else -> "file" }
        runCatching { File(Engine.mediaDir(), "$pid.$ext").writeBytes(data) }
        val sz = if (data.size > 1 shl 20) "%.1f MB".format(data.size / 1048576f) else "${data.size / 1024} KB"
        Store.mergeMessages(key, listOf(app.booper.data.Message(pid, true, (if (caption.isNotBlank()) "$caption\n" else "") + L("Uploading…"),
            media = listOf(app.booper.data.Media(type, "bm:$pid.$ext", dur = "$name|$sz")), ts = System.currentTimeMillis())))
        val thumb = if (mime.startsWith("video/")) videoThumb(data) else null
        runCatching { if (vo) Mobile.sendViewOnce(key.substringBefore('|'), net(key), chatId(key), mime, name, data, caption)
            else Mobile.sendMediaThumb(key.substringBefore('|'), net(key), chatId(key), mime, name, data, caption, thumb ?: ByteArray(0)) }
            .onSuccess { Store.removeMessage(key, pid) }
            .onFailure {
                Store.editMessage(key, pid) { m -> m.copy(text = L("Send failed") + ": " + (it.message ?: "")) }
                Store.setStatus(key.substringBefore('|'), L("Send failed") + ": " + it.message)
            }
    }
    /** Voice note: WhatsApp gets Opus/Ogg with its length and waveform. */
    fun sendVoice(key: String, data: ByteArray, wave: ByteArray, secs: Long) = io.launch {
        val pid = "pending_" + System.currentTimeMillis()
        runCatching { File(Engine.mediaDir(), "$pid.ogg").writeBytes(data) }
        Store.mergeMessages(key, listOf(Message(pid, true, "", media = listOf(Media("audio", "bm:$pid.ogg", dur = "%02d:%02d".format(secs / 60, secs % 60))),
            ts = System.currentTimeMillis(), failed = "sending")))
        runCatching { Mobile.sendVoice(key.substringBefore('|'), net(key), chatId(key), data, wave, secs) }
            .onSuccess { Store.removeMessage(key, pid) }
            .onFailure { Store.editMessage(key, pid) { m -> m.copy(failed = it.message ?: L("Send failed")) }; Store.setStatus(key.substringBefore('|'), L("Send failed") + ": " + it.message) }
    }
    /** First frame of a video as a JPEG (receivers see it before the video loads). */
    private fun videoThumb(data: ByteArray): ByteArray? = runCatching {
        val f = File.createTempFile("vt", ".mp4", Engine.mediaDir()); f.writeBytes(data)
        try {
            val r = android.media.MediaMetadataRetriever(); r.setDataSource(f.absolutePath)
            val b = r.getFrameAtTime(500_000) ?: r.frameAtTime; r.release()
            val out = java.io.ByteArrayOutputStream(); b?.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out); out.toByteArray().takeIf { it.isNotEmpty() }
        } finally { f.delete() }
    }.getOrNull()

    /** Signs the Instagram core back in from the web login's cookie when Instagram dropped the app token. */
    private fun igReauth(acc: String) = io.launch {
        val sid = runCatching { android.webkit.CookieManager.getInstance().getCookie("https://www.instagram.com") }.getOrNull().orEmpty()
            .split(';').map { it.trim() }.firstOrNull { it.startsWith("sessionid=") }?.substringAfter('=').orEmpty()
        if (sid.isNotBlank()) runCatching { Mobile.instagramSession(acc, sid) }
    }

    fun sendSticker(key: String, webp: ByteArray) = io.launch {
        runCatching { Mobile.sendSticker(key.substringBefore('|'), net(key), chatId(key), webp) }
            .onFailure { Store.setStatus(key.substringBefore('|'), L("Send failed") + ": " + it.message) }
    }
    fun join(acc: String, link: String, done: (String?) -> Unit) = joinThen(acc, link) { e, _ -> done(e) }
    /** Joins; [done] gets (error, chat id or ""). */
    fun joinThen(acc: String, link: String, done: (String?, String) -> Unit) = io.launch {
        val a = Store.account(acc) ?: return@launch
        val r = runCatching { Mobile.joinLink(acc, a.network.id, link) }
        kotlinx.coroutines.withContext(Dispatchers.Main) { done(r.exceptionOrNull()?.message, r.getOrNull().orEmpty()) }
    }
    /** {name, description, members, photo, channel, joined} — throws when the link is invalid/expired. */
    fun invitePreview(acc: String, link: String): String = Mobile.invitePreview(acc, Store.account(acc)?.network?.id ?: "", link)
    fun instagramUA(ua: String) = runCatching { Mobile.instagramUserAgent(ua) }
    fun logout(acc: String) = io.launch { Store.account(acc)?.let { runCatching { Mobile.logout(acc, it.network.id) } } }
    fun interval(acc: String, sec: Int) = runCatching { Mobile.instagramInterval(acc, sec.toLong()) }

    // ---- events from Go
    override fun onEvent(json: String) {
        runCatching { handle(JSONObject(json)) }.onFailure { android.util.Log.w("Booper", "event", it) }
    }

    private fun chatOf(acc: String, o: JSONObject) = Chat(acc, o.getString("id"), Contacts.name(o.optString("title")), Contacts.preview(o.optString("preview")), o.optString("time").let { if (it.startsWith("01.01.1970") || it.startsWith("1970")) "" else it },
        o.optInt("unread"), o.optString("avatar").ifBlank { null }, o.optBoolean("muted"), o.optBoolean("group"), o.optLong("ts"))

    private fun msgOf(o: JSONObject): Message {
        val med = o.optJSONArray("media") ?: JSONArray()
        return Message(o.getString("id"), o.optBoolean("out"), o.optString("text"), o.optString("time"), Contacts.name(o.optString("sender")),
            (0 until med.length()).map { i -> med.getJSONObject(i).let { Media(it.optString("type"), it.optString("src"), null, it.optInt("w"), it.optInt("h"), it.optString("dur"), it.optString("url"), it.optString("video")) } },
            o.optString("react"), o.optString("quote"), o.optString("date"), o.optLong("ts"),
            quoteFrom = o.optString("quoteFrom").let { Contacts.name(it) }, quoteId = o.optString("quoteId"), viewOnce = o.optBoolean("vo"))
            .also { m -> if (m.viewOnce) m.media.forEach { md -> voFiles.add(md.src.removePrefix("bm:").substringBefore('.')) } }
            .let { m -> if (m.viewOnce && m.id in voOpened()) m.copy(media = emptyList(), text = "vo:opened") else m }
    }
    private fun voOpened(): Set<String> = appCtx.getSharedPreferences("booper", 0).getStringSet("vo_opened", emptySet()) ?: emptySet()
    /** Once a video is here, its first frame replaces WhatsApp's tiny blurry preview. */
    private fun videoCover(key: String) = runCatching {
        if (!key.endsWith(".mp4")) return@runCatching
        val f = File(Engine.mediaDir(), key); val t = File(Engine.mediaDir(), key.removeSuffix(".mp4") + ".thumb.jpg")
        if (!f.exists() || (t.exists() && t.length() > 12_000)) return@runCatching
        val r = android.media.MediaMetadataRetriever(); r.setDataSource(f.absolutePath)
        val b = r.getFrameAtTime(300_000) ?: r.frameAtTime; r.release()
        if (b != null) { t.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }; Engine.mediaVersion.value++ }
    }
    /** View-once files never go to the gallery. */
    val voFiles: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    /** Opens a view-once photo/video one time; the file is deleted shortly after (an open video keeps playing). */
    fun openViewOnce(key: String, m: Message, open: () -> Unit) {
        open()
        Store.editMessage(key, m.id) { it.copy(media = emptyList(), text = "vo:opened") }
        runCatching { val p = appCtx.getSharedPreferences("booper", 0); p.edit().putStringSet("vo_opened", (voOpened() + m.id).toList().takeLast(500).toSet()).apply() }
        io.launch {
            kotlinx.coroutines.delay(20_000)
            m.media.forEach { md -> val n = md.src.removePrefix("bm:").substringBefore('.')
                Engine.mediaDir().listFiles()?.filter { it.name.startsWith(n) }?.forEach { it.delete() } }
            Engine.mediaVersion.value++
        }
    }
    /** WhatsApp only sends "typing…" while this device is online in the chat. */
    fun close(key: String) = io.launch { if (!Prefs.v.incognito) runCatching { Mobile.chatOpen(key.substringBefore('|'), net(key), chatId(key), false) } }

    private fun handle(o: JSONObject) {
        if (o.optString("type").startsWith("mail_")) { Mail.handle(o); return }
        val acc = o.getString("acc")
        val account = Store.account(acc) ?: return
        when (o.getString("type")) {
            "state" -> {
                val li = o.optBoolean("loggedIn")
                val self = o.optString("self")
                Store.updateAccount(account.copy(loggedIn = li, name = if (li && self.isNotBlank() && account.name.startsWith(account.network.title)) self else account.name))
                Store.setStatus(acc, L(o.optString("text")))
                if (li) setLogin(acc, LoginEvent("done"))
                if (li && account.network.id == "whatsapp") io.launch {
                    kotlinx.coroutines.delay(4000); foldLidChats(acc)
                    for (d in longArrayOf(6000, 25000, 60000, 120000)) {
                        kotlinx.coroutines.delay(d)
                        val ids = Store.chats.value[acc].orEmpty().filter { it.avatar == null && it.id.isNotBlank() }.map { it.id }
                        if (ids.isNotEmpty()) runCatching { Mobile.fetchAvatars(acc, "whatsapp", ids.joinToString(",")) }
                    }
                }
            }
            "status" -> Store.setStatus(acc, L(o.optString("text")))
            "chats" -> {
                val a = o.getJSONArray("chats")
                val incoming = (0 until a.length()).map { chatOf(acc, a.getJSONObject(it)) }
                val old = Store.chats.value[acc].orEmpty().associateBy { it.id }
                val merged = incoming.map { c -> old[c.id]?.let { p -> c.copy(avatar = c.avatar ?: p.avatar, title = c.title.ifBlank { p.title }) } ?: c }
                val ids = merged.map { it.id }.toHashSet()
                Store.setChats(acc, merged + old.values.filter { it.id !in ids })
            }
            "chat" -> {
                val c = chatOf(acc, o.getJSONObject("chat"))
                Store.upsertChat(c, Engine.visibleChat == c.key)
            }
            "message" -> {
                val key = "$acc|${o.getString("chat")}"
                val m = msgOf(o.getJSONObject("msg"))
                Store.mergeMessages(key, listOf(m))
                if (!m.out) { AutoArchive.onIncoming(key); Notifier.native(account, key, m) }
            }
            "messages" -> {
                val a = o.getJSONArray("msgs")
                Store.mergeMessages("$acc|${o.getString("chat")}", (0 until a.length()).map { msgOf(a.getJSONObject(it)) })
            }
            "media" -> { Engine.mediaVersion.value++; io.launch { videoCover(o.optString("key")); toGallery(o.optString("key")) } }
            "senderAvatar" -> { val n = o.optString("name"); val u = o.optString("url"); if (n.isNotBlank() && u.isNotBlank()) { senderAvatars[Contacts.name(n)] = u; senderAvatars[n] = u } }
            "avatar" -> Store.setChatField("$acc|${o.getString("chat")}") { it.copy(avatar = o.getString("url")) }
            "names" -> {
                val n = o.getJSONObject("names")
                Store.chats.value[acc]?.let { l ->
                    Store.setChats(acc, l.map { c -> if (n.has(c.id) && (c.title.startsWith("+") || c.title == c.id || c.title.all { ch -> ch.isDigit() })) c.copy(title = n.getString(c.id)) else c })
                }
            }
            "typing" -> {
                val ck = "$acc|${o.getString("chat")}"
                if (o.optBoolean("on")) { typingNow[ck] = System.currentTimeMillis() + 7000
                    io.launch { kotlinx.coroutines.delay(7100); if ((typingNow[ck] ?: 0) <= System.currentTimeMillis()) typingNow.remove(ck) } }
                else typingNow.remove(ck)
            }
            "receipt" -> if (!o.optBoolean("self")) {
                val ids = o.optJSONArray("ids"); val ck = "$acc|${o.getString("chat")}"
                val rd = o.optString("level") != "delivered"
                if (ids != null) for (i in 0 until ids.length()) {
                    val id = ids.getString(i); val now = System.currentTimeMillis()
                    receiptTimes[id] = (receiptTimes[id] ?: (0L to 0L)).let { (d, r) -> if (rd) (if (d == 0L) now else d) to now else now to r }
                    Store.editMessage(ck, id) { if (rd) it.copy(seen = true, delivered = true) else it.copy(delivered = true) }
                }
            }
            "reaction" -> Store.editMessage("$acc|${o.getString("chat")}", o.getString("id")) { it.copy(reactions = o.optString("emoji")) }
            "qr" -> if (login.value[acc]?.type != "code") setLogin(acc, LoginEvent("qr", o.optString("code")))
            "paired" -> setLogin(acc, LoginEvent("done"))
            "login_error" -> setLogin(acc, LoginEvent("error", o.optString("error")))
            "error" -> android.util.Log.w("Booper", "$acc ${o.optString("where")}: ${o.optString("error")}")
            "lidmap" -> { val lid = o.optString("lid"); val pn = o.optString("pn"); if (lid.isNotBlank() && pn.isNotBlank()) Store.foldChat("$acc|$lid", "$acc|$pn") }
            "ig_expired" -> igReauth(acc)
        }
    }
}
