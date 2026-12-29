package app.booper.engine

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.booper.data.Extra
import app.booper.data.Store
import app.booper.service.MailJob
import app.booper.service.QuietKeep
import app.booper.service.SyncService
import app.booper.ui.MailStore
import kotlinx.coroutines.flow.first

/**
 * What is to run only while Booper is open: one network, the mail, GitHub, or everything. A minute after Booper is left its
 * connections end, its pages close and, with everything chosen, the service and all timers stop too. Nothing of it brings
 * a notification until Booper is opened again.
 */
object Rest {
    const val MAIL = "mail"; const val GIT = "github"; const val CLAUDE = "claudeweb"
    private const val AFTER = 60_000L
    /** What is under way when Booper is left may take this long to finish. */
    private const val FINISH = 5 * 60_000L

    private val main = Handler(Looper.getMainLooper())
    private val check = Runnable { look() }
    @Volatile private var awakeUntil = 0L
    private var leftAt = 0L
    /** An assistant's answer is being written until then. */
    @Volatile private var writing = 0L
    /** Accounts whose connection was ended or not begun. */
    private val paused = java.util.Collections.synchronizedSet(HashSet<String>())

    val all get() = Extra.flag("rest_all")
    /** [id]: a network's id, [MAIL] or [GIT]. */
    fun off(id: String) = all || Extra.text("bg_$id") == "open"
    fun may(id: String) = !off(id) || awake()
    private fun awake() = Engine.front.value > 0 || SystemClock.uptimeMillis() < awakeUntil || AiQueue.busy || ClaudeApp.sendingFiles
    /** Returns once [id] may run and there is a connection. */
    suspend fun until(id: String) { if (!may(id)) Engine.front.first { it > 0 }; Net.until() }
    /** The service is of no use now. */
    fun noService() = all && !awake() && Native.sharing.isEmpty()

    fun answering() { writing = SystemClock.uptimeMillis() + 45_000 }
    /** The account is connected as soon as Booper is opened. */
    fun held(acc: String) { paused += acc }

    /** An alarm or a button of a notification has something to do: everything may run for a moment. */
    fun wake(ms: Long = 90_000) {
        // known at once: what is asked right after this may run already
        awakeUntil = maxOf(awakeUntil, SystemClock.uptimeMillis() + ms)
        main.post { if (Engine.front.value <= 0) { leftAt = SystemClock.uptimeMillis(); connect(); main.removeCallbacks(check); main.postDelayed(check, ms + 1000) } }
    }
    private fun connect() { val l = synchronized(paused) { paused.toList().also { paused.clear() } }; l.forEach { Native.connect(it) } }

    /** Booper came into view or went out of it; main thread. */
    fun front(on: Boolean) {
        main.removeCallbacks(check)
        if (on) { connect(); if (all) SyncService.start(Engine.appContext()) }
        else { leftAt = SystemClock.uptimeMillis(); awakeUntil = maxOf(awakeUntil, leftAt + AFTER); main.postDelayed(check, AFTER + 500) }
    }

    private fun look() {
        if (Engine.front.value > 0) return
        val now = SystemClock.uptimeMillis()
        val must = Voip.now.value != null || Native.sharing.isNotEmpty() || AiQueue.busy || Notebook.busy || ClaudeApp.sendingFiles
        val soon = now - leftAt < FINISH && (Outbox.waiting || MediaOut.waiting || Native.sending.get() > 0 || writing > now)
        if (must || soon) awakeUntil = maxOf(awakeUntil, now + 15_000)
        if (now < awakeUntil) { main.postDelayed(check, awakeUntil - now + 500); return }
        Store.accounts.value.filter { it.enabled && it.network.native && off(it.network.id) }.forEach { paused += it.id; Native.pause(it.id) }
        Engine.closeResting()
        if (off(MAIL)) Thread { runCatching { MailStore.rest() } }.start()
        if (all) SyncService.stop(Engine.appContext())
    }

    /** The choice changed; Booper is open then. */
    fun changed() {
        val c = Engine.appContext()
        MailJob.plan(c); QuietKeep.fit(c)
        if (!all) SyncService.start(c)
    }
}
