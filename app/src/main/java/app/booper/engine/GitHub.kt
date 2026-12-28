package app.booper.engine

import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

class GitError(val code: Int, message: String) : IOException(message)

/** GitHub over its official API, with a token the user made. */
object GitHub {
    class Account(val user: String, val token: String, val pic: String)

    /** What the app asks for: repositories, builds, notifications and the name of the account. */
    const val NEW_TOKEN = "https://github.com/settings/tokens/new?description=Booper&scopes=repo,workflow,notifications,read:user"
    private const val API = "https://api.github.com/"
    private fun sp() = Engine.appContext().getSharedPreferences("booper_git", 0)
    private fun read(): List<Account> = runCatching {
        val a = JSONArray(Safe.unlock(sp().getString("accounts", "").orEmpty())); (0 until a.length()).map { a.getJSONObject(it) }.map { Account(it.getString("u"), it.getString("t"), it.optString("p")) }
    }.getOrDefault(emptyList())

    /** The one in use is the first. */
    var accounts by mutableStateOf(read())
        private set
    val me get() = accounts.firstOrNull()
    val on get() = accounts.isNotEmpty()
    private fun keep(l: List<Account>) {
        accounts = l
        synchronized(kept) { kept.clear() }
        sp().edit().putString("accounts", Safe.lock(JSONArray(l.map { JSONObject().put("u", it.user).put("t", it.token).put("p", it.pic) }).toString())).apply()
    }
    fun use(user: String) { val a = accounts.firstOrNull { it.user == user } ?: return; keep(listOf(a) + (accounts - a)) }
    fun remove(user: String) { keep(accounts.filterNot { it.user == user }); runCatching { shelf().deleteRecursively() } }
    /** Checks the token with GitHub before it is kept. */
    suspend fun signIn(token: String) {
        val t = token.trim()
        val o = withContext(Dispatchers.IO) { JSONObject(String(open("GET", "user", null, t).use { it.inputStream.readBytes() })) }
        keep(listOf(Account(o.getString("login"), t, o.optString("avatar_url"))) + accounts.filterNot { it.user.equals(o.getString("login"), true) })
    }

    private class Kept(val etag: String, val text: String)
    /** The last answers: a page opened again is there at once, and an unchanged one costs nothing of the hourly limit. */
    private val kept = object : LinkedHashMap<String, Kept>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Kept>?) = size > 80 }
    fun known(path: String): String? = last(path)?.text

    /** The same answers on the phone, sealed: after a restart too the pages stand there at once and only what changed is loaded. */
    private fun shelf() = File(Engine.appContext().cacheDir, "gitkept")
    private fun place(key: String) = File(shelf(), Engine.hash(me?.user.orEmpty() + " " + key))
    private fun last(key: String): Kept? {
        synchronized(kept) { kept[key] }?.let { return it }
        if (me == null || key.isEmpty()) return null
        val k = runCatching { place(key).takeIf { it.exists() }?.let { Safe.unlock(it.readText()) }?.takeIf { '\n' in it }?.let { Kept(it.substringBefore('\n'), it.substringAfter('\n')) } }.getOrNull() ?: return null
        return synchronized(kept) { kept.getOrPut(key) { k } }
    }
    private var writes = 0
    private fun store(key: String, k: Kept) {
        // questions about a moment are never asked twice, and without the key nothing is written in the open
        if (Safe.locked || "since=" in key || k.text.length > 1_200_000) return
        runCatching {
            shelf().mkdirs()
            val to = place(key); val part = File(to.path + "." + System.nanoTime())
            part.writeText(Safe.lock(k.etag + "\n" + k.text)); part.renameTo(to)
            if (writes++ % 25 == 0) shelf().listFiles()?.sortedByDescending { it.lastModified() }?.drop(150)?.forEach { it.delete() }
        }
    }

    private inline fun <T> HttpURLConnection.use(f: (HttpURLConnection) -> T): T = try { f(this) } finally { disconnect() }
    private fun problem(cn: HttpURLConnection): GitError {
        val code = cn.responseCode
        val o = runCatching { JSONObject(cn.errorStream.bufferedReader().readText()) }.getOrNull()
        val more = o?.optJSONArray("errors")?.let { a -> (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.optString("message")?.ifBlank { null } ?: a.optString(i).takeIf { !it.startsWith("{") && it.isNotBlank() } } }.orEmpty()
        return GitError(code, (listOf(o?.optString("message").orEmpty().ifBlank { "GitHub $code" }) + more).joinToString("\n"))
    }
    /** An answered request. The token is only sent to GitHub's API here: files lie elsewhere, and are asked for without it. */
    private fun open(method: String, path: String, body: String?, token: String, etag: String = "", form: String = "application/vnd.github+json"): HttpURLConnection {
        var url = URL(API + path)
        for (hop in 0..4) {
            val cn = url.openConnection() as HttpURLConnection
            cn.connectTimeout = 15_000; cn.readTimeout = 40_000; cn.instanceFollowRedirects = false
            cn.requestMethod = method
            cn.setRequestProperty("User-Agent", "BooperAndroid")
            if (url.protocol == "https" && url.host == "api.github.com") {
                cn.setRequestProperty("Authorization", "Bearer $token")
                cn.setRequestProperty("Accept", form); cn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                if (etag.isNotBlank()) cn.setRequestProperty("If-None-Match", etag)
            }
            if (body != null) { cn.doOutput = true; cn.setRequestProperty("Content-Type", "application/json"); cn.outputStream.use { it.write(body.toByteArray()) } }
            val code = cn.responseCode
            if (code == 304 || code in 200..299) return cn
            if (method == "GET" && code in 301..308) { val to = cn.getHeaderField("Location"); cn.disconnect(); url = URL(url, to ?: throw GitError(code, "GitHub $code")); if (url.protocol != "https") throw GitError(code, "GitHub $code"); continue }
            val e = problem(cn); cn.disconnect(); throw e
        }
        throw GitError(310, "GitHub")
    }
    private fun token() = me?.token ?: throw GitError(401, "GitHub")

    suspend fun get(path: String): String = fetch(path, path, "application/vnd.github+json")
    /** A text file such as a readme the way GitHub itself draws it. */
    suspend fun html(path: String): String = fetch(path, "html $path", "application/vnd.github.html")
    private suspend fun fetch(path: String, key: String, form: String): String = withContext(Dispatchers.IO) {
        val t = token(); val old = last(key)
        open("GET", path, null, t, old?.etag.orEmpty(), form).use { cn ->
            if (cn.responseCode == 304 && old != null) return@use old.text
            val s = String(cn.inputStream.readBytes())
            // the account may have changed meanwhile: its answers do not belong to the other one
            if (s.length < 2_000_000 && me?.token == t) { val k = Kept(cn.getHeaderField("ETag").orEmpty(), s); synchronized(kept) { kept[key] = k }; store(key, k) }
            s
        }
    }
    suspend fun send(method: String, path: String, body: JSONObject? = null): String = withContext(Dispatchers.IO) {
        // a request that carries nothing still has to say so
        open(method, path, body?.toString() ?: if (method == "GET" || method == "DELETE") null else "", token()).use { cn -> if (cn.responseCode == 204) "" else String(cn.inputStream.readBytes()) }
    }
    /** When each of [paths] was last changed on [ref]; asked through GitHub's graph, many in one question. */
    suspend fun changed(repo: String, ref: String, paths: List<String>): Map<String, String> {
        val out = HashMap<String, String>()
        paths.chunked(50).forEach { part ->
            val names = part.indices.joinToString("") { ",\$p$it:String!" }
            val asks = part.indices.joinToString(" ") { "f$it:history(first:1,path:\$p$it){nodes{committedDate}}" }
            val said = JSONObject().put("o", repo.substringBefore('/')).put("n", repo.substringAfter('/')).put("r", ref)
            part.forEachIndexed { i, p -> said.put("p$i", p) }
            val q = "query(\$o:String!,\$n:String!,\$r:String!$names){repository(owner:\$o,name:\$n){object(expression:\$r){... on Commit{$asks}}}}"
            val at = JSONObject(send("POST", "graphql", JSONObject().put("query", q).put("variables", said))).optJSONObject("data")?.optJSONObject("repository")?.optJSONObject("object") ?: return out
            part.forEachIndexed { i, p -> at.optJSONObject("f$i")?.optJSONArray("nodes")?.optJSONObject(0)?.optString("committedDate")?.takeIf { it.isNotBlank() }?.let { out[p] = it } }
        }
        return out
    }
    /** True and false are told by the status alone. */
    suspend fun yes(path: String): Boolean = withContext(Dispatchers.IO) { try { open("GET", path, null, token()).disconnect(); true } catch (e: GitError) { if (e.code == 404) false else throw e } }

    fun dir() = File(Engine.appContext().filesDir, "git").apply { mkdirs() }
    private fun clean(name: String) = name.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[\\p{Cntrl}:*?\"<>|]"), "_").trimStart('.').takeLast(100).ifBlank { "file" }

    /** Loads a file; [progress] gets 0..100 when the size is known. */
    suspend fun download(path: String, name: String, size: Long = 0, progress: (Int) -> Unit = {}): File = withContext(Dispatchers.IO) {
        val to = File(dir(), clean(name)); val part = File(dir(), "." + System.nanoTime())
        // the address of a release file answers with its description unless the file itself is asked for
        try {
            val cn = if ("/releases/assets/" in path) asset(path) else open("GET", path, null, token())
            cn.use { c -> c.inputStream.use { i -> part.outputStream().use { o ->
                val all = if (size > 0) size else c.contentLengthLong; val buf = ByteArray(64 * 1024); var got = 0L
                while (true) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); got += n; if (all > 0) progress((got * 100 / all).toInt().coerceIn(0, 100)) }
                if (all > 0 && got < all) throw IOException("The download was damaged")
            } } }
            to.delete(); if (!part.renameTo(to)) throw IOException("The download could not be saved")
            to
        } finally { part.delete() }
    }
    private fun asset(path: String): HttpURLConnection {
        val cn = URL(API + path).openConnection() as HttpURLConnection
        cn.connectTimeout = 15_000; cn.readTimeout = 40_000; cn.instanceFollowRedirects = false
        cn.setRequestProperty("User-Agent", "BooperAndroid"); cn.setRequestProperty("Authorization", "Bearer " + token()); cn.setRequestProperty("Accept", "application/octet-stream")
        if (cn.responseCode in 200..299) return cn
        if (cn.responseCode !in 301..308) { val e = problem(cn); cn.disconnect(); throw e }
        val to = URL(cn.getHeaderField("Location")); cn.disconnect()
        if (to.protocol != "https") throw GitError(310, "GitHub")
        val f = to.openConnection() as HttpURLConnection
        f.connectTimeout = 15_000; f.readTimeout = 40_000; f.setRequestProperty("User-Agent", "BooperAndroid")
        if (f.responseCode !in 200..299) { f.disconnect(); throw GitError(f.responseCode, "GitHub ${f.responseCode}") }
        return f
    }
    /** What a build left behind comes as a zip: its files, unpacked. */
    suspend fun unpack(zip: File): List<File> = withContext(Dispatchers.IO) {
        val out = ArrayList<File>(); val to = File(dir(), zip.nameWithoutExtension + "_").apply { deleteRecursively(); mkdirs() }
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            while (out.size < 200) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                // only the name counts, so nothing is written outside of the folder
                var f = File(to, clean(e.name)); if (f.exists()) f = File(to, "${out.size}_" + clean(e.name))
                f.outputStream().use { z.copyTo(it) }; out.add(f)
            }
        }
        zip.delete(); out
    }

    fun enc(path: String): String = Uri.encode(path, "/")
    fun ref(b: String): String = Uri.encode(b)
    /** Puts a file into the repository as one commit; [sha] is the version it takes the place of. */
    suspend fun commit(repo: String, path: String, bytes: ByteArray, message: String, branch: String, sha: String) {
        val b = withContext(Dispatchers.Default) { Base64.encodeToString(bytes, Base64.NO_WRAP) }
        send("PUT", "repos/$repo/contents/" + enc(path), JSONObject().put("message", message).put("content", b).put("branch", branch).apply { if (sha.isNotBlank()) put("sha", sha) })
    }

    /** Many files as one commit. */
    suspend fun commitAll(repo: String, files: List<Pair<String, ByteArray>>, message: String, branch: String, progress: (Int) -> Unit = {}) {
        val from = try { JSONObject(get("repos/$repo/git/ref/heads/" + enc(branch))).getJSONObject("object").getString("sha") }
        catch (e: GitError) {
            if (e.code != 404 && e.code != 409) throw e
            // an empty repository has no branch yet: its files come one by one
            files.forEachIndexed { i, (p, b) -> commit(repo, p, b, message, branch, ""); progress(i + 1) }; return
        }
        val base = JSONObject(get("repos/$repo/git/commits/$from")).getJSONObject("tree").getString("sha")
        val tree = org.json.JSONArray()
        files.forEachIndexed { i, (p, b) ->
            val text = withContext(Dispatchers.Default) { Base64.encodeToString(b, Base64.NO_WRAP) }
            val sha = JSONObject(send("POST", "repos/$repo/git/blobs", JSONObject().put("content", text).put("encoding", "base64"))).getString("sha")
            tree.put(JSONObject().put("path", p).put("mode", "100644").put("type", "blob").put("sha", sha)); progress(i + 1)
        }
        val made = JSONObject(send("POST", "repos/$repo/git/trees", JSONObject().put("base_tree", base).put("tree", tree))).getString("sha")
        val c = JSONObject(send("POST", "repos/$repo/git/commits", JSONObject().put("message", message).put("tree", made).put("parents", org.json.JSONArray().put(from)))).getString("sha")
        send("PATCH", "repos/$repo/git/refs/heads/" + enc(branch), JSONObject().put("sha", c))
    }
    /** A picture of a repository, private or not, for a page that shows its readme. */
    fun picture(repo: String, tail: String): Pair<String, java.io.InputStream>? = runCatching {
        val cn = URL("https://raw.githubusercontent.com/$repo/$tail").openConnection() as HttpURLConnection
        cn.connectTimeout = 15_000; cn.readTimeout = 40_000; cn.instanceFollowRedirects = false; cn.setRequestProperty("User-Agent", "BooperAndroid")
        me?.let { cn.setRequestProperty("Authorization", "token " + it.token) }
        if (cn.responseCode !in 200..299) { cn.disconnect(); return null }
        val kind = when (tail.substringBefore('?').substringAfterLast('.').lowercase()) { "svg" -> "image/svg+xml"; "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "gif" -> "image/gif"; "webp" -> "image/webp"; else -> cn.contentType?.substringBefore(';') ?: "image/png" }
        kind to cn.inputStream
    }.getOrNull()

    class Input(val name: String, val about: String, val start: String, val options: List<String>, val must: Boolean)
    /** The questions a workflow asks before it is started by hand; null when it can not be started by hand. */
    fun inputs(yaml: String): List<Input>? {
        val lines = yaml.lines().filter { it.isNotBlank() && !it.trimStart().startsWith("#") }
        fun deep(s: String) = s.length - s.trimStart().length
        fun plain(s: String) = s.trim().let { t -> if (t.length > 1 && (t[0] == '"' || t[0] == '\'') && t.indexOf(t[0], 1) > 0) t.substring(1, t.indexOf(t[0], 1)) else t.substringBefore(" #").trim() }
        fun list(s: String) = s.trim().removePrefix("[").substringBefore("]").split(',').map { plain(it) }.filter { it.isNotEmpty() }
        fun under(from: Int): IntRange { var e = from + 1; while (e < lines.size && (deep(lines[e]) > deep(lines[from]) || (deep(lines[e]) == deep(lines[from]) && lines[e].trimStart().startsWith("- ")))) e++; return from + 1 until e }
        val on = lines.indexOfFirst { Regex("""^["']?on["']?\s*:""").containsMatchIn(it) }
        if (on < 0) return null
        val said = lines[on].substringAfter(':').substringBefore(" #").trim()
        if (said.isNotEmpty()) return if ("workflow_dispatch" in said) emptyList() else null
        val at = under(on).firstOrNull { Regex("""^(- )?["']?workflow_dispatch["']?\s*:?""").containsMatchIn(lines[it].trimStart()) } ?: return null
        val head = under(at).firstOrNull { lines[it].trim().startsWith("inputs:") } ?: return emptyList()
        val body = under(head); if (body.isEmpty()) return emptyList()
        val level = deep(lines[body.first])
        return body.filter { deep(lines[it]) == level && ':' in lines[it] }.map { i ->
            val own = under(i)
            fun v(k: String) = own.firstOrNull { lines[it].trim().startsWith("$k:") }?.let { plain(lines[it].substringAfter(':')) }.orEmpty()
            val opt = own.firstOrNull { lines[it].trim().startsWith("options:") }
            val options = if (v("type") == "boolean") listOf("true", "false") else if (opt == null) emptyList() else lines[opt].substringAfter(':').trim().let { s -> if (s.startsWith("[")) list(s) else under(opt).map { plain(lines[it].trim().removePrefix("-")) } }
            Input(plain(lines[i].substringBeforeLast(':').ifBlank { lines[i] }).trim(), v("description"), v("default").ifBlank { if (v("type") == "boolean") "false" else options.firstOrNull().orEmpty() }, options, v("required") == "true")
        }
    }
}
