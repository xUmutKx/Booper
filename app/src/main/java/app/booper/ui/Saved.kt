package app.booper.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Which posts are saved, by post id, as far as this run of the app has seen. */
internal val savedMarks = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()

/** The posts the signed-in account has saved on Reddit ("rd") or Instagram ("ig"). */
@Composable
internal fun SavedPane(src: String, openSub: (String) -> Unit, modifier: Modifier = Modifier) {
    val posts = remember(src) { mutableStateListOf<FeedPost>() }
    var next by remember(src) { mutableStateOf("") }
    var ended by remember(src) { mutableStateOf(false) }
    var busy by remember(src) { mutableStateOf(false) }
    var err by remember(src) { mutableStateOf("") }
    var wanted by remember(src) { mutableIntStateOf(1) }
    val state = rememberLazyListState()
    LaunchedEffect(src, wanted) {
        if (ended || busy) return@LaunchedEffect
        busy = true; err = ""
        runCatching { savedPage(src, next) }.onSuccess { (l, n) ->
            val have = posts.mapTo(HashSet()) { it.id }
            l.forEach { savedMarks.putIfAbsent(it.id, true) }
            posts.addAll(l.filter { have.add(it.id) })
            next = n; ended = n.isEmpty()
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) { busy = false; throw it }; err = it.message ?: "Error" }
        busy = false
    }
    LazyColumn(modifier.fillMaxWidth(), state, contentPadding = PaddingValues(bottom = 90.dp)) {
        item { Text(L("Bookmarks"), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium) }
        items(posts, key = { it.id }) { p ->
            PostCard(p, false, {}, openSub) { url ->
                val all = posts.flatMap { x -> x.media.map { GalleryItem(it.url, it.video, link = x.link) } }
                Nav.push(Screen.Gallery(all, all.indexOfFirst { it.src == url }.coerceAtLeast(0)))
            }
        }
        item {
            Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                when {
                    busy -> CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp)
                    err.isNotEmpty() -> TextButton({ wanted++ }) { Text(err + " · " + L("Try again")) }
                    !ended -> TextButton({ wanted++ }) { Text(L("Next page")) }
                    posts.isEmpty() -> Text(L("Nothing here"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
