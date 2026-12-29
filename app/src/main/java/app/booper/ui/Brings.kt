package app.booper.ui

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import app.booper.engine.Engine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Files that are fetched for the person. The fetching belongs to no row and no screen: a list that is scrolled takes its rows
 * away, and with them everything they had begun.
 */
internal object Brings {
    /** What is on its way now, to be shown by whatever row is there at the time. */
    val busy = mutableStateMapOf<String, Boolean>()
    private val running = HashMap<String, Deferred<File>>()

    /** The file [to], fetched once however many ask for it, and to the end even if none of them waits any longer. Main thread. */
    suspend fun once(to: File, get: suspend () -> ByteArray): File {
        if (to.length() > 0) return to
        val job = running.getOrPut(to.path) { feedScope.async(start = CoroutineStart.LAZY) {
            try {
                val b = get(); if (b.isEmpty()) error(L("Did not work"))
                withContext(Dispatchers.IO) { to.parentFile?.mkdirs(); val part = File(to.path + ".part"); part.writeBytes(b); if (!part.renameTo(to)) error(L("Couldn't save")) }
                to
            } finally { running.remove(to.path) }
        } }
        return job.await()
    }

    /** Fetches, keeps in Download and opens it, the last only while the person is still where it was asked for. */
    fun keep(ctx: Context, key: String, name: String, get: suspend () -> File) {
        if (busy.containsKey(key)) return
        busy[key] = true; val from = Nav.stack.lastOrNull()
        feedScope.launch {
            try {
                val f = get(); val kept = withContext(Dispatchers.IO) { saveToDownloads(ctx.applicationContext, f, name) }
                Toast.makeText(ctx, if (kept) L("Saved to Download") + ": " + name else L("Couldn't save"), Toast.LENGTH_LONG).show()
                if (Engine.front.value > 0 && Nav.stack.lastOrNull() == from) runCatching { openFile(ctx, f, name) }
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { Toast.makeText(ctx, name + ": " + (e.message ?: L("Did not work")), Toast.LENGTH_LONG).show() }
            finally { busy.remove(key) }
        }
    }
}
