package app.booper.engine

import app.booper.data.Store

/**
 * TikTok streak keeper: for chats where the user picked a streak message, sends it once a day
 * (after noon) if nothing was sent to that chat yet today, so the streak doesn't break.
 */
object Streaks {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var started = false
    private fun today() = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    fun start() {
        if (started) return; started = true
        main.postDelayed(object : Runnable { override fun run() { runCatching { check() }; main.postDelayed(this, 15 * 60_000L) } }, 60_000L)
    }

    fun check() {
        val day = today()
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (hour < 12) return
        val dayStart = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis
        Store.meta.value.filter { (_, m) -> m.streakMsg.isNotBlank() && m.streakDay != day }.forEach { (key, m) ->
            val acc = Store.account(key.substringBefore('|')) ?: return@forEach
            if (!acc.enabled || !acc.loggedIn) return@forEach
            val sentAt = runCatching { Engine.appContext().getSharedPreferences("booper_sent", 0).getLong(key, 0L) }.getOrDefault(0L)
            val wroteToday = sentAt >= dayStart || Store.messages.value[key].orEmpty().any { it.out && it.ts >= dayStart && it.failed.isBlank() }
            Store.editMeta(key) { it.copy(streakDay = day) }
            if (!wroteToday) Engine.send(key, m.streakMsg)
        }
    }
}
