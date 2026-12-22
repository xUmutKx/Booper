package app.booper.data

/**
 * One timeline for merged chats. The same person can exist under two ids (phone number and hidden id),
 * so both chats may hold the same message: every message is shown once, keeping the best copy.
 */
object Timeline {
    private val fileEmoji = listOf("📄", "📎", "🗎", "📁")
    private const val WINDOW = 3000L

    /** A real file card beats other media, which beats a text copy; an unsent placeholder loses to everything. */
    private fun score(m: Message): Int {
        val s = when { m.media.any { it.type == "file" } -> 4; m.media.isNotEmpty() -> 3; else -> 1 }
        return if (m.id.startsWith("pending_")) s else s + 10
    }

    /** Set when the message is, or stands for, a file: the file name in lower case. */
    private fun fileName(m: Message): String? {
        m.media.firstOrNull { it.type == "file" }?.let { return it.dur.substringBefore('|').trim().lowercase() }
        val t = m.text.trim()
        val e = fileEmoji.firstOrNull { t.startsWith(it) } ?: return null
        return t.removePrefix(e).trim().lineSequence().first().trim().lowercase()
    }

    private fun content(m: Message): String = fileName(m)?.let { "f:$it" }
        ?: if (m.media.isNotEmpty()) "m:${m.media[0].type}:${m.text.trim()}" else "t:${m.text.trim()}"

    /**
     * Telegram messages sent from here used to be kept twice: under a made-up "local…" id and, once the history was
     * read, under Telegram's own. The made-up one goes where the real one is here; each real one stands for one.
     */
    fun withoutLocalTwins(l: List<Message>): List<Message> {
        if (l.none { it.id.startsWith("local") }) return l
        val real = l.filter { it.out && !it.id.startsWith("local") && !it.id.startsWith("pending_") }.groupBy { it.text.trim() }
        val taken = HashSet<String>()
        return l.filterNot { m ->
            if (!m.id.startsWith("local")) return@filterNot false
            val twin = real[m.text.trim()]?.filter { it.id !in taken && kotlin.math.abs(it.ts - m.ts) < 5 * 60_000 }?.minByOrNull { kotlin.math.abs(it.ts - m.ts) }
            twin?.also { taken.add(it.id) } != null
        }
    }

    /** Returns the messages (oldest first) and, for each message id, the chat key it comes from. */
    fun merge(lists: List<Pair<String, List<Message>>>): Pair<List<Message>, Map<String, String>> {
        val byId = LinkedHashMap<String, Pair<String, Message>>()
        for ((key, l) in lists) for (m in l) {
            val old = byId[m.id]
            if (old == null || score(m) > score(old.second)) byId[m.id] = key to m
        }
        val out = ArrayList<Pair<String, Message>>(byId.size)
        for (e in byId.values.sortedBy { it.second.ts }) {
            val (key, m) = e
            var dup = -1
            var i = out.size - 1
            while (i >= 0 && m.ts - out[i].second.ts <= WINDOW) {
                val (k2, o) = out[i]
                // identical content counts only across two chats (a person may well send "ok" twice);
                // a text copy of a file next to its file card is a duplicate anywhere
                val fileCopy = m.media.isEmpty() != o.media.isEmpty() && fileName(m) != null
                if (m.ts > 0 && m.out == o.out && (k2 != key || fileCopy) && content(m) == content(o)) { dup = i; break }
                i--
            }
            if (dup < 0) out.add(e) else if (score(m) > score(out[dup].second)) out[dup] = e
        }
        return out.map { it.second } to out.associate { it.second.id to it.first }
    }
}
