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

    // ---------- what each chat runs on
    private val sp by lazy { Engine.appContext().getSharedPreferences("ai", 0) }
    data class Setup(val model: String = "", val effort: String = "", val rules: String = "", val web: Boolean = false, val tokensIn: Long = 0, val tokensOut: Long = 0)
    /** Changes with every new value, so that screens follow. */
    val changed = kotlinx.coroutines.flow.MutableStateFlow(0)
    fun setup(key: String): Setup = runCatching { JSONObject(sp.getString(key, "{}")!!) }.getOrDefault(JSONObject()).let { Setup(it.optString("m"), it.optString("e"), it.optString("r"), it.optBoolean("w"), it.optLong("i"), it.optLong("o")) }
    @Synchronized fun edit(key: String, f: (Setup) -> Setup) {
        val s = f(setup(key)); sp.edit().putString(key, JSONObject().put("m", s.model).put("e", s.effort).put("r", s.rules).put("w", s.web).put("i", s.tokensIn).put("o", s.tokensOut).toString()).apply(); changed.value++
    }
    fun modelOf(key: String): String = Store.account(key.substringBefore('|'))?.let { a -> setup(key).model.ifBlank { a.model.ifBlank { a.network.defaultModel } } }.orEmpty()

    data class Model(val id: String, val name: String, val room: Long = 0, val out: Long = 0, val efforts: List<String> = emptyList())
    private val known = java.util.concurrent.ConcurrentHashMap<String, List<Model>>()
    fun knownModels(acc: String) = known[acc].orEmpty()
    /** The models this key may use, asked from the provider. */
    fun models(a: Account): List<Model> {
        val l = when (a.network) {
            Network.ANTIGRAVITY -> listOf(Model(GoogleAgents.ANTIGRAVITY, "Antigravity"))
            Network.OPENCODE -> OpenCode.models(a)
            // for Jules the "model" is the repository it works on
            Network.JULES -> listOf(Model("none", L("No repository"))) + GoogleAgents.repos(a).map { Model(it.first, it.second) }
            Network.CLAUDE -> get("https://api.anthropic.com/v1/models?limit=100", heads(a)).optJSONArray("data").objects().map { m ->
                val e = m.optJSONObject("capabilities")?.optJSONObject("effort")
                Model(m.str("id"), m.str("display_name").ifBlank { m.str("id") }, m.optLong("max_input_tokens"), m.optLong("max_tokens"), listOf("low", "medium", "high", "xhigh", "max").filter { e?.optJSONObject(it)?.optBoolean("supported") == true }) }
            Network.CHATGPT -> get("https://api.openai.com/v1/models", heads(a)).optJSONArray("data").objects().filter { m -> m.str("id").let { i -> (i.startsWith("gpt-") || Regex("^o\\d").containsMatchIn(i)) && listOf("audio", "realtime", "image", "transcribe", "tts", "search", "instruct", "codex").none { it in i } } }
                .sortedByDescending { it.optLong("created") }.map { Model(it.str("id"), it.str("id"), efforts = if (thinks(it.str("id"))) listOf("low", "medium", "high") else emptyList()) }
            else -> get("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200", heads(a)).optJSONArray("models").objects().filter { m -> "generateContent" in m.optJSONArray("supportedGenerationMethods").strings() && "gemini" in m.str("name") }
                .map { Model(it.str("name").removePrefix("models/"), it.str("displayName"), it.optLong("inputTokenLimit"), it.optLong("outputTokenLimit")) }.reversed()
        }
        if (l.isNotEmpty()) known[a.id] = l
        return l
    }
    private fun thinks(id: String) = Regex("^(o\\d|gpt-([5-9]|\\d\\d))").containsMatchIn(id) && "chat" !in id
    private fun heads(a: Account) = when (a.network) { Network.CLAUDE -> mapOf("x-api-key" to a.key, "anthropic-version" to "2023-06-01"); Network.CHATGPT -> mapOf("Authorization" to "Bearer ${a.key}"); else -> mapOf("x-goog-api-key" to a.key) }

    private val running = java.util.concurrent.ConcurrentHashMap<String, HttpURLConnection>()
    val writing = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())
    /** Chats whose agent is being watched; stop takes them out. */
    private val working = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    fun stop(key: String) { working.remove(key); running.remove(key)?.let { c -> io.launch { runCatching { c.disconnect() } } } }

    fun send(key: String, text: String) {
        val acc = Store.account(key.substringBefore('|')) ?: return
        Store.mergeMessages(key, listOf(msg(true, text)))
        val chat = Store.chat(key)
        if (chat != null && (chat.title == L("New chat") || chat.title == "New chat")) Store.setChatField(key) { it.copy(title = text.take(40)) }
        Store.setChatField(key) { it.copy(preview = text, time = hm.format(Date()), order = System.currentTimeMillis()) }
        val history = Store.messages.value[key].orEmpty().filter { it.text.isNotBlank() && !it.text.startsWith("⚠️") }.takeLast(60)
        Store.setStatus(acc.id, L("Typing…"))
        writing.value = writing.value + key
        if (acc.network == Network.ANTIGRAVITY || acc.network == Network.JULES || acc.network == Network.OPENCODE) working.add(key)
        io.launch {
            // the answer grows on the screen while it is written
            val m = msg(false, "…"); Store.mergeMessages(key, listOf(m))
            val out = StringBuilder(); var shown = 0L
            val err = runCatching { talk(key, acc, history) { d -> out.append(d); val now = System.currentTimeMillis(); if (now - shown > 200) { shown = now; Store.editMessage(key, m.id) { it.copy(text = out.toString()) } } } }.exceptionOrNull()
            val stopped = err != null && !running.containsKey(key) && out.isNotEmpty()
            running.remove(key); working.remove(key)
            val reply = if (err == null) out.toString().ifBlank { "⚠️ " + L("No answer") } else if (stopped) out.toString() else (if (out.isEmpty()) "" else "$out\n\n") + "⚠️ " + (err.message ?: "error")
            Store.editMessage(key, m.id) { it.copy(text = reply) }
            Store.setChatField(key) { it.copy(preview = reply.take(200), time = hm.format(Date()), order = System.currentTimeMillis()) }
            Store.setStatus(acc.id, L("Connected"))
            writing.value = writing.value - key
            if (!stopped) Store.chat(key)?.let { Notifier.answer(acc, it.id, it.title, reply) }
        }
    }

    /** One question outside any chat; blocks until the whole answer is there. */
    fun ask(a: Account, prompt: String): String {
        val key = "${a.id}|ask"
        val out = StringBuilder()
        try { talk(key, a, listOf(msg(true, prompt))) { out.append(it) } } finally { running.remove(key) }
        return out.toString().ifBlank { throw java.io.IOException(L("No answer")) }
    }

    private fun talk(key: String, a: Account, h0: List<Message>, add: (String) -> Unit) {
        val s = setup(key); val model = modelOf(key)
        // the first message has to be the user's, and one side speaks only once in a row
        val h = ArrayList<Pair<Boolean, String>>()
        h0.dropWhile { !it.out }.forEach { m -> if (h.isNotEmpty() && h.last().first == m.out) h[h.lastIndex] = m.out to h.last().second + "\n\n" + m.text else h += m.out to m.text }
        val info = known[a.id]?.firstOrNull { it.id == model } ?: runCatching { models(a) }.getOrNull()?.firstOrNull { it.id == model }
        val effort = s.effort.takeIf { it.isNotEmpty() && info != null && it in info.efforts }
        var used = 0L; var made = 0L; var end = ""
        when (a.network) {
            Network.CHATGPT -> {
                val msgs = JSONArray(); if (s.rules.isNotBlank()) msgs.put(JSONObject().put("role", "system").put("content", s.rules))
                h.forEach { msgs.put(JSONObject().put("role", if (it.first) "user" else "assistant").put("content", it.second)) }
                val b = JSONObject().put("model", model).put("messages", msgs).put("stream", true).put("stream_options", JSONObject().put("include_usage", true))
                if (effort != null) b.put("reasoning_effort", effort)
                lines(key, a.network.url, b, heads(a)) { o ->
                    o.optJSONObject("error")?.let { error(it.str("message")) }
                    o.optJSONArray("choices").objects().firstOrNull()?.optJSONObject("delta").str("content").let { if (it.isNotEmpty()) add(it) }
                    o.optJSONObject("usage")?.let { used = it.optLong("prompt_tokens"); made = it.optLong("completion_tokens") }
                }
            }
            Network.CLAUDE -> {
                val msgs = JSONArray(h.map { JSONObject().put("role", if (it.first) "user" else "assistant").put("content", it.second) })
                val b = JSONObject().put("model", model).put("max_tokens", (info?.out?.takeIf { it > 0 } ?: 8192L).coerceAtMost(64_000)).put("messages", msgs).put("stream", true).put("cache_control", JSONObject().put("type", "ephemeral"))
                if (s.rules.isNotBlank()) b.put("system", s.rules)
                if (effort != null) b.put("output_config", JSONObject().put("effort", effort))
                if (s.web) b.put("tools", JSONArray().put(JSONObject().put("type", if (info?.efforts?.contains("max") == true) "web_search_20260318" else "web_search_20250305").put("name", "web_search").put("max_uses", 8)))
                lines(key, a.network.url, b, heads(a)) { o ->
                    when (o.str("type")) {
                        "message_start" -> o.optJSONObject("message")?.optJSONObject("usage")?.let { used = it.optLong("input_tokens") + it.optLong("cache_read_input_tokens") + it.optLong("cache_creation_input_tokens") }
                        "content_block_delta" -> o.optJSONObject("delta")?.let { d -> if (d.str("type") == "text_delta") add(d.str("text")) }
                        "message_delta" -> { made = o.optJSONObject("usage")?.optLong("output_tokens") ?: made; end = o.optJSONObject("delta").str("stop_reason") }
                        "error" -> error(o.optJSONObject("error").str("message"))
                    }
                }
            }
            Network.GEMINI -> {
                val b = JSONObject().put("contents", JSONArray(h.map { JSONObject().put("role", if (it.first) "user" else "model").put("parts", JSONArray().put(JSONObject().put("text", it.second))) }))
                if (s.rules.isNotBlank()) b.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", s.rules))))
                if (s.web) b.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                lines(key, a.network.url + model + ":streamGenerateContent?alt=sse", b, heads(a)) { o ->
                    val c = o.optJSONArray("candidates").objects().firstOrNull()
                    c?.optJSONObject("content")?.optJSONArray("parts").objects().filter { !it.optBoolean("thought") }.forEach { add(it.str("text")) }
                    c.str("finishReason").let { if (it.isNotEmpty()) end = it.lowercase() }
                    o.optJSONObject("usageMetadata")?.let { used = it.optLong("promptTokenCount"); made = it.optLong("candidatesTokenCount") + it.optLong("thoughtsTokenCount") }
                }
            }
            Network.ANTIGRAVITY -> GoogleAgents.antigravity(a, key, h.lastOrNull()?.second.orEmpty(), s.rules, { running.containsKey(key) || key in working }, add)
            Network.OPENCODE -> OpenCode.talk(a, key, model, s.rules, h, { key in working }, add).let { used = it.first; made = it.second }
            Network.JULES -> GoogleAgents.jules(a, key, model, h.lastOrNull()?.second.orEmpty(), { key in working }, add)
            else -> error("not an AI network")
        }
        edit(key) { it.copy(tokensIn = it.tokensIn + used, tokensOut = it.tokensOut + made) }
        when (end) {
            "refusal", "safety" -> add("\n\n⚠️ " + L("The model declined to answer this."))
            "max_tokens" -> add("\n\n⚠️ " + L("The answer was cut off because it got too long."))
            "pause_turn" -> add("\n\n⚠️ " + L("The model paused. Write \"continue\" to go on."))
        }
    }

    /** Posts and hands over every "data:" line of the answer as it comes. */
    internal fun lines(key: String, url: String, body: JSONObject, headers: Map<String, String>, each: (JSONObject) -> Unit) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20_000; c.readTimeout = 300_000
        c.setRequestProperty("Content-Type", "application/json"); headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        running[key] = c
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        if (c.responseCode !in 200..299) { answer(c); return }
        c.inputStream.bufferedReader().useLines { l -> l.forEach { x -> if (x.startsWith("data:")) { val d = x.drop(5).trim(); if (d.startsWith("{")) each(JSONObject(d)) } } }
    }
    internal fun get(url: String, headers: Map<String, String>): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 30_000; headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        return answer(c)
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
