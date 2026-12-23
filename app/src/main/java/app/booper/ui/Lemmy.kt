package app.booper.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Network
import app.booper.engine.Engine
import app.booper.engine.Safe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Lemmy over its open API. Its posts have the same shape as Reddit's and share one feed with them.
 * Communities are written "c/name@server" and people "u/name@server"; Reddit names never hold an "@".
 */
internal object Lemmy {
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    /** "name@server" of the signed-in account, "" without one. Read by the screens, so they follow a sign-in at once. */
    private val me = mutableStateOf<String?>(null)
    val user: String get() = me.value ?: sp().getString("lemmyUser", "").orEmpty().also { me.value = it }
    val on: Boolean get() = user.isNotBlank()
    private val host get() = sp().getString("lemmyHost", "").orEmpty()
    private val token get() = Safe.unlock(sp().getString("lemmyToken", "").orEmpty())

    fun mine(name: String) = name.startsWith("c/", true) || (name.startsWith("u/", true) && "@" in name)
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun call(method: String, path: String, body: JSONObject? = null, at: String = host, tok: String = token): JSONObject {
        val cn = URL("https://$at/api/v3/$path").openConnection() as HttpURLConnection
        cn.requestMethod = method; cn.connectTimeout = 12_000; cn.readTimeout = 20_000
        cn.setRequestProperty("Accept", "application/json"); cn.setRequestProperty("User-Agent", "Booper")
        if (tok.isNotBlank()) cn.setRequestProperty("Authorization", "Bearer $tok")
        if (body != null) { cn.doOutput = true; cn.setRequestProperty("Content-Type", "application/json"); cn.outputStream.use { it.write(body.toString().toByteArray()) } }
        try {
            val ok = cn.responseCode in 200..299
            val text = (if (ok) cn.inputStream else cn.errorStream)?.bufferedReader()?.readText().orEmpty()
            val o = runCatching { JSONObject(text) }.getOrNull()
            if (!ok || o == null) error("Lemmy: " + when (val e = o?.optString("error").orEmpty()) {
                "incorrect_login" -> L("Wrong name or password")
                "missing_totp_token", "incorrect_totp_token" -> L("Enter the two-step code")
                "not_logged_in" -> L("Sign in again")
                "" -> cn.responseCode.toString()
                else -> e
            })
            return o
        } finally { cn.disconnect() }
    }

    suspend fun login(server: String, name: String, password: String, code: String) = withContext(Dispatchers.IO) {
        // "name@server" is enough, the server field may then stay empty
        val h = server.trim().ifBlank { name.trim().removePrefix("@").substringAfter('@', "") }.removePrefix("https://").removePrefix("http://").trim('/').lowercase()
        if (!Regex("[a-z0-9.-]+\\.[a-z]{2,}(:\\d+)?").matches(h)) error(L("Enter your Lemmy server, for example lemmy.world"))
        val n = name.trim().removePrefix("@")
        // an e-mail address signs in as it is; only the own server is cut from a name
        val who = if (n.substringAfter('@', "").equals(h, true)) n.substringBefore('@') else n
        val o = call("POST", "user/login", JSONObject().put("username_or_email", who).put("password", password).apply { if (code.isNotBlank()) put("totp_2fa_token", code.trim()) }, h, "")
        val jwt = o.optString("jwt").takeIf { it.isNotBlank() && it != "null" } ?: error(L("This account still waits for its server's approval or e-mail check"))
        val real = runCatching { call("GET", "site", null, h, jwt).getJSONObject("my_user").getJSONObject("local_user_view").getJSONObject("person").getString("name") }.getOrDefault(who)
        sp().edit().putString("lemmyHost", h).putString("lemmyUser", "$real@$h").putString("lemmyToken", Safe.lock(jwt)).apply()
        withContext(Dispatchers.Main) { me.value = "$real@$h" }
    }
    fun logout() {
        val h = host; val t = token
        Thread { runCatching { call("POST", "user/logout", JSONObject(), h, t) } }.start()
        sp().edit().remove("lemmyHost").remove("lemmyUser").remove("lemmyToken").apply(); me.value = ""
    }

    private fun full(name: String, actor: String) = name + "@" + actor.substringAfter("://").substringBefore('/')
    private fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k)
    private fun time(s: String) = runCatching { java.time.Instant.parse(if (s.endsWith("Z")) s else s + "Z").toEpochMilli() }.getOrDefault(0L)

    private fun posts(a: JSONArray?): List<FeedPost> = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map { v ->
        val p = v.getJSONObject("post"); val c = v.getJSONObject("community"); val by = v.getJSONObject("creator")
        val url = p.str("url"); val thumb = p.str("thumbnail_url"); val kind = p.str("url_content_type")
        val media = when {
            kind.startsWith("video/") || Regex("""\.(mp4|webm|mov)(\?.*)?$""", RegexOption.IGNORE_CASE).containsMatchIn(url) -> listOf(FeedMedia("$thumb#v=$url", true))
            kind.startsWith("image/") || Regex("""\.(jpe?g|png|webp|gif|avif)(\?.*)?$""", RegexOption.IGNORE_CASE).containsMatchIn(url) -> listOf(FeedMedia(url, false))
            thumb.isNotBlank() -> listOf(FeedMedia(thumb, false))
            else -> emptyList()
        }
        val body = p.str("body")
        FeedPost("lm" + p.str("ap_id"), "c/" + full(c.str("name"), c.str("actor_id")), c.str("icon"),
            p.str("name") + (if (body.isNotBlank()) "\n\n$body" else "") + (if (url.isNotBlank() && media.none { it.url.endsWith(url) }) "\n\n$url" else ""),
            v.optJSONObject("counts")?.optLong("score") ?: 0L, time(p.str("published")), media, Network.REDDIT, "u/" + full(by.str("name"), by.str("actor_id")), p.str("ap_id"),
            p.optBoolean("nsfw") || c.optBoolean("nsfw"), site = url.lowercase(), joined = v.str("subscribed").let { it == "Subscribed" || it == "Pending" }, lemmy = p.optLong("id"))
    }

    /** One page of the joined communities (an empty [word]), of a community, a person or a search; [after] is what the page before returned. */
    suspend fun page(after: String, sort: String, word: String, nsfw: Boolean): Pair<List<FeedPost>, String> = withContext(Dispatchers.IO) {
        val order = when (sort) { "new" -> "New"; "top" -> if (word.isBlank()) "TopWeek" else "TopAll"; "hot" -> "Hot"; "rising" -> "Scaled"; else -> "Active" }
        val nr = after.toIntOrNull() ?: 1
        when {
            word.startsWith("u/", true) -> {
                val l = posts(call("GET", "user?username=${enc(word.substring(2))}&sort=${if (order == "TopAll") order else "New"}&limit=50&page=$nr").optJSONArray("posts"))
                l to if (l.isEmpty()) "" else "${nr + 1}"
            }
            word.isNotBlank() && !word.startsWith("c/", true) -> {
                val l = posts(call("GET", "search?q=${enc(word)}&type_=Posts&sort=${if (order == "New") order else "TopAll"}&listing_type=All&limit=50&page=$nr").optJSONArray("posts"))
                l to if (l.isEmpty()) "" else "${nr + 1}"
            }
            else -> {
                val o = call("GET", "post/list?limit=50&sort=$order&show_nsfw=$nsfw" + (if (word.isBlank()) "&type_=Subscribed" else "&type_=All&community_name=" + enc(word.substring(2))) + if (after.isBlank()) "" else "&page_cursor=" + enc(after))
                posts(o.optJSONArray("posts")) to o.str("next_page")
            }
        }
    }

    suspend fun join(community: String, on: Boolean): Boolean = withContext(Dispatchers.IO) { runCatching {
        val id = call("GET", "community?name=" + enc(community.removePrefix("c/"))).getJSONObject("community_view").getJSONObject("community").getLong("id")
        call("POST", "community/follow", JSONObject().put("community_id", id).put("follow", on)); true
    }.getOrDefault(false) }

    /** Communities (or people) that match what is typed. */
    suspend fun find(q: String, people: Boolean): List<RedditHit> = withContext(Dispatchers.IO) {
        val word = q.removePrefix("/").removePrefix("r/").removePrefix("c/").removePrefix("u/").removePrefix("!").trim()
        val a = call("GET", "search?q=${enc(word.substringBefore('@'))}&type_=${if (people) "Users" else "Communities"}&sort=TopAll&listing_type=All&limit=${if (people) 5 else 15}").optJSONArray(if (people) "users" else "communities") ?: JSONArray()
        (0 until a.length()).map { a.getJSONObject(it) }.map { v ->
            if (people) v.getJSONObject("person").let { RedditHit("u/" + full(it.str("name"), it.str("actor_id")), it.str("avatar"), "Lemmy", false, false) }
            else v.getJSONObject("community").let { RedditHit("c/" + full(it.str("name"), it.str("actor_id")), it.str("icon"), shortNumber(v.optJSONObject("counts")?.optLong("subscribers") ?: 0L) + " " + L("members"), it.optBoolean("nsfw"), v.str("subscribed").let { s -> s == "Subscribed" || s == "Pending" }) }
        }
    }

    /** The comments of a post in reading order: every answer below what it answers. */
    suspend fun comments(post: Long): List<RComment> = withContext(Dispatchers.IO) {
        val a = call("GET", "comment/list?post_id=$post&type_=All&sort=Hot&max_depth=8&limit=300").optJSONArray("comments") ?: JSONArray()
        val below = LinkedHashMap<String, MutableList<Pair<String, RComment>>>()
        for (i in 0 until a.length()) {
            val v = a.getJSONObject(i); val c = v.getJSONObject("comment"); val by = v.getJSONObject("creator")
            val path = c.str("path").split('.')
            val gone = c.optBoolean("deleted") || c.optBoolean("removed")
            below.getOrPut(path.getOrElse(path.size - 2) { "0" }) { ArrayList() }.add(c.str("id") to RComment((path.size - 2).coerceAtLeast(0), by.str("name"), if (gone) "…" else c.str("content"),
                c.optLong("creator_id") == v.getJSONObject("post").optLong("creator_id"), v.optBoolean("creator_is_moderator")))
        }
        val out = ArrayList<RComment>()
        fun walk(id: String) { below.remove(id)?.forEach { (k, c) -> out.add(c); walk(k) } }
        walk("0")
        out
    }
}

/** Sign in to Lemmy, or out of it. */
@Composable
internal fun LemmyDialog(done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    if (Lemmy.on) {
        AlertDialog(onDismissRequest = done, title = { Text("Lemmy") }, text = { Text(Lemmy.user) },
            confirmButton = { TextButton(done) { Text(L("Close")) } }, dismissButton = { TextButton({ Lemmy.logout(); done() }) { Text(L("Log out")) } })
        return
    }
    AlertDialog(onDismissRequest = done, title = { Text("Lemmy") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(L("Its communities appear together with Reddit in Social. The password goes only to your server and is not kept."), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            @Composable fun field(v: String, label: String, hidden: Boolean = false, set: (String) -> Unit) =
                OutlinedTextField(v, set, Modifier.fillMaxWidth().padding(top = 6.dp), label = { Text(label) }, singleLine = true, visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None)
            field(server, L("Server, for example lemmy.world")) { server = it }
            field(name, L("User name or e-mail")) { name = it }
            field(pw, L("Password"), true) { pw = it }
            field(code, L("Two-step code (if you use one)")) { code = it }
            if (err.isNotBlank()) Text(err, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = {
        TextButton({
            busy = true; err = ""
            scope.launch {
                runCatching { Lemmy.login(server, name, pw, code) }.onSuccess { Toast.makeText(Engine.appContext(), L("Connected"), Toast.LENGTH_SHORT).show(); done() }.onFailure { err = it.message ?: "Lemmy" }
                busy = false
            }
        }, enabled = !busy && name.isNotBlank() && pw.isNotBlank()) { Text(if (busy) L("Working…") else L("Sign in")) }
    }, dismissButton = { TextButton(done) { Text(L("Cancel")) } })
}

/** Subreddits, communities, Discord servers or whole pages of Social that open only with the phone's lock. */
internal object Places {
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    private val all = mutableStateOf<Set<String>?>(null)
    /** Opened with the lock; closed again some minutes after Social was left. */
    private val opened = mutableStateOf<Set<String>>(emptySet())
    private fun set(): Set<String> = all.value ?: sp().getStringSet("lockedPlaces", emptySet()).orEmpty().toSet().also { all.value = it }
    fun locked(k: String) = k.lowercase() in set()
    fun closed(k: String) = locked(k) && k.lowercase() !in opened.value
    fun forget() { opened.value = emptySet() }
    /** Runs [then] at once, or after the lock when [k] is closed. */
    fun enter(k: String, then: () -> Unit) { if (closed(k)) Nav.auth(L("Locked")) { opened.value = opened.value + k.lowercase(); then() } else then() }
    /** Locks at once; taking the lock away needs the lock. */
    fun flip(k: String) {
        val id = k.lowercase()
        fun save(s: Set<String>) { all.value = s; sp().edit().putStringSet("lockedPlaces", s).apply() }
        if (id in set()) Nav.auth(L("Locked")) { save(set() - id) } else { save(set() + id); opened.value = opened.value - id; Toast.makeText(Engine.appContext(), L("Locked"), Toast.LENGTH_SHORT).show() }
    }
}
