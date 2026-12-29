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
        fun open(name: String, about: String) = Line(name, "/$name", about) { put(""); sheet("usage") }
        val own = ArrayList<Line>()
        own += pick("model", app.modelName(surface, now).removePrefix("Claude ").ifBlank { L("Model") })
        if (model?.efforts.orEmpty().isNotEmpty()) own += pick("effort", L("Thinking effort"))
        if (surface == "chat" && model?.modes.orEmpty().isNotEmpty()) own += pick("thinking", L("Thinking"))
        if (surface == "code") own += pick("permissions", L("What it may do"))
        own += open("usage", L("Plan usage"))
        if (surface == "code") { own += open("cost", L("Plan usage")); own += open("stats", L("Plan usage")) }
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
            "teleport" to L("How to go on in a terminal"),
            "advisor" to L("Lets a second model advise Claude"),
            "artifact-capabilities" to L("What artifacts can do"),
            "artifact-diagramming" to L("How to draw diagrams in artifacts"),
            "autocompact" to L("When the conversation is summarized by itself"),
            "autofix-pr" to L("Repairs a pull request until its checks pass"),
            "claude-approvals" to L("Explains or changes Claude Approvals"),
            "color" to L("The session's color"),
            "config" to L("Changes a setting: key=value"),
            "design-sync" to L("Publishes the repository's design system"),
            "diff" to L("The changes so far"),
            "eval-builder" to L("Tests the code review on past bugs"),
            "fewer-permission-prompts" to L("Fewer questions for permission"),
            "list-agents" to L("The helpers and sessions Claude can reach"),
            "mcp" to L("The connected MCP servers"),
            "memory" to L("The CLAUDE.md files and the memory"),
            "plugin" to L("Manages plugins"),
            "plugin-authoring" to L("How to write a plugin"),
            "reload-plugins" to L("Loads the plugins again"),
            "run-skill-generator" to L("Teaches /run how the app is started"),
            "skill-doctor" to L("What each skill costs"),
            "skills" to L("The available skills"),
            "status" to L("Version, model and account"),
            "tags" to L("The session's tags"),
            "tasks" to L("Work in the background"),
            "team-onboarding" to L("A guide for new teammates"),
            "ultrareview" to L("A deep review by several helpers"),
            "workflow-authoring" to L("How to write workflows"),
            "workflows" to L("The running workflows"),
            "help" to L("Help and commands"))
        // Claude Code has these too, but only its terminal carries them out
        val terminal = linkedMapOf(
            "access" to L("Verification programs of the account"),
            "add-dir" to L("Adds a folder"),
            "agents" to L("Manages subagents"),
            "artifacts" to L("Your artifacts"),
            "auto-mode-setup" to L("Sets up auto mode"),
            "background" to L("Goes on in the background"),
            "branch" to L("Branches the conversation"),
            "btw" to L("A question on the side"),
            "buddy" to L("A pet beside the box"),
            "bug" to L("Reports a mistake"),
            "cd" to L("Changes the folder"),
            "changelog" to L("What is new"),
            "chrome" to L("Claude in Chrome"),
            "claude-in-chrome" to L("A task in the browser"),
            "copy" to L("Copies the last answer"),
            "desktop" to L("Goes on in the desktop app"),
            "exit" to L("Ends Claude Code"),
            "export" to L("Saves the conversation as text"),
            "feedback" to L("Sends feedback"),
            "focus" to L("Shows only what matters"),
            "fork" to L("Copies the conversation"),
            "heapdump" to L("Writes down the memory use"),
            "hooks" to L("The hooks"),
            "ide" to L("Connects an editor"),
            "import" to L("Takes over settings of another assistant"),
            "insights" to L("A report on your sessions"),
            "install-github-app" to L("Sets up the GitHub app"),
            "install-slack-app" to L("Sets up the Slack app"),
            "keybindings" to L("Keyboard shortcuts"),
            "login" to L("Signs in"),
            "logout" to L("Signs out"),
            "mobile" to L("The app for the phone"),
            "notifications" to L("The session's notifications"),
            "passes" to L("Gives friends a free week"),
            "powerup" to L("Short lessons"),
            "privacy-settings" to L("Privacy settings"),
            "project" to L("The session's project"),
            "radio" to L("Claude FM"),
            "rate-limit-options" to L("What to do at the limit"),
            "remote-control" to L("Steers this session from elsewhere"),
            "remote-env" to L("The cloud environment"),
            "restart" to L("Starts Claude Code again"),
            "resume" to L("Opens an older session"),
            "rewind" to L("Goes back to an earlier point"),
            "sandbox" to L("The sandbox"),
            "scroll-speed" to L("How fast the wheel scrolls"),
            "setup-bedrock" to L("Sets up Amazon Bedrock"),
            "setup-vertex" to L("Sets up Google Cloud"),
            "statusline" to L("The status line"),
            "stickers" to L("Stickers"),
            "stop" to L("Stops a background session"),
            "terminal-setup" to L("Sets up the terminal"),
            "theme" to L("The colors"),
            "tui" to L("The kind of screen"),
            "upgrade" to L("A bigger plan"),
            "usage-credits" to L("Credits beyond the plan"),
            "voice" to L("Speaking instead of typing"),
            "web-setup" to L("Connects GitHub for the cloud"))
        val here = own.map { it.key }.toSet()
        // all of them, always; a session may bring more of its own
        val there = known.keys.toList() + t.slashes + terminal.keys
        return own + there.filter { it.isNotBlank() && it !in here }.distinct().map { k -> pick(k, known[k] ?: terminal[k]?.let { if (k in t.slashes) it else L("only in a terminal") + " · " + it }.orEmpty()) }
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
        if ((name == "usage" || surface == "code" && (name == "cost" || name == "stats")) && w.isEmpty()) { put(""); sheet("usage"); return true }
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
