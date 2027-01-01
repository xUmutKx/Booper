package app.booper.engine

import android.os.Handler
import android.os.Looper
import app.booper.data.Extra
import app.booper.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

/**
 * Voice messages, photos and files on their way out. What the connection stopped is kept, also over a restart, and tried
 * again until it has left or was cancelled.
 */
object MediaOut {
    class Item(val pid: String, val key: String, @Volatile var mime: String, @Volatile var name: String, val caption: String, val after: String,
        val wave: String, val once: Boolean, val reply: String, @Volatile var file: String, val at: Long = System.currentTimeMillis()) {
        @Volatile var tries = 0
        @Volatile var next = 0L
        @Volatile var busy = false
    }
    private val items = java.util.concurrent.CopyOnWriteArrayList<Item>()
    private val main = Handler(Looper.getMainLooper())
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val one = Mutex()
    private var loaded = false
    private val round = Runnable { pump() }
    val waiting get() = items.isNotEmpty()

    @Synchronized private fun load() {
        if (loaded) return
        loaded = true
        Extra.list("media_out").forEach { l -> runCatching { JSONObject(l).let { o ->
            items += Item(o.getString("p"), o.getString("k"), o.getString("m"), o.getString("n"), o.optString("c"), o.optString("a"), o.optString("w"), o.optBoolean("v"), o.optString("r"), o.getString("f"), o.optLong("t"))
        } } }
    }
    @Synchronized private fun save() = Extra.keep("media_out", items.map { JSONObject().put("p", it.pid).put("k", it.key).put("m", it.mime).put("n", it.name).put("c", it.caption)
        .put("a", it.after).put("w", it.wave).put("v", it.once).put("r", it.reply).put("f", it.file).put("t", it.at).toString() })

    /** [i] is being sent for the first time by the caller. */
    fun add(i: Item) { load(); i.busy = true; items += i; save() }
    /** The file of one was made into another one. */
    fun changed() = save()
    fun gone(pid: String) { load(); if (items.removeAll { it.pid == pid }) save() }
    /** The connection was not there: again later, for two days. False when it is given up. */
    fun later(i: Item): Boolean {
        if (System.currentTimeMillis() - i.at > 2 * 86_400_000L || items.none { it === i }) { gone(i.pid); return false }
        i.next = System.currentTimeMillis() + longArrayOf(4_000, 10_000, 30_000, 60_000, 180_000, 300_000)[minOf(i.tries, 5)]
        i.tries++; i.busy = false
        main.post { main.removeCallbacks(round); main.postDelayed(round, 4_500) }
        return true
    }
    /** Booper started, or the connection came back: everything that waits is tried now. */
    fun start() { io.launch { load(); items.forEach { it.next = 0 }; main.post { pump() } } }

    private fun pump() {
        main.removeCallbacks(round)
        // the connection calls start() when it is back
        if (!Net.on) return
        val now = System.currentTimeMillis()
        items.filter { !it.busy && it.next <= now }.forEach { i ->
            i.busy = true
            io.launch { one.withLock {
                if (items.none { it === i }) return@withLock
                if (!File(Engine.mediaDir(), i.file).exists() || Store.account(i.key.substringBefore('|')) == null) {
                    gone(i.pid); Store.editMessage(i.key, i.pid) { it.copy(text = "⚠ " + app.booper.ui.L("Not sent")) }
                } else Native.upload(i)
            } }
        }
        if (items.isNotEmpty()) main.postDelayed(round, 5_000)
    }
}
