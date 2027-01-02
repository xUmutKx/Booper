package app.booper.engine

import androidx.compose.runtime.mutableStateMapOf
import org.json.JSONArray
import org.json.JSONObject

/** The way a live location has gone, as far as its updates reached this phone: one line of points for each shared message. */
object Trail {
    private val ways by lazy { mutableStateMapOf<String, List<Pair<Double, Double>>>().apply { putAll(read()) } }
    /** The order they were begun in; only the newest are kept. */
    private val order by lazy { ArrayList(ways.keys) }
    private val out = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val at = Regex("^Location Live location https://maps\\.google\\.com/\\?q=(-?[\\d.]+),(-?[\\d.]+)")
    private fun store() = Engine.appContext().getSharedPreferences("booper_trail", 0)

    /** Latitude and longitude, oldest first. */
    fun of(id: String): List<Pair<Double, Double>> = ways[id].orEmpty()

    @Synchronized fun add(id: String, text: String) {
        val m = at.find(text) ?: return
        val p = (m.groupValues[1].toDoubleOrNull() ?: return) to (m.groupValues[2].toDoubleOrNull() ?: return)
        val l = ways[id].orEmpty()
        // standing still adds nothing: about five metres at least
        if (l.isNotEmpty() && Math.abs(l.last().first - p.first) < 0.00005 && Math.abs(l.last().second - p.second) < 0.00005) return
        if (l.isEmpty()) { order.remove(id); order.add(id); while (order.size > 20) ways.remove(order.removeAt(0)) }
        ways[id] = (l + p).takeLast(600)
        val now = order.mapNotNull { k -> ways[k]?.let { k to it } }
        out.execute { runCatching {
            val o = JSONObject()
            now.forEach { (k, v) -> o.put(k, JSONArray(v.flatMap { listOf(it.first, it.second) })) }
            store().edit().putString("ways", Safe.lock(o.toString())).apply()
        } }
    }

    private fun read(): Map<String, List<Pair<Double, Double>>> = runCatching {
        val o = JSONObject(Safe.unlock(store().getString("ways", "").orEmpty()))
        o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { a -> (0 until a.length() / 2).map { a.getDouble(it * 2) to a.getDouble(it * 2 + 1) } } }
    }.getOrDefault(emptyMap())
}
