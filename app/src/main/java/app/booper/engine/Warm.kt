package app.booper.engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock

/**
 * How warm the phone is: 0 as usual, 1 warm, 2 hot. Android's own answer comes late (it stays "none" while a phone already
 * refuses to charge), so the battery's temperature counts too.
 */
object Warm {
    @Volatile private var at = 0L
    @Volatile private var last = 0

    fun level(c: Context): Int {
        val now = SystemClock.elapsedRealtime()
        if (at != 0L && now - at < 10_000) return last
        at = now
        val heat = runCatching {
            c.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        }.getOrDefault(0)
        val said = if (Build.VERSION.SDK_INT >= 29) runCatching { c.getSystemService(PowerManager::class.java).currentThermalStatus }.getOrDefault(0) else 0
        // it has to cool down by a degree before it counts as cool again, so that it does not go back and forth
        val less = if (last > 0) 10 else 0
        last = if (heat >= 410 - (if (last == 2) 10 else 0) || said >= PowerManager.THERMAL_STATUS_SEVERE) 2 else if (heat >= 380 - less || said >= PowerManager.THERMAL_STATUS_MODERATE) 1 else 0
        return last
    }
}
