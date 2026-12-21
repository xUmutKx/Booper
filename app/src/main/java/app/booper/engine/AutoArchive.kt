package app.booper.engine

import app.booper.data.Prefs
import app.booper.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Beeper-style auto-archive: chats leave the inbox after you read / reply, and come back on the next incoming message. */
object AutoArchive {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private fun sp() = Engine.appContext().getSharedPreferences("autoArchive", 0)
    private fun set(): Set<String> = sp().getStringSet("keys", emptySet()).orEmpty()

    /** Called when a chat is closed. [replied] = the user sent something while it was open. */
    fun onLeave(key: String, replied: Boolean) {
        val mode = Prefs.v.autoArchive
        if (mode == 0 || (mode == 2 && !replied)) return
        val m = Store.meta(key)
        if (m.pinned || m.archived || m.lowPriority) return
        scope.launch {
            delay(Prefs.v.autoArchiveMin * 60_000L)
            if (Engine.visibleChat == key) return@launch
            val last = Store.messages.value[key]?.lastOrNull()
            if (last != null && !last.out && mode == 2) return@launch // they wrote again after our reply
            Store.linked(key).forEach { k -> Store.editMeta(k) { it.copy(archived = true) } }
            sp().edit().putStringSet("keys", set() + Store.linked(key)).apply()
        }
    }

    /** I wrote to an archived chat: bring it back to the inbox. */
    fun onOutgoing(key: String) {
        val m = Store.meta(key)
        if (!m.archived || m.lowPriority) return
        Store.linked(key).forEach { k -> Store.editMeta(k) { it.copy(archived = false) } }
        sp().edit().putStringSet("keys", set() - Store.linked(key).toSet()).apply()
    }

    /** Incoming message: bring an auto-archived chat back. */
    fun onIncoming(key: String) {
        // any archived chat comes back on a new message, except low-priority ones (and muted ones, like Beeper)
        val m = Store.meta(key)
        if (m.archived && !m.lowPriority && !m.muted) {
            Store.linked(key).forEach { k -> Store.editMeta(k) { it.copy(archived = false) } }
            sp().edit().putStringSet("keys", set() - Store.linked(key).toSet()).apply()
            return
        }
        val s = set(); if (key !in s) return
        Store.linked(key).forEach { k -> Store.editMeta(k) { it.copy(archived = false) } }
        sp().edit().putStringSet("keys", s - Store.linked(key).toSet()).apply()
    }
}
