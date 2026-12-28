package app.booper.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine
import coil.compose.AsyncImage
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A picture found on the web: the picture itself, and a small one that is always there. */
internal class WebPhoto(val full: String, val small: String, val title: String)

internal object WebPhotos {
    private val row = Regex("\\bm=\"(\\{&quot;.*?\\})\"")

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 12_000; readTimeout = 15_000
        setRequestProperty("User-Agent", Engine.DESKTOP_UA)
    }

    fun search(words: String): List<WebPhoto> {
        val c = open("https://www.bing.com/images/async?q=${URLEncoder.encode(words, "UTF-8")}&first=1&count=60&adlt=strict&mmasync=1")
        val page = try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
        } finally { c.disconnect() }
        return row.findAll(page).mapNotNull { m ->
            runCatching {
                val o = org.json.JSONObject(android.text.Html.fromHtml(m.groupValues[1], android.text.Html.FROM_HTML_MODE_LEGACY).toString())
                WebPhoto(o.optString("murl"), o.optString("turl"), o.optString("t")).takeIf { it.small.startsWith("https://") }
            }.getOrNull()
        }.distinctBy { it.small }.toList()
    }

    private fun load(url: String): ByteArray? = runCatching {
        if (!url.startsWith("https://")) return null
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) return null
            val out = java.io.ByteArrayOutputStream(); val part = ByteArray(32_768)
            c.inputStream.use { i -> while (true) { val n = i.read(part); if (n < 0) break; out.write(part, 0, n); if (out.size() > 15_000_000) return null } }
            // some sites answer with a page instead of the picture
            val b = out.toByteArray(); val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(b, 0, b.size, o)
            b.takeIf { o.outWidth > 0 }
        } finally { c.disconnect() }
    }.getOrNull()

    /** The picture as a file; the small one where its own site does not hand it out. */
    fun fetch(cache: File, p: WebPhoto): File? = (load(p.full) ?: load(p.small))?.let { b -> File(cache, "web_${System.currentTimeMillis()}.img").apply { writeBytes(b) } }
}

/** Looks for a picture on the web, by [name] or any other words. Nothing is sent before the search is pressed. */
@Composable
internal fun WebPhotoPicker(name: String, onDismiss: () -> Unit, onPick: (File) -> Unit) {
    val cache = LocalContext.current.cacheDir
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var q by remember { mutableStateOf(name) }
    var found by remember { mutableStateOf<List<WebPhoto>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    fun look() {
        if (busy || q.isBlank()) return
        busy = true; err = ""; focus.clearFocus()
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { WebPhotos.search(q.trim()) } }
                .onSuccess { found = it }.onFailure { err = L("Failed") + ": " + (it.message ?: "") }
            busy = false
        }
    }
    androidx.compose.ui.window.Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        WholeScreen()
        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onDismiss) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
                    OutlinedTextField(q, { q = it }, Modifier.weight(1f).padding(end = 10.dp), singleLine = true, shape = RoundedCornerShape(24.dp), placeholder = { Text(L("Search")) },
                        trailingIcon = { IconButton({ look() }) { Icon(Icons.Outlined.Search, L("Search")) } },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { look() }))
                }
                if (err.isNotEmpty()) Text(err, Modifier.padding(horizontal = 22.dp, vertical = 6.dp), color = Color(0xFFFF6B6B))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val list = found.orEmpty()
                    if (list.isEmpty() && !busy && err.isEmpty()) Text(if (found == null) L("Search by the name or anything else") else L("Nothing here"), Modifier.padding(24.dp), color = Color(0xFFAAAAAA), fontSize = 14.sp)
                    LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(list, key = { it.small }) { p ->
                            AsyncImage(p.small, p.title, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E)).clickable(enabled = !busy) {
                                busy = true; err = ""
                                scope.launch {
                                    val f = withContext(Dispatchers.IO) { WebPhotos.fetch(cache, p) }
                                    busy = false
                                    if (f != null) onPick(f) else err = L("This picture could not be loaded, choose another")
                                }
                            }, contentScale = ContentScale.Crop)
                        }
                    }
                    if (busy) CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp), color = Color.White)
                }
            }
        }
    }
}
