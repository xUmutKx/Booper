package app.booper.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray

/** Tells of what is new in GitHub's own notification list: releases, issues, pull requests, builds. */
object GitWatch {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null
    private fun sp() = Engine.appContext().getSharedPreferences("booper_git", 0)

    var notify: Boolean
        get() = sp().getBoolean("notify", true)
        set(v) { sp().edit().putBoolean("notify", v).apply(); app.booper.service.MailJob.plan(Engine.appContext()); if (v) start() }
    val on get() = GitHub.on && notify

    /** What GitHub tells of, one choice each. */
    val kinds = listOf("mention", "issue", "pr", "release", "build", "follow", "other")
    const val RING = 2; const val QUIET = 1; const val OFF = 0
    private var bump by androidx.compose.runtime.mutableIntStateOf(0)
    // results of checks and builds are left out until asked for; followed workflows have their own kind
    fun mode(kind: String): Int = bump.let { sp().getInt("mode_$kind", if (kind == "build") OFF else RING) }
    fun setMode(kind: String, v: Int) { sp().edit().putInt("mode_$kind", v).apply(); bump++ }

    /** Followed workflows as "owner/repo|workflow id|name": each finished run of one is told of. */
    val followed: List<String> get() = bump.let { sp().getString("follow", "").orEmpty().split('\n').filter { it.isNotBlank() } }
    fun follows(repo: String, workflow: Long) = followed.any { it.startsWith("$repo|$workflow|") }
    fun follow(repo: String, workflow: Long, name: String, yes: Boolean) {
        val l = followed.filterNot { it.startsWith("$repo|$workflow|") } + if (yes) listOf("$repo|$workflow|${name.replace('\n', ' ').replace('|', ' ')}") else emptyList()
        sp().edit().putString("follow", l.joinToString("\n")).remove("ran_$repo|$workflow").apply(); bump++
        if (yes) start()
    }

    private suspend fun lookRuns() {
        followed.forEach { f ->
            val (repo, wf, name) = f.split('|', limit = 3).takeIf { it.size == 3 } ?: return@forEach
            val a = org.json.JSONObject(GitHub.get("repos/$repo/actions/workflows/$wf/runs?per_page=10")).optJSONArray("workflow_runs") ?: return@forEach
            val key = "ran_$repo|$wf"
            val old = sp().getString(key, null)
            val told = old.orEmpty().split('\n').toSet()
            val now = ArrayList<String>()
            for (i in 0 until a.length()) {
                val r = a.getJSONObject(i)
                if (r.optString("status") != "completed") continue
                val mark = "${r.optLong("id")}.${r.optInt("run_attempt")}"
                now.add(mark)
                if (old != null && mark !in told && mode("follow") != OFF)
                    Notifier.git("run_$mark", repo, "$name #${r.optInt("run_number")}: ${r.optString("conclusion")} · ${r.optString("display_title")}", "CheckSuite", 0, mode("follow") == QUIET, if (r.optString("conclusion") == "success") r.optLong("id") else 0L)
            }
            sp().edit().putString(key, (now + told.filter { it !in now }).take(60).joinToString("\n")).apply()
        }
    }

    @Synchronized fun start() {
        if (loop?.isActive != true) loop = io.launch { while (isActive) { runCatching { look() }; delay(3 * 60_000L) } }
    }

    private val one = kotlinx.coroutines.sync.Mutex()
    suspend fun look() { if (one.tryLock()) try { lookNow() } finally { one.unlock() } }

    /** Comments and issues that were told of already, or were there before. */
    private fun heard(id: String): Boolean {
        val l = sp().getString("heard", "").orEmpty().split('\n')
        if (id in l) return true
        sp().edit().putString("heard", (l + id).takeLast(500).joinToString("\n")).apply(); return false
    }
    /** The words of a comment as a notification shows them: no markup, one line. */
    private fun plain(s: String) = s.replace(Regex("(?s)<!--.*?-->"), "").replace(Regex("(?s)```.*?(```|$)"), " … ").replace(Regex("(?m)^>.*$"), "")
        .replace(Regex("!\\[([^\\]]*)]\\([^)]*\\)"), "$1").replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1").replace(Regex("<[^>]{1,300}>"), " ").replace(Regex("(?m)^#{1,6}\\s+"), "")
        .replace(Regex("[*`~]+"), "").replace(Regex("\\s+"), " ").trim()
    /** Tells of one comment, or of the issue itself, with its first words and a field to answer in. */
    private fun say(user: String, repo: String, no: Int, title: String, pull: Boolean, o: org.json.JSONObject, mention: Boolean) {
        val by = o.optJSONObject("user")?.optString("login").orEmpty(); val body = if (o.isNull("body")) "" else o.optString("body")
        if (heard(o.optString("html_url").ifBlank { o.optString("url") }) || by.equals(user, true)) return
        val named = mention || Regex("@" + Regex.escape(user) + "(?![\\w-])", RegexOption.IGNORE_CASE).containsMatchIn(body)
        val m = mode(if (named) "mention" else if (pull) "pr" else "issue")
        if (m == OFF) return
        Notifier.gitTalk(user, repo, no, title, pull, by, plain(body).take(400), m == QUIET)
    }
    /** Issues and answers by themselves: GitHub's own list stays empty for who gets them by mail only. */
    private suspend fun lookTalks(user: String) {
        val key = "talks_$user"; val since = sp().getString(key, null)
        fun rows(s: String) = JSONArray(s).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        val from = "&state=all&sort=updated&per_page=30" + if (since == null) "" else "&since=$since"
        val own = rows(GitHub.get("issues?filter=all$from")).filter { o ->
            o.optJSONObject("repository")?.optJSONObject("owner")?.optString("login").equals(user, true) || o.optJSONObject("user")?.optString("login").equals(user, true) }
        val all = (own + rows(GitHub.get("issues?filter=subscribed$from"))).distinctBy { it.optString("html_url") }
        val newest = all.maxOfOrNull { it.optString("updated_at") } ?: since ?: java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString()
        // the first look only remembers how far it came
        if (since != null) for (o in all) {
            if (o.optString("updated_at") <= since) continue
            val repo = o.optJSONObject("repository")?.optString("full_name").orEmpty().ifBlank { o.optString("repository_url").substringAfter("/repos/") }
            val no = o.optInt("number"); val pull = o.has("pull_request")
            if (o.optString("created_at") > since) say(user, repo, no, o.optString("title"), pull, o, false)
            if (o.optInt("comments") > 0) rows(GitHub.get("repos/$repo/issues/$no/comments?per_page=100&since=$since")).filter { it.optString("created_at") > since }
                .takeLast(5).forEach { say(user, repo, no, o.optString("title"), pull, it, false) }
        }
        sp().edit().putString(key, newest).apply()
    }

    private suspend fun lookNow() {
        if (!on) return
        val user = GitHub.me?.user ?: return
        val a = JSONArray(GitHub.get("notifications?per_page=30"))
        sp().edit().putLong("seenAt", System.currentTimeMillis()).apply()
        val key = "told_$user"
        val old = sp().getString(key, null)
        val told = old.orEmpty().split('\n').toSet()
        val now = ArrayList<String>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i); val mark = o.optString("id") + "|" + o.optString("updated_at")
            now.add(mark)
            // the first look only remembers what is there already
            if (old == null || mark in told || !o.optBoolean("unread")) continue
            val s = o.optJSONObject("subject") ?: continue
            val kind = if (o.optString("reason").endsWith("mention")) "mention" else when (s.optString("type")) {
                "Issue" -> "issue"; "PullRequest" -> "pr"; "Release" -> "release"; "CheckSuite", "WorkflowRun" -> "build"; else -> "other" }
            if (mode(kind) == OFF) continue
            val repo = o.optJSONObject("repository")?.optString("full_name").orEmpty()
            // an issue is told of with the words that were written, not with its title alone
            if (s.optString("type") == "Issue" || s.optString("type") == "PullRequest") {
                val no = s.optString("url").substringAfterLast('/').toIntOrNull() ?: 0
                val where = (if (s.isNull("latest_comment_url")) "" else s.optString("latest_comment_url")).ifBlank { s.optString("url") }
                val c = runCatching { org.json.JSONObject(GitHub.get(where.removePrefix("https://api.github.com/"))) }.getOrNull()
                fun at(t: String) = runCatching { java.time.Instant.parse(t).epochSecond }.getOrDefault(0L)
                // a thread that only changed, for example was closed, has nothing new to read: its title is told as before
                if (no > 0 && c != null && at(o.optString("updated_at")) - at(c.optString("created_at")) < 600) {
                    say(user, repo, no, s.optString("title"), s.optString("type") == "PullRequest", c, kind == "mention"); continue
                }
            }
            // GitHub does not say which run it was: a finished build opens the newest one that went through
            val run = if (kind == "build" && "succeeded" in s.optString("title")) runCatching {
                org.json.JSONObject(GitHub.get("repos/$repo/actions/runs?status=success&per_page=1")).getJSONArray("workflow_runs").getJSONObject(0).getLong("id") }.getOrDefault(0L) else 0L
            Notifier.git(o.optString("id"), repo, s.optString("title"), s.optString("type"),
                s.optString("url").substringAfterLast('/').toIntOrNull() ?: 0, mode(kind) == QUIET, run)
        }
        sp().edit().putString(key, (now + told.filter { it !in now }).take(300).joinToString("\n")).apply()
        runCatching { lookTalks(user) }
        runCatching { lookRuns() }
    }

    /** A mail GitHub sent about a repository that Booper tells of itself, so it need not ring a second time. */
    fun doubles(from: String, subject: String): Boolean =
        on && System.currentTimeMillis() - sp().getLong("seenAt", 0) < 30 * 60_000L &&
            Regex("^(Re: )?\\[[\\w.-]+/[\\w.-]+]").containsMatchIn(subject.trim()) && ('@' !in from || "notifications@github.com" in from)
}
