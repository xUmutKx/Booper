package app.booper.engine

import app.booper.BuildConfig
import app.booper.ui.blackClaude
import app.booper.ui.webTrouble
import app.booper.ui.trouble
import app.booper.data.Extra
import app.booper.ui.FeedCache
import app.booper.ui.MAIL_PROFILE
import app.booper.ui.MailBoxes
import kotlinx.coroutines.launch
import androidx.core.net.toUri
import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.booper.data.Account
import app.booper.data.Kind
import app.booper.ui.L
import app.booper.data.Chat
import app.booper.data.Media
import app.booper.data.Message
import app.booper.data.Network
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.data.splitText
import app.booper.data.strings
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * The on-device "bridge". One hidden WebView per account runs the network's official web client;
 * a JS adapter reads chat list / messages from the DOM and drives the composer. No server involved.
 */
object Engine {
    private lateinit var app: Context
    fun appContext(): Context = app
    private val main = Handler(Looper.getMainLooper())
    private val sessions = HashMap<String, Session>()
    val mediaVersion = MutableStateFlow(0)
    /** chatKey currently on screen (no notification for it) */
    /** Screens of Booper that can be seen now; with none, the open chat is not being read. */
    val front = kotlinx.coroutines.flow.MutableStateFlow(0)
    // more than one when two chats stand side by side; the one opened last is at the end
    private val opened = java.util.concurrent.CopyOnWriteArrayList<String>()
    /** The chat that is being looked at, null while the app is in the background. */
    var visibleChat: String? get() = opened.lastOrNull()?.takeIf { inApp() }; set(v) { if (v != null) { opened.remove(v); opened.add(v) } }
    /** The chat is on the screen, under this or another id of the same person. */
    fun looking(key: String): Boolean = ((if (inApp()) opened else emptyList()) + bubbleUp.value).any { v -> v == key || key in Store.linked(v) }
    /** The chat itself is on the screen. */
    fun isOpen(key: String): Boolean = inApp() && key in opened || key in bubbleUp.value
    /** Chats whose bubble is unfolded right now. One that was folded away again stays alive behind its picture, but nobody reads it. */
    val bubbleUp = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())
    /** How many of [front] are bubbles: they do not show the chat that is open in Booper itself. */
    @Volatile var bubbleFront = 0
    private fun inApp() = front.value - bubbleFront > 0
    fun leftChat(key: String) { opened.remove(key) }
    /** The chat was looked at: its messages are read under every id of the person. */
    fun seen(key: String, keepNotice: Boolean = false) {
        val told = !Prefs.v.incognito && Store.linked(key).all { Native.tells(it) }
        Store.linked(key).forEach { k ->
            if (told && (Store.chat(k)?.unread ?: 0) > 0) markRead(k)
            if (Store.meta(k).markedUnread) Store.editMeta(k) { it.copy(markedUnread = false) }
            if (!keepNotice) Notifier.cancel(k)
        }
        Store.markSeen(Store.linked(key), told)
    }
    val multiProfile: Boolean by lazy { runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false) }

    private val common by lazy { app.assets.open("js/common.js").bufferedReader().readText() }
    private val shim by lazy { app.assets.open("js/shim.js").bufferedReader().readText() }
    private fun adapter(net: String) = runCatching { app.assets.open("js/$net.js").bufferedReader().readText() }.getOrDefault("")

    /** Booper's own name, for the open interfaces that ask an app to say who it is. */
    val OWN_UA get() = "BooperAndroid/" + BuildConfig.VERSION_NAME
    const val MOBILE_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36"
    const val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36"

    /** Photos, videos and voice messages. Not among the cache: emptying that one, here or in the phone's settings, leaves them alone. */
    fun mediaDir() = File(app.filesDir, "media").apply { mkdirs() }
    /** They were in the cache folder before. */
    private fun moveMedia() {
        // what Claude handed over was swept along at every start, and so fetched again each time: it has a folder of its own now
        val mine = File(app.cacheDir, "claudefiles")
        listOf(File(app.cacheDir, "media/claude"), File(app.filesDir, "media/claude")).forEach { d -> if (d.isDirectory) runCatching { if (!mine.exists()) d.renameTo(mine) else { d.listFiles()?.forEach { f -> File(mine, f.name).let { if (!it.exists()) f.renameTo(it) } }; d.deleteRecursively() } } }
        val old = File(app.cacheDir, "media"); val new = File(app.filesDir, "media")
        if (!old.isDirectory) return
        if (!new.exists() && old.renameTo(new)) {
            // a copy that points to the picture that is kept has to find it in its new place
            Thread { new.listFiles()?.forEach { f -> runCatching {
                if (java.nio.file.Files.isSymbolicLink(f.toPath())) { val to = java.nio.file.Files.readSymbolicLink(f.toPath()).fileName.toString(); f.delete(); android.system.Os.symlink(File(new, to).absolutePath, f.absolutePath) }
            } } }.start()
        } else { new.mkdirs(); old.listFiles()?.forEach { f -> runCatching { val to = File(new, f.name); if (!to.exists()) f.renameTo(to) } }; old.deleteRecursively() }
    }
    /** What can be fetched again at any time: pictures of posts, the saved posts and mails, and the caches of the web pages. */
    fun cacheParts(): List<Pair<String, List<File>>> {
        val c = app.cacheDir
        val pictures = listOf(File(app.filesDir, "image_cache"), File(c, "image_cache")); val web = listOf(File(c, "WebView"), File(c, "org.chromium.android_webview"))
        val rest = c.listFiles().orEmpty().filter { it !in pictures && it !in web && it.name != "media" } + File(app.filesDir, "git")
        return listOf("Pictures of posts and profiles" to pictures, "Saved posts" to listOf(File(app.filesDir, "feed")), "Saved mails" to listOf(File(app.filesDir, "mail")), "Web pages" to web, "Temporary files" to rest)
    }
    fun mediaFile(src: String): File? = when {
        src.startsWith("bm:") -> File(mediaDir(), src.drop(3)).takeIf { it.exists() }
        src.startsWith("av:") -> File(avatarDir(), src.drop(3)).takeIf { it.exists() }
        else -> null
    }
    fun keepMedia(key: String, bytes: ByteArray) { File(mediaDir(), key).writeBytes(bytes); mediaVersion.value++ }
    /** True while the file of a picture is only its small preview (groups: the real one comes with a tap). */
    fun isPreview(src: String) = src.startsWith("bm:") && File(mediaDir(), src.drop(3) + ".lq").exists()
    /** The clear copy of a picture that still waits for its tap, when it has been fetched. */
    fun sharp(src: String): File? = if (isPreview(src)) File(mediaDir(), src.drop(3) + ".full").takeIf { it.exists() } else null
    /** Like [mediaFile], but never a preview: for saving, sending on and the gallery. */
    fun fullFile(src: String): File? = if (isPreview(src)) null else mediaFile(src)
    /** Photos and videos of this chat wait for a tap. */
    fun tapToLoad(key: String) = !Prefs.v.autoGroups && Store.isCrowd(key)
    fun avatarDir() = File(app.filesDir, "avatars").apply { mkdirs() }
    /** Saved sticker collection (kept out of the gallery). */
    fun stickerDir() = File(app.filesDir, "stickers").apply { mkdirs() }
    /** Local avatar override chosen by the user (chat info › camera badge). */
    fun avatarOverride(key: String): String? {
        val there = faces(); if (there.isEmpty()) return null
        val h = named(photoKey(key)); return if (h in there) "av:$h" else null
    }
    @Volatile private var faceSet: Set<String> = emptySet()
    @Volatile private var faceTurn = -1
    @Volatile private var faceAt = 0L
    /** The names of the kept photos, read once until a picture changes: every row of a list asks for its own. */
    private fun faces(): Set<String> {
        val v = mediaVersion.value; val now = android.os.SystemClock.uptimeMillis()
        if (v != faceTurn || now - faceAt > 60_000) { faceSet = avatarDir().list().orEmpty().toHashSet(); faceTurn = v; faceAt = now }
        return faceSet
    }
    private val names = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun named(key: String): String { if (names.size > 5000) names.clear(); return names.getOrPut(key) { hash(key) } }
    /** A merged person keeps the photos under one of the ids, whichever chat is on top. */
    private fun photoKey(key: String): String =
        faces().let { there -> if (key.startsWith("acc|") || named(key) in there) key else Store.linked(key).firstOrNull { named(it) in there } ?: key }
    fun setAvatarOverride(key: String, bytes: ByteArray?) {
        val f = File(avatarDir(), hash(photoKey(key))); if (bytes == null) f.delete() else f.writeBytes(bytes); mediaVersion.value++; Notifier.publishShare()
    }
    private val clips = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    /** A profile picture may be a short video too; it is told by its first bytes. */
    fun isClip(f: File): Boolean = clips.getOrPut(f.path + f.lastModified() + f.length()) {
        val b = ByteArray(12); val n = runCatching { f.inputStream().use { it.read(b) } }.getOrDefault(0)
        n == 12 && ( // HEIC and AVIF photos have the same kind of header as videos
            (String(b, 4, 4, Charsets.ISO_8859_1) == "ftyp" && String(b, 8, 4, Charsets.ISO_8859_1).lowercase() !in setOf("heic", "heix", "heim", "heis", "hevc", "mif1", "msf1", "avif", "avis")) || (b[0] == 0x1A.toByte() && b[1] == 0x45.toByte() && b[2] == 0xDF.toByte()))
    }
    /** One picture of it, for small places and notifications. */
    fun still(f: File): File? {
        val to = File(avatarDir(), "still_${f.name}_${f.lastModified()}")
        if (to.exists()) return to
        val r = android.media.MediaMetadataRetriever()
        return runCatching {
            r.setDataSource(f.path); val b = r.getFrameAtTime(0) ?: return null
            val k = minOf(1f, 512f / minOf(b.width, b.height))
            to.outputStream().use { o -> android.graphics.Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true).compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, o) }; to
        }.getOrNull().also { runCatching { r.release() } }
    }
    /** The Google account that is signed in for mail signs in here as well; Google often refuses a sign-in inside other apps. */
    fun borrowGoogle(accId: String): Boolean {
        val from = cookies(MAIL_PROFILE); val to = cookies(accId)
        val wide = from.getCookie("https://www.google.com").orEmpty().split(';').map { it.trim() }.filter { '=' in it }
        if (wide.none { it.startsWith("SID=") || it.startsWith("__Secure-1PSID=") }) return false
        val names = wide.map { it.substringBefore('=') }.toSet()
        wide.forEach { to.setCookie("https://www.google.com", it + if (it.startsWith("__Host-")) "; Path=/; Secure" else "; Domain=.google.com; Path=/; Secure") }
        from.getCookie("https://accounts.google.com").orEmpty().split(';').map { it.trim() }.filter { '=' in it && it.substringBefore('=') !in names }.forEach { to.setCookie("https://accounts.google.com", "$it; Path=/; Secure") }
        to.flush(); return true
    }
    /** All photos chosen for a person, the one in use first. */
    fun photos(key: String): List<String> {
        val h = hash(photoKey(key)); if (!File(avatarDir(), h).exists()) return emptyList()
        return listOf("av:$h") + avatarDir().list().orEmpty().filter { it.startsWith(h + "_") }.sorted().map { "av:$it" }
    }
    fun addPhoto(key: String, bytes: ByteArray) {
        val h = hash(photoKey(key)); val main = File(avatarDir(), h)
        var t = System.currentTimeMillis(); while (File(avatarDir(), h + "_" + t).exists()) t++
        (if (main.exists()) File(avatarDir(), h + "_" + t) else main).writeBytes(bytes); mediaVersion.value++
    }
    /** [src] becomes the photo in use. */
    fun usePhoto(key: String, src: String) {
        val main = File(avatarDir(), hash(photoKey(key))); val f = mediaFile(src) ?: return
        if (f == main) return
        val old = main.readBytes(); f.copyTo(main, true); f.writeBytes(old); mediaVersion.value++
    }
    fun dropPhoto(key: String, src: String) {
        val main = File(avatarDir(), hash(photoKey(key))); val next = photos(key).getOrNull(1)?.let { mediaFile(it) }
        val f = mediaFile(src) ?: return
        f.delete(); if (f == main && next != null) next.renameTo(main)
        mediaVersion.value++
    }

    class Session(val account: Account, val web: WebView, val ctx: MutableContextWrapper) {
        /** The empty page of its site is open, see [bare]. */
        var bare = false
        var activeChat: String? = null
        @Volatile var visible = false
        var mobile = false
        val born = android.os.SystemClock.uptimeMillis()
        /** When something was last asked of it. */
        var used = born
    }

    fun init(c: Context) {
        app = c.applicationContext
        moveMedia()
        main.post { buryProfiles() }
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main).launch {
            front.collect { n -> Rest.front(n > 0); DataUse.turn(n > 0); if (n > 0) { hiddenAt = 0L; if (begun) openChats(); wakeWeb() } else { hiddenAt = android.os.SystemClock.uptimeMillis(); main.removeCallbacks(rest); main.postDelayed(rest, 20_000); main.removeCallbacks(empty); main.postDelayed(empty, emptyAfter() + 1_000) }; pace(n > 0) }
        }
    }

    // ---------- battery: with Booper out of sight the hidden pages stand still and are only let run for a moment now and then
    private const val WEB_EVERY = 3 * 60_000L
    /** Out of sight this long, no page is held between two looks: each is opened, looked at and closed. */
    private const val EMPTY_AFTER = 3 * 60_000L
    /**
     * Where the phone has memory to spare the pages stand still a while longer instead: whoever comes back within that time finds them
     * as they were, and none is loaded anew in the very moment Booper is opened.
     */
    private fun emptyAfter(): Long = runCatching { val m = android.app.ActivityManager.MemoryInfo(); app.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(m)
        if (!m.lowMemory && m.totalMem > 5_500_000_000L && m.availMem > m.totalMem / 6) 20 * 60_000L else EMPTY_AFTER }.getOrDefault(EMPTY_AFTER)
    private var awakeUntil = 0L
    private val rest: Runnable = Runnable { restWeb() }
    private val empty: Runnable = Runnable {
        // what was chosen to run only while Booper is open goes, whether or not battery is being saved
        if (front.value <= 0) sessions.values.filter { inBack(it.account.network) == "open" && free(it) }.forEach { close(it) }
        restWeb()
    }
    /** What a network that is a page does with Booper out of sight: "" looked at in turns, "open" nothing, "keep" runs on. */
    fun inBack(n: Network) = Extra.text("bg_" + n.id).ifEmpty { Extra.text("bg_all") }.let { if (Rest.all) "open" else it }.takeIf { it == "open" || it == "keep" }.orEmpty()
    private val round = Runnable { if (hiddenAt > 0 && android.os.SystemClock.uptimeMillis() - hiddenAt > emptyAfter()) oneByOne() else renew(); wakeWeb(if (hiddenAt > 0) 30_000 else 25_000) }

    // ---------- memory: every page is a browser of its own with 100 to 300 MB
    private var hiddenAt = 0L
    private var begun = false
    private var turn = 0
    private val helpers = setOf(Network.CLAUDE_WEB, Network.CHATGPT_WEB, Network.GEMINI_WEB)
    /** The chat networks that are pages; an assistant's page is opened when it is asked something. */
    private fun chatPages() = Store.accounts.value.filter { it.enabled && it.network.kind == Kind.WEB && it.network !in helpers }
    private fun openChats() {
        if (!Net.on) return
        // long out of sight they are looked at one by one, see [oneByOne]
        if (front.value <= 0 && hiddenAt > 0 && android.os.SystemClock.uptimeMillis() - hiddenAt > emptyAfter()) return
        takeTurns(); nap()
    }
    /** When an account's page was last there, by account. */
    private val lastOpen = HashMap<String, Long>()
    /** [Bell] tells of each new message, and the page was there a short while ago: it has nothing to say that is not known. */
    private fun upToDate(a: Account) = Bell.covers(a) && sessions[a.id] == null && lastOpen[a.id]?.let { android.os.SystemClock.uptimeMillis() - it < SELDOM } == true
    private var held = 0
    private var turnedAt = 0L
    private var theirs = emptyList<String>()
    /**
     * Every open page is a browser at work. All of them at once, loaded the moment Booper is opened, made the phone hot: a few are
     * open at a time, for a minute each, and they load one after the other.
     */
    private fun takeTurns() {
        val l = chatPages().filter { Rest.may(it.network.id) && !sleeps(it.network) && !upToDate(it) }; if (l.isEmpty()) return
        val many = if (Warm.level(app) > 0) 1 else 2
        if (l.size <= many) { slowly(l); return }
        val now = android.os.SystemClock.uptimeMillis()
        // a page that comes back is loaded whole again: a turn of one minute meant loading without end, on a warm phone most of all.
        // Those whose turn it is keep it, also when Booper is left and opened again in between
        if (turnedAt > 0 && now - turnedAt < (if (many == 1) 6 else 4) * 60_000L) { slowly(l.filter { it.id in theirs }.take(many)); return }
        val next = (0 until many).map { l[(held + it) % l.size] }; held = (held + many) % l.size
        turnedAt = now; theirs = next.map { it.id }
        sessions.values.filter { s -> next.none { it.id == s.account.id } && l.any { it.id == s.account.id } && (called[s.account.id] ?: 0L) < now && now - s.used > 50_000 && now - s.born > 50_000 && free(s) }.forEach { close(it) }
        slowly(next)
    }
    private fun slowly(l: List<Account>) = l.filter { sessions[it.id] == null }.forEachIndexed { i, a ->
        main.postDelayed({ if (Net.on && Store.account(a.id)?.enabled == true) runCatching { ensure(a) } }, 7_000L + i * 12_000L)
    }
    /** The open pages with the network each is of; main thread. */
    fun open(): List<Pair<String, WebView>> = sessions.values.map { it.account.network.id to it.web }
    /** With Booper open its page is not held either, only opened in turns for a look. Warmth alone is a reason only where [Bell] listens: messages must not come late for it. */
    fun sleeps(n: Network) = Extra.flag("sleep_" + n.id) || (Warm.level(app) > 0 && Store.accounts.value.filter { it.enabled && it.network == n }.let { l -> l.isNotEmpty() && l.all { Bell.covers(it) } })
    /** Pages that [Bell] opened stay until then, whoever's turn it is. */
    private val called = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Something new is there: the page is opened, or let run, to take it in. Any thread. */
    fun look(accId: String) { main.post {
        val a = Store.account(accId)?.takeIf { it.enabled && !it.network.native } ?: return@post
        if (front.value <= 0 && Checks.waits(accId)) return@post
        called[accId] = android.os.SystemClock.uptimeMillis() + 45_000
        runCatching { ensure(a) }; wakeWeb(45_000)
    } }
    private var roundAt = 0L
    private const val SELDOM = 15 * 60_000L
    private val turnAt = HashMap<String, Long>()
    private var napAt = 0
    private fun nap() {
        val l = chatPages().filter { sleeps(it.network) && Rest.may(it.network.id) }; if (l.isEmpty()) return
        val due = l.filter { !upToDate(it) }; val next = if (due.isEmpty()) null else due[napAt++ % due.size]; val now = android.os.SystemClock.uptimeMillis()
        sessions.values.filter { s -> s.account.id != next?.id && sleeps(s.account.network) && now - s.used > 60_000 && now - s.born > 60_000 && free(s) }.forEach { close(it) }
        if (next != null) ensure(next)
    }
    private var minutes = 0
    /** Closes the pages that are to run only while Booper is open, see [Rest]; main thread. */
    fun closeResting() {
        if (front.value > 0) return
        sessions.values.filter { Rest.off(it.account.network.id) && !it.visible && it.web.parent == null }.forEach { close(it) }
        if (sessions.values.none { it.account.network == Network.CLAUDE_WEB }) ClaudeApp.dropped()
        if (Rest.all) { main.removeCallbacks(tidy); main.removeCallbacks(rest); main.removeCallbacks(round); main.removeCallbacks(empty) }
    }
    private fun close(s: Session) { sessions.remove(s.account.id); lastOpen[s.account.id] = android.os.SystemClock.uptimeMillis(); runCatching { cookies(s).flush() }; runCatching { s.web.destroy() } }
    /** May go: nobody looks at it and nothing is under way in it. ChatGPT's would ask again whether a person is there. */
    private fun free(s: Session) = !s.visible && s.web.parent == null && s.activeChat == null && s.account.loggedIn && !Checks.fresh(s.account.id) && s.account.network != Network.CHATGPT_WEB && !(s.account.network == Network.CLAUDE_WEB && ClaudeApp.busy())
    /** Long out of sight: two chat pages at a time are opened, looked at and closed again. */
    private fun oneByOne() {
        if (!Net.on) return
        roundAt = android.os.SystemClock.uptimeMillis()
        val now = roundAt
        // two at a time, and none that is listened to anyway: so nobody waits long for a turn
        val l = chatPages().filter { inBack(it.network) != "open" && !Bell.covers(it) && !Checks.waits(it.id) && !(Bell.vouches(it.network) && now - (turnAt[it.id] ?: -SELDOM) < SELDOM) }
        val next = (0 until minOf(if (Native.freeNet()) 2 else 1, l.size)).map { l[(turn + it) % l.size] }; turn += next.size
        sessions.values.filter { (called[it.account.id] ?: 0L) < now && next.none { n -> n.id == it.account.id } && it.account.network !in helpers && inBack(it.account.network) != "keep" && free(it) }.forEach { close(it) }
        next.forEach { turnAt[it.id] = now; ensure(it) }
    }
    /** An assistant's page that was not asked anything for a while is closed. */
    private val tidy = object : Runnable { override fun run() {
        DataUse.turn()
        val now = android.os.SystemClock.uptimeMillis(); val idle = if (front.value > 0) 5 * 60_000L else 2 * 60_000L
        // Claude's is an empty page that costs little
        sessions.values.filter { it.account.network in helpers && now - it.used > (if (it.bare) maxOf(idle, emptyAfter()) else idle) && free(it) }.forEach { close(it) }
        // claude.ai answers without its page: the page, loaded for something else, does not go on asking for itself
        sessions.values.filter { it.account.network == Network.CLAUDE_WEB && !it.bare && !it.visible && it.web.parent == null && now - it.used > 60_000 && !ClaudeApp.busy() && ClaudeApp.of(it.account.id).direct }.forEach { bare(it) }
        // a minute for each: long enough to load and to take the new messages in
        if (begun) { if (++minutes % 3 == 0 && front.value > 0) nap(); if (front.value > 0 || hiddenAt == 0L) { if (Net.on) takeTurns() } }
        main.postDelayed(this, 60_000)
    } }
    /** A page of a chat site grows the longer it lives, to hundreds of MB: out of sight, an old one is made anew, one per round. */
    private fun renew() {
        if (front.value > 0 || !Net.on) return
        val now = android.os.SystemClock.uptimeMillis()
        // ChatGPT's page would be asked again whether a person is there
        val old = sessions.values.firstOrNull { now - it.born > 2 * 3600_000L && !Checks.fresh(it.account.id) && it.web.parent == null && it.activeChat == null && it.account.network != Network.CHATGPT_WEB && !(it.account.network == Network.CLAUDE_WEB && ClaudeApp.sendingFiles) } ?: return
        sessions.remove(old.account.id)
        runCatching { old.web.destroy() }
        Store.account(old.account.id)?.takeIf { it.enabled && !it.network.native }?.let { ensure(it) }
    }
    private fun restWeb() {
        if (front.value > 0 || !Prefs.v.webSaver) return
        val left = awakeUntil - android.os.SystemClock.uptimeMillis()
        main.removeCallbacks(rest); main.removeCallbacks(round)
        if (left > 0) { main.postDelayed(rest, left); return }
        if (android.os.SystemClock.uptimeMillis() - hiddenAt > emptyAfter()) sessions.values.filter { free(it) && inBack(it.account.network) != "keep" }.forEach { close(it) }
        // stops the scripts of every page of the app
        // the pause is for all pages at once: with one that is to run on, there is none
        if (sessions.values.none { inBack(it.account.network) == "keep" }) sessions.values.firstOrNull()?.web?.pauseTimers()
        DataUse.turn()
        if (sessions.isEmpty() && chatPages().isEmpty()) return
        main.postDelayed(round, WEB_EVERY)
    }
    /** Lets the hidden pages run for at least [ms]; any thread. */
    fun wakeWeb(ms: Long = 30_000) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { wakeWeb(ms) }; return }
        // without a connection hidden pages only try again and again
        if (front.value <= 0 && !Net.on) return
        awakeUntil = maxOf(awakeUntil, android.os.SystemClock.uptimeMillis() + ms)
        sessions.values.firstOrNull()?.web?.resumeTimers()
        if (front.value <= 0) {
            main.removeCallbacks(rest); main.removeCallbacks(round); main.postDelayed(rest, ms)
            // one page that is kept busy (Claude at work for an hour) does not keep all the others running beside it
            val now = android.os.SystemClock.uptimeMillis()
            if (Prefs.v.webSaver && hiddenAt > 0 && now - hiddenAt > emptyAfter() && now - roundAt > WEB_EVERY) { roundAt = now; main.post { if (front.value <= 0) oneByOne() } }
        }
    }
    /** Instagram has to be asked for new messages: less often while nobody is looking. */
    private fun pace(seen: Boolean) {
        val sec = if (seen || !Prefs.v.webSaver) 25 else 90
        Store.accounts.value.filter { it.enabled && it.network == Network.INSTAGRAM }.forEach { a -> io.launch { Native.interval(a.id, sec) } }
    }
    private val io = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    fun startAll() {
        Outbox.start(); MediaOut.start(); ClaudeWatch.start()
        main.post { begun = true; openChats(); Store.accounts.value.filter { it.enabled && it.network in helpers && !it.loggedIn && Rest.may(it.network.id) }.forEach { ensure(it) }; main.removeCallbacks(tidy); main.postDelayed(tidy, 60_000) }
        Native.connectAll(); Bell.start(); Heat.start()
    }
    /**
     * The connection came back or went over to another network. The sites' pages find their way back by themselves: only one that
     * could not be loaded is loaded again, and after [long] without a connection all that are not on screen.
     */
    fun reloadHidden(long: Boolean) = main.post { wakeWeb(45_000); sessions.values.filter { (long || it.account.id in unreached) && it.web.parent == null && it.account.network != Network.CHATGPT_WEB && !(it.account.network == Network.CLAUDE_WEB && ClaudeApp.sendingFiles) }.forEach { unreached.remove(it.account.id); runCatching { it.web.reload() } } }
    private fun kind(key: String) = Store.account(key.substringBefore('|'))?.network?.kind ?: Kind.WEB

    fun session(accId: String): Session? = sessions[accId]

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    fun ensure(a: Account): Session {
        sessions[a.id]?.let { return it }
        val ctx = SafeContext(app)
        val wv = WebView(ctx)
        // without a profile of its own the page would share the sign-in of another account: then it is not opened at all
        val own = useProfile(wv, a.id)
        val s = Session(a, wv, ctx)
        sessions[a.id] = s
        if (a.network == Network.TIKTOK) swGuard(a.id)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            // TikTok's page is there for its messages: nothing plays by itself in it
            mediaPlaybackRequiresUserGesture = a.network == Network.TIKTOK
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            cacheMode = WebSettings.LOAD_DEFAULT
            // nobody sees a hidden page: its pictures only cost memory and data
            blockNetworkImage = a.network != Network.CHATGPT_WEB
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = agent(a.network, false)
            setSupportMultipleWindows(false)
            textZoom = 100
        }
        cookies(s).apply { setAcceptCookie(true); setAcceptThirdPartyCookies(wv, true) }
        wv.addJavascriptInterface(JsBridge(a.id), "BooperNative")
        if (a.network == Network.CLAUDE_WEB) wv.blackClaude()
        val boot = Clean.NO_BEACON + "window.__BOOPER_NET='${a.network.id}';\n$shim"
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv, boot, setOf("*"))
        }
        runCatching { if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(wv.settings, emptySet()) }
        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): android.webkit.WebResourceResponse? =
                (Clean.answer(request) ?: if (a.network == Network.TIKTOK && Clean.tiktokFilm(request)) Clean.refuse(request) else if (!s.visible && (s.activeChat == null || a.network == Network.TIKTOK)) Clean.unseen(request) else null).also { if (it == null) DataUse.asks(a.network.id) }
            override fun onReceivedError(view: WebView, req: WebResourceRequest, err: android.webkit.WebResourceError) {
                if (!req.isForMainFrame) return
                unreached.add(a.id)
                if (!a.network.native) Store.setStatus(a.id, webTrouble(err.errorCode))
                if (s.visible) view.trouble(req, err)
            }
            override fun onReceivedHttpError(view: WebView, req: WebResourceRequest, r: android.webkit.WebResourceResponse) {
                if (req.isForMainFrame && !a.network.native && r.statusCode >= 400) Store.setStatus(a.id, "HTTP ${r.statusCode} (site blocked the embedded browser)")
            }
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) view.evaluateJavascript(boot, null)
            }
            override fun onPageFinished(view: WebView, url: String?) { inject(s); if (!s.visible) still(s, true) }
            // the system may end a hidden page to free memory: a new one is made, instead of the app closing
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                if (sessions[a.id] === s) sessions.remove(a.id)
                (view.parent as? android.view.ViewGroup)?.removeView(view); view.destroy()
                main.postDelayed({ if (Store.account(a.id)?.enabled == true && !a.network.native) ensure(a) }, 2000)
                return true
            }
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url.toString()
                return if (u.startsWith("http")) false else true
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) { request.grant(request.resources) }
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                if (m.message().startsWith("[booper]")) android.util.Log.d("Booper", "${a.network.id}: ${m.message()}")
                return true
            }
        }
        offscreen(s)
        // the page of a natively connected network is only opened for a moment, for what the core cannot do
        if (a.network.native) return s
        if (!own && Store.accounts.value.any { it.id != a.id && it.network == a.network }) { Store.setStatus(a.id, L("This phone's WebView can not keep two accounts of one network apart. Update Android System WebView.")); return s }
        if (!bare(s)) wv.loadUrl(a.network.url)
        Store.setStatus(a.id, L("Connecting…"))
        // watchdog: re-inject adapter if page replaced it (SPA reloads)
        main.postDelayed(object : Runnable {
            override fun run() {
                if (sessions[a.id] !== s) return
                inject(s); main.postDelayed(this, 15_000)
            }
        }, 15_000)
        return s
    }

    /** What TikTok's page asks for through its own background worker passes by [WebViewClient]: its videos are turned away there too. */
    private fun swGuard(accId: String) = runCatching {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE) || !WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST)) return@runCatching
        if (multiProfile) ProfileStore.getInstance().getOrCreateProfile("acc_$accId").serviceWorkerController.setServiceWorkerClient(object : android.webkit.ServiceWorkerClient() {
            override fun shouldInterceptRequest(r: WebResourceRequest): android.webkit.WebResourceResponse? = if (Clean.tiktokFilm(r)) Clean.refuse(r) else null
        })
        else androidx.webkit.ServiceWorkerControllerCompat.getInstance().setServiceWorkerClient(object : androidx.webkit.ServiceWorkerClientCompat() {
            override fun shouldInterceptRequest(r: WebResourceRequest): android.webkit.WebResourceResponse? = if (Clean.tiktokFilm(r)) Clean.refuse(r) else null
        })
    }

    /** Hidden WebViews still need real dimensions so virtualised chat lists render. */
    private fun offscreen(s: Session) {
        val d = app.resources.displayMetrics.density
        val w = (1366 * d).toInt(); val h = (2000 * d).toInt()
        s.web.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        s.web.layout(0, 0, w, h)
        s.web.onResume(); wakeWeb(60_000)
    }

    private fun inject(s: Session) {
        if (s.account.network.native) return
        val js = "(function(){if(window.__booper&&window.__booper.ver===3)return;\n$common\n${adapter(s.account.network.id)}\n__booper.start(${Prefs.v.syncIntervalSec * 1000});${s.activeChat?.let { "if(!__booper.active)__booper.open(${q(it.substringAfter('|'))});" }.orEmpty()}})();"
        s.web.evaluateJavascript(js, null)
    }

    fun cookies(s: Session): CookieManager = cookies(s.account.id)
    /** Cookies of an account's own web profile (main thread). */
    fun cookies(accId: String): CookieManager =
        if (multiProfile) runCatching { ProfileStore.getInstance().getOrCreateProfile("acc_$accId").cookieManager }.getOrElse { CookieManager.getInstance() }
        else CookieManager.getInstance()

    /** Puts a new, still unused WebView into an account's web profile, so it is signed in like the account's own page. */
    fun useProfile(w: WebView, accId: String): Boolean = multiProfile && runCatching {
        // in use again after a sign-out: no longer to be deleted
        graves().getStringSet("dead", emptySet()).orEmpty().let { if (accId in it) graves().edit().putStringSet("dead", it - accId).apply() }
        ProfileStore.getInstance().getOrCreateProfile("acc_$accId"); WebViewCompat.setProfile(w, "acc_$accId") }.isSuccess
    /** Signs one site out and leaves the other sites of the same profile alone. */
    fun forgetCookies(accId: String, url: String) {
        val jar = cookies(accId); val host = android.net.Uri.parse(url).host ?: return
        // a cookie only goes when the domain it was set for is named too
        val parts = host.split('.'); val domains = (0..parts.size - 2).map { parts.drop(it).joinToString(".") }
        jar.getCookie(url).orEmpty().split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.distinct().forEach { n ->
            val off = "$n=; Max-Age=0; Path=/; Secure"
            jar.setCookie(url, off); domains.forEach { jar.setCookie(url, "$off; Domain=.$it") }
        }
        jar.flush()
    }
    // a profile that was used can not be deleted before the next start: until then it is empty, and its name is kept
    private fun graves() = app.getSharedPreferences("booper_web", 0)
    private fun dropProfile(accId: String) {
        TalkShelf.drop(accId)
        if (!multiProfile) return
        graves().edit().putStringSet("dead", graves().getStringSet("dead", emptySet()).orEmpty() + accId).apply()
        runCatching { ProfileStore.getInstance().getOrCreateProfile("acc_$accId").apply { cookieManager.removeAllCookies(null); cookieManager.flush(); webStorage.deleteAllData() } }
        main.postDelayed({ runCatching { ProfileStore.getInstance().deleteProfile("acc_$accId") } }, 800)
    }
    private fun buryProfiles() {
        val dead = graves().getStringSet("dead", emptySet()).orEmpty(); if (dead.isEmpty() || !multiProfile) return
        // one that signed in again keeps its profile
        dead.filter { Store.account(it) == null }.forEach { runCatching { ProfileStore.getInstance().deleteProfile("acc_$it") } }
        graves().edit().remove("dead").apply()
    }

    /**
     * A page of the account opened beside its own one, to look at or to press something on, then thrown away.
     * The account's own page stays where it is, so nothing it is busy with is cut off.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun <T> aside(accId: String, url: String, early: String = "", use: suspend (suspend (String) -> String?) -> T): T = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
        val w = WebView(app)
        try {
            useProfile(w, accId)
            w.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; userAgentString = Store.account(accId)?.let { agent(it.network, false) } ?: DESKTOP_UA; blockNetworkImage = url.startsWith("https://claude.ai/") || url.startsWith("https://www.tiktok.com/") }
            cookies(accId).setAcceptThirdPartyCookies(w, true)
            w.webViewClient = UnseenClient()
            // what has to listen before the page's own scripts start
            if (early.isNotEmpty() && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) WebViewCompat.addDocumentStartJavaScript(w, early, setOf("*"))
            val d = app.resources.displayMetrics.density
            val wide = (1366 * d).toInt(); val high = (2000 * d).toInt()
            w.measure(View.MeasureSpec.makeMeasureSpec(wide, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.EXACTLY))
            w.layout(0, 0, wide, high); w.onResume(); wakeWeb(90_000); w.loadUrl(url)
            use { code ->
                val answer = kotlinx.coroutines.CompletableDeferred<String?>()
                w.evaluateJavascript(code) { answer.complete(it) }
                kotlinx.coroutines.withTimeoutOrNull(5000) { answer.await() }?.let { runCatching { org.json.JSONTokener(it).nextValue() as? String }.getOrNull() }
            }
        } finally { w.destroy() }
    }

    // ---------- visible mode (login / full web view)
    fun attach(accId: String, parent: ViewGroup, activity: Context) {
        val s = sessions[accId] ?: Store.account(accId)?.let { ensure(it) } ?: return
        (s.web.parent as? ViewGroup)?.removeView(s.web)
        s.ctx.baseContext = activity
        s.visible = true; s.web.settings.blockNetworkImage = false
        still(s, false)
        if (s.bare) { s.bare = false; s.web.loadUrl(s.account.network.url) }
        parent.addView(s.web, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // Login on the touch-friendly mobile site when the network allows it; background sync always runs the desktop client.
        // a page already on its sign-in is left as it is: a code may be half typed there
        if (!s.mobile && !s.account.loggedIn && !(Store.account(accId)?.loggedIn ?: false) && s.account.network.mobileLogin) setMobile(s, true, s.account.network.loginUrl)
    }

    /** The phone's own browser, as it is. */
    private val ownUa by lazy { runCatching { WebSettings.getDefaultUserAgent(app).replace("; wv)", ")").replace(Regex(" Version/[\\d.]+"), "") }.getOrDefault(MOBILE_UA) }
    /**
     * As what a page is opened. ChatGPT's site remembers that a person passed its check for the very browser that passed it:
     * signing in as a phone and going on as a computer made it ask again and again. It always sees the same, real one.
     */
    private fun agent(n: Network, mobile: Boolean) = if (n == Network.CHATGPT_WEB) ownUa else if (mobile) MOBILE_UA else DESKTOP_UA

    private fun setMobile(s: Session, on: Boolean, url: String) {
        s.mobile = on
        s.web.settings.userAgentString = agent(s.account.network, on)
        s.web.loadUrl(url)
    }

    /** Toolbar toggle in the web screen. */
    fun toggleMobile(accId: String) = main.post {
        val s = sessions[accId] ?: return@post
        setMobile(s, !s.mobile, if (s.mobile) s.account.network.url else if (s.account.network == Network.TIKTOK && Store.account(accId)?.loggedIn == true) "https://www.tiktok.com/" else s.account.network.loginUrl)
    }
    fun isMobile(accId: String) = sessions[accId]?.mobile == true
    fun goLogin(accId: String) = main.post { sessions[accId]?.let { setMobile(it, it.account.network.mobileLogin, it.account.network.loginUrl) } }

    fun detach(accId: String) {
        val s = sessions[accId] ?: return
        (s.web.parent as? ViewGroup)?.removeView(s.web)
        s.ctx.baseContext = app
        s.visible = false; s.used = android.os.SystemClock.uptimeMillis(); s.web.settings.blockNetworkImage = s.account.network != Network.CHATGPT_WEB
        // a check that was passed, or a sign-in, must outlive the app
        runCatching { cookies(s).flush() }
        if (s.account.network == Network.CHATGPT_WEB) { if (Store.account(accId)?.loggedIn == true) s.mobile = false }
        else if (s.mobile && Store.account(accId)?.loggedIn == true) setMobile(s, false, s.account.network.url)
        still(s, true); bare(s)
        offscreen(s)
    }

    /**
     * Claude's screens here are Booper's own and only need the sign-in: out of sight its page is an empty one of the same
     * site, so that nothing is drawn and none of the site's own code runs. When it does not answer, [reload] opens the real one.
     */
    private fun bare(s: Session): Boolean {
        if (s.account.network != Network.CLAUDE_WEB || Store.account(s.account.id)?.loggedIn != true || s.activeChat != null || android.os.SystemClock.uptimeMillis() < wholeUntil) return false
        s.bare = true; s.web.loadUrl(BARE); return true
    }
    private const val BARE = "https://claude.ai/robots.txt"
    @Volatile private var wholeUntil = 0L
    /** The site did not answer the empty page: its real one is opened, and used for a while. */
    fun wholePage(accId: String) = main.post { sessions[accId]?.takeIf { it.bare }?.let { wholeUntil = android.os.SystemClock.uptimeMillis() + 30 * 60_000L; it.bare = false; it.web.loadUrl(it.account.network.url) } }

    /** A page in sight while nobody touches the screen: what only moves for show waits, and goes on with the next touch. Main thread. */
    fun calm(w: WebView, on: Boolean) = runCatching { w.evaluateJavascript(if (on) "(function(){if(document.getElementById('__calm'))return;var e=document.createElement('style');e.id='__calm';e.textContent='*,*::before,*::after{animation-play-state:paused!important}';(document.head||document.documentElement).appendChild(e)})()" else "(function(){var e=document.getElementById('__calm');if(e)e.remove()})()", null) }

    /** Nobody sees a hidden page: its animations only warm the phone. */
    private fun still(s: Session, on: Boolean) = s.web.evaluateJavascript(if (on) "(function(){if(document.getElementById('__still'))return;var e=document.createElement('style');e.id='__still';e.textContent='*,*::before,*::after{animation-duration:.01s!important;animation-iteration-count:1!important;transition-duration:.01s!important;scroll-behavior:auto!important}video{display:none!important}';document.documentElement.appendChild(e);document.querySelectorAll('video').forEach(function(v){v.pause()})})()" else "(function(){var e=document.getElementById('__still');if(e)e.remove()})()", null)

    /** Opens a URL (e.g. a Discord invite) inside the account's own web client. */
    fun openUrl(accId: String, url: String) = main.post { Store.account(accId)?.let { a ->
        val w = (sessions[accId] ?: ensure(a)).web
        if (a.network == Network.DISCORD) DiscordWeb.ready { w.loadUrl(url) } else w.loadUrl(url)
    } }
    /** Opens a path of the network's site in the account's own page. */
    fun openPage(accId: String, path: String) {
        val a = Store.account(accId) ?: return
        main.post { runCatching { ensure(a).also { it.bare = false }.web.loadUrl(a.network.url.toUri().let { it.scheme + "://" + it.host } + path) } }
    }
    /** Another page of the network, in the same sign-in: making an account, or getting one back. */
    fun openSign(accId: String, url: String) { val a = Store.account(accId) ?: return; main.post { runCatching { ensure(a).also { it.bare = false }.web.loadUrl(url) } } }
    /** What a page was just given for its sign-in outlives the app. */
    fun keepSign(accId: String) = main.post { runCatching { sessions[accId]?.let { cookies(it).flush() } } }
    /** Accounts whose page did not come at all the last time. */
    val unreached: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    fun reload(accId: String) = main.post { unreached.remove(accId); wakeWeb(45_000); sessions[accId]?.bare = false; sessions[accId]?.web?.loadUrl(sessions[accId]!!.account.network.url) }

    fun stop(accId: String) = main.post {
        sessions.remove(accId)?.web?.apply { (parent as? ViewGroup)?.removeView(this); destroy() }
    }

    fun logout(accId: String) {
        if (Store.account(accId)?.network?.kind == Kind.NATIVE) {
            Native.logout(accId)
            // Discord's page was signed in too
            if (Store.account(accId)?.network == Network.DISCORD) main.post {
                stop(accId); if (multiProfile) dropProfile(accId) else forgetCookies(accId, "https://discord.com")
            }
            return
        }
        logoutWeb(accId)
    }
    private fun logoutWeb(accId: String) = main.post {
        val s = sessions[accId]
        PageAi.drop(accId)
        // a page that was never opened since the start is signed out just as well
        if (s == null) { dropProfile(accId); return@post }
        if (multiProfile) cookies(s).removeAllCookies(null) else forgetCookies(accId, s.account.network.url)
        s.web.clearCache(true)
        s.web.evaluateJavascript("try{localStorage.clear();sessionStorage.clear();indexedDB.databases().then(d=>d.forEach(x=>indexedDB.deleteDatabase(x.name)))}catch(e){}", null)
        main.postDelayed({ stop(accId); dropProfile(accId) }, 800)
    }

    // ---------- commands
    private fun js(accId: String, code: String) = main.post { wakeWeb(); sessions[accId]?.web?.evaluateJavascript("try{$code}catch(e){console.log('[booper] '+e)}", null) }
    private fun q(s: String) = JSONObject.quote(s)

    /** Runs code in an account's own page, starting it when needed. Null: the page is not there yet. */
    fun eval(acc: Account, code: String, done: (String?) -> Unit) = main.post { runCatching { val s = ensure(acc); s.used = android.os.SystemClock.uptimeMillis(); val w = s.web; wakeWeb(90_000); w.evaluateJavascript(code) { done(it) } }.onFailure { done(null) } }
    /** Tells the open pages whether there is a connection, so that they stop trying by themselves; main thread. */
    fun online(on: Boolean) = sessions.values.forEach { runCatching { it.web.setNetworkAvailable(on) } }
    /** The hidden page of [acc] from the beginning. */
    fun home(acc: Account) = main.post { runCatching { val s = ensure(acc); wakeWeb(90_000); s.web.stopLoading(); s.web.loadUrl(acc.network.url) } }
    fun asset(name: String) = runCatching { app.assets.open(name).bufferedReader().readText() }.getOrDefault("")

    fun openChat(key: String) {
        when (kind(key)) { Kind.NATIVE -> { Native.open(key); return }; Kind.AI -> return; else -> {} }
        val acc = key.substringBefore('|'); val id = key.substringAfter('|')
        Store.account(acc)?.let { main.post { ensure(it).activeChat = key } }
        sessions[acc]?.activeChat = key
        js(acc, "__booper.open(${q(id)})")
    }
    fun closeChat(key: String) {
        if (kind(key) == Kind.NATIVE) { Native.close(key); return }
        if (kind(key) != Kind.WEB) return
        val acc = key.substringBefore('|')
        // with two panes the next chat of this account may be open already
        if (sessions[acc]?.activeChat.let { it != null && it != key }) return
        sessions[acc]?.activeChat = null; js(acc, "__booper.close()") }
    /** Every id and network of a merged chat goes back in time together. */
    fun loadMoreAll(key: String, again: Boolean = false) = Store.linked(key).forEach { if (kind(it) == Kind.NATIVE) Native.loadMore(it, again) else if (!again) loadMore(it) }
    fun loadMore(key: String) { if (kind(key) == Kind.NATIVE) Native.loadMore(key) else if (kind(key) == Kind.WEB) js(key.substringBefore('|'), "__booper.loadMore()") }
    private fun loadMoreWeb(key: String) = js(key.substringBefore('|'), "__booper.loadMore()")
    fun refresh(key: String) = js(key.substringBefore('|'), "__booper.tick(true)")

    fun send(key: String, typed: String, replyTo: String = "") {
        // links leave without the parts that say who passed them on
        val text = Clean.text(typed)
        AutoArchive.onOutgoing(key)
        when (kind(key)) { Kind.NATIVE -> { Native.send(key, text, replyTo); return }; Kind.AI -> { Ai.send(key, text); return }; else -> {} }
        // too long for the network: several messages, one after the other
        Outbox.add(key, splitText(text, Store.account(key.substringBefore('|'))?.network?.textLimit ?: 20000))
    }

    /** Puts one message into the box of the chat's page and sends it there (main thread). */
    fun sendPage(key: String, text: String) {
        val acc = key.substringBefore('|')
        Store.account(acc)?.let { ensure(it) }
        val open = sessions[acc]?.activeChat == key
        if (!open) openChat(key)
        main.postDelayed({
            // a page that is not there yet takes nothing: that is no message sent
            val a = Store.account(acc)
            if (a == null) Outbox.refused(acc) else eval(a, "window.__booper?(__booper.send(${q(text)}),'y'):''") { r -> if (r != "\"y\"") Outbox.refused(acc) }
        }, if (open) 0L else 2500L)
        if (!open) main.postDelayed({ if (!isOpen(key)) closeChat(key) }, 8000)
    }

    /** A reply typed in the notification: goes out at once and reports whether it left. */
    fun sendFromNotification(key: String, typed: String, done: (Boolean) -> Unit) {
        val text = Clean.text(typed)
        if (kind(key) == Kind.NATIVE) { Native.sendNow(key, text) { ok -> if (ok) markRead(key); main.post { done(ok) } }; return }
        // Claude's own screens send straight to its server: no page has to be woken and typed into
        val acc = key.substringBefore('|'); val at = key.substringAfter('|')
        if (Store.account(acc)?.network == Network.CLAUDE_WEB && (at.startsWith("/chat/") || at.startsWith("/code/session_"))) {
            val app = ClaudeApp.of(acc); val code = at.startsWith("/code/")
            app.scope.launch {
                val id = if (code) "cse_" + at.removePrefix("/code/session_") else at.removePrefix("/chat/").substringBefore('?').trimEnd('/')
                val ok = app.talk(id, if (code) "code" else "chat", "").reply(text)
                if (ok) markRead(key)
                main.post { done(ok) }
            }
            return
        }
        // a web page may still be starting
        main.postDelayed({ val ok = runCatching { send(key, text); markRead(key) }.isSuccess; done(ok) }, 600)
    }

    fun sendFile(key: String, name: String, mime: String, bytes: ByteArray, caption: String, wave: String = "", once: Boolean = false, replyTo: String = "") {
        if (kind(key) == Kind.NATIVE) { Native.sendMedia(key, mime, name, bytes, caption, wave, once, replyTo); return }
        val acc = key.substringBefore('|')
        val b64 = Base64.encodeToString(if (Store.hidePlace && (mime.contains("image/") || mime.contains("video/"))) PlaceFree.clean(bytes) else bytes, Base64.NO_WRAP)
        // the page sends to the chat that is open in it: open the right one first
        val now = android.os.SystemClock.uptimeMillis()
        if (sessions[acc]?.activeChat != key) { openChat(key); fileReady[acc] = now + 2500; main.postDelayed({ if (!isOpen(key)) closeChat(key) }, 7000) }
        val go = "__booper.sendFile(${q(name)},${q(mime.removePrefix("doc:"))},${q(b64)},${q(caption)})"
        val wait = (fileReady[acc] ?: 0L) - now
        if (wait <= 0) js(acc, go) else main.postDelayed({ js(acc, go) }, wait)
    }
    private val fileReady = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun react(key: String, msgId: String, emoji: String) { if (kind(key) == Kind.NATIVE) Native.react(key, msgId, emoji) else reactWeb(key, msgId, emoji) }
    private fun reactWeb(key: String, msgId: String, emoji: String) = js(key.substringBefore('|'), "__booper.react(${q(msgId)},${q(emoji)})")
    fun markRead(key: String) { if (kind(key) == Kind.NATIVE) Native.markRead(key) else if (kind(key) == Kind.WEB) markReadWeb(key) }
    private fun markReadWeb(key: String) = js(key.substringBefore('|'), "__booper.markRead(${q(key.substringAfter('|'))})")
    fun playAudio(key: String, msgId: String) = wakeWeb(10 * 60_000).let { js(key.substringBefore('|'), "__booper.play(${q(msgId)})") }
    fun call(key: String) = wakeWeb(60 * 60_000).let { js(key.substringBefore('|'), "__booper.call()") }

    // ---------- inbound from JS
    class JsBridge(private val accId: String) {
        @JavascriptInterface
        fun post(type: String, json: String) {
            runCatching { handle(accId, type, json) }.onFailure { android.util.Log.w("Booper", "bridge $type", it) }
        }
    }

    private val offCount = HashMap<String, Int>()
    fun gaveUp(id: String) = (offCount[id] ?: 0) >= 8
    /** The chats as the pages last showed them, by account; outlives the page. */
    private val known = java.util.concurrent.ConcurrentHashMap<String, Map<String, Chat>>()
    private fun handle(accId: String, type: String, json: String) {
        val acc = Store.account(accId)?.takeIf { !it.network.native } ?: return
        when (type) {
            "state" -> {
                val o = JSONObject(json)
                val li = o.optBoolean("loggedIn")
                if (li) { offCount[accId] = 0; runCatching { sessions[accId]?.let { cookies(it).flush() } } }
                // never under the hands of somebody who is signing in: a reload would throw them back to the start
                else { offCount[accId] = (offCount[accId] ?: 0) + 1; if ((offCount[accId] ?: 0) in 1..7 && (offCount[accId] ?: 0) % 2 == 0 && sessions[accId]?.visible != true) reload(accId) }
                // a single "logged out" report is often a slow page; only drop the session after 4 in a row
                val eff = if (li) true else if (acc.loggedIn && (offCount[accId] ?: 0) < 4) true else false
                if (eff != acc.loggedIn) Store.updateAccount(acc.copy(loggedIn = eff))
                if (eff || !li) Store.setStatus(accId, if (eff) L("Connected") else L(o.optString("text", "Login required")))
                o.optString("self").takeIf { it.any(Char::isLetterOrDigit) && it != acc.name && li && !acc.custom }?.let { Store.updateAccount(Store.account(accId)!!.copy(name = it)) }
            }
            "claude" -> ClaudeApp.hear(json)
            "human" -> {
                val on = JSONObject(json).optBoolean("on")
                Checks.hear(accId, on)
                if (on) Store.setStatus(accId, L("Wants to see that you are a person"))
            }
            "bell" -> JSONObject(json).let { Bell.learn(accId, it.optString("key"), it.optString("me")) }
            "ai" -> PageAi.hear(json)
            "ttSent" -> TikTokSend.hear(json)
            "diag" -> android.util.Log.d("Booper", "adapter diag $accId: ${json.take(400)}")
            // some editors only listen to a real key press
            "pressEnter" -> main.post { sessions[accId]?.web?.let { w ->
                w.requestFocus()
                w.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER))
                w.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER))
            } }
            // what a keyboard app does: the page cannot tell it from real typing
            "typeText" -> { val t = JSONObject(json).optString("text"); main.post { sessions[accId]?.web?.let { w -> w.requestFocus(); w.onCreateInputConnection(android.view.inputmethod.EditorInfo())?.commitText(t, 1) } } }
            "sendFailed" -> main.post { Outbox.refused(accId); android.widget.Toast.makeText(app, acc.network.title + ": " + L("Not sent") + JSONObject(json).optString("why").let { if (it.isBlank()) "" else " ($it)" }, android.widget.Toast.LENGTH_LONG).show() }
            "chats" -> {
                val a = JSONArray(json)
                val now = System.currentTimeMillis()
                val list = (0 until a.length()).map { i ->
                    val o = a.getJSONObject(i)
                    Chat(accId, o.getString("id"), o.optString("title"), o.optString("preview"), o.optString("time"), o.optInt("unread"),
                        o.optString("avatar").ifBlank { null }, o.optBoolean("muted"), o.optBoolean("group"), o.optLong("ts").takeIf { it > 0 } ?: (now - i))
                }.distinctBy { it.id }
                // also what the page before this one said: what came while none was open would never be told of otherwise.
                // Nothing is dropped from it, a list that is still filling up must not ring for what was there all along
                // after a fresh start the kept list stands in for it, if something is known to have come
                val prev = known[accId] ?: if ((called[accId] ?: 0L) > android.os.SystemClock.uptimeMillis()) Store.chats.value[accId].orEmpty().associateBy { it.id } else emptyMap()
                known[accId] = prev + list.associateBy { it.id }
                if (prev.isNotEmpty()) Notifier.diff(acc, prev, list)
                // web lists are virtualised: keep chats that scrolled out of the DOM
                val ids = list.map { it.id }.toHashSet()
                val names = if (acc.network == Network.REDDIT) list.map { it.title }.toHashSet() else emptySet()
                val old = Store.chats.value[accId].orEmpty().filter { it.id !in ids && it.title !in names }
                // the page sometimes has no picture for a moment, or the same one behind a new signed address
                val had = Store.chats.value[accId].orEmpty().associateBy({ it.id }, { it.avatar })
                val fresh = (list.map { c -> val o = had[c.id]; if (o != null && (c.avatar == null || (c.avatar != o && sameFile(c.avatar, o)))) c.copy(avatar = o) else c } + old).take(400)
                // where the page tells no time the order is counted from now on: that alone is no change
                val timed = (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optLong("ts") > 0 }.map { it.getString("id") }.toHashSet()
                val before = Store.chats.value[accId].orEmpty()
                val still = fresh.size == before.size && fresh.indices.all { fresh[it].id == before[it].id }
                Store.setChats(accId, if (still) fresh.mapIndexed { i, c -> if (c.id in timed) c else c.copy(order = before[i].order) } else fresh)
            }
            "messages" -> {
                val o = JSONObject(json)
                val key = "$accId|${o.getString("chat")}"
                val a = o.getJSONArray("msgs")
                val list = (0 until a.length()).map { i ->
                    val m = a.getJSONObject(i)
                    val med = m.optJSONArray("media")
                    Message(m.getString("id"), m.optBoolean("out"), m.optString("text"), m.optString("time"), m.optString("sender"),
                        if (med == null) emptyList() else (0 until med.length()).map { j ->
                            val x = med.getJSONObject(j); Media(x.optString("type", "image"), x.optString("src"), null, x.optInt("w"), x.optInt("h"), x.optString("dur"))
                        }, m.optString("react"), m.optString("quote"), m.optString("date"), m.optLong("ts"), replyId = m.optString("qid"))
                }
                main.post { Store.setMessages(key, Outbox.merged(key, list)) }
            }
            "media" -> {
                val o = JSONObject(json)
                val data = o.getString("data").substringAfter("base64,", "")
                if (data.isNotEmpty()) {
                    File(mediaDir(), o.getString("key")).writeBytes(Base64.decode(data, Base64.DEFAULT))
                    mediaVersion.value++
                }
            }
            "notify" -> {
                val o = JSONObject(json)
                Notifier.fromWeb(acc, o.optString("title"), o.optString("body"), o.optString("tag"))
            }
            "unknownChats" -> Store.setStatus(accId, L("Chat list not readable (adapter outdated)"))
        }
    }

    /** The address without host and signature: what stays the same when a server signs a picture anew. */
    fun stableUrl(u: String): String? = if (Regex("https?://[^/]*(tiktokcdn|byteimg|ibyteimg|muscdn|cdninstagram|fbcdn|licdn|whatsapp\\.net)").containsMatchIn(u)) u.substringAfter("://").substringAfter('/').substringBefore('?').substringBefore("~") else null
    private fun sameFile(a: String, b: String) = stableUrl(a).let { it != null && it == stableUrl(b) }
    fun hash(s: String): String = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    fun profileSize(accId: String): Long {
        val base = app.dataDir
        val dirs = base.listFiles()?.filter { it.name.startsWith("app_webview") } ?: emptyList()
        // Profiles live in app_webview/Default/Profiles/acc_<id> (Chromium layout) – best effort
        val prof = dirs.flatMap { d -> d.walkTopDown().maxDepth(4).filter { it.isDirectory && it.name == "acc_$accId" }.toList() }
        return prof.sumOf { dirSize(it) }
    }
    fun dirSize(f: File): Long = if (!f.exists()) 0 else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    fun webviewTotal(): Long = app.dataDir.listFiles()?.filter { it.name.startsWith("app_webview") }?.sumOf { dirSize(it) } ?: 0
    fun clearMedia() { mediaDir().deleteRecursively(); mediaVersion.value++ }
    /** Empties the parts of [cacheParts] with these names; what is needed is fetched again. */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    suspend fun clearCache(names: Set<String>) {
        val parts = cacheParts().filter { it.first in names }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            if ("Web pages" in names) {
                sessions.values.forEach { it.web.clearCache(true) }
                WebView(app).also { w -> useProfile(w, MAIL_PROFILE); w.clearCache(true); w.destroy() }
            }
            if ("Saved posts" in names) FeedCache.forget()
            if ("Saved mails" in names) MailBoxes.forget()
        }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            parts.forEach { (n, files) -> when (n) {
                "Pictures of posts and profiles" -> runCatching { coil.Coil.imageLoader(app).let { it.memoryCache?.clear(); it.diskCache?.clear() } }
                "Web pages" -> {}
                else -> files.forEach { runCatching { it.deleteRecursively() } }
            } }
        }
    }
    fun clearWebCache(accId: String) = main.post { sessions[accId]?.web?.clearCache(true) }
    fun stringsOf(a: JSONArray?) = a.strings()
}
