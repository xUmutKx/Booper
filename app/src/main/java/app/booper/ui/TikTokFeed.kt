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

// TikTok's page asks for its own lists; they are read as they come, and the links on the page fill in the rest.
private const val READ = "(function(){var w=window;if(!w.__bt){w.__bt={};var put=function(t){try{(JSON.parse(t).itemList||[]).forEach(function(i){var v=i.video||{};" +
    "w.__bt[i.id]={id:i.id,cover:v.cover||v.originCover||'',by:(i.author&&i.author.uniqueId)||''}})}catch(e){}};" +
    "var f=w.fetch;w.fetch=function(){return f.apply(this,arguments).then(function(r){if(/item_list|explore/.test(r.url))r.clone().text().then(put);return r})};" +
    "var o=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(m,u){if(/item_list|explore/.test(u))this.addEventListener('load',function(){put(this.responseText)});return o.apply(this,arguments)}}" +
    "[].forEach.call(document.querySelectorAll('a[href*=\"/video/\"]'),function(a){var m=/@([^\\/]*)\\/video\\/(\\d+)/.exec(a.href),i=a.querySelector('img');" +
    "if(m&&i&&i.src&&!w.__bt[m[2]])w.__bt[m[2]]={id:m[2],cover:i.src,by:m[1]}});" +
    "window.scrollBy(0,1800);var s=document.querySelector('[class*=\"DivColumnListContainer\"]');if(s)s.scrollBy(0,1800);" +
    "return JSON.stringify(Object.keys(w.__bt).map(function(k){return w.__bt[k]}))})()"

private suspend fun fetch(acc: String, page: String, show: (List<TikClip>) -> Unit) {
    Engine.aside(acc, "https://www.tiktok.com/$page") { js ->
        var calm = 0; var had = 0
        for (i in 0 until 20) {
            delay(1200)
            val a = runCatching { JSONArray(js(READ) ?: "[]") }.getOrNull() ?: continue
            val l = (0 until a.length()).map { a.getJSONObject(it) }.map { TikClip(it.optString("id"), it.optString("cover"), it.optString("by")) }.filter { it.id.isNotBlank() }
            if (l.isNotEmpty()) show(l)
            calm = if (l.size == had && had > 0) calm + 1 else 0; had = l.size
            if (calm >= 3 || had >= 60) break
        }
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
