package app.booper.engine

import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.ui.L
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** The microphone of ChatGPT and Gemini, by the phone's own speech recognition: writes into the box, or speaks with the assistant back and forth. */
object AiEars {
    enum class Step { OFF, WRITE, LISTEN, THINK, SPEAK }
    var step by mutableStateOf(Step.OFF); private set
    /** The conversation it belongs to. */
    var place by mutableStateOf(""); private set
    /** What was understood of the sentence that is being said. */
    var words by mutableStateOf(""); private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var ears: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var focus: AudioFocusRequest? = null
    private var said: CompletableDeferred<Unit>? = null
    private fun app() = Engine.appContext()
    fun can() = SpeechRecognizer.isRecognitionAvailable(app())

    /** Writes until it is stopped, or until nothing was said for a while. [keep] gets all of the box. */
    fun write(at: String, lang: String, before: String, keep: (String) -> Unit, failed: (String) -> Unit) = run(at, failed) {
        var all = before.trimEnd(); var still = 0
        fun with(x: String) = if (x.isBlank()) all else if (all.isEmpty()) x else "$all $x"
        while (still < 3) {
            step = Step.WRITE
            // what was written so far stays; a recognizer that goes silent after that only ends the listening
            val x = try { hear(lang) { keep(with(it)) } } catch (e: Deaf) { if (all != before.trimEnd()) return@run; throw e }
            if (x.isBlank()) still++ else { still = 0; all = with(x); keep(all) }
        }
    }

    /** Speaks with the assistant: listens, sends, reads the answer out and listens again. */
    fun talk(at: String, lang: String, t: AiTalk, failed: (String) -> Unit) = run(at, failed) {
        var still = 0
        while (still < 2) {
            step = Step.LISTEN; words = ""
            val x = hear(lang) { words = it }
            if (x.isBlank()) { still++; continue }
            still = 0; words = x; step = Step.THINK
            while (t.working || t.loading) delay(200)
            if (!t.send(x, emptyList())) continue
            while (t.working) delay(200)
            if (t.problem.isNotBlank()) throw IllegalStateException(t.problem)
            val a = t.items.lastOrNull()?.takeIf { !it.me }?.text.orEmpty()
            step = Step.SPEAK; words = ""
            if (a.isNotBlank()) say(plain(a), lang)
        }
    }
    /** Ends the reading, so that one can speak again at once. */
    fun hush() { if (step == Step.SPEAK) { runCatching { tts?.stop() }; said?.complete(Unit) } }

    fun stop() { job?.cancel(); job = null; end() }
    private fun end() {
        runCatching { ears?.destroy() }; ears = null
        runCatching { tts?.stop(); tts?.shutdown() }; tts = null
        focus?.let { app().getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }; focus = null
        step = Step.OFF; place = ""; words = ""
    }

    private class Deaf(m: String) : Exception(m)
    private fun run(at: String, failed: (String) -> Unit, f: suspend () -> Unit) {
        stop(); place = at
        job = scope.launch {
            val me = coroutineContext[Job]
            try { f() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { failed(e.message ?: L("Could not listen")) }
            finally { if (job === me) { job = null; end() } }
        }
    }

    /** One sentence; empty when nothing was said. */
    private suspend fun hear(lang: String, part: (String) -> Unit): String {
        var busy = 0
        while (true) {
            val got = CompletableDeferred<String>()
            // a fresh one every time: after an error the old one often stays deaf
            runCatching { ears?.destroy() }
            val r = SpeechRecognizer.createSpeechRecognizer(app()); ears = r
            var last = ""
            fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            r.setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) { got.complete(first(b).ifBlank { last }) }
                override fun onPartialResults(b: Bundle?) { val x = first(b); if (x.isNotBlank() && ears === r) { last = x; part(x) } }
                override fun onError(e: Int) {
                    // what was understood before the error is not thrown away
                    if (last.isNotBlank() || e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) got.complete(last)
                    else got.completeExceptionally(Deaf(if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) L("Booper may not use the microphone") else if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || e == SpeechRecognizer.ERROR_CLIENT || e == 10 || e == 11) "" // 10: asked too often, 11: the service was restarted
                        else if (e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) L("Could not listen: no connection") else L("Could not listen")))
                }
                override fun onReadyForSpeech(b: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app().packageName))
            try { return withTimeoutOrNull(120_000) { got.await() }.orEmpty() }
            catch (e: Deaf) { if (e.message.isNullOrEmpty() && ++busy < 4) { delay(400); continue }; throw Deaf(e.message.orEmpty().ifEmpty { L("Could not listen") }) }
        }
    }

    private suspend fun say(text: String, lang: String) {
        val v = tts ?: run {
            val ok = CompletableDeferred<Boolean>(); val made = TextToSpeech(app()) { ok.complete(it == TextToSpeech.SUCCESS) }; tts = made
            if (withTimeoutOrNull(8000) { ok.await() } != true) throw Deaf(L("This phone has no voice to read with"))
            made
        }
        val how = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        v.setAudioAttributes(how)
        if (focus == null) focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(how).build().also { app().getSystemService(AudioManager::class.java).requestAudioFocus(it) }
        val l = Locale.forLanguageTag(lang); if (v.isLanguageAvailable(l) >= TextToSpeech.LANG_AVAILABLE) v.language = l
        val done = CompletableDeferred<Unit>(); said = done
        // the phone's voice takes only so much at once
        val parts = text.split(Regex("(?<=[.!?…])\\s+|\\n+")).fold(ArrayList<String>()) { a, s -> if (a.isNotEmpty() && a.last().length + s.length < 1500) a[a.size - 1] = a.last() + " " + s else a += s.take(3500); a }.filter { it.isNotBlank() }
        if (parts.isEmpty()) return
        v.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { if (id == "${parts.size - 1}") done.complete(Unit) }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { done.complete(Unit) }
            override fun onError(id: String?, code: Int) { done.complete(Unit) }
        })
        parts.forEachIndexed { i, s -> if (v.speak(s, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "$i") != TextToSpeech.SUCCESS) done.complete(Unit) }
        done.await()
    }
    /** Without signs, addresses and code, which nobody wants to have read out. */
    private fun plain(s: String) = s.replace(Regex("(?s)```.*?```"), " ").replace(Regex("!?\\[([^\\]]*)]\\([^)]*\\)"), "$1").replace(Regex("https?://\\S+"), " ").replace(Regex("(?m)^\\s*([#>|*-]+|\\d+\\.)\\s*"), "").replace(Regex("[*_`|#]+"), "")
}
