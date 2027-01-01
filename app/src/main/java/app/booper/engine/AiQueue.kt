package app.booper.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.service.ActionReceiver
import app.booper.ui.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Messages to an assistant's conversation that go out later: at a time, or once the usage limit has reset.
 * Claude, Claude Code, ChatGPT and Gemini conversations that already exist.
 */
object AiQueue {
    class Item(val id: String, val acc: String, val claude: Boolean, val kind: String, val talk: String, val org: String, val title: String,
               val text: String, val at: Long, val reset: Boolean, val tries: Int) {
        fun json(): JSONObject = JSONObject().put("id", id).put("acc", acc).put("claude", claude).put("kind", kind).put("talk", talk).put("org", org)
            .put("title", title).put("text", text).put("at", at).put("reset", reset).put("tries", tries)
        fun later(to: Long, again: Int = tries) = Item(id, acc, claude, kind, talk, org, title, text, to, reset, again)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sp get() = Engine.appContext().getSharedPreferences("booper_aiq", 0)
    private val running = HashSet<String>()
    /** A message is going out right now: the service is to stay up for it. */
    val busy get() = running.isNotEmpty() || Planned.busy
    private var held by mutableStateOf<List<Item>?>(null)
    var items: List<Item>
        get() = held ?: runCatching {
            val a = JSONArray(Safe.unlock(sp.getString("q", "").orEmpty()))
            (0 until a.length()).map { a.getJSONObject(it) }.map { Item(it.getString("id"), it.getString("acc"), it.getBoolean("claude"), it.getString("kind"), it.getString("talk"),
                it.getString("org"), it.getString("title"), it.getString("text"), it.getLong("at"), it.getBoolean("reset"), it.getInt("tries")) }
        }.getOrDefault(emptyList())
        private set(v) { held = v; sp.edit().putString("q", Safe.lock(JSONArray(v.map { it.json() }).toString())).apply() }

    private fun filesKey(id: String) = "queue|$id"
    private fun alarm(i: Item) = Notifier.alarm(maxOf(i.at, System.currentTimeMillis() + 1000), ActionReceiver.AI_LATER, i.id, i.id.hashCode())

    fun add(acc: String, claude: Boolean, kind: String, talk: String, org: String, title: String, text: String, files: List<ClaudeFile>, at: Long, reset: Boolean) {
        val i = Item(java.util.UUID.randomUUID().toString().take(8), acc, claude, kind, talk, org, title, text, at, reset, 0)
        AiDrafts.setFiles(filesKey(i.id), files)
        items = items + i; alarm(i)
    }
    fun remove(id: String) { items = items.filter { it.id != id }; AiDrafts.setFiles(filesKey(id), emptyList()) }
    private fun put(i: Item) { items = items.map { if (it.id == i.id) i else it }; alarm(i) }
    /** Alarms do not live through a restart of the phone or of the app. */
    fun rearm() { runCatching { items.forEach { if (it.id !in running) alarm(it) } } }

    fun run(id: String) {
        val i = items.firstOrNull { it.id == id } ?: return
        if (!running.add(id)) return
        app.booper.service.SyncService.start(Engine.appContext())
        scope.launch {
            try {
                Net.until()
                Engine.wakeWeb(180_000)
                val files = AiDrafts.files(filesKey(id))
                val error = runCatching { if (i.claude) claude(i, files) else page(i, files) }.getOrElse { it.message ?: L("Did not work") }
                when {
                    error == null -> remove(id)
                    error == WAIT -> Unit // moved on by claude()
                    i.tries < 8 -> put(i.later(System.currentTimeMillis() + 60_000L * (i.tries + 1), i.tries + 1))
                    else -> { remove(id); android.widget.Toast.makeText(Engine.appContext(), L("A scheduled message could not be sent") + ": " + error, android.widget.Toast.LENGTH_LONG).show() }
                }
            } finally {
                running.remove(id)
                if ((!busy && !app.booper.data.Prefs.v.backgroundSync && Native.sharing.isEmpty()) || Rest.noService()) app.booper.service.SyncService.stop(Engine.appContext())
            }
        }
    }

    private const val WAIT = "wait"
    /** null when it went out. */
    private suspend fun claude(i: Item, files: List<ClaudeFile>): String? {
        val app = ClaudeApp.of(i.acc)
        app.start()
        if (i.reset) {
            runCatching { app.loadUsage() }
            val full = app.limits.filter { it.percent >= 100 && it.resets > System.currentTimeMillis() }.maxOfOrNull { it.resets }
            if (full != null) { put(i.later(full + 5_000)); return WAIT }
        }
        val t = app.talk(i.talk, i.kind, i.org)
        val seen = t.visible
        t.open()
        withTimeoutOrNull(60_000) { while (t.loading) delay(500); true } ?: return L("The conversation did not open")
        // the same words may stand there turned away already: that is not this message
        fun turned() = t.items.filter { it is ClaudeItem.Said && it.failed && it.text == i.text }.map { it.id }.toSet()
        val before = turned()
        if (!t.send(i.text, files)) return L("Claude is still answering")
        delay(8_000)
        val failed = (turned() - before).isNotEmpty()
        if (!seen) t.close()
        return if (failed) t.problem.ifBlank { L("Not sent") } else null
    }
    private suspend fun page(i: Item, files: List<ClaudeFile>): String? {
        val talk = PageAi.of(i.acc).talk(i.talk, i.title, "", false)
        if (!talk.send(i.text, files)) return L("It is still answering")
        withTimeoutOrNull(150_000) { while (talk.items.any { it.waiting }) delay(500); true }
        return if (talk.items.any { it.failed && it.text == i.text }) talk.problem.ifBlank { L("Not sent") } else null
    }
}
