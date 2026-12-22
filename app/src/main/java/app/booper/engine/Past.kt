package app.booper.engine

import app.booper.data.Kind
import app.booper.data.Message
import app.booper.data.Store
import app.booper.ui.isStoryChat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * What was said on this day in earlier years. A chat keeps only its newest messages on the phone, so the messages of
 * every finished day are also put aside, encrypted like the rest, one file per day.
 */
object Past {
    private const val DAY = 24 * 3600_000L
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    private fun dir() = File(Engine.appContext().filesDir, "past").apply { mkdirs() }
    private fun name(t: Long) = SimpleDateFormat("yyyyMMdd", Locale.US).format(t)
    private fun midnight(t: Long) = Calendar.getInstance().apply { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private fun fits(key: String): Boolean {
        val acc = Store.account(key.substringBefore('|')) ?: return false
        return acc.network.kind != Kind.AI && !isStoryChat(key.substringAfter('|')) && Store.linked(key).none { Store.meta(it).hidden } && !Store.meta(key).hidden
    }

    /** Called often; does something once a day. */
    fun keep() {
        val today = name(System.currentTimeMillis())
        if (Safe.locked || sp().getString("pastDay", "") == today) return
        Thread { synchronized(this) { runCatching {
            if (sp().getString("pastDay", "") == today) return@runCatching
            val start = midnight(System.currentTimeMillis())
            // the days since the last time, up to a week back (a phone that was off)
            for (back in 1..7) {
                val a = midnight(start - (back - 1) * DAY - DAY / 2); val b = midnight(a + DAY + DAY / 2)
                val f = File(dir(), name(a) + ".json"); if (f.exists()) continue
                val o = JSONObject(); var n = 0
                for ((key, l) in Store.messages.value) {
                    if (n >= 600 || !fits(key)) continue
                    val day = l.filter { it.ts in a until b && !it.viewOnce && !it.deleted && !it.id.startsWith("pending_") }.takeLast(60)
                    if (day.isNotEmpty()) { o.put(key, JSONArray(day.map { Store.msgJson(it) })); n += day.size }
                }
                Safe.write(f, o.toString())
            }
            sp().edit().putString("pastDay", today).apply()
        } } }.start()
    }

    /** (years ago, chat, message), the nearest year first. */
    fun today(): List<Triple<Int, String, Message>> {
        val out = ArrayList<Triple<Int, String, Message>>()
        for (y in 1..10) {
            val c = Calendar.getInstance(); val day = c.get(Calendar.DAY_OF_MONTH); c.add(Calendar.YEAR, -y)
            if (c.get(Calendar.DAY_OF_MONTH) != day) continue // 29 February
            val a = midnight(c.timeInMillis); val b = midnight(a + DAY + DAY / 2)
            val seen = HashMap<String, Pair<String, Message>>()
            runCatching { File(dir(), name(a) + ".json").takeIf { it.exists() }?.let { f ->
                val o = JSONObject(Safe.read(f)); o.keys().forEach { k -> Store.msgsFrom(o.getJSONArray(k)).forEach { seen[it.id] = k to it } }
            } }
            for ((k, l) in Store.messages.value) l.forEach { if (it.ts in a until b) { if (it.deleted || it.viewOnce) seen.remove(it.id) else seen[it.id] = k to it } }
            seen.values.filter { fits(it.first) && Store.chat(it.first) != null }.sortedBy { it.second.ts }.forEach { out += Triple(y, it.first, it.second) }
        }
        return out
    }

    /** A chat or account ([start] of its key) is gone, or with "" everything: nothing of it stays here. */
    fun drop(start: String) {
        Thread { synchronized(this) { dir().listFiles()?.forEach { f -> runCatching {
            if (start.isEmpty()) { f.delete(); return@runCatching }
            val o = JSONObject(Safe.read(f)); val gone = o.keys().asSequence().filter { it == start || (start.endsWith("|") && it.startsWith(start)) }.toList()
            if (gone.isNotEmpty()) { gone.forEach { o.remove(it) }; Safe.write(f, o.toString()) }
        } } } }.start()
    }
}
