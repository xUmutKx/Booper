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

    suspend fun look() {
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
            // GitHub does not say which run it was: a finished build opens the newest one that went through
            val run = if (kind == "build" && "succeeded" in s.optString("title")) runCatching {
                org.json.JSONObject(GitHub.get("repos/$repo/actions/runs?status=success&per_page=1")).getJSONArray("workflow_runs").getJSONObject(0).getLong("id") }.getOrDefault(0L) else 0L
            Notifier.git(o.optString("id"), repo, s.optString("title"), s.optString("type"),
                s.optString("url").substringAfterLast('/').toIntOrNull() ?: 0, mode(kind) == QUIET, run)
        }
        sp().edit().putString(key, (now + told.filter { it !in now }).take(300).joinToString("\n")).apply()
        runCatching { lookRuns() }
    }

    /** A mail GitHub sent about a repository that Booper tells of itself, so it need not ring a second time. */
    fun doubles(from: String, subject: String): Boolean =
        on && System.currentTimeMillis() - sp().getLong("seenAt", 0) < 30 * 60_000L &&
            Regex("^(Re: )?\\[[\\w.-]+/[\\w.-]+]").containsMatchIn(subject.trim()) && ('@' !in from || "notifications@github.com" in from)
}
