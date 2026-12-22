package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PhoneMissed
import androidx.compose.material.icons.outlined.Poll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** An attachment as it reads in a chat preview: drawn icon (or "PDF" tag) plus a label, never an emoji. */
data class Attachment(val icon: ImageVector?, val label: String)

private fun fileAttachment(name: String): Attachment = when (name.substringAfterLast('.', "").lowercase()) {
    "apk", "apks", "xapk" -> Attachment(Icons.Outlined.Android, name)
    "pdf" -> Attachment(null, name)
    "zip", "rar", "7z" -> Attachment(Icons.Outlined.FolderZip, name)
    "jpg", "jpeg", "png", "webp", "heic", "gif" -> Attachment(Icons.Outlined.Photo, name)
    "mp4", "mkv", "mov", "webm" -> Attachment(Icons.Outlined.Movie, name)
    "mp3", "m4a", "ogg", "wav", "flac", "opus" -> Attachment(Icons.Outlined.MusicNote, name)
    else -> Attachment(Icons.Outlined.Description, name)
}

/** Recognises attachment previews from every network, including the older emoji forms. */
fun attachmentOf(text: String): Attachment? {
    val t = text.trim()
    fun after(vararg p: String) = p.firstOrNull { t.startsWith(it) }?.let { t.removePrefix(it).trim() }
    after("File: ", "📄", "📎")?.let { return fileAttachment(it.ifBlank { "file" }) }
    after("📷", "🖼️", "🖼")?.let { return Attachment(Icons.Outlined.Photo, it.ifBlank { L("Photo") }) }
    after("🎥", "🎬", "📹")?.let { return Attachment(Icons.Outlined.Videocam, it.ifBlank { L("Video") }) }
    after("🎤", "🎙️", "🎙")?.let { return Attachment(Icons.Outlined.Mic, it.ifBlank { L("Voice message") }) }
    after("📍")?.let { return Attachment(Icons.Outlined.Place, it.ifBlank { L("Location") }) }
    after("👤")?.let { return Attachment(Icons.Outlined.Person, it) }
    after("Poll: ", L("Poll") + ": ")?.let { return Attachment(Icons.Outlined.Poll, it) }
    return when (t) {
        "Location", L("Location") -> Attachment(Icons.Outlined.Place, L("Location"))
        "Live location", L("Live location") -> Attachment(Icons.Outlined.Place, L("Live location"))
        "Missed voice call", L("Missed voice call") -> Attachment(Icons.Outlined.PhoneMissed, L("Missed voice call"))
        "Missed video call", L("Missed video call") -> Attachment(Icons.Outlined.PhoneMissed, L("Missed video call"))
        "Photo" -> Attachment(Icons.Outlined.Photo, L("Photo"))
        "Video" -> Attachment(Icons.Outlined.Videocam, L("Video"))
        "Voice message" -> Attachment(Icons.Outlined.Mic, L("Voice message"))
        "Sticker" -> Attachment(Icons.Outlined.StickyNote2, L("Sticker"))
        else -> null
    }
}

/** A chat-list preview line; [locked] replaces the content. */
@Composable
fun PreviewText(text: String, locked: Boolean, maxLines: Int, color: Color, modifier: Modifier = Modifier, thumb: Any? = null, video: Boolean = false, after: Boolean = false) {
    val sender = Regex("^([^:\n]{1,32}): ").find(text)?.takeIf { attachmentOf(text) == null }
    val body = if (sender != null) text.substring(sender.range.last + 1) else text
    val a = if (locked) Attachment(Icons.Outlined.Lock, L("Locked chat")) else attachmentOf(body)
    // a reaction: the text, then the picture it is about
    if (after && thumb != null && !locked) {
        val pic = mapOf("p" to InlineTextContent(Placeholder(2.6.em, 2.6.em, PlaceholderVerticalAlign.TextCenter)) { Thumb(thumb, null, video) })
        Text(buildAnnotatedString { append(text.trimEnd() + " "); appendInlineContent("p", " ") }, modifier, inlineContent = pic, fontSize = 14.sp, lineHeight = 38.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis, color = color)
        return
    }
    if (a == null) { Text(text, modifier, fontSize = 14.sp, lineHeight = 19.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis, color = color); return }
    val line = buildAnnotatedString {
        if (sender != null && !locked) append(sender.value)
        appendInlineContent("i", " ")
        // with the picture itself there is nothing left to name
        if (thumb == null || locked) append(" " + a.label)
    }
    val picture = thumb.takeUnless { locked }
    val width = if (picture != null) 2.6.em else if (a.icon == null) 2.3.em else 1.15.em
    val height = if (picture != null) 2.6.em else 1.15.em
    val inline = mapOf("i" to InlineTextContent(Placeholder(width, height, PlaceholderVerticalAlign.TextCenter)) {
        if (picture != null) Thumb(picture, a.label, video)
        else if (a.icon != null) Icon(a.icon, null, Modifier.size(16.dp), tint = color)
        else Box(Modifier.border(1.dp, color, RoundedCornerShape(3.dp)), contentAlignment = Alignment.Center) {
            Text("PDF", fontSize = 9.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        }
    })
    Text(line, modifier, inlineContent = inline, fontSize = 14.sp, lineHeight = if (picture != null) 38.sp else 19.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis, color = color)
}

@Composable
private fun Thumb(model: Any, label: String?, video: Boolean) = Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
    coil.compose.AsyncImage(model, label, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
    if (video) Icon(Icons.Outlined.PlayArrow, null, Modifier.size(20.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp)), tint = Color.White)
}
