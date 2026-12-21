package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PlayArrow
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
import kotlinx.coroutines.withContext
import org.json.JSONObject

private data class FeedMedia(val url: String, val video: Boolean)
private data class FeedPost(val id: String, val user: String, val pic: String, val caption: String, val likes: Long, val ts: Long, val media: List<FeedMedia>)

/** Social tab: posts of the people you follow (Instagram), loaded on demand, nothing is marked as seen. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FeedScreen() {
    val acc = Store.accounts.value.firstOrNull { it.enabled && it.network == Network.INSTAGRAM }
    val posts = remember { mutableStateListOf<FeedPost>() }
    var next by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var more by remember { mutableStateOf(true) }
    suspend fun load(reset: Boolean) {
        if (acc == null || loading) return
        loading = true; err = ""
        val r = withContext(Dispatchers.IO) { runCatching { JSONObject(Native.igFeed(acc.id, if (reset) "" else next)) } }
        r.onSuccess { o ->
            if (reset) posts.clear()
            val a = o.optJSONArray("posts")
            if (a != null) for (i in 0 until a.length()) {
                val p = a.getJSONObject(i); val m = p.getJSONArray("media")
                val fp = FeedPost(p.optString("id"), p.optString("user"), p.optString("pic"), p.optString("caption"), p.optLong("likes"), p.optLong("ts"),
                    (0 until m.length()).map { FeedMedia(m.getJSONObject(it).optString("url"), m.getJSONObject(it).optString("type") == "video") })
                if (posts.none { it.id == fp.id }) posts.add(fp)
            }
            next = o.optString("next"); more = next.isNotBlank()
        }.onFailure { err = it.message ?: "Error" }
        loading = false
    }
    LaunchedEffect(acc?.id) { load(true) }
    val state = rememberLazyListState()
    LaunchedEffect(state, posts.size) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { if (more && posts.isNotEmpty() && it >= posts.size - 2) load(false) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Social"), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }
        if (acc == null) Text(L("Add an Instagram account to see posts of the people you follow."), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (err.isNotBlank()) Text(err, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        if (acc != null) LazyColumn(Modifier.weight(1f), state = state) {
            if (acc != null) item { StoriesRow() }
            itemsIndexed(posts, key = { _, p -> p.id }) { _, p -> PostCard(p) }
            if (loading) item { Text("…", Modifier.fillMaxWidth().padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PostCard(p: FeedPost) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(p.pic, null, Modifier.size(34.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            Text(p.user, Modifier.padding(start = 10.dp).weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.ts > 0) Text(java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(p.ts)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val pager = rememberPagerState { p.media.size }
        HorizontalPager(pager, Modifier.fillMaxWidth().aspectRatio(1f).background(Color.Black)) { i ->
            val m = p.media[i]
            Box(Modifier.fillMaxSize().clickable { Nav.push(Screen.MediaView(m.url)) }, contentAlignment = Alignment.Center) {
                AsyncImage(m.url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                if (m.video) Box(Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }
        }
        if (p.media.size > 1) Text("${pager.currentPage + 1}/${p.media.size}", Modifier.padding(start = 12.dp, top = 6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (p.likes > 0) Text("♥ ${p.likes}", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (p.caption.isNotBlank()) Text(p.caption, Modifier.padding(horizontal = 12.dp), fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}
