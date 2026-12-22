package app.booper.engine

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.mutableStateMapOf
import app.booper.ui.L
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.Locale

/** Translates messages on the phone itself: only the language packs are downloaded, the text never leaves the device. */
object MsgTranslate {
    /** Message id -> its translation; empty while it is being made. */
    val shown = mutableStateMapOf<String, String>()

    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    /** Language code to translate into; "" = the phone's language. */
    var target: String get() = sp().getString("trTo", "").orEmpty(); set(v) { sp().edit().putString("trTo", v).apply() }
    private fun to(): String = TranslateLanguage.fromLanguageTag(target.ifBlank { Locale.getDefault().language }) ?: TranslateLanguage.ENGLISH
    fun languages(): List<Pair<String, String>> = TranslateLanguage.getAllLanguages().map { it to name(it) }.sortedBy { it.second }
    fun name(code: String): String = Locale(code).getDisplayLanguage(Locale.getDefault()).replaceFirstChar { it.uppercase() }

    private fun say(t: String) = Handler(Looper.getMainLooper()).post { Toast.makeText(Engine.appContext(), t, Toast.LENGTH_LONG).show() }
    private fun fail(id: String, t: String) { shown.remove(id); say(t) }

    fun run(id: String, text: String) {
        if (shown[id] != null) return
        shown[id] = ""
        val ask = LanguageIdentification.getClient()
        ask.identifyLanguage(text).addOnCompleteListener { r ->
            runCatching { ask.close() }
            val from = if (r.isSuccessful) TranslateLanguage.fromLanguageTag(r.result.orEmpty()) else null
            val into = to()
            when (from) {
                null -> fail(id, L("The language of this message was not recognised"))
                into -> fail(id, L("This message is already in that language") + ": " + name(into))
                else -> {
                    val tr = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(into).build())
                    // the first time a language is used its pack is downloaded, which takes a moment
                    tr.downloadModelIfNeeded().continueWithTask { d -> if (d.isSuccessful) tr.translate(text) else throw (d.exception ?: java.io.IOException()) }
                        .addOnCompleteListener { t ->
                            runCatching { tr.close() }
                            if (t.isSuccessful) { if (shown.containsKey(id)) shown[id] = t.result.orEmpty().ifBlank { text } }
                            else fail(id, L("Could not translate. The language pack is downloaded the first time, so it needs internet."))
                        }
                }
            }
        }
    }
}
