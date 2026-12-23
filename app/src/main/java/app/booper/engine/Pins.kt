package app.booper.engine

import app.booper.data.Extra
import app.booper.data.Network
import app.booper.data.Store
import app.booper.go.mobile.Mobile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Pinned messages: for everyone on WhatsApp and Telegram, on this phone only elsewhere. */
object Pins {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private fun shared(key: String) = Store.account(key.substringBefore('|'))?.network.let { it == Network.WHATSAPP || it == Network.TELEGRAM }

    fun set(key: String, id: String, out: Boolean, on: Boolean) {
        Extra.setPin(key, id, on)
        if (!shared(key)) return
        io.launch {
            val net = Store.account(key.substringBefore('|'))?.network?.id ?: return@launch
            runCatching { Mobile.pinMessage(key.substringBefore('|'), net, key.substringAfter('|'), id, out, on) }.onFailure {
                kotlinx.coroutines.withContext(Dispatchers.Main) { android.widget.Toast.makeText(Engine.appContext(), app.booper.ui.L("Pinned here only; the network did not take it"), android.widget.Toast.LENGTH_LONG).show() }
            }
        }
    }

    /** Telegram is asked for its pins when a chat opens. */
    fun refresh(key: String) {
        if (Store.account(key.substringBefore('|'))?.network != Network.TELEGRAM) return
        io.launch {
            runCatching { Mobile.pinnedIds(key.substringBefore('|'), "telegram", key.substringAfter('|')) }.getOrNull()
                ?.split(',')?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }?.let { l -> Extra.keep("pin_$key", (Extra.pins(key) + l).distinct()) }
        }
    }
}
