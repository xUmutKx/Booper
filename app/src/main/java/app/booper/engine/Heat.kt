package app.booper.engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import app.booper.ui.Nav
import app.booper.ui.Screen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** What keeps the phone at work while Booper is on the screen: measured a few times after opening, then once a minute, and kept for three days. */
object Heat {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** When the screen was last touched. */
    @Volatile var touched = SystemClock.uptimeMillis()
        set(v) { field = v; if (still.value) still.value = false; if (!watching) watchStill() }
    /** Nobody has touched the screen for a while: what only moves for show stands still. */
    val idle get() = SystemClock.uptimeMillis() - touched > 20_000
    /** [idle] as something to wait on: true once nobody has touched the screen for a while, false with the next touch. */
    val still = kotlinx.coroutines.flow.MutableStateFlow(false)
    @Volatile private var watching = false
    private fun watchStill() { watching = true; io.launch { try { while (!idle) delay(maxOf(500L, 20_500 - (SystemClock.uptimeMillis() - touched))); still.value = true } finally { watching = false } } }
    /** While nobody touches the screen: waits for the next touch. Returns at once otherwise. */
    suspend fun rest() { if (!idle) return; if (!watching) watchStill(); still.first { it }; still.first { !it } }
    private val shown = AtomicLong()
    /** One picture was drawn: how long the main thread worked on it. */
    fun frame(m: android.view.FrameMetrics) {
        frames.incrementAndGet()
        shown.addAndGet(intArrayOf(android.view.FrameMetrics.INPUT_HANDLING_DURATION, android.view.FrameMetrics.ANIMATION_DURATION, android.view.FrameMetrics.LAYOUT_MEASURE_DURATION, android.view.FrameMetrics.DRAW_DURATION).sumOf { m.getMetric(it).coerceAtLeast(0) })
    }
    /** Pictures drawn on the screen since the last look. */
    val frames = AtomicInteger()
    private val hole = AtomicLong()
    /** Milliseconds of the processor that drawing the black hole took. */
    fun drew(ms: Long) { hole.addAndGet(ms) }

    /** [load]: the processor, 100 is one whole core; [parts] is made of it. [pages]: how long each hidden page kept its scripts busy, in the same measure. */
    class Look(val at: Long, val span: Int, val screen: String, val heat: Float, val mA: Int, val load: Float, val frames: Int, val parts: Map<String, Float>, val pages: Map<String, Float>, val open: Int, /** It hung on the charger. */ val plugged: Boolean = false, /** How bright the screen was set, 0 to 100; -1 when that is not told. */ val bright: Int = -1, /** Which of the other screens. */ val name: String = "")

    private fun file() = File(Engine.appContext().filesDir, "heat.log")
    private var begun = false
    @Synchronized fun start() {
        if (begun) return; begun = true
        io.launch {
            while (true) {
                Engine.front.first { it > 0 }
                // the first moments are the busiest
                val spans = ArrayDeque(listOf(10, 20, 30))
                mark(); frames.set(0); hole.set(0); shown.set(0); pages()
                while (Engine.front.value > 0) {
                    val s = spans.removeFirstOrNull() ?: 60
                    val gone = withTimeoutOrNull(s * 1000L) { Engine.front.first { it <= 0 } } != null
                    if (gone) break
                    runCatching { look(s) }
                }
                delay(1000)
            }
        }
    }

    private var threads = emptyMap<Int, Pair<String, Long>>()
    private var cpu = 0L
    private var at = 0L
    /** The name and the milliseconds of every thread of Booper. */
    private fun read(): Map<Int, Pair<String, Long>> = File("/proc/self/task").list().orEmpty().mapNotNull { t ->
        runCatching {
            val l = File("/proc/self/task/$t/stat").readText(); val e = l.lastIndexOf(')'); val f = l.substring(e + 2).split(' ')
            // the 14th and 15th of the line, in hundredths of a second
            t.toInt() to (l.substring(l.indexOf('(') + 1, e) to (f[11].toLong() + f[12].toLong()) * 10)
        }.getOrNull()
    }.toMap()
    private fun mark() { threads = read(); cpu = Process.getElapsedCpuTime(); at = SystemClock.elapsedRealtime() }
    private fun part(id: Int, n: String) = when {
        id == Process.myPid() -> "screen"
        n.startsWith("RenderThread") || n.startsWith("hwui") || n.startsWith("mali") || n.startsWith("GPU") -> "draw"
        n.startsWith("Chrome") || n.startsWith("Cr") || n.startsWith("ThreadPool") || n.startsWith("Viz") || n.startsWith("Network") || n.startsWith("CompositorTile") -> "web"
        n.startsWith("Default") || n.startsWith("kotlinx") -> "work"
        n.startsWith("Jit") || n.startsWith("Heap") || n.startsWith("Finalizer") || n.startsWith("Reference") || n.startsWith("Profile") -> "system"
        else -> "other"
    }

    /** Asks every open page how long its scripts were busy since the last time. */
    private suspend fun pages(): Map<String, Long> = withContext(Dispatchers.Main) {
        val said = Engine.open().map { (net, web) ->
            val d = CompletableDeferred<Long>()
            runCatching { web.evaluateJavascript("window.__booperLoad?__booperLoad():0") { d.complete(it?.toDoubleOrNull()?.toLong() ?: 0L) } }.onFailure { d.complete(0) }
            net to d
        }
        val sum = HashMap<String, Long>()
        withTimeoutOrNull(3000) { said.forEach { (n, d) -> sum[n] = (sum[n] ?: 0L) + d.await() } }
        sum
    }

    private suspend fun look(s: Int) {
        val c = Engine.appContext()
        val old = threads; val was = cpu; val from = at; mark()
        val span = (at - from).coerceAtLeast(1000)
        fun share(ms: Long) = ms * 100f / span
        val sum = HashMap<String, Long>()
        threads.forEach { (id, x) -> val b = old[id]?.takeIf { it.first == x.first }?.second ?: 0L; if (x.second > b) part(id, x.first).let { sum[it] = (sum[it] ?: 0L) + x.second - b } }
        val h = hole.getAndSet(0)
        if (h > 0) { sum["work"] = ((sum["work"] ?: 0L) - h).coerceAtLeast(0); sum["hole"] = h }
        // what the main thread did for the pictures, apart from everything else it is asked to do
        val main = sum["screen"] ?: 0L; val drawn = minOf(shown.getAndSet(0) / 1_000_000, main)
        if (drawn > 0) { sum["screen"] = drawn; if (main > drawn) sum["main"] = main - drawn } else if (main > 0) { sum.remove("screen"); sum["main"] = main }
        val battery = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val now = runCatching { c.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }.getOrDefault(0)
        // some phones say it in thousandths, some with a sign and some without; while it charges it says nothing about Booper
        val mA = if (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 || now == Int.MIN_VALUE) 0 else kotlin.math.abs(now).let { if (it > 20_000) it / 1000 else it }
        val busy = pages(); val (screen, name) = withContext(Dispatchers.Main) { where().let { it to if (it == "more") Nav.stack.lastOrNull()?.toString().orEmpty().substringBefore('(').substringBefore('@').substringAfterLast('.').take(24) else "" } }
        val bright = runCatching { android.provider.Settings.System.getInt(c.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) * 100 / 255 }.getOrDefault(-1)
        val o = JSONObject().put("t", System.currentTimeMillis()).put("s", s).put("w", screen).put("c", (battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0).put("m", mA)
            .put("l", share(cpu - was).toDouble()).put("f", (frames.getAndSet(0) * 1000L / span).toInt()).put("o", withContext(Dispatchers.Main) { Engine.open().size })
            .put("x", (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0).put("b", bright).put("n", name)
            .put("p", JSONObject().also { p -> sum.forEach { (k, v) -> p.put(k, share(v).toDouble()) } })
            .put("g", JSONObject().also { g -> busy.forEach { (k, v) -> g.put(k, share(v).toDouble()) } })
        synchronized(this) {
            val f = file()
            if (f.length() > 900_000) { val l = f.readLines(); f.writeText(l.takeLast(l.size / 2).joinToString("\n", postfix = "\n")) }
            f.appendText(o.toString() + "\n")
        }
    }
    /** Which kind of screen is open; never whose. */
    private fun where(): String = when (Nav.stack.lastOrNull()) {
        null, is Screen.Inbox -> "inbox"
        is Screen.Chat, is Screen.Split -> "chat"
        is Screen.Claude, is Screen.ClaudeTalk, is Screen.Duet -> "claude"
        is Screen.Ai, is Screen.AiTalk, is Screen.Notebook, is Screen.Notebooks, is Screen.Codex, is Screen.CodexTask -> "ai"
        is Screen.Web, is Screen.Login, is Screen.Link, is Screen.Look, is Screen.Discord -> "page"
        is Screen.Video, is Screen.Gallery, is Screen.MediaView, is Screen.PhotoStack -> "media"
        else -> "more"
    }

    fun all(hours: Int): List<Look> {
        val from = System.currentTimeMillis() - minOf(hours, 72) * 3600_000L
        val l = synchronized(this) { runCatching { file().readLines() }.getOrDefault(emptyList()) }
        fun JSONObject.nums(k: String) = optJSONObject(k)?.let { o -> o.keys().asSequence().associateWith { o.optDouble(it, 0.0).toFloat() } }.orEmpty()
        return l.mapNotNull { x -> runCatching { JSONObject(x) }.getOrNull()?.takeIf { it.optLong("t") > from }?.let { o ->
            Look(o.optLong("t"), o.optInt("s", 60), o.optString("w"), o.optDouble("c", 0.0).toFloat(), o.optInt("m"), o.optDouble("l", 0.0).toFloat(), o.optInt("f"), o.nums("p"), o.nums("g"), o.optInt("o"), o.optBoolean("x"), o.optInt("b", -1), o.optString("n")) } }
    }
    fun clear() = synchronized(this) { file().delete() }

    /** The middle of [f], each look weighing as long as it lasted. */
    fun mean(l: List<Look>, f: (Look) -> Float): Float { val s = l.sumOf { it.span }; return if (s == 0) 0f else (l.sumOf { f(it).toDouble() * it.span } / s).toFloat() }
    /** What each name in [of] took on average, most first. */
    fun shares(l: List<Look>, of: (Look) -> Map<String, Float>) = l.flatMap { of(it).keys }.distinct().map { k -> k to mean(l) { of(it)[k] ?: 0f } }.filter { it.second >= 0.05f }.sortedByDescending { it.second }

    /** All of it as text, to be sent: numbers and kinds of screens only. */
    fun text(c: Context, hours: Int): String = buildString {
        val l = all(hours)
        appendLine("Booper ${app.booper.BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MODEL} · $hours h")
        appendLine("looks ${l.size}, load ${mean(l) { it.load }.toInt()}%, frames ${mean(l) { it.frames.toFloat() }.toInt()}/s, warm level ${Warm.level(c)}")
        l.filter { it.plugged }.sumOf { it.span }.let { if (it > 0) appendLine("on the charger: ${it / 60} min of ${l.sumOf { x -> x.span } / 60}") }
        fun list(t: String, x: List<Pair<String, Float>>) { if (x.isNotEmpty()) appendLine("$t: " + x.joinToString { "${it.first} ${"%.1f".format(java.util.Locale.US, it.second)}%" }) }
        list("parts", shares(l) { it.parts }); list("pages", shares(l) { it.pages })
        l.groupBy { it.screen }.forEach { (s, x) -> appendLine("screen $s: ${x.sumOf { it.span } / 60} min, load ${mean(x) { it.load }.toInt()}%, frames ${mean(x) { it.frames.toFloat() }.toInt()}/s") }
        appendLine("\ntime  span screen  °C  mA  load  frames  open  brightness | parts | pages")
        val day = java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.US)
        fun few(m: Map<String, Float>) = m.entries.sortedByDescending { it.value }.joinToString(" ") { "${it.key}=${it.value.toInt()}" }
        l.takeLast(600).forEach { appendLine("${day.format(java.util.Date(it.at))} ${it.span}s ${it.screen}${if (it.name.isEmpty()) "" else ":" + it.name} ${it.heat} ${if (it.plugged) "charging" else it.mA.toString()} ${it.load.toInt()} ${it.frames} ${it.open} ${if (it.bright < 0) "?" else "${it.bright}%"} | ${few(it.parts)} | ${few(it.pages)}") }
    }
}
