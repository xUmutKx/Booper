package app.booper.engine

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.TrafficStats
import android.os.Process
import org.json.JSONObject

/**
 * Where Booper's data goes. Android keeps the total for each app; which part of it hidden pages, the direct connections or
 * the open app used is told apart here by what was running at the time, so with two at once it is an estimate.
 */
object DataUse {
    const val OPEN = "open"
    const val DIRECT = "direct"
    private val sp get() = Engine.appContext().getSharedPreferences("booper_data", 0)
    private var at = -1L
    private var who = listOf(DIRECT)
    private fun now() = Process.myUid().let { u -> val a = TrafficStats.getUidRxBytes(u); val b = TrafficStats.getUidTxBytes(u); if (a < 0 || b < 0) -1L else a + b }
    private fun day() = System.currentTimeMillis().let { (it + java.util.TimeZone.getDefault().getOffset(it)) / 86_400_000L }

    /** From here on it is [next] that uses data; what went since the last time belongs to who was named then. */
    @Synchronized fun turn(next: List<String> = who) {
        val n = now(); if (n < 0) return
        val went = if (at < 0) 0L else n - at
        at = n; val was = who; who = next.ifEmpty { listOf(DIRECT) }
        if (went < 10_000) return
        val key = "d" + day(); val o = runCatching { JSONObject(sp.getString(key, "{}").orEmpty()) }.getOrDefault(JSONObject())
        was.forEach { w -> o.put(w, o.optLong(w) + went / was.size) }
        val e = sp.edit().putString(key, o.toString())
        // a month is enough
        sp.all.keys.filter { k -> (k.drop(1).toLongOrNull() ?: 0L) < day() - 31 }.forEach { e.remove(it) }
        e.apply()
    }
    /** Bytes for each user of data over the last [days], most first. */
    fun shares(days: Int): List<Pair<String, Long>> {
        turn(); val sum = HashMap<String, Long>()
        for (d in 0 until days) runCatching { JSONObject(sp.getString("d" + (day() - d), "{}").orEmpty()) }.getOrNull()?.let { o -> o.keys().forEach { k -> sum[k] = (sum[k] ?: 0L) + o.optLong(k) } }
        return sum.toList().sortedByDescending { it.second }
    }

    class Total(val open: Long, val behind: Long)
    /** Android's own count for Booper since [from]; not on the main thread. Null where the phone does not give it. */
    @Suppress("DEPRECATION")
    fun total(c: Context, mobile: Boolean, from: Long): Total? = runCatching {
        val m = c.getSystemService(NetworkStatsManager::class.java)
        val s = m.queryDetailsForUid(if (mobile) ConnectivityManager.TYPE_MOBILE else ConnectivityManager.TYPE_WIFI, null, from, System.currentTimeMillis(), Process.myUid())
        var a = 0L; var b = 0L; val k = NetworkStats.Bucket()
        try { while (s.hasNextBucket()) { s.getNextBucket(k); val n = k.rxBytes + k.txBytes; if (k.state == NetworkStats.Bucket.STATE_FOREGROUND) a += n else b += n } } finally { s.close() }
        Total(a, b)
    }.getOrNull()
}
