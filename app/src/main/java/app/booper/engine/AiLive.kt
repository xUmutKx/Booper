package app.booper.engine

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.booper.R
import app.booper.data.Extra
import app.booper.data.Network
import app.booper.data.Store
import app.booper.service.ActionReceiver
import app.booper.ui.L
import app.booper.ui.aiLabel
import app.booper.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** An assistant at work stands in the bar at the top of the screen (Android 16's live notifications; an ordinary silent one before) until it is done. */
object AiLive {
    /** One conversation at work. [key]: as its chat is named in the inbox. */
    class Now(val key: String, val title: String, val step: String, val since: Long)
    private const val TAG = "ailive"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    /** What stands there and what it says. */
    private val drawn = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** Swiped away: stays away until that answer is done. */
    private val hidden = java.util.Collections.synchronizedSet(HashSet<String>())

    var on: Boolean get() = Extra.flag("ai_live", false); set(v) { Extra.set("ai_live", v); if (v) poke() }
    /** What it does at the moment is written there too. */
    var steps: Boolean get() = Extra.flag("ai_live_steps", true); set(v) { Extra.set("ai_live_steps", v) }

    /** The colour of the notification and of its chip; 0: the system's. */
    var color: Long get() = Extra.text("ai_live_color").toLongOrNull() ?: 0L; set(v) { Extra.put("ai_live_color", if (v == 0L) "" else v.toString()); drawn.keys.toList().forEach { drawn[it] = "" } }

    /** null: this Android has no live notifications. */
    fun allowed(c: Context): Boolean? = if (Build.VERSION.SDK_INT < 36) null else runCatching {
        val nm = c.getSystemService(android.app.NotificationManager::class.java)
        nm.javaClass.getMethod("canPostPromotedNotifications").invoke(nm) as Boolean }.getOrNull()
    fun settings(c: Context) {
        val live = Intent("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS").putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, c.packageName)
        runCatching { c.startActivity(live) }.onFailure { runCatching { c.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, c.packageName)) } }
    }

    fun hide(key: String) { hidden += key }
    /** Something was sent or is being worked on. */
    @Synchronized fun poke() {
        if (job?.isActive == true || !on) return
        job = scope.launch {
            var calm = 0
            while (calm < 4) { val n = runCatching { look() }.getOrDefault(0); if (n > 0) calm = 0 else calm++; delay(2_000) }
        }
    }

    private fun look(): Int {
        val all = if (!on) emptyList() else Store.accounts.value.filter { it.enabled && it.loggedIn }.flatMap { a -> when (a.network) {
            Network.CLAUDE_WEB -> ClaudeApp.of(a.id).atWork()
            Network.CHATGPT_WEB, Network.GEMINI_WEB -> PageAi.of(a.id).atWork()
            else -> emptyList() } }.distinctBy { it.key }
        val keys = all.map { it.key }.toSet()
        hidden.retainAll(keys)
        val nm = NotificationManagerCompat.from(Engine.appContext())
        val show = all.filter { it.key !in hidden }.take(4)
        (drawn.keys - show.map { it.key }.toSet()).forEach { nm.cancel(TAG, it.hashCode()); drawn -= it }
        for (x in show) {
            val step = if (steps) x.step.lineSequence().firstOrNull().orEmpty().take(160) else ""
            val says = x.title + "\n" + step
            if (drawn[x.key] == says) continue
            runCatching { nm.notify(TAG, x.key.hashCode(), build(x, step)); drawn[x.key] = says }
        }
        return all.size
    }

    private fun build(x: Now, step: String): android.app.Notification {
        val app = Engine.appContext(); val id = x.key.hashCode()
        val f = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(app, id + 21, Intent(app, MainActivity::class.java).putExtra("chat", x.key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), f)
        val gone = PendingIntent.getBroadcast(app, id + 22, Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.LIVE_OFF).putExtra("x", x.key), f)
        return NotificationCompat.Builder(app, Notifier.CH_LIVE).setSmallIcon(R.drawable.ic_notify).setContentTitle(x.title.ifBlank { L("Assistant") })
            .setContentText(step.ifBlank { L("Working…") }).setOngoing(true).setSilent(true).setOnlyAlertOnce(true).setContentIntent(open).setDeleteIntent(gone)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS).setProgress(0, 0, true)
            // no clock: only the sign stands there until the answer is
            .setShowWhen(false).setSubText(aiLabel(x.key.substringBefore('|')))
            .apply { this@AiLive.color.let { if (it != 0L) setColor(it.toInt() or 0xFF000000.toInt()) } }
            // nothing stays standing when Booper is ended meanwhile
            .setTimeoutAfter(3 * 3600_000L)
            .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) }).build()
    }
}
