package app.booper.engine

import app.booper.ui.shortText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.awaitClose
import android.content.Context
import app.booper.data.Chat
import app.booper.data.Media
import app.booper.data.Message
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.data.splitText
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
        // without the key the sessions cannot be read; starting anyway would look like being logged out everywhere
        val key = Safe.coreKey() ?: return
        runCatching {
            Mobile.setKey(key)
            java.util.TimeZone.getDefault().let { Mobile.setTimezone(it.id, (it.getOffset(System.currentTimeMillis()) / 1000).toLong()) }
            Mobile.init(File(c.filesDir, "core").absolutePath, Engine.mediaDir().absolutePath, this)
            ready = true
            runCatching { Mobile.instagramLocale(java.util.Locale.getDefault().toString()) }
            applyAutoDownload(); watchNetwork(); Net.on
        }.onFailure { android.util.Log.e("Booper", "core init", it) }
    }

    fun applyAutoDownload() = runCatching {
        val ok = !Prefs.v.wifiOnly || runCatching {
            val cm = Engine.appContext().getSystemService(android.net.ConnectivityManager::class.java)
            !cm.isActiveNetworkMetered
        }.getOrDefault(true)
        Mobile.setAutoGroups(Prefs.v.autoGroups)
        Mobile.setInvisible(app.booper.data.Extra.flag("invisible", true))
        val calm = ok && !(app.booper.data.Extra.flag("noRoaming") && roaming()) && !(app.booper.data.Extra.flag("noLowBattery") && battery() < 20)
        Prefs.v.let { Mobile.setAutoDownload(calm && it.autoPhotos, calm && it.autoVideos, calm && it.autoAudio) }
    }
    private fun roaming() = runCatching {
        val cm = Engine.appContext().getSystemService(android.net.ConnectivityManager::class.java)
        android.os.Build.VERSION.SDK_INT >= 28 && cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING) == false
    }.getOrDefault(false)
    private fun battery() = runCatching { Engine.appContext().getSystemService(android.os.BatteryManager::class.java).getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) }.getOrDefault(100)
    /** Not on mobile data. */
    fun freeNet() = runCatching { !Engine.appContext().getSystemService(android.net.ConnectivityManager::class.java).isActiveNetworkMetered }.getOrDefault(false)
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
        if (key.substringBefore('.') in voFiles) return
        if (Engine.isPreview("bm:$key")) return
        if (key.endsWith(".webp") && !app.booper.data.Extra.flag("stickers_got")) return
        if (key.endsWith(".webp")) { // stickers go to Booper's own sticker collection, never the gallery
            runCatching { File(Engine.mediaDir(), key).takeIf { it.exists() }?.copyTo(File(Engine.stickerDir(), key), overwrite = true) }
            return
        }
        if (!Prefs.v.saveToGallery || key.startsWith("camera_") || key.startsWith("voice_") || key.endsWith(".ogg") || key.contains(".thumb")) return
        // only what one person sent on WhatsApp: groups, channels, statuses and the other networks stay inside Booper
        val id = key.substringBefore('.')
        fun owner() = Store.messages.value.entries.firstOrNull { (_, list) -> list.any { m -> m.media.any { it.src.removePrefix("bm:").substringBefore('.') == id } } }?.key
        val from = owner() ?: run { Thread.sleep(3000); owner() } ?: return
        if (net(from) != "whatsapp" || Store.isCrowd(from) || app.booper.ui.isStoryChat(from.substringAfter('|'))) return
        val f = File(Engine.mediaDir(), key).takeIf { it.exists() } ?: return
        val video = key.endsWith(".mp4")
        synchronized(Kept) { runCatching {
            val cr = appCtx.contentResolver
            // the same picture sent again, by whomever and however packed, is in the gallery already
            val look = Kept.look(f, video)
            if (Kept.has(appCtx, look)) return
            val cv = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "Booper_" + key.substringAfterLast('_'))
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else if (key.endsWith(".webp")) "image/webp" else "image/jpeg")
                if (android.os.Build.VERSION.SDK_INT >= 29) put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, (if (video) "Movies" else "Pictures") + "/Booper")
            }
            val uri = cr.insert(if (video) android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI else android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return
            cr.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o) } }
            Kept.add(appCtx, look, android.content.ContentUris.parseId(uri), video)
        } }
    }
    private lateinit var appCtx: Context

    fun version(): String = runCatching { Mobile.version() }.getOrDefault("core not loaded")

    fun connectAll() = io.launch {
        Store.accounts.value.filter { it.enabled && it.network.native }.forEach { a -> if (Rest.may(a.network.id)) runCatching { Mobile.connect(a.id, a.network.id) } else Rest.held(a.id) }
    }
    /** Ends the connection, the login stays; [connect] brings it back. */
    fun pause(accId: String) = io.launch { Store.account(accId)?.let { runCatching { Mobile.pause(it.id, it.network.id) } } }
    /** Photos, videos and files on their way out. */
    val sending = java.util.concurrent.atomic.AtomicInteger()
    /** Send failure text; connection problems read "Disconnected, reconnecting" and kick off a reconnect. */
    private fun sendErr(key: String, e: Throwable): String {
        val m = e.message ?: ""
        val acc = key.substringBefore('|')
        if (Regex("not connected|disconnect|unavailable|no session|login_required|offline|EOF|timeout|connection", RegexOption.IGNORE_CASE).containsMatchIn(m)) {
            connect(acc); return L("Disconnected, reconnecting…")
        }
        return L("Send failed") + ": " + m
    }
    fun connect(accId: String) = io.launch { Store.account(accId)?.let { if (Rest.may(it.network.id)) runCatching { Mobile.connect(it.id, it.network.id) } else Rest.held(it.id) } }

    private fun net(key: String) = Store.account(key.substringBefore('|'))?.network?.id ?: ""
    private fun chatId(key: String) = key.substringAfter('|')
    private fun setLogin(acc: String, e: LoginEvent) { login.value = login.value + (acc to e) }

    // ---- logins (each returns via login StateFlow / callback)
    fun whatsappPhone(acc: String, phone: String, asPhone: Boolean = false) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.whatsAppAsPhone(acc, asPhone) }
        runCatching { Mobile.loginWhatsAppPhone(acc, phone) }
            .onSuccess { setLogin(acc, LoginEvent("code", it)) }
            .onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    fun whatsappQr(acc: String) = io.launch { runCatching { Mobile.loginWhatsAppQR(acc) }.onFailure { setLogin(acc, LoginEvent("error", it.message ?: "")) } }

    /** Shows linking codes ("qr" events) until one is scanned with the Signal app. */
    fun signalQr(acc: String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.loginSignalQR(acc) }.onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    fun signalStop(acc: String) = io.launch { runCatching { Mobile.cancelSignalLogin(acc) }; if (login.value[acc]?.type != "done") setLogin(acc, LoginEvent("idle")) }
    fun qrPicture(text: String): ByteArray? = runCatching { Mobile.qrPicture(text) }.getOrNull()
    /** [{id,name,phone,icon}] of the account's Signal contacts. */
    fun signalPeople(acc: String): org.json.JSONArray = runCatching { org.json.JSONArray(Mobile.signalPeople(acc)) }.getOrDefault(org.json.JSONArray())
    /** Opens a chat with a contact's id or a phone number; [done] gets (error, chat key). */
    fun signalOpen(acc: String, who: String, done: (String?, String) -> Unit) = io.launch {
        val r = runCatching { Mobile.signalOpen(acc, who) }
        kotlinx.coroutines.withContext(Dispatchers.Main) { done(r.exceptionOrNull()?.let { it.message ?: "Failed" }, r.getOrNull()?.let { "$acc|$it" }.orEmpty()) }
    }

    fun telegramStart(acc: String, apiId: Long, hash: String, phone: String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.configureTelegram(acc, apiId, hash); Mobile.telegramSendCode(acc, phone) }
            .onSuccess { setLogin(acc, LoginEvent("need_code")) }
            .onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    fun telegramCode(acc: String, code: String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.telegramSignIn(acc, code) }
            .onSuccess { setLogin(acc, LoginEvent(when (it) { "password" -> "need_password"; "name" -> "need_name"; else -> "done" })) }
            .onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    private fun telegramStep(acc: String, next: String, f: () -> String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching(f).onSuccess { setLogin(acc, LoginEvent(next, it)) }.onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    /** Makes an account for a number that has none yet. */
    fun telegramSignUp(acc: String, first: String, last: String) = telegramStep(acc, "done") { Mobile.telegramSignUp(acc, first, last); "" }
    /** A lost second password: a code goes to the recovery address, whose beginning comes back. */
    fun telegramForgot(acc: String) = telegramStep(acc, "need_recovery") { Mobile.telegramForgot(acc) }
    fun telegramRecover(acc: String, code: String) = telegramStep(acc, "done") { Mobile.telegramRecover(acc, code); "" }
    fun telegramPassword(acc: String, pw: String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.telegramPassword(acc, pw) }
            .onSuccess { setLogin(acc, LoginEvent("done")) }
            .onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    /** [token] comes from Discord's own page after the login there. */
    fun discord(acc: String, token: String) = io.launch {
        setLogin(acc, LoginEvent("busy"))
        runCatching { Mobile.discordLogin(acc, token, Engine.DESKTOP_UA) }
            .onSuccess { setLogin(acc, LoginEvent("done")) }
            .onFailure { setLogin(acc, LoginEvent("error", it.message ?: "error")) }
    }
    fun discordPlaces(acc: String): String = Mobile.discordPlaces(acc)
    /** A server's channel, or with [server] empty the private chat with a person; [done] gets (error, chat id). */
    fun discordOpen(acc: String, server: String, id: String, done: (String?, String) -> Unit) = io.launch {
        val r = runCatching { Mobile.discordOpen(acc, server, id) }
        kotlinx.coroutines.withContext(Dispatchers.Main) { done(r.exceptionOrNull()?.let { it.message ?: "Failed" }, r.getOrNull().orEmpty()) }
    }
    fun discordInvite(link: String): String = Mobile.invitePreview("", "discord", link)

    // ---- who is online
    /** Chat -> (online now, last seen in ms or 0). */
    val presence = androidx.compose.runtime.mutableStateMapOf<String, Pair<Boolean, Long>>()
    private val watching = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** Hands the chats with "tell me when online" to the core, when they changed. */
    fun watch(acc: String) = io.launch {
        val a = Store.account(acc)?.takeIf { it.network.native } ?: return@launch
        val ids = (Store.meta.value.filter { it.value.watch && it.key.startsWith("$acc|") }.keys + Later.waiting().filter { it.startsWith("$acc|") })
            .map { chatId(it) }.distinct().sorted().joinToString(",")
        if (watching.getOrDefault(acc, "") == ids) return@launch
        watching[acc] = ids
        runCatching { Mobile.watch(acc, a.network.id, ids) }.onFailure { watching.remove(acc) }
    }
    private fun onPresence(account: app.booper.data.Account, o: JSONObject) {
        val key = "${account.id}|${o.getString("chat")}"
        val on = o.optBoolean("on"); val was = presence[key]; val now = System.currentTimeMillis()
        presence[key] = on to when { on -> now; o.optLong("seen") > 0 -> o.optLong("seen"); was?.first == true -> now; else -> was?.second ?: 0L }
        if (on && was?.first != true && Store.linked(key).any { Store.meta(it).watch }) Notifier.online(account, key)
        if (on) Later.online(key)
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
        kotlinx.coroutines.withContext(Dispatchers.Main) { Store.linked(key).forEach { if (older[it] != 1) { older.remove(it); olderFrom.remove(it) } } }
        runCatching { Mobile.checkPosting(key.substringBefore('|'), net(key), chatId(key)) }
        if (!Prefs.v.incognito) runCatching { Mobile.chatOpen(key.substringBefore('|'), net(key), chatId(key), true) }
        // WhatsApp has no newest page to ask for: what is new was delivered, older messages are asked for while scrolling
        if (net(key) != "whatsapp" || key.endsWith("@newsletter")) runCatching { Mobile.loadHistory(key.substringBefore('|'), net(key), chatId(key), 50L) }
        if (!Prefs.v.incognito) markRead(key)
    }
    val typingNow = androidx.compose.runtime.mutableStateMapOf<String, Long>()
    /** What the typing people do: who it is in a group, and whether a voice message is being recorded. */
    val typingWho = androidx.compose.runtime.mutableStateMapOf<String, Pair<String, Boolean>>()
    fun typingWords(key: String): String {
        val (who, rec) = typingWho[key] ?: ("" to false)
        val t = if (rec) L("recording a voice message…") else L("typing…")
        return if (who.isBlank() || Contacts.isLid(who.trimStart('~', '+'))) t else Contacts.name(who) + " " + t
    }
    private val came = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** The message is here, so nobody is still writing it: the dots go at once. */
    private fun arrived(key: String) { came[key] = System.currentTimeMillis(); typingNow.remove(key) }
    /** Message id -> (delivered at, read at), as seen by this device; the last few thousand are kept across restarts. */
    val receiptTimes: java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long>> by lazy {
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long>>().also { map ->
            appCtx.getSharedPreferences("booper_receipts", 0).all.forEach { (id, v) -> (v as? String)?.split(' ')?.let { p -> map[id] = (p[0].toLongOrNull() ?: 0L) to (p.getOrNull(1)?.toLongOrNull() ?: 0L) } }
        }
    }
    private fun receipt(id: String, read: Boolean, at: Long = 0) {
        // the network tells when it happened: that may have been while this phone was offline
        val now = if (at > 0) at else System.currentTimeMillis(); val (d, r) = receiptTimes[id] ?: (0L to 0L)
        // the first time counts: a second receipt (another device of theirs) does not move it
        fun first(old: Long) = if (old == 0L) now else minOf(old, now)
        val next = first(d) to (if (read) first(r) else r)
        if (next == d to r) return
        receiptTimes[id] = next
        val sp = appCtx.getSharedPreferences("booper_receipts", 0)
        val e = sp.edit().putString(id, "${next.first} ${next.second}")
        if (receiptTimes.size > 4000) receiptTimes.entries.sortedBy { it.value.first }.take(500).forEach { receiptTimes.remove(it.key); e.remove(it.key) }
        e.apply()
    }
    private fun group(key: String) = Store.chat(key)?.group == true && net(key).let { it == "whatsapp" || it == "signal" || it == "telegram" }
    /** In a group a message counts as read once everyone has read it. [older]: newest first, and what is read through makes the ones before read too. */
    private fun seenByAll(key: String, ids: List<String>, older: Boolean) {
        io.launch {
            var all = false
            for ((i, id) in ids.withIndex()) {
                if (!all) all = readers(key, id)?.first.let { l -> !l.isNullOrEmpty() && l.all { it.read > 0 } }
                val seen = all
                Store.editMessage(key, id) { it.copy(seen = it.seen || seen, delivered = true) }
                // asking costs a call: only the newest few are looked at
                if (!all && (!older || i >= 5)) break
            }
        }
    }
    /** Goes up when somebody received or read something: an open list of readers is read again. */
    val receiptTurn = androidx.compose.runtime.mutableIntStateOf(0)
    class Reader(val id: String, val name: String, val delivered: Long, val read: Long, val heard: Long = 0)
    /** Who of a group received and read a message; second: the network tells nothing about delivery. Null: it does not tell at all. */
    suspend fun readers(key: String, id: String): Pair<List<Reader>, Boolean>? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        runCatching {
            val o = JSONObject(Mobile.messageReceipts(key.substringBefore('|'), net(key), chatId(key), id)); val a = o.getJSONArray("people")
            (0 until a.length()).map { a.getJSONObject(it) }.map { p ->
                val phone = p.optString("phone"); val raw = p.optString("name").trimStart('~', '@').trim()
                val shown = Contacts.byPhone(phone) ?: raw.takeIf { it.isNotBlank() }?.let { Contacts.name(it) } ?: phone.takeIf { it.isNotBlank() }?.let { Contacts.name("+$it") } ?: "?"
                Reader(p.optString("id"), shown, p.optLong("dl"), p.optLong("seen"), p.optLong("heard"))
            } to o.optBoolean("readOnly")
        }.onFailure { android.util.Log.w("booper", "readers", it) }.getOrNull()
    }
    /** Group member name -> profile photo URL; kept, so the faces are still there after Booper was closed. */
    val senderAvatars = androidx.compose.runtime.mutableStateMapOf<String, String>().also { m ->
        runCatching { faceStore().all.forEach { (k, v) -> if (v is String) m[k] = v } }
    }
    private fun faceStore() = Engine.appContext().getSharedPreferences("booper_faces", 0)
    fun face(name: String, url: String) {
        if (name.isBlank() || url.isBlank() || senderAvatars[name] == url) return
        senderAvatars[name] = url
        runCatching { faceStore().edit().putString(name, url).apply() }
    }
    private var lastTyping = 0L
    fun typing(key: String, on: Boolean) {
        val t = System.currentTimeMillis()
        if (on && t - lastTyping < 4000) return
        lastTyping = if (on) t else 0
        if (app.booper.data.Extra.flag("hideTyping")) return
        io.launch { runCatching { Mobile.typing(key.substringBefore('|'), net(key), chatId(key), on) } }
    }
    /** Chats a live location is being shared with. */
    val sharing = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
    private val shareJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()

    /** Where the phone is: every new fix while collected, starting with the last known one if that is fresh. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun fixes(everyMs: Long) = kotlinx.coroutines.flow.callbackFlow<android.location.Location> {
        val lm = appCtx.getSystemService(android.location.LocationManager::class.java)
        val on = lm.getProviders(true).filter { it == android.location.LocationManager.GPS_PROVIDER || it == android.location.LocationManager.NETWORK_PROVIDER || it == "fused" }
        on.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.filter { System.currentTimeMillis() - it.time < 60_000 }.minByOrNull { it.accuracy }?.let { trySend(it) }
        var best: android.location.Location? = null
        val l = object : android.location.LocationListener {
            override fun onLocationChanged(n: android.location.Location) {
                // a rough network fix does not replace a fresh GPS one
                val b = best
                if (b != null && n.accuracy > b.accuracy * 2 && n.time - b.time < 20_000) return
                best = n; trySend(n)
            }
            override fun onProviderDisabled(p: String) {}
            override fun onProviderEnabled(p: String) {}
            @Deprecated("old Android") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
        }
        on.forEach { p -> runCatching { lm.requestLocationUpdates(p, everyMs, 0f, l, android.os.Looper.getMainLooper()) } }
        // indoors a new fix can take very long or never come: after a few seconds the newest known one stands in
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        val old = Runnable {
            if (best == null) (on + android.location.LocationManager.PASSIVE_PROVIDER).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .filter { System.currentTimeMillis() - it.time < 10 * 60_000 }.maxByOrNull { it.time }?.let { trySend(it) }
        }
        h.postDelayed(old, 6000)
        awaitClose { h.removeCallbacks(old); lm.removeUpdates(l) }
    }

    /** Sends where the phone is once, or with [seconds] > 0 keeps sending it for that long. */
    fun shareLocation(key: String, seconds: Int) {
        val acc = key.substringBefore('|'); val n = net(key); val cid = chatId(key)
        val native = n == "whatsapp" || n == "telegram"
        shareJobs.remove(key)?.cancel()
        // not on WhatsApp: its own app shows such a share as ended, and every update came back as one more message, also after deleting it
        val on = seconds > 0 && n == "telegram"
        if (on) { sharing[key] = true; app.booper.service.SyncService.start(appCtx) }
        fun note(t: String) = android.os.Handler(android.os.Looper.getMainLooper()).post { android.widget.Toast.makeText(appCtx, t, android.widget.Toast.LENGTH_LONG).show() }
        note(L("Finding your position…"))
        val job = io.launch {
            try {
                val lm = appCtx.getSystemService(android.location.LocationManager::class.java)
                if (android.os.Build.VERSION.SDK_INT >= 28 && !lm.isLocationEnabled) {
                    note(L("Location is off on this phone. Turn it on and send again."))
                    runCatching { appCtx.startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    return@launch
                }
                if (!on) {
                    // no fix at all: the last place the phone knows, however old, beats sending nothing
                    @android.annotation.SuppressLint("MissingPermission")
                    val l = kotlinx.coroutines.withTimeoutOrNull(15_000) { fixes(1000).first() }
                        ?: lm.allProviders.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
                    if (l == null) { note(L("Your position could not be found. Is location turned on?")); return@launch }
                    runCatching {
                        if (seconds > 0 && n == "whatsapp") return@launch
                        if (!native) Engine.send(key, "https://maps.google.com/?q=${l.latitude},${l.longitude}")
                        else Mobile.sendLocation(acc, n, cid, l.latitude, l.longitude, false, 0L, 0L)
                    }.onSuccess { note(L("Location sent")) }.onFailure { note(sendErr(key, it)) }
                    return@launch
                }
                var seq = 1L; var last = 0L; var sent: android.location.Location? = null
                kotlinx.coroutines.withTimeoutOrNull(seconds * 1000L) {
                    fixes(5000).collect { l ->
                        val now = System.currentTimeMillis()
                        // moving: at most every 10 seconds; standing still: once a minute
                        val moved = sent?.distanceTo(l) ?: Float.MAX_VALUE
                        if (now - last < 10_000 || (moved < 8f && now - last < 60_000)) return@collect
                        runCatching { Mobile.sendLocation(acc, n, cid, l.latitude, l.longitude, true, seq, seconds.toLong()) }
                            .onSuccess { if (seq == 1L) note(L("Live location started")); seq++; sent = l; last = now }
                            .onFailure { if (seq == 1L) { note(sendErr(key, it)); throw kotlinx.coroutines.CancellationException() } else last = now }
                    }
                }
                if (seq == 1L) note(L("Your position could not be found. Is location turned on?"))
            } finally {
                if (on && shareJobs[key] === coroutineContext[kotlinx.coroutines.Job]) { shareJobs.remove(key); sharing.remove(key); app.booper.service.SyncService.start(appCtx) }
            }
        }
        if (on) { shareJobs[key] = job; if (job.isCompleted) { shareJobs.remove(key); sharing.remove(key) } }
    }
    fun stopLocation(key: String) {
        shareJobs.remove(key)?.cancel(); sharing.remove(key)
        app.booper.service.SyncService.start(appCtx)
        io.launch { runCatching { Mobile.stopLocation(key.substringBefore('|'), net(key), chatId(key)) } }
    }

    /** Who voted for what: {"hidden":true} or {"people":[...]}; blocks. */
    fun pollVoters(key: String, id: String): String = Mobile.pollVoters(key.substringBefore('|'), net(key), chatId(key), id)
    /** A person looked up for the profile screen (large picture, number, about); blocks. */
    fun memberPic(acc: String, id: String): String = runCatching { Mobile.memberPic(acc, Store.account(acc)?.network?.id.orEmpty(), id) }.getOrDefault("")
    fun personCard(acc: String, chat: String, msg: String, id: String, name: String): String =
        Mobile.personCard(acc, Store.account(acc)?.network?.id.orEmpty(), chat.substringAfter('|'), msg, id, name)
    fun votePoll(key: String, id: String, picks: List<Int>, done: (String?) -> Unit) = io.launch {
        val r = runCatching { Mobile.votePoll(key.substringBefore('|'), net(key), chatId(key), id, JSONArray(picks).toString()) }
        kotlinx.coroutines.withContext(Dispatchers.Main) { done(r.exceptionOrNull()?.let { it.message ?: "Failed" }) }
    }
    /** WhatsApp has events of its own; elsewhere the same is written as a message. */
    fun sendEvent(key: String, name: String, about: String, place: String, start: Long, plain: String, done: (String?) -> Unit) = io.launch {
        if (net(key) != "whatsapp") { kotlinx.coroutines.withContext(Dispatchers.Main) { Engine.send(key, plain) }; return@launch }
        val error = runCatching { Mobile.sendEvent(key.substringBefore('|'), net(key), chatId(key), name, about, place, start / 1000) }.exceptionOrNull()?.let { it.message ?: "" }
        kotlinx.coroutines.withContext(Dispatchers.Main) { done(error) }
    }
    fun sendPoll(key: String, question: String, options: List<String>, multi: Boolean, done: (String?) -> Unit) = io.launch {
        AutoArchive.onOutgoing(key)
        val r = runCatching { Mobile.sendPoll(key.substringBefore('|'), net(key), chatId(key), question, JSONArray(options).toString(), multi) }
        kotlinx.coroutines.withContext(Dispatchers.Main) { done(r.exceptionOrNull()?.let { sendErr(key, it) }) }
    }
    fun declineCall(acc: String, id: String) = io.launch { runCatching { Mobile.declineCall(acc, id) } }
    /** True when this WhatsApp account is linked as a phone, which is what view-once messages are handed to. */
    fun linkedAsPhone(acc: String): Boolean = runCatching { Mobile.whatsAppIsPhone(acc) }.getOrDefault(false)
    /** Instagram is never told what was read here, unless that is switched on. */
    fun channelSound(key: String) = io.launch {
        runCatching { Mobile.channelMute(key.substringBefore('|'), chatId(key), false) }.onSuccess { Store.setChatField(key) { it.copy(mutedRemote = false) } }
    }
    /** Whether the network of this chat is told what was read; WhatsApp and Instagram only when that is switched on. */
    fun tells(key: String) = when (net(key)) { "whatsapp" -> app.booper.data.Extra.flag("wa_seen"); "instagram" -> app.booper.data.Extra.flag("ig_seen"); else -> true }
    fun markRead(key: String) = io.launch { if (!tells(key)) return@launch; runCatching { Mobile.markRead(key.substringBefore('|'), net(key), chatId(key)) } }
    /** Older messages of a chat: 1 on their way, 2 its beginning is reached, 3 no answer; without an entry they can be asked for. */
    val older = androidx.compose.runtime.mutableStateMapOf<String, Int>()
    private val olderFrom = java.util.concurrent.ConcurrentHashMap<String, Message>()
    /** [again]: asked for with a tap, after there was no answer. */
    fun loadMore(key: String, again: Boolean = false) {
        val now = older[key]
        if (now == 1 || now == 2 || (now == 3 && !again)) return
        val first = Store.messages.value[key].orEmpty().firstOrNull { it.ts > 0 && it.id.isNotEmpty() && !it.id.startsWith("pending_") }
        if (first == null) { io.launch { runCatching { Mobile.loadHistory(key.substringBefore('|'), net(key), chatId(key), 50L) } }; return }
        // the last answer brought nothing older
        if (now == null && olderFrom[key]?.id == first.id) { older[key] = 2; return }
        olderFrom[key] = first; older[key] = 1
        io.launch {
            runCatching { Mobile.loadOlder(key.substringBefore('|'), net(key), chatId(key), first.id, first.ts, first.out, 50L) }.onFailure { olderCame(key, 3) }
            kotlinx.coroutines.delay(25_000)
            if (olderFrom[key] === first) kotlinx.coroutines.withContext(Dispatchers.Main) { if (older[key] == 1) older[key] = 3 }
        }
    }
    private fun olderCame(key: String, state: Int) = io.launch(Dispatchers.Main) { if (state == 0) older.remove(key) else older[key] = state }
    fun react(key: String, msg: String, emoji: String) = io.launch {
        runCatching { Mobile.react(key.substringBefore('|'), net(key), chatId(key), msg, emoji) }
        Store.editMessage(key, msg) { it.reacted(emoji, "", true) }
    }
    /** A clear preview of a picture that still waits for its tap. Only worth it on Wi-Fi. */
    fun sharpen(key: String, src: String) = io.launch {
        val net = net(key)
        runCatching { Mobile.sharpPreview(key.substringBefore('|'), net, src.removePrefix("bm:")) }
    }
    /** The name WhatsApp shows to others; [done] gets the reason when it did not work. */
    fun setMyName(accId: String, name: String, done: (String?) -> Unit) = io.launch {
        val error = runCatching { Mobile.setMyName(accId, "whatsapp", name) }.exceptionOrNull()?.let { it.message ?: "" }
        kotlinx.coroutines.withContext(Dispatchers.Main) { done(error) }
    }
    fun cancelDownload(src: String) = io.launch { runCatching { Mobile.cancelDownload(src.removePrefix("bm:").replace(".thumb.jpg", ".mp4")) } }
    fun downloadMedia(key: String, src: String) = io.launch {
        val net = net(key)
        runCatching { Mobile.downloadMedia(key.substringBefore('|'), net, src.removePrefix("bm:").replace(".thumb.jpg", ".mp4")) }
    }
    /** [done] gets (error, chat id of the new group). */
    fun createGroup(acc: String, name: String, members: String, done: (String?, String) -> Unit) = io.launch {
        val a = Store.account(acc) ?: return@launch
        val r = runCatching { Mobile.createGroup(acc, a.network.id, name, members) }
        kotlinx.coroutines.withContext(Dispatchers.Main) { done(r.exceptionOrNull()?.let { it.message ?: "Failed" }, r.getOrNull().orEmpty()) }
    }
    fun igHandles(acc: String): String = runCatching { Mobile.igHandles(acc) }.getOrNull()?.takeIf { it.startsWith("{") } ?: "{}"
    fun igFeed(acc: String, maxId: String): String = Mobile.igFeed(acc, maxId)
    fun igStories(acc: String): String = runCatching { Mobile.igStories(acc) }.getOrDefault("[]")
    fun igMedia(acc: String, id: String): String = Mobile.igMedia(acc, id)
    fun igSearch(acc: String, q: String): String = Mobile.igSearch(acc, q)
    fun igProfile(acc: String, user: String): String = Mobile.igProfile(acc, user)
    fun igUserPosts(acc: String, id: String, maxId: String): String = Mobile.igUserPosts(acc, id, maxId)
    fun igStoryLike(acc: String, media: String, on: Boolean) = Mobile.igStoryLike(acc, media, on)
    fun igLike(acc: String, media: String, on: Boolean) = Mobile.igLike(acc, media, on)
    fun igSave(acc: String, media: String, on: Boolean) = Mobile.igSave(acc, media, on)
    fun igSaved(acc: String, maxId: String): String = Mobile.igSaved(acc, maxId)
    fun igComments(acc: String, media: String, on: String): String = Mobile.igComments(acc, media, on)
    fun igReplies(acc: String, media: String, comment: String): String = Mobile.igReplies(acc, media, comment)
    fun igCommentLike(acc: String, comment: String, on: Boolean) = Mobile.igCommentLike(acc, comment, on)
    fun igViewers(acc: String, media: String, maxId: String): String = Mobile.igViewers(acc, media, maxId)
    fun igBlock(acc: String, user: String, on: Boolean) = Mobile.igBlock(acc, user, on)
    fun igHideStory(acc: String, user: String, on: Boolean) = Mobile.igHideStory(acc, user, on)
    fun igExplore(acc: String, maxId: String): String = Mobile.igExplore(acc, maxId)
    fun igUpload(acc: String, data: ByteArray): String = Mobile.igUpload(acc, data)
    fun igAlbum(acc: String, pictures: String, caption: String, more: String) = Mobile.igAlbum(acc, pictures, caption, more)
    fun igAnswers(acc: String, media: String, question: String, maxId: String): String = Mobile.igAnswers(acc, media, question, maxId)
    fun igArchivePost(acc: String, media: String, on: Boolean) = Mobile.igArchivePost(acc, media, on)
    fun igArchived(acc: String, maxId: String): String = Mobile.igArchived(acc, maxId)
    fun igCaption(acc: String, media: String, text: String) = Mobile.igCaption(acc, media, text)
    fun igCommentsOff(acc: String, media: String, off: Boolean) = Mobile.igCommentsOff(acc, media, off)
    fun igCommentDelete(acc: String, media: String, comment: String) = Mobile.igCommentDelete(acc, media, comment)
    fun igCircle(acc: String, kind: String, maxId: String): String = Mobile.igCircle(acc, kind, maxId)
    fun igFollowsMe(acc: String, user: String): Boolean = Mobile.igFollowsMe(acc, user)
    fun igComment(acc: String, media: String, text: String, replyTo: String) = Mobile.igComment(acc, media, text, replyTo)
    fun igHighlights(acc: String, user: String): String = Mobile.igHighlights(acc, user)
    fun igHighlight(acc: String, id: String): String = Mobile.igHighlight(acc, id)
    /** How things stand afterwards: "following", "requested" or "". */
    fun igFollow(acc: String, user: String, on: Boolean): String = Mobile.igFollow(acc, user, on)
    fun igArchive(acc: String): String = Mobile.igArchive(acc)
    fun igReels(acc: String, ids: String): String = Mobile.igReels(acc, ids)
    fun igHighlightSave(acc: String, id: String, title: String, media: String) = Mobile.igHighlightSave(acc, id, title, media)
    fun igHighlightDelete(acc: String, id: String) = Mobile.igHighlightDelete(acc, id)
    fun igFollows(acc: String, user: String, kind: String, maxId: String, query: String): String = Mobile.igFollows(acc, user, kind, maxId, query)
    fun igNews(acc: String): String = Mobile.igNews(acc)
    fun igNewsSeen(acc: String) = Mobile.igNewsSeen(acc)
    fun igAnswer(acc: String, user: String, yes: Boolean) = Mobile.igAnswer(acc, user, yes)
    fun igInstants(acc: String): String = Mobile.igInstants(acc)
    fun igMe(acc: String): String = Mobile.igMe(acc)
    fun igMusic(acc: String, q: String): String = Mobile.igMusic(acc, q)
    fun igShare(acc: String, kind: String, data: ByteArray, w: Int, h: Int, caption: String, track: String, more: String = "") = Mobile.igShare(acc, kind, data, w.toLong(), h.toLong(), caption, track, more)
    fun igAccount(acc: String): String = Mobile.igAccount(acc)
    fun igEdit(acc: String, user: String, name: String, bio: String, links: String) = Mobile.igEdit(acc, user, name, bio, links)
    fun igPrivate(acc: String, on: Boolean) = Mobile.igPrivate(acc, on)
    fun igDelete(acc: String, media: String) = Mobile.igDelete(acc, media)
    fun igInstantDelete(acc: String, media: String) = Mobile.igInstantDelete(acc, media)
    fun igOwnInstants(acc: String): String = Mobile.igOwnInstants(acc)
    fun igPicture(acc: String, data: ByteArray) = Mobile.igPicture(acc, data)
    fun igShareVideo(acc: String, kind: String, data: ByteArray, cover: ByteArray, caption: String, more: String = "") = Mobile.igShareVideo(acc, kind, data, cover, caption, more)
    fun igClose(acc: String): String = Mobile.igClose(acc)
    fun igCloseSet(acc: String, user: String, on: Boolean) = Mobile.igCloseSet(acc, user, on)
    fun igNotes(acc: String): String = Mobile.igNotes(acc)
    fun igNote(acc: String, text: String, track: String, close: Boolean) = Mobile.igNote(acc, text, track, close)
    fun igNoteDelete(acc: String, id: String) = Mobile.igNoteDelete(acc, id)
    fun igSayTo(acc: String, user: String, text: String) = Mobile.igSayTo(acc, user, text)
    fun igStoryReply(acc: String, media: String, text: String) = Mobile.igStoryReply(acc, media, text)
    fun communities(acc: String): String = runCatching { Mobile.communities(acc, Store.account(acc)?.network?.id ?: "") }.getOrDefault("[]")
    fun groupDetails(key: String): String = runCatching { Mobile.groupDetails(key.substringBefore('|'), net(key), chatId(key)) }.getOrDefault("{}")
    /** Group management; returns "ok"/invite link, or throws with the network's error. */
    fun groupAction(key: String, action: String, arg: String = ""): String = Mobile.groupAction(key.substringBefore('|'), net(key), chatId(key), action, arg)
    /** The picture of a group was changed from here: it is asked for again, the network does not always say so to the one who did it. */
    fun newFace(key: String) { if (net(key) == "whatsapp") io.launch { kotlinx.coroutines.delay(2500); runCatching { Mobile.refreshPictures(key.substringBefore('|'), net(key), chatId(key)) } } }
    fun leave(key: String) = io.launch { runCatching { Mobile.leaveChat(key.substringBefore('|'), net(key), chatId(key)) } }
    fun deleteMsg(key: String, id: String, remote: Boolean) = io.launch {
        // a live location that is deleted is not shared on: the next update would bring it back
        if (sharing[key] == true && Store.messages.value[key]?.any { it.id == id && it.out && it.text.startsWith("Location Live") } == true) stopLocation(key)
        if (remote) runCatching { Mobile.deleteMessage(key.substringBefore('|'), net(key), chatId(key), id) }
        Store.erase(key, id)
    }
    fun editMsg(key: String, id: String, text: String) = io.launch {
        runCatching { Mobile.editMessage(key.substringBefore('|'), net(key), chatId(key), id, text) }
        Store.rewrite(key, id, text)
    }
    /** Chat -> the people in it who can be named with an "@". */
    val people = androidx.compose.runtime.mutableStateMapOf<String, List<app.booper.ui.GroupPerson>>()
    private val peopleAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    fun tag(key: String, p: app.booper.ui.GroupPerson) { if (p.id.isNotBlank()) runCatching { Mobile.tagPerson(key.substringBefore('|'), chatId(key), p.name, p.id) } }
    /** Asks the network, at most every ten minutes; not for the main thread. */
    fun loadPeople(key: String) {
        val n = Store.account(key.substringBefore('|'))?.network ?: return
        if (!Store.isCrowd(key) || key.endsWith("@newsletter")) return
        val now = System.currentTimeMillis()
        if (now - (peopleAt[key] ?: 0L) < 600_000L) return
        val l = when (n) {
            app.booper.data.Network.WHATSAPP, app.booper.data.Network.TELEGRAM, app.booper.data.Network.SIGNAL -> runCatching {
                val a = JSONObject(groupDetails(key)).optJSONArray("people") ?: JSONArray()
                (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { o ->
                    val phone = o.optString("phone"); val raw = o.optString("name").trimStart('~', '@').trim()
                    val shown = Contacts.byPhone(phone) ?: raw.takeIf { it.isNotBlank() }?.let { Contacts.name(it) } ?: phone.takeIf { it.isNotBlank() }?.let { Contacts.name("+$it") } ?: return@mapNotNull null
                    app.booper.ui.GroupPerson(o.optString("id"), shown, phone, o.optBoolean("admin"), o.optBoolean("me"), raw)
                }
            }.getOrDefault(emptyList())
            // Discord finds the person behind a name itself: whoever wrote here can be named
            app.booper.data.Network.DISCORD -> Store.messages.value[key].orEmpty().filter { !it.out && it.sender.isNotBlank() }.map { it.sender }.distinct().map { app.booper.ui.GroupPerson("", it, "", false, false) }
            else -> return
        }.sortedBy { it.name.lowercase() }
        if (l.isEmpty()) return
        peopleAt[key] = now
        l.forEach { tag(key, it) }
        io.launch(kotlinx.coroutines.Dispatchers.Main) { people[key] = l }
    }
    /** WhatsApp chats without a name to show, also those that were saved as "Unknown number": asked for once more. */
    fun nameUnnamed(acc: String) {
        if (Store.account(acc)?.network != app.booper.data.Network.WHATSAPP) return
        io.launch {
            val bad = Store.chats.value[acc].orEmpty().filter { Contacts.unnamed(it.title, it.id) }.map { it.id }
            if (bad.isEmpty()) return@launch
            val found = runCatching { JSONObject(Mobile.chatNames(acc, bad.joinToString(","))) }.getOrNull() ?: return@launch
            Store.editChats(acc) { l -> l.map { c ->
                if (c.id !in bad) return@map c
                val now = found.optString(c.id).takeIf { it.isNotBlank() }?.let { Contacts.name(it) }
                    // nothing to be had: at least not the same words for all of them
                    ?: if (c.id.endsWith("@g.us")) L("Group") else Contacts.clean(c.id.substringBefore('@') + "@lid").takeIf { c.id.endsWith("@lid") } ?: Contacts.name("+" + c.id.substringBefore('@'))
                c.copy(title = now)
            } }
        }
    }
    private val idTag = Regex("""@\d{6,20}""")
    /** Messages kept from before with "@137112972214290" in them get the names. */
    fun nameOld(acc: String, only: String? = null) {
        if (Store.account(acc)?.network != app.booper.data.Network.WHATSAPP) return
        io.launch {
            Store.chats.value[acc].orEmpty().filter { (only == null || it.key == only) && Store.isCrowd(it.key) }.forEach { c ->
                val ms = Store.messages.value[c.key].orEmpty().filter { idTag.containsMatchIn(it.text) || idTag.containsMatchIn(it.quoted) }
                if (ms.isEmpty() && !idTag.containsMatchIn(c.preview)) return@forEach
                val old = (listOf(c.preview) + ms.flatMap { listOf(it.text, it.quoted) }).distinct()
                val new = runCatching { JSONArray(Mobile.nameMentions(acc, c.id, JSONArray(old).toString())) }.getOrNull() ?: return@forEach
                if (new.length() != old.size) return@forEach
                val by = old.indices.associate { old[it] to Contacts.tags(new.getString(it)) }
                ms.forEach { m ->
                    val t = by[m.text] ?: m.text; val q = by[m.quoted] ?: m.quoted
                    if (t != m.text || q != m.quoted) Store.editMessage(c.key, m.id) { if (it.text == m.text) it.copy(text = t, quoted = q) else it }
                }
                by[c.preview]?.takeIf { it != c.preview }?.let { p -> Store.setChatField(c.key) { if (it.preview == c.preview) it.copy(preview = p) else it } }
            }
        }
    }
    /** Phone number (digits) behind a WhatsApp LID id, or "". */
    fun lidPhone(acc: String, id: String): String {
        if (!id.endsWith("@lid")) return ""
        return runCatching { Mobile.resolveLids(acc, id) }.getOrDefault("").substringAfter('=', "").substringBefore('@').filter { it.isDigit() }.also { Contacts.learn(id, it) }
    }

    /** WhatsApp chats that are still a LID: ask the core which phone number they belong to and link them to that chat. */
    fun resolveLids(acc: String) {
        if (Store.account(acc)?.network != app.booper.data.Network.WHATSAPP) return
        io.launch {
            val all = Store.chats.value[acc].orEmpty()
            if (all.none { it.id.endsWith("@lid") }) return@launch
            // numbers go along too: their hidden id is asked for when it is not known yet
            val lids = all.filter { it.id.endsWith("@s.whatsapp.net") }.map { it.id } + all.filter { it.id.endsWith("@lid") }.map { it.id }
            val r = runCatching { Mobile.resolveLids(acc, lids.joinToString(",")) }.getOrDefault("")
            r.split(',').filter { it.contains('=') }.forEach { p -> Store.addAlias("$acc|" + p.substringBefore('='), "$acc|" + p.substringAfter('=')) }
        }
    }

    /** A text that is too long for the network goes out as several messages, one after the other. */
    private fun parts(key: String, text: String) = splitText(text, Store.account(key.substringBefore('|'))?.network?.textLimit ?: 20000)
    /** The message with this id in the chat, or in another chat of the same person. */
    private fun messageOf(key: String, id: String) = (listOf(key) + Store.linked(key)).firstNotNullOfOrNull { k -> Store.messages.value[k]?.firstOrNull { it.id == id } }
    /** What the answered message says; it travels along when the network's own copy is not there. */
    private fun quoted(m: app.booper.data.Message): String = if (m.viewOnce) L("View-once message") else app.booper.ui.shortText(m.text).ifBlank {
        when (m.media.firstOrNull()?.type) { "image" -> L("Photo"); "video" -> L("Video"); "audio" -> L("Voice message"); "file" -> L("File"); "sticker" -> L("Sticker"); else -> L("Message") } }
    private fun sendTo(key: String, text: String, replyTo: String) {
        val acc = key.substringBefore('|')
        val m = if (replyTo.isBlank()) null else messageOf(key, replyTo)
        if (replyTo.isBlank()) Mobile.sendText(acc, net(key), chatId(key), text, "")
        else Mobile.sendReply(acc, net(key), chatId(key), text, replyTo, m?.let { quoted(it) }.orEmpty(), m?.sender.orEmpty(), m?.out == true)
    }
    private fun sendParts(key: String, text: String, replyTo: String): Boolean {
        if ('@' in text && !peopleAt.containsKey(key)) loadPeople(key)
        parts(key, text).forEachIndexed { i, p ->
            runCatching { sendTo(key, p, if (i == 0) replyTo else "") }
                .onFailure { Store.setStatus(key.substringBefore('|'), sendErr(key, it)); return false }
        }
        return true
    }
    fun send(key: String, text: String, replyTo: String = "") {
        AutoArchive.onOutgoing(key)
        Outbox.add(key, parts(key, text), replyTo)
    }
    fun star(key: String, id: String, out: Boolean, on: Boolean) = io.launch {
        if (net(key) == "whatsapp") runCatching { Mobile.starMessage(key.substringBefore('|'), net(key), chatId(key), id, out, on) }
            .onFailure { android.util.Log.w("booper", "star", it) }
    }
    /** One message of the outbox; false: not taken, it will be tried again. */
    fun sendOne(key: String, text: String, replyTo: String): Boolean {
        if ('@' in text && !peopleAt.containsKey(key)) loadPeople(key)
        val acc = key.substringBefore('|')
        return runCatching { sendTo(key, text, replyTo) }
            .onFailure { Store.setStatus(acc, sendErr(key, it)); connect(acc) }.isSuccess
    }
    /** Sends right away; when the connection is still coming up it reconnects and tries again for a few seconds. */
    fun sendNow(key: String, text: String, done: (Boolean) -> Unit) = io.launch {
        AutoArchive.onOutgoing(key)
        val acc = key.substringBefore('|')
        var tries = 0
        // what has left already is not sent a second time
        val left = ArrayDeque(parts(key, text))
        if ('@' in text && !peopleAt.containsKey(key)) loadPeople(key)
        while (left.isNotEmpty() && tries < 6) {
            if (runCatching { Mobile.sendText(acc, net(key), chatId(key), left.first(), "") }.isSuccess) left.removeFirst()
            else { tries++; connect(acc); kotlinx.coroutines.delay(1200) }
        }
        // still not gone: it waits in the outbox, visible in the chat, until it can leave
        if (left.isNotEmpty()) Outbox.add(key, left.toList())
        done(true)
    }
    private val cancelled = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** The ✕ on an uploading photo/video/file/voice message: aborts the upload and drops the bubble. */
    fun cancelUpload(key: String, pid: String) {
        cancelled.add(pid)
        runCatching { Mobile.cancelUpload(pid) }
        Outbox.cancel(pid); MediaOut.gone(pid)
        Store.removeMessage(key, pid)
    }
    /** Several photos sent in one go must not share a number. */
    private val pids = java.util.concurrent.atomic.AtomicLong()
    fun sendMedia(key: String, mime0: String, name0: String, raw0: ByteArray, caption0: String, wave: String = "", once: Boolean = false, replyTo: String = "") = io.launch {
        // WhatsApp has no GIF files: there an animation is a short video that plays by itself
        val mp4 = if (mime0 == "image/gif" && net(key) == "whatsapp") Gif.toMp4(raw0) else null
        // a photo goes out upright, and as a JPEG
        val photo = runCatching { Upright.forSending(raw0, mime0, net(key) == "whatsapp" && !once) }.getOrNull()
        val mime = if (mp4 != null) "video/mp4;gif" else if (photo != null) "image/jpeg" else mime0
        val name = if (mp4 != null) name0.substringBeforeLast('.') + ".mp4" else if (photo != null) name0.substringBeforeLast('.') + ".jpg" else name0
        val raw = mp4 ?: photo ?: raw0
        // a caption the network would refuse follows as ordinary messages
        val cap = if (net(key) == "telegram") 1024 else Store.account(key.substringBefore('|'))?.network?.textLimit ?: 20000
        val after = if (caption0.length > cap) caption0 else ""
        val caption = if (after.isEmpty()) caption0 else ""
        val data = if (Store.hidePlace && (mime.contains("image/") || mime.contains("video/"))) runCatching { PlaceFree.clean(raw) }.getOrDefault(raw) else raw
        AutoArchive.onOutgoing(key)
        val vo = once && (net(key) == "whatsapp" || net(key) == "telegram") && listOf("image/", "video/", "audio/").any { mime.startsWith(it) }
        // Show the message right away with an "Uploading…" label; the real one replaces it when the server confirms.
        val pid = "pending_" + pids.updateAndGet { maxOf(it + 1, System.currentTimeMillis()) }
        val ext = name.substringAfterLast('.', "bin").lowercase().take(5)
        val type = when { mime.startsWith("doc:") -> "file"; mime.startsWith("image/") -> "image"; mime.startsWith("video/") -> "file"; mime.startsWith("audio/") -> "audio"; else -> "file" }
        runCatching { File(Engine.mediaDir(), "$pid.$ext").writeBytes(data) }
        val sz = sizeText(data.size.toLong())
        val live = type == "image" && !vo && net(key) == "whatsapp" && Upright.clipAt(data) != null
        val size = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        if (type == "image") runCatching { android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size, size) }
        Store.mergeMessages(key, listOf(app.booper.data.Message(pid, true, caption, viewOnce = vo && type != "file",
            media = listOf(app.booper.data.Media(type, "bm:$pid.$ext", w = size.outWidth.coerceAtLeast(0), h = size.outHeight.coerceAtLeast(0), dur = if (live) "live" else "$name|$sz")), ts = System.currentTimeMillis(), replyId = replyTo)))
        val item = MediaOut.Item(pid, key, mime, name, caption, after, wave, vo, replyTo, "$pid.$ext")
        MediaOut.add(item)
        upload(item)
    }
    /** Videos, documents and the like: copied from [open] onto the phone and sent from there, never as a whole in memory. */
    fun sendStream(key: String, mime: String, name: String, caption0: String, once: Boolean = false, replyTo: String = "", open: () -> java.io.InputStream?) = io.launch {
        val cap = if (net(key) == "telegram") 1024 else Store.account(key.substringBefore('|'))?.network?.textLimit ?: 20000
        val after = if (caption0.length > cap) caption0 else ""
        val caption = if (after.isEmpty()) caption0 else ""
        AutoArchive.onOutgoing(key)
        val vo = once && (net(key) == "whatsapp" || net(key) == "telegram") && (mime.startsWith("video/") || mime.startsWith("audio/"))
        val pid = "pending_" + pids.updateAndGet { maxOf(it + 1, System.currentTimeMillis()) }
        val f = File(Engine.mediaDir(), pid + "." + name.substringAfterLast('.', "bin").lowercase().filter { it.isLetterOrDigit() }.take(5).ifEmpty { "bin" })
        val there = runCatching { open()!!.use { i -> f.outputStream().use { i.copyTo(it, 1 shl 16) } }
            if (Store.hidePlace && (mime.contains("image/") || mime.contains("video/"))) PlaceFree.clean(f) }
        fun show(text: String) = Store.mergeMessages(key, listOf(Message(pid, true, text, viewOnce = vo, media = listOf(Media(if (mime.startsWith("audio/")) "audio" else "file", "bm:${f.name}", w = 0, h = 0, dur = name + "|" + sizeText(f.length()))), ts = System.currentTimeMillis(), replyId = replyTo)))
        if (there.isFailure) { f.delete(); show("⚠ " + L("Not sent") + ": " + there.exceptionOrNull()?.message.orEmpty()); return@launch }
        show(caption)
        val item = MediaOut.Item(pid, key, mime, name, caption, after, "", vo, replyTo, f.name)
        MediaOut.add(item)
        upload(item)
    }
    private fun sizeText(n: Long) = if (n > 1 shl 20) "%.1f MB".format(n / 1048576f) else "${n / 1024} KB"
    /** Sends [i]; what only the connection stopped is tried again later. */
    suspend fun upload(i: MediaOut.Item) {
        val key = i.key; val pid = i.pid
        if (i.reply.isNotBlank()) messageOf(key, i.reply).let { m -> runCatching { Mobile.replyWith(pid, i.reply, m?.let { quoted(it) }.orEmpty(), m?.sender.orEmpty(), m?.out == true) } }
        sending.incrementAndGet()
        runCatching { try {
            // an AVI plays almost nowhere: it leaves as an MP4, or as it is when this phone can not read what is in it
            if (Avi.isOne(i.name, i.mime)) Avi.toMp4(File(Engine.mediaDir(), i.file)) { pid in cancelled }?.let { mp4 ->
                val to = File(Engine.mediaDir(), "$pid.mp4"); mp4.renameTo(to); File(Engine.mediaDir(), i.file).delete()
                i.file = to.name; i.name = i.name.substringBeforeLast('.') + ".mp4"; i.mime = (if (i.mime.startsWith("doc:")) "doc:" else "") + "video/mp4"
                MediaOut.changed()
                Store.editMessage(key, pid) { m -> m.copy(media = m.media.map { it.copy(src = "bm:" + to.name, dur = i.name + "|" + sizeText(to.length())) }) }
            }
            if (pid in cancelled) error("cancelled")
            Mobile.sendFileC(pid, key.substringBefore('|'), net(key), chatId(key), i.mime, i.name, File(Engine.mediaDir(), i.file).path, i.wave.ifBlank { i.caption }, i.once)
        } finally { sending.decrementAndGet() } }
            .onSuccess { MediaOut.gone(pid); Store.removeMessage(key, pid); if (i.after.isNotEmpty()) sendParts(key, i.after, "") }
            .onFailure {
                if (pid in cancelled) { cancelled.remove(pid); MediaOut.gone(pid); Store.removeMessage(key, pid); return@onFailure }
                val why = sendErr(key, it)
                if (lostLine.containsMatchIn(it.message.orEmpty()) && MediaOut.later(i)) { Store.setStatus(key.substringBefore('|'), why); return@onFailure }
                MediaOut.gone(pid)
                Store.editMessage(key, pid) { m -> m.copy(text = "⚠ $why") }
                Store.setStatus(key.substringBefore('|'), why)
            }
    }
    private val lostLine = Regex("not connected|disconnect|offline|EOF|timeout|timed out|deadline exceeded|no such host|unreachable|connection|broken pipe|i/o|TLS handshake|websocket", RegexOption.IGNORE_CASE)
    /** The network passes the message on itself; false: nothing was sent, the file has to go the long way. */
    suspend fun passOn(from: String, msg: app.booper.data.Message, to: String): Boolean = kotlinx.coroutines.withContext(Dispatchers.IO) {
        AutoArchive.onOutgoing(to)
        runCatching { Mobile.forwardMessage(from.substringBefore('|'), net(from), chatId(from), msg.id, chatId(to), msg.media[0].src.removePrefix("bm:").let { if (msg.media[0].type == "video") it.replace(".thumb.jpg", ".mp4") else it }, msg.text) }
            .onFailure { android.util.Log.w("booper", "passOn", it) }.isSuccess
    }
    fun sendSticker(key: String, webp: ByteArray) = io.launch {
        runCatching { Mobile.sendSticker(key.substringBefore('|'), net(key), chatId(key), webp) }
            .onFailure { Store.setStatus(key.substringBefore('|'), sendErr(key, it)) }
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
    private val lost = java.util.LinkedHashSet<String>()
    private val asked = java.util.Collections.synchronizedSet(HashSet<String>())
    private var asking: kotlinx.coroutines.Job? = null
    /** A saved picture address that no longer loads: the picture is asked for again, pinned and newest chats first. */
    fun pictureLost(url: String) {
        if (!url.startsWith("http") || !asked.add(url)) return
        synchronized(lost) { lost.add(url) }
        if (asking?.isActive == true) return
        asking = io.launch {
            while (true) {
                kotlinx.coroutines.delay(1500)
                val urls = synchronized(lost) { lost.toSet().also { lost.clear() } }
                if (urls.isEmpty()) break
                for ((acc, chats) in Store.chats.value) {
                    if (Store.account(acc)?.network?.id != "whatsapp") continue
                    val ids = chats.filter { it.avatar in urls && it.id.isNotBlank() }
                        .sortedWith(compareByDescending<Chat> { Store.meta(it.key).pinned }.thenByDescending { it.order }).map { it.id }
                    if (ids.isNotEmpty()) runCatching { Mobile.lostPictures(acc, "whatsapp", ids.joinToString(",")) }
                }
                kotlinx.coroutines.delay(5000)
            }
        }
    }
    fun logout(acc: String) = io.launch { Store.account(acc)?.let { runCatching { Mobile.logout(acc, it.network.id) } } }
    fun interval(acc: String, sec: Int) = runCatching { Mobile.instagramInterval(acc, sec.toLong()) }

    // ---- events from Go
    override fun onEvent(json: String) {
        runCatching { handle(JSONObject(json)) }.onFailure { android.util.Log.w("Booper", "event", it) }
    }

    /** The core writes a few previews in English. */
    private fun preview(t: String): String {
        fun one(x: String) = if (x == "Missed voice call" || x == "Missed video call") L(x) else shortText(x)
        val r = one(t); val i = t.indexOf(": ")
        // in groups the sender stands in front
        return if (r != t || i !in 1..32) r else t.substring(0, i + 2) + one(t.substring(i + 2))
    }

    private fun chatOf(acc: String, o: JSONObject) = Chat(acc, o.getString("id"), Contacts.name(o.optString("title")), Contacts.preview(preview(o.optString("preview"))), o.optString("time").let { if (it.startsWith("01.01.1970") || it.startsWith("1970")) "" else it },
        o.optInt("unread"), o.optString("avatar").ifBlank { null }, o.optBoolean("muted"), o.optBoolean("group"), o.optLong("ts"))

    private fun msgOf(o: JSONObject): Message {
        val med = o.optJSONArray("media") ?: JSONArray()
        return Message(o.getString("id"), o.optBoolean("out"), o.optString("text").let { if (o.optString("id").startsWith("call_") || it in dcNotes) L(it) else Contacts.tags(it) }, o.optString("time"), Contacts.name(o.optString("sender")),
            (0 until med.length()).map { i -> med.getJSONObject(i).let { Media(it.optString("type"), it.optString("src"), null, it.optInt("w"), it.optInt("h"), it.optString("dur")) } },
            o.optString("react"), Contacts.tags(o.optString("quote")), o.optString("date"), o.optLong("ts"), viewOnce = o.optBoolean("vo"), replyId = o.optString("qid"), mention = o.optBoolean("me"), fwd = o.optInt("fwd"), fwdFrom = o.optString("from"), seen = o.optBoolean("seen"), delivered = o.optBoolean("dl"))
            .let { m -> val l = o.optJSONArray("reacts"); if (l == null) m else (0 until l.length()).map { l.getJSONObject(it) }.fold(m.copy(reactions = "")) { x, r ->
                // several whose name is not known are several all the same
                if (!r.optBoolean("m") && r.optString("w").isEmpty()) x.copy(reactions = x.reactions.let { s -> if (r.optString("e") in s) s else s + r.optString("e") }, reactors = x.reactors + app.booper.data.Reactor(r.optString("e"), "", false))
                else x.reacted(r.optString("e"), Contacts.name(r.optString("w")), r.optBoolean("m")) } }
            .also { m -> if (o.optLong("dlAt") > 0) receipt(m.id, false, o.optLong("dlAt")); if (o.optLong("seenAt") > 0) receipt(m.id, true, o.optLong("seenAt")) }
            .also { m -> if (m.viewOnce) m.media.forEach { md -> voFiles.add(md.src.removePrefix("bm:").substringBefore('.')) } }
    }
    /** What Discord shows for things that are not messages; the core writes them in English. */
    private val dcNotes = setOf("Added someone to the group", "Left the group", "Call", "Pinned a message", "Joined the server")
    /** View-once files never go to the gallery. */
    val voFiles: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    /** Opens a view-once photo, video or voice message. It stays here and can be opened again; the service hears of the first time only. */
    fun openViewOnce(key: String, m: Message, open: () -> Unit) {
        open()
        if (!m.out && voTold.add(key + m.id)) io.launch { runCatching { Mobile.viewOnceOpened(key.substringBefore('|'), net(key), chatId(key), m.id) } }
    }
    private val voTold: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    /** WhatsApp only sends "typing…" while this device is online in the chat. */
    fun close(key: String) = io.launch {
        if (Prefs.v.incognito) return@launch
        runCatching { Mobile.chatOpen(key.substringBefore('|'), net(key), chatId(key), false) }
        // nothing more is heard from here, so "online" must not stay on the screen for ever
        if (Store.meta(key).watch) return@launch
        presence[key]?.takeIf { it.first }?.let { presence[key] = false to 0L }
    }
    /** Asks again who is online, for a page that shows it without the chat being open. */
    fun lookOnline(key: String) = io.launch { if (!Prefs.v.incognito) runCatching { Mobile.chatOpen(key.substringBefore('|'), net(key), chatId(key), true) } }
    /** Once a video is here, its first frame replaces WhatsApp's tiny blurry preview. */
    private fun videoCover(key: String) = runCatching {
        if (!key.endsWith(".mp4")) return@runCatching
        val f = File(Engine.mediaDir(), key); val t = File(Engine.mediaDir(), key.removeSuffix(".mp4") + ".thumb.jpg")
        if (!f.exists() || (t.exists() && t.length() > 12_000)) return@runCatching
        val r = android.media.MediaMetadataRetriever(); r.setDataSource(f.absolutePath)
        val b = r.getFrameAtTime(300_000) ?: r.frameAtTime; r.release()
        if (b != null) { t.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }; Engine.mediaVersion.value++ }
    }

    /** Messages that came a second time; the chat update that follows must not count them. */
    private val repeated = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private fun handle(o: JSONObject) {
        val acc = o.getString("acc")
        val account = Store.account(acc) ?: return
        when (o.getString("type")) {
            "state" -> {
                val li = o.optBoolean("loggedIn")
                val self = o.optString("self")
                Store.updateAccount(account.copy(loggedIn = li, name = if (li && !account.custom && self.any(Char::isLetterOrDigit) && account.name.startsWith(account.network.title)) self else account.name))
                Store.setStatus(acc, L(o.optString("text")))
                if (li) { setLogin(acc, LoginEvent("done")); watch(acc) }
                else { watching.remove(acc); presence.keys.filter { it.startsWith("$acc|") }.forEach { presence.remove(it) } }
                if (li && account.network.id == "whatsapp") io.launch {
                    for (d in longArrayOf(6000, 25000, 60000, 120000)) {
                        kotlinx.coroutines.delay(d)
                        val ids = Store.chats.value[acc].orEmpty().filter { it.avatar == null && it.id.isNotBlank() }
                            .sortedWith(compareByDescending<Chat> { Store.meta(it.key).pinned }.thenByDescending { it.order }).map { it.id }
                        if (ids.isNotEmpty()) runCatching { Mobile.fetchAvatars(acc, "whatsapp", ids.joinToString(",")) }
                    }
                    // pictures changed while Booper was not connected: once a day the chats of the last time are looked through
                    val sp = Engine.appContext().getSharedPreferences("booper", 0)
                    if (System.currentTimeMillis() - sp.getLong("picsAt_$acc", 0L) > 20 * 3600_000L) {
                        val ids = Store.chats.value[acc].orEmpty().filter { it.avatar != null && it.id.isNotBlank() }.sortedByDescending { it.order }.take(150).map { it.id }
                        if (ids.isNotEmpty()) { sp.edit().putLong("picsAt_$acc", System.currentTimeMillis()).apply(); runCatching { Mobile.refreshPictures(acc, "whatsapp", ids.joinToString(",")) } }
                    }
                }
            }
            "status" -> Store.setStatus(acc, L(o.optString("text")))
            "chats" -> {
                val a = o.getJSONArray("chats")
                val incoming = (0 until a.length()).map { chatOf(acc, a.getJSONObject(it)) }
                val ids = incoming.map { it.id }.toHashSet()
                Store.editChats(acc) { l ->
                    val old = l.associateBy { it.id }
                    incoming.map { c ->
                        val p = old[c.id]
                        // WhatsApp hands over its history in pieces: an older piece must not bring old numbers back
                        val stale = p != null && account.network.id == "whatsapp" && c.order > 0 && p.order > c.order
                        val n = if (Engine.looking(c.key)) 0 else if (stale) p!!.unread else Store.unreadOf(c.key, c.unread, c.order)
                        if (p == null) c.copy(unread = n)
                        else c.copy(unread = n, avatar = c.avatar ?: p.avatar, title = if (Contacts.unnamed(c.title, c.id) && !Contacts.unnamed(p.title, p.id)) p.title else c.title.ifBlank { p.title }, preview = if (stale) p.preview else c.preview.ifBlank { p.preview },
                            time = if (stale) p.time else c.time.ifBlank { p.time }, order = if (stale || c.order <= 0) p.order else c.order, readOnly = p.readOnly)
                    } + l.filter { it.id !in ids }
                }
                Store.adopt(acc)
                resolveLids(acc)
                nameOld(acc)
            }
            "chat" -> {
                val c = chatOf(acc, o.getJSONObject("chat"))
                val again = c.unread < 0 && repeated.remove("${c.key}|${c.order}")
                val first = Store.chat(c.key) == null
                Store.upsertChat(if (again) c.copy(unread = Store.chat(c.key)?.unread ?: 0) else c, Engine.looking(c.key), counted = again)
                if (first) Store.adopt(acc)
            }
            // a WhatsApp channel that is followed: its unread number stays as counted here
            "channel" -> {
                val c = chatOf(acc, o.getJSONObject("chat"))
                Store.upsertChat(c, Engine.looking(c.key), counted = true)
                // what the account says about a channel's sound is the truth, also when it is on again
                Store.setChatField(c.key) { it.copy(mutedRemote = c.mutedRemote) }
            }
            "posting" -> {
                val key = "$acc|${o.getString("chat")}"; val ro = !o.optBoolean("can")
                if (Store.chat(key)?.let { it.readOnly != ro } == true) Store.setChatField(key) { it.copy(readOnly = ro) }
            }
            // the last message of a chat was changed or deleted: nothing new to count
            "preview" -> {
                val c = chatOf(acc, o.getJSONObject("chat"))
                if (Store.chat(c.key) != null) Store.setChatField(c.key) { it.copy(title = c.title.ifBlank { it.title }, preview = c.preview, time = c.time.ifBlank { it.time }, order = if (c.order > 0) c.order else it.order) }
            }
            // read, or marked as read, on the phone or another device
            "read" -> {
                val key = "$acc|${o.getString("chat")}"; val a = o.optJSONArray("ids")
                val left = Store.readElsewhere(key, o.optLong("ts"), (0 until (a?.length() ?: 0)).map { a!!.getString(it) }.toSet(), o.optInt("left", -1))
                if (left == 0) Store.linked(key).forEach { Notifier.cancel(it) }
            }
            "presence" -> onPresence(account, o)
            "message" -> {
                val key = "$acc|${o.getString("chat")}"
                val m = msgOf(o.getJSONObject("msg"))
                o.getJSONObject("msg").let { x -> if (x.has("exp") && !Store.knows(key, m.id)) ChatNotes.timer(key, x.optLong("exp")) }
                if (m.id.startsWith("call_") && !m.out && app.booper.data.Extra.flag("callReminder") && !Store.knows(key, m.id)) {
                    val at = System.currentTimeMillis() + 30 * 60_000L
                    Store.editMeta(key) { it.copy(reminderAt = at) }; Notifier.alarm(at, app.booper.service.ActionReceiver.REMIND, key, key.hashCode() + 11)
                }
                // delivered once more after a restart: neither counted nor announced a second time
                val again = Store.knows(key, m.id)
                // written down before anything that could still go wrong
                if (!again && System.currentTimeMillis() - m.ts < 24 * 3600_000L) Store.journal(key, m)
                Store.mergeMessages(key, listOf(m))
                if (again) { if (!m.out) repeated.add("$key|${m.ts}") }
                else if (!m.out) {
                    arrived(key)
                    // after a reconnect old messages come as well: only one from after the archiving brings the chat back
                    if (m.ts == 0L || m.ts > Store.meta(key).archivedAt) AutoArchive.onIncoming(key)
                    // it is being looked at right now
                    if (Engine.looking(key)) { val told = !Prefs.v.incognito && tells(key); if (told) markRead(key); Store.markSeen(listOf(key), told) }
                    // "only when I am mentioned" also reaches through a mute that was set on the network
                    if (Notifier.named(key, m)) Notifier.native(account, key, m)
                    else if (Store.meta(key).mentions) { if (m.mention) Notifier.native(account, key, m) }
                    else if (!o.optBoolean("muted")) Notifier.native(account, key, m)
                }
                // I wrote to them from another device (phone, WhatsApp Web…): the chat leaves the archive here too
                else { if (m.ts > 0) Store.readElsewhere(key, m.ts); if (m.ts == 0L || System.currentTimeMillis() - m.ts < 10 * 60_000L && m.ts > Store.meta(key).archivedAt) AutoArchive.onOutgoing(key) }
            }
            // a poll with new votes, an edited text, a live location that moved
            "edited" -> Store.rewrite("$acc|${o.getString("chat")}", o.getString("id"), Contacts.tags(o.getString("text")))
            "revoked" -> {
                val a = o.getJSONArray("ids"); val ids = (0 until a.length()).map { a.getString(it) }
                val chat = o.optString("chat")
                if (chat.isBlank()) Store.revokedAnywhere(acc, ids.toSet())
                else ids.forEach { id -> val k = "$acc|$chat"; Store.revoked(k, id, o.optBoolean("mine") || ((account.network.id == "telegram" || account.network.id == "discord") && Store.messages.value[k]?.firstOrNull { it.id == id }?.out == true)) }
            }
            "poll" -> Store.editMessage("$acc|${o.getString("chat")}", o.getString("id")) { if (it.viewOnce) it else it.copy(text = o.getString("text")) }
            "call" -> if (o.optBoolean("on")) { if (!o.optBoolean("muted")) Notifier.call(account, "$acc|${o.getString("chat")}", o.getString("id"), o.optString("who"), o.optBoolean("video"), o.optBoolean("group"), o.optBoolean("here")) }
                else { Notifier.callEnd(o.getString("id")); Voip.quiet(o.getString("id")) }
            "voice" -> Voip.event(acc, o)
            "messages" -> {
                val a = o.getJSONArray("msgs")
                val key = "$acc|${o.getString("chat")}"
                val list = (0 until a.length()).map { msgOf(a.getJSONObject(it)) }
                // Instagram does not tell about deletions: a message missing from the middle of what it lists was taken back
                if (account.network.id == "instagram" && list.size > 1) {
                    val ids = list.map { it.id }.toHashSet(); val from = list.minOf { it.ts }; val to = list.maxOf { it.ts }
                    Store.messages.value[key].orEmpty().filter { it.ts > from && it.ts < to && it.id !in ids && !it.deleted && !it.id.startsWith("pending_") }.forEach { Store.revoked(key, it.id, it.out) }
                }
                if (list.any { !it.out && System.currentTimeMillis() - it.ts < 60_000 && !Store.knows(key, it.id) }) arrived(key)
                Store.mergeMessages(key, list)
                // WhatsApp's older messages come from the phone, maybe under the other id of the person
                if (account.network.id == "whatsapp") Store.linked(key).forEach { k -> olderFrom[k]?.let { f -> if (older[k] != null && list.any { it.ts > 0 && it.ts <= f.ts && it.id != f.id }) olderCame(k, 0) } }
            }
            "older" -> {
                val k = "$acc|${o.getString("chat")}"; val st = if (o.optBoolean("failed")) 3 else if (o.optInt("n") == 0) 2 else 0
                // the answer may name the other id of the same person
                (if (older[k] == null) Store.linked(k).filter { older[it] == 1 } else listOf(k)).forEach { olderCame(it, st) }
            }
            "media" -> { Engine.mediaVersion.value++; io.launch { videoCover(o.optString("key")); toGallery(o.optString("key")) } }
            "senderAvatar" -> { val n = o.optString("name"); val u = o.optString("url"); if (n.isNotBlank() && u.isNotBlank()) { face(Contacts.name(n), u); face(n, u) } }
            "avatar" -> Store.setChatField("$acc|${o.getString("chat")}") { it.copy(avatar = o.getString("url").ifBlank { null }) }
            "title" -> o.optString("title").takeIf { it.isNotBlank() }?.let { t -> Store.setChatField("$acc|${o.getString("chat")}") { it.copy(title = t) } }
            "star" -> Store.starred("$acc|${o.getString("chat")}", o.getString("id"), o.optBoolean("on"))
            "pin" -> app.booper.data.Extra.setPin("$acc|${o.getString("chat")}", o.getString("id"), o.optBoolean("on"))
            "alias" -> Store.addAlias("$acc|${o.getString("lid")}", "$acc|${o.getString("pn")}")
            "names" -> {
                val n = o.getJSONObject("names")
                Store.editChats(acc) { l ->
                    l.map { c -> if (n.has(c.id) && (c.title.startsWith("+") || Contacts.unnamed(c.title, c.id))) c.copy(title = Contacts.name(n.getString(c.id))) else c }
                }
                resolveLids(acc)
                nameOld(acc)
                nameUnnamed(acc)
            }
            "typing" -> {
                val ck = "$acc|${o.getString("chat")}"
                // a "writing" that arrives right behind the message it announced is that message's, not a new one
                if (o.optBoolean("on") && System.currentTimeMillis() - (came[ck] ?: 0) > 1500) {
                    // a recording is told once and may take a while; its end is told as well
                    val stay = if (o.optBoolean("rec")) 60_000L else 7000L
                    typingWho[ck] = o.optString("who") to o.optBoolean("rec"); typingNow[ck] = System.currentTimeMillis() + stay
                    io.launch { kotlinx.coroutines.delay(stay + 100); if ((typingNow[ck] ?: 0) <= System.currentTimeMillis()) typingNow.remove(ck) } }
                else typingNow.remove(ck)
            }
            "note" -> {
                val key = "$acc|${o.getString("chat")}"; val a = o.optJSONArray("names"); val kind = o.optString("kind")
                if (kind == "timer") app.booper.data.Store.linked(key).forEach { ChatNotes.timer(it, o.optLong("n")) }
                if (Store.chat(key) != null) ChatNotes.add(key, ChatNote(kind, o.optLong("ts"), if (o.has("by")) o.optString("by") else null, (0 until (a?.length() ?: 0)).map { a!!.getString(it) }, o.optString("value"), o.optLong("n")))
            }
            "receipt" -> if (!o.optBoolean("self")) {
                val ids = o.optJSONArray("ids"); val ck = "$acc|${o.getString("chat")}"
                val rd = o.optString("level") != "delivered"
                val upto = o.optInt("upto")
                io.launch(Dispatchers.Main) { receiptTurn.intValue++ }
                if (upto > 0) Store.messages.value[ck].orEmpty().filter { it.out && !it.seen && (it.id.toIntOrNull() ?: Int.MAX_VALUE) <= upto }.forEach { x ->
                    receipt(x.id, true)
                    if (!group(ck)) Store.editMessage(ck, x.id) { it.copy(seen = true, delivered = true) }
                }
                if (upto > 0 && group(ck)) seenByAll(ck, Store.messages.value[ck].orEmpty().filter { it.out && !it.seen && (it.id.toIntOrNull() ?: Int.MAX_VALUE) <= upto }.sortedByDescending { it.ts }.map { it.id }, true)
                if (ids != null) for (i in 0 until ids.length()) {
                    val id = ids.getString(i)
                    receipt(id, rd, o.optLong("ts"))
                    if (o.optString("level") == "played") Store.editMessage(ck, id) { if (it.heard > 0) it else it.copy(heard = o.optLong("ts")) }
                    if (rd && group(ck)) seenByAll(ck, listOf(id), false)
                    else Store.editMessage(ck, id) { if (rd) it.copy(seen = true, delivered = true) else it.copy(delivered = true) }
                }
            }
            "reaction" -> {
                val key = "$acc|${o.getString("chat")}"; val id = o.getString("id"); val emoji = o.optString("emoji")
                Store.editMessage(key, id) { it.reacted(emoji, Contacts.name(o.optString("who")), o.optBoolean("mine")) }
                // the inbox row tells about the reaction until something newer is written
                val m = Store.messages.value[key]?.firstOrNull { it.id == id }
                val what = m?.text?.takeIf { it.isNotBlank() && !it.startsWith("vo:") }?.let { shortText(it) }?.replace('\n', ' ')?.take(80)
                    ?: when (m?.media?.firstOrNull()?.type) { "image" -> L("Photo"); "video" -> L("Video"); "audio" -> L("Voice message"); "file" -> L("File"); "sticker" -> L("Sticker"); else -> L("Message") }
                val who = Contacts.name(o.optString("who"))
                val line = when {
                    o.optBoolean("mine") -> L("You reacted %s · %s").format(emoji, what)
                    who.isNotBlank() -> L("%s reacted %s · %s").format(who, emoji, what)
                    else -> L("Reacted %s · %s").format(emoji, what)
                }
                Store.setReaction(key, id, if (emoji.isEmpty()) "" else line, o.optLong("ts"))
            }
            "qr" -> if (login.value[acc]?.type != "code") setLogin(acc, LoginEvent("qr", o.optString("code")))
            "paired" -> setLogin(acc, LoginEvent("done"))
            "login_error" -> setLogin(acc, LoginEvent("error", o.optString("error")))
            "error" -> android.util.Log.w("Booper", "$acc ${o.optString("where")}: ${o.optString("error")}")
        }
    }
}
