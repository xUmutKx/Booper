package app.booper.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Chat
import app.booper.data.ChatMeta
import app.booper.data.Label
import app.booper.data.Store

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderTab(text: String, on: Boolean, count: Int = 0, faint: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.clip(shape).background(if (on) c.onBackground else Color.Transparent).border(1.dp, c.onBackground.copy(alpha = if (on) 0f else if (faint) 0.18f else 0.32f), shape)
        .combinedClickable(onClick = onClick, onLongClick = onLong).padding(horizontal = 15.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val fg = (if (on) c.background else c.onBackground).copy(alpha = if (faint) 0.6f else 1f)
        Text(text, color = fg, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
        if (count > 0) { Spacer(Modifier.width(7.dp)); Text("$count", color = fg.copy(alpha = 0.75f), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

/** Folders above the inbox. A folder is a label: a chat can be in several, and stays in the inbox. */
@Composable
fun FolderBar(all: List<Chat>, meta: Map<String, ChatMeta>, labels: List<Label>) {
    var menu by remember { mutableStateOf<String?>(null) }
    var fill by remember { mutableStateOf<Label?>(null) }
    var rename by remember { mutableStateOf<Label?>(null) }
    var gone by remember { mutableStateOf<Label?>(null) }
    // so many people or groups wait, not so many messages; a merged person counts once
    fun waiting(id: String) = all.filter { c -> val m = meta[c.key]; m != null && id in m.labels && !m.hidden && !m.lowPriority && (c.unread > 0 || m.markedUnread) }.distinctBy { c -> meta[c.key]?.link?.ifBlank { null } ?: c.key }.size
    LazyRow(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { FolderTab(L("All"), Ui.space == "inbox") { Ui.space = "inbox" } }
        items(labels, key = { it.id }) { l ->
            Box {
                FolderTab(l.name, Ui.space == "label:${l.id}", waiting(l.id), onLong = { menu = l.id }) { Ui.space = if (Ui.space == "label:${l.id}") "inbox" else "label:${l.id}" }
                DropdownMenu(menu == l.id, { menu = null }) {
                    DropdownMenuItem({ Text(L("Choose chats")) }, { menu = null; fill = l }, leadingIcon = { Icon(Icons.Outlined.Checklist, null, Modifier.size(21.dp)) })
                    DropdownMenuItem({ Text(L("Rename")) }, { menu = null; rename = l }, leadingIcon = { Icon(Icons.Outlined.Edit, null, Modifier.size(21.dp)) })
                    DropdownMenuItem({ Text(L("Delete folder")) }, { menu = null; gone = l }, leadingIcon = { Icon(Icons.Outlined.Delete, null, Modifier.size(21.dp)) })
                }
            }
        }
        // the usual ones, until there is a folder
        if (labels.isEmpty()) items(listOf("Work", "Family", "School"), key = { it }) { n -> FolderTab("+ " + L(n), false, faint = true) { fill = Store.addLabel(L(n), labelColors[listOf("Work", "Family", "School").indexOf(n)]) } }
        item { FolderTab("+", false, faint = true) { Ui.labelDialog = true } }
    }
    fill?.let { l ->
        val had = remember(l.id) { Store.meta.value.filterValues { l.id in it.labels }.keys.toSet() }
        ChatPicker(l.name, L("Done"), start = had, allowNone = true, onDismiss = { fill = null }) { now ->
            // all ids of a merged person go along; the picker shows only one of them
            val on = now.flatMap { Store.linked(it) + it }.toSet()
            (had - on).forEach { k -> Store.editMeta(k) { it.copy(labels = it.labels - l.id) } }
            (on - had).forEach { k -> Store.editMeta(k) { it.copy(labels = it.labels + l.id) } }
            fill = null; Ui.space = "label:${l.id}"
        }
    }
    rename?.let { l ->
        var t by remember(l.id) { mutableStateOf(l.name) }
        AlertDialog(onDismissRequest = { rename = null }, title = { Text(L("Rename")) }, text = { OutlinedTextField(t, { t = it }, singleLine = true) },
            dismissButton = { TextButton({ rename = null }) { Text(L("Cancel")) } },
            confirmButton = { TextButton({ if (t.isNotBlank()) Store.renameLabel(l.id, t.trim()); rename = null }) { Text(L("Done")) } })
    }
    gone?.let { l ->
        AlertDialog(onDismissRequest = { gone = null }, title = { Text(L("Delete folder")) }, text = { Text(L("The chats in it stay.")) },
            dismissButton = { TextButton({ gone = null }) { Text(L("Cancel")) } },
            confirmButton = { TextButton({ if (Ui.space == "label:${l.id}") Ui.space = "inbox"; Store.removeLabel(l.id); gone = null }) { Text(L("Delete")) } })
    }
}
