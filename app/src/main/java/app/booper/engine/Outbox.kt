package app.booper.engine

import android.os.Handler
import android.os.Looper
import app.booper.data.Extra
import app.booper.data.Kind
import app.booper.data.Message
import app.booper.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Text messages on their way out. Each one shows in its chat at once and is tried until it has left:
 * natively until the network takes it, on a web page until the page shows it or says it could not.
 * Everything here runs on the main thread.
 */
object Outbox {
    private class Item(val pid: String, val key: String, val text: String, val reply: String) {
        var tries = 0
        var next = 0L
        /** How many messages of mine had these words before this one was written. */
        var had = 0
        /** When the page was last asked to send it; 0: it is not out with the page. */
        var asked = 0L
        /** The page shows it already, whatever it says about sending. */
        var seen = false
    }
    /** Why a message is still waiting, by its id; shown under it. */
    val why = androidx.compose.runtime.mutableStateMapOf<String, String>()

    private val main = Handler(Looper.getMainLooper())
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val items = ArrayList<Item>()
    /** Accounts with a message being sent right now: one at a time, so that the order stays. */
    private val busy = HashSet<String>()
    private var loaded = false
    private val round = Runnable { pump() }
    private var count = 0

    private fun acc(key: String) = key.substringBefore('|')
    private fun native(key: String) = Store.account(acc(key))?.network?.kind == Kind.NATIVE
    /** TikTok's page reports by itself how each message ended. */
    private fun tells(key: String) = Store.account(acc(key))?.network == app.booper.data.Network.TIKTOK
    private fun local(id: String) = id.startsWith("pending_w") || id.startsWith("sent_w")
    private fun norm(t: String) = t.replace(Regex("\\s+"), " ").trim()

    private fun load() {
        if (loaded) return
        loaded = true
        Extra.list("outbox").forEach { l -> runCatching { JSONObject(l).let { o -> items += Item(o.getString("p"), o.getString("k"), o.getString("t"), o.optString("r")).also { it.had = o.optInt("h") } } } }
    }
    private fun save() = Extra.keep("outbox", items.map { JSONObject().put("p", it.pid).put("k", it.key).put("t", it.text).put("r", it.reply).put("h", it.had).toString() })

    fun start() { main.post { load(); pump() } }
    /** Something has not left yet; main thread. */
    val waiting get() = items.isNotEmpty()

    fun add(key: String, parts: List<String>, reply: String = "") {
        main.post {
            load()
            parts.forEachIndexed { i, text ->
                val now = System.currentTimeMillis()
                val item = Item("pending_w${now}_${count++}", key, text, if (i == 0) reply else "")
                val old = Store.messages.value[key].orEmpty()
                item.had = old.count { it.out && !local(it.id) && norm(it.text) == norm(text) }
                items += item
                val d = java.util.Date(now)
                fun at(p: String) = java.text.SimpleDateFormat(p, java.util.Locale.US).format(d)
                Store.setMessages(key, old + Message(item.pid, true, text, at("HH:mm"), date = at("dd.MM.yyyy"), ts = now, replyId = item.reply))
            }
            save(); pump()
        }
    }

    fun cancel(pid: String) {
        main.post {
            load()
            items.firstOrNull { it.pid == pid }?.let {
                Store.removeMessage(it.key, pid); items.remove(it); why.remove(pid); save()
                // nobody reports back on it any more: the ones behind it must not wait for that
                if (it.asked > 0 && !native(it.key) && !tells(it.key)) { busy -= acc(it.key); pump() }
            }
        }
    }

    private fun pump() {
        main.removeCallbacks(round)
        // without a connection nothing is tried, and no try is used up: start() is called when it is back
        if (!Net.on) return
        val now = System.currentTimeMillis()
        // the first of each account goes; the others wait behind it
        items.distinctBy { acc(it.key) }.forEach { item ->
            val a = acc(item.key)
            when {
                Store.account(a) == null -> { items.remove(item); save() }
                a in busy || item.next > now -> {}
                else -> { busy += a; attempt(item) }
            }
        }
        if (items.isNotEmpty()) main.postDelayed(round, 2000)
        items.filter { it.asked > 0 && now - it.asked > 30_000 && !tells(it.key) }.forEach { left(it) }
    }

    private fun attempt(item: Item) {
        item.tries++
        if (native(item.key)) {
            io.launch {
                val ok = Native.sendOne(item.key, item.text, item.reply)
                main.post {
                    if (ok) { Store.removeMessage(item.key, item.pid); done(item) } else failed(item)
                }
            }
        } else if (tells(item.key)) {
            item.asked = System.currentTimeMillis(); item.seen = false
            TikTokSend.send(item.key, item.text) { no ->
                if (item !in items) { busy -= acc(item.key); pump() }
                else if (item.seen) { Store.removeMessage(item.key, item.pid); done(item) }
                else if (no.isEmpty()) left(item)
                else { why[item.pid] = no; failed(item) }
            }
        } else {
            item.asked = System.currentTimeMillis()
            Engine.sendPage(item.key, item.text)
        }
    }

    private fun done(item: Item) { items.remove(item); why.remove(item.pid); busy -= acc(item.key); save(); pump() }

    /** Not taken: tried again, later and later, for a day. */
    private fun failed(item: Item) {
        busy -= acc(item.key); item.asked = 0
        if (item.tries > 300) { Store.editMessage(item.key, item.pid) { it.copy(text = "⚠ " + it.text) }; items.remove(item); save() }
        else item.next = System.currentTimeMillis() + longArrayOf(3_000, 8_000, 20_000, 45_000, 90_000, 180_000, 300_000)[minOf(item.tries - 1, 6)]
        pump()
    }

    /** The page had it and said nothing against it: it counts as sent, the bubble loses its waiting mark. */
    private fun left(item: Item) {
        Store.editMessage(item.key, item.pid) { it.copy(id = "sent_w" + item.pid.removePrefix("pending_w")) }
        done(item)
    }

    /** A web page said that it could not send. */
    fun refused(accId: String) {
        main.post { items.firstOrNull { acc(it.key) == accId && it.asked > 0 }?.let { failed(it) } }
    }

    /** The messages a web page shows, with those of mine added that it does not show yet. */
    fun merged(key: String, page: List<Message>): List<Message> {
        load()
        items.filter { it.key == key && it.tries > 0 && (it.asked > 0 || tells(key)) }.toList().forEach { item ->
            if (page.count { it.out && norm(it.text) == norm(item.text) } > item.had) {
                // while the page is still at it, its own word is waited for: two at once would mix in its box
                if (tells(key) && item.asked > 0) item.seen = true else { Store.removeMessage(key, item.pid); done(item) }
            }
        }
        val waiting = items.map { it.pid }.toHashSet()
        val tail = page.takeLast(15)
        val keep = Store.messages.value[key].orEmpty().filter { m ->
            local(m.id) && if (m.id.startsWith("pending_w")) m.id in waiting else tail.none { it.out && norm(it.text) == norm(m.text) } && System.currentTimeMillis() - m.ts < 10 * 60_000
        }
        return page + keep
    }
}
