package app.booper.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.ChatMeta
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Ai
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Soft = Color(0xFF9A9A9E)
private fun short(n: Long) = if (n >= 1_000_000) "%.1fM".format(n / 1e6) else if (n >= 1000) "%.1fk".format(n / 1e3) else "$n"

/** The information page of a chat with an AI by API key: model, thinking, instructions, web search and what it has used. */
@Composable
fun AiInfoScreen(key: String) {
    val acc = Store.account(key.substringBefore('|')) ?: return
    val chats by Store.chats.collectAsState(); val c = chats[acc.id]?.firstOrNull { it.key == key }
    val meta by Store.meta.collectAsState(); val m = meta[key] ?: ChatMeta()
    val v by Ai.changed.collectAsState(); val s = remember(v, key) { Ai.setup(key) }
    val now = remember(v, key) { Ai.modelOf(key) }
    var models by remember { mutableStateOf(Ai.knownModels(acc.id)) }; var err by remember { mutableStateOf("") }
    var all by remember { mutableStateOf(false) }; var dlg by remember { mutableStateOf("") }
    LaunchedEffect(acc.id) { withContext(Dispatchers.IO) { runCatching { Ai.models(acc) } }.onSuccess { models = it }.onFailure { err = it.message.orEmpty() } }
    val msgs by Store.messages.collectAsState(); val list = msgs[key].orEmpty()
    val ctx = LocalContext.current
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { u -> if (u != null) runCatching { ctx.contentResolver.openOutputStream(u)!!.use { o -> o.write(list.joinToString("\n\n") { (if (it.out) "**" + L("You") + ":** " else "") + it.text }.toByteArray()) } } }
    SubPage(L("Info")) {
        item { Column(Modifier.padding(horizontal = 26.dp, vertical = 6.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { NetTile(acc.network, 44.dp); Spacer(Modifier.width(14.dp)); Column { Text(c?.name() ?: acc.name, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2); Text("${acc.network.title} · ${models.firstOrNull { it.id == now }?.name ?: now}", color = Soft, fontSize = 13.5.sp) } } } }
        item { Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("${list.size}" to L("messages"), short(s.tokensIn) to L("tokens read"), short(s.tokensOut) to L("tokens written")).forEach { (a, b) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color.Black).border(1.dp, Color(0xFF232323), RoundedCornerShape(16.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(a, fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Text(b, color = Soft, fontSize = 12.sp, maxLines = 1) } }
        } }
        item { Header(L("Model")) }
        if (models.isEmpty()) item { Text(err.ifBlank { L("Loading…") }, Modifier.padding(horizontal = 28.dp, vertical = 8.dp), color = Soft) }
        items(models.let { l -> if (all) l else (l.filter { it.id == now } + l.take(5)).distinct() }, key = { it.id }) { x ->
            Row(Modifier.fillMaxWidth().clickable { Ai.edit(key) { it.copy(model = x.id) } }.padding(horizontal = 28.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(x.name, fontSize = 16.sp); Text(listOf(x.id.takeIf { it != x.name }.orEmpty(), if (x.room > 0) short(x.room) + " token" else "").filter { it.isNotEmpty() }.joinToString(" · "), color = Soft, fontSize = 12.5.sp) }
                if (x.id == now) Icon(Icons.Outlined.Check, null)
            }
        }
        if (models.size > 6) item { MenuRow(if (all) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (all) L("Show less") else L("All models") + " (${models.size})") { all = !all } }
        val e = models.firstOrNull { it.id == now }?.efforts.orEmpty()
        if (e.isNotEmpty()) { item { Header(L("Thinking effort")) }
            item { Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf("" to L("Automatic")) + e.map { it to when (it) { "low" -> L("Low"); "medium" -> L("Medium"); "high" -> L("High"); "xhigh" -> L("Very high"); else -> L("Maximum") } }).forEach { (id, n) -> val on = s.effort == id
                    Text(n, Modifier.clip(CircleShape).background(if (on) Color.White else Color.Black).clickable { Ai.edit(key) { it.copy(effort = id) } }.padding(horizontal = 16.dp, vertical = 9.dp), color = if (on) Color.Black else Color.White, fontSize = 14.5.sp) }
            } } }
        item { Header(L("Behaviour")) }
        item { MenuRow(Icons.Outlined.Description, L("Instructions"), s.rules.ifBlank { L("How it should answer in this chat") }.take(120)) { dlg = "rules" } }
        if (acc.network == Network.OPENCODE) item { MenuRow(Icons.Outlined.Code, L("GitHub repository"), app.booper.engine.OpenCode.repo(key).ifBlank { L("Choose one and it can read it and write to a branch of its own") }) { dlg = "repo" } }
        else if (acc.network != Network.CHATGPT) item { SwitchRow(Icons.Outlined.Language, L("Web search"), L("The provider may charge extra for searches"), s.web) { on -> Ai.edit(key) { it.copy(web = on) } } }
        item { Header(L("Conversation")) }
        item { MenuRow(Icons.Outlined.Edit, L("Rename")) { dlg = "name" } }
        item { SwitchRow(Icons.Outlined.NotificationsOff, L("Mute"), null, m.muted) { on -> Store.editMeta(key) { it.copy(muted = on) } } }
        item { SwitchRow(Icons.Outlined.Lock, L("Lock chat"), null, m.locked) { on -> Nav.auth(L("Locked chat")) { Store.editMeta(key) { it.copy(locked = on) } } } }
        item { MenuRow(Icons.Outlined.Description, L("Export chat")) { save.launch((c?.title ?: "chat").replace(Regex("[^\\p{L}\\p{N} ._-]"), "") + ".md") } }
        item { MenuRow(Icons.Outlined.Key, L("API key")) { Nav.push(Screen.Login(acc.id)) } }
        item { MenuRow(Icons.Outlined.Delete, L("Delete")) { dlg = "del" } }
    }
    when (dlg) {
        "rules", "name" -> { val name = dlg == "name"; var t by remember { mutableStateOf(if (name) c?.title.orEmpty() else s.rules) }
            AlertDialog({ dlg = "" }, containerColor = Color.Black, title = { Text(if (name) L("Rename") else L("Instructions")) }, text = { OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), singleLine = name, minLines = if (name) 1 else 5, maxLines = if (name) 1 else 12) },
                confirmButton = { TextButton({ if (name) { if (t.isNotBlank()) Store.setChatField(key) { it.copy(title = t.trim()) } } else Ai.edit(key) { it.copy(rules = t.trim()) }; dlg = "" }) { Text(L("Save")) } }, dismissButton = { TextButton({ dlg = "" }) { Text(L("Cancel")) } }) }
        "repo" -> { var repos by remember { mutableStateOf<List<String>?>(null) }; var why by remember { mutableStateOf("") }; var find by remember { mutableStateOf("") }
            LaunchedEffect(Unit) { if (app.booper.engine.GitHub.on) try { val a = org.json.JSONArray(app.booper.engine.GitHub.get("user/repos?sort=pushed&per_page=100")); repos = (0 until a.length()).map { a.getJSONObject(it).getString("full_name") } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { why = e.message ?: "GitHub" } }
            AlertDialog({ dlg = "" }, containerColor = Color.Black, title = { Text(L("GitHub repository")) }, text = { Column {
                if (!app.booper.engine.GitHub.on) Text(L("Sign in to GitHub first: Social, GitHub"), color = Soft)
                else { OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(L("Search")) })
                    if (repos == null) Text(why.ifBlank { L("Loading…") }, Modifier.padding(12.dp), color = Soft)
                    androidx.compose.foundation.lazy.LazyColumn { items((listOf("") + repos.orEmpty()).filter { find.isBlank() || it.contains(find.trim(), true) }) { r ->
                        Text(r.ifBlank { L("No repository") }, Modifier.fillMaxWidth().clickable { app.booper.engine.OpenCode.setRepo(key, r); dlg = "" }.padding(vertical = 12.dp), color = if (r == app.booper.engine.OpenCode.repo(key)) Color.White else Soft, fontSize = 15.sp) } } }
            } }, confirmButton = { TextButton({ dlg = "" }) { Text(L("Cancel")) } }) }
        "del" -> AlertDialog({ dlg = "" }, containerColor = Color.Black, title = { Text(L("Delete this conversation?")) }, confirmButton = { TextButton({ dlg = ""; Store.removeChat(key); Nav.home(); Toast.makeText(ctx, L("Deleted"), Toast.LENGTH_SHORT).show() }) { Text(L("Delete"), color = Color(0xFFFF5C6E)) } }, dismissButton = { TextButton({ dlg = "" }) { Text(L("Cancel")) } })
    }
}
