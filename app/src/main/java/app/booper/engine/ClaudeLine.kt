package app.booper.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Asks claude.ai without a page, with the account's own sign-in and under Booper's own name. Whether the site lets that
 * through depends on the connection; where it wants to see a browser first, the hidden page does the asking as before, and
 * this is tried again hours later. Nothing here pretends to be one, and the pass a browser was given stays with the browser.
 */
internal class ClaudeLine(private val accId: String) {
    /** The last answer came this way. */
    var open by mutableStateOf(false); private set
    @Volatile private var known = false
    @Volatile private var notBefore = 0L

    /** Status and body; null when the page has to be asked: the server has not carried out anything then. */
    suspend fun ask(method: String, path: String, heads: JSONObject, body: String?, data: ((String) -> Unit)?): Pair<Int, String>? {
        val now = android.os.SystemClock.elapsedRealtime()
        // only a plain question finds out whether the way is free
        if (now < notBefore || !known && (method != "GET" || data != null)) return null
        val jar = withContext(Dispatchers.Main) { runCatching { Engine.cookies(accId).getCookie(SITE) }.getOrNull() }.orEmpty()
            .split("; ").filter { it.isNotBlank() && !browsers(it.substringBefore('=')) }
        if (jar.none { it.startsWith("sessionKey=") }) return null
        val q = Request.Builder().url(SITE + path).header("User-Agent", Engine.OWN_UA).header("Cookie", jar.joinToString("; "))
            .header("Accept", if (data != null) "text/event-stream" else "application/json")
        heads.keys().forEach { k -> q.header(k, heads.optString(k)) }
        if (data != null) q.tag(DataUse.Line::class.java, DataUse.Line)
        q.method(method, body?.toRequestBody(JSON) ?: if (method == "GET" || method == "HEAD") null else ByteArray(0).toRequestBody(null))
        var answered = false
        return try {
            withContext(Dispatchers.IO) {
                val call = (if (data != null) long else short).newCall(q.build())
                // whoever asked has gone: the line is cut, so that the reading below ends too
                val watch = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { call.cancel() } }
                try { call.execute().use { r ->
                    val type = r.header("content-type").orEmpty()
                    // turned away at the door, or not taken for this account: the page may do better
                    if (r.header("cf-mitigated") != null || "html" in type || r.code == 401 || r.code == 403) { shut(); return@use null }
                    answered = true
                    val new = r.headers("set-cookie").filterNot { browsers(it.substringBefore('=')) }
                    if (new.isNotEmpty()) withContext(Dispatchers.Main) { runCatching { Engine.cookies(accId).let { c -> new.forEach { c.setCookie(SITE, it) } } } }
                    withContext(Dispatchers.Main) { known = true; open = true }
                    if (data == null || !r.isSuccessful || "event-stream" !in type) return@use r.code to r.body?.string().orEmpty()
                    val src = r.body!!.source(); val part = ArrayList<String>()
                    while (true) {
                        val l = src.readUtf8Line() ?: break
                        DataUse.add("claudeweb", l.length + 1L); DataUse.detail("live", l.length + 1L)
                        if (l.startsWith("data:")) part += l.drop(5).removePrefix(" ") else if (l.isEmpty() && part.isNotEmpty()) { runCatching { data(part.joinToString("\n")) }; part.clear() }
                    }
                    if (part.isNotEmpty()) runCatching { data(part.joinToString("\n")) }
                    200 to ""
                } } finally { watch.cancel() }
            }
        } catch (e: CancellationException) { throw e } catch (e: java.io.IOException) {
            // a question may be asked again on the page; of anything else nobody knows whether it arrived, and it is not sent twice
            if (method == "GET" && !answered) null else 0 to e.toString()
        }
    }
    private suspend fun shut() { notBefore = android.os.SystemClock.elapsedRealtime() + 6 * 3600_000L; withContext(Dispatchers.Main) { known = false; open = false } }

    private companion object {
        const val SITE = "https://claude.ai"
        val JSON = "application/json".toMediaType()
        /** Cloudflare's marks for the browser they were given to. */
        fun browsers(name: String) = name.trim().let { it.startsWith("cf_") || it.startsWith("__cf") || it.startsWith("_cf") }
        val short by lazy { OkHttpClient.Builder().eventListener(DataUse.listener).connectTimeout(12, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).retryOnConnectionFailure(false).followRedirects(false).build() }
        val long by lazy { short.newBuilder().readTimeout(5, TimeUnit.MINUTES).build() }
    }
}
