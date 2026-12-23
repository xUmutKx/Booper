package app.booper.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Kind
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.ClaudeFile
import app.booper.engine.Contacts
import app.booper.engine.Engine
import app.booper.engine.LocalGroup
import app.booper.engine.LocalGroups
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun who(k: String) = Store.chat(k)?.let { Contacts.name(it.name()) } ?: L("Chat")
private fun net(k: String) = Store.account(k.substringBefore('|'))?.network

/** The faces of the first two members, each with the icon of its network. */
@Composable
fun LocalGroupFace(g: LocalGroup, size: Dp) = Box(Modifier.size(size)) {
    val part = size * 0.68f
    g.members.take(2).forEachIndexed { i, k -> val c = Store.chat(k)
        Box(Modifier.align(if (i == 0) Alignment.TopStart else Alignment.BottomEnd)) { Avatar(c?.avatarSrc(), who(k), part, net(k), accId = k.substringBefore('|')) } }
}

/** A local group among the chats of the inbox. */
@Composable
fun LocalGroupRow(g: LocalGroup) {
    val msgs by Store.messages.collectAsState(); val s by Prefs.s.collectAsState()
    val last = remember(msgs, g) { LocalGroups.lines(g, msgs, 1).lastOrNull() }
    Row(Modifier.fillMaxWidth().clickable { Nav.push(Screen.LocalGroup(g.id)) }.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        val av = if (s.compact) 46.dp else s.avatarSize.dp
        Box(Modifier.paneSource(Screen.LocalGroup(g.id), g.name, { Nav.push(Screen.LocalGroup(g.id)) }, { Nav.push(Screen.LocalGroup(g.id)) }) { LocalGroupFace(g, 40.dp) }) { LocalGroupFace(g, av) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(g.name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(last?.let { l -> (if (l.msg.out) L("You") else who(l.from.first())) + ": " + (if (Store.meta(l.from.first()).locked) L("Locked chat") else l.msg.text.ifBlank { kindOf(l.msg.media.firstOrNull()?.type) }) } ?: L("Local group"),
                fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp)); Text(last?.msg?.let { if (it.ts > 0) stamp(it.ts) else it.time }.orEmpty(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
private fun kindOf(t: String?) = when (t) { "video" -> L("Video"); "audio" -> L("Voice message"); "sticker" -> L("Sticker"); "image" -> L("Photo"); null -> L("Message"); else -> L("File") }

/** Makes or changes a local group: a name and private chats of any network. */
@Composable
fun LocalGroupEdit(id: String) {
    val had = remember { LocalGroups.get(id) }
    var name by rememberSaveable { mutableStateOf(had?.name.orEmpty()) }
    var picked by rememberSaveable { mutableStateOf(had?.members.orEmpty()) }
    var q by rememberSaveable { mutableStateOf("") }
    val chats by Store.chats.collectAsState(); val accounts by Store.accounts.collectAsState()
    val people = remember(chats, accounts) {
        val live = accounts.filter { it.enabled && it.network.kind != Kind.AI && it.network !in aiSites }.map { it.id }.toSet(); val seen = HashSet<String>()
        chats.filterKeys { it in live }.values.flatten().filter { !it.group && !it.readOnly && !isStoryChat(it.id) && !Store.meta(it.key).hidden && !Store.meta(it.key).locked }
            .sortedByDescending { if (it.order > 1_000_000_000_000L) it.order else timeRank(it.time, it.order) }
            .filter { c -> Store.meta(c.key).link.let { l -> l.isBlank() || seen.add(l) } }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            Column(Modifier.padding(start = 8.dp)) { Text(L("Local group"), fontSize = 20.sp); Text(L("Only on this phone. Everyone gets your message in their own chat."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().padding(horizontal = 18.dp), label = { Text(L("Group name")) }, singleLine = true)
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), placeholder = { Text(L("Search")) }, singleLine = true, shape = RoundedCornerShape(24.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(people.filter { q.isBlank() || Contacts.name(it.name()).contains(q, true) }, key = { it.key }) { c ->
                fun flip() { picked = if (c.key in picked) picked - c.key else picked + c.key }
                Row(Modifier.fillMaxWidth().clickable { flip() }.padding(horizontal = 18.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.avatarSrc(), c.name(), 42.dp, net(c.key), accId = c.accountId); Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) { Text(Contacts.name(c.name()), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(net(c.key)?.title.orEmpty(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Checkbox(c.key in picked, { flip() })
                }
            }
        }
        Button({ val g = LocalGroups.save(id, name.trim(), picked); Nav.pop(); if (had == null) Nav.push(Screen.LocalGroup(g)) }, Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp), enabled = name.isNotBlank() && picked.size >= 2) {
            Text((if (had == null) L("Create") else L("Save")) + if (picked.isNotEmpty()) " (${picked.size})" else "") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LocalGroupScreen(id: String) {
    val all by LocalGroups.all.collectAsState()
    val g = all.firstOrNull { it.id == id }
    if (g == null) { LaunchedEffect(Unit) { Nav.pop() }; return }
    val msgs by Store.messages.collectAsState(); val s by Prefs.s.collectAsState(); val mv by Engine.mediaVersion.collectAsState()
    val lines = remember(msgs, g) { LocalGroups.lines(g, msgs).asReversed() }
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var text by rememberSaveable(id) { mutableStateOf("") }
    var off by remember(g.members) { mutableStateOf(setOf<String>()) }
    val files = remember { mutableStateListOf<ClaudeFile>() }
    var ask by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(lines.firstOrNull()?.msg?.id) { g.members.forEach { Engine.seen(it) }; if (list.firstVisibleItemIndex < 3) list.scrollToItem(0) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { l -> scope.launch(Dispatchers.IO) { l.take(10).forEach { u -> val f = readFile(ctx, u); withContext(Dispatchers.Main) { if (f != null) files += f else Toast.makeText(ctx, L("Could not read the file"), Toast.LENGTH_SHORT).show() } } } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            LocalGroupFace(g, 40.dp); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(g.name, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(L("Local group") + " · ${g.members.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            IconButton({ Nav.push(Screen.LocalGroupEdit(id)) }) { Icon(Icons.Outlined.Edit, L("Edit")) }
            IconButton({ ask = true }) { Icon(Icons.Outlined.Delete, L("Delete")) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, reverseLayout = true, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(lines, key = { it.from.first() + it.msg.id }) { l -> val m = l.msg; val k = l.from.first()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.out) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
                    if (!m.out) { Box(Modifier.clip(CircleShape).clickable { Nav.openChat(k) }) { Avatar(Store.chat(k)?.avatarSrc(), who(k), 32.dp, net(k), accId = k.substringBefore('|')) }; Spacer(Modifier.width(8.dp)) }
                    Column(Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(s.bubbleRadius.dp)).background((if (m.out) s.bubbleOut else s.bubbleIn).color())
                        // an answer to one person only: the others are left out
                        .combinedClickable(onLongClick = { if (!m.out) off = g.members.toSet() - k }) { }.padding(horizontal = 13.dp, vertical = 8.dp)) {
                        val ink = (if (m.out) s.bubbleOutText else s.bubbleInText).color()
                        if (!m.out) Text(who(k), color = nameColor(who(k)), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        m.media.filter { !m.viewOnce }.forEach { x ->
                            val f = if (mv >= 0) Engine.mediaFile(x.src) else null
                            if ((x.type == "image" || x.type == "sticker") && (f != null || x.src.startsWith("http"))) AsyncImage(f ?: x.src, null, Modifier.padding(vertical = 3.dp).heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)).clickable { Nav.push(Screen.Gallery(listOf(GalleryItem(x.src, false)), 0)) }, contentScale = ContentScale.Fit)
                            else Text(kindOf(x.type), Modifier.clickable { Nav.openChat(k) }.padding(vertical = 4.dp), color = ink, fontWeight = FontWeight.Medium)
                        }
                        val body = if (m.viewOnce) L("View-once message") else if (m.deleted && m.text.isBlank()) L("Deleted message") else m.text
                        if (body.isNotBlank()) Text(linkified(body), color = ink, fontSize = s.msgFontSize.sp)
                        Text(m.time + if (m.out && l.from.size < g.members.size) " · " + l.from.joinToString(", ") { who(it) } else "", Modifier.align(Alignment.End), color = ink.copy(alpha = 0.6f), fontSize = 11.sp)
                    }
                }
            }
            if (lines.isEmpty()) item { Text(L("No messages yet"), Modifier.fillMaxWidth().padding(40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        // who gets the next message
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            g.members.forEach { k -> val on = k !in off
                Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable { off = if (on) off + k else off - k }.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp).graphicsLayer { alpha = if (on) 1f else 0.35f }, verticalAlignment = Alignment.CenterVertically) {
                    Avatar(Store.chat(k)?.avatarSrc(), who(k), 28.dp, net(k), accId = k.substringBefore('|')); Spacer(Modifier.width(8.dp)); Text(who(k), Modifier.widthIn(max = 110.dp), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            files.toList().forEach { f -> Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable { files.remove(f) }.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(f.name, Modifier.widthIn(max = 140.dp), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Outlined.Close, L("Remove"), Modifier.padding(start = 6.dp).size(15.dp)) } }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ pick.launch("*/*") }) { Icon(Icons.Outlined.AttachFile, L("Attach")) }
            TextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text(L("Message")) }, maxLines = 5, shape = RoundedCornerShape(22.dp),
                colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
            val to = g.members.filter { it !in off }
            IconButton({ LocalGroups.send(to, text.trim(), files.toList()); text = ""; files.clear() }, enabled = to.isNotEmpty() && (text.isNotBlank() || files.isNotEmpty())) { Icon(Icons.AutoMirrored.Outlined.Send, L("Send")) }
        }
    }
    if (ask) AlertDialog({ ask = false }, title = { Text(L("Delete this local group?")) }, text = { Text(L("The chats with the people in it stay as they are.")) },
        confirmButton = { TextButton({ ask = false; LocalGroups.remove(id) }) { Text(L("Delete")) } }, dismissButton = { TextButton({ ask = false }) { Text(L("Cancel")) } })
}
