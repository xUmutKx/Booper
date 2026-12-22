package app.booper.engine

import app.booper.data.Account
import app.booper.data.Chat
import app.booper.data.Message
import app.booper.data.Network
import app.booper.data.Store
import app.booper.ui.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** ChatGPT / Claude / Gemini as native chats, using the user's own API key. */
object Ai {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val hm = SimpleDateFormat("HH:mm", Locale.US)
    private val dmy = SimpleDateFormat("dd.MM.yyyy", Locale.US)

    fun newChat(acc: Account): String {
        val id = "c" + UUID.randomUUID().toString().take(8)
        val now = System.currentTimeMillis()
        Store.addChat(Chat(acc.id, id, L("New chat"), "", hm.format(Date(now)), 0, null, false, false, now))
        return "${acc.id}|$id"
    }

    private fun msg(out: Boolean, text: String): Message {
        val now = System.currentTimeMillis()
        return Message((if (out) "u" else "a") + now, out, text, hm.format(Date(now)), "", emptyList(), "", "", dmy.format(Date(now)), now)
    }

    fun send(key: String, text: String) {
        val acc = Store.account(key.substringBefore('|')) ?: return
        Store.mergeMessages(key, listOf(msg(true, text)))
        val chat = Store.chat(key)
        if (chat != null && (chat.title == L("New chat") || chat.title == "New chat")) Store.setChatField(key) { it.copy(title = text.take(40)) }
        Store.setChatField(key) { it.copy(preview = text, time = hm.format(Date()), order = System.currentTimeMillis()) }
        val history = Store.messages.value[key].orEmpty().filter { it.text.isNotBlank() }.takeLast(40)
        Store.setStatus(acc.id, L("Typing…"))
        io.launch {
            val reply = runCatching { call(acc, history) }.getOrElse { "⚠️ " + (it.message ?: "error") }
            Store.mergeMessages(key, listOf(msg(false, reply)))
            Store.setChatField(key) { it.copy(preview = reply.take(200), time = hm.format(Date()), order = System.currentTimeMillis()) }
            Store.setStatus(acc.id, L("Connected"))
        }
    }

    private fun call(a: Account, h: List<Message>): String {
        val model = a.model.ifBlank { a.network.defaultModel }
        return when (a.network) {
            Network.CHATGPT -> {
                val msgs = JSONArray(h.map { JSONObject().put("role", if (it.out) "user" else "assistant").put("content", it.text) })
                val r = post(a.network.url, JSONObject().put("model", model).put("messages", msgs), mapOf("Authorization" to "Bearer ${a.key}"))
                r.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            }
            Network.CLAUDE -> {
                val msgs = JSONArray(h.map { JSONObject().put("role", if (it.out) "user" else "assistant").put("content", it.text) })
                val r = post(a.network.url, JSONObject().put("model", model).put("max_tokens", 4096).put("messages", msgs),
                    mapOf("x-api-key" to a.key, "anthropic-version" to "2023-06-01"))
                val c = r.getJSONArray("content")
                (0 until c.length()).map { c.getJSONObject(it) }.filter { it.optString("type") == "text" }.joinToString("") { it.getString("text") }
            }
            Network.GEMINI -> {
                val contents = JSONArray(h.map { JSONObject().put("role", if (it.out) "user" else "model").put("parts", JSONArray().put(JSONObject().put("text", it.text))) })
                val r = post(a.network.url + model + ":generateContent?key=" + a.key, JSONObject().put("contents", contents), emptyMap())
                val parts = r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
            }
            else -> error("not an AI network")
        }
    }

    /** Writes a voice message out with the account's key; the audio is sent to that service. */
    fun transcribe(a: Account, f: java.io.File, lang: String): String {
        val bytes = f.readBytes()
        fun starts(at: Int, s: String) = bytes.size > at + s.length && s.indices.all { bytes[at + it].toInt() == s[it].code }
        val (ext, mime) = when {
            starts(0, "OggS") -> "ogg" to "audio/ogg"
            starts(4, "ftyp") -> "m4a" to "audio/m4a"
            starts(0, "RIFF") -> "wav" to "audio/wav"
            else -> "mp3" to "audio/mp3"
        }
        return when (a.network) {
            Network.CHATGPT -> {
                val edge = "booper" + UUID.randomUUID()
                val c = URL("https://api.openai.com/v1/audio/transcriptions").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20_000; c.readTimeout = 120_000
                c.setRequestProperty("Authorization", "Bearer ${a.key}")
                c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$edge")
                c.outputStream.use { o ->
                    o.write("--$edge\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\ngpt-transcribe\r\n".toByteArray())
                    o.write("--$edge\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.$ext\"\r\nContent-Type: $mime\r\n\r\n".toByteArray())
                    o.write(bytes)
                    o.write("\r\n--$edge--\r\n".toByteArray())
                }
                answer(c).getString("text").trim()
            }
            Network.GEMINI -> {
                val ask = "Write out exactly what is said in this recording, in the language spoken (most likely ${java.util.Locale(lang).getDisplayLanguage(Locale.ENGLISH)}). Answer with the words only."
                val parts = JSONArray().put(JSONObject().put("text", ask))
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", mime).put("data", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP))))
                val r = post(a.network.url + a.model.ifBlank { a.network.defaultModel } + ":generateContent?key=" + a.key,
                    JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts))), emptyMap())
                val out = r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                (0 until out.length()).joinToString("") { out.getJSONObject(it).optString("text") }.trim()
            }
            else -> error("This account cannot listen to audio")
        }
    }

    private fun post(url: String, body: JSONObject, headers: Map<String, String>): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20_000; c.readTimeout = 120_000
        c.setRequestProperty("Content-Type", "application/json")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        return answer(c)
    }

    private fun answer(c: HttpURLConnection): JSONObject {
        val code = c.responseCode
        val txt = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        if (code !in 200..299) {
            val m = runCatching { JSONObject(txt).getJSONObject("error").optString("message") }.getOrNull()
            error("HTTP $code ${m ?: txt.take(200)}")
        }
        return JSONObject(txt)
    }
}
