@file:OptIn(ExperimentalMaterial3Api::class)

package app.booper.ui

import androidx.compose.foundation.layout.aspectRatio
import app.booper.data.Prefs
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.ChatMeta
import app.booper.data.Store
import app.booper.engine.Engine
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A setting of the person, not of one id: it goes to every merged chat. */
fun editPerson(key: String, f: (ChatMeta) -> ChatMeta) = Store.linked(key).forEach { Store.editMeta(it, f) }

/** The network of a chat by its name. */
private fun netName(key: String) = Store.account(key.substringBefore('|'))?.network?.title.orEmpty()

/** [ink] on [paper], or black or white where that could not be read. */
fun readable(ink: Color, paper: Color): Color {
    val a = ink.luminance(); val b = paper.luminance()
    if ((maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f) >= 3f) return ink
    return if (b > 0.18f) Color.Black else Color.White
}

@Composable
private fun Sheet(title: String, onDismiss: () -> Unit, body: @Composable () -> Unit) =
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 22.dp).padding(bottom = 18.dp)) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 16.dp))
            body()
        }
    }

@Composable
private fun SaveRow(left: String?, onLeft: () -> Unit, onSave: () -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    if (left != null) OutlinedButton(onLeft, Modifier.weight(1f).height(48.dp)) { Text(left, color = Color.White, maxLines = 1) }
    Button(onSave, Modifier.weight(1f).height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) { Text(L("Save"), maxLines = 1) }
}

@Composable
fun NickSheet(key: String, current: String, original: String, forAll: ((String) -> Unit)? = null, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val chat = Store.chat(key); val phone = chatPhone(chat)
    // a group has one name for everyone and may have another one for me; a person has mine here and the one in the phone's contacts
    var all by remember { mutableStateOf(forAll != null) }
    val start = if (all) original else current.ifBlank { original }
    var t by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(250); runCatching { fr.requestFocus() } }
    fun turn(on: Boolean) { if (on != all) { all = on; if (forAll != null) (if (on) original else current.ifBlank { original }).let { t = TextFieldValue(it, TextRange(it.length)) } } }
    fun save() { val n = t.text.trim()
        if (all) { if (n.isEmpty()) return
            if (forAll != null) { if (n != original || current.isNotBlank()) forAll(n) } else if (chat != null) addToContacts(ctx, chat.copy(title = n))
            onDismiss(); return }
        editPerson(key) { it.copy(nick = if (n == original) "" else n) }; onDismiss() }
    Sheet(L(if (chat?.group == true) "Group name" else "Name"), onDismiss) {
        if (forAll != null || phone != null) Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val far = if (forAll != null) L("For everyone on %s").format(netName(key)) else L("In the phone's contacts")
            if (forAll != null) Pill(far, all) { turn(true) }
            Pill(L("Only in Booper"), !all) { turn(false) }
            if (forAll == null) Pill(far, all) { turn(true) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(Store.chat(key)?.avatarSrc(), t.text.ifBlank { original }, 52.dp, badge = false)
            OutlinedTextField(t, { t = it }, Modifier.weight(1f).padding(start = 14.dp).focusRequester(fr), singleLine = true, shape = RoundedCornerShape(16.dp), placeholder = { Text(original) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
                trailingIcon = { if (t.text.isNotEmpty()) IconButton({ t = TextFieldValue("") }) { Icon(Icons.Outlined.Close, L("Clear"), Modifier.size(20.dp)) } })
        }
        Text(if (all && forAll != null) L("All members see this name.") else if (all) L("The phone's contact editor opens with this name; WhatsApp takes it from there.") else L("Only you see this name. Original: %s").format(original), Modifier.padding(top = 12.dp), fontSize = 13.sp, color = Color(0xFFAAAAAA))
        SaveRow(if (!all && current.isNotBlank()) L("Use original") else L("Cancel"), { if (!all && current.isNotBlank()) editPerson(key) { it.copy(nick = "") }; onDismiss() }) { save() }
    }
}

@Composable
fun NoteSheet(key: String, current: String, onDismiss: () -> Unit) {
    var t by remember { mutableStateOf(current) }
    Sheet(L("Private note"), onDismiss) {
        OutlinedTextField(t, { t = it.take(4000) }, Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 320.dp), shape = RoundedCornerShape(16.dp), placeholder = { Text(L("For example what they owe you, or a birthday")) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        Text(L("Stays encrypted on this phone, nobody else sees it"), Modifier.padding(top = 10.dp), fontSize = 13.sp, color = Color(0xFFAAAAAA))
        SaveRow(if (current.isNotBlank()) L("Delete") else L("Cancel"), { if (current.isNotBlank()) editPerson(key) { it.copy(note = "") }; onDismiss() }) { editPerson(key) { it.copy(note = t.trim()) }; onDismiss() }
    }
}

/** Several photos for one person: one is in use, the others are seen by swiping when the photo is opened. */
@Composable
fun PhotosSheet(key: String, groupIcon: (() -> Unit)? = null, face: (() -> Unit)? = null, forAll: Boolean = false, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val mv by Engine.mediaVersion.collectAsState()
    val mine = remember(mv) { Engine.photos(key) }
    var pick by remember { mutableStateOf("") }
    val add = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { l ->
        scope.launch(Dispatchers.IO) { l.forEach { u ->
            val size = runCatching { ctx.contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } }.getOrNull() ?: 0L
            // it plays over and over: a long film is no profile picture
            if (size > 40_000_000L) withContext(Dispatchers.Main) { Toast.makeText(ctx, L("This file is too big"), Toast.LENGTH_SHORT).show() }
            else runCatching { ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull()?.let { Engine.addPhoto(key, it) } } }
    }
    val chosen = pick.takeIf { it in mine } ?: mine.firstOrNull().orEmpty()
    var web by remember { mutableStateOf(false) }
    if (web) WebPhotoPicker(Store.chat(key)?.name().orEmpty(), { web = false }) { f ->
        web = false; pick = ""
        // chosen just now, so it is the one in use
        scope.launch(Dispatchers.IO) { runCatching { Engine.addPhoto(key, f.readBytes()); f.delete(); Engine.photos(key).lastOrNull()?.let { Engine.usePhoto(key, it) } } }
    }
    var all by remember(forAll) { mutableStateOf(forAll) }
    Sheet(L("Photos"), onDismiss) {
        if (forAll) Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(L("For everyone on %s").format(netName(key)), all) { all = true }; Pill(L("Only in Booper"), !all) { all = false } }
        if (all) GroupPhotoForAll(key) else {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(84.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).clickable { add.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Add, L("Add photos"), Modifier.size(28.dp))
            }
            mine.forEach { src -> Box(Modifier.size(84.dp).clip(CircleShape).border(if (src == chosen) 3.dp else 0.dp, if (src == chosen) Color.White else Color.Transparent, CircleShape).clickable { pick = src }) { Avatar(src, "", 84.dp) } }
        }
        Text(if (mine.isEmpty()) L("Choose photos, GIFs or short videos. Only you see them.") else L("The first one is in use. Open the photo to swipe through all of them."), Modifier.padding(top = 14.dp), fontSize = 13.sp, color = Color(0xFFAAAAAA))
        Row(Modifier.padding(top = 16.dp)) { Pill(L("Find on the web"), false) { web = true } }
        if (groupIcon != null) Row(Modifier.padding(top = 16.dp)) { Pill(L("Group icon"), false, groupIcon) }
        if (face != null) Row(Modifier.padding(top = 16.dp)) { Pill(L("Set profile picture"), false, face) }
        if (chosen.isNotEmpty()) Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (chosen != mine.first()) Pill(L("Use this one"), true) { val x = chosen; pick = ""; scope.launch(Dispatchers.IO) { runCatching { Engine.usePhoto(key, x) } } }
            Pill(L("Remove"), false) { val x = chosen; pick = ""; scope.launch(Dispatchers.IO) { runCatching { Engine.dropPhoto(key, x) } } }
        }
        }
    }
}

/** The photo of the group itself, which all its members see; the ones above are only mine. */
@Composable
private fun GroupPhotoForAll(key: String) {
    val accounts by app.booper.data.Store.accounts.collectAsState()
    val net = accounts.firstOrNull { it.id == key.substringBefore('|') }?.network
    if (net != app.booper.data.Network.WHATSAPP && net != app.booper.data.Network.TELEGRAM) return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf<java.io.File?>(null) }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { ready = withContext(Dispatchers.IO) { squarePhoto(ctx, u) } } }
    var web by remember { mutableStateOf(false) }
    if (web) WebPhotoPicker(Store.chat(key)?.name().orEmpty(), { web = false }) { f -> web = false; scope.launch { ready = withContext(Dispatchers.IO) { squarePhoto(ctx, android.net.Uri.fromFile(f)).also { f.delete() } } } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(L("Find on the web"), true) { web = true }; Pill(L("From gallery"), false) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
    Text(L("All members see this photo. You are asked once more before it changes."), Modifier.padding(top = 14.dp), fontSize = 13.sp, color = Color(0xFFAAAAAA))
    ready?.let { f ->
        androidx.compose.material3.AlertDialog({ if (!busy) ready = null }, containerColor = Color.Black,
            title = { Text(L("Change the group's photo for everyone")) },
            text = { coil.compose.AsyncImage(f, null, Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop) },
            confirmButton = { androidx.compose.material3.TextButton({
                busy = true
                scope.launch {
                    val done = withContext(Dispatchers.IO) { runCatching {
                        app.booper.engine.Native.groupAction(key, "photo", f.absolutePath)
                        app.booper.engine.Native.newFace(key)
                        // a picture of my own would hide the new one, so the new one joins mine and goes in front
                        if (Engine.avatarOverride(key) != null) { Engine.addPhoto(key, f.readBytes()); Engine.photos(key).lastOrNull()?.let { Engine.usePhoto(key, it) } }
                    } }
                    busy = false; ready = null
                    Toast.makeText(ctx, done.fold({ L("Group photo changed") }, { L("Failed") + ": " + (it.message ?: "") }), Toast.LENGTH_LONG).show()
                }
            }, enabled = !busy) { Text(if (busy) L("Sending…") else L("Change")) } },
            dismissButton = { androidx.compose.material3.TextButton({ ready = null }, enabled = !busy) { Text(L("Cancel")) } })
    }
}

/** A finished look: background, both bubbles and what moves behind them. */
internal class ChatTheme(val name: String, val wall: Long, val mine: Long, val theirs: Long, val anim: Int) {
    private fun ink(paper: Long) = if (paper.color().luminance() > 0.45f) 0xFF000000 else 0xFFFFFFFF
    fun on(s: app.booper.data.Settings) = s.copy(chatWallpaper = wall, bubbleOut = mine, bubbleIn = theirs, bubbleOutText = ink(mine), bubbleInText = ink(theirs), bgAnim = anim, wallpaperImage = "", nativeColors = false)
}
internal val chatThemes = listOf(
    ChatTheme("Booper", 0xFF000000, 0xFF1C1C1E, 0xFF121212, 0),
    ChatTheme("Event horizon", 0xFF000000, 0xFFE0A33A, 0xFF1A140A, 2),
    ChatTheme("Love", 0xFF14040A, 0xFFE8436F, 0xFF33101C, 4),
    ChatTheme("Sakura", 0xFF150B12, 0xFFF3A6BE, 0xFF2E1A26, 8),
    ChatTheme("Aurora", 0xFF020A0C, 0xFF1FA67A, 0xFF0D2426, 10),
    ChatTheme("Deep sea", 0xFF020B16, 0xFF1F7FD1, 0xFF0C2136, 6),
    ChatTheme("Midnight", 0xFF05060F, 0xFF5B5FE0, 0xFF15172E, 9),
    ChatTheme("Forest", 0xFF060B05, 0xFF6E9440, 0xFF172012, 11),
    ChatTheme("Winter", 0xFF0A1018, 0xFFD6E6F5, 0xFF1C2836, 3),
    ChatTheme("Lavender", 0xFF0E0A16, 0xFFA98BE8, 0xFF241C36, 5),
    ChatTheme("Sunset", 0xFF140805, 0xFFF0713C, 0xFF35180F, 0),
    ChatTheme("Mono", 0xFF000000, 0xFFFFFFFF, 0xFF1C1C1E, 0),
    ChatTheme("Void", 0xFF000000, 0xFF101012, 0xFF0A0A0B, 2),
    ChatTheme("Graphite", 0xFF050506, 0xFF2A2A2E, 0xFF141416, 0))

/** The finished looks as small pictures of a chat. */
@Composable
internal fun ThemeRow(chosen: (ChatTheme) -> Boolean, side: androidx.compose.ui.unit.Dp = 20.dp, pick: (ChatTheme) -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = side), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        chatThemes.forEach { t ->
            val on = chosen(t); val shape = RoundedCornerShape(18.dp)
            Column(Modifier.clickable { pick(t) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.size(width = 78.dp, height = 112.dp).clip(shape).background(t.wall.color()).border(if (on) 2.dp else 1.dp, if (on) Color.White else Color(0xFF2A2A2A), shape).padding(9.dp), verticalArrangement = Arrangement.Bottom) {
                    Box(Modifier.size(width = 40.dp, height = 15.dp).clip(RoundedCornerShape(8.dp)).background(t.theirs.color()))
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.align(Alignment.End).size(width = 46.dp, height = 15.dp).clip(RoundedCornerShape(8.dp)).background(t.mine.color()))
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.align(Alignment.End).size(width = 30.dp, height = 15.dp).clip(RoundedCornerShape(8.dp)).background(t.mine.color()))
                }
                Text(L(t.name), Modifier.padding(top = 5.dp), fontSize = 12.sp, maxLines = 1)
            }
        }
    }

/** Choosing which chat gets its own look. */
@Composable
fun ChatPickSheet(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val all by Store.chats.collectAsState()
    var q by remember { mutableStateOf("") }
    val list = remember(all, q) { all.values.flatten().filter { q.isBlank() || it.name().contains(q.trim(), true) }.sortedByDescending { it.order }.take(150) }
    Sheet(L("Choose a chat"), onDismiss) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(24.dp), placeholder = { Text(L("Search")) })
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp).padding(top = 8.dp)) {
            items(list.size) { i ->
                val c = list[i]
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onPick(c.key) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.avatarSrc(), c.name(), 40.dp)
                    Text(c.name(), Modifier.padding(start = 14.dp), fontSize = 16.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Colours and background of one chat; what is not set follows the settings of all chats. */
@Composable
fun LookSheet(key: String, m: ChatMeta, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pick by remember { mutableStateOf("") }
    fun drop(name: String) { if (name.isNotBlank()) File(ctx.filesDir, name).delete() }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch {
            val name = "wall_${System.currentTimeMillis()}.jpg"
            val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(u)!!.use { i -> File(ctx.filesDir, name).outputStream().use { i.copyTo(it) } } }.isSuccess }
            if (ok) { val old = Store.meta(key).wallImage; editPerson(key) { it.copy(wallImage = name) }; drop(old) } else drop(name)
        }
    }
    val s by Prefs.s.collectAsState()
    Sheet(L("Look of this chat"), onDismiss) {
      ChatPreview(s, m, Modifier.fillMaxWidth().height(220.dp))
      Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        Text(L("Themes"), Modifier.padding(top = 14.dp, bottom = 6.dp), fontSize = 16.sp)
        ThemeRow({ it.wall == m.wall && it.mine == m.bubbleColor && it.theirs == m.bubbleIn && it.anim + 1 == m.anim }, 0.dp) { t -> editPerson(key) { it.copy(wall = t.wall, bubbleColor = t.mine, bubbleIn = t.theirs, anim = t.anim + 1, wallImage = "") } }
        Text(L("Background animation"), Modifier.padding(top = 14.dp), fontSize = 16.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf(L("Default")) + bgNames()).forEachIndexed { i, n -> if (n.isNotEmpty()) androidx.compose.material3.FilterChip(m.anim == i || (i == 3 && m.anim == 8), { editPerson(key) { it.copy(anim = i) } }, { Text(n) }) }
        }
        LookRow(L("My bubbles"), m.bubbleColor) { pick = "out" }
        LookRow(L("Their bubbles"), m.bubbleIn) { pick = "in" }
        LookRow(L("Background color"), m.wall) { pick = "wall" }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Image, null, Modifier.size(24.dp))
            Text(L("Background picture"), Modifier.weight(1f).padding(start = 16.dp), fontSize = 16.sp)
            if (m.wallImage.isNotBlank()) {
                AsyncImage(File(ctx.filesDir, m.wallImage), null, Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                IconButton({ val old = m.wallImage; editPerson(key) { it.copy(wallImage = "") }; drop(old) }) { Icon(Icons.Outlined.Close, L("Remove"), Modifier.size(20.dp)) }
            }
        }
        if (m.bubbleColor != 0L || m.bubbleIn != 0L || m.wall != 0L || m.wallImage.isNotBlank() || m.anim != 0) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable {
            val old = m.wallImage; editPerson(key) { it.copy(bubbleColor = 0, bubbleIn = 0, wall = 0, wallImage = "", anim = 0) }; drop(old)
        }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.RestartAlt, null, Modifier.size(24.dp)); Text(L("Like the other chats"), Modifier.padding(start = 16.dp), fontSize = 16.sp)
        }
        Spacer(Modifier.height(8.dp))
      }
    }
    when (pick) {
        "out" -> ColorPickDialog(L("My bubbles"), m.bubbleColor, { pick = "" }) { c -> editPerson(key) { it.copy(bubbleColor = c) } }
        "in" -> ColorPickDialog(L("Their bubbles"), m.bubbleIn, { pick = "" }) { c -> editPerson(key) { it.copy(bubbleIn = c) } }
        "wall" -> ColorPickDialog(L("Background color"), m.wall, { pick = "" }) { c -> editPerson(key) { it.copy(wall = c) } }
    }
}

@Composable
private fun LookRow(name: String, color: Long, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Outlined.ColorLens, null, Modifier.size(24.dp))
    Text(name, Modifier.weight(1f).padding(start = 16.dp), fontSize = 16.sp)
    if (color != 0L) Box(Modifier.size(28.dp).clip(CircleShape).background(color.color()).border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape))
    else Text(L("Default"), fontSize = 14.sp, color = Color(0xFFAAAAAA))
}
