package app.booper.ui

import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Person
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.outlined.Add
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Download
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.Share
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Message
import app.booper.data.Store
import app.booper.engine.Engine
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.first

/** Chat ids that carry stories/statuses rather than conversations. */
fun isStoryChat(id: String) = id == "status@broadcast" || id.endsWith("@status")

/** One person's stories across networks. */
/** Extra facts about an Instagram story item: its own link and the post shared into it. */
private class StoryExtra(val acc: String, val link: String, val post: String, val media: String, /** The number of an Instant. */ val quick: String = "", /** Polls and questions on it. */ val asks: List<org.json.JSONObject> = emptyList()) { val key get() = media.ifBlank { quick } }
/** How many looked at an own story, as far as it was asked. */
private val storySeers = androidx.compose.runtime.mutableStateMapOf<String, Long>()
/** What was just deleted, by its key or message id: gone from an open viewer and from what is read next. */
private val storyGone = androidx.compose.runtime.mutableStateListOf<String>()
private fun gone(m: Message) = m.id in storyGone || storyExtra[m.id]?.key.orEmpty().let { it.isNotBlank() && it in storyGone }
private val storyExtra = java.util.concurrent.ConcurrentHashMap<String, StoryExtra>()
/** Story items liked, by Instagram's id. */
private val storyLikes = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()

data class StoryGroup(val who: String, val net: String, val items: List<Message>, val pic: String? = null, val close: Boolean = false, val instant: Boolean = false) {
    val network get() = app.booper.data.Network.entries.firstOrNull { it.title == net }
    val last get() = items.maxOf { it.ts }
    val hidden get() = who in hiddenStories()
    /** Everything in it was looked at here; one new item makes it new again. */
    val seen get() = items.all { storySeen(it) }
}

/** Story items that were on the screen, by a name that stays the same: known only on this phone, nobody is told. */
private val seenItems by lazy {
    androidx.compose.runtime.mutableStateMapOf<String, Boolean>().also { map ->
        val sp = seenPrefs(); val old = System.currentTimeMillis() - 3 * 24 * 3600_000L; val e = sp.edit()
        sp.all.forEach { (k, v) -> if ((v as? Long ?: 0L) < old) e.remove(k) else map[k] = true }
        e.apply()
    }
}
private fun seenPrefs() = app.booper.engine.Engine.appContext().getSharedPreferences("booper_stories_seen", 0)
private fun seenKey(m: Message) = storyExtra[m.id]?.let { x -> x.key.ifBlank { m.sender + "_" + m.ts } } ?: m.id
private fun storySeen(m: Message) = seenItems[seenKey(m)] == true
private fun markStory(m: Message) {
    val k = seenKey(m)
    if (seenItems.put(k, true) != true) seenPrefs().edit().putLong(k, System.currentTimeMillis()).apply()
}

private fun storyPrefs() = app.booper.engine.Engine.appContext().getSharedPreferences("booper", 0)
fun hiddenStories(): Set<String> = storyPrefs().getStringSet("hiddenStories", emptySet()) ?: emptySet()
fun toggleHiddenStory(who: String) { val s = hiddenStories(); storyPrefs().edit().putStringSet("hiddenStories", if (who in s) s - who else s + who).apply() }

/** People pinned to the front: their stories and their posts come first. */
private val pinned = mutableStateOf<Set<String>?>(null)
private fun pinnedSet(): Set<String> = pinned.value ?: (storyPrefs().getStringSet("pinnedPeople", emptySet())?.toSet() ?: emptySet())
fun isPinnedPerson(who: String) = who.lowercase() in pinnedSet()
fun togglePinnedPerson(who: String) {
    val s = pinnedSet(); val k = who.lowercase()
    val new = if (k in s) s - k else s + k
    storyPrefs().edit().putStringSet("pinnedPeople", new).apply()
    pinned.value = new
}

/** Instagram story tray, fetched without sending "seen". */
fun igStoryGroups(): List<StoryGroup> = Store.accounts.value.filter { it.enabled && it.network == app.booper.data.Network.INSTAGRAM }.flatMap { a ->
    runCatching {
        val arr = org.json.JSONArray(app.booper.engine.Native.igStories(a.id))
        (0 until arr.length()).mapNotNull { i -> igStoryGroup(a.id, arr.getJSONObject(i)) }
    }.getOrDefault(emptyList())
}

/** The running stories of one Instagram account, null when all of them ran out. */
fun igStoryGroup(accId: String, o: org.json.JSONObject, kept: String = ""): StoryGroup? {
            val its = o.getJSONArray("items"); val who = o.optString("user")
            // Instagram also hands out stories that already ran out: only the last 24 hours are shown
            val live = (0 until its.length()).filter { its.getJSONObject(it).optLong("ts").let { t -> kept.isNotEmpty() || t == 0L || t > System.currentTimeMillis() - 24 * 3600_000L } }
            if (live.isEmpty()) return null
            return StoryGroup(who, "Instagram", live.map { k ->
                val it = its.getJSONObject(k); val ts = it.optLong("ts")
                val mid = "ig_${who}_${kept}_$k"
                val pk = it.optString("id")
                storyExtra[mid] = StoryExtra(accId, if (pk.isBlank()) "" else "https://www.instagram.com/stories/$who/$pk/", it.optString("post"), it.optString("media"), asks = it.optJSONArray("asks")?.let { a -> (0 until a.length()).map(a::getJSONObject) }.orEmpty())
                it.optString("media").let { m -> if (m.isNotBlank() && it.optBoolean("liked") && m !in storyLikes) storyLikes[m] = true }
                Message(mid, false, "", java.text.SimpleDateFormat(if (kept.isEmpty()) "HH:mm" else "d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(ts)), who,
                    media = listOf(app.booper.data.Media(it.optString("type"), it.optString("url"))), ts = ts)
            }, o.optString("pic").ifBlank { null }, o.optBoolean("close"))
}

fun storyGroups(): List<StoryGroup> {
    val out = mutableListOf<StoryGroup>()
    Store.chats.value.values.flatten().filter { isStoryChat(it.id) }.forEach { c ->
        val net = Store.account(c.accountId)?.network?.title ?: ""
        Store.messages.value[c.key].orEmpty().filter { it.ts > System.currentTimeMillis() - 24 * 3600_000L || it.ts == 0L }
            .groupBy { if (it.out) "You" else it.sender.ifBlank { "?" } }
            .forEach { (who, ms) -> out += StoryGroup(who, net, ms.sortedBy { it.ts }) }
    }
    return out.sortedByDescending { it.last }
}

/** New ones first, then the muted people, and what was looked at already behind them. */
fun sortStories(l: List<StoryGroup>) = l.sortedWith(compareBy<StoryGroup> { it.seen }.thenBy { it.hidden }.thenByDescending { isPinnedPerson(it.who) }.thenByDescending { it.last })

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun StoriesScreen() {
    val msgs by Store.messages.collectAsState()
    var ig by remember { mutableStateOf(listOf<StoryGroup>()) }
    var hv by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { ig = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { igStoryGroups() } }
    val tt by TikTokStories.list
    LaunchedEffect(Unit) { TikTokStories.load() }
    val groups = remember(msgs, ig, tt, hv, pinned.value, seenItems.size) { sortStories(storyGroups() + ig + tt) }
    // the list as it was when it was opened: what gets seen moves in the list behind the viewer
    var open by remember { mutableStateOf<Pair<List<StoryGroup>, Int>?>(null) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Stories"), fontSize = 22.sp, modifier = Modifier.padding(start = 8.dp))
        }
        if (groups.isEmpty()) Text(L("No stories in the last 24 hours"), Modifier.fillMaxWidth().padding(40.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            items(groups.size) { i ->
                val g = groups[i]
                Row(Modifier.fillMaxWidth().combinedClickable(onClick = { open = groups to i }, onLongClick = { toggleHiddenStory(g.who); hv++ })
                    .graphicsLayer { alpha = if (g.hidden) 0.4f else 1f }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    var big by remember(g.who) { mutableStateOf(false) }
                    if (big) g.pic?.let { PictureFly(g.who, it, null, { null }, null) { big = false } }
                    Box(Modifier.clip(CircleShape).combinedClickable(onClick = { open = groups to i }, onLongClick = { if (g.pic != null) big = true else { toggleHiddenStory(g.who); hv++ } })) { StoryRing(g.who, 52, g.pic, g.hidden || g.seen, g.network, g.close) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(g.who, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        Text("${g.net} · ${g.items.size} · ${g.items.last().let { if (it.ts > 0) stamp(it.ts) else it.time }}" + if (g.hidden) " · " + L("hidden (long-press to show)") else "", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    open?.let { (l, i) -> StoryViewer(l, i) { open = null } }
}

@Composable
fun StoryRing(name: String, size: Int, pic: String? = null, muted: Boolean = false, net: app.booper.data.Network? = null, close: Boolean = false) {
    val green = Brush.linearGradient(listOf(Color(0xFF25D366), Color(0xFF16A34A)))
    // WhatsApp statuses and Instagram close-friends stories are green; other Instagram stories keep the rainbow ring
    val ring = if (muted) Brush.linearGradient(listOf(Color.Gray, Color.Gray)) else if (close || net == app.booper.data.Network.WHATSAPP) green else Brush.sweepGradient(listOf(Color(0xFFFEDA75), Color(0xFFFA7E1E), Color(0xFFD62976), Color(0xFF962FBF), Color(0xFFFEDA75)))
    Box(Modifier.size(size.dp)) {
        Box(Modifier.fillMaxSize().clip(CircleShape).border(2.dp, ring, CircleShape)
            .padding(4.dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
            Text(name.trimStart('~', '+', ' ').take(1).uppercase().ifBlank { "?" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size / 2.6f).sp)
            if (pic != null) AsyncImage(pic, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        }
        if (net != null) NetBadge(net, Modifier.align(Alignment.BottomEnd).offset(3.dp, 3.dp), (size * 0.27f).dp.coerceAtLeast(14.dp))
    }
}

/** Full-screen story player: tap right/left to move, hold to pause, auto-advance, slide between people. */
@Composable
fun StoryViewer(all: List<StoryGroup>, start: Int, onClose: () -> Unit) {
    val groups = remember(all, storyGone.size) { if (storyGone.isEmpty()) all else all.map { g -> g.copy(items = g.items.filterNot { gone(it) }) } }
    var gi by remember { mutableIntStateOf(start) }
    // what was new when this was opened: a person starts at their first new item, and after the new ones it ends
    val fresh = remember { all.map { x -> x.items.indexOfFirst { !storySeen(it) } } }
    fun first(i: Int) = fresh.getOrElse(i) { 0 }.coerceAtLeast(0).coerceAtMost((groups.getOrNull(i)?.items?.size ?: 1) - 1).coerceAtLeast(0)
    var ii by remember { mutableIntStateOf(first(start)) }
    val g = groups.getOrNull(gi) ?: run { onClose(); return }
    val m = g.items.getOrNull(ii) ?: run { onClose(); return }
    fun next() { if (ii + 1 < g.items.size) ii++ else (gi + 1 until groups.size).firstOrNull { fresh.getOrElse(it) { -1 } >= 0 }?.let { gi = it; ii = first(it) } ?: onClose() }
    // backwards all the way: the person before is met at their last one
    fun prev() { if (ii > 0) ii-- else if (gi > 0) { gi--; ii = groups[gi].items.lastIndex.coerceAtLeast(0) } }
    LaunchedEffect(m.id) { markStory(m) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var held by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val video = remember(gi, ii) { VideoState() }
    val progress = remember(gi, ii) { Animatable(0f) }
    val md = m.media.firstOrNull()
    val isVideo = md != null && (md.type == "video" || "#v=" in md.src)
    val vsrc = md?.src?.let { if (!isVideo) null else if ("#v=" in it) it.substringAfter("#v=") else Engine.mediaFile(it.replace(".thumb.jpg", ".mp4"))?.absolutePath }
    val extra = storyExtra[m.id]
    var typing by remember(gi) { mutableStateOf(false) }
    var reply by remember(gi, ii) { mutableStateOf("") }
    var away by remember(gi, ii) { mutableStateOf(false) }
    var seers by remember(gi, ii) { mutableStateOf(false) }
    // the own story, the own Instant, or the own status on WhatsApp
    val own = if (extra != null) (extra.quick.isNotBlank() || extra.media.isNotBlank()) && ownIg(g.who) == extra.acc else m.out
    // pinched larger it stays so, and waits, until it is tapped
    val zoom = remember(gi, ii) { ZoomState(scope) }
    val large = zoom.zoom > 1.01f
    val paused = held || sharing || typing || away || seers || large
    var clean by remember { mutableStateOf(false) }
    LaunchedEffect(held) { if (held) kotlinx.coroutines.delay(220); clean = held }
    LaunchedEffect(gi, ii, paused) {
        if (paused || vsrc != null) return@LaunchedEffect
        progress.animateTo(1f, tween((6000 * (1f - progress.value)).toInt(), easing = LinearEasing))
        next()
    }
    LaunchedEffect(gi, ii, video.pos) { if (vsrc != null && video.dur > 0) progress.animateTo(video.pos.toFloat() / video.dur, tween(200, easing = LinearEasing)) }
    // the bars are measured here, on the app's own window: inside the dialog they cannot be relied on
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        WholeScreen()
        Box(Modifier.fillMaxSize().background(Color.Black).padding(bars).zoomGestures(zoom, zoom).pointerInput(gi, ii) {
            var downAt = 0L
            detectTapGestures(
                onPress = { downAt = System.currentTimeMillis(); held = true; tryAwaitRelease(); held = false },
                onLongPress = {},
                onTap = { o -> if (zoom.zoom > 1.01f) zoom.flip(o, size.width, size.height) else if (System.currentTimeMillis() - downAt < 300) { if (o.x > size.width / 3) next() else prev() } })
        }) {
            AnimatedContent(Triple(gi, ii, m), Modifier.fillMaxSize().zoomed(zoom), transitionSpec = {
                val forward = targetState.first > initialState.first
                if (targetState.first != initialState.first)
                    (slideInHorizontally(tween(320)) { if (forward) it else -it } + fadeIn()) togetherWith (slideOutHorizontally(tween(320)) { if (forward) -it else it } + fadeOut())
                else fadeIn(tween(220)) togetherWith fadeOut(tween(220))
            }, label = "story") { (tg, ti, item) ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val media = item.media.firstOrNull()
                    val model = media?.let { val u = it.src.substringBefore("#v="); Engine.mediaFile(u) ?: u.takeIf { s -> s.startsWith("http") } }
                    if (model != null) AsyncImage(model, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    val clip = vsrc?.let(::tiktokNo)
                    if (tg == gi && ti == ii && clip != null) TtStory(clip, !paused, video, Modifier.fillMaxSize()) { next() }
                    else if (tg == gi && ti == ii && vsrc != null) VideoPlayer(vsrc, emptyMap(), !paused, 1f, video, Modifier.fillMaxSize(), onEnd = { next() })
                    if (item.text.isNotBlank()) Text(item.text, Modifier.align(if (model != null) Alignment.BottomCenter else Alignment.Center).padding(24.dp).padding(bottom = 80.dp)
                        .clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = if (model != null) 0.55f else 0f)).padding(10.dp),
                        color = Color.White, fontSize = if (model != null) 16.sp else 26.sp, textAlign = TextAlign.Center)
                }
            }
            // holding pauses and clears the screen
            if (!clean && !large) {
                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                    val many = g.items.size > 15
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (if (many) listOf(ii) else g.items.indices.toList()).forEach { k ->
                            Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.3f))) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(if (k < ii) 1f else if (k == ii) progress.value.coerceIn(0f, 1f) else 0f).background(Color.White))
                            }
                        }
                    }
                    fun tm(ms: Int) = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)
                    val told = listOfNotNull(if (many) "${ii + 1}/${g.items.size}" else null, if (vsrc != null && video.dur > 0) tm(video.pos) + " / " + tm(video.dur) else null)
                    if (told.isNotEmpty()) Text(told.joinToString("   "), Modifier.align(Alignment.End).padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 2.dp), color = Color.White, fontSize = 12.sp)
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        // the picture and the name open the person's profile
                        val person = if (extra != null) Modifier.clickable { onClose(); Nav.push(Screen.IgProfile(extra.acc, g.who)) } else Modifier
                        Box(person) { StoryRing(g.who, 34, g.pic, false, g.network, g.close) }; Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f).then(person)) { Text(g.who, color = Color.White, fontWeight = FontWeight.SemiBold); Text(m.time + if (g.instant) " · Instant" else "", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1) }
                        if (extra != null && extra.media.isNotBlank()) {
                            val liked = storyLikes[extra.media] == true
                            IconButton({
                                storyLikes[extra.media] = !liked
                                scope.launch {
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.booper.engine.Native.igStoryLike(extra.acc, extra.media, !liked) } }
                                        .onFailure { storyLikes[extra.media] = liked; Toast.makeText(ctx, it.message, Toast.LENGTH_SHORT).show() }
                                }
                            }) { Icon(if (liked) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, L("Like"), tint = if (liked) Color(0xFFFF3B5C) else Color.White) }
                        }
                        if (vsrc != null) VolumeButton()
                        if (md != null) IconButton({
                            feedScope.launch { Toast.makeText(ctx, if (saveItem(ctx, GalleryItem(md.src, isVideo))) L("Saved to gallery") else L("Could not save"), Toast.LENGTH_SHORT).show() }
                        }) { Icon(Icons.Outlined.Download, L("Save"), tint = Color.White) }
                        if (own) IconButton({ away = true }) { Icon(Icons.Outlined.Delete, L("Delete"), tint = Color.White) }
                        if (md != null) IconButton({ sharing = true }) { Icon(Icons.Outlined.Share, L("Share"), tint = Color.White) }
                        IconButton(onClose) { Icon(Icons.Outlined.Close, null, tint = Color.White) }
                    }
                }
                if (own && extra != null && extra.media.isNotBlank()) Row(Modifier.align(Alignment.BottomCenter).padding(16.dp).clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.6f)).border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                    .clickable { seers = true }.padding(horizontal = 18.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Visibility, null, Modifier.size(20.dp), tint = Color.White)
                    Text(L("Seen by") + (storySeers[extra.media]?.let { " $it" } ?: "…"), Modifier.padding(start = 8.dp), color = Color.White, fontSize = 15.sp)
                }
                if (!own && extra != null && extra.media.isNotBlank()) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    fun answer() {
                        val t = reply.trim(); if (t.isEmpty()) return
                        reply = ""; focus.clearFocus()
                        scope.launch {
                            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.booper.engine.Native.igStoryReply(extra.acc, extra.media, t) } }
                            r.onFailure { reply = t }
                            Toast.makeText(ctx, r.exceptionOrNull()?.message ?: L("Sent"), Toast.LENGTH_SHORT).show()
                        }
                    }
                    androidx.compose.material3.OutlinedTextField(reply, { reply = it }, Modifier.weight(1f).onFocusChanged { typing = it.isFocused }, singleLine = true, shape = RoundedCornerShape(28.dp),
                        placeholder = { Text(L("Send message"), color = Color.White.copy(alpha = 0.7f)) },
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White,
                            focusedBorderColor = Color.White, unfocusedBorderColor = Color.White.copy(alpha = 0.5f), focusedContainerColor = Color.Black.copy(alpha = 0.6f), unfocusedContainerColor = Color.Black.copy(alpha = 0.35f)),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Send),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSend = { answer() }))
                    if (reply.isNotBlank()) IconButton({ answer() }) { Icon(Icons.AutoMirrored.Outlined.Send, L("Send"), tint = Color.White) }
                }
                if (extra != null && extra.post.isNotBlank()) Text(L("View post"), color = Color.Black, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomCenter).imePadding().padding(bottom = 84.dp).clip(RoundedCornerShape(22.dp)).background(Color.White)
                        .clickable { onClose(); Nav.push(Screen.IgPost(extra.acc, extra.post)) }.padding(horizontal = 22.dp, vertical = 11.dp))
            }
        }
        if (seers && extra != null) IgSeenBy(extra.acc, extra.media, extra.asks, { storySeers[extra.media] = it }, { seers = false }) { u -> onClose(); Nav.push(Screen.IgProfile(extra.acc, u)) }
        if (away) DeleteAsk(L("Delete this story?"), { away = false }) {
            away = false
            fun tell(t: String?) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()
            if (extra == null) {
                Store.messages.value.entries.firstOrNull { (k, l) -> isStoryChat(k.substringAfter('|')) && l.any { it.id == m.id } }?.let { app.booper.engine.Native.deleteMsg(it.key, m.id, true); storyGone.add(m.id) }
            } else scope.launch {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching {
                    if (extra.quick.isNotBlank()) app.booper.engine.Native.igInstantDelete(extra.acc, extra.quick) else app.booper.engine.Native.igDelete(extra.acc, extra.media) } }
                    .onSuccess { tell(L("Deleted")); storyGone.add(extra.key) }.onFailure { tell(it.message) }
            }
        }
        if (sharing && md != null) ShareMediaDialog(GalleryItem(md.src, isVideo, link = "")) { sharing = false }
    }
}

/**
 * Lets a dialog's window cover exactly the whole screen, under the status and navigation bar. Without this the content
 * of a full-screen dialog is taller than its window and whatever sits at the bottom is cut off.
 */
@Composable
internal fun WholeScreen() {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        val w = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return@SideEffect
        w.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
        // the content makes room for the keyboard itself: left to choose, the system pushes the whole window up as well
        @Suppress("DEPRECATION") w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (android.os.Build.VERSION.SDK_INT >= 30) w.attributes = w.attributes.apply { fitInsetsTypes = 0; layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        @Suppress("DEPRECATION") run { w.statusBarColor = android.graphics.Color.TRANSPARENT; w.navigationBarColor = android.graphics.Color.TRANSPARENT }
        androidx.core.view.WindowCompat.getInsetsController(w, view).let { it.isAppearanceLightStatusBars = false; it.isAppearanceLightNavigationBars = false }
    }
}

/** Instagram stories fetched last, so the row is there at once when a screen comes back. */
private val igStoryCache = mutableStateOf(listOf<StoryGroup>())

/** One person in the line: what of theirs is new. Stories and Instants stay apart inside. */
private class Circle(val who: String, val story: StoryGroup?, val instant: StoryGroup?, val note: IgNoteRow?) {
    val parts get() = listOfNotNull(story, instant)
    val seen get() = parts.isNotEmpty() && parts.all { it.seen }
    /** Its place in the line: new, only a Note, muted, looked at already. */
    val place get() = if (seen) 3 else if (story?.hidden == true) 2 else if (parts.isEmpty() && !isPinnedPerson(who)) 1 else 0
}

/** The account that goes by this name on Instagram and is signed in here, else null. */
internal fun ownIg(user: String): String? = ownCache.value.entries.firstOrNull { it.value.first.isNotBlank() && it.value.first.equals(user, true) }?.key
internal val ownCache = mutableStateOf(mapOf<String, Pair<String, String>>())
/** The menu of the own circle: account and name, drawn outside the row so a picker coming back finds it. */
private val ownMenu = mutableStateOf<Pair<String, String>?>(null)

/** "Your story": your own picture, which opens your profile and what you can share. */
@Composable
private fun OwnCircle(accId: String, note: IgNoteRow?, writeNote: () -> Unit, top: androidx.compose.ui.unit.Dp) {
    var all by ownCache
    LaunchedEffect(accId) {
        if (accId !in all) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { org.json.JSONObject(app.booper.engine.Native.igMe(accId)).let { it.optString("user") to it.optString("pic") } }.getOrNull()
        }?.let { all = all + (accId to it) }
    }
    val (user, pic) = all[accId] ?: ("" to "")
    Column(Modifier.width(72.dp).clickable { ownMenu.value = accId to user }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.padding(top = top).size(58.dp)) {
                StoryRing(user.ifBlank { "+" }, 58, pic.ifBlank { null }, muted = true)
                Icon(Icons.Outlined.Add, null, Modifier.align(Alignment.BottomEnd).size(18.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White, CircleShape), tint = Color.White)
            }
            if (note != null) NoteBubble(note, Modifier.clickable { writeNote() })
        }
        Text(L("You"), fontSize = 11.sp, maxLines = 1)
    }
}

private val instantCache = mutableStateOf(listOf<StoryGroup>())

/** The Instants of every Instagram account, kept while the app runs; the error of a failed read comes with them. */
@Composable
private fun instants(): Pair<List<StoryGroup>, String> {
    var groups by instantCache
    var err by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            Store.accounts.value.filter { it.enabled && it.network == app.booper.data.Network.INSTAGRAM }.map { a -> runCatching { instantGroups(app.booper.engine.Native.igInstants(a.id), a.id) } }
        }.let { got ->
            err = got.firstNotNullOfOrNull { it.exceptionOrNull()?.message }.orEmpty()
            if (got.any { it.isSuccess }) groups = got.flatMap { it.getOrDefault(emptyList()) }
        }
    }
    return groups to err
}

internal fun instantGroups(json: String, accId: String): List<StoryGroup> {
    val a = org.json.JSONArray(json)
    return (0 until a.length()).map { i ->
        val o = a.getJSONObject(i); val its = o.getJSONArray("items"); val who = o.optString("user")
        StoryGroup(who, "Instagram", (0 until its.length()).map { k ->
            val it = its.getJSONObject(k); val ts = it.optLong("ts")
            val mid = "qs_${who}_${it.optString("id")}_$k"
            storyExtra[mid] = StoryExtra(accId, "", "", "", it.optString("id"))
            Message(mid, false, "", java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ts)), who,
                media = listOf(app.booper.data.Media(it.optString("type"), it.optString("url"))), ts = ts)
        }, o.optString("pic").ifBlank { null }, instant = true)
    }
}

/**
 * The one line above Social: stories, then Instants, a person with both only once. A Note sits on the top edge of its
 * owner's face. Nothing here tells anyone they were looked at.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun StoriesRow(instagram: Boolean = false) {
    val msgs by Store.messages.collectAsState()
    var ig by igStoryCache
    LaunchedEffect(Unit) { val new = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { igStoryGroups() }; if (new.isNotEmpty()) ig = new }
    var hv by remember { mutableIntStateOf(0) }
    val tt by TikTokStories.list
    LaunchedEffect(Unit) { TikTokStories.load() }
    val groups = remember(msgs, ig, tt, hv, pinned.value, seenItems.size) { sortStories(storyGroups() + ig + tt) }
    var open by remember { mutableStateOf<Pair<List<StoryGroup>, Int>?>(null) }
    var menu by remember { mutableStateOf<Circle?>(null) }
    var round by remember { mutableIntStateOf(0) }
    var writing by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf<IgNoteRow?>(null) }
    val accs by Store.accounts.collectAsState()
    val own = accs.firstOrNull { it.enabled && it.network == app.booper.data.Network.INSTAGRAM }?.id
    val (instant, failed) = if (instagram && own != null) instants() else (emptyList<StoryGroup>() to "")
    val (notes, noNotes) = igNotes(if (instagram) own else null, round)
    val told = if (instagram) notes else emptyList()

    val left = instant.associateBy { it.who.lowercase() }.toMutableMap()
    val says = told.filter { !it.mine }.associateBy { it.user.lowercase() }.toMutableMap()
    hiddenStories().forEach { says.remove(it.lowercase()) }
    fun note(g: StoryGroup) = if (g.network == app.booper.data.Network.INSTAGRAM) says.remove(g.who.lowercase()) else null
    val line = (groups.map { g -> Circle(g.who, g, if (g.network == app.booper.data.Network.INSTAGRAM) left.remove(g.who.lowercase()) else null, note(g)) } +
        left.values.toList().map { g -> Circle(g.who, null, g, note(g)) }).let { l ->
        // people who only have a Note come last
        (l + says.values.map { Circle(it.user, null, null, it) }).sortedWith(compareBy<Circle> { it.place }.thenByDescending { isPinnedPerson(it.who) })
    }
    val mine = told.firstOrNull { it.mine }
    if (line.isEmpty() && own == null) return
    // room for the bubbles, only when there are any
    val top = if (told.isNotEmpty()) 20.dp else 0.dp

    fun show(c: Circle) {
        if (c.parts.isEmpty()) { reading = c.note; return }
        val all = line.flatMap { it.parts }
        open = all to line.takeWhile { it !== c }.sumOf { it.parts.size }
    }
    androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (own != null) item { OwnCircle(own, mine, { writing = true }, top) }
        items(line.size) { i ->
            val c = line[i]
            val story = c.story
            val face = story?.pic ?: c.instant?.pic ?: c.note?.pic
            Column(Modifier.width(72.dp).combinedClickable(onClick = { show(c) }, onLongClick = { menu = c }), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.padding(top = top).size(58.dp)) {
                        // only Instants: a card instead of a ring; both: the ring, marked with a small card
                        if (story == null && c.instant != null) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).border(2.dp, if (c.seen) Color.Gray else Color.White, RoundedCornerShape(16.dp)).padding(4.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                            Text(c.who.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                            face?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        } else StoryRing(c.who, 58, face, muted = story == null || story.hidden || story.seen, net = story?.network, close = story?.close == true)
                        if (story != null && c.instant != null) Box(Modifier.align(Alignment.BottomStart).size(16.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black).border(2.dp, Color.White, RoundedCornerShape(5.dp)))
                    }
                    c.note?.let { n -> NoteBubble(n, Modifier.clickable { reading = n }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isPinnedPerson(c.who)) Icon(Icons.Outlined.PushPin, L("Pinned"), Modifier.padding(end = 2.dp).size(11.dp))
                    Text(c.who, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
    val error = failed.ifBlank { if (instagram) noNotes else "" }
    if (error.isNotBlank()) Text(error, Modifier.padding(horizontal = 16.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    ownMenu.value?.let { (id, user) -> OwnIgMenu(id, user, ownCache.value[id]?.second, note = if (instagram) ({ writing = true }) else null) { ownMenu.value = null } }
    open?.let { (l, i) -> StoryViewer(l, i) { open = null } }
    if (writing && own != null) NoteDialog(own, mine) { changed -> writing = false; if (changed) round++ }
    reading?.let { n -> own?.let { ReadNoteDialog(it, n) { reading = null } } }
    menu?.let { c ->
        val who = c.who
        val hidden = who in hiddenStories()
        val insta = c.note != null || c.instant != null || c.story?.network == app.booper.data.Network.INSTAGRAM
        val face = c.story?.pic ?: c.instant?.pic ?: c.note?.pic
        var big by remember(who) { mutableStateOf(false) }
        if (big && !face.isNullOrBlank()) PictureFly(who, face, null, { if (insta && own != null) igFace(own, who) else null }, null) { big = false; menu = null }
        else PersonSheet(who, face, { menu = null }) {
            if (!face.isNullOrBlank()) SheetRow(Icons.Outlined.Image, L("Profile picture")) { big = true }
            if (insta && own != null) SheetRow(Icons.Outlined.Person, L("Profile")) { menu = null; Nav.push(Screen.IgProfile(own, who)) }
            SheetRow(Icons.Outlined.PushPin, if (isPinnedPerson(who)) L("Unpin") else L("Pin")) { togglePinnedPerson(who); menu = null }
            SheetRow(if (hidden) Icons.Outlined.Notifications else Icons.Outlined.NotificationsOff, if (hidden) L("Unmute stories") else L("Mute stories")) { toggleHiddenStory(who); hv++; menu = null }
        }
    }
}

/** For the rings in the inbox: usernames and names with a running story, true while one of them was not looked at yet, or with a song up. Muted ones are not among them. */
private val handles = mutableStateOf(mapOf<String, String>())
private val rings = mutableStateOf(mapOf<String, Boolean>())
private var ringsAt = 0L
/** Kept once by the inbox, not by each row: Instagram is asked no more often than every ten minutes, and looking at the tray tells nobody anything. */
@Composable
internal fun RingsKeeper() {
    val msgs by Store.messages.collectAsState()
    val chats by Store.chats.collectAsState()
    val accs by Store.accounts.collectAsState()
    val ids = accs.filter { it.enabled && it.network == app.booper.data.Network.INSTAGRAM }.map { it.id }
    var ig by igStoryCache
    LaunchedEffect(ids) {
        if (ids.isEmpty()) return@LaunchedEffect
        // again and again while Booper is open, or the rings would stay as they were at the start
        while (true) {
            (ringsAt + 10 * 60_000L - System.currentTimeMillis()).let { if (it > 0) kotlinx.coroutines.delay(it) }
            app.booper.engine.Engine.front.first { it > 0 }
            ringsAt = System.currentTimeMillis()
            val stories = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { igStoryGroups() }
            if (stories.isNotEmpty()) ig = stories
            readNotes(ids.first())
        }
    }
    val tt by TikTokStories.list
    LaunchedEffect(accs.size) { kotlinx.coroutines.delay(20_000); while (true) { app.booper.engine.Engine.front.first { it > 0 }; TikTokStories.load(); kotlinx.coroutines.delay(5 * 60_000L) } }
    LaunchedEffect(ids, chats.size, msgs.size) {
        // right after the start no thread has been read yet: asked again a few times until there is something
        for (wait in listOf(5_000L, 15_000L, 40_000L, 0L)) {
            val now = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ids.flatMap { a -> runCatching { val o = org.json.JSONObject(app.booper.engine.Native.igHandles(a)); o.keys().asSequence().map { "$a|$it" to o.optString(it).lowercase() }.toList() }.getOrDefault(emptyList()) }.toMap()
            }
            if (now.isNotEmpty() || ids.isEmpty()) { handles.value = now; break }
            kotlinx.coroutines.delay(wait)
        }
    }
    val hidden = hiddenStories().map { it.lowercase() }.toSet()
    val seenCount = seenItems.size
    LaunchedEffect(msgs, ig, tt, seenCount, hidden) { 
        val day = System.currentTimeMillis() - 24 * 3600_000L
        val now = HashMap<String, Boolean>()
        (storyGroups() + ig + tt).filter { it.items.isNotEmpty() && (it.last == 0L || it.last > day) }.forEach { g -> val k = g.who.lowercase(); now[k] = now[k] == true || !g.seen }
        rings.value = now - hidden
    }
}
/** The ring around the face of this chat, as in the chat itself: true for something new, false when all of it was looked at, null for none. A merged person has it from any of their chats. */
internal fun ringed(c: app.booper.data.Chat): Boolean? {
    val on = rings.value
    if (c.group || on.isEmpty()) return null
    fun of(k: String, title: String) = listOfNotNull(handles.value[k]?.let { on[it] }, on[title.lowercase()])
    val all = of(c.key, c.title) + if (Store.meta(c.key).link.isBlank()) emptyList() else Store.linked(c.key).flatMap { k -> Store.chat(k)?.let { of(k, it.title) }.orEmpty() }
    return if (all.isEmpty()) null else true in all
}
/** The Instagram username behind a chat; null while it is not known. */
internal fun igHandle(key: String): String? = handles.value[key]?.ifBlank { null }
/** The running stories of this chat's person, over everything else. */
@Composable
internal fun TaleOf(c: app.booper.data.Chat, done: () -> Unit) {
    val now = storiesWith((listOf(c.key) + Store.linked(c.key)).distinct())
    val l = remember { now }
    if (l.isEmpty()) LaunchedEffect(Unit) { done(); Nav.openChat(c.key) } else StoryViewer(l, 0, done)
}
/** The song in the note of the person this chat is with, also when it is a merged chat. */
internal fun songOf(c: app.booper.data.Chat): IgNoteRow? {
    if (c.group) return null
    val all = singing(); if (all.isEmpty()) return null
    val hidden = hiddenStories().map { it.lowercase() }.toSet()
    return (listOf(c.key) + if (Store.meta(c.key).link.isBlank()) emptyList() else Store.linked(c.key)).firstNotNullOfOrNull { k ->
        handles.value[k]?.takeIf { it !in hidden }?.let { all[it] } ?: Store.chat(k)?.takeIf { Store.account(it.accountId)?.network == app.booper.data.Network.INSTAGRAM }?.title?.lowercase()?.takeIf { it !in hidden }?.let { all[it] } }
}
internal fun Modifier.storyEdge(new: Boolean) = border(2.dp, if (new) Brush.sweepGradient(listOf(Color(0xFFFEDA75), Color(0xFFFA7E1E), Color(0xFFD62976), Color(0xFF962FBF), Color(0xFFFEDA75))) else Brush.linearGradient(listOf(Color.Gray, Color.Gray)), CircleShape)

/** The running stories of the person these chats are with, what is new first. */
@Composable
internal fun storiesWith(keys: List<String>): List<StoryGroup> {
    val ig by igStoryCache
    val tt by TikTokStories.list
    return remember(keys, ig, tt, handles.value, seenItems.size) {
        val names = keys.flatMap { listOfNotNull(handles.value[it], Store.chat(it)?.title?.lowercase()) }.filter { it.isNotBlank() }.toSet()
        (storyGroups() + ig + tt).filter { it.who.lowercase() in names }.sortedBy { it.seen }
    }
}
