package app.booper.engine

import android.text.Html
import app.booper.data.Prefs
import app.booper.ui.MailBoxes
import app.booper.ui.MailStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Looks for new mail every few minutes while the background connection runs, and shows a notification for it. */
object MailWatch {
    /** Minutes between two looks; 0: every one while the chats are connected. */
    var minutes: Int get() = sp().getInt("mailEvery", 0); set(v) { sp().edit().putInt("mailEvery", v).apply() }
    private val every get() = if (minutes > 0) minutes * 60_000L else 60_000L
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null
    @Volatile private var last = 0L
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    var enabled: Boolean get() = sp().getBoolean("mailNotify", true); set(v) { sp().edit().putBoolean("mailNotify", v).apply() }

    /** Called whenever the service starts or the phone wakes it. */
    @Synchronized fun start() {
        if (loop?.isActive != true) loop = io.launch {
            while (isActive) {
                Rest.until(Rest.MAIL)
                look()
                if (Engine.front.value > 0) delay(20_000) else withTimeoutOrNull(every) { Engine.front.first { it > 0 } }
            }
        }
        else io.launch { look() }
    }

    /** [woken]: by Android's own timer, which keeps the pause itself. */
    suspend fun look(woken: Boolean = false) {
        val now = System.currentTimeMillis()
        synchronized(this) {
            val pause = if (Engine.front.value > 0) 15_000L else every - 15_000
            if (!enabled || !Net.on || !Rest.may(Rest.MAIL) || (!woken && !Prefs.v.backgroundSync) || now - last in 0 until (if (woken) every / 2 else pause)) return
            last = now
        }
        val accounts = MailStore.accounts()
        listen(accounts)
        // side by side, each for a while at most: one server that does not answer holds up nobody else's mail
        kotlinx.coroutines.coroutineScope { accounts.forEach { a -> launch(Dispatchers.IO) { runCatching { withTimeoutOrNull(45_000) { if (a.page >= 0) gmail(a.page, a.user) else imap(a) } } } } }
        if (accounts.isEmpty()) runCatching { gmail(0, "") }
    }

    /** The newest number already dealt with; null the first time, when nothing may ring yet. */
    private fun mark(who: String): Long? = sp().getString("mailMark_$who", null)?.toLongOrNull()
        ?: sp().getString("mailMark", "").orEmpty().takeIf { it.startsWith("$who ") }?.substringAfterLast(' ')?.toLongOrNull()
    private fun mark(who: String, v: Long) = sp().edit().putString("mailMark_$who", "$v").apply()

    private val imapAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Mail servers that say by themselves when a mail comes: one quiet line each instead of a sign-in every few minutes. */
    private val lines = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private val open = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    /** Servers that cannot do it: asked now and then as before. */
    private val mute: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** Not where a pause of the person's own choice is set: that one is kept to. */
    private fun listening() = enabled && minutes == 0 && (Prefs.v.backgroundSync || Engine.front.value > 0) && Rest.may(Rest.MAIL)
    @Synchronized private fun listen(accounts: List<MailStore.Account>) {
        if (!listening()) return
        accounts.filter { it.page < 0 && it.pass.isNotBlank() && it.imap !in mute }.forEach { a -> val k = a.user + a.imap + a.pass.hashCode(); if (lines[k]?.isActive != true) lines[k] = io.launch { wait(a) } }
    }
    private suspend fun wait(a: MailStore.Account) {
        var pause = 30_000L
        while (listening() && MailStore.account(a.user) == a) {
            val s = ImapSession(a.imap, a.user, a.pass)
            try {
                s.connect(); runCatching { imap(a, true) }
                while (listening() && MailStore.account(a.user) == a) {
                    open[a.user] = true
                    // short enough that the network on the way does not forget the line
                    val news = s.idle(9 * 60_000) ?: return mute.add(a.imap).let { }
                    pause = 30_000L
                    if (news) imap(a, true)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { if (e.message.orEmpty().startsWith("Login failed")) pause = 30 * 60_000L }
            finally { open.remove(a.user); s.close() }
            delay(pause); pause = (pause * 2).coerceAtMost(30 * 60_000L)
        }
    }
    private fun imap(a: MailStore.Account, told: Boolean = false) {
        // a sign-in each time: mail servers do not like that every few seconds
        val now = System.currentTimeMillis()
        if (!told && now - (imapAt[a.user] ?: 0L) < if (open[a.user] == true) 10 * 60_000 else if (Engine.front.value > 0) 25_000 else 150_000) return
        imapAt[a.user] = now
        // its own connection: the open mail screen keeps using the shared one
        val s = ImapSession(a.imap, a.user, a.pass)
        val heads = try { s.connect(); s.page("INBOX", 0, 20).first } finally { s.close() }
        MailBoxes.found(a.user, heads, false)
        val who = a.user + "@" + a.imap
        val top = heads.maxOfOrNull { it.uid } ?: 0L
        val seen = mark(who)
        // a lower number than before means that the server numbered its mails anew, or the newest ones are gone
        if (seen != null && top > seen) heads.filter { it.unread && it.uid > seen }.sortedBy { it.uid }.takeLast(8)
            .forEach { Notifier.mail("i${a.user}:${it.uid}", it.from, it.subject, it.snippet, it.uid, it.date, a.user) }
        heads.filter { !it.unread }.forEach { Notifier.mailGone("i${a.user}:${it.uid}") }
        if (seen == null || top != seen) mark(who, top)
    }

    private fun tag(s: String, n: String) = Regex("<$n>(.*?)</$n>", RegexOption.DOT_MATCHES_ALL).find(s)?.groupValues?.get(1)?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }.orEmpty()
    private fun entries(feed: GmailPage.Companion.Unread) = feed.entries.mapNotNull { e ->
        (Regex("message_id=([0-9a-f]+)").find(e)?.groupValues?.get(1)?.toLongOrNull(16) ?: tag(e, "id").substringAfterLast(':').toLongOrNull())?.let { it to e }
    }.sortedBy { it.first }
    /** The unread mails of Gmail's list as the app knows mails. */
    fun heads(feed: GmailPage.Companion.Unread): List<MailHead> = entries(feed).map { (id, e) ->
        val by = e.substringAfter("<author>", "")
        MailHead(id, tag(by, "name").ifBlank { tag(by, "email") }, tag(by, "email"), "", tag(e, "title").ifBlank { "(no subject)" }, runCatching { java.time.Instant.parse(tag(e, "issued")).toEpochMilli() }.getOrDefault(0L), true, false, tag(e, "summary"))
    }.filter { it.date > 0 }

    /** Gmail's own list of unread mails, read with the sign-in of the mail page. */
    private suspend fun gmail(n: Int, user: String) {
        val feed = GmailPage.unread(n) ?: return
        // the places move when an account signs out: never tell about one account's mail under the name of another
        if (user.isNotBlank() && !feed.user.equals(user, true)) { MailStore.adopt(false); return }
        val list = entries(feed)
        if (user.isNotBlank()) MailBoxes.found(user, heads(feed), feed.entries.size < 20)
        val who = "gmail:" + feed.user
        val seen = mark(who)
        if (seen != null) list.filter { it.first > seen }.takeLast(8).forEach { (id, e) ->
            val at = runCatching { java.time.Instant.parse(tag(e, "issued")).toEpochMilli() }.getOrDefault(0L)
            Notifier.mail("i${feed.user}:$id", tag(e.substringAfter("<author>", ""), "name"), tag(e, "title"), tag(e, "summary"), if (user.isBlank()) 0 else id, at, user)
        }
        mark(who, maxOf(seen ?: 0L, list.lastOrNull()?.first ?: 0L))
    }
}
