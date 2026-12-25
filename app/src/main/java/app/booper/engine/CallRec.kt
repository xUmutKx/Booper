package app.booper.engine

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import app.booper.data.Extra
import app.booper.ui.L
import app.booper.ui.saveFile
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

/**
 * Records a call that runs in Booper: both voices in one track and, in a video call, the picture of the other side as it
 * came. Off until it is switched on in a call; the choice then holds for the calls after it. The file goes to the phone's
 * Download or Movies folder. When a picture begins in the middle of a call a second file begins with it.
 */
object CallRec {
    private const val RATE = 16000
    /** 20 ms of one voice. */
    private const val PART = RATE / 50
    /** Whether calls are recorded. */
    val wanted get() = Extra.flag("call_rec")
    /** A recording is running. */
    val on = MutableStateFlow(false)

    private class Voice { // samples waiting to be mixed
        private val b = ShortArray(RATE * 2); private var r = 0; private var n = 0
        @Synchronized fun put(p: ByteArray) {
            for (i in 0 until p.size / 2) {
                if (n == b.size) { r = (r + 1) % b.size; n-- }
                b[(r + n++) % b.size] = ((p[2 * i].toInt() and 0xff) or (p[2 * i + 1].toInt() shl 8)).toShort()
            }
            // the two clocks are never quite the same: what lies more than half a second back is let go
            while (n > RATE / 2) { r = (r + 1) % b.size; n-- }
        }
        @Synchronized fun take(into: IntArray) { for (i in into.indices) if (n > 0) { into[i] += b[r].toInt(); r = (r + 1) % b.size; n-- } }
        @Synchronized fun clear() { n = 0 }
    }
    private class Pic(val f: ByteArray, val key: Boolean, val at: Long)
    private val mine = Voice(); private val theirs = Voice()
    private val pics = LinkedBlockingQueue<Pic>(120)
    @Volatile private var run = 0

    fun mic(p: ByteArray) { if (on.value) mine.put(p) }
    fun ear(p: ByteArray) { if (on.value) theirs.put(p) }
    /** One coded picture of the other side. */
    fun see(f: ByteArray, key: Boolean) { if (on.value && !pics.offer(Pic(f, key, System.nanoTime()))) pics.clear() }

    fun toggle(name: String) { val v = !wanted; Extra.set("call_rec", v); if (v && Voip.now.value?.step == Voip.Step.ACTIVE) start(name) else if (!v) stop() }
    @Synchronized fun start(name: String) {
        if (on.value) return
        mine.clear(); theirs.clear(); pics.clear()
        val me = ++run; on.value = true
        // a whole picture has to be the first one
        Voip.freshPicture()
        thread(name = "call-rec") { runCatching { work(me, name) }.onFailure { android.util.Log.w("Booper", "call rec", it); if (run == me) on.value = false; say(L("The call could not be recorded")) } }
    }
    @Synchronized fun stop() { if (on.value) { run++; on.value = false } }

    private fun say(t: String) = Handler(Looper.getMainLooper()).post { Toast.makeText(Engine.appContext(), t, Toast.LENGTH_LONG).show() }

    /** One file. */
    private class Tape(val file: File, val csd: Pair<ByteArray, ByteArray>?, turn: Int) {
        val mux = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val enc: MediaCodec = MediaCodec.createEncoderByType("audio/mp4a-latm").apply {
            configure(MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 48_000); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, PART * 2)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start()
        }
        val began = System.nanoTime()
        var parts = 0L; private var voice = -1; private var picture = -1; private var going = false; private var last = -1L; private var lastVoice = -1L
        private val info = MediaCodec.BufferInfo()
        init {
            if (csd != null) {
                val (w, h) = size(csd.first) ?: (480 to 640)
                picture = mux.addTrack(MediaFormat.createVideoFormat("video/avc", w, h).apply { setByteBuffer("csd-0", ByteBuffer.wrap(csd.first)); setByteBuffer("csd-1", ByteBuffer.wrap(csd.second)) })
                mux.setOrientationHint((360 - 90 * turn).mod(360))
            }
        }
        fun sound(p: ByteArray, end: Boolean = false) {
            // the coder is waited for: a part left out would shift everything after it
            var i = enc.dequeueInputBuffer(10_000); var tries = 0
            while (i < 0 && tries++ < 20) { drain(); i = enc.dequeueInputBuffer(10_000) }
            if (i >= 0) { enc.getInputBuffer(i)!!.apply { clear(); put(p) }; enc.queueInputBuffer(i, 0, p.size, parts * 20_000, if (end) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0) }
            parts++; drain(end)
        }
        private fun drain(end: Boolean = false) {
            var idle = 0
            while (true) {
                val o = enc.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { voice = mux.addTrack(enc.outputFormat); mux.start(); going = true }
                else if (o >= 0) {
                    if (going && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) { info.presentationTimeUs = maxOf(info.presentationTimeUs, lastVoice + 1); lastVoice = info.presentationTimeUs; mux.writeSampleData(voice, enc.getOutputBuffer(o)!!, info) }
                    enc.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                } else if (!end || ++idle > 50) return
            }
        }
        val ready get() = going
        fun show(p: Pic) {
            if (picture < 0 || !going) return
            last = maxOf((p.at - began) / 1000, last + 1, 0)
            mux.writeSampleData(picture, ByteBuffer.wrap(p.f), MediaCodec.BufferInfo().apply { set(0, p.f.size, last, if (p.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0) })
        }
        fun close(): Boolean {
            runCatching { sound(ByteArray(PART * 2), true) }
            runCatching { enc.stop() }; runCatching { enc.release() }
            val ok = going && runCatching { mux.stop() }.isSuccess
            runCatching { mux.release() }
            return ok
        }
    }

    private fun work(me: Int, name: String) {
        val dir = File(Engine.appContext().cacheDir, "calls").apply { mkdirs() }
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH.mm.ss", java.util.Locale.US)
        fun tape(csd: Pair<ByteArray, ByteArray>?) = Tape(File(dir, "${System.nanoTime()}.mp4"), csd, Voip.now.value?.turn ?: 0)
        var t = tape(null); var at = java.util.Date()
        var good = 0
        fun put(x: Tape, from: java.util.Date) {
            val long = x.parts >= 50 // a second at least
            val label = name.replace(Regex("[\\\\/:*?\"<>|\\n]"), "_").take(60).ifBlank { "WhatsApp" }
            if (x.close() && long && saveFile(Engine.appContext(), x.file, "Call $label ${stamp.format(from)}" + if (x.csd != null) ".mp4" else ".m4a", if (x.csd != null) "video/mp4" else "audio/mp4")) good++
            x.file.delete()
        }
        val early = ArrayList<Pic>()
        val sum = IntArray(PART); val out = ByteArray(PART * 2)
        try {
            while (run == me) {
                // as many parts as time has passed, silence where nothing came
                while ((t.parts + 1) * 20_000_000L <= System.nanoTime() - t.began && run == me) {
                    sum.fill(0); mine.take(sum); theirs.take(sum)
                    for (i in sum.indices) { val v = sum[i].coerceIn(-32768, 32767); out[2 * i] = v.toByte(); out[2 * i + 1] = (v shr 8).toByte() }
                    t.sound(out)
                }
                while (true) {
                    val p = pics.poll() ?: break
                    if (p.key) {
                        val c = heads(p.f)
                        // the first picture, or one of another size: that needs a file of its own
                        if (c != null && t.csd?.first?.contentEquals(c.first) != true) { early.clear(); put(t, at); t = tape(c); at = java.util.Date() }
                    }
                    if (t.csd == null) continue
                    if (t.ready) { early.forEach { t.show(it) }; early.clear(); t.show(p) } else if (early.size < 90) early.add(p)
                }
                Thread.sleep(10)
            }
        } finally { put(t, at); if (good > 0) say(L("The call was recorded, see Download or Movies")) }
    }

    /** The parts of a coded picture, each with its start code. */
    private fun split(f: ByteArray): List<ByteArray> {
        val at = ArrayList<Int>(); var i = 0
        while (i + 3 < f.size) { if (f[i] == 0.toByte() && f[i + 1] == 0.toByte() && f[i + 2] == 1.toByte()) { at.add(i); i += 3 } else i++ }
        return at.mapIndexed { k, a -> var e = at.getOrElse(k + 1) { f.size }; if (k + 1 < at.size) while (e > a + 4 && f[e - 1] == 0.toByte()) e--; byteArrayOf(0) + f.copyOfRange(a, e) }
    }
    private fun heads(f: ByteArray): Pair<ByteArray, ByteArray>? {
        val l = split(f)
        return (l.firstOrNull { it[4].toInt() and 31 == 7 } ?: return null) to (l.firstOrNull { it[4].toInt() and 31 == 8 } ?: return null)
    }

    /** Width and height out of a sequence parameter set. */
    internal fun size(sps: ByteArray): Pair<Int, Int>? = runCatching {
        val raw = ArrayList<Byte>(); var z = 0
        for (i in 5 until sps.size) { if (z >= 2 && sps[i] == 3.toByte()) { z = 0; continue }; raw.add(sps[i]); z = if (sps[i] == 0.toByte()) z + 1 else 0 }
        var p = 0
        fun bit(): Int { val v = (raw[p shr 3].toInt() shr (7 - (p and 7))) and 1; p++; return v }
        fun bits(n: Int): Int { var v = 0; repeat(n) { v = v * 2 + bit() }; return v }
        fun ue(): Int { var n = 0; while (bit() == 0) n++; return (1 shl n) - 1 + bits(n) }
        fun se(): Int { val v = ue(); return if (v and 1 == 1) (v + 1) / 2 else -v / 2 }
        val profile = bits(8); bits(16); ue()
        var chroma = 1; var apart = 0
        if (profile in setOf(100, 110, 122, 244, 44, 83, 86, 118, 128)) {
            chroma = ue(); if (chroma == 3) apart = bit(); ue(); ue(); bit()
            if (bit() == 1) repeat(if (chroma != 3) 8 else 12) { k -> if (bit() == 1) { var last = 8; var next = 8; repeat(if (k < 6) 16 else 64) { if (next != 0) next = (last + se() + 256) % 256; if (next != 0) last = next } } }
        }
        ue()
        when (ue()) { 0 -> ue(); 1 -> { bit(); se(); se(); repeat(ue()) { se() } } }
        ue(); bit()
        val w = (ue() + 1) * 16; val rows = ue() + 1; val whole = bit(); if (whole == 0) bit(); bit()
        var h = rows * 16 * (2 - whole); var ww = w
        if (bit() == 1) {
            val l = ue(); val r = ue(); val t = ue(); val b = ue(); val flat = chroma == 0 || apart == 1
            ww -= (l + r) * (if (!flat && chroma != 3) 2 else 1); h -= (t + b) * (if (!flat && chroma == 1) 2 else 1) * (2 - whole)
        }
        ww to h
    }.getOrNull()
}
