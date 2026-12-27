package app.booper.engine

import app.booper.data.Extra
import app.booper.ui.L
import org.json.JSONArray
import org.json.JSONObject

/** Something that happened in a chat and is no message: who came and went, a changed setting. [names] may hold "" for the user, [by] is null when nobody is named. */
class ChatNote(val kind: String, val ts: Long, val by: String?, val names: List<String>, val value: String, val n: Long)

/** Kept beside the messages, so that nothing counts, announces or answers them. The last hundred of each chat. */
object ChatNotes {
    private const val MOST = 100
    private fun sp() = Engine.appContext().getSharedPreferences("booper_chatnotes", 0)
    private val all = androidx.compose.runtime.mutableStateMapOf<String, List<ChatNote>>()
    private val read = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    var shown: Boolean get() = !Extra.flag("noChatNotes"); set(v) = Extra.set("noChatNotes", !v)

    /** Call it away from the main thread once; [of] shows what is there. */
    @Synchronized fun load(key: String) {
        if (key in read) return
        all[key] = runCatching {
            val a = JSONArray(Safe.unlock(sp().getString(key, "").orEmpty()).ifBlank { "[]" })
            (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
                val l = o.optJSONArray("w"); ChatNote(o.optString("k"), o.optLong("t"), if (o.has("b")) o.optString("b") else null, (0 until (l?.length() ?: 0)).map { l!!.getString(it) }, o.optString("v"), o.optLong("n"))
            }
        }.getOrDefault(emptyList())
        read.add(key)
    }
    fun of(key: String): List<ChatNote> = all[key].orEmpty()

    @Synchronized fun add(key: String, x: ChatNote) {
        load(key)
        val old = all[key].orEmpty()
        // the same news comes again after a lost connection
        if (old.any { it.kind == x.kind && it.names == x.names && it.value == x.value && kotlin.math.abs(it.ts - x.ts) < 2000 }) return
        val l = (old + x).sortedBy { it.ts }.takeLast(MOST); all[key] = l
        sp().edit().putString(key, Safe.lock(JSONArray(l.map { JSONObject().put("k", it.kind).put("t", it.ts).put("w", JSONArray(it.names)).put("v", it.value).put("n", it.n).apply { if (it.by != null) put("b", it.by) } }).toString())).apply()
    }

    private fun name(s: String) = if (s.isEmpty()) L("You") else Contacts.name(s).let { if (Contacts.isLid(it.trimStart('~', '+'))) L("Someone") else it }

    fun words(x: ChatNote): String {
        val who = x.names.map(::name).let { l -> if (l.size > 4) l.take(3).joinToString(", ") + " " + L("and %s more").format((l.size - 3).toString()) else l.joinToString(", ") }
        val by = x.by?.let(::name)
        fun doneBy(t: String) = if (by == null) t else "$t · $by"
        return when (x.kind) {
            "joined" -> L("Joined: %s").format(who)
            "link" -> L("Joined by link: %s").format(who)
            "added" -> doneBy(L("Added: %s").format(who))
            "left" -> L("Left: %s").format(who)
            "removed" -> doneBy(L("Removed: %s").format(who))
            "promoted" -> doneBy(L("Now an admin: %s").format(who))
            "demoted" -> doneBy(L("No longer an admin: %s").format(who))
            "name" -> doneBy(L("New group name: %s").format(x.value))
            "topic" -> doneBy(if (x.value.isBlank()) L("The description was removed") else L("New description: %s").format(x.value.replace('\n', ' ').take(120)))
            "announce" -> doneBy(if (x.n > 0) L("Only admins can write now") else L("Everybody can write now"))
            "locked" -> doneBy(if (x.n > 0) L("Only admins can change the group info now") else L("Everybody can change the group info now"))
            "newlink" -> doneBy(L("The invite link was renewed"))
            "timer" -> doneBy(if (x.n > 0) L("Disappearing messages: %s").format(span(x.n)) else L("Disappearing messages are off"))
            "identity" -> L("The security code changed: a new phone, or WhatsApp was installed again")
            else -> ""
        }
    }

    fun span(secs: Long): String = when {
        secs % 86400 == 0L -> L("%s days").format((secs / 86400).toString())
        secs % 3600 == 0L -> L("%s hours").format((secs / 3600).toString())
        else -> L("%s minutes").format((secs / 60).coerceAtLeast(1).toString())
    }

    /** How long messages stay in this chat, in seconds; 0 for ever, null not known yet. */
    fun timer(key: String): Long? = Extra.text("timer_$key").toLongOrNull()
    fun timer(key: String, secs: Long) { if (timer(key) != secs && (secs > 0 || timer(key) != null)) Extra.put("timer_$key", secs.toString()) }

    /** What a WhatsApp message was most likely written on, told by the shape of its id. */
    fun device(id: String): String = when {
        id.startsWith("3EB0") || (id.startsWith("3E") && id.length == 22) -> "WhatsApp Web"
        id.startsWith("3A") && id.length == 20 -> "iPhone"
        id.startsWith("3F") || id.length == 18 -> L("Computer")
        id.length == 32 || id.length == 21 -> "Android"
        else -> ""
    }
}
