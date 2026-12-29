package app.booper.engine

import app.booper.data.Store
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Sites that want to see a person. Only the person can show it; what is done here is that they are asked once and not over
 * and over: what they passed is kept, its page is not thrown away and loaded anew, and a site that still waits for them is left alone.
 */
object Checks {
    private val sp get() = Engine.appContext().getSharedPreferences("booper_checks", 0)
    /** Accounts whose site waits for the person; known also after the app was closed. */
    val asked: MutableStateFlow<Set<String>> by lazy { MutableStateFlow(sp.getStringSet("asked", emptySet()).orEmpty().toSet()) }
    private const val HOUR = 3600_000L

    @Synchronized fun hear(accId: String, on: Boolean) {
        val now = System.currentTimeMillis(); val was = accId in asked.value; val e = sp.edit()
        if (on) {
            e.putLong("seen_$accId", now)
            val acc = Store.account(accId)
            // out of sight it is told once; again only when it was passed in between, or a day has gone by
            if (acc != null && Engine.front.value <= 0 && now - sp.getLong("told_$accId", 0) > 24 * HOUR) { e.putLong("told_$accId", now); Notifier.human(acc) }
        } else if (was) { e.putLong("passed_$accId", now).remove("told_$accId"); Notifier.humanGone(accId); Engine.keepSign(accId) }
        if (on != was) { asked.value = if (on) asked.value + accId else asked.value - accId; e.putStringSet("asked", asked.value) }
        e.apply()
    }
    /** Out of sight there is no use in asking a site again that waits for the person: a look every three hours, in case it changed its mind. */
    fun waits(accId: String) = accId in asked.value && System.currentTimeMillis() - sp.getLong("seen_$accId", 0) < 3 * HOUR
    /** Passed within the last day: its page stays, since a new one is what makes the site ask again. */
    fun fresh(accId: String) = System.currentTimeMillis() - sp.getLong("passed_$accId", 0) < 24 * HOUR
}
