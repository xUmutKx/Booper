package app.booper.ui

import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Extra
import app.booper.data.Network
import app.booper.engine.Engine
import app.booper.engine.Safe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private val Dim = Color(0xFF9A9AA0)

/** Posts kept on this phone with their pictures and comments, so that they can be read without a connection. */
internal object Shelf {
    /** A post to be kept: from Reddit and Lemmy ([feed]) or from the other pages ([post]). */
    class Take(val src: String, val feed: FeedPost?, val post: Post?) { val link: String get() = feed?.link ?: post!!.link; val media get() = feed?.media ?: post!!.media }
    /** [down]: fetched with many others; [saved]: kept by its own button. */
    class Item(val take: Take, val at: Long, val saved: Boolean, val down: Boolean, val seen: Boolean, val size: Long, val whole: Boolean) {
        val link get() = take.link
        fun with(saved: Boolean = this.saved, down: Boolean = this.down, seen: Boolean = this.seen, size: Long = this.size, whole: Boolean = this.whole) = Item(take, at, saved, down, seen, size, whole)
    }
    private val all = mutableStateMapOf<String, Item>()
    val items: List<Item> get() = all.values.sortedByDescending { it.at }
    fun has(link: String) = all.containsKey(link)
    fun saved(link: String) = all[link]?.saved == true

    var pics: Boolean get() = Extra.flag("off_pics", true); set(v) = Extra.set("off_pics", v)
    var films: Boolean get() = Extra.flag("off_films"); set(v) = Extra.set("off_films", v)
    var talks: Boolean get() = Extra.flag("off_talks", true); set(v) = Extra.set("off_talks", v)
    var hideSeen: Boolean get() = Extra.flag("off_hide", true); set(v) = Extra.set("off_hide", v)
    var dropSeen: Boolean get() = Extra.flag("off_drop"); set(v) = Extra.set("off_drop", v)

    // ---------- on the disk: the list in one file, which a backup takes along, and what can be fetched again beside it
    private fun list() = File(Engine.appContext().filesDir, "offline.idx")
    private fun dir(link: String) = File(File(Engine.appContext().filesDir, "offline"), Engine.hash(link))
    private fun pic(url: String) = Engine.hash(url)
    private var reading: kotlinx.coroutines.Deferred<Unit>? = null
    /** The list is read once, before anything asks for it. */
    suspend fun ready() { withContext(Dispatchers.Main.immediate) { reading ?: feedScope.async {
        val l = withContext(Dispatchers.IO) { runCatching { val a = JSONArray(Safe.unlock(list().readText())); (0 until a.length()).mapNotNull { i -> runCatching { itemOf(a.getJSONObject(i)) }.getOrNull() } }.getOrElse { if (list().exists()) list().renameTo(File(list().path + ".lost")); emptyList() } }
        l.forEach { if (!all.containsKey(it.link)) all[it.link] = it }
    }.also { reading = it } }.await() }
    private var writing: kotlinx.coroutines.Job? = null; private var turn = 0
    private fun write() {
        turn++
        if (writing?.isActive == true) return
        writing = feedScope.launch { do { val mine = turn; delay(700); val l = all.values.toList()
            withContext(Dispatchers.IO) { runCatching { val t = File(list().path + ".tmp"); t.writeText(Safe.lock(JSONArray(l.map(::json)).toString())); t.renameTo(list()) } } } while (mine != turn) }
    }
    private fun media(l: List<FeedMedia>) = JSONArray(l.map { (if (it.video) "v" else "i") + it.url })
    private fun mediaOf(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getString(it).let { s -> FeedMedia(s.drop(1), s[0] == 'v') } }
    private fun json(i: Item): JSONObject { val o = JSONObject().put("src", i.take.src).put("at", i.at).put("saved", i.saved).put("down", i.down).put("seen", i.seen).put("size", i.size).put("whole", i.whole)
        i.take.feed?.let { p -> o.put("feed", JSONObject().put("id", p.id).put("user", p.user).put("pic", p.pic).put("text", p.caption).put("likes", p.likes).put("ts", p.ts).put("media", media(p.media)).put("net", p.net.id).put("extra", p.extra).put("link", p.link)
            .put("nsfw", p.nsfw).put("flair", p.flair).put("spoiler", p.spoiler).put("site", p.site).put("lemmy", p.lemmy).put("marks", p.marks)) }
        i.take.post?.let { p -> o.put("post", JSONObject().put("id", p.id).put("name", p.name).put("who", p.who).put("pic", p.pic).put("text", p.text).put("ts", p.ts).put("media", media(p.media)).put("link", p.link).put("likes", p.likes).put("talks", p.talks).put("adult", p.adult).put("cid", p.cid).put("by", p.by)) }
        return o }
    private fun itemOf(o: JSONObject): Item { val f = o.optJSONObject("feed"); val p = o.optJSONObject("post"); val src = o.getString("src")
        return Item(Take(src, f?.let { FeedPost(it.getString("id"), it.optString("user"), it.optString("pic"), it.optString("text"), it.optLong("likes"), it.optLong("ts"), mediaOf(it.optJSONArray("media")), Network.of(it.optString("net")), it.optString("extra"), it.getString("link"),
            it.optBoolean("nsfw"), it.optString("flair"), it.optBoolean("spoiler"), it.optString("site"), lemmy = it.optLong("lemmy"), marks = it.optString("marks")) },
            p?.let { Post(src, it.getString("id"), it.optString("name"), it.optString("who"), it.optString("pic"), it.optString("text"), it.optLong("ts"), mediaOf(it.optJSONArray("media")), it.getString("link"), it.optLong("likes"), it.optInt("talks"), it.optBoolean("adult"), cid = it.optString("cid"), by = it.optString("by")) }.also { require(f != null || it != null) }),
            o.optLong("at"), o.optBoolean("saved"), o.optBoolean("down"), o.optBoolean("seen"), o.optLong("size"), o.optBoolean("whole")) }

    // ---------- reading what is kept
    fun fileOf(link: String, url: String): File? = File(dir(link), pic(url)).takeIf { url.isNotBlank() && it.length() > 0 }
    private fun here(link: String, url: String) = fileOf(link, url)?.path ?: url
    private fun here(link: String, l: List<FeedMedia>) = l.map { m -> val still = m.url.substringBefore("#v="); val film = m.url.substringAfter("#v=", "")
        FeedMedia(here(link, still) + if (film.isEmpty()) "" else "#v=" + here(link, film), m.video) }
    fun shown(p: FeedPost) = p.copy(pic = here(p.link, p.pic), media = here(p.link, p.media))
    fun shown(p: Post) = Post(p.src, p.id, p.name, p.who, here(p.link, p.pic), p.text, p.ts, here(p.link, p.media), p.link, p.likes, p.talks, p.adult, "", p.cid, p.by)
    private suspend fun text(link: String, name: String) = withContext(Dispatchers.IO) { File(dir(link), name).takeIf { it.exists() }?.let { runCatching { Safe.unlock(it.readText()) }.getOrNull() } }
    suspend fun article(link: String): String? = text(link, "article")
    /** The comments kept with a post of Reddit or Lemmy; null when there are none here. */
    suspend fun comments(link: String): List<RComment>? = text(link, "talk")?.let { t -> runCatching { val a = JSONArray(t); (0 until a.length()).map { a.getJSONObject(it) }.map { o -> val x = o.optJSONArray("pics")
        RComment(o.optInt("deep"), o.optString("name"), o.optString("text"), o.optBoolean("op"), o.optBoolean("mod"), (0 until (x?.length() ?: 0)).map { x!!.getJSONObject(it) }.map { TextPic(here(link, it.optString("url")), it.optBoolean("small"), it.optDouble("ratio", 0.0).toFloat()) }) } }.getOrNull() }
    /** A post of the other pages with what was said under it, by its id or its address. */
    suspend fun thread(src: String, id: String): Pair<Post, List<Said>>? { ready()
        val p = all.values.firstOrNull { it.take.src == src && it.take.post.let { p -> p != null && (p.id == id || p.link == id) } }?.take?.post ?: return null
        val said = text(p.link, "talk")?.let { t -> runCatching { val a = JSONArray(t); (0 until a.length()).map { a.getJSONObject(it) }.map { Said(it.optString("name"), here(p.link, it.optString("pic")), it.optString("text"), it.optInt("deep")) } }.getOrNull() }.orEmpty()
        return shown(p) to said }

    // ---------- keeping and dropping
    fun save(t: Take) { feedScope.launch { ready(); val old = all[t.link]
        all[t.link] = old?.with(saved = true) ?: Item(t, System.currentTimeMillis(), true, false, false, 0, false); write()
        if (old?.whole != true) try { singles.withPermit { fetch(t.link, false) } } catch (e: CancellationException) { throw e } catch (e: Exception) { note = e.message ?: L("Did not work") } } }
    fun unsave(link: String) { val i = all[link] ?: return; if (i.down) { all[link] = i.with(saved = false); write() } else drop(listOf(link)) }
    fun drop(links: Collection<String>) { links.forEach { all.remove(it) }; write(); feedScope.launch(Dispatchers.IO) { links.forEach { if (!all.containsKey(it)) dir(it).deleteRecursively() } } }
    /** Takes them out of the downloads; those with a mark of their own stay among the saved ones. */
    fun clear(l: List<Item>) { l.filter { it.saved }.forEach { all[it.link] = it.with(down = false) }; drop(l.filter { !it.saved }.map { it.link }); write() }
    fun see(links: Collection<String>) { var any = false; links.forEach { k -> all[k]?.let { if (!it.seen) { all[k] = it.with(seen = true); any = true } } }; if (any) write() }
    private val singles = Semaphore(2)

    // ---------- fetching
    var busy by mutableStateOf(false); private set
    var done by mutableIntStateOf(0); private set
    var count by mutableIntStateOf(0); private set
    var got by mutableLongStateOf(0L); private set
    var note by mutableStateOf(""); private set
    private var job: kotlinx.coroutines.Job? = null
    fun fetchAll(l: List<Take>) {
        if (busy || l.isEmpty()) return
        busy = true; done = 0; count = l.size; got = 0; note = ""
        job = feedScope.launch { try { ready()
            val gate = Semaphore(3); var bad = 0
            coroutineScope { l.map { t -> async { gate.withPermit {
                val old = all[t.link]; all[t.link] = old?.with(down = true) ?: Item(t, System.currentTimeMillis(), false, true, false, 0, false); write()
                if (old?.whole != true && !fetch(t.link, true)) bad++
                done++
            } } }.awaitAll() }
            note = if (bad == 0) L("Downloaded") + ": ${l.size} · " + bytes(got) else L("%d posts are not complete").format(bad)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { note = e.message ?: L("Did not work") } finally { busy = false } }
    }
    fun stop() { job?.cancel(); note = L("Stopped; what came stays") }

    /** Pages that can only be read on the screen lend a second one for the comments while something is fetched. */
    @Volatile var aside: PageReader? = null
    fun lends(src: String) = busy && talks && src in setOf("tw", "rs")

    /** Everything that belongs to a post; false when a part of it did not come. */
    private suspend fun fetch(link: String, many: Boolean): Boolean {
        val t = all[link]?.take ?: return false; val d = dir(link); var fine = true
        try { withContext(Dispatchers.IO) {
            d.mkdirs()
            if (d.usableSpace < 80L * 1024 * 1024) throw java.io.IOException(L("The phone has no room left"))
            suspend fun get(url: String, film: Boolean = false): Boolean { val to = File(d, pic(url)); if (url.isBlank() || !url.startsWith("http") || to.length() > 0) return true
                return try { if (film && redditClip(url) != null) redditWhole(url)?.let { f -> f.copyTo(to, true); f.delete(); true } ?: false else { load(url, to); true } } catch (e: CancellationException) { throw e } catch (e: Exception) { false } }
            suspend fun part(f: suspend () -> Unit) { try { withTimeoutOrNull(60_000) { f(); 1 } ?: run { fine = false } } catch (e: CancellationException) { throw e } catch (e: Exception) { fine = false } }
            get(t.feed?.pic ?: t.post!!.pic)
            t.media.forEach { m -> val still = m.url.substringBefore("#v="); val film = if ("#v=" in m.url) m.url.substringAfter("#v=") else if (m.video) m.url else ""
                if (pics && !(m.video && still == film) && !get(still)) fine = false
                if (films && film.startsWith("http") && ".m3u8" !in film && "/embed" !in film && !get(film, true)) fine = false }
            if (t.src == "wk") part { val b = Wiki.body(t.post!!.id); File(d, "article").writeText(Safe.lock(b))
                if (pics) coroutineScope { val gate = Semaphore(4); Wiki.pictures(b).take(80).map { u -> async { gate.withPermit { if (get(u)) 0 else 1 } } }.awaitAll().sum().let { if (it > 0) fine = false } } }
            else if (talks) part { if (t.feed != null) {
                val l = redditTalk(t.feed.link, t.feed.lemmy)
                File(d, "talk").writeText(Safe.lock(JSONArray(l.map { c -> JSONObject().put("deep", c.depth).put("name", c.author).put("text", c.body).put("op", c.op).put("mod", c.mod).put("pics", JSONArray(c.pics.map { JSONObject().put("url", it.url).put("small", it.small).put("ratio", it.ratio.toDouble()) })) }).toString()))
                if (pics) l.flatMap { it.pics }.take(20).forEach { get(it.url) }
            } else { val p = t.post!!
                val said = when (t.src) { "bs" -> Bsky.thread(p.id).second; "px" -> Pixiv.talk(p.id).second
                    "tw", "rs" -> { if (many) for (i in 0 until 12) { if (aside != null) break; delay(250) }; aside?.talk(t.src, p.link)?.second ?: emptyList() }
                    else -> emptyList() }
                if (said.isNotEmpty()) { File(d, "talk").writeText(Safe.lock(JSONArray(said.map { JSONObject().put("name", it.name).put("pic", it.pic).put("text", it.text).put("deep", it.deep) }).toString()))
                    said.map { it.pic }.distinct().take(60).forEach { get(it) } }
            } }
        } } finally {
            val size = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { if (all.containsKey(link)) Engine.dirSize(d) else { d.deleteRecursively(); 0L } }
            all[link]?.let { if (many) got += size - it.size; all[link] = it.with(size = size, whole = fine) }; write()
        }
        return fine
    }
    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 12_000; readTimeout = 25_000; setRequestProperty("User-Agent", if (URL(url).host.let { it.endsWith("wikimedia.org") || it.endsWith("wikipedia.org") }) Engine.OWN_UA else Engine.MOBILE_UA); if (URL(url).host.endsWith("pximg.net")) setRequestProperty("Referer", "https://www.pixiv.net/") }
    private fun load(url: String, to: File) { val cn = open(url); val part = File(to.path + ".part")
        try { if (cn.responseCode !in 200..299) throw java.io.IOException("HTTP ${cn.responseCode}"); cn.inputStream.use { i -> part.outputStream().use { i.copyTo(it) } }; part.renameTo(to) } finally { cn.disconnect(); part.delete() } }

    /** About how much these will take: the servers are asked for the size of each file, the rest is counted by the usual size. */
    suspend fun estimate(l: List<Take>): Long = withContext(Dispatchers.IO) { val gate = Semaphore(8)
        val files = l.flatMap { t -> t.media.flatMap { m -> val still = m.url.substringBefore("#v="); val film = m.url.substringAfter("#v=", "")
            listOfNotNull(if (pics && still.startsWith("http")) still to 250_000L else null, if (films && film.startsWith("http") && ".m3u8" !in film && "/embed" !in film) film to 5_000_000L else null) } }.distinct()
        val sizes = files.map { (u, usual) -> async { gate.withPermit { runCatching { val c = open(u); c.requestMethod = "HEAD"; try { if (c.responseCode in 200..299 && c.contentLengthLong > 0) c.contentLengthLong else usual } finally { c.disconnect() } }.getOrDefault(usual) } } }.awaitAll()
        sizes.sum() + l.sumOf { if (it.src == "wk") (if (pics) 700_000L else 100_000L) else if (talks) 20_000L else 2_000L } }
}

/** The mark that keeps a post on this phone. */
@Composable
internal fun ShelfMark(p: Post) { val on = Shelf.saved(p.link)
    IconButton({ if (on) Shelf.unsave(p.link) else Shelf.save(Shelf.Take(p.src, null, p)) }, Modifier.size(38.dp)) { Icon(if (on) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder, L("Save"), Modifier.size(19.dp), tint = if (on) Color.White else Dim) } }

/** Lends a second page to what is being fetched. */
@Composable
internal fun ShelfReader(src: String, accId: String) {
    val r = rememberReader(src, accId) ?: return
    DisposableEffect(r) { Shelf.aside = r; onDispose { if (Shelf.aside === r) Shelf.aside = null } }
    androidx.compose.ui.viewinterop.AndroidView({ r.web }, Modifier.fillMaxSize())
}

/** The button at the top right of a page, with what it opens. [take] hands over that many posts of the page. */
@Composable
internal fun ShelfButton(src: String, name: String, take: suspend (Int) -> List<Shelf.Take>) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Shelf.ready() }
    IconButton({ open = true }, Modifier.size(42.dp)) {
        if (Shelf.busy) CircularProgressIndicator({ if (Shelf.count == 0) 0f else Shelf.done / Shelf.count.toFloat() }, Modifier.size(22.dp), color = Color.White, trackColor = Color(0xFF333333), strokeWidth = 2.dp)
        else Icon(Icons.Outlined.DownloadForOffline, L("Saved and downloaded"), tint = Color.White)
    }
    if (open) ShelfSheet(src, name, take) { open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShelfSheet(src: String, name: String, take: suspend (Int) -> List<Shelf.Take>, close: () -> Unit) {
    val mine = Shelf.items.filter { it.take.src == src }
    val saved = mine.filter { it.saved }; val down = mine.filter { it.down }
    var n by remember { mutableIntStateOf(0) }; var found by remember { mutableStateOf<List<Shelf.Take>?>(null) }; var size by remember { mutableStateOf<Long?>(null) }; var err by remember { mutableStateOf("") }
    val latest by rememberUpdatedState(take)
    LaunchedEffect(n) { found = null; err = ""; if (n > 0) try { found = latest(n) } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.message ?: L("Did not work") } }
    LaunchedEffect(found, Shelf.pics, Shelf.films, Shelf.talks) { size = null; found?.let { if (it.isNotEmpty()) size = Shelf.estimate(it) } }
    ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 14.dp)) {
            Text(L("Saved and downloaded") + " · " + name, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                @Composable fun Tile(icon: androidx.compose.ui.graphics.vector.ImageVector, t: String, l: List<Shelf.Item>, go: Boolean) = Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(Color(0xFF111111)).border(1.dp, Color(0xFF262626), RoundedCornerShape(22.dp)).clickable { close(); Nav.push(Screen.Shelf(src, go)) }.padding(16.dp)) {
                    Icon(icon, null, tint = Color.White); Text(t, Modifier.padding(top = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("${l.size} · " + bytes(l.sumOf { it.size }), color = Dim, fontSize = 13.sp)
                }
                Tile(Icons.Outlined.Bookmark, L("Bookmarks"), saved, true); Tile(Icons.Outlined.DownloadDone, L("Downloads"), down, false)
            }
            Header(L("Download posts of this page"))
            if (Shelf.busy) {
                LinearProgressIndicator({ if (Shelf.count == 0) 0f else Shelf.done / Shelf.count.toFloat() }, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp), color = Color.White, trackColor = Color(0xFF262626))
                Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) { Text("${Shelf.done} / ${Shelf.count} · " + bytes(Shelf.got), Modifier.weight(1f), color = Dim, fontSize = 14.sp); TextButton({ Shelf.stop() }) { Text(L("Stop"), color = Color.White) } }
            } else {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(10, 25, 50, 100, 200).forEach { k -> FilterChip(n == k, { n = if (n == k) 0 else k }, { Text("$k") }) } }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(Shelf.pics, { Shelf.pics = !Shelf.pics }, { Text(L("Pictures")) })
                    if (src != "wk") { FilterChip(Shelf.films, { Shelf.films = !Shelf.films }, { Text(L("Videos")) }); if (src != "tb") FilterChip(Shelf.talks, { Shelf.talks = !Shelf.talks }, { Text(L("Comments")) }) }
                }
                val l = found
                if (n > 0) Button({ l?.let { Shelf.fetchAll(it) }; n = 0 }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).height(50.dp), enabled = !l.isNullOrEmpty(), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black, disabledContainerColor = Color(0xFF222222), disabledContentColor = Dim)) {
                    Text(if (err.isNotBlank()) err else if (l == null) L("Looking for posts…") else if (l.isEmpty()) L("Nothing new on this page") else L("Download %d posts").format(l.size) + (size?.let { " · ≈ " + bytes(it) } ?: " · …"), fontSize = 16.sp)
                }
                if (Shelf.note.isNotBlank()) Text(Shelf.note, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = Dim, fontSize = 13.sp)
            }
            Header(L("Downloads"))
            SwitchRow(Icons.Outlined.VisibilityOff, L("Hide the ones I have seen"), null, Shelf.hideSeen) { Shelf.hideSeen = it }
            SwitchRow(Icons.Outlined.AutoDelete, L("Delete the ones I have seen"), L("When the list is left; saved ones stay"), Shelf.dropSeen) { Shelf.dropSeen = it }
        }
    }
}

/** What is kept, as the posts stand in their own pages. */
@Composable
internal fun ShelfScreen(src: String, saved: Boolean) {
    LaunchedEffect(Unit) { Shelf.ready() }
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(saved) }
    var net by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(src) }
    var menu by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf<Pair<String, List<Shelf.Item>>?>(null) }
    val items = Shelf.items.filter { if (tab) it.saved else it.down }
    val nets = items.map { it.take.src }.distinct()
    val here = items.filter { net.isEmpty() || it.take.src == net }
    // what was seen before this visit is away; what is seen now stays until it ends
    val now = remember { HashSet<String>() }
    val list = if (tab || !Shelf.hideSeen) here else here.filter { !it.seen || it.link in now }
    val state = rememberLazyListState()
    LaunchedEffect(state, tab) { if (!tab) snapshotFlow { state.layoutInfo.let { i -> i.visibleItemsInfo.filter { it.offset < i.viewportEndOffset - 200 }.mapNotNull { it.key as? String } } }.collect { l -> now.addAll(l.filter { k -> Shelf.has(k) }); Shelf.see(l) } }
    DisposableEffect(Unit) { onDispose { if (Shelf.dropSeen && Nav.stack.none { it is Screen.Shelf }) Shelf.clear(Shelf.items.filter { it.down && it.link in now }) } }
    ask?.let { (t, l) -> DeleteAsk(t, { ask = null }) { ask = null; if (tab) l.forEach { Shelf.unsave(it.link) } else Shelf.clear(l) } }
    val blur = remember { Engine.appContext().getSharedPreferences("booper", 0).getBoolean("feedBlur", true) }; val clear = remember { mutableStateListOf<String>() }
    Amoled { Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
            Column(Modifier.weight(1f)) { Text(L(if (tab) "Bookmarks" else "Downloads"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text("${here.size} · " + bytes(here.sumOf { it.size }), color = Dim, fontSize = 12.5.sp) }
            Box { IconButton({ menu = true }) { Icon(Icons.Outlined.DeleteSweep, L("Delete"), tint = Color.White) }
                DropdownMenu(menu, { menu = false }, containerColor = Color.Black, border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF333333))) {
                    if (!tab) here.filter { it.seen }.let { l -> DropdownMenuItem({ Text(L("Delete the seen ones") + " (${l.size})") }, { menu = false; if (l.isNotEmpty()) ask = L("Delete the seen ones") + " (${l.size})" to l }, leadingIcon = { Icon(Icons.Outlined.Visibility, null, Modifier.size(21.dp)) }) }
                    DropdownMenuItem({ Text(L("Delete all of them") + " (${here.size})", color = Color(0xFFFF453A)) }, { menu = false; if (here.isNotEmpty()) ask = L("Delete all of them") + " (${here.size})" to here }, leadingIcon = { Icon(Icons.Outlined.Delete, null, Modifier.size(21.dp), tint = Color(0xFFFF453A)) })
                } }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LowChip(tab, { tab = true }) { Text(L("Bookmarks"), color = Color.White, fontSize = 13.sp) }; LowChip(!tab, { tab = false }) { Text(L("Downloads"), color = Color.White, fontSize = 13.sp) }
            if (nets.size > 1 || net.isNotEmpty() && nets.any { it != net }) { LowChip(net.isEmpty(), { net = "" }, Color(0xFF161616)) { Text(L("All"), color = Color.White, fontSize = 13.sp) }
                nets.forEach { k -> LowChip(net == k, { net = k }, Color(0xFF161616)) { Text(when (k) { "rd" -> "Reddit"; "lm" -> "Lemmy"; else -> postNets.firstOrNull { it.first == k }?.second ?: k }, color = Color.White, fontSize = 13.sp) } } }
            if (!tab) LowChip(!Shelf.hideSeen, { Shelf.hideSeen = !Shelf.hideSeen }, Color(0xFF161616)) { Text(L("Seen ones too"), color = Color.White, fontSize = 13.sp) }
        }
        if (list.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { Text(if (here.isEmpty()) L("Nothing here yet") else L("You have seen all of them"), color = Dim) }
        else LazyColumn(Modifier.weight(1f).fillMaxWidth(), state, contentPadding = PaddingValues(bottom = 60.dp)) { items(list, key = { it.link }) { i -> Column {
            val f = i.take.feed; val p = i.take.post
            // read again once its files have come
            if (f != null) { val s = remember(i.link, i.size) { Shelf.shown(f) }
                PostCard(s, blur && f.nsfw && i.link !in clear, { clear += i.link }, {}) { url -> val l = s.media.map { GalleryItem(it.url, it.video, link = f.link) }; Nav.push(Screen.Gallery(l, l.indexOfFirst { it.src == url }.coerceAtLeast(0))) } }
            else if (p != null) { val s = remember(i.link, i.size) { Shelf.shown(p) }; if (p.src == "wk") WikiCard(s) else PostView(s) }
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (i.whole) Icons.Outlined.DownloadDone else Icons.Outlined.Downloading, null, Modifier.size(15.dp), tint = Dim)
                Text(" " + (if (i.size > 0) bytes(i.size) else "…") + if (i.whole) "" else " · " + L("not complete"), Modifier.weight(1f), color = Dim, fontSize = 12.5.sp)
                IconButton({ if (tab) Shelf.unsave(i.link) else Shelf.clear(listOf(i)) }, Modifier.size(38.dp)) { Icon(Icons.Outlined.Delete, L("Delete"), Modifier.size(18.dp), tint = Dim) }
            }
        } } }
    } }
}
