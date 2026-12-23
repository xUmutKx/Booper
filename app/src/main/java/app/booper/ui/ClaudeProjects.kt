package app.booper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.ClaudeApp
import app.booper.engine.ClaudeProject
import app.booper.engine.ClaudeRow

private val Faint = Color(0xFF9A9A9A)

/** What holding a tab of the bottom bar shows: the latest of it, a new one, and whether Projects has a tab. */
@Composable
internal fun TabPeek(app: ClaudeApp, accId: String, tab: String, name: String, open: Boolean, close: () -> Unit) {
    DropdownMenu(open, close, containerColor = Color.Black, shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF333333))) {
        Text(name, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), color = Faint, fontSize = 13.sp)
        val rows = when (tab) { "chat" -> app.chats.filter { it.id !in app.away }; "code" -> app.sessions; "duet" -> app.spaces; else -> emptyList() }
        rows.take(4).forEach { r ->
            DropdownMenuItem({ Text(r.title, Modifier.widthIn(max = 230.dp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                { close(); Nav.push(Screen.ClaudeTalk(accId, r.kind, r.id, r.org)) }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Chat, null, Modifier.size(19.dp), tint = Color.White) })
        }
        if (tab == "projects") app.projects.take(4).forEach { p ->
            DropdownMenuItem({ Text(p.name, Modifier.widthIn(max = 230.dp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                { close(); app.opened = p }, leadingIcon = { Icon(Icons.Outlined.Folder, null, Modifier.size(19.dp), tint = Color.White) })
        }
        HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = Color(0xFF333333))
        if (tab == "chat" || tab == "code") DropdownMenuItem({ Text(L(if (tab == "code") "New session" else "New chat"), color = Color.White) },
            { close(); Nav.push(Screen.ClaudeTalk(accId, tab, "", "")) }, leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(19.dp), tint = Color.White) })
        DropdownMenuItem({ Text(L("Projects tab"), color = Color.White) }, { app.offerProjects(!app.showProjects); close() },
            leadingIcon = { Icon(Icons.Outlined.Folder, null, Modifier.size(19.dp), tint = Color.White) },
            trailingIcon = { if (app.showProjects) Icon(Icons.Outlined.Check, L("On"), Modifier.size(18.dp), tint = Color.White) })
    }
}

@Composable
internal fun ProjectLine(p: ClaudeProject, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Folder, null, Modifier.size(22.dp), tint = Color.White); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, color = Color.White, fontSize = 16.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.about.isNotBlank()) Text(p.about, color = Faint, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

/** One project: a new chat in it, its settings and its chats. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectSheet(app: ClaudeApp, accId: String, p: ClaudeProject, done: () -> Unit) {
    var chats by remember(p.id) { mutableStateOf<List<ClaudeRow>>(emptyList()) }
    var edit by remember { mutableStateOf(false) }
    LaunchedEffect(p.id) { app.run { chats = app.projectChats(p) } }
    if (edit) { ProjectSettings(app, p) { edit = false; done() }; return }
    ModalBottomSheet(done, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
            Text(p.name, Modifier.padding(horizontal = 24.dp, vertical = 6.dp), fontSize = 20.sp)
            MenuRow(Icons.Outlined.Add, L("New chat")) {
                val no = System.nanoTime(); app.talk("", "chat", p.org, false, no).project = p.id; done()
                Nav.push(Screen.ClaudeTalk(accId, "chat", "", p.org, no = no))
            }
            MenuRow(Icons.Outlined.Settings, L("Project settings")) { edit = true }
            chats.forEach { r -> MenuRow(Icons.AutoMirrored.Outlined.Chat, r.title) { done(); Nav.push(Screen.ClaudeTalk(accId, r.kind, r.id, r.org)) } }
        }
    }
}

@Composable
private fun ProjectSettings(app: ClaudeApp, p: ClaudeProject, done: () -> Unit) {
    var name by remember { mutableStateOf(p.name) }
    var about by remember { mutableStateOf(p.about) }
    var rules by remember { mutableStateOf<String?>(null) }
    // the instructions are only saved once they have been read, so nothing is wiped by a slow answer
    LaunchedEffect(p.id) { app.run { rules = app.instructions(p) } }
    AlertDialog(done, containerColor = Color.Black, title = { Text(L("Project settings")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(L("Name")) })
            OutlinedTextField(about, { about = it }, Modifier.fillMaxWidth(), label = { Text(L("Description")) })
            OutlinedTextField(rules.orEmpty(), { rules = it }, Modifier.fillMaxWidth(), enabled = rules != null, minLines = 4, maxLines = 10, label = { Text(L("Instructions")) })
        }
    }, confirmButton = { TextButton({ val r = rules ?: return@TextButton; app.run { app.saveProject(p, name.trim(), about.trim(), r); app.loadProjects() }; done() }, enabled = rules != null && name.isNotBlank()) { Text(L("Save")) } },
        dismissButton = { TextButton(done) { Text(L("Cancel")) } })
}
