package app.booper.service

import androidx.core.graphics.drawable.IconCompat
import androidx.core.app.Person
import android.os.Bundle
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.booper.R
import app.booper.engine.Notifier
import app.booper.engine.Voip
import app.booper.ui.CallActivity
import app.booper.ui.L

/** Keeps the microphone (and camera) going while a call runs and the screen shows something else. */
class CallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val l = Voip.now.value
        val open = PendingIntent.getActivity(this, 43, Intent(this, CallActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val end = PendingIntent.getBroadcast(this, 43, Intent(this, ActionReceiver::class.java).setAction(ActionReceiver.HANGUP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val who = l?.name?.ifBlank { null } ?: "Booper"
        val face = l?.let { runCatching { Notifier.face(if (it.avatar == null) "" else it.key, it.avatar, who) }.getOrNull() }
        // a picture from the net cannot be read here: it comes a moment later
        if (l?.avatar?.startsWith("http") == true && looked != l.avatar) { looked = l.avatar; Thread { runCatching { Notifier.face(l.key, l.avatar, who) }; if (Voip.now.value?.key == l.key && Voip.busy()) show(applicationContext) }.start() }
        val live = l?.step == Voip.Step.ACTIVE && l.since > 0
        // the bar at the top and the notification count along; tapping leads back into the call
        val n = NotificationCompat.Builder(this, Notifier.CH_TALK).setSmallIcon(R.drawable.ic_net_whatsapp).setContentTitle(who)
            .setContentText(l?.let { Voip.words(it) } ?: L("In a call")).setLargeIcon(face)
            .setCategory(NotificationCompat.CATEGORY_CALL).setOngoing(true).setSilent(true).setContentIntent(open)
            .setWhen(if (live) l!!.since else System.currentTimeMillis()).setShowWhen(live).setUsesChronometer(live)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) }) // the live chip of Android 16
            .setStyle(NotificationCompat.CallStyle.forOngoingCall(Person.Builder().setName(who).setImportant(true).apply { if (face != null) setIcon(IconCompat.createWithBitmap(face)) }.build(), end).setIsVideo(l?.video == true)).build()
        fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        var type = 0
        if (Build.VERSION.SDK_INT >= 30) {
            if (has(android.Manifest.permission.RECORD_AUDIO)) type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (l?.camera == true && has(android.Manifest.permission.CAMERA)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        }
        runCatching { ServiceCompat.startForeground(this, 43, n, type) }.onFailure { android.util.Log.w("Booper", "call service", it) }
        if (l == null || l.step == Voip.Step.ENDED) stopSelf()
        return START_NOT_STICKY
    }
    companion object {
        @Volatile private var looked: String? = null
        fun show(c: Context) { runCatching { androidx.core.content.ContextCompat.startForegroundService(c, Intent(c, CallService::class.java)) }.onFailure { android.util.Log.w("Booper", "call service", it) } }
    }
}
