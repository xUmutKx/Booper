package app.booper.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.os.PowerManager
import app.booper.data.Store
import app.booper.go.mobile.Mobile
import app.booper.service.CallService
import app.booper.ui.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.concurrent.thread

/** WhatsApp calls that run in Booper itself, without the WhatsApp app. One call at a time. */
object Voip {
    enum class Step { RINGING, CALLING, CONNECTING, ACTIVE, ENDED }
    data class Live(val acc: String, val key: String, val id: String, val name: String, val avatar: String?, val video: Boolean, val out: Boolean, val step: Step,
                    val since: Long = 0, val why: String = "", val muted: Boolean = false, val speaker: Boolean = false, val camera: Boolean = false,
                    /** The other side shows its camera; [turn] is how far that picture has to be turned right, in quarters. */
                    val seen: Boolean = false, val turn: Int = 0, val quiet: Boolean = false)

    val now = MutableStateFlow<Live?>(null)

    // ---------- pictures and data
    /** How the own picture is sent. */
    data class Plan(val w: Int, val h: Int, val bits: Int, val fps: Int)
    /** How the connection is doing; losses in percent, -1 when unknown. */
    data class Net(val down: Long, val up: Long, val downNow: Int, val upNow: Int, val frames: Int, val lossOut: Int, val lossIn: Int, val voiceLoss: Int, val rtt: Long)
    private fun flags() = ctx.getSharedPreferences("booper", 0)
    /** 0 off, 1 mini: a small own picture; 2 maximum: the other side's picture is loaded only after a tap, too. */
    val saver by lazy { MutableStateFlow(flags().getInt("callSaver", 0)) }
    /** 0 by the connection, 1 low, 2 medium, 3 high. */
    val quality by lazy { MutableStateFlow(flags().getInt("callQuality", 0)) }
    val net = MutableStateFlow<Net?>(null)
    val plan = MutableStateFlow(Plan(480, 640, 600_000, 20))
    /** With the maximum saver: the picture was asked for in this call. */
    val opened = MutableStateFlow(false)
    /** The call screen, or its small window, can be seen. */
    @Volatile var onScreen = false; private set
    @Volatile private var auto = 600_000

    fun saver(v: Int) { saver.value = v; flags().edit().putInt("callSaver", v).apply(); opened.value = false; replan(); watch() }
    fun quality(v: Int) { quality.value = v; flags().edit().putInt("callQuality", v).apply(); replan() }
    fun open(on: Boolean) { opened.value = on; watch() }
    fun screen(on: Boolean) { onScreen = on; watch() }
    private fun replan() {
        plan.value = when {
            saver.value == 2 -> Plan(240, 320, 100_000, 8)
            saver.value == 1 -> Plan(240, 320, 160_000, 10)
            quality.value == 1 -> Plan(240, 320, 250_000, 15)
            quality.value == 2 -> Plan(480, 640, 700_000, 20)
            quality.value == 3 -> Plan(720, 960, 1_600_000, 24)
            else -> Plan(480, 640, auto, if (auto < 220_000) 10 else if (auto < 400_000) 15 else 20)
        }
    }
    /** Pictures nobody looks at are not taken. */
    private fun watch() {
        val l = now.value?.takeIf { it.step == Step.ACTIVE } ?: return
        val on = onScreen && (saver.value != 2 || opened.value)
        io.launch { runCatching { Mobile.callWatch(l.acc, l.id, on) } }
    }
    /** Asks the other side for a whole picture. */
    fun freshPicture() {
        val l = now.value?.takeIf { it.step == Step.ACTIVE && it.seen } ?: return
        if (onScreen && (saver.value != 2 || opened.value)) io.launch { runCatching { Mobile.callWatch(l.acc, l.id, false); Mobile.callWatch(l.acc, l.id, true) } }
    }
    /** Follows the connection while the call runs and fits the own picture to it. */
    private fun follow(acc: String, id: String) {
        meter?.cancel(); net.value = null
        meter = io.launch {
            var before: JSONObject? = null; var at = 0L
            while (now.value?.let { it.id == id && it.step == Step.ACTIVE } == true) {
                val o = runCatching { JSONObject(Mobile.callStats(acc, id)) }.getOrNull()
                if (o != null) {
                    val t = System.nanoTime(); val b = before
                    fun per(k: String) = if (b == null) 0.0 else (o.optLong(k) - b.optLong(k)).coerceAtLeast(0) * 1e9 / (t - at)
                    net.value = Net(o.optLong("in"), o.optLong("out"), (per("in") * 8 / 1000).toInt(), (per("out") * 8 / 1000).toInt(), Math.round(per("frames")).toInt(),
                        o.optInt("lossOut", -1), o.optInt("lossIn", -1), o.optInt("voiceLoss", -1), o.optLong("rtt"))
                    // only a new report says something about what was sent since
                    if (b != null && o.optLong("reports") > b.optLong("reports")) {
                        val lost = o.optInt("lossOut", -1); val rtt = o.optLong("rtt")
                        auto = (auto * when { lost > 10 -> 0.7; lost > 4 || rtt > 700 -> 0.85; lost in 0..2 -> 1.07; else -> 1.0 }).toInt().coerceIn(120_000, 1_200_000)
                        replan()
                    }
                    before = o; at = t
                }
                delay(2000)
            }
        }
    }
    private var meter: Job? = null
    /** The camera has to give a whole picture next. */
    @Volatile var onWhole: (() -> Unit)? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ctx: Context get() = Engine.appContext()
    private val am: AudioManager get() = ctx.getSystemService(AudioManager::class.java)
    private var timer: Job? = null
    private var tone: ToneGenerator? = null
    private var focus: AudioFocusRequest? = null
    private var wake: PowerManager.WakeLock? = null
    @Volatile private var sounding = false
    /** Counts the calls made here: what an earlier one still brings is not taken for the present one. */
    @Volatile private var count = 0
    private val gone = java.util.Collections.synchronizedSet(HashSet<String>())

    fun busy() = now.value.let { it != null && it.step != Step.ENDED }
    private fun edit(id: String, f: (Live) -> Live) = now.update { l -> if (l != null && l.id == id && l.step != Step.ENDED) f(l) else l }

    /** The WhatsApp chat of the person behind [key] that can be called, null when there is none. */
    fun target(key: String): String? {
        if (Store.isCrowd(key)) return null
        return (listOf(key) + Store.linked(key)).firstOrNull { k -> (k.endsWith("@s.whatsapp.net") || k.endsWith("@lid")) && Store.account(k.substringBefore('|'))?.let { it.enabled && it.loggedIn } == true }
    }

    fun incoming(acc: String, key: String, id: String, name: String, avatar: String?, video: Boolean) {
        if (busy()) return
        now.value = Live(acc, key, id, name, avatar, video, false, Step.RINGING)
    }
    /** The ringing stopped: the caller gave up, or it was taken on another device. */
    fun quiet(id: String) = now.update { l -> if (l != null && l.id == id && l.step == Step.RINGING) l.copy(step = Step.ENDED) else l }

    /** The microphone may be used by now. */
    fun start(key: String, video: Boolean) {
        if (busy()) return
        val k = target(key) ?: return
        val acc = k.substringBefore('|'); val c = Store.chat(k)
        val m = Store.meta(k)
        now.value = Live(acc, k, "", m.nick.ifBlank { Contacts.name(c?.title.orEmpty()) }, Engine.avatarOverride(k) ?: c?.avatar, video, true, Step.CALLING, speaker = video, camera = video)
        val mine = ++count
        fresh(); begin()
        io.launch {
            runCatching { Mobile.callStart(acc, k.substringAfter('|'), video) }.onSuccess { id ->
                val l = now.value
                // hung up before the call had a number
                if (mine != count || l == null || l.step == Step.ENDED) gone.add(id)
                if (mine != count || l == null || l.step == Step.ENDED) runCatching { Mobile.callHangup(acc, id) }
                else now.update { it?.takeIf { x -> x.step != Step.ENDED }?.copy(id = id) ?: it }
            }.onFailure { android.util.Log.w("Booper", "call", it); if (mine == count) over(it.message.orEmpty()) }
        }
    }
    fun answer() {
        val l = now.value?.takeIf { it.step == Step.RINGING } ?: return
        now.value = l.copy(step = Step.CONNECTING, speaker = l.video, camera = l.video)
        Notifier.callEnd(l.id)
        fresh(); begin()
        io.launch { runCatching { Mobile.callAnswer(l.acc, l.id) }.onFailure { android.util.Log.w("Booper", "answer", it); over(it.message.orEmpty()) } }
    }
    fun decline() {
        val l = now.value?.takeIf { it.step == Step.RINGING } ?: return
        now.value = l.copy(step = Step.ENDED)
        Native.declineCall(l.acc, l.id); Notifier.callEnd(l.id)
    }
    fun hangup() {
        val l = now.value ?: return
        if (l.step == Step.RINGING) { decline(); return }
        if (l.id.isNotEmpty()) io.launch { runCatching { Mobile.callHangup(l.acc, l.id) } }
        over("")
    }
    fun mute() { val l = now.value ?: return; val on = !l.muted; now.value = l.copy(muted = on); if (l.id.isNotEmpty()) io.launch { runCatching { Mobile.callMute(l.acc, l.id, on) } } }
    fun speaker() { val l = now.value ?: return; now.value = l.copy(speaker = !l.speaker); route() }
    /** The camera permission is there when [on]. */
    fun camera(on: Boolean) {
        val l = now.value ?: return
        if (l.camera == on) return
        now.value = l.copy(camera = on, video = l.video || on, speaker = l.speaker || on)
        route(); CallService.show(ctx)
        // the other side is asked only when the call has had no pictures yet
        if (l.step == Step.ACTIVE) io.launch { runCatching { Mobile.callCamera(l.acc, l.id, on, on && !l.video && !l.seen) } }
    }

    fun event(acc: String, o: JSONObject) {
        val l = now.value ?: return
        val id = o.optString("id")
        if (id in gone || l.acc != acc || l.step == Step.ENDED || (l.id.isNotEmpty() && l.id != id) || (l.id.isEmpty() && !l.out)) return
        if (l.id.isEmpty()) now.update { it?.copy(id = id) }
        when (o.optString("state")) {
            "connecting" -> { edit(id) { if (it.step == Step.CALLING) it.copy(step = Step.CONNECTING) else it }; hush() }
            "active" -> {
                hush(); timer?.cancel()
                edit(id) { it.copy(step = Step.ACTIVE, since = System.currentTimeMillis()) }
                val a = now.value ?: return
                io.launch { runCatching {
                    if (a.muted) Mobile.callMute(acc, id, true)
                    if (a.video && !a.camera) Mobile.callCamera(acc, id, false, false)
                } }
                CallService.show(ctx) // shows how long it lasts
                watch(); follow(acc, id)
                sound(acc, id)
                if (CallRec.wanted) CallRec.start(a.name)
            }
            "seen" -> edit(id) { it.copy(seen = true) }
            "unseen" -> edit(id) { it.copy(seen = false) }
            "turn" -> edit(id) { it.copy(turn = o.optInt("turn").mod(4)) }
            "quiet" -> edit(id) { it.copy(quiet = true) }
            "loud" -> edit(id) { it.copy(quiet = false) }
            "whole" -> onWhole?.invoke()
            "ended" -> { if (l.step == Step.RINGING) Notifier.callEnd(id); over(o.optString("why")) }
        }
    }

    private fun fresh() { opened.value = false; net.value = null; auto = 600_000; replan() }

    // ---------- sound
    private fun begin() {
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build().also { am.requestAudioFocus(it) }
        wake = ctx.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "booper:call").apply { setReferenceCounted(false); acquire(4 * 3600_000L) }
        CallService.show(ctx)
        route()
        if (now.value?.out == true) tone = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70).apply { startTone(ToneGenerator.TONE_SUP_RINGTONE) } }.getOrNull()
        timer?.cancel()
        // nobody answers, or the connection does not come about
        timer = io.launch { delay(65_000); if (now.value?.step != Step.ACTIVE) { hangup() } }
    }
    private fun hush() { tone?.let { t -> runCatching { t.stopTone(); t.release() } }; tone = null }

    @Suppress("DEPRECATION")
    private fun route() = runCatching {
        val loud = now.value?.speaker == true
        if (Build.VERSION.SDK_INT >= 31) {
            val want = if (loud) listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) else listOf(AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
            val have = am.availableCommunicationDevices
            want.firstNotNullOfOrNull { t -> have.firstOrNull { it.type == t } }?.let { am.setCommunicationDevice(it) }
        } else { am.isSpeakerphoneOn = loud }
        Unit
    }

    /** 60 ms at 16 kHz, 16 bit. */
    private const val PIECE = 1920
    @SuppressLint("MissingPermission") // asked for by the call screen before the call begins
    private fun sound(acc: String, id: String) {
        if (sounding) return
        sounding = true
        fun on() = sounding && now.value?.let { it.id == id && it.step == Step.ACTIVE } == true
        thread(name = "call-mic") {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            val rec = runCatching {
                val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, PIECE * 2))
            }.getOrNull()
            val echo = rec?.let { r -> runCatching { android.media.audiofx.AcousticEchoCanceler.create(r.audioSessionId)?.apply { enabled = true } }.getOrNull() }
            runCatching {
                rec!!.startRecording()
                val b = ByteArray(PIECE); var n = 0
                while (on()) {
                    val k = rec.read(b, n, PIECE - n); if (k < 0) break
                    n += k
                    if (n == PIECE) { n = 0; if (now.value?.muted != true) { CallRec.mic(b); Mobile.callMic(acc, id, b) } }
                }
            }.onFailure { android.util.Log.w("Booper", "mic", it) }
            runCatching { echo?.release() }; runCatching { rec?.stop() }; runCatching { rec?.release() }
        }
        thread(name = "call-ear") {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            val min = AudioTrack.getMinBufferSize(16000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val out = runCatching { AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(maxOf(min, PIECE * 2)).setTransferMode(AudioTrack.MODE_STREAM).build() }.getOrNull()
            runCatching {
                out!!.play()
                // a piece that is late or lost is made up by the core before this runs dry (two pieces are waiting here)
                while (on()) { val b = Mobile.callEar(acc, id, 100) ?: continue; if (b.isNotEmpty()) { CallRec.ear(b); out.write(b, 0, b.size) } }
            }.onFailure { android.util.Log.w("Booper", "ear", it) }
            runCatching { out?.stop() }; runCatching { out?.release() }
        }
    }

    @Suppress("DEPRECATION")
    @Synchronized private fun over(why: String) {
        val l = now.value ?: return
        if (l.step == Step.ENDED) return
        val ran = l.step != Step.RINGING
        if (l.id.isNotEmpty()) gone.add(l.id)
        now.value = l.copy(step = Step.ENDED, why = why, camera = false)
        CallRec.stop()
        sounding = false; timer?.cancel(); meter?.cancel(); hush()
        if (!ran) return
        runCatching { if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice() else { am.isSpeakerphoneOn = false }; Unit }
        runCatching { am.mode = AudioManager.MODE_NORMAL }
        focus?.let { runCatching { am.abandonAudioFocusRequest(it) } }; focus = null
        wake?.let { w -> runCatching { if (w.isHeld) w.release() } }; wake = null
        ctx.stopService(Intent(ctx, CallService::class.java))
    }

    /** What the call is doing, in words. */
    fun words(l: Live): String = when (l.step) {
        Step.RINGING -> if (l.video) L("Incoming video call") else L("Incoming voice call")
        Step.CALLING -> L("Calling…")
        Step.CONNECTING -> L("Connecting…")
        Step.ACTIVE -> L("In a call")
        Step.ENDED -> when {
            "not connected" in l.why -> L("WhatsApp is not connected")
            "reject" in l.why || "decline" in l.why -> L("Declined")
            "busy" in l.why -> L("Busy")
            "elsewhere" in l.why -> L("Answered on another device")
            else -> L("Call ended")
        }
    }
}
