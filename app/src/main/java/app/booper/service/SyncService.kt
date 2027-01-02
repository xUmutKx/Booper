package app.booper.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.net.ConnectivityManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import app.booper.R
import app.booper.ui.L
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Notifier
import app.booper.engine.Rest
import app.booper.ui.MailStore
import app.booper.ui.MainActivity

/** Keeps the process (and the hidden WebViews) alive so messages arrive without Google Play Services. */
class SyncService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null
    private var notif: android.app.Notification? = null
    private val h by lazy { android.os.Handler(mainLooper) }
    private val retry = Runnable { goForeground() }

    /** specialUse has no time limit; dataSync (6 hours a day on Android 15) is the fallback when the system refuses it. */
    private fun goForeground() {
        h.removeCallbacks(retry)
        val n = notif ?: return
        // while a live location is being shared the phone may only be located in the background with this type
        val where = if (Build.VERSION.SDK_INT >= 29 && app.booper.engine.Native.sharing.isNotEmpty()) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        val types = when {
            Build.VERSION.SDK_INT >= 34 -> listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            Build.VERSION.SDK_INT >= 29 -> listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else -> listOf(0)
        }
        val ok = (if (where != 0) types.map { it or where } + types else types).any { t -> runCatching { ServiceCompat.startForeground(this, 42, n, t) }.isSuccess }
        if (!ok) h.postDelayed(retry, 5 * 60_000L)
    }

    // Android 15: the dataSync time limit was reached -> switch to the other type at once (a later restart from the background would be refused)
    override fun onTimeout(startId: Int, fgsType: Int) {
        goForeground()
    }
    override fun onTimeout(startId: Int) { goForeground() }

    /** Keeps the phone awake long enough to connect and fetch what piled up. */
    private fun stayAwake() = runCatching { wake?.acquire(60_000L) }

    override fun onCreate() {
        super.onCreate()
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "booper:sync").apply { setReferenceCounted(false) }
        // internet back (or Wi-Fi <-> mobile): connect now instead of waiting for the next retry
        netCallback = object : ConnectivityManager.NetworkCallback() {
            private var current: android.net.Network? = null
            private var lost = false; private var lostAt = 0L
            override fun onAvailable(network: android.net.Network) {
                val changed = current != null && current != network
                val back = lost; val long = back && android.os.SystemClock.elapsedRealtime() - lostAt > 3 * 60_000L
                current = network; lost = false
                // a moment later: Net has to know of it first
                h.postDelayed({ stayAwake(); Engine.startAll(); if (back || changed) Engine.reloadHidden(long) }, 500)
            }
            override fun onLost(network: android.net.Network) { lost = true; lostAt = android.os.SystemClock.elapsedRealtime() }
        }
        runCatching { getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(netCallback!!) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, Notifier.CH_SYNC)
            .setSmallIcon(R.drawable.ic_notify).setContentTitle(L("Booper is connected"))
            .setContentText(Store.accounts.value.count { it.enabled }.let { n -> "$n " + if (n == 1) L("account syncing on this device") else L("accounts syncing on this device") })
            .setOngoing(true).setSilent(true).setColor(0xFF000000.toInt()).setContentIntent(open).setPriority(NotificationCompat.PRIORITY_MIN).build()
        notif = n
        // the service stays in the foreground for as long as it runs: without that Android freezes the app within minutes,
        // unless the system holds on to the app because of its notification access
        val quiet = QuietKeep.works(this)
        if ((!quiet && !Rest.all) || intent?.getBooleanExtra("fg", false) == true) goForeground()
        if (quiet) { h.removeCallbacks(retry); ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stayAwake()
        Engine.startAll()
        Engine.wakeWeb(25_000)
        if (!Rest.all) scheduleWake(this)
        app.booper.engine.Updater.check()
        app.booper.engine.MailWatch.start()
        app.booper.engine.AutoBackup.check()
        app.booper.engine.Past.keep()
        app.booper.engine.Nudge.check()
        return if (Rest.all) START_NOT_STICKY else START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        MainActivity.sessionUnlocked = false
        // Samsung ends an app that is swiped away: it is brought back a moment later
        if (!Rest.all) { MailJob.alarm(this, soon = 60_000); runCatching { getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 30_000, wakeIntent(this)) } }
        super.onTaskRemoved(rootIntent)
    }
    override fun onDestroy() {
        h.removeCallbacks(retry)
        netCallback?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        wake?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        private fun wakeIntent(c: Context) = PendingIntent.getBroadcast(c, 4242, Intent(c, BootReceiver::class.java).setAction("app.booper.KEEPALIVE"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        /** Every 9 minutes (Android allows no less while it dozes), also while the phone dozes: starts the service again if the system killed it. */
        fun scheduleWake(c: Context) = runCatching {
            c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 9 * 60_000L, wakeIntent(c))
        }
        fun start(c: Context) {
            // a live location runs in the service also when background sync is off
            if ((!Prefs.v.backgroundSync && app.booper.engine.Native.sharing.isEmpty() && !app.booper.engine.AiQueue.busy && !app.booper.engine.ClaudeApp.sendingFiles) || Store.accounts.value.isEmpty() || Rest.noService()) return
            // only while Booper is open: a plain service does, there is nothing to hold on to afterwards
            if (Rest.all && Engine.front.value > 0 && app.booper.engine.Native.sharing.isEmpty() && !app.booper.engine.AiQueue.busy && !app.booper.engine.ClaudeApp.sendingFiles) { runCatching { c.startService(Intent(c, SyncService::class.java)) }; return }
            if (!Rest.all) scheduleWake(c)
            if (QuietKeep.works(c) && runCatching { c.startService(Intent(c, SyncService::class.java)) }.getOrNull() != null) return
            runCatching { androidx.core.content.ContextCompat.startForegroundService(c, Intent(c, SyncService::class.java).putExtra("fg", true)) }
        }
        fun stop(c: Context) {
            runCatching { c.getSystemService(AlarmManager::class.java).cancel(wakeIntent(c)) }
            c.stopService(Intent(c, SyncService::class.java))
        }
    }
}

/**
 * Work begun by a notification's button or an alarm. Android calls an app hung whose receiver is not done within ten seconds,
 * and a message may need longer: the receiver is let go in time, the phone stays awake until the work itself is done.
 */
internal class Held(c: Context, private val pr: BroadcastReceiver.PendingResult) {
    private val told = java.util.concurrent.atomic.AtomicBoolean()
    private val lock = c.applicationContext.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "booper:receiver").apply { setReferenceCounted(false); runCatching { acquire(90_000L) } }
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    private val late = Runnable { tell() }
    init { h.postDelayed(late, 6_000L) }
    private fun tell() { if (told.compareAndSet(false, true)) runCatching { pr.finish() } }
    /** The work is done. */
    fun finish() { h.removeCallbacks(late); tell(); runCatching { if (lock.isHeld) lock.release() } }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        // swiped away: nothing has to wake up for that
        if (i.action == LIVE_OFF) { app.booper.engine.AiLive.hide(i.getStringExtra("x").orEmpty()); return }
        Rest.wake()
        Engine.startAll()
        when (i.action) {
            REPLY -> {
                val key = i.getStringExtra("chat") ?: return
                val text = i.getStringExtra("emoji") ?: RemoteInput.getResultsFromIntent(i)?.getCharSequence("reply")?.toString()?.takeIf { it.isNotBlank() } ?: return
                val pr = Held(c, goAsync())
                Engine.sendFromNotification(key, text) { ok ->
                    if (ok) Notifier.answered(key, text) else Notifier.replied(key, L("Not sent") + ": " + text)
                    pr.finish()
                }
            }
            PICK -> Notifier.pick(i.getStringExtra("chat") ?: return, i.getStringExtra("set") ?: return)
            MUTE -> { val key = i.getStringExtra("chat") ?: return; Store.editMeta(key) { it.copy(muted = true) }; Notifier.cancel(key) }
            READ -> { val key = i.getStringExtra("chat") ?: return; Store.linked(key).let { l -> l.forEach { Engine.markRead(it); Notifier.cancel(it) }; Store.markSeen(l, l.all { app.booper.engine.Native.tells(it) }) } }
            DECLINE -> { val id = i.getStringExtra("x") ?: return; if (app.booper.engine.Voip.now.value?.let { it.id == id && it.step == app.booper.engine.Voip.Step.RINGING } == true) app.booper.engine.Voip.decline() else { app.booper.engine.Native.declineCall(i.getStringExtra("acc") ?: return, id); Notifier.callEnd(id) } }
            HANGUP -> app.booper.engine.Voip.hangup()
            CALL_MUTE -> app.booper.engine.Voip.mute()
            GIT_REPLY -> {
                val text = RemoteInput.getResultsFromIntent(i)?.getCharSequence("reply")?.toString()?.takeIf { it.isNotBlank() } ?: return
                val user = i.getStringExtra("user").orEmpty(); val repo = i.getStringExtra("repo") ?: return; val no = i.getIntExtra("no", 0)
                val pr = Held(c, goAsync())
                Thread {
                    val err = try {
                        // written by the account the notification was for, never by another one
                        if (app.booper.engine.GitHub.me?.user != user) L("Another GitHub account is in use now")
                        else { kotlinx.coroutines.runBlocking { app.booper.engine.GitHub.send("POST", "repos/$repo/issues/$no/comments", org.json.JSONObject().put("body", text)) }; null }
                    } catch (e: Exception) { e.message ?: "Error" }
                    Notifier.gitTalk(user, repo, no, i.getStringExtra("title").orEmpty(), i.getBooleanExtra("pull", false), L(if (err == null) "You" else "Not sent"), if (err == null) text else "$text ($err)", i.getBooleanExtra("quiet", false), true)
                    runCatching { pr.finish() }
                }.start()
            }
            MAIL_REPLY -> {
                val uid = i.getLongExtra("uid", 0); val subject = i.getStringExtra("subject").orEmpty()
                val text = RemoteInput.getResultsFromIntent(i)?.getCharSequence("reply")?.toString()?.takeIf { it.isNotBlank() } ?: return
                val pr = Held(c, goAsync())
                Thread {
                    try {
                        val a = MailStore.account(i.getStringExtra("mailAcc").orEmpty()) ?: MailStore.accounts().firstOrNull()
                        if (a != null) runCatching {
                            val s = a.open()
                            val b = try { s.connect(); s.body("INBOX", uid).also { s.flag("INBOX", uid, "Seen", true) } } finally { s.close() }
                            a.send(app.booper.engine.splitAddr(b.replyTo).second, "",
                                if (subject.startsWith("Re:", true)) subject else "Re: $subject", text, b.messageId)
                        }.onFailure { e -> android.os.Handler(android.os.Looper.getMainLooper()).post { android.widget.Toast.makeText(c, L("Not sent") + ": " + e.message, android.widget.Toast.LENGTH_LONG).show() } }
                        Notifier.mailGone("i${a?.user}:$uid")
                    } finally { runCatching { pr.finish() } }
                }.start()
            }
            MAIL_READ -> {
                val uid = i.getLongExtra("uid", 0); val pr = Held(c, goAsync())
                val a = MailStore.account(i.getStringExtra("mailAcc").orEmpty()) ?: MailStore.accounts().firstOrNull()
                Notifier.mailGone("i${a?.user}:$uid")
                if (a == null) pr.finish()
                if (a != null) Thread { try { runCatching {
                    val s = a.open()
                    try { s.connect(); s.flag("INBOX", uid, "Seen", true); if (a.page >= 0) Thread.sleep(2500) } finally { s.close() }
                } } finally { runCatching { pr.finish() } } }.start()
            }
            NUDGE_OFF -> { val key = i.getStringExtra("x") ?: return; app.booper.engine.Nudge.never(key); Notifier.nudgeGone(key) }
            REMIND -> {
                val key = i.getStringExtra("x") ?: return
                Store.editMeta(key) { it.copy(reminderAt = 0) }
                Notifier.reminder(key, Store.chat(key)?.title ?: L("Chat"))
            }
            EXPIRE -> app.booper.engine.Expire.run(i.getStringExtra("x") ?: return)
            IG_LATER -> app.booper.engine.Planned.run(i.getStringExtra("x") ?: return)
            AI_LATER -> app.booper.engine.AiQueue.run(i.getStringExtra("x") ?: return)
            SEND_LATER -> {
                val id = i.getStringExtra("x") ?: return
                val s = Store.scheduled.value.firstOrNull { it.id == id } ?: return
                if (!app.booper.engine.Later.answered(id, s.chatKey)) Engine.send(s.chatKey, s.text)
                Store.unschedule(id)
            }
        }
    }
    companion object {
        const val DECLINE = "app.booper.DECLINE"
        const val HANGUP = "app.booper.HANGUP"; const val CALL_MUTE = "app.booper.CALL_MUTE"; const val REPLY = "app.booper.REPLY"; const val PICK = "app.booper.PICK"; const val READ = "app.booper.READ"; const val MUTE = "app.booper.MUTE"
        const val MAIL_READ = "app.booper.MAIL_READ"; const val MAIL_REPLY = "app.booper.MAIL_REPLY"; const val GIT_REPLY = "app.booper.GIT_REPLY"
        const val NUDGE_OFF = "app.booper.NUDGE_OFF"; const val REMIND = "app.booper.REMIND"; const val SEND_LATER = "app.booper.SEND_LATER"; const val AI_LATER = "app.booper.AI_LATER"; const val IG_LATER = "app.booper.IG_LATER"; const val LIVE_OFF = "app.booper.LIVE_OFF"; const val EXPIRE = "app.booper.EXPIRE"
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == MailJob.LOOK) MailJob.alarm(c)
        if (Rest.all) return
        SyncService.start(c); runCatching { Engine.startAll(); app.booper.engine.Streak.tick() }
        // mail is asked for right here: the phone stays awake until the receiver says it is done
        val pending = Held(c, goAsync())
        Thread { runCatching { kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(25_000) { app.booper.engine.MailWatch.look(true) } } }; runCatching { pending.finish() } }.start()
    }
}
