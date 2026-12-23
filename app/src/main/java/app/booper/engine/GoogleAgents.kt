package app.booper.engine

import app.booper.data.Account
import app.booper.ui.L
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Google's two agents over their public APIs, each with the user's own key: Antigravity (Gemini API) and Jules. */
internal object GoogleAgents {
    const val ANTIGRAVITY = "antigravity-preview-09-2026"
    private const val GEMINI = "https://generativelanguage.googleapis.com/v1beta/interactions"
    private const val JULES = "https://jules.googleapis.com/v1alpha/"
    private val store by lazy { Engine.appContext().getSharedPreferences("agents", 0) }

    private fun ask(url: String, key: String, body: JSONObject? = null): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 120_000
        c.setRequestProperty("x-goog-api-key", key)
        if (body != null) {
            c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        if (code !in 200..299) error("HTTP $code " + (runCatching { JSONObject(text).getJSONObject("error").optString("message") }.getOrNull() ?: text.take(200)))
        return if (text.isBlank()) JSONObject() else JSONObject(text)
    }

    private fun JSONArray?.all(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    /**
     * One turn with the Antigravity agent. It works in its own sandbox at Google, which the chat keeps from turn to
     * turn. It runs in the background there and is looked at every few seconds until it is done.
     */
    fun antigravity(a: Account, chat: String, text: String, rules: String, going: () -> Boolean, add: (String) -> Unit) {
        val b = JSONObject().put("agent", ANTIGRAVITY).put("input", text).put("background", true)
        val last = store.getString("$chat:i", "").orEmpty()
        val room = store.getString("$chat:e", "").orEmpty()
        if (last.isNotEmpty()) b.put("previous_interaction_id", last)
        b.put("environment", room.ifEmpty { "remote" })
        if (rules.isNotBlank()) b.put("system_instruction", rules)
        var r = ask(GEMINI, a.key, b)
        val id = r.optString("id")
        while (r.optString("status") == "in_progress" && id.isNotEmpty()) {
            if (!going()) { runCatching { ask("$GEMINI/$id/cancel", a.key, JSONObject()) }; return }
            Thread.sleep(4000)
            r = ask("$GEMINI/$id", a.key)
        }
        store.edit().putString("$chat:i", id).putString("$chat:e", r.optString("environment_id", room)).apply()
        // the answer is the text of the model's output steps
        val said = r.optString("output_text").ifBlank {
            r.optJSONArray("steps").all().filter { it.optString("type") == "model_output" }
                .flatMap { it.optJSONArray("content").all() }.filter { it.optString("type") == "text" }.joinToString("\n") { it.optString("text") }
        }
        add(said)
        if (r.optString("status").let { it == "failed" || it == "incomplete" }) add("\n\n" + L("The agent did not finish") + " (" + r.optString("status") + ")")
    }

    /** The repositories Jules was given on jules.google.com, as (name in the API, owner/repo). */
    fun repos(a: Account): List<Pair<String, String>> = ask(JULES + "sources?pageSize=100", a.key).optJSONArray("sources").all().map { s ->
        val g = s.optJSONObject("githubRepo")
        s.optString("name") to (g?.let { it.optString("owner") + "/" + it.optString("repo") } ?: s.optString("name"))
    }

    private fun branch(a: Account, source: String): String =
        ask(JULES + source, a.key).optJSONObject("githubRepo")?.optJSONObject("defaultBranch")?.optString("displayName").orEmpty().ifBlank { "main" }

    /**
     * A chat is one Jules session: the first message starts it on the chosen repository ([source], blank for none),
     * later ones go to the same session. What the agent says and does is added as it happens.
     */
    fun jules(a: Account, chat: String, source: String, text: String, going: () -> Boolean, add: (String) -> Unit) {
        var session = store.getString("$chat:s", "").orEmpty()
        val seen = store.getStringSet("$chat:seen", emptySet()).orEmpty().toMutableSet()
        if (session.isEmpty()) {
            val b = JSONObject().put("prompt", text)
            if (source.startsWith("sources/")) {
                b.put("sourceContext", JSONObject().put("source", source).put("githubRepoContext", JSONObject().put("startingBranch", branch(a, source))))
                b.put("automationMode", "AUTO_CREATE_PR")
            }
            session = ask(JULES + "sessions", a.key, b).optString("name")
            store.edit().putString("$chat:s", session).apply()
        } else ask(JULES + "$session:sendMessage", a.key, JSONObject().put("prompt", text))
        var news = false
        val started = System.currentTimeMillis()
        while (going() && System.currentTimeMillis() - started < 30 * 60_000L) {
            Thread.sleep(5000)
            val state = ask(JULES + session, a.key)
            var page = ""
            do {
                val r = ask(JULES + "$session/activities?pageSize=100" + if (page.isEmpty()) "" else "&pageToken=" + URLEncoder.encode(page, "UTF-8"), a.key)
                r.optJSONArray("activities").all().forEach { x ->
                    if (!seen.add(x.optString("name"))) return@forEach
                    val line = x.optJSONObject("agentMessaged")?.optString("agentMessage")
                        ?: x.optJSONObject("planGenerated")?.optJSONObject("plan")?.optJSONArray("steps").all().takeIf { it.isNotEmpty() }?.mapIndexed { i, s -> "${i + 1}. " + s.optString("title") }?.joinToString("\n")
                        ?: x.optJSONObject("progressUpdated")?.let { p -> listOf(p.optString("title"), p.optString("description")).filter { it.isNotBlank() }.joinToString("\n") }
                        ?: x.optJSONObject("sessionFailed")?.let { L("The agent did not finish") + " " + it.optString("reason") }
                    if (!line.isNullOrBlank()) { add((if (news) "\n\n" else "") + line); news = true }
                }
                page = r.optString("nextPageToken")
            } while (page.isNotEmpty())
            store.edit().putStringSet("$chat:seen", HashSet(seen)).apply()
            val now = state.optString("state")
            // right after a message the session may still carry its old state: wait for something new first
            val waited = System.currentTimeMillis() - started > 40_000
            if (now in setOf("COMPLETED", "FAILED", "PAUSED", "AWAITING_USER_FEEDBACK", "AWAITING_PLAN_APPROVAL") && (news || waited)) {
                state.optJSONArray("outputs").all().mapNotNull { it.optJSONObject("pullRequest")?.optString("url") }.forEach { add("\n\n" + L("Pull request") + ": " + it) }
                if (now == "AWAITING_PLAN_APPROVAL") { ask(JULES + "$session:approvePlan", a.key, JSONObject()); continue }
                return
            }
        }
        if (!news) add(L("Jules is still working; write again to see how far it is."))
    }
}
