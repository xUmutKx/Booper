package app.booper.engine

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
            Notifier.git(o.optString("id"), o.optJSONObject("repository")?.optString("full_name").orEmpty(), s.optString("title"), s.optString("type"),
                s.optString("url").substringAfterLast('/').toIntOrNull() ?: 0)
        }
        sp().edit().putString(key, (now + told.filter { it !in now }).take(300).joinToString("\n")).apply()
    }

    /** A mail GitHub sent about a repository that Booper tells of itself, so it need not ring a second time. */
    fun doubles(from: String, subject: String): Boolean =
        on && System.currentTimeMillis() - sp().getLong("seenAt", 0) < 30 * 60_000L &&
            Regex("^(Re: )?\\[[\\w.-]+/[\\w.-]+]").containsMatchIn(subject.trim()) && ('@' !in from || "notifications@github.com" in from)
}
