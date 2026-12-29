package app.booper.engine

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.TrafficStats
import android.os.Process
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Booper's data by network. The direct connections (WhatsApp, Telegram, Instagram, Signal, Discord), mail servers and most
 * pictures are counted byte by byte. A page does not tell its size: what Android counted beyond those is shared out among
 * the pages by how much each asked for in that minute, which is an estimate. With no page at work it is "other".
 */
object DataUse {
    const val OTHER = "other"
    const val MAIL = "mail"
    private val sp get() = Engine.appContext().getSharedPreferences("booper_data", 0)
    private var at = -1L
    private var behind = true
    private val exact = ConcurrentHashMap<String, AtomicLong>()
    private val asked = ConcurrentHashMap<String, AtomicLong>()
    private var core = emptyMap<String, Long>()

    /** [bytes] that surely were for [who]. Any thread. */
    fun add(who: String, bytes: Long) { if (bytes > 0) exact.getOrPut(who) { AtomicLong() }.addAndGet(bytes) }
    /** A page of [who] asked for something. Any thread. */
    fun asks(who: String) { asked.getOrPut(who) { AtomicLong() }.incrementAndGet() }
    /** Counts what comes in through an OkHttp client. */
    val listener = object : okhttp3.EventListener() {
        override fun responseBodyEnd(call: okhttp3.Call, byteCount: Long) {
            // a line that stays open is counted while it runs
            if (call.request().tag(Line::class.java) != null) return
            val who = owner(call.request().url.host); add(who, byteCount)
            if (who == "claudeweb") detail(claudeKind(call.request().url.encodedPath), byteCount)
        }
    }
    /** Marks a request whose answer goes on for long. */
    object Line
    private val kinds = ConcurrentHashMap<String, AtomicLong>()
    /** What Claude's data went for: "talk", "live", "sent", "files", "voice", "browser", "lists". Where its page did the asking it is about right. Any thread. */
    fun detail(kind: String, bytes: Long) { if (bytes > 0) kinds.getOrPut(kind) { AtomicLong() }.addAndGet(bytes) }
    fun claudeKind(path: String) = when { "/stream" in path -> "live"; "/events" in path || "chat_conversations/" in path || "/timeline" in path || "/threads" in path -> "talk"; else -> "lists" }
    private fun owner(host: String): String {
        fun of(vararg d: String) = d.any { host == it || host.endsWith(".$it") }
        return when {
            of("claude.ai") -> "claudeweb"
            of("whatsapp.net") -> "whatsapp"
            of("cdninstagram.com", "fbcdn.net", "instagram.com") -> "instagram"
            of("redd.it", "redditmedia.com", "redditstatic.com", "reddit.com") -> "reddit"
            of("twimg.com", "x.com") -> "twitter"
            of("licdn.com") -> "linkedin"
            of("discordapp.com", "discordapp.net", "discord.com") -> "discord"
            of("slack-edge.com", "slack.com") -> "slack"
            of("tiktok.com") || "tiktokcdn" in host -> "tiktok"
            else -> OTHER
        }
    }

    private fun now() = Process.myUid().let { u -> val a = TrafficStats.getUidRxBytes(u); val b = TrafficStats.getUidTxBytes(u); if (a < 0 || b < 0) -1L else a + b }
    private fun day() = System.currentTimeMillis().let { (it + java.util.TimeZone.getDefault().getOffset(it)) / 86_400_000L }
    private fun drain(m: ConcurrentHashMap<String, AtomicLong>) = m.keys.toList().associateWith { m[it]?.getAndSet(0) ?: 0L }.filterValues { it > 0 }

    /** Writes down what went since the last time; [open]: from here on Booper is in sight, or not. */
    @Synchronized fun turn(open: Boolean? = null) {
        val was = behind; if (open != null) behind = !open
        val n = now(); val went = if (at < 0 || n < 0) 0L else n - at; at = n
        val sum = HashMap<String, Long>(); fun put(k: String, b: Long) { if (b > 0) sum[k] = (sum[k] ?: 0L) + b }
        drain(exact).forEach { (k, b) -> put(k, b) }
        val c = runCatching { JSONObject(app.booper.go.mobile.Mobile.dataUsed()).let { o -> o.keys().asSequence().associateWith { o.optLong(it) } } }.getOrDefault(core)
        c.forEach { (k, b) -> put(k, b - (core[k] ?: 0L)) }; core = c
        val rest = went - sum.values.sum(); val pages = drain(asked); val all = pages.values.sum()
        if (rest > 0) { if (all > 0) pages.forEach { (k, a) -> put(k, (rest.toDouble() * a / all).toLong()) } else put(OTHER, rest) }
        val what = drain(kinds)
        if (what.isNotEmpty()) { val k = "k" + day(); val o = runCatching { JSONObject(sp.getString(k, "{}").orEmpty()) }.getOrDefault(JSONObject())
            what.forEach { (n, b) -> (if (was) "$n|b" else n).let { o.put(it, o.optLong(it) + b) } }; sp.edit().putString(k, o.toString()).apply() }
        if (sum.isEmpty()) return
        val key = "d" + day(); val o = runCatching { JSONObject(sp.getString(key, "{}").orEmpty()) }.getOrDefault(JSONObject())
        sum.forEach { (k, b) -> (if (was) "$k|b" else k).let { o.put(it, o.optLong(it) + b) } }
        val e = sp.edit().putString(key, o.toString())
        // a month is enough
        sp.all.keys.filter { k -> (k.drop(1).toLongOrNull() ?: 0L) < day() - 31 }.forEach { e.remove(it) }
        e.apply()
    }

    class Part(val who: String, val open: Long, val behind: Long) { val all get() = open + behind }
    /** Each network's bytes over the last [days], most first. */
    fun parts(days: Int): List<Part> { turn(); return read("d", days) }
    /** What Claude's bytes went for over the last [days], most first. */
    fun kinds(days: Int): List<Part> = read("k", days)
    private fun read(of: String, days: Int): List<Part> {
        val sum = HashMap<String, Long>()
        for (d in 0 until days) runCatching { JSONObject(sp.getString(of + (day() - d), "{}").orEmpty()) }.getOrNull()?.let { o -> o.keys().forEach { k -> sum[k] = (sum[k] ?: 0L) + o.optLong(k) } }
        return sum.keys.map { it.removeSuffix("|b") }.distinct().map { Part(it, sum[it] ?: 0L, sum["$it|b"] ?: 0L) }.sortedByDescending { it.all }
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
