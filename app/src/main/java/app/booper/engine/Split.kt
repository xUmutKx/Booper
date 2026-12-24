package app.booper.engine

import android.content.Context
import android.net.Uri
import app.booper.ui.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** A file over the size a message can carry goes as numbered parts (.001, .002 …); 7-Zip and ZArchiver join them. */
object Split {
    const val PART = 85 * 1024 * 1024
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun size(c: Context, u: Uri): Long = runCatching { c.contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } }.getOrNull() ?: -1L
    fun parts(size: Long) = ((size + PART - 1) / PART).toInt()

    /** One part after the other, so that only one is in memory. */
    fun send(c: Context, key: String, u: Uri, name: String, size: Long) = io.launch {
        val n = parts(size)
        val buf = ByteArray(PART)
        runCatching {
            c.contentResolver.openInputStream(u)!!.use { input ->
                for (i in 1..n) {
                    var got = 0
                    while (got < PART) { val r = input.read(buf, got, PART - got); if (r < 0) break; got += r }
                    if (got == 0) break
                    val note = if (i == 1) L("%d parts; open the .001 file with 7-Zip or ZArchiver").format(n) else ""
                    Native.sendMedia(key, "doc:application/octet-stream", "$name.%03d".format(i), buf.copyOf(got), note).join()
                }
            }
        }.onFailure { kotlinx.coroutines.withContext(Dispatchers.Main) { android.widget.Toast.makeText(c, L("Not sent") + ": " + (it.message ?: ""), android.widget.Toast.LENGTH_LONG).show() } }
    }
}
