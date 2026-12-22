package app.booper.engine

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.mutableStateMapOf
import app.booper.ui.L
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** Online translation of single messages. Off until it is turned on in the settings, because the text goes to the chosen service. */
object MsgTranslate {
    /** Message id -> its translation; empty while it is being made. */
    val shown = mutableStateMapOf<String, String>()

    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    var enabled: Boolean get() = sp().getBoolean("trOn", false); set(v) { sp().edit().putBoolean("trOn", v).apply(); if (!v) shown.clear() }
    /** 0 Google, 1 MyMemory. */
    var service: Int get() = sp().getInt("trBy", 0); set(v) { sp().edit().putInt("trBy", v).apply() }
    /** Language code to translate into; "" = the phone's language. */
    var target: String get() = sp().getString("trTo", "").orEmpty(); set(v) { sp().edit().putString("trTo", v).apply() }

    private val codes = listOf("tr", "en", "de", "fr", "es", "it", "pt", "nl", "ru", "uk", "pl", "ar", "fa", "az", "ku", "el", "bg", "ro", "hu", "cs", "sv", "da", "no", "fi", "sq", "sr", "bs", "hr", "ka", "hi", "ur", "id", "ja", "ko", "zh-CN")
    fun languages(): List<Pair<String, String>> = codes.map { it to name(it) }.sortedBy { it.second }
    fun name(code: String): String = Locale.forLanguageTag(code).let { if (it.country.isBlank()) it.getDisplayLanguage(Locale.getDefault()) else it.getDisplayName(Locale.getDefault()) }.replaceFirstChar { it.uppercase() }

    private val worker = java.util.concurrent.Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    fun run(id: String, text: String) {
        if (!enabled || shown[id] != null) return
        shown[id] = ""
        val into = target.ifBlank { Locale.getDefault().language.ifBlank { "en" } }
        worker.execute {
            val r = runCatching { if (service == 1) myMemory(text, into) else google(text, into) }
            main.post {
                if (!shown.containsKey(id)) return@post
                val same = r.getOrNull()?.second?.substringBefore('-').equals(into.substringBefore('-'), true)
                val t = r.getOrNull()?.first.orEmpty()
                if (t.isNotBlank() && !same) { shown[id] = t; return@post }
                shown.remove(id)
                val why = if (same) L("This message is already in that language") + ": " + name(into) else L("Could not translate") + (r.exceptionOrNull()?.message?.let { ": " + L(it) } ?: "")
                Toast.makeText(Engine.appContext(), why, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun e(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun read(url: String, body: String?): String {
        val cn = URL(url).openConnection() as HttpURLConnection
        try {
            cn.connectTimeout = 10_000; cn.readTimeout = 15_000; cn.instanceFollowRedirects = false
            cn.setRequestProperty("User-Agent", Engine.MOBILE_UA)
            if (body != null) { cn.doOutput = true; cn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=utf-8"); cn.outputStream.use { it.write(body.toByteArray()) } }
            if (cn.responseCode != 200) throw IOException(if (cn.responseCode == 302 || cn.responseCode == 429) "The translation service wants a break, try again later or choose the other one" else "HTTP ${cn.responseCode}")
            return cn.inputStream.bufferedReader().readText()
        } finally { cn.disconnect() }
    }

    /** The translation and the language that was found. */
    private fun google(text: String, into: String): Pair<String, String> {
        val a = JSONArray(read("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=${e(into)}&dt=t", "q=" + e(text.take(5000))))
        val parts = a.optJSONArray(0) ?: JSONArray()
        return (0 until parts.length()).joinToString("") { i -> parts.optJSONArray(i)?.takeIf { !it.isNull(0) }?.optString(0).orEmpty() } to a.optString(2)
    }

    /** Takes at most 500 bytes at a time, so longer texts go in pieces cut at spaces. */
    private fun myMemory(text: String, into: String): Pair<String, String> {
        val pieces = ArrayList<String>(); var cur = ""
        text.split(Regex("(?<=\\s)")).flatMap { it.chunked(100) }.forEach { w ->
            if ((cur + w).toByteArray().size > 450) { pieces += cur; cur = "" }
            cur += w
        }
        if (cur.isNotBlank()) pieces += cur
        var from = ""
        val out = pieces.filter { it.isNotBlank() }.take(12).joinToString(" ") { p ->
            val o = JSONObject(read("https://api.mymemory.translated.net/get?q=${e(p)}&langpair=${e("Autodetect|$into")}", null))
            if (o.optInt("responseStatus") != 200) throw IOException(if (o.optBoolean("quotaFinished")) "The translation service wants a break, try again later or choose the other one" else o.optString("responseDetails").ifBlank { "?" })
            val d = o.getJSONObject("responseData")
            if (from.isBlank()) from = d.optString("detectedLanguage")
            d.optString("translatedText")
        }
        return out to from
    }
}
