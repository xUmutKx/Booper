package app.booper.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import app.booper.engine.Engine
import app.booper.engine.Safe

/** Small choices and lists that stand beside the main settings. Reading them inside a screen follows their changes. */
object Extra {
    private val sp get() = Engine.appContext().getSharedPreferences("booper_extra", 0)
    private var bump by mutableIntStateOf(0)

    fun flag(k: String, def: Boolean = false): Boolean { bump; return sp.getBoolean(k, def) }
    fun set(k: String, v: Boolean) { sp.edit().putBoolean(k, v).apply(); bump++ }
    fun text(k: String, def: String = ""): String { bump; return sp.getString(k, null) ?: def }
    fun put(k: String, v: String) { if (v.isEmpty()) sp.edit().remove(k).apply() else sp.edit().putString(k, v).apply(); bump++ }
    fun number(k: String, def: Float): Float { bump; return sp.getFloat(k, def) }
    fun put(k: String, v: Float) { sp.edit().putFloat(k, v).apply(); bump++ }
    fun long(k: String): Long { bump; return sp.getLong(k, 0L) }
    fun put(k: String, v: Long) { sp.edit().putLong(k, v).apply(); bump++ }

    /** A list of one-line entries, kept encrypted: some of them quote messages. */
    fun list(k: String): List<String> { bump; return Safe.unlock(sp.getString(k, "").orEmpty()).split('\n').filter { it.isNotEmpty() } }
    fun keep(k: String, l: List<String>) { sp.edit().putString(k, Safe.lock(l.joinToString("\n"))).apply(); bump++ }
    fun toggle(k: String, v: String) { val l = list(k); keep(k, if (v in l) l - v else l + v) }

    fun pins(key: String) = list("pin_$key")
    fun setPin(key: String, id: String, on: Boolean) = keep("pin_$key", pins(key).filter { it != id }.let { if (on) it + id else it })
    fun later(key: String) = list("later_$key")

    /** How fast voice messages of a chat are played. */
    fun speed(key: String) = number("speed_$key", 1f)
}
