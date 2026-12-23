package app.booper.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine

/** A piece of an answer: [kind] is p, h1..h6, li, q, code, table or hr. */
internal data class MdPart(val kind: String, val text: String, val mark: String = "", val deep: Int = 0, val rows: List<List<String>> = emptyList())

internal fun markdownParts(src: String): List<MdPart> {
    val out = ArrayList<MdPart>(); val para = ArrayList<String>()
    fun flush() { if (para.isNotEmpty()) { out += MdPart("p", para.joinToString("\n")); para.clear() } }
    val lines = src.replace("\r", "").split('\n'); var i = 0
    val item = Regex("^(\\s*)([-*+]|\\d{1,3}[.)])\\s+(.*)$"); val head = Regex("^(#{1,6})\\s+(.*?)\\s*#*$"); val rule = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$"); val sep = Regex("^\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$")
    fun cells(l: String) = l.trim().removePrefix("|").removeSuffix("|").split(Regex("(?<!\\\\)\\|")).map { it.trim().replace("\\|", "|") }
    while (i < lines.size) {
        val l = lines[i]; val t = l.trimStart()
        when {
            t.startsWith("```") || t.startsWith("~~~") -> {
                flush(); val end = t.takeWhile { it == t[0] }; val code = ArrayList<String>(); i++
                while (i < lines.size && !(lines[i].trim().startsWith(end) && lines[i].trim().all { it == end[0] })) code += lines[i++]
                out += MdPart("code", code.joinToString("\n"), t.drop(end.length).trim().substringBefore(' '))
            }
            l.isBlank() -> flush()
            rule.matches(l) -> { flush(); out += MdPart("hr", "") }
            head.matches(t) -> { flush(); val m = head.find(t)!!; out += MdPart("h" + m.groupValues[1].length, m.groupValues[2]) }
            '|' in l && i + 1 < lines.size && '|' in lines[i + 1] && sep.matches(lines[i + 1]) -> {
                flush(); val rows = arrayListOf(cells(l)); i += 2
                while (i < lines.size && '|' in lines[i] && lines[i].isNotBlank()) rows += cells(lines[i++])
                out += MdPart("table", "", rows = rows); i--
            }
            t.startsWith(">") -> { flush(); val q = ArrayList<String>(); while (i < lines.size && lines[i].trimStart().startsWith(">")) q += lines[i++].trimStart().drop(1).removePrefix(" "); out += MdPart("q", q.joinToString("\n")); i-- }
            item.matches(l) -> { flush(); val m = item.find(l)!!; val n = m.groupValues[2]; out += MdPart("li", m.groupValues[3], if (n[0].isDigit()) n else "•", (m.groupValues[1].replace("\t", "    ").length / 2).coerceAtMost(4)) }
            // a line that goes on under a point belongs to it
            l.startsWith("  ") && para.isEmpty() && out.lastOrNull()?.kind == "li" && i > 0 && lines[i - 1].isNotBlank() -> out[out.lastIndex] = out.last().let { it.copy(text = it.text + "\n" + t) }
            else -> para += l
        }
        i++
    }
    flush(); return out
}

private val inline = Regex("(`+)(.+?)\\1|\\*\\*(.+?)\\*\\*|__(.+?)__|~~(.+?)~~|\\[([^\\]\\n]+)]\\((https?://[^)\\s]+)[^)]*\\)|(https?://[^\\s<>)\\]]+)|(?<![\\w*])\\*([^*\\s][^*\\n]*?)\\*(?!\\w)|(?<!\\w)_([^_\\s][^_\\n]*?)_(?!\\w)", RegexOption.DOT_MATCHES_ALL)

internal fun markdownInline(t: String, link: Color): AnnotatedString = buildAnnotatedString { marks(t, link, 0) }
private fun AnnotatedString.Builder.marks(t: String, link: Color, deep: Int) {
    var at = 0
    fun url(u: String, name: AnnotatedString.Builder.() -> Unit) = withLink(LinkAnnotation.Clickable(u, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline))) {
        runCatching { Engine.appContext().startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { name() }
    if (deep < 4) inline.findAll(t).forEach { m ->
        append(t.substring(at, m.range.first)); at = m.range.last + 1
        val g = m.groups
        when {
            g[2] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0xFF1C1C1C), color = Color(0xFFE8B49F), fontSize = 14.sp)) { append(g[2]!!.value.trim()) }
            g[3] != null || g[4] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { marks((g[3] ?: g[4])!!.value, link, deep + 1) }
            g[5] != null -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { marks(g[5]!!.value, link, deep + 1) }
            g[6] != null -> url(g[7]!!.value) { append(g[6]!!.value) }
            g[8] != null -> { val u = g[8]!!.value.trimEnd('.', ',', ';', ':', '!', '?'); url(u) { append(u) }; append(g[8]!!.value.substring(u.length)) }
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { marks((g[9] ?: g[10])!!.value, link, deep + 1) }
        }
    }
    append(t.substring(at))
}

@Composable
fun CodeBlock(text: String, lang: String = "") {
    val clip = LocalClipboardManager.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0B0B0B)).border(1.dp, Color(0xFF242424), RoundedCornerShape(14.dp))) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(lang, Modifier.weight(1f), color = Color(0xFF8A8A8E), fontSize = 12.sp)
            Icon(Icons.Outlined.ContentCopy, L("Copy"), Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).clickable { clip.setText(AnnotatedString(text)) }.padding(8.dp), tint = Color(0xFF8A8A8E))
        }
        SelectionContainer { Text(text, Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 12.dp), color = Color(0xFFE4E4E4), fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp, softWrap = false) }
    }
}

@Composable
fun MarkdownText(src: String, size: Float = 16f, color: Color = Color.White) {
    val link = Color(0xFF7FB2FF)
    val parts = remember(src) { markdownParts(src) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        parts.forEach { p ->
            val t = if (p.kind == "code" || p.kind == "table") AnnotatedString("") else remember(p.text) { markdownInline(p.text, link) }
            when (p.kind) {
                "code" -> CodeBlock(p.text, p.mark)
                "hr" -> Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Color(0xFF2A2A2A)))
                "li" -> Row(Modifier.padding(start = (p.deep * 16).dp)) {
                    Text(p.mark, Modifier.width(if (p.mark == "•") 18.dp else 28.dp), color = Color(0xFF9A9A9E), fontSize = size.sp, lineHeight = (size * 1.45f).sp)
                    SelectionContainer { Text(t, color = color, fontSize = size.sp, lineHeight = (size * 1.45f).sp) }
                }
                "q" -> Text(t, Modifier.border(0.dp, Color.Transparent).padding(start = 14.dp), color = Color(0xFFB5B5B9), fontStyle = FontStyle.Italic, fontSize = size.sp, lineHeight = (size * 1.45f).sp)
                "table" -> Column(Modifier.horizontalScroll(rememberScrollState()).clip(RoundedCornerShape(12.dp)).border(1.dp, Color(0xFF2A2A2A), RoundedCornerShape(12.dp))) {
                    val n = p.rows.maxOf { it.size }
                    val wide = (0 until n).map { c -> (p.rows.maxOf { it.getOrElse(c) { "" }.length } * 8 + 24).coerceIn(60, 220) }
                    p.rows.forEachIndexed { r, row -> Row(Modifier.background(if (r == 0) Color(0xFF141414) else Color.Transparent)) {
                        (0 until n).forEach { c -> Text(markdownInline(row.getOrElse(c) { "" }, link), Modifier.width(wide[c].dp).padding(horizontal = 12.dp, vertical = 8.dp), color = color, fontSize = 14.sp, fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal) }
                    } }
                }
                "p" -> SelectionContainer { Text(t, color = color, fontSize = size.sp, lineHeight = (size * 1.45f).sp) }
                else -> { val big = when (p.kind) { "h1" -> 1.45f; "h2" -> 1.28f; "h3" -> 1.14f; else -> 1.04f }; Text(t, Modifier.padding(top = 4.dp), color = color, fontWeight = FontWeight.Bold, fontSize = (size * big).sp, lineHeight = (size * big * 1.3f).sp) }
            }
        }
    }
}
