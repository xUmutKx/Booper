package app.booper.engine

import app.booper.data.Extra
import app.booper.data.Store

/** Messages that wait for the other person: to be sent when they are online, or dropped when they write first. */
object Later {
    private const val ON = "whenOnline"
    private const val UNLESS = "unlessReply"

    fun waiting(): List<String> = Extra.list(ON).map { it.substringBefore('\t') }.distinct()

    fun whenOnline(key: String, text: String) {
        Extra.keep(ON, Extra.list(ON) + "$key\t${text.replace("\n", "\u0001")}")
        Native.watch(key.substringBefore('|'))
    }

    @Synchronized fun online(key: String) {
        val all = Extra.list(ON)
        val due = all.filter { it.substringBefore('\t') == key }
        if (due.isEmpty()) return
        Extra.keep(ON, all - due.toSet())
        due.forEach { Engine.send(key, it.substringAfter('\t').replace("\u0001", "\n")) }
        Native.watch(key.substringBefore('|'))
    }

    /** The scheduled message [id] is not sent when the chat answers before its time. */
    fun unlessReply(id: String) = Extra.keep(UNLESS, Extra.list(UNLESS) + "$id\t${System.currentTimeMillis()}")

    fun answered(id: String, key: String): Boolean {
        val all = Extra.list(UNLESS)
        val mine = all.firstOrNull { it.substringBefore('\t') == id } ?: return false
        Extra.keep(UNLESS, all - mine)
        val since = mine.substringAfter('\t').toLongOrNull() ?: return false
        return Store.linked(key).any { k -> Store.messages.value[k].orEmpty().any { !it.out && it.ts > since } }
    }
}
