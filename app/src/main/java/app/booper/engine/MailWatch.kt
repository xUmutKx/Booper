package app.booper.engine

import android.text.Html
import app.booper.data.Prefs
import app.booper.ui.MAIL_PROFILE
import app.booper.ui.MailStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Looks for new mail every few minutes while the background connection runs, and shows a notification for it. */
object MailWatch {
    private const val EVERY = 3 * 60_000L
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null
    @Volatile private var last = 0L
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    var enabled: Boolean get() = sp().getBoolean("mailNotify", true); set(v) { sp().edit().putBoolean("mailNotify", v).apply() }

    /** Called whenever the service starts or the phone wakes it. */
    @Synchronized fun start() {
        if (loop?.isActive != true) loop = io.launch { while (isActive) { look(); delay(EVERY) } }
        else io.launch { look() }
    }

    private suspend fun look() {
        val now = System.currentTimeMillis()
        synchronized(this) {
            if (!enabled || !Prefs.v.backgroundSync || now - last in 0 until EVERY - 20_000) return
            last = now
        }
        val accounts = MailStore.accounts()
        accounts.forEach { runCatching { imap(it) } }
        if (accounts.isEmpty() && "mail.google.com" in MailStore.web) runCatching { gmail() }
    }

    /** The newest number already dealt with; null the first time, when nothing may ring yet. */
    private fun mark(who: String): Long? = sp().getString("mailMark_$who", null)?.toLongOrNull()
        ?: sp().getString("mailMark", "").orEmpty().takeIf { it.startsWith("$who ") }?.substringAfterLast(' ')?.toLongOrNull()
    private fun mark(who: String, v: Long) = sp().edit().putString("mailMark_$who", "$v").apply()

    private fun imap(a: MailStore.Account) {
        // its own connection: the open mail screen keeps using the shared one
        val s = ImapSession(a.imap, a.user, a.pass)
        val heads = try { s.connect(); s.page("INBOX", 0, 20).first } finally { s.close() }
        val who = a.user + "@" + a.imap
        val top = heads.maxOfOrNull { it.uid } ?: 0L
        val seen = mark(who)
        // a lower number than before means that the server numbered its mails anew, or the newest ones are gone
        if (seen != null && top > seen) heads.filter { it.unread && it.uid > seen }.sortedBy { it.uid }.takeLast(8)
            .forEach { Notifier.mail("i${a.user}:${it.uid}", it.from, it.subject, it.snippet, it.uid, it.date, a.user) }
        heads.filter { !it.unread }.forEach { Notifier.mailGone("i${a.user}:${it.uid}") }
        if (seen == null || top != seen) mark(who, top)
    }

    /** Gmail's own list of unread mails, read with the sign-in of the mail page. */
    private suspend fun gmail() {
        val url = "https://mail.google.com/mail/u/0/feed/atom"
        val cookie = withContext(Dispatchers.Main) { Engine.cookies(MAIL_PROFILE).getCookie(url) } ?: return
        val cn = URL(url).openConnection() as HttpURLConnection
        cn.connectTimeout = 12_000; cn.readTimeout = 15_000; cn.instanceFollowRedirects = false
        cn.setRequestProperty("Cookie", cookie); cn.setRequestProperty("User-Agent", Engine.MOBILE_UA)
        val xml = try { if (cn.responseCode != 200) return; cn.inputStream.bufferedReader().readText() } finally { cn.disconnect() }
        if ("<feed" !in xml) return
        fun tag(s: String, n: String) = Regex("<$n>(.*?)</$n>", RegexOption.DOT_MATCHES_ALL).find(s)?.groupValues?.get(1)?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }.orEmpty()
        val list = Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { it.groupValues[1] }
            .mapNotNull { e -> tag(e, "id").substringAfterLast(':').toLongOrNull()?.let { it to e } }.sortedBy { it.first }.toList()
        val who = "gmail"
        val seen = mark(who)
        if (seen != null) list.filter { it.first > seen }.takeLast(8).forEach { (id, e) ->
            Notifier.mail("g$id", tag(e.substringAfter("<author>", ""), "name"), tag(e, "title"), tag(e, "summary"), 0, 0)
        }
        mark(who, maxOf(seen ?: 0L, list.lastOrNull()?.first ?: 0L))
    }
}
