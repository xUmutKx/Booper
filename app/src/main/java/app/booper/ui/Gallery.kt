package app.booper.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.async
import androidx.compose.material.icons.outlined.ModeComment
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.animation.core.animateDecay
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import app.booper.data.Message
import app.booper.data.Store
import app.booper.data.Timeline
import app.booper.engine.Engine
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One picture or video in the swipeable viewer. [msg] is set for chat media (enables Reply). */
data class GalleryItem(val src: String, val video: Boolean, val msg: Message? = null, val link: String = "")

/** Opens the viewer on [src] with every photo and video of the (possibly merged) chat around it. */
fun openChatMedia(key: String, src: String) {
    val (msgs, _) = Timeline.merge(Store.linked(key).map { it to Store.messages.value[it].orEmpty() })
    val items = msgs.filter { !it.viewOnce }.flatMap { m -> m.media.filter { it.type == "image" || it.type == "video" }.map { GalleryItem(it.src, it.type == "video", m) } }
    val i = items.indexOfFirst { it.src == src }
    if (i < 0) Nav.push(Screen.Gallery(listOf(GalleryItem(src, false)), 0)) else Nav.push(Screen.Gallery(items, i))
}

private fun imageModel(src0: String): Any? {
    val src = src0.substringBefore("#v=")
    return Engine.mediaFile(src) ?: src.takeIf { it.startsWith("http") || it.startsWith("/") }
}

/** Playable address of a video item, or null while the file still has to be downloaded. */
private fun videoUrl(src: String): String? = when {
    "#v=" in src -> src.substringAfter("#v=")
    src.startsWith("http") -> src
    src.startsWith("/") -> src
    else -> Engine.mediaFile(src.replace(".thumb.jpg", ".mp4"))?.absolutePath
}

private val tiktokId = Regex("tiktok\\.com/(?:embed/v2|player/v1)/(\\d+)")

private const val TT_UA = "Mozilla/5.0 (Linux; Android 14; SM-S911B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

private class TT(val url: String, val cookies: String, val images: List<String>, val agent: String = TT_UA)
/** Addresses read a moment ago (also ahead of time, for the next videos). They expire, so they are kept briefly. */
private val ttReady = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, TT>>()
private fun ttCached(id: String): TT? = ttReady[id]?.takeIf { System.currentTimeMillis() - it.first < 10 * 60_000L }?.second
private val ttScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
private val ttAsking = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<TT?>>()

/** Finds the address of a video. The plain request is the quicker one; when it is slow or refused a hidden page tries too, and the first answer wins. */
private suspend fun tiktokResolve(id: String): TT? = ttCached(id) ?: ttAsking.getOrPut(id) {
    // it starts with the first one who waits, so it is on the list before it can end
    ttScope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
        try {
            val plain = ttScope.async {
                // as a visitor on a phone, as one on a computer, and then as yourself: a video only friends may see needs your sign-in
                tiktokDirect(id, TT_UA) ?: tiktokDirect(id, Engine.DESKTOP_UA) ?: tiktokCookie().takeIf { "sessionid" in it }?.let { tiktokDirect(id, Engine.DESKTOP_UA, it) }
            }
            var r = kotlinx.coroutines.withTimeoutOrNull(2500) { plain.await() }
            if (r == null) {
                val page = ttScope.async { runCatching { tiktokWeb(id) }.getOrNull() }
                val (first, isPage) = select<Pair<TT?, Boolean>> { plain.onAwait { it to false }; page.onAwait { it to true } }
                r = first ?: if (isPage) plain.await() else page.await()
                page.cancel()
            }
            r?.also { ttReady[id] = System.currentTimeMillis() to it }
        } finally { ttAsking.remove(id) }
    }
}.await()

/** A watched TikTok video, kept under its own number: its address changes every time. */
private fun ttFile(id: String) = File(Engine.mediaDir(), "tt_$id.mp4")
private fun ttPrefs() = Engine.appContext().getSharedPreferences("booper", 0)
/** Megabytes of TikTok videos to keep; 0 for no limit. */
internal fun ttLimit() = ttPrefs().getInt("ttLimit", 1024)
internal fun setTtLimit(mb: Int) { ttPrefs().edit().putInt("ttLimit", mb).apply(); ttScope.launch { ttTrim(null) } }
private fun ttTrim(keep: File?) {
    val max = ttLimit().takeIf { it > 0 }?.let { it * 1048576L } ?: return
    val all = Engine.mediaDir().listFiles()?.filter { it.name.startsWith("tt_") && it.name.endsWith(".mp4") }?.sortedBy { it.lastModified() }.orEmpty()
    var sum = all.sumOf { it.length() }
    for (f in all) { if (sum <= max) break; if (f == keep) continue; sum -= f.length(); f.delete() }
}

/** The newest TikTok videos of an opened chat are fetched before they are tapped. Not on mobile data. */
internal fun ttAhead(srcs: List<String>) {
    if (srcs.isEmpty() || !app.booper.engine.Native.freeNet()) return
    ttScope.launch {
        for (id in srcs.mapNotNull { tiktokId.find(it)?.groupValues?.get(1) }.distinct().take(3)) {
            if (ttFile(id).exists()) continue
            tiktokResolve(id)?.let { if (it.url.isNotBlank()) ttLoad(id, it) }
        }
    }
}

/** A video on its way into the cache; the player reads it while it is still coming in. */
private class TtLoad(val file: File) {
    val lock = Object()
    val part = File(file.path + ".part")
    @Volatile var got = 0L
    @Volatile var total = -1L
    @Volatile var begun = false
    @Volatile var done = false
    @Volatile var failed = false
    fun run(tt: TT) {
        val ok = runCatching {
            val cn = URL(tt.url).openConnection() as HttpURLConnection
            cn.connectTimeout = 12_000; cn.readTimeout = 20_000
            cn.setRequestProperty("Cookie", tt.cookies); cn.setRequestProperty("Referer", "https://www.tiktok.com/"); cn.setRequestProperty("User-Agent", tt.agent)
            cn.inputStream.use { i -> part.outputStream().use { o ->
                total = cn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1
                synchronized(lock) { begun = true; lock.notifyAll() }
                val buf = ByteArray(64 * 1024)
                while (true) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); synchronized(lock) { got += n; lock.notifyAll() } }
            } }
            got > 0 && (total < 0 || got == total) && part.renameTo(file)
        }.getOrDefault(false)
        if (!ok) part.delete()
        synchronized(lock) { if (ok) { total = got; done = true } else failed = true; lock.notifyAll() }
    }
}
private val ttLoads = java.util.concurrent.ConcurrentHashMap<String, TtLoad>()
private fun ttLoad(id: String, tt: TT): TtLoad = synchronized(ttLoads) {
    ttLoads[id]?.let { return it }
    TtLoad(ttFile(id)).also { l -> ttLoads[id] = l; ttScope.launch { try { l.run(tt); if (l.done) ttTrim(l.file) else ttReady.remove(id) } finally { ttLoads.remove(id) } } }
}

private class TtSource(private val l: TtLoad) : android.media.MediaDataSource() {
    @Volatile private var closed = false
    private var f: java.io.RandomAccessFile? = null
    private fun wait(ready: () -> Boolean) = synchronized(l.lock) { while (!closed && !l.failed && !l.done && !ready()) l.lock.wait(500) }
    override fun getSize(): Long { wait { l.begun }; if (l.failed) throw java.io.IOException("tiktok"); return l.total }
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size == 0) return 0
        wait { l.got > position }
        if (l.failed) throw java.io.IOException("tiktok")
        if (closed || position >= l.got) return -1
        synchronized(this) {
            val r = f ?: java.io.RandomAccessFile(if (l.part.exists()) l.part else l.file, "r").also { f = it }
            r.seek(position)
            return r.read(buffer, offset, minOf(size.toLong(), l.got - position).toInt())
        }
    }
    override fun close() { closed = true; synchronized(l.lock) { l.lock.notifyAll() }; synchronized(this) { runCatching { f?.close() }; f = null } }
}

/** Reddit keeps the sound of a video in a file of its own; the address in a post names only the silent picture. */
internal fun redditClip(url: String): String? = Regex("https://v\\.redd\\.it/([a-z0-9]+)/(?:DASH|CMAF)_\\d+").find(url)?.groupValues?.get(1)
/** The list that holds both, for playing at once. */
private fun withSound(url: String): String = redditClip(url)?.let { "https://v.redd.it/$it/HLSPlaylist.m3u8" } ?: url
private fun redditFile(url: String) = File(Engine.mediaDir(), Engine.hash("$url+sound") + ".mp4")
/** Picture and sound put together into one file, for keeping and sharing. */
internal fun redditWhole(url: String): File? {
    val out = redditFile(url); if (out.exists()) return out
    val base = "https://v.redd.it/" + (redditClip(url) ?: return null) + "/"
    fun get(u: String, f: File): Boolean = runCatching {
        val cn = URL(u).openConnection() as HttpURLConnection; cn.connectTimeout = 10_000; cn.readTimeout = 20_000
        cn.responseCode == 200 && cn.inputStream.use { i -> f.outputStream().use { i.copyTo(it) } } > 0
    }.getOrDefault(false)
    val tag = System.nanoTime().toString()
    val pic = File(out.path + ".$tag.v"); val snd = File(out.path + ".$tag.a"); val tmp = File(out.path + ".$tag.part")
    try {
        if (!get(url, pic)) return null
        // none of them there: a video that never had a sound
        val loud = listOf("CMAF_AUDIO_128.mp4", "DASH_AUDIO_128.mp4", "CMAF_AUDIO_64.mp4", "DASH_AUDIO_64.mp4", "DASH_audio.mp4", "audio").any { get(base + it, snd) }
        if (!loud) { pic.renameTo(out); return out.takeIf { it.exists() } }
        val mux = android.media.MediaMuxer(tmp.path, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val parts = listOf(pic to "video/", snd to "audio/").map { (f, kind) ->
            val x = android.media.MediaExtractor().apply { setDataSource(f.path) }
            val n = (0 until x.trackCount).first { x.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME).orEmpty().startsWith(kind) }
            x.selectTrack(n); x to mux.addTrack(x.getTrackFormat(n))
        }
        mux.start()
        val buf = java.nio.ByteBuffer.allocate(4 * 1024 * 1024); val info = android.media.MediaCodec.BufferInfo()
        for ((x, to) in parts) {
            while (true) {
                val n = x.readSampleData(buf, 0); if (n < 0) break
                info.set(0, n, x.sampleTime, if (x.sampleFlags and android.media.MediaExtractor.SAMPLE_FLAG_SYNC != 0) android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                mux.writeSampleData(to, buf, info); x.advance()
            }
            x.release()
        }
        mux.stop(); mux.release(); tmp.renameTo(out)
        return out.takeIf { it.exists() }
    } finally { pic.delete(); snd.delete(); tmp.delete() }
}

/** Videos already fetched ahead of time, and the ones being fetched right now. */
private val fetching: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet<String>())
private fun fetchedVideo(url: String): File? = if (redditClip(url) != null) redditFile(url).takeIf { it.exists() } else if (url.startsWith("http")) File(Engine.mediaDir(), Engine.hash(url) + ".mp4").takeIf { it.exists() } else null

/** Gets the next videos and pictures ready while the current one is on screen. */
private suspend fun preload(ctx: Context, items: List<GalleryItem>, from: Int) {
    val metered = ctx.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered == true
    if (app.booper.data.Prefs.v.wifiOnly && metered) return
    for (i in (from + 1..from + 6) + (from - 1)) {
        val item = items.getOrNull(i) ?: continue
        val tt = tiktokId.find(item.src)?.groupValues?.get(1)
        if (tt != null) {
            // the very next video is fetched whole, so it starts without a wait
            if (!ttFile(tt).exists()) tiktokResolve(tt)?.also { if (i == from + 1 && it.url.isNotBlank() && !metered) ttLoad(tt, it) }?.images?.forEach { coil.Coil.imageLoader(ctx).enqueue(coil.request.ImageRequest.Builder(ctx).data(it).build()) }
        } else if (item.video) {
            val url = videoUrl(item.src)
            if (url == null) Native.downloadMedia(Ui.chatKey, item.src)
            // whole files only for the very next one, so little data is wasted
            else if (i == from + 1 && url.startsWith("http") && ".m3u8" !in url && fetching.add(url)) {
                try { localCopy(item.src, true) } finally { fetching.remove(url) }
            }
        } else imageModel(item.src)?.let { coil.Coil.imageLoader(ctx).enqueue(coil.request.ImageRequest.Builder(ctx).data(it).build()) }
    }
}

/** Direct mp4 (or slideshow pictures) of a TikTok id, read from the public page's embedded JSON; null if blocked. */
/** The sign-in of the TikTok account's own page. */
private suspend fun tiktokCookie(): String = withContext(Dispatchers.Main) {
    app.booper.data.Store.accounts.value.firstOrNull { it.enabled && it.network == app.booper.data.Network.TIKTOK }?.let { a -> runCatching { Engine.cookies(a.id).getCookie("https://www.tiktok.com") }.getOrNull() }.orEmpty()
}

private fun tiktokDirect(id: String, agent: String, signIn: String = ""): TT? = runCatching {
    val cn = URL("https://www.tiktok.com/@_/video/$id").openConnection() as HttpURLConnection
    cn.setRequestProperty("User-Agent", agent); if (signIn.isNotBlank()) cn.setRequestProperty("Cookie", signIn); cn.connectTimeout = 9000; cn.readTimeout = 12000; cn.instanceFollowRedirects = true
    val html = cn.inputStream.bufferedReader().readText()
    val cookies = (cn.headerFields["Set-Cookie"] ?: emptyList()).map { it.substringBefore(';') }.let { new ->
        val names = new.map { it.substringBefore('=') }.toSet()
        (signIn.split(';').map { it.trim() }.filter { it.isNotBlank() && it.substringBefore('=') !in names } + new).joinToString("; ")
    }
    val json = Regex("""<script[^>]*id="__UNIVERSAL_DATA_FOR_REHYDRATION__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1) ?: return null
    val scope = org.json.JSONObject(json).optJSONObject("__DEFAULT_SCOPE__") ?: return null
    val detail = scope.optJSONObject("webapp.reflow.video.detail") ?: scope.optJSONObject("webapp.video-detail")
    val item = detail?.optJSONObject("itemInfo")?.optJSONObject("itemStruct") ?: return null
    val imgs = item.optJSONObject("imagePost")?.optJSONArray("images")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optJSONObject("imageURL")?.optJSONArray("urlList")?.optString(0)?.takeIf { u -> u.isNotBlank() } } }.orEmpty()
    if (imgs.isNotEmpty()) return TT("", cookies, imgs)
    val v = item.optJSONObject("video") ?: return null
    val url = v.optString("playAddr").ifBlank { v.optJSONArray("bitrateInfo")?.optJSONObject(0)?.optJSONObject("PlayAddr")?.optJSONArray("UrlList")?.optString(0).orEmpty() }
    if (url.isBlank()) null else TT(url, cookies, emptyList(), agent)
}.getOrNull()

/** Turns the video of a TikTok page into the whole screen and keeps it playing or paused. */
private fun ttStage(playing: Boolean, speed: Float) = """(function(){var v=document.querySelector('video');if(!v)return '';
v.style.cssText='position:fixed;left:0;top:0;width:100vw;height:100vh;object-fit:contain;background:#000;z-index:2147483647';
var p=v.parentElement;while(p){p.style.transform='none';p.style.filter='none';p.style.zIndex='2147483647';p=p.parentElement;}
v.muted=${Volume.now == 0f};v.volume=${Volume.now};v.loop=true;v.playbackRate=$speed;if($playing){v.play().catch(function(){})}else{v.pause()};return 'ok'})()"""

/** The real video page in a hidden WebView: a browser gets the file where a plain request is refused. */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
private suspend fun tiktokWeb(id: String): TT? = withContext(Dispatchers.Main) {
    val w = android.webkit.WebView(app.booper.engine.Engine.appContext())
    try {
        w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true; w.settings.userAgentString = TT_UA
        val client = WebOnlyClient(); w.webViewClient = client
        w.loadUrl("https://www.tiktok.com/@_/video/$id")
        var found: TT? = null
        var tries = 0
        while (found == null && tries++ < 30) {
            delay(500)
            val raw = kotlinx.coroutines.CompletableDeferred<String>()
            w.evaluateJavascript("""(function(){try{var s=JSON.parse(document.getElementById('__UNIVERSAL_DATA_FOR_REHYDRATION__').textContent).__DEFAULT_SCOPE__;
var d=s['webapp.reflow.video.detail']||s['webapp.video-detail'];var it=d.itemInfo.itemStruct;
if(it.imagePost)return JSON.stringify({images:it.imagePost.images.map(function(i){return i.imageURL.urlList[0]})});}catch(e){}
var v=document.querySelector('video');var u=v&&(v.currentSrc||v.src)||'';return /^https:/.test(u)?JSON.stringify({url:u}):''})()""") { raw.complete(it) }
            val text = runCatching { org.json.JSONTokener(kotlinx.coroutines.withTimeout(3000) { raw.await() }).nextValue() as? String }.getOrNull().orEmpty()
            // the video itself is not loaded here; where the page does not name it, what it asked for does
            val asked = client.film?.takeIf { tries > 3 && "mime_type=audio" !in it }
            if (text.isBlank() && asked == null) continue
            val o = if (text.isBlank()) org.json.JSONObject().put("url", asked) else org.json.JSONObject(text)
            val url = o.optString("url")
            val cookies = android.webkit.CookieManager.getInstance().let { c -> listOfNotNull(c.getCookie("https://www.tiktok.com"), url.takeIf { it.isNotBlank() }?.let { c.getCookie(it) }).distinct().joinToString("; ") }
            val imgs = o.optJSONArray("images")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
            found = TT(url, cookies, imgs)
        }
        found
    } finally { w.destroy() }
}

class VideoState {
    var pos by mutableIntStateOf(0)
    var dur by mutableIntStateOf(0)
    var player: MediaPlayer? = null
    fun seek(ms: Int) { pos = ms; runCatching { player?.seekTo(ms.toLong(), MediaPlayer.SEEK_CLOSEST) } }
}

/** Video that fills as much of the space as its shape allows, with pause and speed control. */
@Composable
fun VideoPlayer(url: String, headers: Map<String, String>, playing: Boolean, speed: Float, state: VideoState, modifier: Modifier = Modifier, onError: () -> Unit = {}, source: (() -> android.media.MediaDataSource)? = null, onEnd: () -> Unit = {}) {
    var ratio by remember(url) { mutableFloatStateOf(9f / 16f) }
    var ready by remember(url) { mutableStateOf(false) }
    val end by rememberUpdatedState(onEnd)
    val fail by rememberUpdatedState(onError)
    Box(modifier, contentAlignment = Alignment.Center) {
        androidx.compose.runtime.key(url) {
            AndroidView(factory = { c ->
                TextureView(c).also { tv ->
                    var mine: MediaPlayer? = null
                    var feed: android.media.MediaDataSource? = null
                    tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            runCatching {
                                val p = MediaPlayer()
                                mine = p; state.player = p
                                p.setSurface(Surface(st))
                                if (source != null) p.setDataSource(source().also { feed = it }) else if (url.startsWith("http")) p.setDataSource(c, Uri.parse(url), headers) else p.setDataSource(url)
                                p.setOnVideoSizeChangedListener { _, vw, vh -> if (vw > 0 && vh > 0) ratio = vw.toFloat() / vh }
                                p.setOnPreparedListener { runCatching { it.setVolume(Volume.now, Volume.now) }; state.dur = it.duration.coerceAtLeast(0); ready = true }
                                p.setOnCompletionListener { end() }
                                p.setOnErrorListener { _, _, _ -> fail(); true }
                                p.prepareAsync()
                            }.onFailure { fail() }
                        }
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { if (state.player === mine) state.player = null; runCatching { feed?.close() }; runCatching { mine?.release() }; return true }
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                    }
                }
            }, modifier = Modifier.aspectRatio(ratio))
        }
        if (!ready) CircularProgressIndicator(color = Color.White)
    }
    val loud = Volume.now
    LaunchedEffect(ready, loud) { if (ready) runCatching { state.player?.setVolume(loud, loud) } }
    LaunchedEffect(ready, playing, speed) {
        if (!ready) return@LaunchedEffect
        val p = state.player ?: return@LaunchedEffect
        runCatching {
            if (playing) { p.playbackParams = p.playbackParams.setSpeed(speed); if (!p.isPlaying) p.start() }
            else if (p.isPlaying) p.pause()
        }
    }
    LaunchedEffect(ready) { while (ready) { runCatching { state.player?.let { if (it.isPlaying) state.pos = it.currentPosition } }; delay(200) } }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(items: List<GalleryItem>, start: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(start.coerceIn(0, items.size - 1)) { items.size }
    var controls by remember { mutableStateOf(true) }
    var comments by remember { mutableStateOf(false) }
    // every picture has a zoom of its own: with one for all, a pinch right after a swipe went to the picture before
    val zooms = remember { HashMap<Int, ZoomState>() }
    fun zoomOf(p: Int) = zooms.getOrPut(p) { ZoomState(scope) }
    val shown = zoomOf(pager.currentPage)
    val whole by remember(shown) { androidx.compose.runtime.derivedStateOf { shown.zoom <= 1.01f } }
    var dragY by remember { mutableFloatStateOf(0f) }
    // the page going back to its place
    var back by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun rise() { back = scope.launch { androidx.compose.animation.core.animate(dragY, 0f) { v, _ -> dragY = v } } }
    var paused by remember { mutableStateOf(false) }
    var fast by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    val video = remember { VideoState() }
    val mv by Engine.mediaVersion.collectAsState()
    val item = items.getOrNull(pager.currentPage) ?: return
    LaunchedEffect(pager.settledPage) { preload(ctx, items, pager.settledPage) }
    // a pinch while the pages still slide stops them between two pictures: they go on to the nearer one
    LaunchedEffect(pager) { androidx.compose.runtime.snapshotFlow { !pager.isScrollInProgress && kotlin.math.abs(pager.currentPageOffsetFraction) > 0.001f }.collectLatest { if (it) { delay(150); pager.animateScrollToPage(pager.currentPage) } } }
    LaunchedEffect(pager.settledPage) { zooms.forEach { (p, z) -> if (p != pager.settledPage) z.reset() }; paused = false; video.pos = 0; video.dur = 0 }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize().graphicsLayer { translationY = dragY; alpha = 1f - (dragY / 1200f).coerceIn(0f, 0.6f) },
            userScrollEnabled = whole, beyondViewportPageCount = 1) { page ->
            val it0 = items[page]
            val current = page == pager.settledPage
            val zs = zoomOf(page)
            Box(Modifier.fillMaxSize()
                .zoomGestures(zs, page)
                .pointerInput(page) {
                    detectVerticalDragGestures(onDragStart = { back?.cancel() }, onDragEnd = { if (dragY > 260f) Nav.pop() else rise() }, onDragCancel = { rise() }) { _, d -> if (zs.zoom <= 1.01f) dragY = (dragY + d).coerceAtLeast(0f) }
                }
                .pointerInput(page) {
                    detectTapGestures(
                        onTap = { controls = !controls },
                        onDoubleTap = { at -> zs.flip(at, size.width, size.height) },
                        onLongPress = { if (it0.video) fast = true },
                        onPress = { tryAwaitRelease(); fast = false })
                }, contentAlignment = Alignment.Center) {
                val zm = Modifier.fillMaxSize().zoomed(zs)
                // older messages may only hold a dead address: the link written in the message still names the video
                val tt = tiktokId.find(it0.src)?.groupValues?.get(1)
                    ?: it0.msg?.text?.takeIf { _ -> it0.video }?.let { t -> Regex("tiktok\\.com/\\S*?/video/(\\d+)").find(t)?.groupValues?.get(1) }
                when {
                    tt != null -> TikTokPage(tt, it0.src, current, !paused, if (fast) 2f else 1f, video, zm)
                    !it0.video -> {
                        val model = imageModel(it0.src)
                        // a preview shows at once, the real picture takes its place when it is here
                        val low = remember(it0.src, mv) { Engine.isPreview(it0.src) }
                        if (low && current) LaunchedEffect(it0.src) { Native.downloadMedia(Ui.chatKey, it0.src) }
                        if (model != null && mv >= 0) {
                            androidx.compose.runtime.key(low) { RetryImage(model, zm) }
                            if (low) CircularProgressIndicator(color = Color.White)
                        }
                        else { LaunchedEffect(it0.src) { Native.downloadMedia(Ui.chatKey, it0.src) }; CircularProgressIndicator(color = Color.White) }
                    }
                    else -> {
                        val url = if (mv >= 0) videoUrl(it0.src)?.let { u -> remember(u, current) { fetchedVideo(u)?.absolutePath ?: u } } else null
                        // a video that does not start is tried twice more before it is given up
                        var tries by remember(url) { mutableStateOf(0) }
                        var dead by remember(url) { mutableStateOf(false) }
                        if (current && url != null && !dead) androidx.compose.runtime.key(tries) {
                            // where the list with the sound does not play, the picture alone is better than nothing
                            VideoPlayer(if (tries == 0) withSound(url) else url, emptyMap(), !paused, if (fast) 2f else 1f, video, zm,
                                onError = { if (tries < 2) tries++ else dead = true }, onEnd = { video.seek(0); paused = true; controls = true })
                        }
                        else if (current && dead) LoadFailed(L("Could not play video")) { tries = 0; dead = false }
                        else {
                            imageModel(it0.src)?.let { m -> RetryImage(m, zm) }
                            if (current) { LaunchedEffect(it0.src) { Native.downloadMedia(Ui.chatKey, it0.src) }; CircularProgressIndicator(color = Color.White) }
                        }
                    }
                }
            }
        }
        if (fast) Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("2x", color = Color.White, fontSize = 14.sp); Spacer(Modifier.width(4.dp)); Icon(Icons.Filled.FastForward, null, Modifier.size(18.dp), tint = Color.White)
        }
        // a tap hides every control, for clean screenshots and recordings
        if (controls) {
            val round = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ Nav.pop() }, round) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = Color.White) }
                Spacer(Modifier.weight(1f))
                if (items.size > 1) Text("${pager.currentPage + 1} / ${items.size}", color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                if ("reddit.com/r/" in item.link) {
                    IconButton({ comments = true }, round) { Icon(Icons.Outlined.ModeComment, L("Comments"), tint = Color.White) }
                    Spacer(Modifier.size(8.dp))
                }
                if (item.video) { VolumeButton(round); Spacer(Modifier.size(8.dp)) }
                IconButton({ sharing = true }, round) { Icon(Icons.Outlined.Share, L("Share"), tint = Color.White) }
                Spacer(Modifier.size(8.dp))
                IconButton({ feedScope.launch { downloadMedia(ctx, item) } }, round) { Icon(Icons.Outlined.Download, L("Download"), tint = Color.White) }
            }
            if (item.video && video.dur > 0) {
                IconButton({ paused = !paused }, Modifier.align(Alignment.Center).size(68.dp).then(round)) {
                    Icon(if (paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, null, tint = Color.White, modifier = Modifier.size(40.dp))
                }
                fun tm(ms: Int) = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 104.dp)) {
                    Slider(video.pos.toFloat(), { video.seek(it.toInt()) }, valueRange = 0f..video.dur.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0x66FFFFFF)))
                    Row(Modifier.fillMaxWidth()) {
                        Text(tm(video.pos), color = Color.White, fontSize = 13.sp); Spacer(Modifier.weight(1f)); Text(tm(video.dur), color = Color.White, fontSize = 13.sp)
                    }
                }
            }
            item.msg?.let { m ->
                IconButton({ Ui.replyTo = m; Nav.pop() }, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = 30.dp).size(54.dp).then(round)) {
                    Icon(Icons.AutoMirrored.Outlined.Reply, L("Reply"), tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
    if (sharing) ShareMediaDialog(item) { sharing = false }
    if (comments) RedditComments(item.link) { comments = false }
}

private fun androidx.compose.ui.input.pointer.PointerInputChange.positionChanged() = position != previousPosition

/** A picture that is asked for again by itself when it does not come, and says so instead of staying black. */
@Composable
private fun RetryImage(model: Any, modifier: Modifier) {
    var tries by remember(model) { mutableStateOf(0) }
    var failed by remember(model) { mutableStateOf(false) }
    var shown by remember(model) { mutableStateOf(false) }
    LaunchedEffect(model, failed) { if (failed && tries < 3) { delay(900L * (tries + 1)); failed = false; tries++ } }
    // addresses copied out of a page may still carry "&amp;"; Reddit's preview host refuses some, the original then works
    val data: Any = if (model is String) model.replace("&amp;", "&").let { u ->
        if (tries >= 2 && "://preview.redd.it/" in u) u.substringBefore('?').replace("://preview.redd.it/", "://i.redd.it/") else u
    } else model
    val ctx = LocalContext.current
    Box(contentAlignment = Alignment.Center) {
        androidx.compose.runtime.key(tries) {
            val request = coil.request.ImageRequest.Builder(ctx).data(data).apply { if (tries > 0) { addHeader("Accept", "image/*"); memoryCachePolicy(coil.request.CachePolicy.WRITE_ONLY); diskCachePolicy(coil.request.CachePolicy.WRITE_ONLY) } }.build()
            AsyncImage(request, null, modifier, contentScale = ContentScale.Fit, onSuccess = { shown = true }, onError = { failed = true })
        }
        if (failed && tries >= 3) LoadFailed(L("Could not load")) { tries = 0; failed = false }
        else if (!shown) CircularProgressIndicator(color = Color.White)
    }
}

@Composable
private fun LoadFailed(what: String, again: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(what, color = Color(0xFF9A9A9E), fontSize = 14.sp)
    Text(L("Try again"), Modifier.clip(CircleShape).clickable(onClick = again).padding(horizontal = 18.dp, vertical = 10.dp), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TikTokPage(id: String, src: String, current: Boolean, playing: Boolean, speed: Float, video: VideoState, modifier: Modifier) {
    var direct by remember(id) { mutableStateOf<TT?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    // the page's own address of the video is tried once, so that it is kept and not streamed anew with every round
    var byPage by remember(id) { mutableStateOf(false) }
    // pages next to the current one are composed too: only the shown video may open the fallback page
    val local = remember(id, current) { ttFile(id).takeIf { it.exists() } }
    LaunchedEffect(id) { if (local == null) { direct = tiktokResolve(id) ?: run { delay(1500); tiktokResolve(id) }; if (direct == null) failed = true } }
    val d = direct
    when {
        current && local != null -> {
            // watched just now: it is the last one to be cleared
            LaunchedEffect(id) { withContext(Dispatchers.IO) { local.setLastModified(System.currentTimeMillis()) } }
            VideoPlayer(local.path, emptyMap(), playing, speed, video, modifier, onEnd = { video.seek(0); video.player?.start() })
        }
        !current -> imageModel(src)?.let { AsyncImage(it, null, modifier, contentScale = ContentScale.Fit) }
        failed -> {
            // last resort: the video page itself, shown through a black cover until its video is found, so the website never shows
            var ready by remember(id) { mutableStateOf(false) }
            var late by remember(id) { mutableStateOf(false) }
            LaunchedEffect(id) { delay(15000); late = true }
            val ctx = LocalContext.current
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(factory = { c ->
                    android.webkit.WebView(c).also { w ->
                        w.settings.javaScriptEnabled = true; w.settings.domStorageEnabled = true; w.settings.mediaPlaybackRequiresUserGesture = false
                        w.settings.userAgentString = TT_UA
                        w.setBackgroundColor(android.graphics.Color.BLACK)
                        w.webViewClient = TtClient()
                        w.webChromeClient = android.webkit.WebChromeClient()
                        w.loadUrl("https://www.tiktok.com/@_/video/$id")
                        val tick = object : Runnable { override fun run() { val t = w.tag as? String ?: return; w.evaluateJavascript(t) { r -> if (r != null && r.contains("ok")) ready = true }
                            if (!byPage) w.evaluateJavascript("(function(){var v=document.querySelector('video');return v&&(v.currentSrc||v.src)||''})()") { r ->
                                val u = runCatching { org.json.JSONTokener(r).nextValue() as? String }.getOrNull().orEmpty()
                                if (u.startsWith("https:") && !byPage) {
                                    byPage = true
                                    val c = android.webkit.CookieManager.getInstance()
                                    direct = TT(u, listOfNotNull(c.getCookie("https://www.tiktok.com"), c.getCookie(u)).distinct().joinToString("; "), emptyList()); failed = false
                                }
                            }
                            w.postDelayed(this, 700) } }
                        w.tag = ttStage(true, 1f); w.postDelayed(tick, 700)
                    }
                }, update = { it.tag = ttStage(playing, speed) }, onRelease = { it.tag = null; it.destroy() }, modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 60.dp, bottom = 90.dp))
                if (!ready) Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (!late) { CircularProgressIndicator(color = Color.White); Text(L("Loading video…"), color = Color.White, modifier = Modifier.padding(top = 14.dp)) }
                        else {
                            Text(L("Could not play video"), color = Color.White, fontSize = 16.sp)
                            androidx.compose.material3.TextButton({ runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.tiktok.com/@_/video/$id"))) } }) {
                                Text(L("Open in browser"), color = Color.White)
                            }
                        }
                    }
                }
            }
        }
        d == null -> CircularProgressIndicator(color = Color.White)
        d.images.isNotEmpty() -> {
            val pg = rememberPagerState { d.images.size }
            HorizontalPager(pg, modifier) { i -> AsyncImage(d.images[i], null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        }
        else -> VideoPlayer("tt:$id", emptyMap(), playing, speed, video, modifier, source = { TtSource(ttLoad(id, d)) },
            onError = { ttReady.remove(id); failed = true }, onEnd = { video.seek(0); video.player?.start() })
    }
}

internal fun tiktokNo(src: String) = tiktokId.find(src)?.groupValues?.get(1)
/** The address of a video that was read elsewhere, with the sign-in it belongs to. */
internal fun ttSeed(id: String, url: String, cookies: String, agent: String) { if (url.startsWith("https")) ttReady[id] = (System.currentTimeMillis() + 50 * 60_000L) to TT(url, cookies, emptyList(), agent) }
/** A TikTok story: the video alone, the viewer around it does the rest. */
@Composable
internal fun TtStory(id: String, playing: Boolean, video: VideoState, modifier: Modifier, onEnd: () -> Unit) {
    val local = remember(id) { ttFile(id).takeIf { it.exists() } }
    var direct by remember(id) { mutableStateOf<TT?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) { if (local == null) { direct = tiktokResolve(id); failed = direct?.url.isNullOrBlank() } }
    val d = direct
    if (local != null) VideoPlayer(local.path, emptyMap(), playing, 1f, video, modifier, onEnd = onEnd)
    else if (failed) Text(L("Could not play video"), color = Color.White)
    else if (d == null) CircularProgressIndicator(color = Color.White)
    else VideoPlayer("tt:$id", emptyMap(), playing, 1f, video, modifier, source = { TtSource(ttLoad(id, d)) }, onError = { ttReady.remove(id); failed = true }, onEnd = onEnd)
}

/** A local file with the item's content, downloading it first if it only exists online. */
private suspend fun localCopy(src: String, video: Boolean): File? = withContext(Dispatchers.IO) {
    runCatching {
        val url = if (video) videoUrl(src) else src.substringBefore("#v=")
        val tt = tiktokId.find(src)?.groupValues?.get(1)
        if (url != null && url.startsWith("/")) return@runCatching File(url)
        if (!video && url!!.startsWith("bm:")) {
            // only the preview is here: load the real picture first
            if (Engine.fullFile(url) == null) { Native.downloadMedia(Ui.chatKey, url); var n = 0; while (Engine.fullFile(url) == null && n++ < 60) delay(500) }
            return@runCatching Engine.fullFile(url)!!
        }
        if (!video) Engine.mediaFile(url!!)?.let { return@runCatching it }
        if (tt != null && ttFile(tt).exists()) return@runCatching ttFile(tt)
        val direct = tt?.let { tiktokResolve(it) }
        if (tt != null && direct != null && direct.url.isNotBlank()) {
            val l = ttLoad(tt, direct)
            while (!l.done && !l.failed) delay(200)
            return@runCatching l.file.takeIf { it.exists() }!!
        }
        val from = if (tt != null) (direct?.url?.takeIf { it.isNotBlank() } ?: direct?.images?.firstOrNull())!! else url!!
        // a list of pieces is no file that could be kept
        if (".m3u8" in from) return@runCatching null
        if (video && redditClip(from) != null) runCatching { redditWhole(from) }.getOrNull()?.let { return@runCatching it }
        val f = File(Engine.mediaDir(), Engine.hash(from) + if (video) ".mp4" else ".jpg")
        if (!f.exists()) {
            val cn = URL(from).openConnection() as HttpURLConnection
            if ("pximg.net/" in from) cn.setRequestProperty("Referer", "https://www.pixiv.net/")
            if (direct != null) { cn.setRequestProperty("Cookie", direct.cookies); cn.setRequestProperty("Referer", "https://www.tiktok.com/"); cn.setRequestProperty("User-Agent", direct.agent) }
            val tmp = File(f.path + ".part")
            cn.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            tmp.renameTo(f)
        }
        f
    }.getOrNull()
}

private suspend fun downloadMedia(ctx: Context, item: GalleryItem) {
    val ok = saveItem(ctx, item)
    Toast.makeText(ctx, if (ok) L("Saved to gallery") else L("Could not save"), Toast.LENGTH_SHORT).show()
}

/** Saves one photo or video to the gallery, fetching it first if needed. */
suspend fun saveItem(ctx: Context, item: GalleryItem): Boolean {
    val video = item.video || tiktokId.containsMatchIn(item.src)
    val f = localCopy(item.src, video)
    val ok = f != null && withContext(Dispatchers.IO) {
        val head = f.inputStream().use { i -> ByteArray(12).also { i.read(it) } }
        val (mime, ext) = when {
            String(head, 4, 4) == "ftyp" -> "video/mp4" to "mp4"
            head[0] == 0x89.toByte() -> "image/png" to "png"
            String(head, 0, 4) == "RIFF" -> "image/webp" to "webp"
            String(head, 0, 3) == "GIF" -> "image/gif" to "gif"
            else -> "image/jpeg" to "jpg"
        }
        saveFile(ctx, f, "Booper_${System.currentTimeMillis()}.$ext", mime)
    }
    return ok
}

fun mimeOf(name: String): String = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

/** Copies a file into the public Pictures / Movies / Download folders. */
fun saveFile(ctx: Context, f: File, name: String, mime: String = mimeOf(name)): Boolean = runCatching {
    val image = mime.startsWith("image/"); val vid = mime.startsWith("video/")
    val dir = if (image) Environment.DIRECTORY_PICTURES else if (vid) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_DOWNLOADS
    // files sorted into folders by their kind, when that is switched on
    val folder = if (app.booper.data.Extra.flag("fileFolders") && !image && !vid) "Booper/" + when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "PDF"; "doc", "docx", "txt", "odt", "rtf", "epub" -> "Documents"; "xls", "xlsx", "csv", "ods" -> "Tables"
        "ppt", "pptx" -> "Slides"; "zip", "rar", "7z", "tar", "gz" -> "Archives"; "mp3", "m4a", "ogg", "opus", "wav", "flac" -> "Audio"; "apk" -> "Apps"; else -> "Other"
    } else "Booper"
    if (Build.VERSION.SDK_INT >= 29) {
        val base = if (image) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else if (vid) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$dir/$folder")
        }
        val uri = ctx.contentResolver.insert(base, cv)!!
        ctx.contentResolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
    } else {
        @Suppress("DEPRECATION") val d = File(Environment.getExternalStoragePublicDirectory(dir), folder).apply { mkdirs() }
        f.copyTo(File(d, name), overwrite = true)
    }
    true
}.getOrDefault(false)

/** Send a photo, video, post or story to a chat in Booper, or hand it to another app. */
@Composable
fun ShareMediaDialog(item: GalleryItem, onDismiss: () -> Unit) = ShareMediaDialog(listOf(item), onDismiss)

@Composable
fun ShareMediaDialog(items: List<GalleryItem>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun go(inside: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            val link = items.singleOrNull()?.link.orEmpty()
            val uris = if (link.isNotBlank()) emptyList() else items.mapNotNull { localCopy(it.src, it.video) }.map { FileProvider.getUriForFile(ctx, "app.booper.files", it) }
            if (link.isBlank() && uris.isEmpty()) { Toast.makeText(ctx, L("Failed"), Toast.LENGTH_SHORT).show(); onDismiss(); return@launch }
            if (inside) { Ui.share = ShareData(link, uris); onDismiss(); Nav.home(); Nav.push(Screen.ShareTo) }
            else {
                val i = Intent(if (uris.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND)
                if (uris.isEmpty()) i.setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
                else {
                    i.setType(if (items.all { it.video }) "video/*" else if (items.none { it.video }) "image/*" else "*/*")
                    if (uris.size > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)) else i.putExtra(Intent.EXTRA_STREAM, uris[0])
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    i.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
                }
                ctx.startActivity(Intent.createChooser(i, null)); onDismiss()
            }
        }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(L("Share")) },
        text = { if (busy) CircularProgressIndicator() },
        confirmButton = { if (!Nav.inBubble) TextButton({ go(true) }) { Text(L("Send in Booper")) } },
        dismissButton = { TextButton({ go(false) }) { Text(L("Other apps")) } })
}

/** Plain text files open inside Booper. */
@Composable
fun TextFileScreen(path: String, name: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(path) {
        lines = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(path)
                val bytes = f.inputStream().use { i -> val b = ByteArray(minOf(f.length(), 512 * 1024L).toInt()); var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }; b.copyOf(n) }
                // Turkish text files from Windows are usually not UTF-8
                var t = String(bytes, Charsets.UTF_8)
                if (t.count { it == '\uFFFD' } > 2) t = String(bytes, charset("windows-1254"))
                t.lines().chunked(60).map { it.joinToString("\n") }
            }.getOrDefault(listOf(L("Failed")))
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(name, Modifier.weight(1f), fontSize = 18.sp, maxLines = 1)
            IconButton({ scope.launch { val ok = withContext(Dispatchers.IO) { saveFile(ctx, File(path), name, "text/plain") }; Toast.makeText(ctx, if (ok) L("Saved to Downloads") else L("Could not save"), Toast.LENGTH_SHORT).show() } }) { Icon(Icons.Outlined.Download, L("Download")) }
        }
        PinchText(Modifier.weight(1f)) { SelectionContainer {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
                val l = lines.orEmpty()
                items(l.size) { i -> Text(l[i], Modifier.fillMaxWidth().padding(horizontal = 16.dp), fontSize = 14.sp) }
            }
        } }
        Spacer(Modifier.navigationBarsPadding())
    }
}

/** "Download" from a message's menu: waits for the file if it still has to be fetched, then saves it. */
/** The full file of an attachment, downloaded first if it is not here yet. */
internal suspend fun messageFile(key: String, md: app.booper.data.Media): File? {
    val video = md.type == "video"
    if (md.src.startsWith("http") || "#v=" in md.src) return localCopy(md.src, video)
    val src = if (video) md.src.replace(".thumb.jpg", ".mp4") else md.src
    if (Engine.fullFile(src) == null) Native.downloadMedia(key, src)
    var got = Engine.fullFile(src)
    var tries = 0
    while (got == null && tries++ < 360) { delay(500); got = Engine.fullFile(src) }
    return got
}

/** Hands the attachments themselves to another app. */
suspend fun shareMessageMedia(ctx: Context, key: String, msg: Message) {
    val files = msg.media.mapNotNull { messageFile(key, it) }
    if (files.isEmpty()) { Toast.makeText(ctx, L("Download failed"), Toast.LENGTH_SHORT).show(); return }
    val uris = ArrayList(files.map { FileProvider.getUriForFile(ctx, "app.booper.files", it) })
    val mime = when (msg.media.map { it.type }.distinct().singleOrNull()) { "image", "sticker" -> "image/*"; "video" -> "video/*"; "audio" -> "audio/*"; else -> "*/*" }
    val i = Intent(if (uris.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    if (uris.size > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) else i.putExtra(Intent.EXTRA_STREAM, uris[0])
    i.clipData = android.content.ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } }
    ctx.startActivity(Intent.createChooser(i, null))
}

suspend fun saveMessageMedia(ctx: Context, key: String, msg: Message) {
    var saved = 0
    for (md in msg.media) {
        val f = messageFile(key, md) ?: continue
        val named = if (md.type == "file") md.dur.substringBefore('|').ifBlank { "file" } else null
        val ext = when (md.type) { "video" -> "mp4"; "audio" -> "ogg"; "sticker" -> "webp"; else -> "jpg" }
        val name = named ?: "Booper_${System.currentTimeMillis()}.$ext"
        if (withContext(Dispatchers.IO) { saveFile(ctx, f, name, mimeOf(name)) }) saved++
    }
    Toast.makeText(ctx, if (saved > 0) L("Saved") else L("Could not save"), Toast.LENGTH_SHORT).show()
}

/** TikTok pages try to hand over to the TikTok app (snssdk…://); keep everything inside the page instead of showing an error. */
private class WebOnlyClient : app.booper.engine.UnseenClient() {
    override fun shouldOverrideUrlLoading(view: android.webkit.WebView, request: android.webkit.WebResourceRequest): Boolean =
        request.url.scheme?.lowercase() !in listOf("http", "https", "about", "data", "blob")
}

/** Fallback TikTok page: stays on the video page, never hands over to an app, and shows white-on-black text if loading fails. */
private class TtClient : app.booper.engine.QuietClient() {
    override fun shouldOverrideUrlLoading(view: android.webkit.WebView, request: android.webkit.WebResourceRequest): Boolean {
        val u = request.url
        if (u.scheme?.lowercase() !in listOf("http", "https")) return true
        return request.isForMainFrame && !(u.path.orEmpty().contains("/video/") || u.path.orEmpty().contains("/photo/"))
    }
}
