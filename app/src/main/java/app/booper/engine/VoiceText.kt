package app.booper.engine

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import app.booper.data.Network
import app.booper.data.Store
import java.util.concurrent.atomic.AtomicBoolean
import app.booper.ui.L
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Writes voice messages out as text: on the phone itself (Vosk; the speech model of a language is downloaded once),
 * or, when chosen, by the user's own AI account.
 */
object VoiceText {
    class Pack(val code: String, val file: String, val mb: Int, val md5: String)
    val packs = listOf(
        Pack("tr", "vosk-model-small-tr-0.3", 35, "198511631860597639a0ebf779263fcf"),
        Pack("en", "vosk-model-small-en-us-0.15", 40, "09ab50ccd62b674cbaa231b825f9c1cb"),
        Pack("de", "vosk-model-small-de-0.15", 45, "4f21f92c0897b48287ef8839420608eb"),
        Pack("fr", "vosk-model-small-fr-0.22", 41, "8873b1234503f6edd55f54bfff31cf3e"),
        Pack("es", "vosk-model-small-es-0.42", 38, "2d5c94f9859a84881a0ef744738ebd31"),
        Pack("it", "vosk-model-small-it-0.22", 48, "fbd8f9c72cbb8c3dfa3e4581bd3585f4"),
        Pack("nl", "vosk-model-small-nl-0.22", 39, "4582e1f20d6849099da08511f9797017"),
        Pack("pt", "vosk-model-small-pt-0.3", 31, "458c69371c5a0b9ab6ee8fa417bf89da"),
        Pack("ru", "vosk-model-small-ru-0.22", 45, "d1759dc83eb8fd87850129afbd9f4b7b"),
    )
    /** Message id -> what was said, or how far it is. */
    val shown = mutableStateMapOf<String, String>()
    private val busy = java.util.Collections.synchronizedSet(HashSet<String>())
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    /** "phone", or the AI network that does it. */
    var engine: String
        get() = sp().getString("sttEngine", "phone") ?: "phone"
        set(v) { sp().edit().putString("sttEngine", v).apply() }
    /** Accounts with a key that can listen to audio (Claude cannot). */
    fun aiAccounts() = Store.accounts.value.filter { (it.network == Network.CHATGPT || it.network == Network.GEMINI) && it.key.isNotBlank() }

    /** Language code -> megabytes that have arrived, for the models being downloaded now. */
    val downloading = mutableStateMapOf<String, Int>()
    /** Goes up when a model was added or removed, so lists are read again. */
    val changed = mutableIntStateOf(0)
    private val jobs = java.util.concurrent.ConcurrentHashMap<String, AtomicBoolean>()
    /** Message id -> language whose model it waits for. */
    private val waiting = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun installed(p: Pack) = File(dir(p), "ok").exists()

    fun download(p: Pack) {
        val stop = AtomicBoolean(false)
        if (installed(p) || jobs.putIfAbsent(p.code, stop) != null) return
        main.post { downloading[p.code] = 0 }
        Thread {
            val r = runCatching { fetch(p, stop) { n -> main.post { if (jobs[p.code] === stop) downloading[p.code] = n } } }
            jobs.remove(p.code, stop)
            main.post {
                if (!jobs.containsKey(p.code)) downloading.remove(p.code)
                changed.intValue++
                val e = r.exceptionOrNull()
                if (e != null && !stop.get()) Toast.makeText(Engine.appContext(), L("Download failed") + (e.message?.let { ": " + L(it) } ?: ""), Toast.LENGTH_LONG).show()
            }
        }.start()
    }
    fun cancel(code: String) { jobs.remove(code)?.set(true); downloading.remove(code) }
    fun delete(p: Pack) { cancel(p.code); dir(p).deleteRecursively(); changed.intValue++ }
    /** The note under a message is closed; while it waited for a model, that download stops too. */
    fun dismiss(id: String) { shown.remove(id); waiting.remove(id)?.let { cancel(it) } }
    var lang: String
        get() = sp().getString("sttLang", "").orEmpty().ifBlank { java.util.Locale.getDefault().language }.takeIf { c -> packs.any { it.code == c } } ?: "tr"
        set(v) { sp().edit().putString("sttLang", v).apply() }

    // outside of filesDir, so backups do not carry the models along
    private fun dir(p: Pack) = File(Engine.appContext().noBackupFilesDir, "speech/" + p.file)
    private fun say(id: String, t: String) = main.post { if (id in busy) shown[id] = t }

    fun run(id: String, f: File) {
        if (!busy.add(id)) return
        val p = packs.first { it.code == lang }
        val ai = engine.takeIf { it != "phone" }?.let { e -> aiAccounts().firstOrNull { it.network.id == e } }
        shown[id] = L("Working…")
        worker.execute {
            val r = runCatching {
                if (ai != null) {
                    say(id, L("Listening…"))
                    return@runCatching Ai.transcribe(ai, f, lang)
                }
                if (!installed(p)) {
                    waiting[id] = p.code
                    download(p)
                    while (jobs.containsKey(p.code)) {
                        say(id, L("Downloading the speech model (once)") + ": ${downloading[p.code] ?: 0} / ${p.mb} MB")
                        Thread.sleep(300)
                    }
                    // closed or cancelled meanwhile: nothing more to say
                    if (waiting.remove(id) == null || !installed(p)) return@runCatching null
                }
                say(id, L("Listening…"))
                Model(dir(p).absolutePath).use { m -> listen(m, f) }
            }
            main.post {
                busy.remove(id)
                r.onSuccess { if (it == null) shown.remove(id) else shown[id] = it.ifBlank { L("Nothing understandable was heard") } }.onFailure {
                    shown.remove(id)
                    Toast.makeText(Engine.appContext(), L("Could not turn this into text") + (it.message?.let { m -> ": " + L(m) } ?: ""), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun fetch(p: Pack, stop: AtomicBoolean, step: (Int) -> Unit) {
        val to = dir(p); val root = to.parentFile!!.apply { mkdirs() }
        val zip = File(root, p.file + ".zip"); val tmp = File(root, p.file + ".tmp")
        try {
            val cn = URL("https://alphacephei.com/vosk/models/${p.file}.zip").openConnection() as HttpURLConnection
            cn.connectTimeout = 15_000; cn.readTimeout = 30_000
            if (cn.responseCode != 200) throw IOException("HTTP ${cn.responseCode}")
            val md = MessageDigest.getInstance("MD5")
            cn.inputStream.use { i -> zip.outputStream().use { o ->
                val b = ByteArray(1 shl 16); var all = 0L; var last = -1
                while (true) {
                    if (stop.get()) throw IOException("Cancelled")
                    val n = i.read(b); if (n < 0) break
                    o.write(b, 0, n); md.update(b, 0, n); all += n
                    val mb = (all shr 20).toInt(); if (mb != last) { last = mb; step(mb) }
                }
            } }
            if (md.digest().joinToString("") { "%02x".format(it) } != p.md5) throw IOException("The download was damaged")
            tmp.deleteRecursively(); tmp.mkdirs()
            ZipInputStream(zip.inputStream().buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    val rel = e.name.substringAfter('/', ""); if (rel.isBlank()) continue
                    val out = File(tmp, rel)
                    if (!out.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) throw IOException("The download was damaged")
                    if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { z.copyTo(it) } }
                }
            }
            if (stop.get()) throw IOException("Cancelled")
            File(tmp, "ok").createNewFile()
            to.deleteRecursively()
            if (!tmp.renameTo(to)) throw IOException("The download could not be saved")
        } finally { zip.delete(); tmp.deleteRecursively() }
    }

    /** Decodes any audio the phone can play and hands it to the recogniser as 16 kHz mono. */
    private fun listen(model: Model, f: File): String {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        var rec: Recognizer? = null
        val said = ArrayList<String>()
        fun add(json: String) { JSONObject(json).optString("text").takeIf { it.isNotBlank() }?.let { said += it } }
        try {
            ex.setDataSource(f.absolutePath)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: throw IOException("No sound in this file")
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val c = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(fmt, null, null, 0); c.start()
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE); var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT); var float = false
            var phase = 0; var sum = 0L; var count = 0
            val info = MediaCodec.BufferInfo()
            var fed = false
            while (true) {
                if (!fed) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                        else { c.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val g = c.outputFormat
                    rate = g.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = g.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    float = g.containsKey(MediaFormat.KEY_PCM_ENCODING) && g.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                }
                if (o < 0) continue
                val goal = minOf(rate, 16_000)
                val r = rec ?: Recognizer(model, goal.toFloat()).also { rec = it }
                val buf = c.getOutputBuffer(o)!!
                buf.position(info.offset); buf.limit(info.offset + info.size)
                val pcm = buf.slice().order(ByteOrder.nativeOrder())
                val frames = info.size / ((if (float) 4 else 2) * channels)
                val out = ShortArray(frames + 1); var w = 0
                for (k in 0 until frames) {
                    var s = 0
                    for (ch in 0 until channels) s += if (float) (pcm.getFloat().coerceIn(-1f, 1f) * 32767).toInt() else pcm.getShort().toInt()
                    sum += s / channels; count++; phase += goal
                    if (phase >= rate) { phase -= rate; out[w++] = (sum / count).toInt().toShort(); sum = 0; count = 0 }
                }
                c.releaseOutputBuffer(o, false)
                if (w > 0 && r.acceptWaveForm(out, w)) add(r.result)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            rec?.let { add(it.finalResult) }
            return said.joinToString(" ")
        } finally {
            runCatching { rec?.close() }; runCatching { codec?.stop() }; runCatching { codec?.release() }; ex.release()
        }
    }
}
