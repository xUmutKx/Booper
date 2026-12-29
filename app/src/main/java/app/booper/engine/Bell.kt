package app.booper.engine

import app.booper.data.Account
import app.booper.data.Network
import app.booper.data.Prefs
import app.booper.data.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Listens to a network's own server without its page: a line that lies open costs next to nothing, a hidden browser does.
 * When something new comes the page is opened at once, takes the message in as always and is closed again.
 */
object Bell {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    /** When the server last answered, by account. */
    private val heard = ConcurrentHashMap<String, Long>()
    // a file of its own: written every minute, which the screens need not hear of
    private fun sp() = Engine.appContext().getSharedPreferences("bell", 0)
    private fun now() = android.os.SystemClock.elapsedRealtime()

    /** Every new message of this account rings, so its page need not be opened just to look. */
    fun covers(a: Account) = a.network == Network.REDDIT && heard[a.id]?.let { now() - it < 4 * 60_000L } == true

    /** The sign-in the page itself uses with its server; kept locked, sent nowhere else. */
    fun learn(accId: String, key: String, me: String) {
        if (key.isBlank() || Store.account(accId) == null) return
        val same = Safe.unlock(sp().getString("key_$accId", "").orEmpty()) == key
        if (!same) sp().edit().putString("key_$accId", Safe.lock(key)).putString("me_$accId", me).apply()
        if (!same || jobs[accId]?.isActive != true) begin(accId)
    }
    fun start() { Store.accounts.value.filter { it.enabled && (it.network == Network.REDDIT || it.network == Network.TWITTER) }.forEach { if (jobs[it.id]?.isActive != true) begin(it.id) } }

    // ---------- the official apps, see AppBell
    private val told = ConcurrentHashMap<Network, Long>()
    private val rung = ConcurrentHashMap<Network, Long>()
    private val later = ConcurrentHashMap<Network, Job>()
    /** An official app of this network has shown that it tells of news: its pages need a look of their own only seldom. */
    fun vouches(n: Network) = app.booper.service.AppBell.connected && told[n]?.let { now() - it < 24 * 3600_000L } == true
    /** The official app of [n] showed something; [message]: it says itself that it is one. */
    fun outside(n: Network, message: Boolean) {
        if (Engine.front.value > 0 || !Prefs.v.backgroundSync || Engine.inBack(n) == "open" || !Rest.may(n.id)) return
        val l = Store.accounts.value.filter { it.enabled && it.loggedIn && it.network == n }; if (l.isEmpty()) return
        if (message || n == Network.CLAUDE_WEB) told[n] = now()
        // a like or a tip is no message: such ones open a page every few minutes at most
        val gap = if (message || n == Network.CLAUDE_WEB) 20_000L else 3 * 60_000L
        fun go() { rung[n] = now(); if (n == Network.CLAUDE_WEB) ClaudeWatch.soon() else l.forEach { ring(it.id) } }
        val wait = (rung[n] ?: -gap) + gap - now()
        if (wait <= 0) go() else if (later[n]?.isActive != true) later[n] = io.launch { delay(wait); go() }
    }
    fun mail() { io.launch { runCatching { MailWatch.look(true) } } }

    @Synchronized private fun begin(accId: String) {
        val key = Safe.unlock(sp().getString("key_$accId", "").orEmpty()); if (key.isEmpty()) return
        jobs.remove(accId)?.cancel()
        jobs[accId] = io.launch { listen(accId, key) }
    }
    private fun forget(accId: String) { heard.remove(accId); sp().edit().remove("key_$accId").remove("since_$accId").remove("me_$accId").apply() }

    private class Refused : Exception()
    private suspend fun listen(accId: String, key: String) {
        var wait = 5_000L; var since = sp().getString("since_$accId", "").orEmpty(); var count = -1
        val me = sp().getString("me_$accId", "").orEmpty()
        while (io.isActive) {
            val a = Store.account(accId) ?: return forget(accId)
            if (!a.enabled) return
            Rest.until(a.network.id)
            if (Engine.front.value <= 0 && (!Prefs.v.backgroundSync || Engine.inBack(a.network) == "open")) Engine.front.first { it > 0 }
            try {
                if (a.network == Network.REDDIT) {
                    val o = JSONObject(get(MATRIX + "sync?timeout=${if (since.isEmpty()) 0 else 50_000}&filter=" + enc(FILTER) + (if (since.isEmpty()) "" else "&since=" + enc(since)), key))
                    val next = o.optString("next_batch")
                    if (since.isNotEmpty() && rings(o, me)) ring(accId)
                    if (next.isNotEmpty() && next != since) { since = next; sp().edit().putString("since_$accId", next).apply() }
                    heard[accId] = now(); delay(1_500)
                } else {
                    val o = JSONObject(cookied(accId, BADGE, key))
                    // conversations with something unread; the bell of the notifications page does not count
                    val n = o.keys().asSequence().filter { "unread" in it && !it.startsWith("ntab") && !it.startsWith("total") }.sumOf { o.optInt(it) }
                    if (count in 0 until n) ring(accId)
                    count = n; heard[accId] = now(); delay(45_000)
                }
                wait = 5_000L
            } catch (e: CancellationException) { throw e } catch (e: Refused) { return forget(accId) }
            catch (e: Throwable) { delay(wait); wait = (wait * 2).coerceAtMost(5 * 60_000L) }
        }
    }

    private const val MATRIX = "https://matrix.redditspace.com/_matrix/client/v3/"
    private const val BADGE = "https://x.com/i/api/2/badge_count/badge_count.json?supports_ntab_urt=1&include_xchat_count=1"
    private const val FILTER = """{"room":{"timeline":{"limit":5,"types":["m.room.message","m.sticker"]},"state":{"not_types":["*"]},"ephemeral":{"not_types":["*"]},"account_data":{"not_types":["*"]}},"presence":{"not_types":["*"]},"account_data":{"not_types":["*"]}}"""
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** A message of somebody else, or an invitation. */
    private fun rings(o: JSONObject, me: String): Boolean {
        val rooms = o.optJSONObject("rooms") ?: return false
        if ((rooms.optJSONObject("invite")?.length() ?: 0) > 0) return true
        val joined = rooms.optJSONObject("join") ?: return false
        return joined.keys().asSequence().any { id ->
            val l = joined.optJSONObject(id)?.optJSONObject("timeline")?.optJSONArray("events")
            (0 until (l?.length() ?: 0)).any { i -> l!!.optJSONObject(i)?.optString("sender").orEmpty().let { it.isNotEmpty() && it != me } }
        }
    }
    private fun ring(accId: String) = Engine.look(accId)

    private suspend fun cookied(accId: String, url: String, key: String): String {
        val jar = withContext(Dispatchers.Main) { runCatching { Engine.cookies(accId).getCookie("https://x.com/") }.getOrNull() }.orEmpty()
        val token = Regex("(?:^|; )ct0=([^;]+)").find(jar)?.groupValues?.get(1) ?: throw Refused()
        return get(url, key, mapOf("Cookie" to jar, "x-csrf-token" to token, "x-twitter-auth-type" to "OAuth2Session", "x-twitter-active-user" to "no"))
    }
    /** Under Booper's own name. A server that will not have that is left alone, and the page is looked at in turns as before. */
    private fun get(url: String, key: String, more: Map<String, String> = emptyMap()): String {
        val cn = URL(url).openConnection() as HttpURLConnection
        try {
            cn.connectTimeout = 15_000; cn.readTimeout = 75_000; cn.instanceFollowRedirects = false
            cn.setRequestProperty("Authorization", "Bearer $key"); cn.setRequestProperty("User-Agent", Engine.OWN_UA); cn.setRequestProperty("Accept", "application/json")
            more.forEach { (k, v) -> cn.setRequestProperty(k, v) }
            val code = cn.responseCode
            if (code == 401 || code == 403) throw Refused()
            if (code != 200) throw java.io.IOException("HTTP $code")
            return cn.inputStream.bufferedReader().readText()
        } finally { cn.disconnect() }
    }
}
