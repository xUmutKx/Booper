package app.booper.ui

import android.net.Uri
import android.webkit.ValueCallback
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.booper.engine.Engine
import app.booper.engine.Notebook
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Grey = Color(0xFF8A8A8E)
private val Box1 = Color(0xFF121212)

@Composable
private fun Top(title: String, actions: @Composable () -> Unit = {}, back: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
    Text(title, Modifier.weight(1f).padding(start = 6.dp), color = Color.White, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    actions()
}

/** The files that are going up; leaving the screen does not stop them. */
@Composable
private fun Going(n: Notebook) = Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Box1).padding(horizontal = 16.dp, vertical = 12.dp)) {
    val p = n.progress
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (p >= 1f) L("Uploaded, Google is reading them…") else L("Uploading files…"), Modifier.weight(1f), color = Color.White, fontSize = 14.5.sp)
        if (p in 0f..0.999f) Text("${(p * 100).toInt()}%", color = Color.White, fontSize = 14.sp)
    }
    Text(n.files.joinToString(", "), Modifier.padding(top = 2.dp), color = Grey, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(8.dp))
    if (p in 0f..0.999f) LinearProgressIndicator({ p }, Modifier.fillMaxWidth(), color = Color.White, trackColor = Color(0xFF2A2A2A)) else LinearProgressIndicator(Modifier.fillMaxWidth(), color = Color.White, trackColor = Color(0xFF2A2A2A))
}

/** Looks at the page again and again while its screen is there; the last screen to leave closes the page. */
@Composable
private fun Watch(n: Notebook, id: String) {
    LaunchedEffect(n, id) { n.go(id); while (true) { Engine.front.first { it > 0 }; n.read(); delay(1200) } }
    DisposableEffect(n) { n.seen++; onDispose { n.seen--; if (Nav.stack.none { it is Screen.Notebooks || it is Screen.Notebook }) Notebook.closeAll() } }
}

@Composable
private fun SignIn(n: Notebook) = Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(L("Login required"), color = Color.White, fontSize = 16.sp)
    TextButton({ Nav.push(Screen.Login(n.accId)) }) { Text(L("Sign in"), color = Color.White) }
}

@Composable
private fun Line(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String = "", end: (@Composable () -> Unit)? = null, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Box1).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = Color.White); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, color = Grey, fontSize = 12.5.sp, maxLines = 1)
        }
        end?.invoke()
    }

@Composable
fun NotebooksScreen(accId: String) {
    val n = remember(accId) { Notebook.of(accId, "") }
    val scope = rememberCoroutineScope()
    var making by remember { mutableStateOf(false) }
    Watch(n, "")
    LaunchedEffect(making) {
        while (making) { delay(500); n.moved()?.let { making = false; Nav.push(Screen.Notebook(accId, it, "")) } }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Top("Gemini Notebook") { Nav.pop() }
        LazyColumn(Modifier.fillMaxSize()) {
            if (n.signedOut) item { SignIn(n) }
            else if (!n.loaded) item { Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp) } }
            else {
                item { Line(Icons.Outlined.Add, L("New notebook")) { scope.launch { if (n.create()) making = true } } }
                itemsIndexed(n.books) { _, b -> Line(Icons.Outlined.AutoStories, b.title) { Nav.push(Screen.Notebook(accId, b.id, b.title)) } }
            }
        }
    }
}

@Composable
fun NotebookScreen(accId: String, id: String, name: String) {
    val n = remember(accId, id) { Notebook.of(accId, id) }
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(1) }
    var page by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var wanted by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { l -> wanted?.onReceiveValue(l.toTypedArray()); if (wanted != null) n.given(l); wanted = null }
    Watch(n, id)
    DisposableEffect(n) {
        n.chooser = { cb -> wanted?.onReceiveValue(null); wanted = cb; pick.launch("*/*") }
        onDispose { n.chooser = null }
    }
    BackHandler(page) { page = false }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Top(n.title.ifBlank { name.ifBlank { "Gemini Notebook" } }, { IconButton({ page = !page }) { Icon(Icons.Outlined.Language, L("Page"), tint = if (page) Color(0xFF7FB2FF) else Color.White) } }) { if (page) page = false else Nav.pop() }
        if (n.uploading) Going(n)
        if (page) {
            AndroidView({ c -> FrameLayout(c).also { f ->
                val w = n.view()
                (w.parent as? android.view.ViewGroup)?.removeView(w)
                (w.context as? android.content.MutableContextWrapper)?.baseContext = c
                f.addView(w, FrameLayout.LayoutParams(-1, -1))
            } }, Modifier.fillMaxSize(), onRelease = { n.offscreen() })
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(L("Sources"), L("Chat"), "Studio").forEachIndexed { i, t ->
                Text(t, Modifier.weight(1f).clip(CircleShape).background(if (tab == i) Color.White else Box1).clickable { tab = i }.padding(vertical = 9.dp), color = if (tab == i) Color.Black else Color.White, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        when {
            n.signedOut -> SignIn(n)
            !n.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp) }
            tab == 0 -> LazyColumn(Modifier.fillMaxSize()) {
                item { Line(Icons.Outlined.Add, L("Add source")) { scope.launch { n.addSource(); page = true } } }
                itemsIndexed(n.sources) { i, s -> Line(Icons.Outlined.Description, s.title, if (s.busy) L("Being read…") else "", end = { if (s.busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp) else Checkbox(s.on, { scope.launch { n.toggle(i) } }) }) { scope.launch { n.toggle(i) } } }
            }
            tab == 2 -> LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(n.makes.chunked(2)) { _, pair ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { m -> Row(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(Box1).clickable { Toast.makeText(ctx, L("Being made"), Toast.LENGTH_SHORT).show(); scope.launch { n.make(m) } }.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp), tint = Color.White); Spacer(Modifier.width(10.dp)); Text(m, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                itemsIndexed(n.made) { i, m -> Line(Icons.Outlined.Description, m.title, m.about, end = { IconButton({ scope.launch {
                    if (!n.save(i)) { Toast.makeText(ctx, L("Press the download button on the page"), Toast.LENGTH_LONG).show(); n.open(i); page = true }
                } }) { Icon(Icons.Outlined.Download, L("Download"), tint = Color.White) } }) { scope.launch { n.open(i); page = true } } }
            }
            else -> {
                val list = rememberLazyListState()
                LaunchedEffect(n.msgs.size) { if (n.msgs.isNotEmpty()) list.scrollToItem(n.msgs.size) }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item { if (n.summary.isNotBlank()) AiHold(n.summary, "$accId|ai", { q -> text = quoted(q, text) }) { Text(n.summary, color = Grey, fontSize = 14.5.sp, lineHeight = 20.sp) } }
                    itemsIndexed(n.msgs.filter { !AiGone.has("$accId|$id", it.text, it.text) || it.text.isEmpty() }) { _, m ->
                        if (m.me) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                            AiHold(m.text, "$accId|ai", { q -> text = quoted(q, text) }, Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF1E1E1E)).padding(horizontal = 16.dp, vertical = 11.dp), mine = true, remove = { AiGone.add("$accId|$id", m.text, m.text) }) { Text(m.text, color = Color.White, fontSize = 16.sp, lineHeight = 22.sp) }
                        } else AiHold(m.text, "$accId|ai", { q -> text = quoted(q, text) }, remove = { AiGone.add("$accId|$id", m.text, m.text) }) { AiAnswer(m.text) }
                    }
                    if (n.working) item { Text(L("Thinking…"), color = Grey, fontSize = 14.sp) }
                }
                AiPickBar { l -> text = l.joinToString("") { quoted(it, "") } + text }
                Row(Modifier.fillMaxWidth().padding(10.dp).clip(RoundedCornerShape(26.dp)).background(Box1).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(text, { text = it }, Modifier.weight(1f).heightIn(max = 160.dp), textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Color.White),
                        decorationBox = { inner -> Box { if (text.isEmpty()) Text(L("Ask a question"), color = Grey, fontSize = 16.sp); inner() } })
                    val can = text.isNotBlank() && !n.working
                    Box(Modifier.size(42.dp).clip(CircleShape).background(if (can) Color.White else Color(0xFF1E1E1E)).clickable(enabled = can) {
                        val t = text.trim(); text = ""
                        scope.launch { if (!n.send(t)) { text = t; Toast.makeText(ctx, L("Not sent"), Toast.LENGTH_SHORT).show() } }
                    }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ArrowUpward, L("Send"), tint = if (can) Color.Black else Grey) }
                }
            }
        }
    }
}
