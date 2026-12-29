package app.booper.ui

import app.booper.data.Media
import app.booper.data.Store
import app.booper.engine.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The numbered parts of a file (.001, .002 …) that came in a chat, put together again. */
internal object Joined {
    private val part = Regex("^(.+)\\.(\\d{3})$")
    /** The name of the whole and the number of this part; null for a file that is none. */
    fun of(name: String): Pair<String, Int>? = part.find(name)?.let { it.groupValues[1] to it.groupValues[2].toInt() }?.takeIf { it.second > 0 }

    class Piece(val key: String, val md: Media, val n: Int, val said: String)
    /** The same file may have been sent twice: a number that comes again begins the next sending. [all] is in the order it came. */
    fun set(all: List<Piece>, src: String): List<Piece> {
        val sets = ArrayList<ArrayList<Piece>>()
        all.forEach { p -> if (sets.isEmpty() || sets.last().any { it.n == p.n }) sets.add(ArrayList()); sets.last().add(p) }
        return sets.firstOrNull { l -> l.any { it.md.src == src } }.orEmpty().sortedBy { it.n }
    }
    /** The first number that is not there. How many there are stands with the first part when Booper cut the file. */
    fun missing(l: List<Piece>): Int? {
        val most = maxOf(l.maxOfOrNull { it.n } ?: 1, l.firstOrNull { it.n == 1 }?.said?.let { Regex("^(\\d{1,3}) ").find(it) }?.groupValues?.get(1)?.toInt() ?: 0)
        return (1..most).firstOrNull { n -> l.none { it.n == n } }
    }

    suspend fun whole(chat: String, src: String, name: String): File {
        val all = Store.linked(chat).flatMap { k -> Store.messages.value[k].orEmpty().map { k to it } }.sortedBy { it.second.ts }
            .flatMap { (k, m) -> m.media.filter { it.type == "file" }.mapNotNull { md -> of(md.dur.substringBefore('|'))?.takeIf { it.first == name }?.let { Piece(k, md, it.second, m.text.trim()) } } }
        val l = set(all, src)
        missing(l)?.let { error(L("Part %d is not in this chat").format(it)) }
        val to = File(Engine.appContext().cacheDir, "media/joined/" + Engine.hash(chat + l.joinToString("|") { it.md.src }) + "/" + name.substringAfterLast('/').takeLast(120))
        if (to.length() > 0) return to
        val files = l.map { p -> messageFile(p.key, p.md) ?: error(L("Part %d could not be downloaded").format(p.n)) }
        return withContext(Dispatchers.IO) {
            to.parentFile?.mkdirs(); val half = File(to.path + ".part")
            try {
                half.outputStream().buffered().use { o -> files.forEach { f -> f.inputStream().use { it.copyTo(o) } } }
                // these say themselves whether their end is there
                if (name.substringAfterLast('.').lowercase() in setOf("apk", "apks", "xapk", "zip", "docx", "xlsx", "pptx")) runCatching { java.util.zip.ZipFile(half).close() }.onFailure { error(L("The parts do not make a whole file; the last one may be missing")) }
                if (!half.renameTo(to)) error(L("Couldn't save"))
            } finally { half.delete() }
            to
        }
    }
}
