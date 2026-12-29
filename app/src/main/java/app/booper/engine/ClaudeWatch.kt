package app.booper.engine

import app.booper.ui.AiInbox
import app.booper.ui.ClaudeLast
import app.booper.data.Network
import app.booper.data.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Claude Code works on for minutes or hours. Its sessions are looked at while Booper is out of sight, and an answer comes as a message. */
object ClaudeWatch {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val nudge = Channel<Unit>(Channel.CONFLATED)
    /** State and time of the last event of each session at the last look. */
    private val was = HashMap<String, Pair<String, Long>>()
    /** When all sessions of an account were last asked for, and when a session at work was last read for the inbox. */
    private val whole = HashMap<String, Long>(); private val worded = HashMap<String, Long>()
    private fun sp() = Engine.appContext().getSharedPreferences("booper_clwatch", 0)
    private fun key(acc: String, id: String) = acc + "|" + id.removePrefix("cse_").removePrefix("session_")

    /** True when [what] was not told of yet; from then on it counts as told. */
    @Synchronized fun tell(acc: String, id: String, what: String): Boolean {
        val k = key(acc, id); val sp = sp()
        if (sp.getString(k, "") == what) return false
        val e = sp.edit(); if (sp.all.size > 200) e.clear()
        e.putString(k, what).apply(); return true
    }

    /** Something was sent just now: looked at more often from here on. */
    fun poke() { start(); nudge.trySend(Unit) }

    /** Claude's own app has just told of something. */
    fun soon() { hurry = true; start(); nudge.trySend(Unit) }
    @Volatile private var hurry = false

    @Synchronized fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            var wait = 20_000L
            while (isActive) {
                if (withTimeoutOrNull(wait) { nudge.receive() } != null) { wait = if (hurry) 1_000L else 25_000L; hurry = false; continue }
                wait = 15 * 60_000L
                Rest.until(Rest.CLAUDE)
                for (a in Store.accounts.value.filter { it.network == Network.CLAUDE_WEB && it.enabled && it.loggedIn }) try { wait = minOf(wait, look(a.id)) }
                    catch (e: CancellationException) { throw e } catch (e: Throwable) { wait = minOf(wait, 3 * 60_000L) }
            }
        }
    }

    /** One look; how long the next one can wait. */
    private suspend fun look(acc: String): Long {
        val app = ClaudeApp.of(acc)
        if (Engine.front.value <= 0) Engine.wakeWeb(40_000)
        app.start()
        val few = System.currentTimeMillis() - (whole[acc] ?: 0L) < 30 * 60_000L
        app.loadSessions(few); if (!few) whole[acc] = System.currentTimeMillis()
        val l = app.sessions; val now = System.currentTimeMillis()
        for (r in l.take(30)) {
            val k = key(acc, r.id); val before = was[k]; was[k] = r.state to r.at
            // what the inbox shows of a conversation that stands there or is merged with one that does
            if ((before == null || before.second != r.at || before.first != r.state) && (r.state != "working" || now - (worded[k] ?: 0L) > 5 * 60_000L) && AiInbox.listed(acc, r.id)) runCatching { worded[k] = now }.mapCatching { app.lastWords(r.id) }.getOrNull()?.let { val t = it.second; android.os.Handler(android.os.Looper.getMainLooper()).post { ClaudeLast.put(acc, "code", r.id, r.at, t) } }
            if (before == null || r.state == "working") continue
            val done = before.first == "working" || r.unread && r.at > before.second
            // one that is open tells of it by itself
            if (!done || app.listening(r.id) || app.looking(r.id) && Engine.front.value > 0) continue
            val (id, text) = app.lastWords(r.id) ?: continue
            if (tell(acc, r.id, id)) Store.account(acc)?.let { Notifier.answer(it, "/code/session_" + r.id.removePrefix("cse_").removePrefix("session_"), r.title, text) }
        }
        if (l.any { it.state == "working" }) AiLive.poke()
        return when { l.any { it.state == "working" } -> if (Engine.front.value <= 0 && Bell.vouches(Network.CLAUDE_WEB)) 3 * 60_000L else if (Engine.front.value <= 0) 60_000L else 30_000L; l.any { now - it.at < 6 * 3600_000L } -> 3 * 60_000L; else -> 15 * 60_000L }
    }
}
