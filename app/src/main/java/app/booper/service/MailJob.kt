package app.booper.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import app.booper.engine.MailWatch
import app.booper.engine.Rest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Looks for mail now and then without a running service: Android wakes Booper, it looks, and it may sleep again. */
class MailJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(p: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.IO).launch { runCatching { withTimeoutOrNull(90_000) { MailWatch.look(true); app.booper.engine.GitWatch.look() } }; jobFinished(p, false) }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { work?.cancel(); return true }

    companion object {
        private const val ID = 4243
        fun plan(c: Context) { runCatching { arrange(c) } }
        private fun arrange(c: Context) {
            val js = c.getSystemService(JobScheduler::class.java)
            // also beside the connected chats: their service's own clock stands still while the phone sleeps
            val mail = MailWatch.enabled && !Rest.off(Rest.MAIL)
            val needed = mail || app.booper.engine.GitWatch.on && !Rest.off(Rest.GIT)
            if (!needed) { js.cancel(ID); return }
            val every = MailWatch.minutes.coerceAtLeast(15) * 60_000L
            if (js.getPendingJob(ID)?.intervalMillis == every) return
            js.schedule(JobInfo.Builder(ID, ComponentName(c, MailJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(every).setPersisted(true).build())
        }
    }
}
