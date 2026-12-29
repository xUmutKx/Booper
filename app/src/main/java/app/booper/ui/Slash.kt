package app.booper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.ClaudeOption
import app.booper.engine.ClaudeTalk

/** What a stroke at the start of a message to Claude can mean: settings that are made here at once, and the session's own commands. */
internal class Slash(private val t: ClaudeTalk, private val may: List<ClaudeOption>, private val sheet: (String) -> Unit, private val put: (String) -> Unit) {
    /** One line of the list. */
    class Line(val key: String, val name: String, val about: String, val on: Boolean = false, val act: () -> Unit)

    private val app = t.app
    private val always = setOf("compact", "context", "clear")
    private val surface = if (t.kind == "chat") "chat" else "code"
    private val now = t.model.ifEmpty { app.model[surface].orEmpty() }
    private val model = app.find(surface, now)

    /** The settings with their choices; those that open a sheet have none. */
    private fun choices(name: String): List<Line>? = when (name) {
        "model" -> app.models[surface].orEmpty().filter { !it.off }.map { m -> Line(m.id, m.name, m.about, m.id == now) { t.useModel(m.id) } }
        "effort" -> { val e = (if (surface == "chat") app.effort["chat"] else t.effort.ifEmpty { app.effort["code"] }).orEmpty().ifEmpty { model?.efforts?.firstOrNull { it.best }?.id.orEmpty() }
            model?.efforts.orEmpty().map { o -> Line(o.id, o.name, o.about, o.id == e) { t.useEffort(o.id) } } }
        "permissions" -> { val p = t.permission.ifEmpty { app.permission.ifEmpty { "default" } }; may.map { o -> Line(o.id, o.name, o.about, o.id == p) { t.usePermission(o.id) } } }
        "thinking" -> model?.modes.orEmpty().map { o -> Line(o.id, o.name, o.about, o.id == app.mode) { app.pickMode(o.id) } }
        else -> null
    }

    private fun all(): List<Line> {
        fun pick(name: String, about: String) = Line(name, "/$name", about) { put("/$name ") }
        fun open(name: String, about: String) = Line(name, "/$name", about) { put(""); sheet(name) }
        val own = ArrayList<Line>()
        own += pick("model", app.modelName(surface, now).removePrefix("Claude ").ifBlank { L("Model") })
        if (model?.efforts.orEmpty().isNotEmpty()) own += pick("effort", L("Thinking effort"))
        if (surface == "chat" && model?.modes.orEmpty().isNotEmpty()) own += pick("thinking", L("Thinking"))
        if (surface == "code") own += pick("permissions", L("What it may do"))
        own += open("usage", L("Plan usage"))
        if (surface != "code") return own
        // what goes to the session as it is written
        val known = linkedMapOf(
            "compact" to L("Summarizes the conversation so far"),
            "context" to L("What fills the context"),
            "clear" to L("Begins again with an empty conversation"),
            "plan" to L("Plans first, changes nothing yet"),
            "goal" to L("Works on until a goal is reached"),
            "fast" to L("Turns fast mode on or off"),
            "init" to L("Writes a CLAUDE.md for the repository"),
            "code-review" to L("Looks for mistakes in the changes"),
            "review" to L("Looks through a pull request"),
            "security-review" to L("Looks for security holes in the changes"),
            "simplify" to L("Tidies up the changed code"),
            "run" to L("Starts the app to see a change work"),
            "verify" to L("Checks that a change really works"),
            "ship" to L("Commits, pushes and opens a pull request"),
            "steward" to L("Watches the pull request and repairs it"),
            "batch" to L("Large changes, worked on side by side"),
            "subtask" to L("Gives a task to a helper"),
            "loop" to L("Repeats a task"),
            "schedule" to L("Plans tasks for later"),
            "deep-research" to L("Researches a question on the web"),
            "big-bets" to L("Looks for the work that is worth most"),
            "design" to L("Draws screens and posters"),
            "slides" to L("Makes a presentation"),
            "motion" to L("Makes an animation"),
            "whiteboard" to L("Makes a whiteboard"),
            "dataviz" to L("Makes charts"),
            "claude-api" to L("Knows the Claude API"),
            "debug" to L("Looks into problems of the session"),
            "doctor" to L("Checks the setup"),
            "update-config" to L("Changes the settings of Claude Code"),
            "output-style" to L("Changes how Claude answers"),
            "recap" to L("The session in one line"),
            "rename" to L("Gives the session another name"),
            "reload-skills" to L("Reads the skills again"),
            "teleport" to L("How to go on in a terminal"))
        val here = own.map { it.key }.toSet()
        // a session that says what it knows is believed; until then all that Claude Code has in the cloud is offered
        val there = if (t.slashes.isEmpty()) known.keys.toList() else known.keys.filter { it in t.slashes || it in always } + t.slashes
        return own + there.filter { it.isNotBlank() && it !in here }.distinct().map { pick(it, known[it].orEmpty()) }
    }

    /** What fits [text] as it stands; empty when it is no command. */
    fun lines(text: String): List<Line> {
        if (!text.startsWith("/") || '\n' in text) return emptyList()
        val name = text.drop(1).substringBefore(' ').lowercase(java.util.Locale.ROOT)
        if (' ' in text) return choices(name).orEmpty().let { l -> val w = text.substringAfter(' ').trim(); l.filter { it.name.contains(w, true) || it.key.contains(w, true) }.map { x -> Line(x.key, x.name, x.about, x.on) { x.act(); put("") } } }
        return all().filter { it.key.contains(name, true) }.sortedBy { if (it.key.startsWith(name, true)) 0 else 1 }
    }

    /** Sent by hand: true when it was a setting of this phone's, which does not go to Claude as words. */
    fun done(text: String): Boolean {
        val s = text.trim(); if (!s.startsWith("/") || '\n' in s) return false
        val name = s.drop(1).substringBefore(' ').lowercase(java.util.Locale.ROOT); val w = s.substringAfter(' ', "").trim()
        if (name == "usage" && w.isEmpty()) { put(""); sheet(name); return true }
        val l = choices(name) ?: return false; if (l.isEmpty()) return false
        if (w.isEmpty()) { put("/$name "); return true }
        val one = l.firstOrNull { it.key.equals(w, true) || it.name.equals(w, true) } ?: l.firstOrNull { it.name.contains(w, true) || it.key.contains(w, true) } ?: return false
        one.act(); put(""); return true
    }
}

/** The commands above the box, a line and a half high: the half line shows that there is more to slide to. */
@Composable
internal fun SlashList(text: String, l: List<Slash.Line>) {
    if (l.isEmpty()) return
    val at = rememberLazyListState()
    LaunchedEffect(text) { at.scrollToItem(0) }
    Column(Modifier.fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 63.dp), state = at) {
            items(l, key = { it.key }) { x ->
                Row(Modifier.fillMaxWidth().height(42.dp).clickable { x.act() }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(x.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                    Spacer(Modifier.width(10.dp))
                    Text(x.about, Modifier.weight(1f), color = Color(0xFF9A9A9E), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (x.on) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = Color.White)
                }
            }
        }
        HorizontalDivider(color = Color(0xFF232323))
    }
}
