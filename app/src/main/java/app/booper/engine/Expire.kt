package app.booper.engine

import app.booper.data.Store
import app.booper.service.ActionReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import app.booper.go.mobile.Mobile

/** Messages sent for a limited time: when it is up they are deleted for everyone. WhatsApp and Telegram. */
object Expire {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sp get() = Engine.appContext().getSharedPreferences("booper_expire", 0)
    private fun read(): List<JSONObject> = runCatching { val a = JSONArray(Safe.unlock(sp.getString("q", "").orEmpty())); (0 until a.length()).map { a.getJSONObject(it) } }.getOrDefault(emptyList())
    private fun keep(l: List<JSONObject>) { sp.edit().putString("q", Safe.lock(JSONArray(l).toString())).apply() }
    private fun alarm(o: JSONObject) = Notifier.alarm(maxOf(o.getLong("at"), System.currentTimeMillis() + 1000), ActionReceiver.EXPIRE, o.getString("id"), o.getString("id").hashCode())

    /** What was sent to [key] just now ([text], or files when [files]) goes again after [ms]. */
    @Synchronized fun watch(key: String, text: String, files: Boolean, ms: Long) {
        val now = System.currentTimeMillis()
        val o = JSONObject().put("id", java.util.UUID.randomUUID().toString().take(8)).put("k", key).put("t", text).put("f", files).put("sent", now).put("at", now + ms).put("tries", 0)
        keep(read() + o); alarm(o)
    }
    fun rearm() { runCatching { read().forEach { alarm(it) } } }

    fun run(id: String) {
        val o = read().firstOrNull { it.getString("id") == id } ?: return
        io.launch {
            Engine.wakeWeb(60_000)
            val key = o.getString("k"); val sent = o.getLong("sent")
            val mine = Store.linked(key).flatMap { k -> Store.messages.value[k].orEmpty().map { k to it } }.filter { (_, m) ->
                m.out && m.ts >= sent - 5_000 && m.ts <= sent + 90_000 && !m.id.startsWith("pending") &&
                    ((o.getString("t").isNotEmpty() && m.text == o.getString("t")) || (o.getBoolean("f") && m.media.isNotEmpty())) }
            var left = 0
            mine.forEach { (k, m) ->
                val net = Store.account(k.substringBefore('|'))?.network?.id ?: return@forEach
                runCatching { Mobile.expireMessage(k.substringBefore('|'), net, k.substringAfter('|'), m.id) }
                    .onSuccess { Store.removeMessage(k, m.id) }.onFailure { left++ }
            }
            synchronized(this@Expire) {
                val rest = read().filter { it.getString("id") != id }
                // not connected yet, or the message is not known yet: asked again for a while
                if ((left > 0 || mine.isEmpty()) && o.getInt("tries") < 12) {
                    val again = o.put("tries", o.getInt("tries") + 1).put("at", System.currentTimeMillis() + 5 * 60_000L)
                    keep(rest + again); alarm(again)
                } else keep(rest)
            }
        }
    }
}
