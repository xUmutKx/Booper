package app.booper.engine

import app.booper.data.Store
import app.booper.data.Prefs
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Keeps a TikTok streak alive from this side: once a day, when nothing was written to the person yet, a short message goes out. */
object Streak {
    private fun sp() = Engine.appContext().getSharedPreferences("streaks", 0)
    /** The daily message of a chat, "" when it is off. */
    fun text(key: String): String = sp().getString(key, "").orEmpty()
    fun set(key: String, text: String) { sp().edit().apply { if (text.isBlank()) { remove(key); remove("day:$key") } else putString(key, text) }.apply() }
    /** Asked every quarter of an hour; writes from noon on, so there is time to write yourself first. */
    fun tick() {
        val today = LocalDate.now().toString()
        if (java.time.LocalTime.now().hour < 12) return
        sp().all.forEach { (key, v) ->
            val text = v as? String ?: return@forEach
            if (key.startsWith("day:") || sp().getString("day:$key", "") == today) return@forEach
            val acc = Store.account(key.substringBefore('|')) ?: return@forEach
            if (!acc.enabled || !acc.loggedIn) return@forEach
            sp().edit().putString("day:$key", today).apply()
            val wrote = Store.messages.value[key].orEmpty().any { it.out && it.ts > 0 && Instant.ofEpochMilli(it.ts).atZone(ZoneId.systemDefault()).toLocalDate().toString() == today }
            if (!wrote) Engine.send(key, text)
        }
    }
}
