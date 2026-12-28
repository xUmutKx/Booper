package app.booper.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.outlined.Download
import android.content.Intent
import android.webkit.WebView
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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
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
internal fun AiHold(text: String, from: String, quote: ((String) -> Unit)?, modifier: Modifier = Modifier, mine: Boolean = false, remove: (() -> Unit)? = null, rewind: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var passOn by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(false) }
    val clip = LocalClipboardManager.current; val ctx = LocalContext.current
    val selecting = AiPick.picked.isNotEmpty(); val on = text in AiPick.picked
    // pushed to the right it goes into the box as what is answered
    var dx by remember { mutableFloatStateOf(0f) }
    val far = with(LocalDensity.current) { 64.dp.toPx() }
    val answer by rememberUpdatedState(quote)
    Column(Modifier.graphicsLayer { translationX = dx }.pointerInput(text) {
        sideways(can = { it > 0 && answer != null && AiPick.picked.isEmpty() }, onEnd = { if (dx >= far) answer?.invoke(text); dx = 0f }, onCancel = { dx = 0f }) { _, d -> dx = (dx + d).coerceIn(0f, far * 1.4f) }
    }.then(modifier).then(if (on) Modifier.border(2.dp, Color.White, RoundedCornerShape(18.dp)) else Modifier)
        .combinedClickable(onLongClick = { if (text.isNotBlank() && !selecting) menu = true }) { if (selecting) AiPick.flip(text) }) {
        CompositionLocalProvider(LocalHold provides true) { content() }
    }
    // the same menu as on a message of a chat: blurred behind, the words, the reactions and the rows on the message's own side
    if (menu) Dialog({ menu = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        fun done() { menu = false }
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                w.setDimAmount(0f)
                if (android.os.Build.VERSION.SDK_INT >= 31) { w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND); w.attributes = w.attributes.apply { blurBehindRadius = 60 } }
            }
        }
        val s by app.booper.data.Prefs.s.collectAsState()
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(interactionSource = null, indication = null) { done() }, contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).verticalScroll(rememberScrollState()), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                Box(Modifier.widthIn(max = 330.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black).border(1.dp, Color(0xFF3A3A3C), RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 9.dp)) {
                    Text(text.take(1500), color = Color.White, maxLines = 8, overflow = TextOverflow.Ellipsis, fontSize = s.msgFontSize.sp, lineHeight = (s.msgFontSize * 1.25f).sp)
                }
                Spacer(Modifier.height(6.dp))
                if (quote != null) Row(Modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    // as in a chat, only that a tap puts the emoji into the box, under what it answers
                    s.emojis().forEach { e -> Text(e, Modifier.clip(CircleShape).clickable { AiPick.tail = e; quote(text); done() }.padding(horizontal = 5.dp, vertical = 4.dp), fontSize = 22.sp) }
                }
                Spacer(Modifier.height(8.dp))
                Column(Modifier.width(218.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black).padding(vertical = 6.dp)) {
                    if (rewind != null) {
                        var sure by remember { mutableStateOf(false) }
                        PopRow(Icons.Outlined.Replay, if (sure) L("Yes, drop what came after") else L("Rewind to here")) { if (sure) { rewind(); done() } else sure = true }
                    }
                    PopRow(Icons.Outlined.CheckCircle, L("Select")) { AiPick.flip(text); done() }
                    PopRow(Icons.Outlined.ContentCopy, L("Copy")) { clip.setText(AnnotatedString(text)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show(); done() }
                    PopRow(Icons.Outlined.TextFields, L("Select text")) { pick = true; done() }
                    if (quote != null) PopRow(Icons.Outlined.FormatQuote, L("Add to reply")) { quote(text); done() }
                    if ("notes" !in MessageMenu.hidden()) PopRow(Icons.Outlined.Description, L("Save to my notes")) { Notes.add(text); Toast.makeText(ctx, L("Saved"), Toast.LENGTH_SHORT).show(); done() }
                    PopRow(Icons.AutoMirrored.Outlined.Forward, L("Forward")) { passOn = true; done() }
                    PopRow(Icons.Outlined.Share, L("Share")) { shareText(ctx, text); done() }
                    if (remove != null) {
                        var sure by remember { mutableStateOf(false) }
                        PopRow(Icons.Outlined.Delete, if (sure) L("Delete on this phone") else L("Delete"), danger = true) { if (sure) { remove(); done() } else sure = true }
                    }
                }
            }
        }
    }
    if (pick) AlertDialog({ pick = false }, { TextButton({ pick = false }) { Text(L("Close")) } }, containerColor = Color.Black,
        text = { SelectionContainer { Text(text, Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), color = Color.White, fontSize = 15.5.sp) } })
    if (passOn) ChatPicker(L("Forward"), L("Send"), sending = true, onDismiss = { passOn = false }) { to ->
        passOn = false; ForwardTo.run(from, app.booper.data.Message("ai" + System.nanoTime(), false, text), to)
    }
}

/** Messages of AI conversations that were deleted here, one's own and the answers; the assistant itself still has them. */
internal object AiGone {
    private val all by lazy { mutableStateOf(app.booper.data.Extra.text("ai_gone").split(',').filter { it.isNotEmpty() }.toSet()) }
    private fun save(s: Set<String>) { all.value = s; app.booper.data.Extra.put("ai_gone", s.joinToString(",")) }
    private fun marks(talk: String, id: String, text: String) = listOfNotNull(app.booper.engine.Engine.hash("$talk|$id"),
        // a page may name the same message anew the next time; a short one ("yes") could be another one with the same words
        if (text.length >= 40) app.booper.engine.Engine.hash("$talk|t|$text") else null)
    fun add(talk: String, id: String, text: String) = save((all.value + marks(talk, id, text)).toList().takeLast(3000).toSet())
    fun has(talk: String, id: String, text: String): Boolean = all.value.isNotEmpty() && marks(talk, id, text).any { it in all.value }
}

/** The quoted words as they are put into the box. */
internal fun quoted(what: String, typed: String) = what.trim().take(600).lines().joinToString("\n") { "> $it" } + "\n\n" + typed + AiPick.tail.also { AiPick.tail = "" }

/** Several messages of an AI conversation at once. */
internal object AiPick {
    val picked = mutableStateListOf<String>()
    /** An emoji that was tapped: it goes into the box behind the quote. */
    var tail = ""
    fun flip(t: String) { if (!picked.remove(t) && t.isNotBlank()) picked.add(t) }
}

/** What can be done with the ticked messages; stands above the box. */
@Composable
internal fun AiPickBar(answer: (List<String>) -> Unit) {
    DisposableEffect(Unit) { onDispose { AiPick.picked.clear() } }
    if (AiPick.picked.isEmpty()) return
    val clip = LocalClipboardManager.current; val ctx = LocalContext.current
    androidx.activity.compose.BackHandler { AiPick.picked.clear() }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(24.dp)).background(Color.Black).border(1.dp, Color(0xFF3A3A3C), RoundedCornerShape(24.dp)).padding(horizontal = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        IconButton({ AiPick.picked.clear() }) { Icon(Icons.Outlined.Close, L("Cancel"), tint = Color.White) }
        Text("${AiPick.picked.size}", Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
        IconButton({ answer(AiPick.picked.toList()); AiPick.picked.clear() }) { Icon(Icons.Outlined.FormatQuote, L("Add to reply"), tint = Color.White) }
        IconButton({ clip.setText(AnnotatedString(AiPick.picked.joinToString("\n\n"))); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show(); AiPick.picked.clear() }) { Icon(Icons.Outlined.ContentCopy, L("Copy"), tint = Color.White) }
        IconButton({ shareText(ctx, AiPick.picked.joinToString("\n\n")); AiPick.picked.clear() }) { Icon(Icons.Outlined.Share, L("Share"), tint = Color.White) }
    }
}

private fun artifactName(title: String, kind: String): String {
    val name = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(60).ifBlank { "artifact" }
    val end = when (kind) { "html", "svg", "md" -> kind; "python" -> "py"; "javascript" -> "js"; "typescript" -> "ts"; "kotlin" -> "kt"; else -> "txt" }
    return if (name.endsWith(".$end", true) || Regex("\\.[a-zA-Z0-9]{1,5}$").containsMatchIn(name)) name else "$name.$end"
}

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
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        WholeScreen()
        Column(Modifier.fillMaxSize().background(Color.Black).padding(bars)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(close) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
                Text(title, Modifier.weight(1f), color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (page || kind == "md") TextButton({ source = !source }) { Text(if (source) L("Preview") else L("Code"), color = Color.White) }
                IconButton({ clip.setText(AnnotatedString(content)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show() }) { Icon(Icons.Outlined.ContentCopy, L("Copy"), tint = Color.White) }
                IconButton({ shareText(ctx, content) }) { Icon(Icons.Outlined.Share, L("Share"), tint = Color.White) }
                IconButton({ keepBytes(ctx, artifactName(title, kind), content.toByteArray()) }) { Icon(Icons.Outlined.Download, L("Save"), tint = Color.White) }
            }
            when {
                source -> PinchText { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) { CodeBlock(content, kind) } }
                page -> AndroidView({ c ->
                    WebView(c).apply {
                        // what was written by a model gets no hand on the phone: no files, no bridge
                        settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false
                        settings.builtInZoomControls = true; settings.displayZoomControls = false; settings.useWideViewPort = true; settings.loadWithOverviewMode = true
                        loadDataWithBaseURL(null, content, "text/html", "utf-8", null)
                    }
                }, Modifier.fillMaxSize(), onRelease = { it.destroy() })
                else -> PinchText { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { MarkdownText(content) } }
            }
        }
    }
}

/** What is on the clipboard as files: a copied photo or document. */
internal fun clipFiles(ctx: android.content.Context): List<android.net.Uri> {
    val c = (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip ?: return emptyList()
    return (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri }
}

