package app.booper.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Verified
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
    /** Was followed when it was loaded: lists are ordered by it, so nobody jumps away when the button is used. */
    val first = o.optBoolean("following")
    val id: String = o.optString("id"); val user: String = o.optString("user"); val name: String = o.optString("name"); val pic: String = o.optString("pic")
    val private = o.optBoolean("private"); val verified = o.optBoolean("verified")
    var following by mutableStateOf(o.optBoolean("following")); var requested by mutableStateOf(o.optBoolean("requested")); val followsMe = o.optBoolean("followsMe")
    var close by mutableStateOf(o.optBoolean("close"))
    /** Blocked by the user; their stories are hidden from this person. */
    var blocked by mutableStateOf(o.optBoolean("blocked")); var hidden by mutableStateOf(o.optBoolean("hidden"))
    val bio: String = o.optString("bio"); val link: String = o.optString("link")
    /** Every link with its title; the title may be empty. */
    val links: List<Pair<String, String>> = o.optJSONArray("links")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).let { l -> l.optString("url") to l.optString("title") } } } ?: listOf(link to "").filter { link.isNotBlank() }
    val posts = o.optLong("posts"); val followers = o.optLong("followers"); val follows = o.optLong("follows")
    /** Those I follow who follow this account too: a few names with their pictures, and how many they are in all. */
    val known: List<Pair<String, String>> = o.optJSONArray("known")?.let { a -> val pics = o.optJSONArray("knownPics"); (0 until a.length()).map { a.getString(it) to pics?.optString(it).orEmpty() } }.orEmpty()
    private val knownN = o.optLong("knownN"); private val knownText: String = o.optString("knownText")
    fun knownLine(): String {
        if (known.isEmpty()) return knownText
        val names = known.take(2).map { it.first }; val rest = knownN - names.size
        return L("Followed by") + " " + if (rest > 0) names.joinToString(", ") + " " + L("and %s more").format(shortNumber(rest)) else names.joinToString(", ")
    }
    /** How the user and this person are connected, in words. */
    fun relation() = listOfNotNull(
        when { following -> L("You follow"); requested -> L("Follow request sent"); else -> L("You don't follow") },
        if (followsMe) L("Follows you") else null).joinToString(" \u00b7 ")
}

internal fun igFeedPost(p: JSONObject): FeedPost {
    val m = p.optJSONArray("media") ?: JSONArray()
    if (p.optBoolean("liked")) igLiked[p.optString("id")] = true
    if (p.optBoolean("quiet")) igQuiet[p.optString("id")] = true
    return FeedPost(p.optString("id"), p.optString("user"), p.optString("pic"), p.optString("caption"), p.optLong("likes"), p.optLong("ts"),
        (0 until m.length()).map { FeedMedia(m.getJSONObject(it).optString("url"), m.getJSONObject(it).optString("type") == "video") }, link = p.optString("link"), suggested = p.optBoolean("suggested"))
}

/** What a profile page has loaded; kept for a few people, so coming back from a picture does not load it again. */
private class ProfilePage {
    var person by mutableStateOf<IgPerson?>(null)
    var story by mutableStateOf<StoryGroup?>(null)
    val posts = mutableStateListOf<FeedPost>()
    /** Kept stories: id, title, cover. */
    var kept by mutableStateOf(listOf<Triple<String, String, String>>())
    var next = ""
    var more by mutableStateOf(true)
    var err by mutableStateOf("")
    val at = System.currentTimeMillis()
    val grid = LazyGridState()
    /** Not a person's posts but those of Explore. */
    var explore = false
}
private suspend fun ProfilePage.loadKept(accId: String) {
    val p = person ?: return
    withContext(Dispatchers.IO) { runCatching {
        val a = JSONArray(Native.igHighlights(accId, p.id))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Triple(o.optString("id"), o.optString("title"), o.optString("pic")) } }
    } }.onSuccess { kept = it }
}
/** The next posts of this profile. */
private suspend fun ProfilePage.older(accId: String) {
    val p = person ?: if (explore) null else return
    withContext(Dispatchers.IO) { runCatching { JSONObject(if (p == null) Native.igExplore(accId, next) else Native.igUserPosts(accId, p.id, next)) } }.onSuccess { o ->
        val a = o.optJSONArray("posts") ?: JSONArray()
        val l = (0 until a.length()).map { igFeedPost(a.getJSONObject(it)) }.filter { n -> posts.none { it.id == n.id } }
        next = o.optString("next"); more = next.isNotBlank() && l.isNotEmpty()
        posts.addAll(l)
    }.onFailure { more = false; if (p == null || !p.private || p.following) err = it.message ?: "Instagram" }
}
private val pages = object : LinkedHashMap<String, ProfilePage>(8, 0.75f, true) {
    override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ProfilePage>?) = size > 6
}

/** Explore is open in place of the posts of those you follow. */
internal var igExploring by mutableStateOf(false)
/** What Explore showed last, by account. */
private val finds = androidx.compose.runtime.mutableStateMapOf<String, ProfilePage>()

/** Posts Instagram thinks you may like, as a grid; a tap opens the post with the others below it. */
@Composable
internal fun IgExplorePane(accId: String, mod: Modifier) {
    fun new() = ProfilePage().also { it.explore = true; finds[accId] = it }
    val page = finds[accId]?.takeIf { it.err.isBlank() && System.currentTimeMillis() - it.at < 30 * 60_000L } ?: remember(accId) { new() }
    LaunchedEffect(page) {
        snapshotFlow { ((page.grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= page.grid.layoutInfo.totalItemsCount - 9) to page.posts.size }.collect { (near, _) -> if (near && page.more) page.older(accId) }
    }
    Column(mod.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(L("Explore"), Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            IconButton({ new() }) { Icon(Icons.Outlined.Refresh, L("Refresh")) }
        }
        if (page.err.isNotBlank()) Text(page.err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        else if (page.posts.isEmpty()) { if (page.more) Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { WaitRing() } else Text(L("Nothing here"), Modifier.padding(16.dp)) }
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), state = page.grid, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(page.posts.size, key = { page.posts[it].id }) { i -> Tile(accId, page.posts[i]) }
        }
    }
}

/** One post in a grid. */
@Composable
private fun Tile(accId: String, post: FeedPost) = Box(Modifier.aspectRatio(0.8f).background(Color.Black).clickable { Nav.push(Screen.IgPost(accId, post.id)) }) {
    AsyncImage(post.media.first().url.substringBefore("#v="), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    val mark = if (post.media.size > 1) Icons.Outlined.PhotoLibrary else if (post.media.first().video) Icons.Outlined.PlayArrow else null
    if (mark != null) Icon(mark, null, Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp), tint = Color.White)
}

/** What can be done about somebody: close friends, hiding the own stories from them, blocking. */
@Composable
private fun IgPersonMenu(accId: String, p: IgPerson, close: () -> Unit, changed: () -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var sure by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }
    fun tell(t: String?) = Toast.makeText(app.booper.engine.Engine.appContext(), L(t ?: "Did not work"), Toast.LENGTH_LONG).show()
    fun go(ok: String, done: () -> Unit, f: () -> Unit) { if (busy) return; busy = true; scope.launch { withContext(Dispatchers.IO) { runCatching(f) }.onSuccess { done(); tell(ok); close() }.onFailure { tell(it.message) }; busy = false } }
    PersonSheet(p.user, p.pic, close) {
        if (!p.blocked) {
            SheetRow(Icons.Outlined.Group, L(if (p.close) "Remove from close friends" else "Add to close friends")) { val on = !p.close; go(if (on) "Added to close friends" else "Removed from close friends", { p.close = on }) { Native.igCloseSet(accId, p.id, on) } }
            SheetRow(if (p.hidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, L(if (p.hidden) "Show my stories to them again" else "Hide my stories from them")) { val on = !p.hidden; go(if (on) "They no longer see your stories" else "They see your stories again", { p.hidden = on }) { Native.igHideStory(accId, p.id, on) } }
        }
        SheetRow(Icons.Outlined.Block, L(if (p.blocked) "Unblock" else "Block")) { if (p.blocked) go("Unblocked", { p.blocked = false; changed() }) { Native.igBlock(accId, p.id, false) } else sure = true }
    }
    if (sure) androidx.compose.material3.AlertDialog({ sure = false }, containerColor = Color.Black, title = { Text(L("Block %s?").format(p.user)) },
        text = { Text(L("They can no longer find your profile, posts and stories, and you stop following each other. They are not told.")) },
        confirmButton = { androidx.compose.material3.TextButton({ sure = false; go("Blocked", { p.blocked = true; changed() }) { Native.igBlock(accId, p.id, true) } }) { Text(L("Block"), color = Color(0xFFFF453A)) } },
        dismissButton = { androidx.compose.material3.TextButton({ sure = false }) { Text(L("Cancel")) } })
}

/** A deleted post leaves the opened profiles, and the page that shows only it closes. */
internal fun igForget(id: String) {
    val listed = (pages.values + finds.values).any { v -> v.posts.any { it.id == id } }
    (pages.values + finds.values).forEach { v -> v.posts.removeAll { it.id == id } }
    if (igOpened?.first == id) igOpened = null
    if (!listed && Nav.top is Screen.IgPost) Nav.pop()
}

/** An Instagram account inside Booper: who it is, whether you follow it, its stories and posts. Looking leaves no trace. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun IgProfileScreen(accId: String, user: String) {
    val page = remember(accId, user) {
        val k = "$accId|$user"
        pages[k]?.takeIf { it.err.isBlank() && System.currentTimeMillis() - it.at < 10 * 60_000L } ?: ProfilePage().also { pages[k] = it }
    }
    var showStory by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf<StoryGroup?>(null) }
    var follows by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    var mine by remember { mutableStateOf(false) }
    // whether this is the own page is known: until then it offers nothing to follow
    var known by remember { mutableStateOf(false) }
    var making by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var held by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    LaunchedEffect(accId, user) { mine = withContext(Dispatchers.IO) { runCatching { JSONObject(Native.igMe(accId)).also { ownCache.value += accId to (it.optString("user") to it.optString("pic")) }.optString("user") == user }.getOrDefault(false) }; known = true }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val closed = page.person?.let { it.private && !it.following && it.user != Store.account(accId)?.name } == true
    LaunchedEffect(page, reload) {
        if (page.person == null || reload > 0) withContext(Dispatchers.IO) { runCatching {
            val o = JSONObject(Native.igProfile(accId, user))
            IgPerson(o.getJSONObject("person")) to o.optJSONObject("story")?.let { igStoryGroup(accId, it) }
        } }.onSuccess { (p, st) -> page.person = igStands(accId, p); page.story = st }.onFailure { page.err = it.message ?: "Instagram" }
        val p = page.person ?: return@LaunchedEffect
        if (page.kept.isEmpty()) launch { page.loadKept(accId) }
        // the first page at once, the following ones when the end comes near
        snapshotFlow { ((page.grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= page.grid.layoutInfo.totalItemsCount - 9) to page.posts.size }.collect { (near, _) ->
            if (!near || !page.more) return@collect
            page.older(accId)
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            Text(user, Modifier.weight(1f, false), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (page.person?.verified == true) Icon(Icons.Outlined.Verified, null, Modifier.padding(start = 6.dp).size(18.dp))
            page.person?.takeIf { known && !mine }?.let { p ->
                var more by remember { mutableStateOf(false) }
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                IconButton({ more = true }) { Icon(Icons.Outlined.MoreVert, L("More")) }
                if (more) IgPersonMenu(accId, p, { more = false }) { reload++ }
            }
        }
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), state = page.grid, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    val p = page.person
                    if (p != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            var big by remember { mutableStateOf(false) }
                            if (big) PictureFly(p.user, p.pic, null, { null }, null) { big = false }
                            Box(Modifier.clip(CircleShape).combinedClickable(onLongClick = { if (p.pic.isNotBlank()) big = true }) { if (page.story != null) showStory = true else if (p.pic.isNotBlank()) Nav.push(Screen.MediaView(p.pic)) }) {
                                if (page.story != null) StoryRing(p.user, 88, p.pic, close = page.story?.close == true)
                                else AsyncImage(p.pic, null, Modifier.size(88.dp).clip(CircleShape).background(Color.Black), contentScale = ContentScale.Crop)
                            }
                            listOf(Triple(p.posts, L("posts"), ""), Triple(p.followers, L("followers"), "followers"), Triple(p.follows, L("following"), "following")).forEach { (n, t, kind) ->
                                // a private account that is not followed keeps its lists to itself
                                Column(Modifier.weight(1f).clickable(enabled = kind.isNotEmpty() && !closed) { follows = kind }, horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(shortNumber(n), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                    Text(t, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!mine && p.followsMe) Text(L("Follows you"), Modifier.padding(start = 8.dp).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).padding(horizontal = 8.dp, vertical = 1.dp), fontSize = 11.sp, maxLines = 1)
                        }
                        if (p.bio.isNotBlank()) Text(p.bio, fontSize = 14.sp)
                        p.links.forEach { (url, title) -> if (title.isNotBlank()) Text(title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(linkified(url), fontSize = 14.sp) }
                        if (!mine) p.knownLine().let { line -> if (line.isNotBlank()) Row(Modifier.fillMaxWidth().padding(top = 8.dp).clickable(enabled = !closed) { follows = "known" }, verticalAlignment = Alignment.CenterVertically) {
                            p.known.take(3).filter { it.second.isNotBlank() }.let { l ->
                                if (l.isNotEmpty()) Box(Modifier.padding(end = 8.dp).width((24 + 14 * (l.size - 1)).dp)) {
                                    l.forEachIndexed { i, (_, pic) -> AsyncImage(pic, null, Modifier.padding(start = (14 * i).dp).size(24.dp).clip(CircleShape).background(Color.Black).border(1.5.dp, MaterialTheme.colorScheme.background, CircleShape), contentScale = ContentScale.Crop) }
                                }
                            }
                            Text(line, fontSize = 13.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        } }
                        if (!mine && known) { if (p.blocked) Text(L("You blocked this account"), Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) else FollowButton(accId, p) { reload++ } }
                        if (mine) androidx.compose.material3.OutlinedButton({ editing = true }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(L("Edit profile")) }
                    } else if (page.err.isBlank()) Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { WaitRing() }
                    if (page.kept.isNotEmpty() || (mine && p != null)) androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (mine) item {
                            Column(Modifier.width(64.dp).clickable { making = Triple("", "", "") }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(58.dp).clip(CircleShape).border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Add, L("New highlight")) }
                                Text(L("New"), fontSize = 11.sp, maxLines = 1)
                            }
                        }
                        items(page.kept.size) { i ->
                            val (id, title, cover) = page.kept[i]
                            Column(Modifier.width(64.dp).combinedClickable(onLongClick = { if (mine) held = page.kept[i] }) {
                                scope.launch {
                                    withContext(Dispatchers.IO) { runCatching { JSONObject(Native.igHighlight(accId, id)).put("user", user).put("pic", cover) } }
                                        .mapCatching { igStoryGroup(accId, it, id) ?: error(L("Nothing here")) }
                                        .onSuccess { opened = it }.onFailure { Toast.makeText(app.booper.engine.Engine.appContext(), it.message, Toast.LENGTH_SHORT).show() }
                                }
                            }, horizontalAlignment = Alignment.CenterHorizontally) {
                                AsyncImage(cover, null, Modifier.size(58.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape).padding(3.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                                Text(title, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (page.err.isNotBlank()) Text(page.err, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error)
                    if (closed && page.posts.isEmpty()) Row(Modifier.fillMaxWidth().padding(vertical = 30.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(20.dp)); Text(L("This account is private"), Modifier.padding(start = 8.dp))
                    }
                }
            }
            items(page.posts.size, key = { page.posts[it].id }) { i ->
                val post = page.posts[i]
                Tile(accId, post)
            }
        }
    }
    val st = page.story
    if (showStory && st != null) StoryViewer(listOf(st), 0) { showStory = false }
    opened?.let { g -> StoryViewer(listOf(g), 0) { opened = null } }
    val again: () -> Unit = { scope.launch { delay(900); page.loadKept(accId) } }
    making?.let { (id, title, _) -> page.person?.let { me -> HighlightSheet(accId, me.id, id, title, again) { making = null } } ?: run { making = null } }
    held?.let { h -> HighlightMenu(accId, h, { held = null; making = h }, again) { held = null } }
    if (editing) IgEditDialog(accId) { changed, name ->
        editing = false
        // under a new username the page has another address
        if (name.isNotBlank() && name != user) { pages.remove("$accId|$user"); ownCache.value -= accId; Nav.replace(Screen.IgProfile(accId, name)) } else if (changed) reload++
    }
    val who = page.person
    follows?.let { kind -> if (who != null) FollowSheet(accId, who.id, kind) { follows = null } }
}

/** Followers or followed people: those you follow too come first, and there is a search over them. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun FollowSheet(accId: String, userId: String, kind: String, close: () -> Unit) {
    val all = remember(kind) { mutableStateListOf<IgPerson>() }
    var found by remember(kind) { mutableStateOf<List<IgPerson>?>(null) }
    var typed by remember(kind) { mutableStateOf("") }
    var busy by remember(kind) { mutableStateOf(true) }
    var err by remember(kind) { mutableStateOf("") }
    suspend fun ask(max: String, q: String): Pair<List<IgPerson>, String> = withContext(Dispatchers.IO) {
        val o = JSONObject(Native.igFollows(accId, userId, if (kind == "known") "followers" else kind, max, q)); val a = o.optJSONArray("people") ?: JSONArray()
        (0 until a.length()).map { igStands(accId, IgPerson(a.getJSONObject(it))) }.filter { kind != "known" || it.following } to o.optString("next")
    }
    LaunchedEffect(kind) {
        var max = ""
        runCatching {
            // a thousand at most; asking for much more gets an account limited
            for (i in 0 until 10) {
                val (l, next) = ask(max, "")
                all.addAll(l.filter { n -> all.none { it.id == n.id } }); max = next
                if (next.isBlank()) break
                delay(700)
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; err = it.message ?: "Instagram" }
        busy = false
    }
    LaunchedEffect(typed) {
        val q = typed.trim()
        // Instagram has no search over the likes: what is here is looked through
        if (q.isEmpty() || kind == "likers") { found = null; return@LaunchedEffect }
        delay(400)
        runCatching { ask("", q).first }.onSuccess { found = it }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; err = it.message ?: "Instagram" }
    }
    androidx.compose.material3.ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val q = typed.trim()
        // what is already here answers at once, Instagram's own search adds the ones further down
        val shown = (if (q.isEmpty()) all.toList() else (all.filter { it.user.contains(q, true) || it.name.contains(q, true) } + found.orEmpty()).distinctBy { it.id }).sortedByDescending { it.first }
        val me = ownCache.value[accId]?.first
        Column(Modifier.fillMaxWidth().height((androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.8f).dp)) {
            Text(when (kind) { "followers" -> L("Followers"); "known" -> L("Followers in common"); "likers" -> L("Liked by"); else -> L("Following") }, Modifier.padding(horizontal = 16.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            androidx.compose.material3.OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true, shape = CircleShape, placeholder = { Text(L("Search")) }, leadingIcon = { Icon(Icons.Outlined.Search, null) })
            if (err.isNotBlank()) Text(err, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown.size, key = { shown[it].id }) { i ->
                    val p = shown[i]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { HitRow(p.pic, p.user, listOf(p.name, if (p.following) L("You follow") else "").filter { it.isNotBlank() }.joinToString(" \u00b7 "), if (p.verified) Icons.Outlined.Verified else null) { close(); Nav.push(Screen.IgProfile(accId, p.user)) } }
                        if (me != null && p.user != me) FollowButton(accId, p, small = true) {}
                    }
                }
                if (busy) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { WaitRing(Modifier.size(26.dp), strokeWidth = 2.dp) } }
            }
        }
    }
}

/** One Instagram post on a page of its own: from a profile, or one shared into a story. */
@Composable
fun IgPostScreen(accId: String, id: String) {
    var post by remember(id) { mutableStateOf((pages.values + finds.values).firstNotNullOfOrNull { p -> p.posts.firstOrNull { it.id == id } } ?: igOpened?.takeIf { it.first == id }?.second) }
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
        val from = remember(id) { pages.entries.firstOrNull { (k, v) -> k.startsWith("$accId|") && v.posts.any { it.id == id } }?.value ?: finds[accId]?.takeIf { f -> f.posts.any { it.id == id } } }
        val open: (FeedPost, String) -> Unit = { p, url ->
            val all = p.media.map { GalleryItem(it.url, it.video, link = p.link) }
            Nav.push(Screen.Gallery(all, all.indexOfFirst { it.src == url }.coerceAtLeast(0)))
        }
        if (from != null) {
            val list = androidx.compose.foundation.lazy.rememberLazyListState(from.posts.indexOfFirst { it.id == id }.coerceAtLeast(0))
            LaunchedEffect(from) {
                snapshotFlow { ((list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - 4) to from.posts.size }.collect { (near, _) -> if (near && from.more) from.older(accId) }
            }
            LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), state = list) {
                items(from.posts.size, key = { from.posts[it].id }) { i -> val p = from.posts[i]; PostCard(p, false, {}, {}, whole = false) { url -> open(p, url) } }
            }
        } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            val p = post
            if (p != null) PostCard(p, false, {}, {}, whole = true) { url -> open(p, url) }
            else if (err.isNotBlank()) Text(err, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error)
            else Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { WaitRing() }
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
        if (ig != null) withContext(Dispatchers.IO) { runCatching { JSONArray(Native.igSearch(ig, q.removePrefix("@"))).let { a -> (0 until a.length()).map { igStands(ig, IgPerson(a.getJSONObject(it))) } } } }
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { HitRow(p.pic, p.user, listOf(p.name, p.relation()).filter { it.isNotBlank() }.joinToString(" \u00b7 "), if (p.verified) Icons.Outlined.Verified else if (p.private) Icons.Outlined.Lock else null) { Nav.push(Screen.IgProfile(ig ?: return@HitRow, p.user)) } }
                if (ig != null && p.user != ownCache.value[ig]?.first) FollowButton(ig, p, small = true) {}
            }
        }
        if (subs.isNotEmpty()) item { Header(L("Subreddits")) }
        items(subs.size) { i -> val h = subs[i]; Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { HitRow(h.icon, Lemmy.shownName(h.name), listOfNotNull(h.about, h.name.substringAfter('@', "").takeIf { it.isNotEmpty() && !Lemmy.servers }, if (h.nsfw) "NSFW" else null).joinToString(" \u00b7 "), null) { open(h.name) } }; JoinButton(h.name, h.joined) } }
        if (users.isNotEmpty()) item { Header(if (lemmy) L("People") else L("People on Reddit")) }
        items(users.size) { i -> val h = users[i]; HitRow(h.icon, Lemmy.shownName(h.name), if (h.nsfw) "NSFW" else "", null) { open(h.name) } }
        if (busy) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { WaitRing(Modifier.size(26.dp), strokeWidth = 2.dp) } }
        else if (err.isBlank() && people.isEmpty() && subs.isEmpty() && users.isEmpty()) item { Text(L("No results"), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
internal fun HitRow(pic: String, title: String, sub: String, mark: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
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
