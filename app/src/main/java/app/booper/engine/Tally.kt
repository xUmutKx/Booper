package app.booper.engine

import androidx.compose.runtime.mutableStateMapOf
import app.booper.data.Extra
import app.booper.data.Message
import app.booper.data.Network
import app.booper.data.Store
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** How many people a group has, for what leaves the big ones out. */
object Crowds {
    const val BIG = 20
    private val sp get() = Engine.appContext().getSharedPreferences("booper_crowds", 0)
    private val known = mutableStateMapOf<String, Int>()
    /** Big groups are counted as well; off at first. */
    var with: Boolean
        get() = Extra.flag("bigGroups")
        set(v) = Extra.set("bigGroups", v)

    private fun size(key: String): Int = known[key] ?: sp.getString(key, null)?.substringBefore(';')?.toIntOrNull() ?: 0
    /** Channels too: their readers are not told apart from members. */
    fun big(key: String): Boolean {
        if (key.endsWith("@newsletter")) return true
        if (!Store.isCrowd(key)) return false
        if (size(key) > BIG) return true
        // nobody was asked yet: who wrote here says enough at times
        return Store.messages.value[key].orEmpty().takeLast(300).asSequence().filter { !it.out && it.sender.isNotBlank() }.map { it.sender }.distinct().take(BIG + 1).count() > BIG
    }
    fun left(key: String) = !with && big(key)

    /** Asks the networks how big these groups are, each at most once in three days; not for the main thread. */
    fun learn(keys: Collection<String>) {
        val now = System.currentTimeMillis()
        for (k in keys) {
            if (!Store.isCrowd(k) || k.endsWith("@newsletter")) continue
            if (now - (sp.getString(k, null)?.substringAfter(';')?.toLongOrNull() ?: 0L) < 3 * 86_400_000L) continue
            if (Store.account(k.substringBefore('|'))?.network !in setOf(Network.WHATSAPP, Network.TELEGRAM, Network.SIGNAL)) continue
            val n = runCatching { org.json.JSONObject(Native.groupDetails(k)) }.getOrNull()?.optJSONArray("people")?.length() ?: 0
            if (n <= 0) continue
            sp.edit().putString(k, "$n;$now").apply()
            android.os.Handler(android.os.Looper.getMainLooper()).post { known[k] = n }
        }
    }
}

/**
 * Messages of each chat per day. Only the last few hundred messages of a chat are kept, so a lively one could not be counted
 * from them; the numbers stay on this phone.
 */
object Tally {
    private const val DAYS = 40
    private val sp get() = Engine.appContext().getSharedPreferences("booper_tally", 0)
    class Day(var came: Int = 0, var sent: Int = 0)
    private class Row(var last: Long, val days: HashMap<Int, Day>)
    private val rows = HashMap<String, Row>()

    fun day(t: Long): Int = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(t)).toInt()

    private fun row(k: String): Row = rows.getOrPut(k) {
        val p = sp.getString(k, "").orEmpty().split(';').filter { it.isNotEmpty() }
        Row(p.firstOrNull()?.toLongOrNull() ?: 0L, HashMap<Int, Day>().apply { p.drop(1).forEach { d -> d.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 3 }?.let { put(it[0], Day(it[1], it[2])) } } })
    }

    /** Adds what is newer than what was counted last. */
    @Synchronized fun count(all: Map<String, List<Message>>) {
        val now = System.currentTimeMillis(); val oldest = now - DAYS * 86_400_000L; val drop = day(oldest)
        val f = SimpleDateFormat("yyyyMMdd", Locale.US); val e = sp.edit(); var any = false
        for ((k, l) in all) {
            val r = row(k); val from = maxOf(r.last, oldest)
            val new = l.takeLastWhile { it.ts > from }.filter { it.ts <= now + 60_000 }
            if (new.isEmpty()) continue
            new.forEach { m -> val d = r.days.getOrPut(f.format(Date(m.ts)).toInt()) { Day() }; if (m.out) d.sent++ else d.came++ }
            r.last = new.maxOf { it.ts }; r.days.keys.removeAll { it < drop }
            e.putString(k, "${r.last};" + r.days.entries.joinToString(";") { "${it.key}:${it.value.came}:${it.value.sent}" }); any = true
        }
        if (any) e.apply()
    }
    @Synchronized fun of(k: String): Map<Int, Day> = row(k).days.mapValues { Day(it.value.came, it.value.sent) }
}
