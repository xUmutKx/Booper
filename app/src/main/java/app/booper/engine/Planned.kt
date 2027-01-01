package app.booper.engine

import android.content.Context
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.service.ActionReceiver
import app.booper.ui.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Something for Instagram that only has to be sent: a film with its cover, one picture, or several for an album. */
class IgReady(val kind: String, val caption: String, val track: String, val more: String, val pics: List<Triple<ByteArray, Int, Int>> = emptyList(), val film: ByteArray? = null, val cover: ByteArray? = null) {
    /** Sends it; [step] is told which picture of an album is on its way. Not for the main thread. */
    fun send(acc: String, step: (Int) -> Unit = {}) {
        if (film != null) { Native.igShareVideo(acc, kind, film, cover!!, caption, more); return }
        if (pics.size == 1) { val (b, w, h) = pics[0]; Native.igShare(acc, kind, b, w, h, caption, track, more); return }
        val sent = JSONArray()
        pics.forEachIndexed { i, (b, w, h) -> step(i + 1); sent.put(JSONObject().put("id", Native.igUpload(acc, b)).put("w", w).put("h", h)) }
        Native.igAlbum(acc, sent.toString(), caption, more)
    }
}

/** Posts and stories for Instagram that go out at a set time. They are made ready beforehand and wait as files of the app. */
object Planned {
    /** [going]: it was on its way when it was last heard of, so it may be out already. [problem]: why it did not go; it then waits for the user. */
    class Item(val id: String, val acc: String, val kind: String, val caption: String, val at: Long, val tries: Int, val going: Boolean, val problem: String, private val rest: JSONObject) {
        fun json(): JSONObject = JSONObject().put("id", id).put("acc", acc).put("kind", kind).put("caption", caption).put("at", at).put("tries", tries).put("going", going).put("problem", problem).put("rest", rest)
        fun turned(at: Long = this.at, tries: Int = this.tries, going: Boolean = false, problem: String = "") = Item(id, acc, kind, caption, at, tries, going, problem, rest)
        /** A picture to show it by. */
        val face: File get() = File(dir(id), if (rest.optBoolean("film")) "cover.jpg" else "0.jpg")
        fun ready(): IgReady { val d = dir(id); val film = rest.optBoolean("film"); val p = rest.optJSONArray("pics") ?: JSONArray()
            return IgReady(kind, caption, rest.optString("track"), rest.optString("more"), (0 until p.length()).map { Triple(File(d, "$it.jpg").readBytes(), p.getJSONArray(it).getInt(0), p.getJSONArray(it).getInt(1)) },
                if (film) File(d, "film.mp4").readBytes() else null, if (film) File(d, "cover.jpg").readBytes() else null) }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sp get() = Engine.appContext().getSharedPreferences("booper_planned", 0)
    private val running = HashSet<String>()
    val busy get() = running.isNotEmpty()
    fun on(id: String) = id in running
    private fun dir(id: String) = File(Engine.appContext().filesDir, "planned/$id")
    private var held by mutableStateOf<List<Item>?>(null)
    var items: List<Item>
        get() = held ?: runCatching { val a = JSONArray(Safe.unlock(sp.getString("q", "").orEmpty())); (0 until a.length()).map { a.getJSONObject(it) }.map {
            Item(it.getString("id"), it.getString("acc"), it.getString("kind"), it.getString("caption"), it.getLong("at"), it.getInt("tries"), it.getBoolean("going"), it.getString("problem"), it.getJSONObject("rest")) } }.getOrDefault(emptyList())
        private set(v) { held = v; sp.edit().putString("q", Safe.lock(JSONArray(v.map { it.json() }).toString())).commit() }

    private fun alarm(i: Item) = Notifier.alarm(maxOf(i.at, System.currentTimeMillis() + 1000), ActionReceiver.IG_LATER, i.id, i.id.hashCode())

    /** Keeps [r] until [at]. The files are written away from the main thread, the rest is called on it. */
    fun write(id: String, r: IgReady): JSONObject {
        val d = dir(id); d.mkdirs()
        r.pics.forEachIndexed { i, p -> File(d, "$i.jpg").writeBytes(p.first) }
        r.film?.let { File(d, "film.mp4").writeBytes(it) }; r.cover?.let { File(d, "cover.jpg").writeBytes(it) }
        return JSONObject().put("film", r.film != null).put("track", r.track).put("more", r.more).put("pics", JSONArray(r.pics.map { JSONArray(listOf(it.second, it.third)) }))
    }
    fun add(id: String, acc: String, r: IgReady, rest: JSONObject, at: Long) { val i = Item(id, acc, r.kind, r.caption, at, 0, false, "", rest); items = items + i; alarm(i) }
    fun remove(id: String) { if (on(id)) return; items = items.filter { it.id != id }; Thread { dir(id).deleteRecursively() }.start() }
    private fun put(i: Item) { items = items.map { if (it.id == i.id) i else it } }
    fun now(id: String) { val i = items.firstOrNull { it.id == id } ?: return; put(i.turned(System.currentTimeMillis(), 0)); run(id) }

    /** Alarms do not live through a restart of the phone or of the app. What was on its way then is not sent a second time by itself. */
    fun rearm() { runCatching { items.forEach { i -> if (on(i.id) || i.problem.isNotEmpty()) return@forEach; if (i.going) fail(i, CUT) else alarm(i) } } }
    private const val CUT = "Booper was closed while it was being shared. Look on Instagram whether it is there before you send it again."
    private fun fail(i: Item, why: String) { put(i.turned(problem = why)); Notifier.planned(i.id, L("Not shared on Instagram"), L(why)) }

    fun run(id: String) {
        val i = items.firstOrNull { it.id == id } ?: return
        if (i.problem.isNotEmpty() || !running.add(id)) return
        val c = Engine.appContext()
        app.booper.service.SyncService.start(c)
        val awake = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "booper:planned").apply { setReferenceCounted(false); acquire(15 * 60_000L) }
        scope.launch {
            try {
                Net.until()
                // whether Instagram answers at all is found out first: a post itself is only sent once
                val there = kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { Native.igMe(i.acc) } }
                if (there.isFailure) {
                    if (i.tries < 6) { val n = i.turned(System.currentTimeMillis() + 3 * 60_000L * (i.tries + 1), i.tries + 1); put(n); alarm(n) } else fail(i, there.exceptionOrNull()?.message ?: "Instagram")
                    return@launch
                }
                put(i.turned(going = true))
                kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { i.ready().send(i.acc) } }
                    .onSuccess { running.remove(id); remove(id); Notifier.planned(id, L("Shared on Instagram"), i.caption.ifBlank { L(if (i.kind == "story") "Story" else "Post") }) }
                    .onFailure { fail(i, it.message ?: "Instagram") }
            } finally {
                running.remove(id); runCatching { awake.release() }
                if ((!AiQueue.busy && !app.booper.data.Prefs.v.backgroundSync && Native.sharing.isEmpty()) || Rest.noService()) app.booper.service.SyncService.stop(c)
            }
        }
    }
}
