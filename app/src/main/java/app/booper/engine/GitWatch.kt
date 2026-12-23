package app.booper.engine

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.R
import app.booper.data.Prefs
import app.booper.ui.L
import app.booper.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/** Tells when a GitHub Actions run of a recently pushed repository has finished. */
object GitWatch {
    private fun sp() = Engine.appContext().getSharedPreferences("booper_git", 0)
    private val one = Mutex()
    private var onNow: Boolean? by mutableStateOf(null)
    private var failNow: Boolean? by mutableStateOf(null)
    private var mineNow: Boolean? by mutableStateOf(null)
    var enabled: Boolean
        get() = onNow ?: sp().getBoolean("runs", true)
        set(v) { onNow = v; sp().edit().putBoolean("runs", v).remove("since").apply() }
    var onlyFailed: Boolean
        get() = failNow ?: sp().getBoolean("runsFailed", false)
        set(v) { failNow = v; sp().edit().putBoolean("runsFailed", v).apply() }
    var onlyMine: Boolean
        get() = mineNow ?: sp().getBoolean("runsMine", false)
        set(v) { mineNow = v; sp().edit().putBoolean("runsMine", v).apply() }

    private fun list(a: JSONArray?) = (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }
    private fun millis(s: String) = runCatching { java.time.Instant.parse(s).toEpochMilli() }.getOrDefault(0L)

    suspend fun look() = one.withLock {
        if (!enabled || !GitHub.on) return@withLock
        val since = sp().getLong("since", 0)
        // the first look only notes the time: what finished before is not news
        if (since == 0L) { sp().edit().putLong("since", System.currentTimeMillis()).apply(); return@withLock }
        val seen = sp().getString("seen", "").orEmpty().split(',').filter { it.isNotEmpty() }.toMutableList()
        try {
            for (repo in list(JSONArray(GitHub.get("user/repos?sort=pushed&per_page=10")))) {
                val name = repo.optString("full_name")
                val runs = try { list(JSONObject(GitHub.get("repos/$name/actions/runs?status=completed&per_page=5")).optJSONArray("workflow_runs")) }
                catch (e: GitError) { continue }
                for (r in runs.asReversed()) {
                    val id = r.optLong("id"); val mark = "$id.${r.optInt("run_attempt")}"
                    if (millis(r.optString("updated_at")) <= since || mark in seen) continue
                    seen.add(mark)
                    val end = r.optString("conclusion")
                    if (end == "skipped") continue
                    if (onlyFailed && end != "failure" && end != "timed_out" && end != "startup_failure") continue
                    if (onlyMine && !r.optJSONObject("actor")?.optString("login").equals(GitHub.me?.user, true)) continue
                    tell(name, r)
                }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            // no connection or a refused token: the next look tries again
        } finally { sp().edit().putString("seen", seen.takeLast(300).joinToString(",")).apply() }
    }

    private suspend fun tell(repo: String, r: JSONObject) {
        val app = Engine.appContext()
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val id = r.optLong("id"); val end = r.optString("conclusion")
        val word = when (end) { "success" -> "✅ " + L("Succeeded"); "cancelled" -> "⏹ " + L("Cancelled"); "failure" -> "❌ " + L("Failed"); else -> "⚠️ $end" }
        val secs = ((millis(r.optString("updated_at")) - millis(r.optString("run_started_at"))) / 1000).coerceAtLeast(0)
        val line = "$word · ${r.optString("name")} #${r.optInt("run_number")} · ${r.optString("head_branch")} · ${secs / 60}:${"%02d".format(secs % 60)}"
        // a failed one says where it broke
        val broke = if (end != "failure") "" else runCatching {
            list(JSONObject(GitHub.get("repos/$repo/actions/runs/$id/jobs?per_page=30")).optJSONArray("jobs")).filter { it.optString("conclusion") == "failure" }.joinToString("\n") { j ->
                j.optString("name") + ": " + list(j.optJSONArray("steps")).filter { it.optString("conclusion") == "failure" }.joinToString { it.optString("name") }
            }
        }.getOrDefault("")
        val n = "git_$id".hashCode()
        val open = PendingIntent.getActivity(app, n, Intent(app, MainActivity::class.java).putExtra("gitRepo", repo).putExtra("gitRun", id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val show = Prefs.v.notifPreview && !Prefs.v.obscureAll
        val b = NotificationCompat.Builder(app, Notifier.CH_GIT).setSmallIcon(R.drawable.ic_net_github).setColor(0xFF000000.toInt())
            .setContentTitle(if (show) repo.substringAfter('/') else "GitHub").setContentText(if (show) line else word).setAutoCancel(true).setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        if (show) b.setStyle(NotificationCompat.BigTextStyle().bigText(listOf(line, r.optString("display_title"), broke).filter { it.isNotBlank() }.joinToString("\n")))
        runCatching { NotificationManagerCompat.from(app).notify(n, b.build()) }
    }
}
