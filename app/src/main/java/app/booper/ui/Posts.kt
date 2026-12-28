package app.booper.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.data.Extra
import app.booper.engine.Engine
import app.booper.engine.Safe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One post of Bluesky, Pixiv or Tumblr. [who] is what opens its author; a video's address stands behind "#v=" of its picture. */
internal class Post(val src: String, val id: String, val name: String, val who: String, val pic: String, val text: String, val ts: Long, val media: List<FeedMedia>, val link: String,
                    val likes: Long = 0, val talks: Int = 0, val adult: Boolean = false, val liked: String = "", val cid: String = "", val by: String = "")
internal class Said(val name: String, val pic: String, val text: String, val deep: Int)

private class WebFail(val code: Int, val body: String) : Exception(runCatching { JSONObject(body).optString("message") }.getOrNull()?.takeIf { it.isNotBlank() } ?: "HTTP $code")
private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
private fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k)
private fun JSONArray?.all(): List<JSONObject> = (0 until (this?.length() ?: 0)).mapNotNull { this!!.optJSONObject(it) }
private fun time(s: String) = runCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrDefault(0L)

private suspend fun http(url: String, head: Map<String, String> = emptyMap(), method: String = "GET", body: String? = null): String = withContext(Dispatchers.IO) {
    val cn = URL(url).openConnection() as HttpURLConnection
    try {
        cn.requestMethod = method; cn.connectTimeout = 12_000; cn.readTimeout = 20_000
        head.forEach { (k, v) -> cn.setRequestProperty(k, v) }
        if (body != null) { cn.doOutput = true; cn.setRequestProperty("Content-Type", "application/json"); cn.outputStream.use { it.write(body.toByteArray()) } }
        else if (method == "POST") { cn.doOutput = true; cn.setFixedLengthStreamingMode(0); cn.outputStream.close() }
        val code = cn.responseCode
        val t = (if (code in 200..299) cn.inputStream else cn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw WebFail(code, t)
        t
    } finally { cn.disconnect() }
}

/** The text behind an open address. */
internal suspend fun pageText(url: String) = http(url, mapOf("User-Agent" to Engine.MOBILE_UA))

/** Who is followed on this phone only, without an account there: the id of each (a name, a number, a subreddit) with the name to show. */
internal object Follow {
    fun of(src: String): List<Pair<String, String>> = if (src == "tb") Tumblr.blogs.map { it to it } else Extra.text("follow_$src").split('\n').filter { it.isNotBlank() }.map { it.substringBefore('\t') to it.substringAfter('\t') }
    fun has(src: String, id: String) = of(src).any { it.first.equals(id, true) }
    fun set(src: String, id: String, name: String, on: Boolean) {
        if (id.isBlank()) return
        if (src == "tb") return Tumblr.follow(id, on)
        val l = of(src).filter { !it.first.equals(id, true) } + if (on) listOf(id to name.replace('\n', ' ').replace('\t', ' ').ifBlank { id }) else emptyList()
        Extra.put("follow_$src", l.joinToString("\n") { it.first + "\t" + it.second })
    }
    /** The next posts of everyone followed, newest first; each has a place of its own to go on from. */
    suspend fun page(src: String, after: String, most: Int = 40, one: suspend (String, String) -> Pair<List<Post>, String>): Pair<List<Post>, String> = coroutineScope {
        val at = if (after.isBlank()) null else JSONObject(after)
        val all = at?.keys()?.asSequence()?.toList() ?: of(src).map { it.first }
        val who = all.take(most)
        val gate = kotlinx.coroutines.sync.Semaphore(6)
        val got = who.map { w -> async { gate.acquire(); try { Result.success(one(w, at?.optString(w).orEmpty())) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Result.failure(e) } finally { gate.release() } } }.awaitAll()
        if (got.isNotEmpty() && got.all { it.isFailure }) throw got[0].exceptionOrNull()!!
        val next = JSONObject()
        all.drop(most).forEach { next.put(it, at?.optString(it).orEmpty()) }
        who.forEachIndexed { i, w -> got[i].getOrNull()?.let { (l, n) -> if (l.isNotEmpty() && n.isNotBlank()) next.put(w, n) } }
        got.flatMap { it.getOrNull()?.first.orEmpty() }.sortedByDescending { it.ts } to if (next.length() == 0) "" else next.toString()
    }
}

/** Bluesky by its open interface: read without an account, or as one of the accounts signed in with an app password. */
internal object Bsky {
    /** The password is not kept, only what the server gave for it. */
    class Acc(val did: String, val name: String, val host: String, val access: String, val refresh: String)
    var accounts by mutableStateOf(load()); private set
    val me get() = accounts.firstOrNull()
    private fun load(): List<Acc> = runCatching { JSONArray(Safe.unlock(Extra.text("bsky"))).all().map { Acc(it.str("did"), it.str("name"), it.str("host"), it.str("access"), it.str("refresh")) } }.getOrDefault(emptyList())
    private suspend fun save(l: List<Acc>) = withContext(Dispatchers.Main) {
        accounts = l
        Extra.put("bsky", if (l.isEmpty()) "" else Safe.lock(JSONArray(l.map { JSONObject().put("did", it.did).put("name", it.name).put("host", it.host).put("access", it.access).put("refresh", it.refresh) }).toString()))
    }
    suspend fun use(a: Acc) = save(listOf(a) + accounts.filter { it.did != a.did })
    suspend fun remove(a: Acc) = save(accounts.filter { it.did != a.did })

    suspend fun login(name: String, password: String, code: String) {
        val b = JSONObject().put("identifier", name.trim().removePrefix("@")).put("password", password.trim()).apply { if (code.isNotBlank()) put("authFactorToken", code.trim()) }
        val o = JSONObject(http("https://bsky.social/xrpc/com.atproto.server.createSession", method = "POST", body = b.toString()))
        val host = o.optJSONObject("didDoc")?.optJSONArray("service").all().firstOrNull { it.str("type") == "AtprotoPersonalDataServer" }?.str("serviceEndpoint")?.trimEnd('/')?.takeIf { it.startsWith("https://") } ?: "https://bsky.social"
        use(Acc(o.getString("did"), o.str("handle"), host, o.getString("accessJwt"), o.getString("refreshJwt")))
    }

    private val turn = Mutex()
    private suspend fun fresh(a: Acc): Acc = turn.withLock {
        // another request may have done it meanwhile
        accounts.firstOrNull { it.did == a.did }?.takeIf { it.access != a.access }?.let { return it }
        val o = JSONObject(http(a.host + "/xrpc/com.atproto.server.refreshSession", mapOf("Authorization" to "Bearer " + a.refresh), "POST"))
        val n = Acc(a.did, o.str("handle").ifBlank { a.name }, a.host, o.getString("accessJwt"), o.getString("refreshJwt"))
        save(accounts.map { if (it.did == n.did) n else it })
        n
    }
    suspend fun call(path: String, body: JSONObject? = null): JSONObject {
        val a = me
        if (a == null) {
            // two open servers with the same lists: where one is not reached the other is asked
            val hosts = listOf("https://public.api.bsky.app/xrpc/", "https://api.bsky.app/xrpc/").let { if (path.startsWith("app.bsky.feed.searchPosts")) it.reversed() else it }
            return JSONObject(try { http(hosts[0] + path) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { http(hosts[1] + path) })
        }
        suspend fun ask(x: Acc) = JSONObject(http(x.host + "/xrpc/" + path, mapOf("Authorization" to "Bearer " + x.access), if (body == null) "GET" else "POST", body?.toString()).ifBlank { "{}" })
        return try { ask(a) } catch (e: WebFail) { if (e.code == 401 || "ExpiredToken" in e.body) ask(fresh(a)) else throw e }
    }

    private val mature = setOf("porn", "sexual", "nudity", "graphic-media", "gore")
    private fun media(e: JSONObject?): List<FeedMedia> = when (e?.str("\$type")) {
        "app.bsky.embed.images#view" -> e.optJSONArray("images").all().map { FeedMedia(it.str("fullsize"), false) }
        "app.bsky.embed.video#view" -> listOf(FeedMedia(e.str("thumbnail") + "#v=" + e.str("playlist"), true))
        "app.bsky.embed.recordWithMedia#view" -> media(e.optJSONObject("media"))
        "app.bsky.embed.external#view" -> e.optJSONObject("external")?.str("uri")?.takeIf { ".gif" in it }?.let { listOf(FeedMedia(it, false)) }.orEmpty()
        else -> emptyList()
    }
    private fun beside(e: JSONObject?): String = when (e?.str("\$type")) {
        "app.bsky.embed.external#view" -> e.optJSONObject("external")?.takeIf { ".gif" !in it.str("uri") }?.let { it.str("title") + "\n" + it.str("uri") }.orEmpty()
        "app.bsky.embed.record#view" -> e.optJSONObject("record")?.let { r -> val t = r.optJSONObject("value")?.str("text").orEmpty(); if (t.isBlank()) "" else "@" + r.optJSONObject("author")?.str("handle") + ": " + t }.orEmpty()
        "app.bsky.embed.recordWithMedia#view" -> beside(e.optJSONObject("record")?.let { JSONObject().put("\$type", "app.bsky.embed.record#view").put("record", it.optJSONObject("record")) })
        else -> ""
    }
    fun post(p: JSONObject, by: String = ""): Post {
        val a = p.optJSONObject("author") ?: JSONObject(); val r = p.optJSONObject("record") ?: JSONObject(); val e = p.optJSONObject("embed"); val h = a.str("handle")
        return Post("bs", p.str("uri"), a.str("displayName").ifBlank { h }, h, a.str("avatar"), listOf(r.str("text"), beside(e)).filter { it.isNotBlank() }.joinToString("\n\n"), time(r.str("createdAt")), media(e),
            "https://bsky.app/profile/$h/post/" + p.str("uri").substringAfterLast('/'), p.optLong("likeCount"), p.optInt("replyCount"),
            p.optJSONArray("labels").all().any { it.str("val") in mature }, p.optJSONObject("viewer")?.str("like").orEmpty(), p.str("cid"), by)
    }
    suspend fun page(tab: String, word: String, after: String): Pair<List<Post>, String> {
        if (tab == "mine" && word.isBlank()) return Follow.page("bs", after) { w, at -> page("", "@$w", at) }
        // what its people marked as adult themselves; open for everyone
        if (tab == "adult" && word.isBlank()) return page("home", "#nsfw", after).let { (l, n) -> l.filter { it.adult } to n }
        val more = "&limit=50" + if (after.isBlank()) "" else "&cursor=" + enc(after)
        val o = call(when {
            word.startsWith("@") -> "app.bsky.feed.getAuthorFeed?filter=posts_no_replies&actor=" + enc(word.drop(1).trim()) + more
            word.isNotBlank() -> "app.bsky.feed.searchPosts?sort=" + (if (tab == "home") "latest" else "top") + "&q=" + enc(word) + more
            tab == "home" && me != null -> "app.bsky.feed.getTimeline?" + more.drop(1)
            else -> "app.bsky.feed.getFeed?feed=" + enc("at://did:plc:z72i7hdynmk6r22z27h6tvur/app.bsky.feed.generator/whats-hot") + more
        })
        val l = o.optJSONArray("posts")?.all()?.map { post(it) } ?: o.optJSONArray("feed").all().mapNotNull { x ->
            x.optJSONObject("post")?.let { p -> post(p, x.optJSONObject("reason")?.optJSONObject("by")?.let { it.str("displayName").ifBlank { it.str("handle") } }.orEmpty()) } }
        return l to o.str("cursor")
    }
    suspend fun thread(uri: String): Pair<Post, List<Said>> {
        val t = call("app.bsky.feed.getPostThread?depth=6&parentHeight=0&uri=" + enc(uri)).getJSONObject("thread")
        val out = ArrayList<Said>()
        fun walk(n: JSONObject, deep: Int) { n.optJSONArray("replies").all().forEach { r -> r.optJSONObject("post")?.let { val p = post(it); out += Said(p.name, p.pic, p.text, deep); walk(r, deep + 1) } } }
        walk(t, 0)
        return post(t.getJSONObject("post")) to out
    }
    /** Likes it or takes the like back; the address of the new like, or nothing. */
    suspend fun like(p: Post, old: String): String {
        val a = me ?: error(L("Sign in first"))
        if (old.isNotBlank()) { call("com.atproto.repo.deleteRecord", JSONObject().put("repo", a.did).put("collection", "app.bsky.feed.like").put("rkey", old.substringAfterLast('/'))); return "" }
        return call("com.atproto.repo.createRecord", JSONObject().put("repo", a.did).put("collection", "app.bsky.feed.like").put("record", JSONObject().put("\$type", "app.bsky.feed.like")
            .put("subject", JSONObject().put("uri", p.id).put("cid", p.cid)).put("createdAt", java.time.Instant.now().toString()))).str("uri")
    }
}

/** Pixiv as its own site reads it: rankings and searches for everyone, the followed artists with the sign-in of its page. */
internal object Pixiv {
    private fun cookie() = Sites.cookie("https://www.pixiv.net")
    private suspend fun ask(path: String) = JSONObject(http("https://www.pixiv.net/$path", mapOf("Cookie" to cookie(), "User-Agent" to Engine.DESKTOP_UA, "Referer" to "https://www.pixiv.net/")))
    private suspend fun body(path: String): JSONObject = ask("ajax/$path").let { if (it.optBoolean("error")) error(it.str("message").ifBlank { "Pixiv" }); it.getJSONObject("body") }

    private val spot = Regex("/img/(\\d{4}(?:/\\d\\d){5})/(\\d+)(_p0)?_")
    /** The large pictures, by the address of the small one. */
    private fun shots(small: String, pages: Int): List<FeedMedia> { val (day, id, many) = spot.find(small)?.destructured ?: return emptyList()
        return (0 until (if (many.isEmpty()) 1 else pages.coerceIn(1, 60))).map { FeedMedia("https://i.pximg.net/img-master/img/$day/$id${if (many.isEmpty()) "" else "_p$it"}_master1200.jpg", false) } }
    private fun work(o: JSONObject): Post? { val m = shots(o.str("url"), o.optInt("pageCount", 1)); if (m.isEmpty()) return null; val id = o.str("id")
        return Post("px", id, o.str("userName"), o.str("userId"), o.str("profileImageUrl"), o.str("title"), time(o.str("createDate")), m, "https://www.pixiv.net/artworks/$id", adult = o.optInt("xRestrict") > 0) }
    private fun works(o: JSONObject) = o.optJSONObject("thumbnails")?.optJSONArray("illust").all().mapNotNull { work(it) }

    suspend fun page(tab: String, word: String, after: String, adult: Boolean): Pair<List<Post>, String> {
        if (tab == "mine" && word.isBlank()) return Follow.page("px", after) { w, at -> page("", "@$w", at, adult) }
        val nr = after.toIntOrNull() ?: 1
        return when {
            word.startsWith("@") -> {
                val u = word.drop(1).trim(); val a = body("user/${enc(u)}/profile/all?lang=en")
                val ids = listOf("illusts", "manga").flatMap { k -> a.optJSONObject(k)?.keys()?.asSequence()?.toList().orEmpty() }.sortedByDescending { it.toLongOrNull() ?: 0 }.drop((nr - 1) * 40).take(40)
                if (ids.isEmpty()) return emptyList<Post>() to ""
                val w = body("user/${enc(u)}/profile/illusts?" + ids.joinToString("&") { "ids%5B%5D=$it" } + "&work_category=illustManga&is_first_page=0&lang=en").optJSONObject("works") ?: JSONObject()
                ids.mapNotNull { w.optJSONObject(it)?.let(::work) } to "${nr + 1}"
            }
            word.isNotBlank() -> { val d = body("search/artworks/${enc(word)}?word=${enc(word)}&order=date_d&mode=${if (adult) "all" else "safe"}&p=$nr&s_mode=s_tag&type=all&lang=en").optJSONObject("illustManga")
                val l = d?.optJSONArray("data").all().mapNotNull { work(it) }; l to if (l.isEmpty()) "" else "${nr + 1}" }
            tab == "home" -> { val l = works(body("follow_latest/illust?p=$nr&mode=all&lang=en")); l to if (l.isEmpty()) "" else "${nr + 1}" }
            tab == "tips" -> works(body("discovery/artworks?mode=${if (adult) "all" else "safe"}&limit=60&lang=en")) to "${nr + 1}"
            else -> {
                val o = ask("ranking.php?mode=$tab&format=json&p=$nr")
                o.optJSONArray("contents").all().mapNotNull { x -> val m = shots(x.str("url"), x.optString("illust_page_count").toIntOrNull() ?: 1); val id = x.str("illust_id")
                    if (m.isEmpty()) null else Post("px", id, x.str("user_name"), x.str("user_id"), x.str("profile_img"), "${x.optInt("rank")}. " + x.str("title"), x.optLong("illust_upload_timestamp") * 1000, m, "https://www.pixiv.net/artworks/$id", x.optLong("rating_count"),
                        adult = (x.optJSONObject("illust_content_type")?.optInt("sexual") ?: 0) > 1) } to (o.opt("next") as? Int)?.toString().orEmpty()
            }
        }
    }
    suspend fun talk(id: String): Pair<Post, List<Said>> {
        val o = body("illust/${enc(id)}?lang=en")
        val said = runCatching { body("illusts/comments/roots?illust_id=${enc(id)}&offset=0&limit=50&lang=en").optJSONArray("comments").all().filter { it.str("comment").isNotBlank() }.map { Said(it.str("userName"), it.str("img"), it.str("comment"), 0) } }.getOrDefault(emptyList())
        val m = shots(o.optJSONObject("urls")?.str("regular").orEmpty(), o.optInt("pageCount", 1))
        if (m.isEmpty()) error(L("Sign in to see this"))
        return Post("px", id, o.str("userName"), o.str("userId"), "", listOf(o.str("title"), plain(o.str("description"))).filter { it.isNotBlank() }.joinToString("\n\n"), time(o.str("createDate")), m, "https://www.pixiv.net/artworks/$id", o.optLong("likeCount"), o.optInt("commentCount"), o.optInt("xRestrict") > 0) to said
    }
}

/** Tumblr blogs by the list each blog offers for everyone; the ones read here are kept on this phone. */
internal object Tumblr {
    val blogs: List<String> get() = Extra.text("tumblr_blogs").split('\n').filter { it.isNotBlank() }
    fun follow(b: String, on: Boolean) = Extra.put("tumblr_blogs", (blogs.filter { it != b } + listOf(b).filter { on }).joinToString("\n"))
    fun name(t: String) = t.trim().removePrefix("@").substringAfter("://").removePrefix("www.").removePrefix("tumblr.com/").substringBefore(".tumblr.com").substringBefore('/').lowercase().filter { it.isLetterOrDigit() || it == '-' }

    private suspend fun ask(blog: String, more: String): JSONObject { val t = try { http("https://$blog.tumblr.com/api/read/json?$more") } catch (e: WebFail) { if (e.code == 404) error(L("No open blog with this name") + ": " + blog) else throw e }
        return JSONObject(t.substring(t.indexOf('{').coerceAtLeast(0), t.lastIndexOf('}') + 1)) }
    private val img = Regex("<img[^>]+src=\"([^\"]+)\""); private val clip = Regex("<source[^>]+src=\"([^\"]+)\""); private val still = Regex("poster=[\"']([^\"']+)")
    private fun post(blog: String, title: String, p: JSONObject): Post {
        val html = listOf("regular-title", "regular-body", "photo-caption", "video-caption", "link-text", "link-description", "link-url", "quote-text", "quote-source", "question", "answer", "conversation-text", "audio-caption").map { p.str(it) }.filter { it.isNotBlank() }.joinToString("<br><br>")
        val player = p.str("video-player") + html
        val pics = (p.optJSONArray("photos").all().map { it.str("photo-url-1280") }.ifEmpty { listOf(p.str("photo-url-1280")) } + img.findAll(html).map { plain(it.groupValues[1]) }).filter { it.startsWith("http") }.distinct()
        val poster = still.find(player)?.groupValues?.get(1).orEmpty()
        val films = clip.findAll(player).map { plain(it.groupValues[1]) }.filter { it.startsWith("http") }.distinct().map { FeedMedia("$poster#v=$it", true) }.toList()
        val from = p.str("reblogged-root-name").ifBlank { p.str("reblogged-from-name") }
        return Post("tb", blog + "/" + p.str("id"), title.ifBlank { blog }, blog, "https://api.tumblr.com/v2/blog/$blog.tumblr.com/avatar/96", plain(html), p.optLong("unix-timestamp") * 1000, films + pics.map { FeedMedia(it, false) }, p.str("url"),
            p.str("note-count").filter { it.isDigit() }.toLongOrNull() ?: 0, by = from)
    }
    private suspend fun of(blog: String, start: Int) = ask(blog, "num=20&start=$start").let { o -> val t = o.optJSONObject("tumblelog")?.str("title").orEmpty(); o.optJSONArray("posts").all().map { post(blog, t, it) } }
    suspend fun page(word: String, after: String): Pair<List<Post>, String> {
        val from = after.toIntOrNull() ?: 0
        val l = if (word.isNotBlank()) of(name(word), from) else coroutineScope {
            val got = blogs.map { b -> async { runCatching { of(b, from) } } }.awaitAll()
            if (got.isNotEmpty() && got.all { it.isFailure }) throw got[0].exceptionOrNull()!!
            got.flatMap { it.getOrDefault(emptyList()) }.sortedByDescending { it.ts }
        }
        return l to if (l.isEmpty()) "" else "${from + 20}"
    }
    suspend fun one(blog: String, id: String) = ask(blog, "id=" + enc(id)).let { o -> post(blog, o.optJSONObject("tumblelog")?.str("title").orEmpty(), o.optJSONArray("posts").all().first()) }
}
/** The words of a piece of HTML. */
private fun plain(html: String) = androidx.core.text.HtmlCompat.fromHtml(html.replace(Regex("<(img|figure|video|source)[^>]*>"), ""), androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT).toString().replace("\uFFFC", "").replace(Regex("\\n{3,}"), "\n\n").trim()

/** The sites whose sign-in is that of their own page, kept in the browser of this app. */
internal object Sites {
    val login = mapOf("px" to "https://accounts.pixiv.net/login?return_to=https%3A%2F%2Fwww.pixiv.net%2F&lang=en", "tb" to "https://www.tumblr.com/login")
    fun cookie(url: String) = runCatching { android.webkit.CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()
    fun on(src: String) = when (src) {
        // a signed-in session's cookie begins with the number of the person
        "px" -> Regex("PHPSESSID=\\d+_").containsMatchIn(cookie("https://www.pixiv.net"))
        "tb" -> "logged_in=1" in cookie("https://www.tumblr.com") || Extra.flag("in_tb")
        else -> false
    }
    /** Called for each page of a sign-in: true once, when it is through. */
    fun arrived(start: String, now: String): Boolean {
        val src = login.entries.firstOrNull { it.value == start }?.key ?: return false
        if (src == "tb" && android.net.Uri.parse(now).path.orEmpty().startsWith("/dashboard")) Extra.set("in_tb", true)
        if (!on(src)) return false
        Extra.set("page_$src", true); return true
    }
    fun out(src: String) {
        val m = android.webkit.CookieManager.getInstance(); val d = if (src == "px") "pixiv.net" else "tumblr.com"
        listOf("https://www.$d", "https://accounts.$d").forEach { u -> cookie(u).split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.forEach { n ->
            listOf("; Domain=.$d", "").forEach { dom -> m.setCookie(u, "$n=; Max-Age=0; Path=/; Secure$dom") } } }
        m.flush(); Extra.set("in_$src", false)
    }
}

/** What X offers for showing someone's posts on other pages: open without an account, but only a few times in a quarter of an hour, so an answer is kept for a while. */
internal object XOpen {
    private val had = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Post>>>()
    suspend fun of(name: String): List<Post> {
        val n = name.trim().removePrefix("@").lowercase(); val now = System.currentTimeMillis()
        had[n]?.takeIf { now - it.first < 15 * 60_000L }?.let { return it.second }
        val page = try { http("https://syndication.twitter.com/srv/timeline-profile/screen-name/" + enc(n), mapOf("User-Agent" to Engine.MOBILE_UA)) }
            catch (e: WebFail) { had[n]?.let { return it.second }; error(if (e.code == 429) L("X allows no more without an account for now. Try again in a few minutes, or sign in.") else L("X does not show this account without signing in") + ": @$n") }
        val data = Regex("<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL).find(page)?.groupValues?.get(1) ?: error(L("X does not show this account without signing in") + ": @$n")
        val l = JSONObject(data).optJSONObject("props")?.optJSONObject("pageProps")?.optJSONObject("timeline")?.optJSONArray("entries").all().mapNotNull { it.optJSONObject("content")?.optJSONObject("tweet")?.let(::post) }.sortedByDescending { it.ts }
        if (l.isEmpty()) error(L("X does not show this account without signing in") + ": @$n")
        had[n] = now to l
        return l
    }
    private val day = java.time.format.DateTimeFormatter.ofPattern("EEE MMM dd HH:mm:ss Z yyyy", java.util.Locale.ENGLISH)
    private fun post(o: JSONObject): Post {
        val t = o.optJSONObject("retweeted_status") ?: o; val by = if (t !== o) o.optJSONObject("user")?.str("name").orEmpty() else ""
        val u = t.optJSONObject("user") ?: JSONObject(); val who = u.str("screen_name"); val id = t.str("id_str")
        var said = t.str("full_text").ifBlank { t.str("text") }
        t.optJSONObject("entities")?.optJSONArray("urls").all().forEach { said = said.replace(it.str("url"), it.str("expanded_url")) }
        val media = (t.optJSONObject("extended_entities") ?: t.optJSONObject("entities"))?.optJSONArray("media").all()
        media.forEach { said = said.replace(it.str("url"), "") }
        t.optJSONObject("quoted_status")?.let { q -> said += "\n\n@" + q.optJSONObject("user")?.str("screen_name") + ": " + q.str("full_text").ifBlank { q.str("text") } }
        return Post("tw", id, u.str("name").ifBlank { who }, who, u.str("profile_image_url_https").replace("_normal.", "_bigger."), plain(said.replace("\n", "<br>")), runCatching { java.time.ZonedDateTime.parse(t.str("created_at"), day).toInstant().toEpochMilli() }.getOrDefault(0L),
            media.map { m -> val film = m.optJSONObject("video_info")?.optJSONArray("variants").all().filter { it.str("content_type") == "video/mp4" }.maxByOrNull { it.optLong("bitrate") }?.str("url").orEmpty()
                if (film.isNotEmpty()) FeedMedia(m.str("media_url_https") + "#v=" + film, true) else FeedMedia(m.str("media_url_https") + "?name=large", false) },
            "https://x.com/$who/status/$id", t.optLong("favorite_count"), t.optInt("reply_count"), t.optBoolean("possibly_sensitive"), by = by)
    }
}

/**
 * Reads the posts of a page that is open behind Booper's own list, with the sign-in of its account where it has one. It must stand
 * on the screen, covered, because the sites only fill what they believe is seen.
 */
internal class PageReader(val web: android.webkit.WebView) {
    private val turn = Mutex(); private var at = ""; private var ready = false
    init {
        web.settings.javaScriptEnabled = true; web.settings.domStorageEnabled = true; web.settings.userAgentString = Engine.MOBILE_UA; web.settings.mediaPlaybackRequiresUserGesture = true
        web.webViewClient = object : android.webkit.WebViewClient() {
            override fun onPageStarted(v: android.webkit.WebView, u: String, i: android.graphics.Bitmap?) { if (u.startsWith("https://")) ready = true }
            override fun shouldOverrideUrlLoading(v: android.webkit.WebView, r: android.webkit.WebResourceRequest) = r.url.scheme != "https"
            override fun onRenderProcessGone(v: android.webkit.WebView, d: android.webkit.RenderProcessGoneDetail): Boolean { at = ""; return true }
        }
    }
    private suspend fun js(code: String): String = kotlinx.coroutines.suspendCancellableCoroutine { c -> web.evaluateJavascript(code) { r -> if (c.isActive) c.resumeWith(Result.success(r.orEmpty())) } }
    private suspend fun read(): JSONObject? = kotlinx.coroutines.withTimeoutOrNull(6_000) { js(script + "\n;window.__bpPosts.read()") }?.let { t -> runCatching { JSONObject(org.json.JSONTokener(t).nextValue() as String) }.getOrNull() }
    private fun posts(src: String, o: JSONObject) = o.optJSONArray("posts").all().map { p ->
        Post(src, p.str("id"), p.str("name"), p.str("who"), p.str("pic"), p.str("text"), p.optLong("ts"), p.optJSONArray("media").all().map { m ->
            if (m.has("v")) FeedMedia(m.str("u") + if (m.str("v").isBlank()) "" else "#v=" + m.str("v"), true) else FeedMedia(m.str("u"), false) },
            p.str("link"), p.optLong("likes"), p.optInt("talks"), p.optBoolean("adult"), by = p.str("by").ifBlank { p.str("author").let { if (it.isBlank()) "" else "u/$it" } })
    }
    private fun open(url: String, again: Boolean) { if (again || at != url) { at = url; ready = false; web.loadUrl(url) } }
    private fun wall(src: String, o: JSONObject) = when (o.str("wall")) {
        "login" -> { if (src == "tb") Extra.set("in_tb", false); error(L("Sign in to see this")) }
        "blocked" -> error(L("The site refuses this connection for now. Try again later, or sign in."))
        else -> {}
    }
    /** The next posts of a page that are not in [have]; with [again] the page is opened anew. */
    suspend fun page(src: String, url: String, again: Boolean, have: Set<String>): Pair<List<Post>, String> = turn.withLock { withContext(Dispatchers.Main) {
        open(url, again)
        var last = 0; var still = 0; var got = emptyList<Post>()
        for (i in 0 until 50) {
            kotlinx.coroutines.delay(500)
            val o = (if (ready) read() else null) ?: continue
            got = posts(src, o).filter { it.id !in have }
            if (got.isEmpty()) { wall(src, o); if (o.optBoolean("end")) return@withContext got to "" }
            still = if (got.size == last) still + 1 else 0; last = got.size
            if (got.isNotEmpty() && ((got.size >= 8 && still >= 1) || still >= 6)) return@withContext got to if (o.optBoolean("end")) "" else "more"
            // nothing on the page yet: it is still loading, moving it would not help
            if (got.size < 8 && o.optJSONArray("posts").all().isNotEmpty() && i % 2 == 0) js("window.__bpPosts&&window.__bpPosts.more()")
        }
        if (got.isEmpty() && have.isEmpty()) { at = ""; error(L("The page showed no posts. Pull down to try again.")) }
        got to if (got.isEmpty()) "" else "more"
    } }
    /** One post with what is written under it. */
    suspend fun talk(src: String, url: String): Pair<Post, List<Said>> = turn.withLock { withContext(Dispatchers.Main) {
        open(url, true)
        val id = url.trimEnd('/').substringAfterLast('/')
        var post: Post? = null; var said = emptyList<Said>()
        for (i in 0 until 40) {
            kotlinx.coroutines.delay(500)
            val o = (if (ready) read() else null) ?: continue
            val l = posts(src, o); post = if (src == "tw") l.firstOrNull { it.id == id } else l.firstOrNull()
            if (post == null) { wall(src, o); continue }
            val now = if (src == "tw") l.filter { it.id != id }.map { Said(it.name, it.pic, it.text, 0) } else o.optJSONArray("said").all().map { Said(it.str("name"), it.str("pic"), it.str("text"), it.optInt("deep")) }
            if ((now.isNotEmpty() && now.size == said.size) || i > 16) { said = now; break }
            said = now
        }
        (post ?: error(L("The page showed no posts. Pull down to try again."))) to said
    } }
    companion object { private val script by lazy { Engine.asset("js/postpage.js") } }
}

/** One list as it was left: it stays while the app runs. */
internal class PostList {
    val posts = mutableStateListOf<Post>()
    var next by mutableStateOf("")
    var err by mutableStateOf("")
    var busy by mutableStateOf(false)
    var at = 0L
    val state = androidx.compose.foundation.lazy.LazyListState()
    suspend fun load(src: String, tab: String, word: String, reset: Boolean, reader: PageReader?) {
        if (busy) return
        busy = true; err = ""
        try {
            val after = if (reset) "" else next
            val had = if (reset) HashSet() else posts.mapTo(HashSet()) { it.id }
            suspend fun site(url: String): Pair<List<Post>, String> = (reader ?: error(L("Sign in to see this"))).page(src, url, reset, had)
            val who = if (word.startsWith("@")) word.drop(1).trim() else ""
            val (l, n) = when (src) {
                "bs" -> Bsky.page(tab, word, after)
                "px" -> Pixiv.page(tab, word, after, adult)
                "wk" -> Wiki.page(tab, word, after)
                "rs" -> if (who.isEmpty() && tab == "mine") Follow.page("rs", after, 4) { w, _ -> reader!!.page("rs", "https://www.reddit.com/r/" + enc(w) + "/new/", true, emptySet()).first to "" }
                    else site("https://www.reddit.com/r/" + (if (who.isEmpty()) "popular" else enc(who)) + "/")
                "tb" -> when {
                    who.isNotEmpty() || (word.isBlank() && tab == "blogs") -> Tumblr.page(word, after)
                    word.isNotBlank() -> site("https://www.tumblr.com/search/" + enc(word.removePrefix("#")) + if (tab == "home") "/recent" else "")
                    tab == "home" -> site("https://www.tumblr.com/dashboard")
                    else -> site("https://www.tumblr.com/explore/trending")
                }
                else -> if (reader == null) { if (who.isEmpty()) Follow.page("tw", after) { w, _ -> XOpen.of(w) to "" } else XOpen.of(who) to "" }
                    else site(when {
                        who.isNotEmpty() -> "https://x.com/" + enc(who)
                        word.isNotBlank() -> "https://x.com/search?q=" + enc(word) + if (tab == "home") "" else "&f=live"
                        tab == "mine" -> "https://x.com/search?f=live&q=" + enc(Follow.of("tw").joinToString(" OR ") { "from:" + it.first })
                        else -> "https://x.com/home"
                    })
            }
            if (reset) posts.clear()
            val have = posts.mapTo(HashSet()) { it.id }
            posts.addAll(l.filter { have.add(it.id) }); next = n; at = System.currentTimeMillis()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: java.io.IOException) { err = L("No connection to the site") + ": " + (e.message ?: "") } catch (e: Exception) { err = e.message ?: "Error" } finally { busy = false }
    }
    companion object {
        private val kept = object : LinkedHashMap<String, PostList>(8, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, PostList>?) = size > 10 }
        fun of(k: String) = kept.getOrPut(k) { PostList() }
        /** The name behind an id, from the lists read last. */
        fun nameOf(src: String, id: String) = Follow.of(src).firstOrNull { it.first.equals(id, true) }?.second ?: kept.values.firstNotNullOfOrNull { l -> l.posts.firstOrNull { it.src == src && it.who.equals(id, true) }?.name } ?: id
        var adult: Boolean get() = Extra.flag("posts_adult"); set(v) = Extra.set("posts_adult", v)
    }
}
/** The post a web address stands for: where it is from and its id there. */
internal fun postOf(url: String): Pair<String, String>? {
    val u = android.net.Uri.parse(url); val p = u.pathSegments; val h = u.host.orEmpty().removePrefix("www.")
    Wiki.idOf(url)?.let { if (u.query == null) return "wk" to it }
    return when {
        (h == "x.com" || h == "twitter.com" || h == "mobile.twitter.com") && p.size >= 3 && p[1] == "status" && socialAcc(app.booper.data.Network.TWITTER) != null -> "tw" to "https://x.com/${p[0]}/status/${p[2]}"
        h == "bsky.app" && p.size >= 4 && p[0] == "profile" && p[2] == "post" -> "bs" to "at://${p[1]}/app.bsky.feed.post/${p[3]}"
        h == "pixiv.net" && "artworks" in p -> p.getOrNull(p.indexOf("artworks") + 1)?.takeIf { x -> x.all { it.isDigit() } }?.let { "px" to it }
        h.endsWith(".tumblr.com") && p.size >= 2 && p[0] == "post" -> "tb" to h.substringBefore('.') + "/" + p[1]
        h == "tumblr.com" && p.size >= 2 && p[1].isNotEmpty() && p[1].all { it.isDigit() } -> "tb" to p[0].lowercase() + "/" + p[1]
        else -> null
    }
}
