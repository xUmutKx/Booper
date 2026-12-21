package app.booper.engine

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.booper.go.mobile.Mobile
import app.booper.ui.L
import app.booper.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class MailAccount(val id: String, val email: String)
data class MailItem(val uid: Long, val from: String, val fromAddr: String, val to: String, val subject: String, val date: String, val ts: Long,
                    val seen: Boolean, val msgId: String, val attach: Boolean)

/** E-mail accounts: IMAP/SMTP straight from the phone (the Go core does the talking). */
object Mail {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var ctx: Context
    val accounts = MutableStateFlow<List<MailAccount>>(emptyList())
    val mails = MutableStateFlow<Map<String, List<MailItem>>>(emptyMap())
    val state = MutableStateFlow<Map<String, String>>(emptyMap())   // "" ok, else the error
    val loading = MutableStateFlow(false)

    private fun prefs() = ctx.getSharedPreferences("booper_mail", 0)

    fun start(c: Context) {
        ctx = c.applicationContext
        accounts.value = runCatching { JSONArray(prefs().getString("accounts", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> MailAccount(o.getString("id"), o.getString("email")) } } } }.getOrDefault(emptyList())
        // cached list so the inbox shows instantly
        mails.value = accounts.value.associate { a -> a.id to runCatching { JSONArray(prefs().getString("cache_" + a.id, "[]")).let { arr -> (0 until arr.length()).map { item(arr.getJSONObject(it)) } } }.getOrDefault(emptyList()) }
        accounts.value.forEach { a -> io.launch { runCatching { Mobile.mailConnect(a.id) } } }
    }

    private fun saveAccounts() = prefs().edit().putString("accounts", JSONArray(accounts.value.map { JSONObject().put("id", it.id).put("email", it.email) }).toString()).apply()
    private fun saveCache(acc: String) = runCatching {
        prefs().edit().putString("cache_$acc", JSONArray(mails.value[acc].orEmpty().take(200).map { m ->
            JSONObject().put("uid", m.uid).put("from", m.from).put("fromAddr", m.fromAddr).put("to", m.to).put("subject", m.subject).put("date", m.date)
                .put("ts", m.ts).put("seen", m.seen).put("msgId", m.msgId).put("attach", m.attach) }).toString()).apply()
    }

    private fun item(o: JSONObject) = MailItem(o.optLong("uid"), o.optString("from"), o.optString("fromAddr"), o.optString("to"), o.optString("subject"),
        o.optString("date"), o.optLong("ts"), o.optBoolean("seen"), o.optString("msgId"), o.optBoolean("attach"))

    /** Returns null on success, else the error message. */
    suspend fun login(email: String, password: String, imap: String, smtp: String, name: String): String? = withContext(Dispatchers.IO) {
        val id = "mail_" + System.currentTimeMillis()
        runCatching { Mobile.mailLogin(id, email.trim(), password, imap, smtp, name) }.fold({
            accounts.value = accounts.value + MailAccount(id, email.trim()); saveAccounts(); null
        }, { it.message ?: "error" })
    }

    fun logout(acc: String) {
        io.launch { runCatching { Mobile.mailLogout(acc) } }
        accounts.value = accounts.value.filterNot { it.id == acc }; saveAccounts()
        mails.value = mails.value - acc; prefs().edit().remove("cache_$acc").apply()
    }

    fun refresh(acc: String) { loading.value = true; io.launch { runCatching { Mobile.mailConnect(acc) } } }
    fun older(acc: String) { val last = mails.value[acc]?.minOfOrNull { it.uid } ?: return; loading.value = true; io.launch { runCatching { Mobile.mailOlder(acc, last) } } }

    /** {text, html, attachments[{name,path}]} */
    suspend fun body(acc: String, uid: Long): JSONObject? = withContext(Dispatchers.IO) {
        runCatching { JSONObject(Mobile.mailBody(acc, uid)) }.getOrNull()?.also {
            mails.value = mails.value + (acc to mails.value[acc].orEmpty().map { m -> if (m.uid == uid) m.copy(seen = true) else m }); saveCache(acc)
        }
    }

    suspend fun send(acc: String, to: String, subject: String, body: String, inReplyTo: String): String? = withContext(Dispatchers.IO) {
        runCatching { Mobile.mailSend(acc, to, subject, body, inReplyTo) }.exceptionOrNull()?.let { it.message ?: "error" }
    }

    suspend fun delete(acc: String, uid: Long): String? = withContext(Dispatchers.IO) {
        runCatching { Mobile.mailDelete(acc, uid) }.fold({
            mails.value = mails.value + (acc to mails.value[acc].orEmpty().filterNot { it.uid == uid }); saveCache(acc); null
        }, { it.message ?: "error" })
    }

    /** Events from the core: mail_list, mail_new, mail_state. */
    fun handle(o: JSONObject) {
        val acc = o.optString("acc")
        when (o.optString("type")) {
            "mail_state" -> { state.value = state.value + (acc to if (o.optBoolean("ok")) "" else o.optString("error")); if (!o.optBoolean("ok")) loading.value = false }
            "mail_list" -> {
                val a = o.optJSONArray("mails") ?: JSONArray()
                val got = (0 until a.length()).map { item(a.getJSONObject(it)) }
                val old = mails.value[acc].orEmpty()
                val merged = if (o.optBoolean("older")) (old + got) else (got + old.filter { m -> got.none { it.uid == m.uid } && m.uid < (got.minOfOrNull { it.uid } ?: 0) })
                mails.value = mails.value + (acc to merged.distinctBy { it.uid }.sortedByDescending { it.uid })
                loading.value = false; saveCache(acc)
            }
            "mail_new" -> {
                val m = item(o.getJSONObject("mail"))
                mails.value = mails.value + (acc to (listOf(m) + mails.value[acc].orEmpty().filterNot { it.uid == m.uid }))
                saveCache(acc)
                if (!m.seen) notify(acc, m)
            }
        }
    }

    private fun notify(acc: String, m: MailItem) = runCatching {
        val email = accounts.value.firstOrNull { it.id == acc }?.email.orEmpty()
        val pi = PendingIntent.getActivity(ctx, ("mail" + m.uid).hashCode(), Intent(ctx, MainActivity::class.java).putExtra("mail", "$acc|${m.uid}")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, Notifier.CH_MSG).setSmallIcon(app.booper.R.drawable.ic_notify)
            .setContentTitle(m.from.ifBlank { m.fromAddr }).setContentText(m.subject.ifBlank { L("(no subject)") })
            .setSubText(email).setStyle(NotificationCompat.BigTextStyle().bigText(m.subject))
            .setCategory(NotificationCompat.CATEGORY_EMAIL).setAutoCancel(true).setContentIntent(pi).setGroup("mail_$acc").build()
        NotificationManagerCompat.from(ctx).notify(("mail$acc" + m.uid).hashCode(), n)
    }
}
