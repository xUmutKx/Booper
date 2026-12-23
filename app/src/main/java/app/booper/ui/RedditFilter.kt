package app.booper.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.booper.data.Network
import app.booper.engine.Engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Leaves out Reddit's NSFW posts by the words of their title, flair and subreddit, or by who wrote them. Other posts are never touched. */
object RedditFilter {
    data class Rules(val on: Boolean, val redgifs: Boolean, val lists: Map<String, List<String>>) {
        fun of(kind: String) = lists[kind].orEmpty()
    }

    val kinds = listOf("word" to "Words", "user" to "People", "sub" to "Subreddits", "flair" to "Flairs")

    private val startWords = listOf("male", "man", "men", "guy", "dude", "boy", "trans", "transgender", "transman", "transwoman", "ftm", "mtf", "nonbinary", "nb", "enby", "m",
        "agp", "transfem", "transmasc", "amab", "afab")

    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    private val state by lazy { mutableStateOf(read()) }
    val rules: Rules get() = state.value

    private fun read(): Rules {
        val o = runCatching { JSONObject(sp().getString("rdFilter", "").orEmpty()) }.getOrNull() ?: return Rules(true, true, mapOf("word" to startWords))
        fun l(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        return Rules(o.optBoolean("on", true), o.optBoolean("redgifs", true), (kinds.map { it.first } + "queue").associateWith { l(it) })
    }

    fun save(r: Rules) {
        state.value = r
        val o = JSONObject().put("on", r.on).put("redgifs", r.redgifs)
        r.lists.forEach { (k, v) -> o.put(k, JSONArray(v)) }
        sp().edit().putString("rdFilter", o.toString()).apply()
    }

    private fun clean(kind: String, v: String) = v.trim().lowercase().let { if (kind == "user") it.removePrefix("u/") else if (kind == "sub") it.removePrefix("r/") else it }

    fun add(kind: String, value: String) {
        val v = clean(kind, value)
        if (v.isNotEmpty() && v !in rules.of(kind)) save(rules.copy(lists = rules.lists + (kind to rules.of(kind) + v)))
    }

    fun remove(kind: String, v: String) = save(rules.copy(lists = rules.lists + (kind to rules.of(kind) - v)))

    private val own = Regex("['\u2019]s\\b", RegexOption.IGNORE_CASE)
    private val camel = Regex("([a-z])([A-Z])")
    private val split = Regex("[^a-z0-9]+")
    private val numWord = Regex("^\\d+([a-z]+)$")         // 25m
    private val wordNum = Regex("^([a-z]+)\\d+$")         // m25
    private val seeks = Regex("^\\d*([a-z])4[a-z]+$")     // m4f, 25m4a: the first letter is who writes
    private val pair = Regex("^([a-z])\\d+[a-z]\\d+$")    // m25f23

    /** The words of a text; an age stuck to a letter counts as that letter as well ("25m" is also "m"). */
    fun tokens(text: String): Set<String> {
        val out = HashSet<String>()
        // "man's" counts as "man", but "I'm" is not an "m"
        text.replace(own, "").replace("'", "").replace("\u2019", "").replace(camel, "$1 $2").lowercase().split(split).filter { it.isNotEmpty() }.forEach { t ->
            out.add(t)
            listOf(numWord, wordNum, seeks, pair).forEach { rx -> rx.find(t)?.let { out.add(it.groupValues[1]) } }
        }
        return out
    }

    /** Answers for posts that were looked at already, good for one set of rules. */
    private var memo = HashMap<String, Boolean>()
    private var memoFor: Rules? = null

    internal fun hides(p: FeedPost): Boolean {
        val r = rules
        if (!r.on || !p.nsfw || p.net != Network.REDDIT) return false
        return synchronized(this) {
            if (memoFor !== r) { memoFor = r; memo = HashMap() }
            memo.getOrPut(p.id) { matches(p, r) }
        }
    }

    private fun matches(p: FeedPost, r: Rules): Boolean {
        if (r.redgifs && "redgifs.com" in p.site) return true
        val sub = p.user.removePrefix("r/"); val flair = p.flair.trim().lowercase()
        if (p.extra.removePrefix("u/").lowercase() in r.of("user") || sub.lowercase() in r.of("sub") || (flair.isNotEmpty() && flair in r.of("flair"))) return true
        val text = p.caption.substringBefore("\n\n") + " " + p.flair + " " + sub
        val have = tokens(text); val whole by lazy { text.lowercase() }
        return r.of("word").any { w -> if (w.all { it.isLetterOrDigit() }) w in have else w in whole }
    }

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Hides a person here at once and blocks them on Reddit too; when Reddit does not answer it is tried again later. */
    fun blockUser(name: String) {
        add("user", name); add("queue", name); flush()
    }

    private var flushing = false
    fun flush() {
        if (flushing || rules.of("queue").isEmpty()) return
        flushing = true
        io.launch {
            try {
                for (n in rules.of("queue").take(10)) {
                    if (!redditBlock(n)) break
                    remove("queue", n)
                    kotlinx.coroutines.delay(3000)
                }
            } finally { flushing = false }
        }
    }
}

/** The small button on an NSFW post. */
@Composable
internal fun RedditBlockButton(p: FeedPost) {
    var menu by remember { mutableStateOf(false) }
    var word by remember { mutableStateOf<String?>(null) }
    Box {
        IconButton({ menu = true }, Modifier.size(34.dp)) { Icon(Icons.Outlined.Block, L("Block"), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        DropdownMenu(menu, { menu = false }) {
            val user = p.extra.removePrefix("u/")
            if (user.isNotBlank() && user != "[deleted]") DropdownMenuItem({ Text(L("Block") + " u/" + user) }, { menu = false; if (p.lemmy != 0L) RedditFilter.add("user", user) else RedditFilter.blockUser(user) })
            DropdownMenuItem({ Text(L("Hide") + " " + p.user) }, { menu = false; RedditFilter.add("sub", p.user) })
            if (p.flair.isNotBlank()) DropdownMenuItem({ Text(L("Hide flair") + ": " + p.flair.take(30)) }, { menu = false; RedditFilter.add("flair", p.flair) })
            DropdownMenuItem({ Text(L("Hide a word…")) }, { menu = false; word = "" })
        }
    }
    word?.let { w -> WordDialog(L("Hide a word…"), w, { word = it }) { ok -> if (ok) RedditFilter.add("word", w); word = null } }
}

@Composable
private fun WordDialog(title: String, value: String, onChange: (String) -> Unit, done: (Boolean) -> Unit) {
    AlertDialog(onDismissRequest = { done(false) }, title = { Text(title) },
        text = { OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true) },
        confirmButton = { TextButton({ done(true) }) { Text(L("Add")) } },
        dismissButton = { TextButton({ done(false) }) { Text(L("Cancel")) } })
}

/** The lists; Settings opens this page only after the fingerprint or PIN. */
@Composable
fun RedditFilterScreen() {
    var kind by remember { mutableStateOf("") }
    var typed by remember { mutableStateOf("") }
    val r = RedditFilter.rules
    SubPage(L("Reddit filter")) {
        item { SwitchRow(Icons.Outlined.Block, L("Filter NSFW posts"), L("Looks at the title, flair and subreddit, ages like 25M included. Other posts stay as they are."), r.on) { v -> RedditFilter.save(r.copy(on = v)) } }
        item { SwitchRow(Icons.Outlined.Movie, L("Hide RedGIFs"), null, r.redgifs) { v -> RedditFilter.save(r.copy(redgifs = v)) } }
        RedditFilter.kinds.forEach { (k, name) ->
            item(key = "h$k") { Header(L(name) + " (" + r.of(k).size + ")") }
            items(r.of(k), key = { "$k:$it" }) { v ->
                MenuRow(Icons.Outlined.Block, v, sub = if (k == "user" && v in r.of("queue")) L("Waiting for Reddit") else null,
                    trailing = { IconButton({ RedditFilter.remove(k, v); if (k == "user") RedditFilter.remove("queue", v) }) { Icon(Icons.Outlined.Close, L("Delete")) } }) {}
            }
            item(key = "a$k") { TextButton({ kind = k; typed = "" }, Modifier.padding(horizontal = 20.dp)) { Text(L("Add")) } }
        }
    }
    if (kind.isNotEmpty()) WordDialog(L(RedditFilter.kinds.first { it.first == kind }.second), typed, { typed = it }) { ok ->
        if (ok) { if (kind == "user") RedditFilter.blockUser(typed) else RedditFilter.add(kind, typed) }
        kind = ""
    }
}
