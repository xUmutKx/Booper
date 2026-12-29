package app.booper.engine

import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/** Whether the phone has a connection. Without one nothing is asked, loaded or tried again: it waits here and goes on when it is back. */
object Net {
    private val main = Handler(Looper.getMainLooper())
    private val now = MutableStateFlow(true)
    private var there = true
    private var shut = false
    private val gone = Runnable { now.value = false; core(false); Engine.online(false) }
    /** The direct connections (WhatsApp, Discord, Signal, Instagram) wait as well. */
    private fun core(on: Boolean) { runCatching { app.booper.go.mobile.Mobile.setOnline(on) } }
    val state: StateFlow<Boolean> get() { begun; return now }
    val on get() = state.value

    private val begun: Boolean by lazy {
        runCatching {
            val cm = Engine.appContext().getSystemService(ConnectivityManager::class.java)
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(n: Network) = tell { there = true }
                override fun onLost(n: Network) = tell { there = false }
                // the phone sleeps deeply and lets nobody out
                override fun onBlockedStatusChanged(n: Network, blocked: Boolean) = tell { shut = blocked }
            })
            // nothing is told when there is no network to begin with
            if (cm.activeNetwork == null) tell { there = false }
        }
        true
    }
    private fun tell(f: () -> Unit) { main.post {
        f(); main.removeCallbacks(gone)
        // from Wi-Fi to mobile data there is a moment without either
        if (there && !shut) { if (!now.value) { now.value = true; core(true); Engine.online(true); Outbox.start(); MediaOut.start() } } else main.postDelayed(gone, 1_500)
    } }

    suspend fun until() { if (!on) state.first { it } }
}
