package app.booper.ui

import androidx.compose.runtime.mutableStateMapOf
import app.booper.engine.Engine

/** The newest words of Claude's conversations, for the inbox. Two merged conversations show the newer of both. */
internal object ClaudeLast {
    private fun sp() = Engine.appContext().getSharedPreferences("booper_cllast", 0)
    private val seen = mutableStateMapOf<String, Pair<Long, String>>()
    @Volatile private var read = false
    private fun bare(id: String) = id.removePrefix("cse_").removePrefix("session_")
    private fun load() {
        if (read) return
        read = true
        sp().all.forEach { (k, v) -> (v as? String)?.let { seen[k] = (it.substringBefore('|').toLongOrNull() ?: 0L) to it.substringAfter('|') } }
    }
    fun put(acc: String, kind: String, id: String, at: Long, text: String) {
        if (id.isEmpty() || text.isBlank()) return
        load()
        val k = "$acc|$kind|${bare(id)}"; val old = seen[k]
        if (old != null && (old.first > at || old.second == text.take(300))) return
        val now = at to text.trim().replace(Regex("\\s*\\n\\s*"), " ").replace(Regex("\\*\\*|`+"), "").take(300)
        seen[k] = now
        val e = sp().edit()
        if (seen.size > 200) seen.entries.sortedBy { it.value.first }.take(60).map { it.key }.forEach { seen.remove(it); e.remove(it) }
        e.putString(k, "${now.first}|${now.second}").apply()
    }
    /** What the inbox shows under the conversation at [path]; null when nothing is known of it here. */
    fun of(acc: String, path: String): String? = newest(acc, path)?.second
    fun at(acc: String, path: String): Long = newest(acc, path)?.first ?: 0L
    private fun newest(acc: String, path: String): Pair<Long, String>? {
        val (kind, id) = when {
            path.startsWith("/code/") -> "code" to bare(path.removePrefix("/code/").substringBefore('/').substringBefore('?'))
            path.startsWith("/chat/") -> "chat" to path.removePrefix("/chat/").substringBefore('/').substringBefore('?')
            else -> return null
        }
        load()
        val mate = ClaudeJoin.of(acc, kind, id)
        return listOfNotNull(seen["$acc|$kind|$id"], mate?.let { seen["${it.acc}|$kind|${bare(it.id)}"] }).maxByOrNull { it.first }
    }
}
