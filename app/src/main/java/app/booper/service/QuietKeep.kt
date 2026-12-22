package app.booper.service

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import app.booper.engine.Native

/**
 * Keeps Booper connected without a foreground service, so Android does not list it under "active apps" and shows no
 * notification. The system itself holds on to an app that has notification access. Booper does not read notifications:
 * the manifest switches all kinds of them off for this service, and there is no code here that would look at one.
 */
class QuietKeep : NotificationListenerService() {
    override fun onListenerConnected() { connected = true; SyncService.start(this) }
    override fun onListenerDisconnected() {
        connected = false
        // back to the visible way until the system connects again
        SyncService.start(this)
        if (allowed(this)) runCatching { requestRebind(ComponentName(this, QuietKeep::class.java)) }
    }
    override fun onDestroy() { connected = false; super.onDestroy() }

    companion object {
        @Volatile var connected = false
        fun allowed(c: Context): Boolean = if (Build.VERSION.SDK_INT >= 27) c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(ComponentName(c, QuietKeep::class.java))
            else c.packageName in androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(c)
        /** Without the battery exception Android stops a plain service after a minute; a live location needs the visible kind. */
        fun works(c: Context): Boolean = connected && Native.sharing.isEmpty() && c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
    }
}
