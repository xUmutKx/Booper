package app.booper.service

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import app.booper.engine.Native
import app.booper.engine.Rest

/**
 * Keeps Booper connected without a foreground service, so Android does not list it under "active apps" and shows no
 * notification. The system itself holds on to an app that has notification access. Booper does not read notifications:
 * the manifest switches all kinds of them off for this service, and there is no code here that would look at one.
 */
class QuietKeep : NotificationListenerService() {
    override fun onListenerConnected() { if (Rest.all) { runCatching { requestUnbind() }; return }; me = this; connected = true; SyncService.start(this) }
    override fun onListenerDisconnected() {
        connected = false; me = null
        if (Rest.all) return
        // back to the visible way until the system connects again
        SyncService.start(this)
        if (allowed(this)) runCatching { requestRebind(ComponentName(this, QuietKeep::class.java)) }
    }
    override fun onDestroy() { connected = false; me = null; super.onDestroy() }

    companion object {
        @Volatile var connected = false
        @Volatile private var me: QuietKeep? = null
        /** The system lets go of Booper when nothing is to run in the background, and holds on to it again otherwise. */
        fun fit(c: Context) { runCatching { if (Rest.all) me?.requestUnbind() else if (!connected && allowed(c)) requestRebind(ComponentName(c, QuietKeep::class.java)) } }
        fun allowed(c: Context): Boolean = if (Build.VERSION.SDK_INT >= 27) c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(ComponentName(c, QuietKeep::class.java))
            else c.packageName in androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(c)
        /** Without the battery exception Android stops a plain service after a minute; a live location needs the visible kind. */
        fun works(c: Context): Boolean = connected && Native.sharing.isEmpty() && c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
    }
}
