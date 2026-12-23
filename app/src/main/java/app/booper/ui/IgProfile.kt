package app.booper.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The Instagram account used for looking people up. */
internal fun igAcc(): String? = socialAcc(Network.INSTAGRAM)?.id

internal fun shortNumber(n: Long): String = when {
    n >= 1_000_000 -> String.format(java.util.Locale.getDefault(), "%.1f M", n / 1e6)
    n >= 10_000 -> String.format(java.util.Locale.getDefault(), "%.1f K", n / 1e3)
    else -> n.toString()
}

internal class IgPerson(o: JSONObject) {
    val id: String = o.optString("id"); val user: String = o.optString("user"); val name: String = o.optString("name"); val pic: String = o.optString("pic")
    val private = o.optBoolean("private"); val verified = o.optBoolean("verified")
    val following = o.optBoolean("following"); val requested = o.optBoolean("requested"); val followsMe = o.optBoolean("followsMe")
    val bio: String = o.optString("bio"); val link: String = o.optString("link")
    val posts = o.optLong("posts"); val followers = o.optLong("followers"); val follows = o.optLong("follows")
    /** How the user and this person are connected, in words. */
    fun relation() = listOfNotNull(
        when { following -> L("You follow"); requested -> L("Follow request sent"); else -> L("You don't follow") },
        if (followsMe) L("Follows you") else null).joinToString(" \u00b7 ")
}

internal fun igFeedPost(p: JSONObject): FeedPost {
    val m = p.optJSONArray("media") ?: JSONArray()
    if (p.optBoolean("liked")) igLiked[p.optString("id")] = true
    return FeedPost(p.optString("id"), p.optString("user"), p.optString("pic"), p.optString("caption"), p.optLong("likes"), p.optLong("ts"),
        (0 until m.length()).map { FeedMedia(m.getJSONObject(it).optString("url"), m.getJSONObject(it).optString("type") == "video") }, link = p.optString("link"), suggested = p.optBoolean("suggested"))
}

/** What a profile page has loaded; kept for a few people, so coming back from a picture does not load it again. */
private class ProfilePage {
    var person by mutableStateOf<IgPerson?>(null)
    var story by mutableStateOf<StoryGroup?>(null)
    val posts = mutableStateListOf<FeedPost>()
    var next = ""
    var more by mutableStateOf(true)
    var err by mutableStateOf("")
    val at = System.currentTimeMillis()
    val grid = LazyGridState()
}
private val pages = object : LinkedHashMap<String, ProfilePage>(8, 0.75f, true) {
    override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ProfilePage>?) = size > 6
}

/** An Instagram account inside Booper: who it is, whether you follow it, its stories and posts. Looking leaves no trace. */
@Composable
fun IgProfileScreen(accId: String, user: String) {
    val page = remember(accId, user) {
        val k = "$accId|$user"
        pages[k]?.takeIf { it.err.isBlank() && System.currentTimeMillis() - it.at < 10 * 60_000L } ?: ProfilePage().also { pages[k] = it }
    }
    var showStory by remember { mutableStateOf(false) }
    val closed = page.person?.let { it.private && !it.following && it.user != Store.account(accId)?.name } == true
    LaunchedEffect(page) {
        if (page.person == null) withContext(Dispatchers.IO) { runCatching {
            val o = JSONObject(Native.igProfile(accId, user))
            IgPerson(o.getJSONObject("person")) to o.optJSONObject("story")?.let { igStoryGroup(accId, it) }
        } }.onSuccess { (p, st) -> page.person = p; page.story = st }.onFailure { page.err = it.message ?: "Instagram" }
        val p = page.person ?: return@LaunchedEffect
        // the first page at once, the following ones when the end comes near
        snapshotFlow { ((page.grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= page.grid.layoutInfo.totalItemsCount - 9) to page.posts.size }.collect { (near, _) ->
            if (!near || !page.more) return@collect
            withContext(Dispatchers.IO) { runCatching { JSONObject(Native.igUserPosts(accId, p.id, page.next)) } }.onSuccess { o ->
                val a = o.optJSONArray("posts") ?: JSONArray()
                val l = (0 until a.length()).map { igFeedPost(a.getJSONObject(it)) }.filter { n -> page.posts.none { it.id == n.id } }
                page.next = o.optString("next"); page.more = page.next.isNotBlank() && l.isNotEmpty()
                page.posts.addAll(l)
            }.onFailure { page.more = false; if (!p.private || p.following) page.err = it.message ?: "Instagram" }
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            Text(user, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (page.person?.verified == true) Icon(Icons.Outlined.Verified, null, Modifier.padding(start = 6.dp).size(18.dp))
        }
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), state = page.grid, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    val p = page.person
                    if (p != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.clip(CircleShape).clickable { if (page.story != null) showStory = true else if (p.pic.isNotBlank()) Nav.push(Screen.MediaView(p.pic)) }) {
                                if (page.story != null) StoryRing(p.user, 88, p.pic, close = page.story?.close == true)
                                else AsyncImage(p.pic, null, Modifier.size(88.dp).clip(CircleShape).background(Color.Black), contentScale = ContentScale.Crop)
                            }
                            listOf(p.posts to L("posts"), p.followers to L("followers"), p.follows to L("following")).forEach { (n, t) ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(shortNumber(n), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                    Text(t, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (p.name.isNotBlank()) Text(p.name, Modifier.padding(top = 10.dp), fontWeight = FontWeight.SemiBold)
                        if (p.bio.isNotBlank()) Text(p.bio, fontSize = 14.sp)
                        if (p.link.isNotBlank()) Text(linkified(p.link), fontSize = 14.sp)
                        Text(p.relation(), Modifier.padding(top = 10.dp).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).padding(horizontal = 14.dp, vertical = 6.dp), fontSize = 13.sp)
                    } else if (page.err.isBlank()) Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    if (page.err.isNotBlank()) Text(page.err, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error)
                    if (closed && page.posts.isEmpty()) Row(Modifier.fillMaxWidth().padding(vertical = 30.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(20.dp)); Text(L("This account is private"), Modifier.padding(start = 8.dp))
                    }
                }
            }
            items(page.posts.size, key = { page.posts[it].id }) { i ->
                val post = page.posts[i]
                Box(Modifier.aspectRatio(0.8f).background(Color.Black).clickable { Nav.push(Screen.IgPost(accId, post.id)) }) {
                    AsyncImage(post.media.first().url.substringBefore("#v="), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    val mark = if (post.media.size > 1) Icons.Outlined.PhotoLibrary else if (post.media.first().video) Icons.Outlined.PlayArrow else null
                    if (mark != null) Icon(mark, null, Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp), tint = Color.White)
                }
            }
        }
    }
    val st = page.story
    if (showStory && st != null) StoryViewer(listOf(st), 0) { showStory = false }
}

/** One Instagram post on a page of its own: from a profile, or one shared into a story. */
@Composable
fun IgPostScreen(accId: String, id: String) {
    var post by remember(id) { mutableStateOf(pages.values.firstNotNullOfOrNull { p -> p.posts.firstOrNull { it.id == id } } ?: igOpened?.takeIf { it.first == id }?.second) }
    var err by remember(id) { mutableStateOf("") }
    LaunchedEffect(id) {
        if (post == null) withContext(Dispatchers.IO) { runCatching { igFeedPost(JSONObject(Native.igMedia(accId, id)).getJSONObject("post")).also { check(it.media.isNotEmpty()) { L("This post is not available") } } } }
            .onSuccess { igOpened = id to it; post = it }.onFailure { err = it.message ?: "Instagram" }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            Text(L("Post"), fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            val p = post
            if (p != null) PostCard(p, false, {}, {}, whole = true) { url ->
                val all = p.media.map { GalleryItem(it.url, it.video, link = p.link) }
                Nav.push(Screen.Gallery(all, all.indexOfFirst { it.src == url }.coerceAtLeast(0)))
            } else if (err.isNotBlank()) Text(err, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error)
            else Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
}
/** The last post opened on its own, for coming back from its pictures. */
private var igOpened: Pair<String, FeedPost>? = null

/** Live results under the search field of the Social tab. */
@Composable
internal fun SearchResults(q: String, ig: String?, reddit: Boolean, lemmy: Boolean, mod: Modifier, open: (String) -> Unit) {
    var people by remember { mutableStateOf(listOf<IgPerson>()) }
    var subs by remember { mutableStateOf(listOf<RedditHit>()) }
    var users by remember { mutableStateOf(listOf<RedditHit>()) }
    var busy by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf("") }
    LaunchedEffect(q, ig, reddit, lemmy) {
        busy = true; err = ""
        if (ig == null) people = emptyList()
        if (!reddit || lemmy) { subs = emptyList(); users = emptyList() }
        delay(450) // wait until the typing stops
        val errs = ArrayList<String>()
        if (ig != null) withContext(Dispatchers.IO) { runCatching { JSONArray(Native.igSearch(ig, q.removePrefix("@"))).let { a -> (0 until a.length()).map { IgPerson(a.getJSONObject(it)) } } } }
            .onSuccess { people = it }.onFailure { errs += it.message ?: "Instagram" }
        if (reddit) {
            runCatching { redditFind(q, false) }.onSuccess { subs = it }.onFailure { errs += it.message ?: "Reddit" }
            runCatching { redditFind(q, true) }.onSuccess { users = it }
        }
        if (lemmy) {
            // Reddit's hits and Lemmy's take turns
            runCatching { Lemmy.find(q, false) }.onSuccess { l -> val a = subs; subs = (0 until maxOf(a.size, l.size)).flatMap { listOfNotNull(a.getOrNull(it), l.getOrNull(it)) } }.onFailure { errs += it.message ?: "Lemmy" }
            runCatching { Lemmy.find(q, true) }.onSuccess { users = users + it }
        }
        kotlinx.coroutines.yield()
        err = errs.joinToString("\n"); busy = false
    }
    LazyColumn(mod.fillMaxWidth()) {
        if (reddit || lemmy) item {
            Row(Modifier.fillMaxWidth().clickable { open(q) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, null, Modifier.size(24.dp)); Text(L("Search posts") + ": " + q, Modifier.padding(start = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (err.isNotBlank()) item { Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
        if (people.isNotEmpty() && reddit) item { Header("Instagram") }
        items(people.size) { i ->
            val p = people[i]
            HitRow(p.pic, p.user, listOf(p.name, p.relation()).filter { it.isNotBlank() }.joinToString(" \u00b7 "), if (p.verified) Icons.Outlined.Verified else if (p.private) Icons.Outlined.Lock else null) { Nav.push(Screen.IgProfile(ig ?: return@HitRow, p.user)) }
        }
        if (subs.isNotEmpty()) item { Header(L("Subreddits")) }
        items(subs.size) { i -> val h = subs[i]; Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { HitRow(h.icon, h.name, listOfNotNull(h.about, if (h.nsfw) "NSFW" else null).joinToString(" \u00b7 "), null) { open(h.name) } }; JoinButton(h.name, h.joined) } }
        if (users.isNotEmpty()) item { Header(if (lemmy) L("People") else L("People on Reddit")) }
        items(users.size) { i -> val h = users[i]; HitRow(h.icon, h.name, if (h.nsfw) "NSFW" else "", null) { open(h.name) } }
        if (busy) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp) } }
        else if (err.isBlank() && people.isEmpty() && subs.isEmpty() && users.isEmpty()) item { Text(L("No results"), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun HitRow(pic: String, title: String, sub: String, mark: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
            Text(title.substringAfter('/').take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
            if (pic.isNotBlank()) AsyncImage(pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (mark != null) Icon(mark, null, Modifier.padding(start = 5.dp).size(15.dp))
            }
            if (sub.isNotBlank()) Text(sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
