package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.AiTalk
import app.booper.engine.Engine
import coil.compose.AsyncImage

private val Edge = Color(0xFF2A2A2A)
private val Soft = Color(0xFF9A9A9E)
private val Good = Color(0xFF7BD88F)
private val Wrong = Color(0xFFFF8A8A)

@Composable
private fun Answer(text: String, on: Boolean, mark: String = "", why: String = "", pic: String = "", enabled: Boolean = true, onClick: () -> Unit) {
    val edge = when (mark) { "good" -> Good; "bad" -> Wrong; else -> if (on) Color.White else Edge }
    Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on && mark.isEmpty()) Color(0xFF1C1C1C) else Color.Black).border(1.dp, edge, RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val v by Engine.mediaVersion.collectAsState()
            (if (v >= 0) Engine.mediaFile(pic) else null)?.let { it as Any }.let { it ?: pic.takeIf { p -> p.startsWith("http") } }?.let { AsyncImage(it, null, Modifier.padding(end = 12.dp).size(64.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop) }
            Text(text, Modifier.weight(1f), color = Color.White, fontSize = 15.sp, lineHeight = 20.sp)
            if (mark == "good" || (on && mark.isEmpty())) Icon(Icons.Outlined.Check, null, Modifier.padding(start = 8.dp).size(18.dp), tint = if (mark == "good") Good else Color.White)
            else if (mark == "bad") Icon(Icons.Outlined.Close, null, Modifier.padding(start = 8.dp).size(18.dp), tint = Wrong)
        }
        if (why.isNotBlank()) Text(why, Modifier.padding(top = 6.dp), color = Soft, fontSize = 13.5.sp, lineHeight = 18.sp)
    }
}

/** What the assistant asks back, with its answers to choose from: they go out as the next message. */
@Composable
internal fun AsksCard(t: AiTalk) {
    val l = t.asks
    val picked = remember(l) { mutableStateMapOf<Int, Set<String>>() }
    val typed = remember(l) { mutableStateMapOf<Int, String>() }
    fun answer(i: Int): String = typed[i]?.trim().orEmpty().let { own -> val p = l[i].options.map { it.text }.filter { it in picked[i].orEmpty() }; (if (own.isEmpty()) p else if (l[i].multi) p + own else listOf(own)).joinToString(", ") }
    fun send() {
        val said = l.indices.filter { answer(it).isNotEmpty() }
        val text = if (l.size == 1) answer(0) else said.joinToString("\n\n") { "**${l[it].q}**\n${answer(it)}" }
        if (text.isNotBlank()) t.send(text, emptyList())
    }
    Column(Modifier.fillMaxWidth()) {
        l.forEachIndexed { i, a ->
            Text(a.q, Modifier.padding(top = if (i > 0) 18.dp else 0.dp), color = Color.White, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
            if (a.multi) Text(L("Several can be chosen"), color = Soft, fontSize = 12.5.sp)
            a.options.forEach { o ->
                val on = o.text in picked[i].orEmpty()
                Answer(o.text, on, pic = o.pic, enabled = !t.working) {
                    picked[i] = if (a.multi) picked[i].orEmpty().let { if (on) it - o.text else it + o.text } else if (on) emptySet() else setOf(o.text)
                    if (!a.multi) typed[i] = ""
                    // one question with one answer needs no second tap
                    if (l.size == 1 && !a.multi && !on) send()
                }
            }
            if (a.upload) Text(L("Attach the picture below and send it"), Modifier.padding(top = 8.dp), color = Soft, fontSize = 13.sp)
            if (a.own || a.options.isEmpty()) BasicTextField(typed[i].orEmpty(), { typed[i] = it; if (!a.multi && it.isNotBlank()) picked[i] = emptySet() }, Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Edge, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Color.White), decorationBox = { inner -> Box { if (typed[i].isNullOrEmpty()) Text(a.hint.ifBlank { L("Your own answer") }, color = Soft, fontSize = 15.sp); inner() } })
        }
        val ready = l.indices.any { answer(it).isNotEmpty() } && !t.working
        if (l.size > 1 || l.any { it.multi || it.options.isEmpty() } || typed.values.any { it.isNotBlank() })
            Text(L("Send the answers"), Modifier.padding(top = 12.dp).clip(CircleShape).background(if (ready) Color.White else Color(0xFF1E1E1E)).clickable(enabled = ready) { send() }.padding(horizontal = 18.dp, vertical = 10.dp), color = if (ready) Color.Black else Soft, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
    }
}

/** A quiz of Gemini: drawn here, answered on its page. */
@Composable
internal fun QuizCard(t: AiTalk) {
    val q = t.quiz ?: return
    var hint by remember(q.q) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.Black).border(1.dp, Edge, RoundedCornerShape(20.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(q.title, Modifier.weight(1f), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (q.step.isNotBlank()) Text(q.step, color = Soft, fontSize = 12.5.sp)
            IconButton({ t.closeQuiz() }, Modifier.size(32.dp)) { Icon(Icons.Outlined.Close, L("Close"), Modifier.size(18.dp), tint = Soft) }
        }
        if (q.q.isNotBlank()) Text(q.q, Modifier.padding(top = 8.dp), color = Color.White, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
        if (q.rest.isNotBlank()) Text(q.rest, Modifier.padding(top = 8.dp), color = Color.White, fontSize = 15.sp, lineHeight = 21.sp)
        q.options.forEachIndexed { i, o -> Answer("${'A' + i}. ${o.text}", o.mark == "on", o.mark.takeIf { it != "on" }.orEmpty(), o.why, enabled = !o.off && !t.loading) { t.quizPick(i) } }
        if (q.hint.isNotBlank() && q.options.none { it.mark == "good" || it.mark == "bad" }) Text(if (hint) q.hint else L("Hint"), Modifier.padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).clickable { hint = !hint }.padding(4.dp), color = Soft, fontSize = 13.5.sp)
        if (q.acts.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            q.acts.takeLast(3).forEachIndexed { i, a -> val main = i == minOf(q.acts.size, 3) - 1
                Text(a, Modifier.clip(CircleShape).background(if (main) Color.White else Color(0xFF1E1E1E)).clickable(enabled = !t.loading) { t.quizAct(a) }.padding(horizontal = 18.dp, vertical = 10.dp), color = if (main) Color.Black else Color.White, fontSize = 14.5.sp)
            }
        }
    }
}
