package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Native
import coil.compose.AsyncImage

/** Where the "@…" being typed at the cursor begins, or -1. */
fun tagStart(v: TextFieldValue): Int {
    if (!v.selection.collapsed) return -1
    val end = v.selection.end.coerceIn(0, v.text.length)
    val at = v.text.lastIndexOf('@', end - 1)
    if (end == 0 || at < 0 || end - at > 30) return -1
    if (at > 0 && !v.text[at - 1].isWhitespace() && v.text[at - 1] != '(') return -1 // an e-mail address
    return if (v.text.substring(at + 1, end).any { it.isWhitespace() }) -1 else at
}

fun tagged(v: TextFieldValue, p: GroupPerson): TextFieldValue {
    val at = tagStart(v); if (at < 0) return v
    val rest = v.text.substring(v.selection.end)
    val head = v.text.substring(0, at) + "@" + p.name + if (rest.startsWith(" ")) "" else " "
    return TextFieldValue(head + rest, TextRange(head.length + if (rest.startsWith(" ")) 1 else 0))
}

class Tag(val from: Int, val to: Int, val person: GroupPerson)

/** The people named in a text; "@Ann Lee" wins over "@Ann". */
fun tagsIn(t: String, people: List<GroupPerson>): List<Tag> {
    if ('@' !in t || people.isEmpty()) return emptyList()
    val names = people.flatMap { p -> listOf(p.name, p.alias).filter { it.isNotBlank() }.distinct().map { it to p } }.sortedByDescending { it.first.length }
    val out = ArrayList<Tag>()
    var i = t.indexOf('@')
    while (i >= 0) {
        val hit = names.firstOrNull { (n, _) -> t.startsWith(n, i + 1, ignoreCase = true) && t.getOrNull(i + 1 + n.length)?.isLetterOrDigit() != true }
        if (hit != null) out.add(Tag(i, i + 1 + hit.first.length, hit.second))
        i = t.indexOf('@', hit?.let { i + 1 + it.first.length } ?: (i + 1))
    }
    return out
}

/** The people of the group while an "@" is being typed. */
@Composable
fun TagList(key: String, v: TextFieldValue, onPick: (TextFieldValue) -> Unit) {
    val at = tagStart(v); if (at < 0) return
    val q = v.text.substring(at + 1, v.selection.end)
    val all = Native.people[key].orEmpty()
    val l = remember(all, q) { all.filter { p -> !p.me && (q.isEmpty() || p.name.startsWith(q, true) || p.alias.startsWith(q, true) || p.name.split(' ').any { it.startsWith(q, true) }) }.sortedBy { !it.name.startsWith(q, true) } }
    if (l.isEmpty()) return
    val shape = RoundedCornerShape(18.dp)
    LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).heightIn(max = 230.dp).clip(shape).background(Color.Black).border(1.dp, Color(0xFF3A3A3C), shape)) {
        items(l) { p ->
            Row(Modifier.fillMaxWidth().clickable { Native.tag(key, p); onPick(tagged(v, p)) }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF1C1C1E)), contentAlignment = Alignment.Center) {
                    Text(p.name.trimStart('+', ' ').take(1).uppercase(), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    (Native.senderAvatars[p.name] ?: Native.senderAvatars[p.alias])?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Spacer(Modifier.width(10.dp))
                Text(p.name, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
