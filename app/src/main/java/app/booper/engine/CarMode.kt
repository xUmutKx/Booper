package app.booper.engine

import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.data.Store
import app.booper.ui.L
import app.booper.ui.isTurkish
import java.util.Locale

/** While its screen is open, new messages are read out and answered by voice. Everything here runs on the main thread. */
object CarMode {
    class Item(val key: String, val who: String, val text: String)
    enum class Step { WAIT, SPEAK, LISTEN }

    var on by mutableStateOf(false); private set
    var step by mutableStateOf(Step.WAIT); private set
    var last by mutableStateOf<Item?>(null); private set
    /** What was understood, until it is sent. */
    var heard by mutableStateOf(""); private set
    /** A short remark for the screen, such as why listening does not work. */
    var remark by mutableStateOf(""); private set

    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Item>()
    private var busy = false
    private var tts: TextToSpeech? = null
    private var ready = false
    private var ears: SpeechRecognizer? = null
    private var focus: AudioFocusRequest? = null
    private var after: (() -> Unit)? = null
    /** Counts up with every change of course: answers of the phone that belong to an earlier one are dropped. */
    private var turn = 0

    private fun app() = Engine.appContext()
    private fun audio() = app().getSystemService(AudioManager::class.java)
    private fun ui(): Locale = if (isTurkish()) Locale("tr", "TR") else Locale.ENGLISH
    private fun talk(key: String): Locale = Store.meta(key).lang.takeIf { it.isNotEmpty() }?.let { Locale.forLanguageTag(it) } ?: Locale.getDefault()

    fun start() {
        if (on) return
        on = true; busy = false; heard = ""; remark = ""; last = null; queue.clear(); step = Step.WAIT
        ready = false
        tts = TextToSpeech(app()) { st -> main.post {
            if (!on) return@post
            if (st == TextToSpeech.SUCCESS) {
                ready = true
                tts?.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { spoken(id) }
                    @Deprecated("Deprecated in Java") override fun onError(id: String?) { spoken(id) }
                    override fun onError(id: String?, code: Int) { spoken(id) }
                })
                next()
            } else remark = L("This phone has no voice to read with")
        } }
    }

    fun stop() {
        on = false; turn++; after = null; queue.clear(); busy = false; step = Step.WAIT
        runCatching { ears?.destroy() }; ears = null
        runCatching { tts?.stop(); tts?.shutdown() }; tts = null
        quiet()
    }

    /** A new message, already past mute and snooze. */
    fun incoming(key: String, who: String, text: String) { main.post { if (on) { queue.addLast(Item(key, who, text)); next() } } }

    private fun next() {
        if (!on || !ready || busy) return
        val m = queue.removeFirstOrNull() ?: run { step = Step.WAIT; quiet(); return }
        busy = true; last = m; heard = ""; remark = ""; turn++
        read(m)
    }
    private fun read(m: Item) = say("${m.who}.", ui()) { say(m.text, talk(m.key)) { answer(m, ask = true) } }
    private fun finish() { busy = false; heard = ""; next() }

    /** The big button: answer the last message, or stop listening or talking. */
    fun tap() {
        if (!ready) return
        val m = last ?: return
        turn++; after = null
        runCatching { ears?.cancel() }; tts?.stop()
        if (step != Step.WAIT) { finish(); return }
        busy = true; heard = ""; remark = ""
        answer(m, ask = false)
    }
    fun again() { val m = last ?: return; if (!ready) return; turn++; after = null; runCatching { ears?.cancel() }; tts?.stop(); busy = true; heard = ""; read(m) }

    private fun answer(m: Item, ask: Boolean) {
        // with another app in front Android gives no microphone: messages are only read out then
        if (Engine.front.value <= 0 || !SpeechRecognizer.isRecognitionAvailable(app())) {
            if (Engine.front.value > 0) remark = L("This phone has no speech recognition")
            finish(); return
        }
        val go = { listen(talk(m.key)) { said ->
            val w = said.lowercase(talk(m.key)).trim()
            when {
                w.isEmpty() || w in skip -> finish()
                w in repeat -> read(m)
                else -> { heard = said; confirm(m, said) }
            }
        } }
        if (ask) say(L("Say your answer, or say skip."), ui(), go) else go()
    }

    private fun confirm(m: Item, said: String) = say(said, talk(m.key)) { say(L("Shall I send it?"), ui()) { listen(ui()) { r ->
        val w = r.lowercase(ui()).split(' ', ',', '.').filter { it.isNotBlank() }
        when {
            // "no, don't send" has a yes word in it as well: no counts first
            w.any { it in no } -> { heard = ""; answer(m, ask = true) }
            w.any { it in yes } -> { Engine.send(m.key, said); say(L("Sent"), ui()) { finish() } }
            else -> say(L("Not sent"), ui()) { finish() }
        }
    } } }

    private val skip = setOf("skip", "next", "no", "geç", "atla", "hayır", "boşver", "boş ver", "sonraki")
    private val repeat = setOf("repeat", "again", "tekrar", "tekrar et", "bir daha")
    private val no = setOf("no", "don't", "not", "cancel", "hayır", "gönderme", "iptal", "yok", "olmaz")
    private val yes = setOf("yes", "yeah", "send", "okay", "ok", "evet", "gönder", "yolla", "tamam", "olur")

    private fun say(text: String, l: Locale, then: () -> Unit) {
        val t = tts
        if (!on || t == null) return
        step = Step.SPEAK
        if (focus == null) focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .build().also { audio().requestAudioFocus(it) }
        if (t.isLanguageAvailable(l) >= TextToSpeech.LANG_AVAILABLE) t.language = l
        after = then
        // a very long message would keep the driver busy for minutes
        if (t.speak(text.take(600).ifBlank { "." }, TextToSpeech.QUEUE_FLUSH, null, "$turn") != TextToSpeech.SUCCESS) spoken("$turn")
    }
    private fun spoken(id: String?) { main.post { if (on && id == "$turn") after?.let { after = null; it() } } }
    private fun quiet() { focus?.let { audio().abandonAudioFocusRequest(it) }; focus = null }

    private fun listen(l: Locale, got: (String) -> Unit) {
        val mine = turn
        var done = false
        fun end(s: String) { if (!done) { done = true; if (on && turn == mine) got(s) } }
        step = Step.LISTEN
        runCatching {
            // a fresh one every time: after an error the old one often stays deaf
            ears?.destroy()
            val r = SpeechRecognizer.createSpeechRecognizer(app()); ears = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) { end(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()) }
                override fun onPartialResults(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() && !done && turn == mine }?.let { remark = it } }
                override fun onError(e: Int) {
                    if (!done && turn == mine && e != SpeechRecognizer.ERROR_NO_MATCH && e != SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                        remark = if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) L("Booper may not use the microphone") else L("Could not listen")
                    end("")
                }
                override fun onReadyForSpeech(b: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, l.toLanguageTag()).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app().packageName))
        }.onFailure { remark = L("Could not listen"); main.post { end("") } }
    }
}
