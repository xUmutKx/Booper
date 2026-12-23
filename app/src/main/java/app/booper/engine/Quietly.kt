package app.booper.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** A read that is tried again without a word for a while: most failures are a moment's noise. */
internal suspend fun <T> quietly(lasting: (Throwable) -> Boolean = { false }, window: Long = 18_000, f: suspend () -> T): T {
    val end = System.currentTimeMillis() + window
    var wait = 1000L
    while (true) try { return f() } catch (e: CancellationException) { throw e } catch (e: Throwable) {
        if (lasting(e) || System.currentTimeMillis() + wait > end) throw e
        delay(wait); wait = minOf(wait * 2, 5000)
    }
}
