package app.booper.service

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.booper.data.Network
import app.booper.engine.Bell

/**
 * The official app of a network is told of a message at once. Where the person has it installed and wants this, its
 * notification is the sign for Booper to look. Only which app it is from is used, and whether it is a message: its title and
 * text are not touched. Off, and unknown to Android, until it is switched on; [QuietKeep] is another service and stays blind.
 */
class AppBell : NotificationListenerService() {
    override fun onListenerConnected() { connected = true }
    override fun onListenerDisconnected() { connected = false }
    override fun onDestroy() { connected = false; super.onDestroy() }
    override fun onNotificationPosted(n: StatusBarNotification?) {
        n ?: return
        if (n.packageName == packageName || n.isOngoing) return
        if (n.packageName == "com.google.android.gm") { Bell.mail(); return }
        val net = network(n.packageName) ?: return
        Bell.outside(net, n.notification?.category == Notification.CATEGORY_MESSAGE)
    }

    companion object {
        @Volatile var connected = false
        private fun network(p: String): Network? = when {
            p.startsWith("com.anthropic.") -> Network.CLAUDE_WEB
            p == "com.zhiliaoapp.musically" || p == "com.ss.android.ugc.trill" -> Network.TIKTOK
            p == "com.facebook.orca" -> Network.MESSENGER
            p == "com.twitter.android" -> Network.TWITTER
            p == "com.reddit.frontpage" -> Network.REDDIT
            p == "com.Slack" -> Network.SLACK
            p == "com.linkedin.android" -> Network.LINKEDIN
            p == "com.google.android.apps.messaging" -> Network.GMESSAGES
            else -> null
        }
        private fun me(c: Context) = ComponentName(c, AppBell::class.java)
        fun allowed(c: Context): Boolean = Build.VERSION.SDK_INT >= 27 && c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(me(c))
        /** Makes the service known to Android, so that it stands in the list where access is given; or takes it out again. */
        fun offer(c: Context, on: Boolean) = c.packageManager.setComponentEnabledSetting(me(c), if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
    }
}
