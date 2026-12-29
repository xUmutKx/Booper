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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

/** The text around is one selection already, so "select all" takes every paragraph of it. */
internal val LocalWhole = androidx.compose.runtime.compositionLocalOf { false }
private val picture = Regex("^!\\[([^\\]]*)]\\((https?://[^)\\s]+)[^)]*\\)$")

/** A piece of an answer: [kind] is p, h1..h6, li, q, code, table, hr or img. */
internal data class MdPart(val kind: String, val text: String, val mark: String = "", val deep: Int = 0, val rows: List<List<String>> = emptyList())

internal fun markdownParts(raw: String): List<MdPart> {
    val src = plainTags(raw)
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
            picture.matches(t.trimEnd()) -> { flush(); val m = picture.find(t.trimEnd())!!; out += MdPart("img", m.groupValues[2], m.groupValues[1]) }
            rule.matches(l) -> { flush(); out += MdPart("hr", "") }
            head.matches(t) -> { flush(); val m = head.find(t)!!; out += MdPart("h" + m.groupValues[1].length, m.groupValues[2].replace(cellPicture, "").trim()) }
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

private val cellPicture = Regex("!\\[([^\\]\\n]*)]\\((https?://[^)\\s]+)[^)]*\\)")
private val inline = Regex("(`+)(.+?)\\1|\\*\\*(.+?)\\*\\*|__(.+?)__|~~(.+?)~~|\\[([^\\]\\n]+)]\\((https?://[^)\\s]+)[^)]*\\)|(https?://[^\\s<>)\\]]+)|(?<![\\w*])\\*([^*\\s][^*\\n]*?)\\*(?!\\w)|(?<!\\w)_([^_\\s][^_\\n]*?)_(?!\\w)", RegexOption.DOT_MATCHES_ALL)

/** A screen that opens some links itself says so here. */
internal val LocalLink = androidx.compose.runtime.staticCompositionLocalOf<((String) -> Unit)?> { null }

/** [open] takes a tapped link instead of the browser. */
internal fun markdownInline(t: String, link: Color, open: ((String) -> Unit)? = null): AnnotatedString = buildAnnotatedString { marks(t.replace(cellPicture) { "[" + it.groupValues[1] + "](" + it.groupValues[2] + ")" }, link, 0, open) }
private fun AnnotatedString.Builder.marks(t: String, link: Color, deep: Int, open: ((String) -> Unit)? = null) {
    var at = 0
    fun url(u: String, name: AnnotatedString.Builder.() -> Unit) = withLink(LinkAnnotation.Clickable(u, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline))) {
        if (open != null) open(u) else runCatching { Engine.appContext().startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { name() }
    if (deep < 4) inline.findAll(t).forEach { m ->
        append(t.substring(at, m.range.first)); at = m.range.last + 1
        val g = m.groups
        when {
            g[2] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0xFF1C1C1C), color = Color(0xFFE8B49F), fontSize = 14.sp)) { append(g[2]!!.value.trim()) }
            g[3] != null || g[4] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { marks((g[3] ?: g[4])!!.value, link, deep + 1, open) }
            g[5] != null -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { marks(g[5]!!.value, link, deep + 1, open) }
            g[6] != null -> url(g[7]!!.value) { val name = g[6]!!.value; if ('`' in name) withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp)) { append(name.replace("`", "")) } else append(name) }
            g[8] != null -> { val u = g[8]!!.value.trimEnd('.', ',', ';', ':', '!', '?'); url(u) { append(u) }; append(g[8]!!.value.substring(u.length)) }
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { marks((g[9] ?: g[10])!!.value, link, deep + 1, open) }
        }
    }
    append(t.substring(at))
}

@Composable
private fun MdPicture(url: String, about: String, modifier: Modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp), place: Alignment = Alignment.CenterStart) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var bad by remember(url) { mutableStateOf(false) }
    if (bad) { Text(markdownInline("[" + about.ifBlank { url.substringAfterLast('/') } + "](" + url + ")", Color(0xFF7FB2FF)), fontSize = 14.sp); return }
    val request = remember(url) {
        val b = coil.request.ImageRequest.Builder(ctx).data(url)
        // a picture inside a private repository is only given to who is signed in; the token goes to GitHub alone
        if (url.startsWith("https://raw.githubusercontent.com/")) app.booper.engine.GitHub.me?.let { b.addHeader("Authorization", "token " + it.token) }
        b.build()
    }
    coil.compose.AsyncImage(request, about, modifier, contentScale = androidx.compose.ui.layout.ContentScale.Inside,
        alignment = place, onError = { bad = true })
}

/**
 * A readme or issue of a GitHub repository as Markdown: its HTML put into Markdown's own words, and addresses
 * that are relative to the repository made whole. Code blocks are left as they are.
 */
internal fun githubText(src: String, repo: String, ref: String, dir: String = ""): String {
    val at = ref.ifBlank { "HEAD" }
    fun whole(u: String, pic: Boolean): String {
        if (u.startsWith("http") || u.startsWith("#") || u.startsWith("mailto:")) return u
        val path = if (u.startsWith("/")) u.trimStart('/') else (if (dir.isEmpty()) "" else "$dir/") + u.removePrefix("./")
        return if (pic) "https://raw.githubusercontent.com/$repo/$at/" + path.substringBefore('?') else "https://github.com/$repo/blob/$at/$path"
    }
    fun attr(tag: String, name: String) = Regex("\\b$name\\s*=\\s*(\"([^\"]*)\"|'([^']*)')", RegexOption.IGNORE_CASE).find(tag)?.let { it.groupValues[2].ifEmpty { it.groupValues[3] } }.orEmpty()
    val i = RegexOption.IGNORE_CASE
    fun plain(part: String): String {
        var s = part.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        s = s.replace(Regex("<img\\b[^>]*>", i)) { m -> val u = attr(m.value, "src"); if (u.isEmpty()) "" else "![" + attr(m.value, "alt").replace("]", "") + "](" + u + ")" }
        // a badge or picture that is a link is shown as the picture
        s = s.replace(Regex("\\[\\s*(!\\[[^\\]]*]\\([^)]*\\))\\s*]\\([^)]*\\)")) { it.groupValues[1] }
        s = s.replace(Regex("<a\\b[^>]*>(.*?)</a>", setOf(i, RegexOption.DOT_MATCHES_ALL))) { m ->
            val u = attr(m.value.substringBefore('>') + ">", "href"); val inner = m.groupValues[1].trim()
            if (u.isEmpty() || inner.isEmpty() || inner.startsWith("![")) inner else "[$inner]($u)"
        }
        s = s.replace(Regex("<h([1-6])\\b[^>]*>(.*?)</h\\1>", setOf(i, RegexOption.DOT_MATCHES_ALL))) { m -> "\n\n" + "#".repeat(m.groupValues[1].toInt()) + " " + m.groupValues[2].trim().replace('\n', ' ') + "\n\n" }
        s = s.replace(Regex("<summary\\b[^>]*>(.*?)</summary>", setOf(i, RegexOption.DOT_MATCHES_ALL))) { "\n**" + it.groupValues[1].trim() + "**\n" }
        s = s.lines().joinToString("\n") { l -> l.replace(Regex("<br\\s*/?>", i), if (l.trimStart().startsWith("|")) "\u2028" else "\n") }
        s = s.replace(Regex("<li\\b[^>]*>", i), "\n- ").replace(Regex("<hr\\b[^>]*>", i), "\n---\n")
        s = s.replace(Regex("</?(b|strong)>", i), "**").replace(Regex("</?(i|em)>", i), "*").replace(Regex("</?(code|kbd|tt)>", i), "`")
        s = s.replace(Regex("</(p|div|tr|ul|ol|table|details|blockquote)>", i), "\n\n").replace(Regex("</(td|th)>", i), "\n")
        s = s.replace(Regex("</?(p|div|span|a|sub|sup|picture|source|table|thead|tbody|tr|td|th|ul|ol|li|details|blockquote|center|font|video)\\b[^>]*>", i), "")
        s = s.replace("&nbsp;", " ").replace("&middot;", "·").replace("&bull;", "•").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")
        // relative addresses of pictures and links
        s = s.replace(Regex("(!?)\\[([^\\]\\n]*)]\\(\\s*<?([^)\\s>]+)>?([^)]*)\\)")) { m -> val pic = m.groupValues[1] == "!"; "${m.groupValues[1]}[${m.groupValues[2]}](${whole(m.groupValues[3], pic)})" }
        // every picture gets a line of its own, and HTML's indentation is not a code block
        return s.lines().joinToString("\n") { l ->
            if (l.trimStart().startsWith("|") || l.trimStart().startsWith("#")) l else l.replace(Regex("!\\[[^\\]]*]\\(https?://[^)\\s]+\\)")) { "\n" + it.value + "\n" }.let { x -> if (x.trimStart().startsWith("![") || x.trimStart().startsWith("#")) x.trimStart() else x }
        }
    }
    val out = StringBuilder(); val normal = StringBuilder(); var fence = ""
    for (l in src.replace("\r", "").split('\n')) {
        val t = l.trimStart()
        if (fence.isEmpty() && (t.startsWith("```") || t.startsWith("~~~"))) { out.append(plain(normal.toString())); normal.setLength(0); fence = t.take(3); out.append('\n').append(l).append('\n') }
        else if (fence.isNotEmpty()) { out.append(l).append('\n'); if (t.startsWith(fence)) fence = "" }
        else normal.append(l).append('\n')
    }
    out.append(plain(normal.toString()))
    return out.toString()
}

@Composable
fun CodeBlock(text: String, lang: String = "") {
    val clip = LocalClipboardManager.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.Black).border(1.dp, Color(0xFF242424), RoundedCornerShape(14.dp))) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(lang, Modifier.weight(1f), color = Color(0xFF8A8A8E), fontSize = 12.sp)
            Icon(Icons.Outlined.ContentCopy, L("Copy"), Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).clickable { clip.setText(AnnotatedString(text)) }.padding(8.dp), tint = Color(0xFF8A8A8E))
        }
        val code = @Composable { Text(text, Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 12.dp), color = Color(0xFFE4E4E4), fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp, softWrap = false) }
        if (LocalWhole.current) code() else SelectionContainer { code() }
    }
}

@Composable
fun MarkdownText(src: String, size: Float = 16f, color: Color = Color.White) {
    val link = Color(0xFF7FB2FF)
    // GitHub's addresses open inside Booper, others in the browser
    val open = LocalLink.current ?: gitLink
    val parts = remember(src) { markdownParts(src) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        parts.forEach { p ->
            val t = if (p.kind == "code" || p.kind == "table") AnnotatedString("") else remember(p.text, open) { markdownInline(p.text, link, open) }
            when (p.kind) {
                "code" -> CodeBlock(p.text, p.mark)
                "img" -> MdPicture(p.text, p.mark)
                "hr" -> Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Color(0xFF2A2A2A)))
                "li" -> Row(Modifier.padding(start = (p.deep * 16).dp)) {
                    Text(p.mark, Modifier.width(if (p.mark == "•") 18.dp else 28.dp), color = Color(0xFF9A9A9E), fontSize = size.sp, lineHeight = (size * 1.45f).sp)
                    Pickable { Text(t, color = color, fontSize = size.sp, lineHeight = (size * 1.45f).sp) }
                }
                "q" -> Text(t, Modifier.border(0.dp, Color.Transparent).padding(start = 14.dp), color = Color(0xFFB5B5B9), fontStyle = FontStyle.Italic, fontSize = size.sp, lineHeight = (size * 1.45f).sp)
                "table" -> {
                    val n = p.rows.maxOf { it.size }
                    // how wide each column's words are, without the addresses behind them
                    val long = (0 until n).map { c -> p.rows.maxOf { it.getOrElse(c) { "" }.replace(cellPicture, "").replace(Regex("]\\([^)]*\\)"), "").split('\u2028').maxOf { x -> x.length } } }
                    // up to three columns share the screen and wrap; more of them are pushed sideways
                    val fit = n <= 3
                    Column((if (fit) Modifier.fillMaxWidth() else Modifier.horizontalScroll(rememberScrollState())).clip(RoundedCornerShape(12.dp)).border(1.dp, Color(0xFF2A2A2A), RoundedCornerShape(12.dp))) {
                        p.rows.forEachIndexed { r, row -> if (row.any { it.isNotBlank() }) Row((if (fit) Modifier.fillMaxWidth() else Modifier).background(if (r == 0) Color.Black else Color.Transparent), verticalAlignment = Alignment.CenterVertically) {
                            (0 until n).forEach { c -> MdCell(row.getOrElse(c) { "" }, if (fit) Modifier.weight(long[c].coerceIn(9, 30).toFloat()) else Modifier.width((long[c] * 8 + 24).coerceIn(120, 220).dp), link, open, color, r == 0) }
                        } }
                    }
                }
                "p" -> Pickable { Text(t, color = color, fontSize = size.sp, lineHeight = (size * 1.45f).sp) }
                else -> { val big = when (p.kind) { "h1" -> 1.45f; "h2" -> 1.28f; "h3" -> 1.14f; else -> 1.04f }; Text(t, Modifier.padding(top = 4.dp), color = color, fontWeight = FontWeight.Bold, fontSize = (size * big).sp, lineHeight = (size * big * 1.3f).sp) }
            }
        }
    }
}

/** One cell of a table: its pictures above its words; a picture that has words with it is an icon. */
@Composable
private fun MdCell(src: String, modifier: Modifier, link: Color, open: ((String) -> Unit)?, color: Color, head: Boolean) {
    val pictures = remember(src) { cellPicture.findAll(src).toList() }
    val words = remember(src) { src.replace(cellPicture, "").split('\u2028').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n") }
    Column(modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp), horizontalAlignment = if (pictures.isEmpty()) Alignment.Start else Alignment.CenterHorizontally) {
        pictures.forEach { m -> MdPicture(m.groupValues[2], m.groupValues[1], if (words.isEmpty()) Modifier.fillMaxWidth().heightIn(max = 320.dp) else Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)), Alignment.Center) }
        if (words.isNotEmpty()) Text(markdownInline(words, link, open), color = color, fontSize = 14.sp, fontWeight = if (head) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun Pickable(content: @Composable () -> Unit) { if (LocalHold.current || LocalWhole.current) content() else SelectionContainer { content() } }

private val tagged = Regex("<(badge|Cite|row|box|AsyncImage|Link|divider)\\b")
/** ChatGPT writes its own layout tags into some answers; here they are put into plain Markdown. Code stays as it is. */
internal fun plainTags(src: String): String {
    if (!tagged.containsMatchIn(src)) return src
    var fence = false
    return src.replace("\r", "").split('\n').mapNotNull { line ->
        val t = line.trimStart()
        if (t.startsWith("```") || t.startsWith("~~~")) { fence = !fence; return@mapNotNull line }
        if (fence) return@mapNotNull line
        var l = line
        l = l.replace(Regex("<badge\\b[^>]*>(.*?)</badge>")) { "**" + it.groupValues[1].trim() + "**" }
        l = l.replace(Regex("<Cite\\b[^>]*?/>"), "")
        l = l.replace(Regex("<Link\\b[^>]*?title=\"([^\"]*)\"[^>]*?/>")) { it.groupValues[1] }
        l = l.replace(Regex("<(Link|AsyncImage)\\b[^>]*?/>"), "")
        l = l.replace(Regex("<divider\\b[^>]*?/>"), "---")
        l = l.replace(Regex("</?(row|box|badge)\\b[^>]*>"), "")
        if (!l.trimStart().startsWith("|")) l = l.replace(Regex("<br\\s*/?>"), "\n")
        when {
            l.isBlank() && line.isNotBlank() -> null
            l.trim() == "Sources:" -> null
            l != line || line.startsWith("  ") -> l.trimStart()
            else -> l
        }
    }.joinToString("\n")
}
