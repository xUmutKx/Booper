package app.booper.service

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
        val n = NotificationCompat.Builder(this, Notifier.CH_TALK).setSmallIcon(R.drawable.ic_notify).setContentTitle(l?.name ?: "Booper").setContentText(L("In a call"))
            .setCategory(NotificationCompat.CATEGORY_CALL).setOngoing(true).setSilent(true).setContentIntent(open).addAction(0, L("Hang up"), end).build()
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
        fun show(c: Context) { runCatching { androidx.core.content.ContextCompat.startForegroundService(c, Intent(c, CallService::class.java)) }.onFailure { android.util.Log.w("Booper", "call service", it) } }
    }
}
