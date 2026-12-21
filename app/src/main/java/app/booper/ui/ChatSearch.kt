package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Message
import app.booper.data.Store
import app.booper.engine.Engine
import coil.compose.AsyncImage

private val urlFind = Regex("""https?://[^\s]+""")

/** One chat's search: messages and media, with Images / Videos / Locations / Links / Files / Audio tabs. */
@Composable
fun ChatSearchScreen(key: String) {
    val all by Store.messages.collectAsState()
    val mv by Engine.mediaVersion.collectAsState()
    val chat = Store.chat(key)
    val title = Store.meta(key).nick.ifBlank { chat?.title ?: "" }
    val msgs = remember(all, key) { Store.linked(key).ifEmpty { listOf(key) }.flatMap { all[it].orEmpty() }.sortedByDescending { it.ts } }
    var q by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf<String?>(null) }
    var whole by remember { mutableStateOf(false) }
    val words = q.trim()
    fun hit(m: Message): Boolean {
        if (words.isBlank()) return false
        return if (whole) Regex("(?i)(^|\\W)" + Regex.escape(words) + "(\\W|$)").containsMatchIn(m.text)
        else m.text.contains(words, true) || m.media.any { it.dur.substringBefore('|').contains(words, true) }
    }
    fun kind(m: Message): Set<String> = buildSet {
        m.media.forEach { md -> when (md.type) { "image" -> add("img"); "video" -> add("vid"); "file" -> add("file"); "audio" -> add("audio") } }
        if (m.text.contains("maps.google.com/?q=") || m.text.contains("geo:")) add("loc")
        else if (urlFind.containsMatchIn(m.text)) add("link")
    }
    val visual = msgs.filter { !it.viewOnce && it.media.any { md -> md.type == "image" || md.type == "video" } }
    val filtered = when (tab) { null -> msgs; else -> msgs.filter { tab in kind(it) } }
    val results = if (words.isBlank()) emptyList() else filtered.filter { hit(it) }
    val media = (if (words.isBlank()) (if (tab == null || tab == "img" || tab == "vid") visual.filter { tab == null || tab in kind(it) } else emptyList())
        else results.filter { r -> r.media.any { it.type == "image" || it.type == "video" } })

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            TextField(q, { q = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text(L("Search") + " " + title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                trailingIcon = { if (q.isNotEmpty()) IconButton({ q = "" }) { Icon(Icons.Outlined.Close, null) } })
        }
        val tabs = listOf(Triple("img", Icons.Outlined.Image, L("Images")), Triple("vid", Icons.Outlined.PlayArrow, L("Videos")),
            Triple("loc", Icons.Outlined.LocationOn, L("Locations")), Triple("link", Icons.Outlined.Link, L("Links")),
            Triple("file", Icons.Outlined.Description, L("Files")), Triple("audio", Icons.Outlined.GraphicEq, L("Audio")))
        LazyRow(contentPadding = PaddingValues(horizontal = 8.dp)) {
            items(tabs) { (id, ic, label) -> TabIcon(ic, label, tab == id) { tab = if (tab == id) null else id } }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 30.dp)) {
            if (media.isNotEmpty()) {
                item { Text(L("Media"), Modifier.padding(start = 18.dp, top = 14.dp, bottom = 8.dp), fontSize = 18.sp) }
                items(media.chunked(2)) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { m -> MediaTile(m, mv, Modifier.weight(1f)) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            // the other tabs list their messages (files, links, places, voice)
            val listOnly = if (words.isBlank() && tab != null && tab != "img" && tab != "vid") filtered.filter { tab in kind(it) } else emptyList()
            if (listOnly.isNotEmpty()) items(listOnly, key = { "l" + it.id }) { m -> ResultRow(m, "") }
            if (words.isNotBlank()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(L("Messages"), Modifier.weight(1f), fontSize = 18.sp)
                        Text(L("Hide partial matches"), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Switch(whole, { whole = it }, Modifier.padding(start = 6.dp).height(28.dp))
                    }
                }
                if (results.isEmpty()) item { Text(L("No results"), Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(results, key = { "r" + it.id }) { m -> ResultRow(m, words) }
            } else if (media.isEmpty() && listOnly.isEmpty()) item {
                Text(if (tab == null) L("Type to search messages and media") else L("Nothing here yet"), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TabIcon(ic: ImageVector, label: String, on: Boolean, click: () -> Unit) {
    Column(Modifier.width(78.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Color.White.copy(alpha = 0.12f) else Color.Transparent).clickable(onClick = click)
        .padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(ic, null, Modifier.size(28.dp), tint = Color.White)
        Text(label, Modifier.padding(top = 6.dp), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
    }
}

@Composable
private fun MediaTile(m: Message, mv: Int, mod: Modifier) {
    val md = m.media.first { it.type == "image" || it.type == "video" }
    val f = remember(md.src, mv) { Engine.mediaFile(md.src) }
    Box(mod.aspectRatio(0.9f).clip(RoundedCornerShape(18.dp)).background(Color(0xFF1C1C1E)).clickable {
        if (md.type == "video") Player.open(md.src.replace(".thumb.jpg", ".mp4")) else Nav.push(Screen.MediaView(md.src))
    }) {
        AsyncImage(f ?: md.src.takeIf { it.startsWith("http") }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (md.type == "video") Box(Modifier.align(Alignment.Center).size(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        // who sent it
        val who = if (m.out) L("You") else m.sender.ifBlank { "?" }
        Box(Modifier.padding(8.dp).size(30.dp).clip(CircleShape).background(Color.Black).border(1.5.dp, Color.Black, CircleShape), contentAlignment = Alignment.Center) {
            Text(who.trimStart('~', '+', ' ').take(1).uppercase(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            app.booper.engine.Native.senderAvatars[m.sender]?.let { AsyncImage(it, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop) }
        }
    }
}

@Composable
private fun ResultRow(m: Message, q: String) {
    val who = if (m.out) L("You") else m.sender.ifBlank { Store.chat(Ui.chatKey)?.title ?: "" }
    val body = m.text.ifBlank { m.media.firstOrNull()?.let { md -> if (md.type == "file") md.dur.substringBefore('|') else L(if (md.type == "audio") "Voice message" else if (md.type == "video") "Video" else "Photo") } ?: "" }
    Column(Modifier.fillMaxWidth().clickable { Ui.jumpTo = m.id; Nav.pop(); if (Nav.top is Screen.ChatInfo) Nav.pop() }.padding(horizontal = 18.dp, vertical = 10.dp)) {
        Row { Text(who, Modifier.weight(1f), fontSize = 15.sp, maxLines = 1); Text(m.date.ifBlank { m.time }, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        val shown = buildAnnotatedString {
            if (q.isBlank()) append(body) else {
                var i = 0; val low = body.lowercase(); val ql = q.lowercase()
                while (true) {
                    val j = low.indexOf(ql, i); if (j < 0) { append(body.substring(i)); break }
                    withStyle(SpanStyle(color = Color.Gray)) { append(body.substring(i, j)) }
                    withStyle(SpanStyle(color = Color.Black, fontWeight = FontWeight.SemiBold)) { append(body.substring(j, j + q.length)) }
                    i = j + q.length
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = if (m.out) Alignment.CenterEnd else Alignment.CenterStart) {
            Text(shown, Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(20.dp)).background(if (q.isBlank()) Color(0xFF1C1C1E) else Color.White)
                .padding(horizontal = 14.dp, vertical = 9.dp), color = if (q.isBlank()) Color.White else Color.Black, fontSize = 16.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}
