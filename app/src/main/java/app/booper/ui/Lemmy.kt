package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.R
import app.booper.data.Extra
import app.booper.data.Network
import app.booper.engine.Engine
import app.booper.engine.Safe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Lemmy over its open API, a page of its own in Social. It is read without an account; one is only needed for joining.
 * Communities are written "c/name@server" and people "u/name@server"; Reddit names never hold an "@".
 */
internal object Lemmy {
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    /** One sign-in; [user] is "name@server". A server that no longer knows the token has [stale] set. */
    data class Account(val user: String, val host: String, val token: String, val stale: Boolean = false)
    /** Read by the screens, so they follow a sign-in or a change of account at once. The first one is the one in use. */
    private val list = mutableStateOf<List<Account>?>(null)
    val accounts: List<Account> get() = list.value ?: load().also { list.value = it }
    val user: String get() = accounts.firstOrNull()?.user.orEmpty()
    val on: Boolean get() = accounts.isNotEmpty()
    /** Its page in Social, also without an account. */
    var shown: Boolean get() = Extra.flag("lemmy_page", true); set(v) = Extra.set("lemmy_page", v)
    /** The server that is read without an account. */
    var guest: String get() = Extra.text("lemmy_guest").ifBlank { "lemmy.world" }; set(v) = Extra.put("lemmy_guest", v)
    /** What its first page shows: "Subscribed", "All" or "Local". */
    var view: String get() = Extra.text("lemmy_view").takeIf { it.isNotBlank() && (on || local.isNotEmpty() || it != "Subscribed") } ?: if (on) "Subscribed" else "All"; set(v) = Extra.put("lemmy_view", v)
    /** Whether adult communities are shown: on by itself for a signed-in account, so what it joined is all there. */
    var adult: Boolean get() = Extra.text("lemmy_nsfw").let { if (it.isBlank()) on else it == "1" }; set(v) = Extra.put("lemmy_nsfw", if (v) "1" else "0")
    /** The account is told too: a server's search goes by what the account says. */
    suspend fun tellAdult(v: Boolean) { if (on) withContext(Dispatchers.IO) { runCatching { call("PUT", "user/save_user_settings", JSONObject().put("show_nsfw", v)) } } }
    /** Communities joined on this phone only, "c/name@server"; used while there is no account. */
    val local: List<String> get() = Extra.text("lemmy_local").split('\n').filter { it.isNotBlank() }
    fun joined(c: String) = !on && local.any { it.equals(c, true) }
    /** Whose lists these are: post numbers of one server mean nothing on another. */
    val whose: String get() = user.ifBlank { "@$guest" } + "|" + view + (if (!on && view == "Subscribed") local.sorted().joinToString(",") else "") + if (adult) "|18" else ""
    private fun load(): List<Account> {
        val a = runCatching { JSONArray(sp().getString("lemmyAccounts", "[]")) }.getOrDefault(JSONArray())
        val l = (0 until a.length()).map { a.getJSONObject(it) }.map { Account(it.getString("u"), it.getString("h"), Safe.unlock(it.getString("t")), it.optBoolean("s")) }
        // the single account of earlier versions
        val u = sp().getString("lemmyUser", "").orEmpty()
        return if (l.isEmpty() && u.isNotBlank()) listOf(Account(u, sp().getString("lemmyHost", "").orEmpty(), Safe.unlock(sp().getString("lemmyToken", "").orEmpty()))) else l
    }
    @Synchronized private fun save(l: List<Account>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("u", it.user).put("h", it.host).put("t", Safe.lock(it.token)).put("s", it.stale)) }
        sp().edit().putString("lemmyAccounts", a.toString()).remove("lemmyUser").remove("lemmyHost").remove("lemmyToken").apply()
        list.value = l
    }
    fun use(name: String) { val a = accounts.firstOrNull { it.user == name } ?: return; if (a.user != user) save(listOf(a) + (accounts - a)) }
    fun remove(name: String) {
        val a = accounts.firstOrNull { it.user == name } ?: return
        Thread { runCatching { ask("POST", "user/logout", JSONObject(), a.host, a.token) } }.start()
        save(accounts - a)
    }

    /** Whether the server stands behind the names, "c/name@server". */
    var servers: Boolean get() = Extra.flag("lemmy_servers"); set(v) = Extra.set("lemmy_servers", v)
    /** A name as it is shown. */
    fun shownName(name: String) = if (!servers && mine(name)) name.substringBefore('@') else name
    fun mine(name: String) = name.startsWith("c/", true) || (name.startsWith("u/", true) && "@" in name)
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** The server wants the code of the two-step sign-in. */
    class NeedsCode : Exception(L("Enter the two-step code"))
    private class Refused : Exception(L("Sign in again"))
    /** The server is down or has too much to do; asking again, or another one, may help. */
    private class Busy(at: String, code: Int) : Exception(L("%s has too much to do right now").format(at) + if (code > 0) " ($code)" else "")

    /** Posts read from another server than the chosen one, so that their comments are asked there too. */
    private val servedBy = java.util.concurrent.ConcurrentHashMap<Long, String>()

    /** Asks the server of the account in use. */
    private fun call(method: String, path: String, body: JSONObject? = null, at: String = guest): JSONObject {
        val a = accounts.firstOrNull() ?: return if (method == "GET") ask(method, path, body, at, "") else error(L("This needs a Lemmy account"))
        return try { ask(method, path, body, a.host, a.token) }
        catch (e: Refused) { save(accounts.map { if (it.user == a.user) it.copy(stale = true) else it }); error("Lemmy (${a.user}): " + e.message) }
    }
    /** What is only read is asked up to three times when the server is overloaded. */
    private fun ask(method: String, path: String, body: JSONObject?, at: String, tok: String): JSONObject {
        var turn = 0
        while (true) try { return askOnce(method, path, body, at, tok) } catch (e: Busy) {
            if (method != "GET" || ++turn >= 3) throw e
            Thread.sleep(if (turn == 1) 700L else 2200L)
        }
    }
    private fun askOnce(method: String, path: String, body: JSONObject?, at: String, tok: String): JSONObject {
        val cn = URL("https://$at/api/v3/$path").openConnection() as HttpURLConnection
        cn.requestMethod = method; cn.connectTimeout = 12_000; cn.readTimeout = 20_000
        cn.setRequestProperty("Accept", "application/json"); cn.setRequestProperty("User-Agent", "Booper")
        if (tok.isNotBlank()) cn.setRequestProperty("Authorization", "Bearer $tok")
        if (body != null) { cn.doOutput = true; cn.setRequestProperty("Content-Type", "application/json"); cn.outputStream.use { it.write(body.toString().toByteArray()) } }
        try {
            val ok = try { cn.responseCode in 200..299 } catch (e: java.net.SocketTimeoutException) { throw Busy(at, 0) }
            if (cn.responseCode in 500..599 && cn.responseCode != 501) runCatching { cn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty().let { if (!it.trimStart().startsWith("{")) throw Busy(at, cn.responseCode) else error("Lemmy: " + runCatching { JSONObject(it).optString("error") }.getOrDefault("").ifBlank { cn.responseCode.toString() }) }
            val text = (if (ok) cn.inputStream else cn.errorStream)?.bufferedReader()?.readText().orEmpty()
            val o = runCatching { JSONObject(text) }.getOrNull()
            if (!ok || o == null) error("Lemmy: " + when (val e = o?.optString("error").orEmpty()) {
                "incorrect_login", "password_incorrect", "couldnt_find_that_username_or_email", "couldnt_find_person" -> L("Wrong name or password")
                "missing_totp_token" -> throw NeedsCode()
                "incorrect_totp_token" -> L("The two-step code is wrong or too old")
                "not_logged_in" -> throw Refused()
                "email_not_verified" -> L("Confirm your e-mail address on the server first")
                "registration_application_is_pending", "registration_application_pending", "registration_denied" -> L("This account still waits for its server's approval or e-mail check")
                "captcha_incorrect" -> L("The letters of the picture are wrong")
                "user_already_exists", "username_already_exists" -> L("This user name is taken")
                "email_already_exists" -> L("There already is an account with this e-mail address")
                "invalid_name" -> L("This user name is not allowed: only letters, digits and _")
                "invalid_password" -> L("The password must have 10 to 60 characters")
                "passwords_dont_match", "passwords_do_not_match" -> L("The passwords are not the same")
                "email_required", "invalid_email", "invalid_email_address" -> L("Enter a valid e-mail address")
                "registration_closed" -> L("This server takes no new members at the moment")
                "registration_application_answer_required" -> L("Answer the server's question")
                "rate_limit_error", "too_many_requests" -> L("Too many attempts. Wait a few minutes.")
                "site_ban", "deleted" -> L("The server has closed this account")
                "" -> cn.responseCode.toString()
                else -> e
            })
            return o
        } finally { cn.disconnect() }
    }

    /** Servers offered while signing in. */
    val known = listOf("lemmy.world", "lemmy.ml", "sh.itjust.works", "lemmy.dbzer0.com", "programming.dev", "feddit.org", "lemmy.ca", "lemmy.blahaj.zone")
    private val mailHosts = setOf("gmail.com", "googlemail.com", "outlook.com", "hotmail.com", "live.com", "icloud.com", "yahoo.com", "proton.me", "protonmail.com")
    private val hostName = Regex("[a-z0-9.-]+\\.[a-z]{2,}(:\\d+)?")

    /** The server meant by what was typed; "" when that does not say it. */
    fun serverOf(server: String, name: String): String {
        val typed = server.trim().lowercase().substringAfter("://").substringBefore('/').substringAfterLast('@')
        val h = typed.ifBlank { name.trim().removePrefix("@").substringAfter('@', "").lowercase().takeIf { it !in mailHosts }.orEmpty() }
        return h.takeIf { hostName.matches(it) }.orEmpty()
    }

    /** Signs in and puts the account first; accounts that are already here stay. */
    suspend fun login(server: String, name: String, password: String, code: String) = withContext(Dispatchers.IO) {
        val h = serverOf(server, name).ifBlank { error(L("Enter your Lemmy server, for example lemmy.world")) }
        // is there such a server at all? a wrong address should not look like a wrong password
        try { ask("GET", "site", null, h, "").getJSONObject("site_view") }
        catch (e: java.net.UnknownHostException) { error(L("There is no server with this address") + ": " + h) }
        catch (e: java.io.IOException) { error(L("The server does not answer") + ": " + h) }
        catch (e: Exception) { error(L("This is not a Lemmy server, or it is closed at the moment") + ": " + h) }
        val n = name.trim().removePrefix("@").removePrefix("u/")
        // an e-mail address signs in as it is; only the own server is cut from a name
        val who = if (n.substringAfter('@', "").equals(h, true)) n.substringBefore('@') else n
        val o = ask("POST", "user/login", JSONObject().put("username_or_email", who).put("password", password).apply { if (code.isNotBlank()) put("totp_2fa_token", code.filter { it.isDigit() }) }, h, "")
        val jwt = o.optString("jwt").takeIf { it.isNotBlank() && it != "null" } ?: error(L("This account still waits for its server's approval or e-mail check"))
        val real = runCatching { ask("GET", "site", null, h, jwt).getJSONObject("my_user").getJSONObject("local_user_view").getJSONObject("person").getString("name") }.getOrDefault(who)
        withContext(Dispatchers.Main) { val u = "$real@$h"; save(listOf(Account(u, h, jwt)) + accounts.filterNot { it.user.equals(u, true) }) }
    }

    /** What a server asks of someone who wants to become a member. */
    class Terms(val closed: Boolean, val mail: Boolean, val question: String, val captcha: Boolean)
    suspend fun terms(h: String): Terms = withContext(Dispatchers.IO) {
        val s = ask("GET", "site", null, h, "").getJSONObject("site_view").getJSONObject("local_site"); val mode = s.str("registration_mode")
        Terms(mode.equals("closed", true), s.optBoolean("require_email_verification"), if (mode.equals("RequireApplication", true)) s.str("application_question").ifBlank { "?" } else "", s.optBoolean("captcha_enabled"))
    }
    /** The picture with letters, and the number it goes by; null where there is none. */
    suspend fun letters(h: String): Pair<ByteArray, String>? = withContext(Dispatchers.IO) {
        ask("GET", "user/get_captcha", null, h, "").optJSONObject("ok")?.let { android.util.Base64.decode(it.getString("png"), android.util.Base64.DEFAULT) to it.getString("uuid") }
    }
    /** Makes an account. True: signed in; false: the server first wants the address confirmed, or looks at the application. */
    suspend fun register(h: String, name: String, mail: String, pw: String, answer: String, uuid: String, letters: String): Boolean = withContext(Dispatchers.IO) {
        val o = ask("POST", "user/register", JSONObject().put("username", name).put("password", pw).put("password_verify", pw).put("show_nsfw", false).apply {
            if (mail.isNotBlank()) put("email", mail); if (answer.isNotBlank()) put("answer", answer); if (uuid.isNotBlank()) put("captcha_uuid", uuid).put("captcha_answer", letters) }, h, "")
        val jwt = o.str("jwt"); if (jwt.isBlank()) return@withContext false
        withContext(Dispatchers.Main) { val u = "$name@$h"; save(listOf(Account(u, h, jwt)) + accounts.filterNot { it.user.equals(u, true) }) }
        true
    }
    /** The server sends a link for a new password. */
    suspend fun forgot(h: String, mail: String) { withContext(Dispatchers.IO) { ask("POST", "user/password_reset", JSONObject().put("email", mail), h, "") } }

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
            p.optBoolean("nsfw") || c.optBoolean("nsfw"), site = url.lowercase(), joined = v.str("subscribed").let { it == "Subscribed" || it == "Pending" } || joined("c/" + full(c.str("name"), c.str("actor_id"))), lemmy = p.optLong("id"))
    }

    /** One page of the joined communities (an empty [word]), of a community, a person or a search; [after] is what the page before returned. */
    suspend fun page(after: String, sort: String, word: String, nsfw: Boolean): Pair<List<FeedPost>, String> = withContext(Dispatchers.IO) {
        // "server<tab>number of the page<tab>where it goes on"; a list goes on at the server it began on
        val p = after.split('\t')
        val (at, nr, next) = if (p.size == 3) Triple(p[0], p[1].toIntOrNull() ?: 1, p[2]) else Triple(guest, 1, "")
        val rich = adult && word.isBlank() && view == "All"
        suspend fun from(h: String): Pair<List<FeedPost>, String> = kotlinx.coroutines.coroutineScope {
            val more: kotlinx.coroutines.Deferred<List<FeedPost>>? = if (rich) async(Dispatchers.IO) { runCatching { adultPage(nr, sort, h) }.getOrDefault(emptyList<FeedPost>()) } else null
            val (l, n) = pageAt(next, sort, word, nsfw, h)
            val extra = more?.await().orEmpty()
            val all = if (extra.isEmpty()) l else {
                // one of them after every normal post, the rest below
                val had = l.mapTo(HashSet()) { it.id }; val x = extra.filter { had.add(it.id) }
                (0 until maxOf(l.size, x.size)).flatMap { i -> listOfNotNull(l.getOrNull(i), x.getOrNull(i)) }
            }
            if (!on && h != guest) all.forEach { servedBy[it.lemmy] = h }
            all to if (n.isEmpty()) "" else "$h\t${nr + 1}\t$n"
        }
        try { from(at) } catch (e: Busy) {
            // without an account any server will do for the start of a list
            if (on || nr > 1) throw e
            known.filter { it != at }.take(3).firstNotNullOfOrNull { h -> runCatching { from(h) }.getOrNull() } ?: throw e
        }
    }

    /** Adult communities met so far: a server names none, so they are learned from the posts. */
    private fun learn(l: List<FeedPost>) {
        val old = Extra.text("lemmy_adult").split('\n').filter { it.isNotBlank() }
        val new = (l.filter { it.nsfw }.map { it.user } + old).distinct().take(80)
        if (new.toSet() != old.toSet()) Extra.put("lemmy_adult", new.joinToString("\n"))
    }
    /** More adult posts: what stands among the newest ones, and a few of the communities they come from, in turns. */
    private suspend fun adultPage(nr: Int, sort: String, at: String): List<FeedPost> = kotlinx.coroutines.coroutineScope {
        fun read(path: String) = async(Dispatchers.IO) { runCatching { posts(call("GET", "post/list?show_nsfw=true&type_=All&$path", at = at).optJSONArray("posts")).filter { it.nsfw } }.getOrDefault(emptyList()) }
        val base = listOf(read("sort=Hot&limit=50&page=${nr * 2 - 1}"), read("sort=Hot&limit=50&page=${nr * 2}"))
        var known = Extra.text("lemmy_adult").split('\n').filter { it.isNotBlank() }
        val first = if (known.isEmpty()) base.map { it.await() }.also { learn(it.flatten()) } else null
        if (first != null) known = Extra.text("lemmy_adult").split('\n').filter { it.isNotBlank() }
        val from = (nr - 1) * 4
        val order = orderName(sort, false)
        val some = if (known.isEmpty()) emptyList() else (from until from + minOf(4, known.size)).map { i -> read("sort=$order&limit=20&page=${1 + i / known.size}&community_name=" + enc(known[i % known.size].substring(2))) }
        val a = first ?: base.map { it.await() }.also { learn(it.flatten()) }
        val lists = some.map { it.await() } + a
        // taken in turns, so no community fills the screen
        val had = HashSet<String>()
        (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }.filter { had.add(it.id) }
    }
    private fun orderName(sort: String, home: Boolean) = when (sort.substringBefore(':')) { "new" -> "New"; "old" -> "Old"; "top" -> when (sort.substringAfter(':', topSpan(if (home) "week" else "all"))) { "day" -> "TopDay"; "week" -> "TopWeek"; "month" -> "TopMonth"; "year" -> "TopYear"; else -> "TopAll" }; "hot" -> "Hot"; "rising" -> "Scaled"; else -> "Active" }

    private suspend fun pageAt(after: String, sort: String, word: String, nsfw: Boolean, at: String): Pair<List<FeedPost>, String> = withContext(Dispatchers.IO) {
        val order = orderName(sort, word.isBlank())
        val nr = after.toIntOrNull() ?: 1
        @Suppress("NAME_SHADOWING") val nsfw = nsfw || adult
        val home = "c/" + word.drop(2).substringBefore(' '); val inside = if (word.startsWith("c/", true)) word.substringAfter(' ', "").trim() else ""
        when {
            // the communities joined on this phone, asked together and taken in turns
            word.isBlank() && !on && view == "Subscribed" -> {
                val l = kotlinx.coroutines.coroutineScope { local.map { c -> async(Dispatchers.IO) { runCatching { posts(call("GET", "post/list?limit=20&sort=$order&show_nsfw=$nsfw&type_=All&page=$nr&community_name=" + enc(c.substring(2)), at = at).optJSONArray("posts")) } } }.map { it.await() } }
                if (l.isNotEmpty() && l.all { it.isFailure }) throw l[0].exceptionOrNull()!!
                val all = l.map { it.getOrDefault(emptyList()) }
                val mixed = if (order == "New") all.flatten().sortedByDescending { it.ts } else if (order == "Old") all.flatten().sortedBy { it.ts } else (0 until (all.maxOfOrNull { it.size } ?: 0)).flatMap { i -> all.mapNotNull { it.getOrNull(i) } }
                mixed to if (mixed.isEmpty()) "" else "${nr + 1}"
            }
            inside.isNotEmpty() -> {
                val l = posts(call("GET", "search?q=${enc(inside)}&type_=Posts&sort=${if (order == "Active" || order == "Scaled") "TopAll" else order}&listing_type=All&limit=50&page=$nr&community_name=" + enc(home.substring(2)), at = at).optJSONArray("posts"))
                l to if (l.isEmpty()) "" else "${nr + 1}"
            }
            word.startsWith("u/", true) -> {
                val l = posts(call("GET", "user?username=${enc(word.substring(2))}&sort=${if (order == "TopAll") order else "New"}&limit=50&page=$nr", at = at).optJSONArray("posts"))
                l to if (l.isEmpty()) "" else "${nr + 1}"
            }
            word.isNotBlank() && !word.startsWith("c/", true) -> {
                val l = posts(call("GET", "search?q=${enc(word)}&type_=Posts&sort=${if (order == "New") order else "TopAll"}&listing_type=All&limit=50&page=$nr", at = at).optJSONArray("posts"))
                l to if (l.isEmpty()) "" else "${nr + 1}"
            }
            else -> {
                val o = call("GET", "post/list?limit=50&sort=$order&show_nsfw=$nsfw" + (if (word.isBlank()) "&type_=$view" else "&type_=All&community_name=" + enc(home.substring(2))) + if (after.isBlank()) "" else "&page_cursor=" + enc(after), at = at)
                posts(o.optJSONArray("posts")) to o.str("next_page")
            }
        }
    }

    suspend fun join(community: String, on: Boolean): Boolean = withContext(Dispatchers.IO) { runCatching {
        if (!this@Lemmy.on) { Extra.put("lemmy_local", (local.filterNot { it.equals(community, true) } + if (on) listOf(community) else emptyList()).joinToString("\n")); return@runCatching true }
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
        val a = call("GET", "comment/list?post_id=$post&type_=All&sort=Hot&max_depth=8&limit=300", at = servedBy[post] ?: guest).optJSONArray("comments") ?: JSONArray()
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

/** The Lemmy accounts: one tap changes to another, and one more can always be added. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun LemmyDialog(start: String = "", done: () -> Unit) {
    var form by remember { mutableStateOf(if (Lemmy.on && start.isEmpty()) null else "") }
    var drop by remember { mutableStateOf<String?>(null) }
    Amoled {
        ModalBottomSheet(done, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_net_lemmy), null, Modifier.size(34.dp), tint = Color.White)
                    Text("Lemmy", Modifier.padding(start = 12.dp), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                }
                val f = form
                if (f != null) LemmyForm(f, start, { if (Lemmy.on) form = null else done() }) { form = null }
                else {
                    Text(L("Tap an account to see its communities in Social."), Modifier.padding(top = 6.dp, bottom = 8.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // the order on the screen stays while another one is chosen
                    val order = remember { mutableStateListOf<String>() }
                    Lemmy.accounts.forEach { if (it.user !in order) order.add(it.user) }
                    order.mapNotNull { u -> Lemmy.accounts.firstOrNull { it.user == u } }.forEach { a ->
                        val now = a.user == Lemmy.user
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, if (now) Color.White else Color(0xFF333333), RoundedCornerShape(18.dp))
                            .clickable { if (a.stale) form = a.user else Lemmy.use(a.user) }.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (now) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null, Modifier.size(22.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 12.dp)) {
                                Text(a.user.substringBefore('@'), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (a.stale) L("Sign in again") else a.host, fontSize = 13.sp, color = if (a.stale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton({ drop = a.user }) { Icon(Icons.Outlined.Delete, L("Log out")) }
                        }
                    }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { form = "" }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Add, null); Text(L("Add another account"), Modifier.padding(start = 12.dp), fontSize = 16.sp)
                    }
                }
            }
        }
    }
    drop?.let { u ->
        AlertDialog(onDismissRequest = { drop = null }, title = { Text(L("Remove account?")) }, text = { Text(u) },
            confirmButton = { TextButton({ Lemmy.remove(u); drop = null; if (!Lemmy.on) form = "" }) { Text(L("Remove")) } }, dismissButton = { TextButton({ drop = null }) { Text(L("Cancel")) } })
    }
}

/** The sign-in; [again] is the account that has to sign in anew, "" for a new one. */
@Composable
private fun LemmyForm(again: String, start: String, back: () -> Unit, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf(again.substringAfter('@', "")) }
    var name by remember { mutableStateOf(again.substringBefore('@')) }
    var pw by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var askCode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    val ready = !busy && name.isNotBlank() && pw.isNotEmpty() && (!askCode || code.isNotBlank())
    fun go() {
        if (!ready) return
        busy = true; err = ""
        scope.launch {
            try { Lemmy.login(server, name, pw, code); Toast.makeText(Engine.appContext(), L("Connected"), Toast.LENGTH_SHORT).show(); done() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Lemmy.NeedsCode) { askCode = true; err = "" }
            catch (e: Exception) { err = e.message ?: "Lemmy" }
            busy = false
        }
    }
    var join by remember { mutableStateOf(start == "make") }
    if (join) { LemmyJoin(server.ifBlank { Lemmy.guest }, { join = false }, { h, n -> server = h; name = n; join = false }, done); return }
    var forgot by remember { mutableStateOf(start == "lost") }
    if (forgot) LemmyForgot(Lemmy.serverOf(server, name).ifBlank { Lemmy.guest }) { forgot = false }
    Text(L("Lemmy can be read without an account; with one you see and join your own communities. The password goes only to your server and is not kept."), Modifier.padding(top = 6.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val shape = RoundedCornerShape(16.dp)
    // no capitals and no corrections: they would spoil names and passwords
    OutlinedTextField(name, { name = it.trim() }, Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text(L("User name or e-mail")) }, singleLine = true, shape = shape,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
    OutlinedTextField(server, { server = it.trim() }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(L("Server, for example lemmy.world")) }, singleLine = true, shape = shape,
        placeholder = { Text(Lemmy.serverOf("", name)) }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next))
    Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val chosen = Lemmy.serverOf(server, name)
        Lemmy.known.filter { server.isBlank() || server in Lemmy.known || it.startsWith(server.lowercase()) }.forEach { h ->
            Text(h, Modifier.clip(CircleShape).background(if (h == chosen) Color.White else Color.Black).border(1.dp, Color(0xFF444444), CircleShape).clickable { server = h }.padding(horizontal = 14.dp, vertical = 8.dp),
                fontSize = 14.sp, color = if (h == chosen) Color.Black else Color.White)
        }
    }
    OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(L("Password")) }, singleLine = true, shape = shape,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = { IconButton({ show = !show }) { Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null) } },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }))
    if (askCode) OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(L("Enter the two-step code")) }, singleLine = true, shape = shape,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }))
    if (err.isNotBlank()) Text(err, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error)
    Box(Modifier.padding(top = 14.dp).fillMaxWidth().clip(shape).background(if (ready || busy) Color.White else Color(0xFF2B2B2E)).clickable(enabled = ready) { go() }.padding(15.dp), contentAlignment = Alignment.Center) {
        Text(if (busy) L("Working…") else L("Sign in"), color = if (ready || busy) Color.Black else Color.Gray, fontWeight = FontWeight.SemiBold)
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton({ join = true }) { Text(L("Create an account")) }
        TextButton({ forgot = true }) { Text(L("Forgot password?")) }
    }
    TextButton(back, Modifier.fillMaxWidth()) { Text(L("Cancel")) }
}

/** A new account on a server, made here: the server's question and its picture with letters are shown as they come. */
@Composable
private fun LemmyJoin(first: String, back: () -> Unit, wait: (String, String) -> Unit, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf(first) }
    var terms by remember { mutableStateOf<Lemmy.Terms?>(null) }
    var pic by remember { mutableStateOf<Pair<ByteArray, String>?>(null) }
    var turn by remember { mutableStateOf(0) }
    var name by remember { mutableStateOf("") }
    var mail by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf("") }
    var letters by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    val h = Lemmy.serverOf(host, "")
    androidx.compose.runtime.LaunchedEffect(h, turn) {
        pic = null; letters = ""; if (turn == 0) terms = null
        if (h.isBlank()) return@LaunchedEffect
        kotlinx.coroutines.delay(if (turn == 0) 500 else 0)
        try { val t = terms ?: Lemmy.terms(h).also { terms = it; err = "" }; if (t.captcha) pic = Lemmy.letters(h) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { err = L("The server does not answer") + ": " + h }
    }
    val t = terms
    val ready = !busy && t != null && !t.closed && name.length >= 3 && pw.length >= 10 && (!t.mail || "@" in mail) && (t.question.isBlank() || answer.isNotBlank()) && (pic == null || letters.isNotBlank())
    fun go() {
        if (!ready) return
        busy = true; err = ""
        scope.launch {
            try {
                if (Lemmy.register(h, name, mail, pw, answer.trim(), pic?.second.orEmpty(), letters.trim())) { Toast.makeText(Engine.appContext(), L("Connected"), Toast.LENGTH_SHORT).show(); done() }
                else { Toast.makeText(Engine.appContext(), L("The account was made. Confirm the e-mail you were sent; some servers also look at new accounts first. Then sign in here."), Toast.LENGTH_LONG).show(); wait(h, name) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            // the letters are good for one try only
            catch (e: Exception) { err = e.message ?: "Lemmy"; turn++ }
            busy = false
        }
    }
    val shape = RoundedCornerShape(16.dp); val plain = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next)
    @Composable fun line(v: String, label: String, kb: KeyboardOptions = plain, one: Boolean = true, set: (String) -> Unit) = OutlinedTextField(v, set, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(label) }, singleLine = one, shape = shape, keyboardOptions = kb)
    Text(L("Create an account"), Modifier.padding(top = 8.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    line(host, L("Server, for example lemmy.world")) { host = it.trim(); turn = 0 }
    Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Lemmy.known.forEach { k -> Text(k, Modifier.clip(CircleShape).background(if (k == h) Color.White else Color.Black).border(1.dp, Color(0xFF444444), CircleShape).clickable { host = k; turn = 0 }.padding(horizontal = 14.dp, vertical = 8.dp), fontSize = 14.sp, color = if (k == h) Color.Black else Color.White) }
    }
    if (t?.closed == true) Text(L("This server takes no new members at the moment"), Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error)
    line(name, L("User name")) { name = it.trim() }
    line(mail, L("E-mail") + if (t?.mail == true) "" else " (" + L("optional") + ")", plain.copy(keyboardType = KeyboardType.Email)) { mail = it.trim() }
    OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(L("Password, at least 10 characters")) }, singleLine = true, shape = shape, keyboardOptions = plain.copy(keyboardType = KeyboardType.Password),
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = { IconButton({ show = !show }) { Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null) } })
    if (!t?.question.isNullOrBlank()) {
        Text(L("The server asks:"), Modifier.padding(top = 12.dp), fontWeight = FontWeight.SemiBold)
        Text(redditText(t!!.question, MaterialTheme.colorScheme.primary), Modifier.padding(top = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        line(answer, L("Your answer"), KeyboardOptions.Default, one = false) { answer = it }
    }
    pic?.let { p ->
        val bmp = remember(p) { android.graphics.BitmapFactory.decodeByteArray(p.first, 0, p.first.size) }
        if (bmp != null) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(bmp.asImageBitmap(), L("Picture with letters"), Modifier.size(220.dp, 120.dp).clip(shape).background(Color.White))
            TextButton({ turn++ }) { Text(L("Another one")) }
        }
        line(letters, L("The letters in the picture")) { letters = it }
    }
    if (err.isNotBlank()) Text(err, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error)
    Box(Modifier.padding(top = 14.dp).fillMaxWidth().clip(shape).background(if (ready || busy) Color.White else Color(0xFF2B2B2E)).clickable(enabled = ready) { go() }.padding(15.dp), contentAlignment = Alignment.Center) {
        Text(if (busy) L("Working…") else L("Create an account"), color = if (ready || busy) Color.Black else Color.Gray, fontWeight = FontWeight.SemiBold)
    }
    TextButton(back, Modifier.fillMaxWidth().padding(top = 4.dp)) { Text(L("I already have an account")) }
}

/** A new password for a lost one: the server sends the link. */
@Composable
private fun LemmyForgot(first: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf(first) }
    var mail by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, title = { Text(L("Forgot password?")) }, text = { Column {
        Text(L("The server sends a link for a new password to the e-mail address of the account."), fontSize = 14.sp)
        OutlinedTextField(host, { host = it.trim() }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(L("Server, for example lemmy.world")) }, singleLine = true)
        OutlinedTextField(mail, { mail = it.trim() }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(L("E-mail")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        if (err.isNotBlank()) Text(err, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error)
    } }, confirmButton = { TextButton({
        busy = true; err = ""
        scope.launch {
            try { Lemmy.forgot(Lemmy.serverOf(host, ""), mail); Toast.makeText(Engine.appContext(), L("Look into your mail for the link"), Toast.LENGTH_LONG).show(); close() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { err = e.message ?: "Lemmy" }
            busy = false
        }
    }, enabled = !busy && "@" in mail && Lemmy.serverOf(host, "").isNotBlank()) { Text(L("Send")) } }, dismissButton = { TextButton(close) { Text(L("Cancel")) } })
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
