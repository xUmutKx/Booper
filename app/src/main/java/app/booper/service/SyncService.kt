package app.booper.service

import android.app.PendingIntent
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
import app.booper.ui.MainActivity

/** Keeps the process (and the hidden WebViews) alive so messages arrive without Google Play Services. */
class SyncService : Service() {
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null
    private var notif: android.app.Notification? = null
    private val h by lazy { android.os.Handler(mainLooper) }
    private val retry = Runnable { goForeground() }

    /** specialUse has no 6-hour cap (dataSync does on Android 15). If the system still refuses, keep running and retry every 5 minutes instead of stopping. */
    private fun goForeground() {
        h.removeCallbacks(retry)
        val n = notif ?: return
        val type = when { Build.VERSION.SDK_INT >= 34 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE; Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC; else -> 0 }
        val ok = runCatching { ServiceCompat.startForeground(this, 42, n, type) }.isSuccess
        if (!ok) h.postDelayed(retry, 5 * 60_000L)
    }

    // Android 15: the foreground time limit was reached -> drop and immediately start again
    override fun onTimeout(startId: Int, fgsType: Int) {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        h.postDelayed({ goForeground() }, 1000)
    }
    override fun onTimeout(startId: Int) { onTimeout(startId, 0) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, Notifier.CH_SYNC)
            .setSmallIcon(R.drawable.ic_notify).setContentTitle(L("Booper is connected"))
            .setContentText(Store.accounts.value.count { it.enabled }.let { n -> "$n " + if (n == 1) L("account syncing on this device") else L("accounts syncing on this device") })
            .setOngoing(true).setSilent(true).setColor(0xFF000000.toInt()).setContentIntent(open).setPriority(NotificationCompat.PRIORITY_MIN).build()
        notif = n
        goForeground()
        if (wake == null) wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "booper:sync")
        Engine.startAll()
        if (!Prefs.v.persistentSyncNotif) android.os.Handler(mainLooper).postDelayed({
            runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        }, 1200)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) { MainActivity.sessionUnlocked = false; super.onTaskRemoved(rootIntent) }
    override fun onDestroy() { h.removeCallbacks(retry); wake?.let { if (it.isHeld) it.release() }; super.onDestroy() }

    companion object {
        fun start(c: Context) {
            if (!Prefs.v.backgroundSync || Store.accounts.value.isEmpty()) return
            runCatching { androidx.core.content.ContextCompat.startForegroundService(c, Intent(c, SyncService::class.java)) }
        }
        fun stop(c: Context) = c.stopService(Intent(c, SyncService::class.java))
    }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Engine.startAll()
        when (i.action) {
            REPLY -> {
                val key = i.getStringExtra("chat") ?: return
                val text = RemoteInput.getResultsFromIntent(i)?.getCharSequence("reply")?.toString()?.takeIf { it.isNotBlank() } ?: return
                val pr = goAsync()
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    runCatching { Engine.send(key, text); Engine.markRead(key) }
                    Notifier.replied(key, text); pr.finish()
                }, 600)
            }
            MUTE -> { val key = i.getStringExtra("chat") ?: return; Store.editMeta(key) { it.copy(muted = true) }; Notifier.cancel(key) }
            READ -> { val key = i.getStringExtra("chat") ?: return; Engine.markRead(key); Notifier.cancel(key) }
            REMIND -> {
                val key = i.getStringExtra("x") ?: return
                Store.editMeta(key) { it.copy(reminderAt = 0) }
                Notifier.reminder(key, Store.chat(key)?.title ?: L("Chat"))
            }
            SEND_LATER -> {
                val id = i.getStringExtra("x") ?: return
                val s = Store.scheduled.value.firstOrNull { it.id == id } ?: return
                Engine.send(s.chatKey, s.text); Store.unschedule(id)
            }
        }
    }
    companion object {
        const val REPLY = "app.booper.REPLY"; const val READ = "app.booper.READ"; const val MUTE = "app.booper.MUTE"
        const val REMIND = "app.booper.REMIND"; const val SEND_LATER = "app.booper.SEND_LATER"
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { SyncService.start(c) }
}
