package app.booper.engine

import app.booper.data.Store
import app.booper.ui.L
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Sends a TikTok message through TikTok's own page, step by step: the page has to be there, the right chat has
 * to be open in it, and the words have to be seen leaving the box. Every step that fails says so.
 */
object TikTokSend {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val waits = ConcurrentHashMap<Int, CompletableDeferred<String>>()
    private val count = AtomicInteger()

    /** [done] is called once, on the main thread: empty when the message left, otherwise why it did not. */
    fun send(key: String, text: String, done: (String) -> Unit) {
        scope.launch {
            val why = try { go(key, text) } catch (e: Exception) { e.message ?: L("Did not work") }
            if (!Engine.isOpen(key)) Engine.closeChat(key)
            done(why)
        }
    }

    /** The page's word on message number "no". */
    fun hear(json: String) { val o = JSONObject(json); waits.remove(o.optInt("no"))?.complete(o.optString("why")) }

    private suspend fun ask(acc: String, code: String): String {
        val a = Store.account(acc) ?: return ""
        val d = CompletableDeferred<String?>()
        Engine.eval(a, "(function(){try{var b=window.__booper;return b&&b.A.standing?String($code):'boot'}catch(e){return 'boot'}})()") { d.complete(it) }
        val r = withTimeoutOrNull(6000) { d.await() } ?: return ""
        return runCatching { JSONTokener(r).nextValue() as? String }.getOrNull().orEmpty()
    }

    private suspend fun go(key: String, text: String): String {
        val acc = key.substringBefore('|'); val id = key.substringAfter('|')
        val a = Store.account(acc) ?: return L("Account not connected")
        fun q(s: String) = JSONObject.quote(s)
        Engine.ensure(a)
        if (Engine.session(acc)?.activeChat != key) Engine.openChat(key)
        suspend fun ready(ms: Long): String {
            var last = ""
            withTimeoutOrNull(ms) { while (true) { last = ask(acc, "b.A.standing(${q(id)})"); if (last == "ready") break; delay(700) } }
            return last
        }
        var at = ready(12_000)
        if (at == "login") return L("Login required")
        if (at != "ready") {
            // somebody is using the page right now: it is not taken away from under them
            if (Engine.session(acc)?.visible == true) return L("The TikTok page is in use")
            // a chat that is not in the list has an address of its own
            val to = ask(acc, "b.A.address(${q(id)})").takeIf { it.startsWith("https://www.tiktok.com/messages") } ?: "https://www.tiktok.com/messages"
            Engine.openUrl(acc, to)
            delay(2500)
            at = ready(35_000)
        }
        when (at) {
            "ready" -> {}
            "login" -> return L("Login required")
            "empty" -> return L("TikTok's page shows no chats")
            "list" -> return L("This chat is not on TikTok's page")
            else -> return L("TikTok's page did not load")
        }
        val no = count.incrementAndGet(); val d = CompletableDeferred<String>(); waits[no] = d
        try {
            if (ask(acc, "(b.A.deliver($no,${q(id)},${q(text)}),'y')") != "y") return L("The page did not answer")
            return withTimeoutOrNull(45_000) { d.await() } ?: L("The page did not answer")
        } finally { waits.remove(no) }
    }
}
