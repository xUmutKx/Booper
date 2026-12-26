package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Extra
import app.booper.data.Network
import app.booper.engine.Native
import app.booper.data.glyph
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** One thing that happened: [post] is the Instagram post it is about, [link] the Reddit page. */
internal class NewsItem(val id: String, val net: Network, val text: String, val user: String, val pic: String, val post: String, val cover: String, val link: String, val ts: Long)

/** What happened on the Instagram and Reddit accounts of Social, in one list. */
internal object SocialNews {
    var items by mutableStateOf<List<NewsItem>>(emptyList()); private set
    /** Who asks to follow the Instagram account. */
    var asks by mutableStateOf<List<IgPerson>>(emptyList()); private set
    var busy by mutableStateOf(false); private set
    var err by mutableStateOf(""); private set
    /** The Reddit account is there but its sign-in has ended. */
    var out by mutableStateOf(false); private set
    /** Reddit's list could not be read. */
    var refused by mutableStateOf(false); private set
    /** Something came since the list was last looked at. */
    var fresh by mutableStateOf(false); private set
    private var of = ""
    private var at = 0L
    private fun who() = socialAcc(Network.INSTAGRAM)?.id.orEmpty() + "|" + redditAcc().orEmpty()

    suspend fun load(force: Boolean = false) {
        val me = who()
        if (me != of) { of = me; at = 0L; items = emptyList(); asks = emptyList(); fresh = false }
        if (busy || (!force && System.currentTimeMillis() - at < 4 * 60_000L)) return
        busy = true
        try { coroutineScope {
            val ig = socialAcc(Network.INSTAGRAM)?.id; val rd = redditAcc()?.takeIf { redditSigned() }
            out = rd == null && redditAcc() != null
            val a = async(Dispatchers.IO) { ig?.let { runCatching { JSONObject(Native.igNews(it)) } } }
            val b = async { rd?.let { runCatching { JSONObject(redditGet("message/inbox.json?limit=50&raw_json=1")) } } }
            val o = a.await(); val r = b.await()
            // the account was changed meanwhile
            if (who() != me) return@coroutineScope
            // a network that did not answer keeps what it showed
            val l = (o?.getOrNull()?.let(::insta) ?: items.filter { it.net == Network.INSTAGRAM }) + (r?.getOrNull()?.let(::reddit) ?: items.filter { it.net == Network.REDDIT })
            items = l.sortedByDescending { it.ts }
            o?.getOrNull()?.optJSONArray("requests")?.let { q -> asks = (0 until q.length()).map { IgPerson(q.getJSONObject(it)) } }
            refused = r?.isFailure == true
            err = listOfNotNull(o?.exceptionOrNull(), r?.exceptionOrNull()).onEach { if (it is CancellationException) throw it }.joinToString("\n") { it.message ?: "Error" }
            at = System.currentTimeMillis()
            val told = Extra.text("newsAsks_$me").split(',')
            fresh = (items.firstOrNull()?.ts ?: 0L) > (Extra.text("newsSeen_$me").toLongOrNull() ?: 0L) || asks.any { it.id !in told }
        } } finally { busy = false }
    }
    private fun insta(o: JSONObject): List<NewsItem> {
        val a = o.optJSONArray("items") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map { NewsItem("ig" + it.optString("id"), Network.INSTAGRAM, it.optString("text"), it.optString("user"), it.optString("pic"), it.optString("post"), it.optString("cover"), "", it.optLong("ts")) }
    }
    private fun reddit(o: JSONObject): List<NewsItem> {
        val a = o.optJSONObject("data")?.optJSONArray("children") ?: error(L("Reddit did not answer"))
        return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optJSONObject("data") }.map { d ->
            fun s(k: String) = if (d.isNull(k)) "" else d.optString(k)
            val from = s("author").let { if (it.isEmpty()) s("subreddit").let { r -> if (r.isEmpty()) "Reddit" else "r/$r" } else "u/$it" }
            val what = when { !d.optBoolean("was_comment") -> s("subject"); s("type") == "username_mention" || s("subject") == "username mention" -> L("mentioned you"); s("type") == "post_reply" || s("subject") == "post reply" -> L("commented on your post"); else -> L("replied to your comment") }
            NewsItem("rd" + s("name"), Network.REDDIT, "$from $what: " + s("body").replace(Regex("\\s+"), " ").take(300), from, "", "", "", s("context").let { if (it.isEmpty()) "" else "https://www.reddit.com" + it.substringBefore('?') }, d.optLong("created_utc") * 1000)
        }
    }
    /** The list is being looked at: the dot goes, and Instagram hears of it. */
    suspend fun seen() {
        val was = fresh; fresh = false
        val me = who(); if (me != of) return
        items.firstOrNull()?.let { Extra.put("newsSeen_$me", it.ts.toString()) }
        Extra.put("newsAsks_$me", asks.joinToString(",") { it.id })
        if (was) socialAcc(Network.INSTAGRAM)?.id?.let { withContext(Dispatchers.IO) { runCatching { Native.igNewsSeen(it) } } }
    }
    suspend fun answer(p: IgPerson, yes: Boolean) {
        val acc = socialAcc(Network.INSTAGRAM)?.id ?: return
        withContext(Dispatchers.IO) { Native.igAnswer(acc, p.id, yes) }
        asks = asks.filterNot { it.id == p.id }
    }
}

@Composable
fun SocialNewsScreen() {
    val scope = rememberCoroutineScope()
    var talk by remember { mutableStateOf("") }
    var answering by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { SocialNews.load(force = true); SocialNews.seen() }
    val acc = socialAcc(Network.INSTAGRAM)?.id
    fun answer(p: IgPerson, yes: Boolean) {
        if (answering.isNotEmpty()) return
        answering = p.id
        scope.launch {
            try { SocialNews.answer(p, yes) } catch (e: CancellationException) { throw e } catch (e: Exception) { Toast.makeText(app.booper.engine.Engine.appContext(), e.message, Toast.LENGTH_LONG).show() }
            answering = ""
        }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            Text(L("Notifications"), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (SocialNews.busy) CircularProgressIndicator(Modifier.padding(end = 16.dp).size(20.dp), strokeWidth = 2.dp)
        }
        val asks = SocialNews.asks; val items = SocialNews.items
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding()) {
            if (SocialNews.err.isNotBlank()) item { Text(SocialNews.err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
            if (SocialNews.refused || SocialNews.out) item {
                val rd = redditAcc()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (SocialNews.out && rd != null) { Text(L("You are signed out of Reddit"), Modifier.weight(1f), fontSize = 14.sp); androidx.compose.material3.TextButton({ Nav.push(Screen.Login(rd)) }) { Text(L("Sign in to Reddit")) } }
                    else androidx.compose.material3.TextButton({ Nav.push(Screen.Link("https://www.reddit.com/notifications", rd.orEmpty())) }) { Text(L("Open Reddit's own notifications page")) }
                }
            }
            if (asks.isNotEmpty() && acc != null) {
                item { Header(L("Follow requests")) }
                items(asks.size, key = { "ask" + asks[it].id }) { i ->
                    val p = asks[i]
                    Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { HitRow(p.pic, p.user, p.name, null) { Nav.push(Screen.IgProfile(acc, p.user)) } }
                        Button({ answer(p, true) }, enabled = answering.isEmpty()) { Text(L("Confirm")) }
                        IconButton({ answer(p, false) }, enabled = answering.isEmpty()) { Icon(Icons.Outlined.Close, L("Decline")) }
                    }
                }
            }
            if (items.isEmpty() && asks.isEmpty() && !SocialNews.busy && SocialNews.err.isBlank()) item { Text(L("Nothing happened yet"), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(items.size, key = { items[it].id }) { i ->
                val n = items[i]
                val profile = { if (n.net == Network.INSTAGRAM && acc != null && n.user.isNotBlank()) Nav.push(Screen.IgProfile(acc, n.user)) }
                Row(Modifier.fillMaxWidth().clickable {
                    if (n.net == Network.REDDIT) { if (n.link.isNotBlank()) talk = n.link } else if (acc != null && n.post.isNotBlank()) Nav.push(Screen.IgPost(acc, n.post)) else profile()
                }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp)) {
                        if (n.pic.isNotBlank()) {
                            AsyncImage(n.pic, null, Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).clickable { profile() }, contentScale = ContentScale.Crop)
                            if (n.net.glyph != 0) Icon(painterResource(n.net.glyph), n.net.title, Modifier.align(Alignment.BottomEnd).size(18.dp).clip(CircleShape).background(Color.Black).padding(2.dp), tint = Color.White)
                        } else Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF1C1C1E)), contentAlignment = Alignment.Center) { if (n.net.glyph != 0) Icon(painterResource(n.net.glyph), n.net.title, Modifier.size(22.dp), tint = Color.White) }
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(n.text, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        if (n.ts > 0) Text(stamp(n.ts), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (n.cover.isNotBlank()) AsyncImage(n.cover, null, Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1C1C1E)), contentScale = ContentScale.Crop)
                }
            }
        }
    }
    if (talk.isNotBlank()) RedditComments(talk) { talk = "" }
}
