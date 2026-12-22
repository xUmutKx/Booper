package app.booper.engine

import app.booper.data.Kind
import app.booper.data.Store
import app.booper.ui.isStoryChat
import java.util.Calendar

/** Reminds of people you used to write with and have not for a while: one person a day at most, never twice in two months. */
object Nudge {
    private const val DAY = 24 * 3600_000L
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    private fun told() = Engine.appContext().getSharedPreferences("nudged", 0)
    /** After how many days; 0 is off. */
    var days: Int get() = sp().getInt("nudgeDays", 30); set(v) { sp().edit().putInt("nudgeDays", v).apply() }
    fun never(key: String) = told().edit().apply { Store.linked(key).forEach { putLong(it, Long.MAX_VALUE) } }.apply()
    fun isNever(key: String) = told().getLong(key, 0) == Long.MAX_VALUE
    fun allow(key: String) = told().edit().apply { Store.linked(key).forEach { remove(it) } }.apply()

    fun check() {
        val now = System.currentTimeMillis(); val d = days
        if (d <= 0 || Safe.locked || now - sp().getLong("nudgeAt", 0) < 20 * 3600_000L || Calendar.getInstance().get(Calendar.HOUR_OF_DAY) !in 11..20) return
        sp().edit().putLong("nudgeAt", now).apply()
        Thread { runCatching {
            val all = Store.messages.value
            val best = Store.chats.value.values.flatten().asSequence()
                .filter { !it.group && !isStoryChat(it.id) && Store.account(it.accountId)?.let { a -> a.enabled && a.network.kind != Kind.AI } == true }
                .mapNotNull { c ->
                    val ids = Store.linked(c.key)
                    if (ids.any { k -> Store.meta(k).let { it.hidden || it.muted || it.lowPriority || it.archived } }) return@mapNotNull null
                    if (ids.any { k -> told().getLong(k, 0).let { it == Long.MAX_VALUE || now - it < 60 * DAY } }) return@mapNotNull null
                    val l = ids.flatMap { all[it].orEmpty() }
                    // both wrote: no shops, codes or one-time numbers
                    val mine = l.count { it.out }; if (mine < 5 || l.size - mine < 5) return@mapNotNull null
                    val last = maxOf(l.maxOf { it.ts }, ids.maxOf { Store.chat(it)?.order ?: 0L })
                    val gone = ((now - last) / DAY).toInt()
                    if (last <= 0 || gone < d || gone > 400) null else Triple(c, gone, l.size)
                }.maxByOrNull { it.third } ?: return@runCatching
            told().edit().apply { Store.linked(best.first.key).forEach { putLong(it, now) } }.apply()
            Notifier.nudge(best.first.key, best.second)
        } }.start()
    }
}
