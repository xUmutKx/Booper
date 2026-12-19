package app.booper.engine

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import app.booper.R
import app.booper.data.Account
import app.booper.data.Chat
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.service.ActionReceiver
import app.booper.ui.MainActivity
import java.util.Locale

object Notifier {
    private lateinit var app: Context
    private var tts: TextToSpeech? = null
    const val CH_MSG = "messages"
    const val CH_KEY = "keywords"
    const val CH_SYNC = "sync"
    const val CH_REM = "reminders"

    fun init(c: Context) {
        app = c.applicationContext
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_MSG, "Mesajlar", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_KEY, "Anahtar kelimeler / Önemli", NotificationManager.IMPORTANCE_HIGH).apply { setBypassDnd(true) })
        nm.createNotificationChannel(NotificationChannel(CH_REM, "Hatırlatıcılar", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_SYNC, "Arka plan bağlantısı", NotificationManager.IMPORTANCE_MIN))
    }

    private fun canPost() = Prefs.v.notifications && NotificationManagerCompat.from(app).areNotificationsEnabled()

    /** Called with every chat-list snapshot: unread counter going up == new message. */
    fun diff(acc: Account, prev: Map<String, Chat>, now: List<Chat>) {
        for (c in now) {
            val p = prev[c.id]
            val newer = (p == null && c.unread > 0) || (p != null && c.unread > p.unread) ||
                (p != null && c.unread > 0 && c.preview != p.preview)
            if (newer) message(acc, c)
        }
    }

    private val recentWeb = HashMap<String, Long>()
    fun fromWeb(acc: Account, title: String, body: String, tag: String) {
        // Web notifications are used only when the list diff can't see the chat (e.g. list not rendered).
        val chat = Store.chats.value[acc.id]?.firstOrNull { it.title == title }
        if (chat != null) return
        val k = "$title|$body"; val t = System.currentTimeMillis()
        if ((recentWeb[k] ?: 0) > t - 5000) return
        recentWeb[k] = t
        message(acc, Chat(acc.id, "web:" + title, title, body))
    }

    private fun message(acc: Account, c: Chat) {
        val m = Store.meta(c.key)
        if (Engine.visibleChat == c.key) return
        if (m.muted || c.mutedRemote || m.hidden) return
        if (m.snoozeUntil > System.currentTimeMillis()) return
        if (!canPost()) return
        val s = Prefs.v
        val kws = s.keywords.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val hit = kws.any { c.preview.contains(it, true) || c.title.contains(it, true) }
        val body = when {
            m.locked || s.obscureAll || m.obscure -> "Yeni mesaj"
            !s.notifPreview -> "Yeni mesaj"
            else -> c.preview
        }
        val id = c.key.hashCode()
        val open = PendingIntent.getActivity(app, id, Intent(app, MainActivity::class.java).putExtra("chat", c.key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val replyPi = PendingIntent.getBroadcast(app, id, Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.REPLY).putExtra("chat", c.key),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val readPi = PendingIntent.getBroadcast(app, id + 1, Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.READ).putExtra("chat", c.key),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(app, if (hit || (s.bypassDnd && s.showBypassDnd)) CH_KEY else CH_MSG)
            .setSmallIcon(R.drawable.fg_mono)
            .setContentTitle(if (m.locked) acc.network.title else c.title)
            .setContentText(body)
            .setSubText(acc.name)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setColor(acc.network.color.toInt())
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setGroup(acc.id)
            .addAction(NotificationCompat.Action.Builder(0, "Yanıtla", replyPi)
                .addRemoteInput(RemoteInput.Builder("reply").setLabel("Mesaj").build()).setAllowGeneratedReplies(true).build())
            .addAction(0, "Okundu", readPi)
            .build()
        runCatching { NotificationManagerCompat.from(app).notify(id, n) }
        if (s.noisyMode && !m.locked) speak("${c.title}: ${if (s.obscureAll || m.obscure) "yeni mesaj" else c.preview}")
    }

    fun cancel(key: String) = NotificationManagerCompat.from(app).cancel(key.hashCode())

    fun speak(text: String) {
        val t = tts
        if (t == null) {
            var created: TextToSpeech? = null
            created = TextToSpeech(app) { st -> if (st == TextToSpeech.SUCCESS) { created?.language = Locale.getDefault(); created?.speak(text, TextToSpeech.QUEUE_ADD, null, "b") } }
            tts = created
        } else t.speak(text, TextToSpeech.QUEUE_ADD, null, "b")
    }

    fun reminder(key: String, title: String) {
        if (!canPost()) return
        val open = PendingIntent.getActivity(app, key.hashCode() + 7, Intent(app, MainActivity::class.java).putExtra("chat", key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(app, CH_REM).setSmallIcon(R.drawable.fg_mono).setContentTitle("Hatırlatıcı: $title")
            .setContentText("Bu sohbete dönmeyi hatırla").setAutoCancel(true).setContentIntent(open).build()
        runCatching { NotificationManagerCompat.from(app).notify(key.hashCode() + 7, n) }
    }

    // ---------- alarms (reminders, snooze end, send later)
    fun alarm(at: Long, action: String, extra: String, reqCode: Int) {
        val am = app.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(app, reqCode, Intent(app, ActionReceiver::class.java).setAction(action).putExtra("x", extra),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
}
