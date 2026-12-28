package app.booper.ui

import androidx.compose.material.icons.outlined.Groups
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Account
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Contacts
import app.booper.engine.Engine
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Someone who can be put into a new group: [id] is what the network's core takes. */
private data class Member(val id: String, val name: String, val sub: String, val avatar: String?)

/** WhatsApp, Telegram and Discord groups and Instagram group chats are made here; Messenger only on its own page. */
private val groupNets = setOf(Network.WHATSAPP, Network.TELEGRAM, Network.INSTAGRAM, Network.DISCORD, Network.SIGNAL)

/** The group picture as the networks take it: a square JPEG. */
internal fun squarePhoto(ctx: android.content.Context, uri: android.net.Uri): File? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
    var n = 1
    while (minOf(o.outWidth, o.outHeight) / (n * 2) >= 640) n *= 2
    var b = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = n }) }!!
    val turn = ctx.contentResolver.openInputStream(uri)!!.use { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }
    val deg = when (turn) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
    val side = minOf(b.width, b.height)
    b = Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side, android.graphics.Matrix().apply { postRotate(deg) }, true)
    File(ctx.cacheDir, "group_${System.currentTimeMillis()}.jpg").also { f -> f.outputStream().use { Bitmap.createScaledBitmap(b, 640, 640, true).compress(Bitmap.CompressFormat.JPEG, 90, it) } }
}.getOrNull()

/** New group in three steps: the network, then picture, name and description, then the members. */
@Composable
fun CreateGroupScreen() {
    val accounts by Store.accounts.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var accId by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var about by rememberSaveable { mutableStateOf("") }
    var photo by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val acc = accounts.firstOrNull { it.id == accId }
    // only WhatsApp and Telegram keep a picture and a description
    val hasLook = acc?.network == Network.WHATSAPP || acc?.network == Network.TELEGRAM
    val atLeast = if (acc?.network == Network.DISCORD || acc?.network == Network.INSTAGRAM) 2 else 1
    fun back() { if (busy) return; err = null; if (step > 0) step-- else Nav.pop() }
    androidx.activity.compose.BackHandler(step > 0 || busy) { back() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) scope.launch { withContext(Dispatchers.IO) { squarePhoto(ctx, u) }?.let { photo = it.absolutePath } }
    }

    var web by remember { mutableStateOf(false) }
    if (web) WebPhotoPicker(name, { web = false }) { f -> web = false; scope.launch { withContext(Dispatchers.IO) { squarePhoto(ctx, android.net.Uri.fromFile(f)).also { f.delete() } }?.let { photo = it.absolutePath } } }

    fun create() {
        val a = acc ?: return
        if (busy || name.isBlank() || picked.size < atLeast) return
        busy = true; err = null
        Native.createGroup(a.id, name.trim(), picked.joinToString(",")) { e, id ->
            if (e != null) { busy = false; err = L(e); return@createGroup }
            val key = "${a.id}|$id"
            val app = ctx.applicationContext
            // Telegram's chat ids of groups start with c; anything else means there is no chat to change
            val known = id.isNotBlank() && (a.network != Network.TELEGRAM || id.startsWith("c"))
            val look = hasLook && (about.isNotBlank() || photo.isNotBlank())
            scope.launch {
                val failed = if (!look) false else !known || withContext(Dispatchers.IO) {
                    val d = about.isNotBlank() && runCatching { Native.groupAction(key, "topic", about.trim()) }.isFailure
                    val p = photo.isNotBlank() && runCatching { Native.groupAction(key, "photo", photo) }.isFailure
                    d || p
                }
                if (failed) Toast.makeText(app, L("The group was created, but its picture or description could not be set"), Toast.LENGTH_LONG).show()
                else Toast.makeText(app, L("Group created"), Toast.LENGTH_SHORT).show()
                Nav.pop()
                if (known && Store.chat(key) != null) Nav.openChat(key)
            }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ back() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            Column(Modifier.padding(start = 8.dp)) {
                Text(L("Create group"), fontSize = 20.sp)
                Text(listOf(L("Choose network"), L("Name and picture"), L("Members"))[step] + " · ${step + 1}/3", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when (step) {
            0 -> {
                val nets = accounts.filter { it.enabled && ((it.loggedIn && it.network in groupNets) || it.network == Network.MESSENGER) }
                LazyColumn(Modifier.weight(1f)) {
                    item { Row(Modifier.fillMaxWidth().clickable { Nav.replace(Screen.LocalGroupEdit("")) }.padding(horizontal = 22.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Groups, null, Modifier.size(36.dp)); Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) { Text(L("Local group"), fontSize = 17.sp); Text(L("People from different networks, only on this phone"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Icon(Icons.Outlined.ChevronRight, null)
                    } }
                    if (nets.isEmpty()) item { Text(L("No connected account for this network"), Modifier.padding(24.dp)) }
                    items(nets, key = { it.id }) { a ->
                        Row(Modifier.fillMaxWidth().clickable {
                            if (a.network !in groupNets) { Engine.openUrl(a.id, a.network.url); Nav.replace(Screen.Web(a.id)) }
                            else { if (accId != a.id) { picked = emptyList(); accId = a.id }; step = 1 }
                        }.padding(horizontal = 22.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            NetTile(a.network, 36.dp, a.id); Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.name, fontSize = 17.sp)
                                if (a.network !in groupNets) Text(L("Made in its own page, which opens here"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Outlined.ChevronRight, null)
                        }
                    }
                }
            }
            1 -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (hasLook) {
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.size(110.dp).clip(CircleShape).border(1.dp, Color.Gray, CircleShape).clickable { pick.launch("image/*") }, contentAlignment = Alignment.Center) {
                            if (photo.isNotBlank()) AsyncImage(File(photo), L("Group photo"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Icon(Icons.Outlined.AddAPhoto, L("Group photo"), Modifier.size(34.dp))
                        }
                        androidx.compose.material3.TextButton({ web = true }, Modifier.padding(top = 4.dp)) { Text(L("Find on the web"), color = Color.White) }
                    }
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(L("Group name")) }, singleLine = true)
                    if (hasLook) OutlinedTextField(about, { about = it }, Modifier.fillMaxWidth().padding(top = 10.dp), label = { Text(L("Description")) }, maxLines = 5)
                }
                StepButton(L("Next"), name.isNotBlank()) { step = 2 }
            }
            else -> {
                if (acc != null) MemberList(acc, picked, Modifier.weight(1f)) { picked = if (it in picked) picked - it else picked + it }
                if (acc?.network == Network.DISCORD || acc?.network == Network.INSTAGRAM) Text(L("Choose at least two people"), Modifier.padding(horizontal = 22.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                err?.let { Text(it, Modifier.padding(horizontal = 22.dp), color = Color(0xFFFF6B6B)) }
                StepButton(if (busy) L("Working…") else L("Create") + if (picked.isNotEmpty()) " (${picked.size})" else "", !busy && picked.size >= atLeast) { create() }
            }
        }
    }
}

@Composable
private fun StepButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp), enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) { Text(text, fontSize = 16.sp) }
}

/** People for a group that is there already: chosen from a list, with search. */
@Composable
internal fun AddMembers(acc: Account, key: String, without: Set<String>, close: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current.applicationContext
    var picked by remember { mutableStateOf(listOf<String>()) }
    var names by remember { mutableStateOf(mapOf<String, String>()) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var added by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog({ if (!busy) close(added) }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        WholeScreen()
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ if (!busy) close(added) }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
                    Text(L("Add members"), Modifier.padding(start = 8.dp), fontSize = 20.sp)
                }
                MemberList(acc, picked, Modifier.weight(1f), without, { names = it }) { if (!busy) picked = if (it in picked) picked - it else picked + it }
                if (err.isNotEmpty()) Text(err, Modifier.padding(horizontal = 22.dp), color = Color(0xFFFF6B6B), maxLines = 6, overflow = TextOverflow.Ellipsis)
                StepButton(if (busy) L("Working…") else L("Add") + if (picked.isNotEmpty()) " (${picked.size})" else "", !busy && picked.isNotEmpty()) {
                    busy = true; err = ""
                    scope.launch {
                        // one by one: somebody who cannot be added does not hold up the others
                        val bad = LinkedHashMap<String, String>()
                        for (id in picked) withContext(Dispatchers.IO) { runCatching { Native.groupAction(key, "add", id) } }.onSuccess { added = true }.onFailure { bad[id] = it.message.orEmpty() }
                        busy = false
                        if (bad.isEmpty()) { Toast.makeText(ctx, L("Added"), Toast.LENGTH_SHORT).show(); close(true) }
                        else { err = bad.entries.joinToString("\n") { (id, why) -> (names[id] ?: if (id.all { it.isDigit() }) "+$id" else id) + ": " + L(why) }; picked = bad.keys.toList() }
                    }
                }
            }
        }
    }
}

/** The people of this account's private chats (Discord: the friends), with search and check boxes. */
@Composable
private fun MemberList(acc: Account, picked: List<String>, modifier: Modifier, /** Ids and numbers of who is in already. */ without: Set<String> = emptySet(), seen: (Map<String, String>) -> Unit = {}, toggle: (String) -> Unit) {
    val chatsMap by Store.chats.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    var people by remember(acc.id) { mutableStateOf<List<Member>?>(null) }
    val chats = chatsMap[acc.id].orEmpty()
    LaunchedEffect(acc.id, chats.size) {
        people = withContext(Dispatchers.IO) {
            if (acc.network == Network.DISCORD) runCatching {
                val l = org.json.JSONObject(Native.discordPlaces(acc.id)).getJSONArray("friends")
                (0 until l.length()).map { i -> l.getJSONObject(i).let { o ->
                    val n = o.optString("name")
                    Member(if (n.isBlank() || ',' in n) o.optString("id") else n, n, "", o.optString("icon").ifBlank { null })
                } }
            }.getOrDefault(emptyList())
            else if (acc.network == Network.SIGNAL) {
                val l = Native.signalPeople(acc.id)
                (0 until l.length()).map { i -> l.getJSONObject(i).let { o -> Member(o.getString("id"), Contacts.name(o.optString("name")), o.optString("phone"), o.optString("icon").ifBlank { null }) } }
            }
            else chats.asSequence().filter { !it.group && !isStoryChat(it.id) && !Store.meta(it.key).hidden }.mapNotNull { c ->
                val shown = Contacts.name(Store.meta(c.key).nick.ifBlank { c.title })
                when (acc.network) {
                    Network.WHATSAPP -> {
                        // asked first: once the number is known, a hidden id reads as the person
                        val phone = when {
                            c.id.endsWith("@s.whatsapp.net") -> c.id.substringBefore('@').filter { it.isDigit() }
                            c.id.endsWith("@lid") -> Native.lidPhone(acc.id, c.id)
                            else -> ""
                        }
                        phone.takeIf { it.length >= 8 }?.let { p ->
                            val who = Contacts.name(Store.meta(c.key).nick.ifBlank { c.title }).let { n -> if (n.startsWith(L("Hidden number"))) Contacts.name("+$p") else n }
                            Member(p, who, "+$p", c.avatar)
                        }
                    }
                    Network.TELEGRAM -> c.id.takeIf { it.startsWith("u") && it != "u777000" }?.let { Member(it, shown, "", c.avatar) }
                    else -> if (c.title.endsWith(" · Request")) null else Member("thread:${c.id}", shown, "", c.avatar)
                }
            }.distinctBy { it.id }.toList().let { l ->
                // everybody in the phone's contacts too, whether there is a chat with them or not
                if (acc.network != Network.WHATSAPP) l
                else (l + Contacts.book.map { (n, p) -> Member(normDigits(p), n, "+" + normDigits(p), null) }.filter { it.id.length >= 10 }).distinctBy { it.id }
            }
        }.filter { it.id !in without && it.sub.filter { ch -> ch.isDigit() }.let { d -> d.isEmpty() || d !in without } }.sortedBy { it.name.lowercase() }
        seen(people.orEmpty().associate { it.id to it.name })
    }
    val all = people.orEmpty()
    val digits = normDigits(q)
    // a WhatsApp number that has no chat yet can be added as well
    val typed = if (acc.network == Network.WHATSAPP && q.all { it.isDigit() || it in "+ ()-" } && digits.length >= 10 && all.none { it.id == digits }) Member(digits, "+$digits", "", null)
        else if (acc.network == Network.TELEGRAM && q.trim().let { it.startsWith("@") && it.length >= 5 && ' ' !in it }) Member(q.trim(), q.trim(), "", null) else null
    val extra = picked.filter { p -> (acc.network == Network.WHATSAPP || p.startsWith("@")) && all.none { it.id == p } }.map { Member(it, if (it.startsWith("@")) it else "+$it", "", null) }
    val shown = (listOfNotNull(typed) + extra.filter { it.id != typed?.id } + all).filter { m ->
        m.id == typed?.id || q.isBlank() || m.name.contains(q, true) || (digits.length >= 4 && m.sub.filter { it.isDigit() }.contains(digits))
    }
    Column(modifier) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text(L("Search")) }, singleLine = true, shape = RoundedCornerShape(24.dp))
        LazyColumn(Modifier.weight(1f).padding(top = 6.dp)) {
            if (shown.isEmpty()) item { Text(if (people == null) L("Loading…") else L("Nothing here"), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(shown, key = { it.id }) { m ->
                Row(Modifier.fillMaxWidth().clickable { toggle(m.id) }.padding(horizontal = 18.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(m.avatar, m.name, 42.dp, badge = false)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        // a number tells nothing where the name is known
                        if (m.sub.isNotBlank() && m.sub != m.name && m.name.none { it.isLetter() }) Text(m.sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Checkbox(m.id in picked, { toggle(m.id) })
                }
            }
        }
    }
}
