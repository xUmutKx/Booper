package app.booper.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import app.booper.engine.GitHub
import app.booper.engine.GitWatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Looks for finished builds: every 15 minutes woken by Android, and more often while Booper is running anyway. */
class GitJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(p: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.IO).launch { runCatching { withTimeoutOrNull(90_000) { GitWatch.look() } }; jobFinished(p, false) }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { work?.cancel(); return true }

    companion object {
        private const val ID = 4244
        private var loop: Job? = null
        fun plan(c: Context) {
            runCatching {
                val js = c.getSystemService(JobScheduler::class.java)
                if (!GitWatch.enabled || !GitHub.on) { js.cancel(ID); loop?.cancel(); loop = null; return }
                if (js.getPendingJob(ID) == null) js.schedule(JobInfo.Builder(ID, ComponentName(c, GitJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15 * 60_000L).setPersisted(true).build())
                if (loop?.isActive != true) loop = CoroutineScope(Dispatchers.IO).launch { while (isActive) { runCatching { GitWatch.look() }; delay(120_000) } }
            }
        }
    }
}
