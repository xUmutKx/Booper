package app.booper.ui

import android.content.Intent
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Forward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Set where a long press belongs to the message around: the text in it then does not start a selection. */
val LocalHold = compositionLocalOf { false }

private fun shareText(ctx: android.content.Context, text: String) {
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
}

/** A message of an AI conversation: a long press brings what can be done with it. [from]: the account it is forwarded out of. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AiHold(text: String, from: String, quote: ((String) -> Unit)?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var passOn by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(false) }
    val clip = LocalClipboardManager.current; val ctx = LocalContext.current
    Column(modifier.combinedClickable(onLongClick = { if (text.isNotBlank()) menu = true }) { }) {
        CompositionLocalProvider(LocalHold provides true) { content() }
    }
    // the menu of a chat message: the words float in the middle, the rows under them
    if (menu) Floating({ menu = false }) {
        fun done() { menu = false }
        Column(Modifier.widthIn(max = 330.dp).heightIn(max = 300.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF151515)).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(text.take(1500), color = Color.White, fontSize = 15.sp, lineHeight = 21.sp)
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.width(230.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black).border(1.dp, Color(0xFF222222), RoundedCornerShape(20.dp)).padding(vertical = 6.dp)) {
            PopRow(Icons.Outlined.ContentCopy, L("Copy")) { clip.setText(AnnotatedString(text)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show(); done() }
            PopRow(Icons.Outlined.TextFields, L("Select text")) { pick = true; done() }
            if (quote != null) PopRow(Icons.Outlined.FormatQuote, L("Add to reply")) { quote(text); done() }
            PopRow(Icons.AutoMirrored.Outlined.Forward, L("Forward")) { passOn = true; done() }
            PopRow(Icons.Outlined.Share, L("Share")) { shareText(ctx, text); done() }
            PopRow(Icons.Outlined.Description, L("Save to my notes")) { Notes.add(text); Toast.makeText(ctx, L("Saved"), Toast.LENGTH_SHORT).show(); done() }
        }
    }
    if (pick) AlertDialog({ pick = false }, { TextButton({ pick = false }) { Text(L("Close")) } }, containerColor = Color.Black,
        text = { SelectionContainer { Text(text, Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), color = Color.White, fontSize = 15.5.sp) } })
    if (passOn) ChatPicker(L("Forward"), L("Send"), sending = true, onDismiss = { passOn = false }) { to ->
        passOn = false; ForwardTo.run(from, app.booper.data.Message("ai" + System.nanoTime(), false, text), to)
    }
}

/** The quoted words as they are put into the box. */
internal fun quoted(what: String, typed: String) = what.trim().take(600).lines().joinToString("\n") { "> $it" } + "\n\n" + typed

/** A document or page the assistant made (an artifact): a card in the conversation that opens it. */
@Composable
internal fun ArtifactCard(title: String, kind: String, content: String) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF121212)).border(1.dp, Color(0xFF262626), RoundedCornerShape(16.dp)).clickable { open = true }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Description, null, tint = Color.White)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(L("Tap to open"), color = Color(0xFF8A8A8E), fontSize = 12.5.sp)
        }
    }
    if (open) ArtifactView(title, kind, content) { open = false }
}

@Composable
private fun ArtifactView(title: String, kind: String, content: String, close: () -> Unit) {
    val clip = LocalClipboardManager.current; val ctx = LocalContext.current
    val page = kind == "html" || kind == "svg"
    var source by remember { mutableStateOf(!page && kind != "md") }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(close) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
                Text(title, Modifier.weight(1f), color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (page || kind == "md") TextButton({ source = !source }) { Text(if (source) L("Preview") else L("Code"), color = Color.White) }
                IconButton({ clip.setText(AnnotatedString(content)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show() }) { Icon(Icons.Outlined.ContentCopy, L("Copy"), tint = Color.White) }
                IconButton({ shareText(ctx, content) }) { Icon(Icons.Outlined.Share, L("Share"), tint = Color.White) }
            }
            when {
                source -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) { CodeBlock(content, kind) }
                page -> AndroidView({ c ->
                    WebView(c).apply {
                        // what was written by a model gets no hand on the phone: no files, no bridge
                        settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false
                        loadDataWithBaseURL(null, content, "text/html", "utf-8", null)
                    }
                }, Modifier.fillMaxSize(), onRelease = { it.destroy() })
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { MarkdownText(content) }
            }
        }
    }
}

/** What is on the clipboard as files: a copied photo or document. */
internal fun clipFiles(ctx: android.content.Context): List<android.net.Uri> {
    val c = (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip ?: return emptyList()
    return (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri }
}

/** Ctrl+V with a photo or file on the clipboard attaches it; with text it pastes as always. */
internal fun Modifier.pasteFiles(ctx: android.content.Context, take: (List<android.net.Uri>) -> Unit): Modifier = onPreviewKeyEvent { e ->
    if (e.type != KeyEventType.KeyDown || !e.isCtrlPressed || e.key != Key.V) return@onPreviewKeyEvent false
    val l = clipFiles(ctx)
    if (l.isNotEmpty()) take(l)
    l.isNotEmpty()
}
