package app.booper.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray

private data class TikClip(val id: String, val cover: String, val by: String)

/** What was read last, kept while the app lives. */
private val read = mutableStateMapOf<String, List<TikClip>>()

// TikTok's page asks for its own lists. They are read as they come, wherever in an answer the videos stand, and that
// from before the page's first question on: the first lists are asked for at once and never again.
private const val HEAR = "(function(){var w=window;if(w.__bt)return;w.__bt={};var walk=function(o,d){if(!o||typeof o!=='object'||d>9)return;var v=o.video;" +
    "if(v&&typeof v==='object'&&/^\\d{15,21}$/.test(o.id)){if(!w.__bt[o.id]&&(v.cover||v.originCover))w.__bt[o.id]={id:String(o.id),cover:v.cover||v.originCover,by:(o.author&&(o.author.uniqueId||o.author))||''};return}" +
    "for(var k in o)walk(o[k],d+1)};w.__btWalk=walk;var put=function(t){try{walk(JSON.parse(t),0)}catch(e){}};var re=/\\/api\\/[^?]*(item_list|explore)/;" +
    "var f=w.fetch;w.fetch=function(){return f.apply(this,arguments).then(function(r){try{if(re.test(r.url))r.clone().text().then(put)}catch(e){}return r})};" +
    "var o=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(m,u){if(re.test(u))this.addEventListener('load',function(){try{put(this.responseText)}catch(e){}});return o.apply(this,arguments)}})();"
// Links on the page and what it was delivered with fill in the rest; then the list is moved on, whatever it is called today.
private const val READ = "(function(){var w=window;" + HEAR +
    "if(!w.__btSsr){var s=document.getElementById('__UNIVERSAL_DATA_FOR_REHYDRATION__');if(s){w.__btSsr=1;try{w.__btWalk(JSON.parse(s.textContent),0)}catch(e){}}}" +
    "[].forEach.call(document.querySelectorAll('a[href*=\"/video/\"]'),function(a){var m=/@([^\\/]*)\\/video\\/(\\d+)/.exec(a.href),i=a.querySelector('img');" +
    "if(m&&i&&i.src&&!w.__bt[m[2]])w.__bt[m[2]]={id:m[2],cover:i.src,by:m[1]}});" +
    "window.scrollBy(0,1800);var c=document.querySelector('article');for(c=c&&c.parentElement;c;c=c.parentElement)if(c.scrollHeight>c.clientHeight+50){c.scrollTo(0,c.scrollHeight);break}" +
    "return JSON.stringify(Object.keys(w.__bt).map(function(k){return w.__bt[k]}))})()"

private suspend fun fetch(acc: String, page: String, show: (List<TikClip>) -> Unit) {
    val all = LinkedHashMap<String, TikClip>()
    // the page of one's own feed gives little to a hidden page now and then: what is popular fills it up
    for (p in if (page == "foryou") listOf(page, "explore") else listOf(page)) {
        Engine.aside(acc, "https://www.tiktok.com/$p", HEAR) { js ->
            var calm = 0; var had = 0
            for (i in 0 until 20) {
                delay(1000)
                val a = runCatching { JSONArray(js(READ) ?: "[]") }.getOrNull() ?: continue
                (0 until a.length()).map { a.getJSONObject(it) }.map { TikClip(it.optString("id"), it.optString("cover"), it.optString("by")) }.filter { it.id.isNotBlank() }.forEach { all.putIfAbsent(it.id, it) }
                if (all.isNotEmpty()) show(all.values.toList())
                calm = if (all.size == had && had > 0) calm + 1 else 0; had = all.size
                if (calm >= (if (had >= 15) 4 else 9) || had >= 60) break
            }
        }
        if (all.size >= 15) break
    }
}

/**
 * The stories of the people one follows on TikTok. The page's last own request serves as the pattern for the question, and
 * the page's own code signs it. Reading the lists is not opening a story: nobody is told.
 */
internal object TikTokStories {
    val list = mutableStateOf(listOf<StoryGroup>())
    private var at = 0L
    private const val ASK = "(function(){var w=window;if(w.__bs)return w.__bs.done?JSON.stringify(w.__bs):'';" +
        "var u=performance.getEntriesByType('resource').map(function(r){return r.name}).filter(function(n){return /\\/\\/www\\.tiktok\\.com\\/api\\/.*[?&]aid=/.test(n)})[0];if(!u)return '';" +
        "var s=w.__bs={done:false,users:[]};var ask=function(p,x){var q=new URL(u);q.pathname=p;['X-Bogus','X-Gnarly','_signature','msToken','itemID','cursor','count'].forEach(function(k){q.searchParams.delete(k)});" +
        "for(var k in x)q.searchParams.set(k,x[k]);return fetch(q.href,{credentials:'include'}).then(function(r){return r.json()})};" +
        "var all={};var people=function(c,n){return ask('/api/story/user_list/',{storyFeedScene:3,count:15,cursor:c}).then(function(a){(a.storyUsers||[]).forEach(function(x){if(x.user&&x.user.id)all[x.user.id]=x.user});" +
        "var on=a.hasMore||a.HasMore,to=a.cursor||a.Cursor;if(on&&to&&n<4)return people(to,n+1)})};" +
        "people(0,1).then(function(){var ids=Object.keys(all),jobs=[];for(var i=0;i<ids.length;i+=10)jobs.push(ask('/api/story/batch/item_list/',{authorIds:ids.slice(i,i+10).join(','),storyCallScene:2}));return Promise.all(jobs)})" +
        ".then(function(l){l.forEach(function(a){(a.batchStoryItemLists||[]).forEach(function(b){var it=b.itemList||[];if(!it.length)return;var p=it[0].author||{},f=all[p.id]||p;" +
        "s.users.push({name:f.nickname||p.nickname||'',user:f.uniqueId||p.uniqueId||'',pic:f.avatarThumb||p.avatarThumb||'',items:it.map(function(x){var v=x.video||{},m=x.imagePost&&x.imagePost.images;" +
        "return{id:x.id,ts:x.createTime,cover:v.cover||v.originCover||'',play:v.playAddr||'',imgs:(m||[]).map(function(g){return((g.imageURL||{}).urlList||[])[0]||''})}})})})});s.done=true})" +
        ".catch(function(e){s.done=true});return ''})()"

    suspend fun load() {
        val accs = app.booper.data.Store.accounts.value.filter { it.enabled && it.loggedIn && it.network == app.booper.data.Network.TIKTOK }
        if (accs.isEmpty()) { list.value = emptyList(); return }
        // a page of its own is opened for this: not often
        if (System.currentTimeMillis() - at < 30 * 60_000L) return
        at = System.currentTimeMillis()
        val out = ArrayList<StoryGroup>()
        var heard = false
        for (a in accs) runCatching {
            Engine.aside(a.id, "https://www.tiktok.com/following") { js ->
                for (i in 0 until 25) {
                    delay(1000)
                    val o = js(ASK).orEmpty().takeIf { it.isNotEmpty() }?.let { org.json.JSONObject(it) } ?: continue
                    heard = true
                    val jar = Engine.cookies(a.id).getCookie("https://www.tiktok.com").orEmpty()
                    val users = o.optJSONArray("users") ?: JSONArray()
                    for (n in 0 until users.length()) group(users.getJSONObject(n), jar)?.let { out += it }
                    break
                }
            }
        }
        // no answer at all: the next look asks again, and what was there stays
        if (heard) list.value = out else at = System.currentTimeMillis() - 25 * 60_000L
    }

    private fun group(o: org.json.JSONObject, jar: String): StoryGroup? {
        val who = o.optString("name").ifBlank { o.optString("user") }.ifBlank { return null }
        val items = o.optJSONArray("items") ?: return null
        val l = (0 until items.length()).map { items.getJSONObject(it) }.mapNotNull { x ->
            val id = x.optString("id"); val ts = x.optLong("ts") * 1000
            if (id.isBlank() || ts < System.currentTimeMillis() - 24 * 3600_000L) return@mapNotNull null
            val img = x.optJSONArray("imgs")?.optString(0).orEmpty()
            val md = if (img.isNotBlank()) app.booper.data.Media("image", img) else { ttSeed(id, x.optString("play"), jar, Engine.DESKTOP_UA); app.booper.data.Media("video", x.optString("cover") + "#v=https://www.tiktok.com/embed/v2/$id") }
            app.booper.data.Message("tt_$id", false, "", java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ts)), who, media = listOf(md), ts = ts)
        }.sortedBy { it.ts }
        return if (l.isEmpty()) null else StoryGroup(who, app.booper.data.Network.TIKTOK.title, l, o.optString("pic").ifBlank { null })
    }
}

/** TikTok inside Social: the videos of your feed, played by Booper's own viewer. */
@Composable
internal fun TikTokPane(acc: String, modifier: Modifier) {
    var page by remember { mutableStateOf("foryou") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val key = "$acc|$page"
    val list = read[key].orEmpty()
    suspend fun load() {
        busy = true; failed = false
        val into = key
        runCatching { fetch(acc, page) { read[into] = it } }.onFailure { failed = true }
        busy = false
        if (read[into].isNullOrEmpty()) failed = true
    }
    LaunchedEffect(key) { if (read[key].isNullOrEmpty()) load() }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill(L("For you"), page == "foryou") { page = "foryou" }
            Pill(L("Following"), page == "following") { page = "following" }
            Box(Modifier.weight(1f))
            if (busy) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(22.dp), color = Color.White, strokeWidth = 2.dp)
            else TextButton({ scope.launch { load() } }) { Text(L("Refresh"), color = Color.White) }
        }
        if (failed && list.isEmpty()) Text(L("TikTok did not give a list. Sign in to TikTok again or try later."), Modifier.padding(24.dp), color = Color(0xFF9A9A9A))
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), rememberLazyGridState(), verticalArrangement = Arrangement.spacedBy(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(list, key = { _, c -> c.id }) { i, c ->
                Box(Modifier.aspectRatio(9f / 16f).background(Color(0xFF101010)).clickable {
                    Nav.push(Screen.Gallery(list.map { GalleryItem("${it.cover}#v=https://www.tiktok.com/embed/v2/${it.id}", true, link = "https://www.tiktok.com/@${it.by}/video/${it.id}") }, i))
                }) {
                    AsyncImage(c.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    if (c.by.isNotBlank()) Text(c.by, Modifier.align(Alignment.BottomStart).padding(6.dp), color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
