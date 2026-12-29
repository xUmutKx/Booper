package app.booper.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.data.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

private val pageExts = setOf("mht", "mhtml", "html", "htm", "xhtml", "svg")
private val pictureExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic")
private fun ext(name: String) = name.substringAfterLast('.', "").lowercase()

/** Saved pages, PDFs, pictures and archives have a viewer of their own here. */
internal fun ownViewer(name: String) = ext(name).let { it in pageExts || it in pictureExts || it == "pdf" || it == "zip" }

/** 1 PDF, 2 documents, 3 tables, 4 archives, 6 saved web pages, 7 pictures and videos, 5 anything else. */
private fun kindOf(name: String) = ext(name).let { if (it in pageExts) 6 else if (it in pictureExts || it in setOf("mp4", "mkv", "mov", "webm")) 7 else fileKind(name) }
private fun iconOf(name: String) = when (kindOf(name)) { 1 -> Icons.Outlined.PictureAsPdf; 3 -> Icons.Outlined.TableChart; 4 -> Icons.Outlined.FolderZip; 6 -> Icons.Outlined.Language; 7 -> Icons.Outlined.Image; else -> Icons.Outlined.Description }

/** Copies for the viewer; what is older than a day goes. */
private fun openDir(ctx: Context): File = File(ctx.cacheDir, "media/open").apply { mkdirs(); listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 86_400_000L) it.deleteRecursively() } }
private fun safeName(n: String) = n.substringAfterLast('/').substringAfterLast('\\').replace(Regex("\\p{Cntrl}"), "_").trimStart('.').takeLast(80).ifBlank { "file" }
/** A place of its own for every copy, so that two files of one name do not meet. */
private fun slot(ctx: Context, name: String) = File(File(openDir(ctx), java.util.UUID.randomUUID().toString().take(8)).apply { mkdirs() }, safeName(name))

/** Files that came without a proper ending are known by how they begin. */
private fun trueName(f: File, name: String): String {
    if (ownViewer(name) || ext(name) in textExts) return name
    if (ext(name).let { it.isNotEmpty() && it !in setOf("bin", "file", "tmp") }) return name
    val b = ByteArray(1024); val n = runCatching { f.inputStream().use { it.read(b) } }.getOrDefault(0).coerceAtLeast(0)
    val t = String(b, 0, n, Charsets.ISO_8859_1)
    return name + when {
        t.startsWith("%PDF") -> ".pdf"
        t.startsWith("PK\u0003\u0004") -> ".zip"
        "MIME-Version:" in t && "multipart/related" in t -> ".mht"
        t.trimStart().let { it.startsWith("<!doctype html", true) || it.startsWith("<html", true) } -> ".html"
        else -> ""
    }
}

/** A file from the phone or from another app: copied, then shown. What Booper cannot show itself is offered to the chats. */
internal suspend fun openUri(ctx: Context, u: Uri, fromOutside: Boolean) {
    val got = withContext(Dispatchers.IO) { runCatching {
        val name = displayName(ctx, u); val f = slot(ctx, name)
        ctx.contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        val real = trueName(f, f.name)
        if (real == f.name) f else File(f.parentFile, real).also { f.renameTo(it) }
    }.getOrNull() }
    if (got == null) { Toast.makeText(ctx, L("This file could not be opened"), Toast.LENGTH_SHORT).show(); return }
    // sent here by another app: handing it out again would only go in a circle
    if (fromOutside && !ownViewer(got.name) && ext(got.name) !in textExts) { Ui.share = ShareData("", listOf(u)); Nav.push(Screen.ShareTo) } else openFile(ctx, got, got.name)
}

@Composable
fun FileViewScreen(path: String, name: String) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val f = remember(path) { File(path) }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            Text(name, Modifier.weight(1f), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton({ openOutside(ctx, f, name) }) { Icon(Icons.Outlined.OpenInNew, L("Open in another app")) }
            IconButton({ feedScope.launch { val ok = withContext(Dispatchers.IO) { saveToDownloads(ctx, f, name) }; Toast.makeText(ctx, if (ok) L("Saved to Download") else L("Couldn't save"), Toast.LENGTH_SHORT).show() } }) { Icon(Icons.Outlined.Download, L("Download")) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (ext(name)) { "pdf" -> PdfPages(f); "zip" -> ZipList(f); in pictureExts -> Picture(f); else -> SavedPage(f, name) }
        }
    }
}

@Composable
private fun Sorry(t: String) = Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) { Text(t, color = Color(0xFF9A9A9E), fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
@Composable
private fun Turning() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 2.dp) }

/** A saved page as it was saved: nothing in it runs and nothing is fetched from the internet. */
@Composable
private fun SavedPage(f: File, name: String) {
    val ctx = LocalContext.current
    // the kind of page is read from the ending, which files kept by a chat do not have
    val at by produceState<File?>(null, f) { value = withContext(Dispatchers.IO) { runCatching { if (ext(f.name) == ext(name)) f else slot(ctx, name).also { f.copyTo(it, true) } }.getOrDefault(f) } }
    val page = at ?: return Turning()
    AndroidView(factory = { c -> android.webkit.WebView(c).apply {
        setBackgroundColor(android.graphics.Color.WHITE)
        settings.apply {
            javaScriptEnabled = false; blockNetworkLoads = true
            allowFileAccess = true; allowContentAccess = false
            builtInZoomControls = true; displayZoomControls = false; useWideViewPort = true; loadWithOverviewMode = true
        }
        webViewClient = object : android.webkit.WebViewClient() {
            override fun shouldOverrideUrlLoading(v: android.webkit.WebView, r: android.webkit.WebResourceRequest): Boolean {
                // only a tap leads out, and only to the web
                if (r.hasGesture() && r.url.scheme in setOf("http", "https")) runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, r.url)) }
                return true
            }
        }
        loadUrl(Uri.fromFile(page).toString())
    } }, onRelease = { it.destroy() }, modifier = Modifier.fillMaxSize())
}

/** One page at a time may be open in the phone's PDF reader. */
private class Pdf(f: File) {
    private val pfd = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
    private val r = try { android.graphics.pdf.PdfRenderer(pfd) } catch (e: Throwable) { pfd.close(); throw e }
    private val one = Mutex(); private var shut = false
    val count = r.pageCount
    /** Height by width of every page, so that the list knows its length. */
    val shape: List<Float> = (0 until count).map { i -> r.openPage(i).use { it.height.toFloat() / it.width.coerceAtLeast(1) } }
    suspend fun draw(i: Int, w: Int): ImageBitmap? = withContext(Dispatchers.IO) { one.withLock {
        if (shut) null else runCatching { r.openPage(i).use { p ->
            val b = android.graphics.Bitmap.createBitmap(w, (w * shape[i]).toInt().coerceIn(1, 6000), android.graphics.Bitmap.Config.ARGB_8888)
            b.eraseColor(android.graphics.Color.WHITE); p.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); b.asImageBitmap()
        } }.getOrNull()
    } }
    suspend fun close() = one.withLock { if (!shut) { shut = true; runCatching { r.close() }; runCatching { pfd.close() } } }
}

@Composable
private fun PdfPages(f: File) {
    var pdf by remember(f) { mutableStateOf<Pdf?>(null) }; var bad by remember(f) { mutableStateOf("") }
    LaunchedEffect(f) {
        runCatching { withContext(Dispatchers.IO) { Pdf(f) } }.onSuccess { pdf = it }
            .onFailure { if (it is CancellationException) throw it; bad = if (it is SecurityException) L("This PDF has a password. Open it in another app.") else L("This file could not be opened") }
    }
    DisposableEffect(f) { onDispose { pdf?.let { p -> kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { p.close() } } } }
    if (bad.isNotEmpty()) return Sorry(bad)
    val d = pdf ?: return Turning()
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableFloatStateOf(1f) }; var left by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val room = constraints.maxWidth.toFloat()
        val state = androidx.compose.foundation.lazy.rememberLazyListState()
        // drawn anew, and so sharp, once the fingers rest
        var px by remember { mutableIntStateOf(room.toInt().coerceIn(1, 2600)) }
        LaunchedEffect(zoom, room) { kotlinx.coroutines.delay(220); px = (room * zoom).toInt().coerceIn(1, 2600) }
        /** Zooms so that what lies at [at] stays there, and moves by [pan]. */
        fun turn(to: Float, at: Offset, pan: Offset) {
            val z = to.coerceIn(1f, 6f); val k = z / zoom
            left = ((left + at.x) * k - at.x - pan.x).coerceIn(0f, room * (z - 1f))
            val l = state.layoutInfo.visibleItemsInfo; val p = l.firstOrNull { at.y < it.offset + it.size } ?: l.lastOrNull()
            if (p != null) state.requestScrollToItem(p.index, ((at.y - p.offset) * k - at.y - pan.y).toInt())
            zoom = z
        }
        LazyColumn(Modifier.fillMaxSize().pointerInput(d) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false); var pinch = false
                do {
                    val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial); val down = ev.changes.count { it.pressed }
                    if (down >= 2) { pinch = true; val at = ev.calculateCentroid(useCurrent = false); if (at != Offset.Unspecified) turn(zoom * ev.calculateZoom(), at, ev.calculatePan()) }
                    // one finger goes up and down with the list, and sideways here
                    else if (!pinch && zoom > 1.01f) left = (left - ev.calculatePan().x).coerceIn(0f, room * (zoom - 1f))
                    if (pinch) ev.changes.forEach { it.consume() }
                } while (ev.changes.any { it.pressed })
            }
        }.pointerInput(d) { detectTapGestures(onDoubleTap = { at -> scope.launch { val z0 = zoom; val z1 = if (z0 > 1.05f) 1f else 2.4f; androidx.compose.animation.core.animate(z0, z1) { v, _ -> turn(v, at, Offset.Zero) } } }) }, state, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(d.count) { i ->
                val pic by produceState<ImageBitmap?>(null, i, px) { value = d.draw(i, px) ?: value }
                // a page wider than the screen: laid out whole, shown from [left] on
                Box(Modifier.layout { m, c ->
                    val w = (room * zoom).toInt().coerceAtLeast(1); val h = (w * d.shape[i].coerceIn(0.05f, 20f)).toInt().coerceAtLeast(1)
                    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(w, h)); layout(c.maxWidth, h) { p.place(-left.toInt(), 0) }
                }.background(Color.White)) { pic?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) } }
            }
        }
        val now by remember { derivedStateOf { state.firstVisibleItemIndex + 1 } }
        Text("$now / ${d.count}", Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xCC000000)).padding(horizontal = 12.dp, vertical = 5.dp), color = Color.White, fontSize = 13.sp)
    }
}

@Composable
private fun Picture(f: File) = ZoomPicture(f, rememberZoom())

private class Packed(val path: String, val size: Long)

/** What is inside an archive; a tap takes out that one file and opens it. */
@Composable
private fun ZipList(f: File) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val all by produceState<List<Packed>?>(null, f) { value = withContext(Dispatchers.IO) { runCatching { ZipFile(f).use { z -> z.entries().asSequence().filter { !it.isDirectory }.take(20_000).map { Packed(it.name, it.size) }.toList() } }.getOrDefault(emptyList()) } }
    var q by remember { mutableStateOf("") }; var kind by remember { mutableIntStateOf(0) }; var busy by remember { mutableStateOf("") }
    val l = all ?: return Turning()
    if (l.isEmpty()) return Sorry(L("This file could not be opened"))
    val shown = remember(l, q, kind) { l.filter { (kind == 0 || kindOf(it.path) == kind) && it.path.contains(q.trim(), true) } }
    Column {
        Narrow(q, { q = it }, kind, { kind = it }, remember(l) { l.map { kindOf(it.path) }.toSet() })
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown) { e -> FileRow(e.path.substringAfterLast('/'), listOf(e.path.substringBeforeLast('/', ""), if (e.size >= 0) bytes(e.size) else "").filter { it.isNotBlank() }.joinToString(" · "), busy == e.path) {
                if (busy.isEmpty()) { busy = e.path; scope.launch {
                    val out = withContext(Dispatchers.IO) { runCatching {
                        val o = slot(ctx, e.path)
                        ZipFile(f).use { z -> z.getInputStream(z.getEntry(e.path)).use { i -> o.outputStream().use { s ->
                            // an archive can claim to be small and unpack without end
                            val b = ByteArray(64 * 1024); var n = 0L
                            while (true) { val r = i.read(b); if (r < 0) break; n += r; if (n > 500L shl 20) error("too big"); s.write(b, 0, r) }
                        } } }
                        o
                    }.getOrNull() }
                    busy = ""
                    if (out != null) openFile(ctx, out, out.name) else Toast.makeText(ctx, L("This file could not be opened"), Toast.LENGTH_SHORT).show()
                } }
            } }
        }
    }
}

/** The search field and the kinds that occur. */
@Composable
private fun Narrow(q: String, onQ: (String) -> Unit, kind: Int, onKind: (Int) -> Unit, there: Set<Int>) {
    OutlinedTextField(q, onQ, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), placeholder = { Text(L("Search files")) }, singleLine = true, shape = RoundedCornerShape(24.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0 to L("All"), 1 to "PDF", 2 to L("Documents"), 3 to L("Tables"), 4 to L("Archives"), 6 to L("Web pages"), 7 to L("Media"), 5 to L("Other")).filter { it.first == 0 || it.first in there || it.first == kind }
            .forEach { (k, n) -> FilterChip(kind == k, { onKind(k) }, { Text(n, fontSize = 13.sp) }) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(name: String, about: String, busy: Boolean, long: (() -> Unit)? = null, click: () -> Unit) =
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = long, onClick = click).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp) else Icon(iconOf(name), null, Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (about.isNotBlank()) Text(about, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

/** One file of a chat ([chat], [src]) or of a mail ([mail]). */
private class FoundFile(val id: String, val name: String, val where: String, val ts: Long, val chat: String = "", val md: app.booper.data.Media? = null, val mail: MailFile? = null)

/** The file of a chat, fetched first when only its name is here. */
internal suspend fun openChatFile(ctx: Context, key: String, md: app.booper.data.Media) {
    val f = messageFile(key, md)
    if (f == null) Toast.makeText(ctx, L("Download failed"), Toast.LENGTH_SHORT).show() else openFile(ctx, f, md.dur.substringBefore('|').ifBlank { "file" })
}

/** Every file of every chat and of the mails read so far, and any file of the phone. */
@Composable
fun FilesScreen() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val msgs by Store.messages.collectAsState()
    var q by remember { mutableStateOf("") }; var kind by remember { mutableIntStateOf(0) }; var from by remember { mutableIntStateOf(0) }; var busy by remember { mutableStateOf("") }
    val mails by produceState<List<MailFile>>(emptyList()) { value = runCatching { MailBoxes.files() }.getOrDefault(emptyList()) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) scope.launch { openUri(ctx, u, false) } }
    val all by produceState<List<FoundFile>?>(null, msgs, mails) { value = withContext(Dispatchers.Default) {
        (msgs.entries.filter { e -> Store.meta(e.key).let { !it.locked && !it.hidden } }.flatMap { (k, l) ->
            val who = Store.chat(k)?.name().orEmpty()
            l.filter { !it.viewOnce && !it.deleted }.flatMap { m -> m.media.filter { it.type == "file" }.map { FoundFile("c$k${m.id}${it.src}", it.dur.substringBefore('|').ifBlank { "file" }, who, m.ts, k, it) } }
        } + mails.map { FoundFile("m${it.acc}${it.uid}${it.name}", it.name, it.from, it.date, mail = it) }).distinctBy { it.id }.sortedByDescending { it.ts }
    } }
    val l = all
    val shown = remember(l, q, kind, from) { l.orEmpty().filter { (kind == 0 || kindOf(it.name) == kind) && (from == 0 || (from == 2) == (it.mail != null)) && (it.name.contains(q.trim(), true) || it.where.contains(q.trim(), true)) } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            Text(L("Files"), Modifier.weight(1f), fontSize = 20.sp)
            TextButton({ runCatching { pick.launch(arrayOf("*/*")) } }) { Icon(Icons.Outlined.FolderOpen, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(L("From this phone")) }
        }
        Narrow(q, { q = it }, kind, { kind = it }, remember(l) { l.orEmpty().map { kindOf(it.name) }.toSet() })
        if (mails.isNotEmpty()) Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(L("Everywhere"), L("Chats"), L("Mail")).forEachIndexed { i, n -> FilterChip(from == i, { from = i }, { Text(n, fontSize = 13.sp) }) }
        }
        if (l == null) Turning() else if (shown.isEmpty()) Sorry(L("Nothing here")) else LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.id }) { h ->
                FileRow(h.name, listOf(h.where, if (h.ts > 0) stamp(h.ts) else "").filter { it.isNotBlank() }.joinToString(" · "), busy == h.id,
                    long = { h.mail?.let { Nav.push(Screen.MailView("INBOX", it.uid, it.from, it.subject, it.date, it.acc)) } ?: Nav.openChat(h.chat) }) {
                    if (busy.isEmpty()) { busy = h.id; scope.launch {
                        try {
                            if (h.md != null) openChatFile(ctx, h.chat, h.md) else h.mail?.let { m ->
                                val got = MailBoxes.body(m.acc, "INBOX", m.uid).files.firstOrNull { it.name == m.name } ?: error(L("The file could not be fetched"))
                                openFile(ctx, withContext(Dispatchers.IO) { MailBoxes.attachment(m.name).apply { writeBytes(got.bytes) } }, m.name)
                            }
                        } catch (e: CancellationException) { throw e } catch (e: Exception) { Toast.makeText(ctx, e.message ?: L("Did not work"), Toast.LENGTH_LONG).show() } finally { busy = "" }
                    } }
                }
            }
        }
    }
}
