package app.booper.engine

import android.content.Context
import android.net.Uri
import app.booper.data.Network
import app.booper.data.Store
import app.booper.ui.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** A file over the size a message can carry goes as numbered parts (.001, .002 …); Booper, 7-Zip and ZArchiver join them. */
object Split {
    /** The most one message takes: Discord stops at 10 MB without Nitro; for the others it is what the phone can hold at once. */
    fun limit(key: String): Long = if (discord(key)) 10L * 1024 * 1024 else 90L * 1024 * 1024
    private fun part(key: String) = if (discord(key)) 9_500 * 1024 else 85 * 1024 * 1024
    private fun discord(key: String) = Store.account(key.substringBefore('|'))?.network == Network.DISCORD
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun size(c: Context, u: Uri): Long = runCatching { c.contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } }.getOrNull() ?: -1L
    fun parts(key: String, size: Long) = ((size + part(key) - 1) / part(key)).toInt()

    /** One part after the other, so that only one is on the phone twice. */
    fun send(c: Context, key: String, u: Uri, name: String, size: Long) = io.launch {
        val n = parts(key, size); val most = part(key)
        runCatching {
            c.contentResolver.openInputStream(u)!!.use { input ->
                val buf = ByteArray(1 shl 16)
                for (i in 1..n) {
                    val f = java.io.File(c.cacheDir, "part_${System.currentTimeMillis()}")
                    try {
                        var got = 0
                        f.outputStream().use { o -> while (got < most) { val r = input.read(buf, 0, minOf(buf.size, most - got)); if (r < 0) break; o.write(buf, 0, r); got += r } }
                        if (got == 0) break
                        val note = if (i == 1) L("%d parts; a tap on one joins them in Booper, elsewhere open the .001 file with 7-Zip or ZArchiver").format(n) else ""
                        Native.sendStream(key, "doc:application/octet-stream", "$name.%03d".format(i), note) { f.inputStream() }.join()
                    } finally { f.delete() }
                }
            }
        }.onFailure { kotlinx.coroutines.withContext(Dispatchers.Main) { android.widget.Toast.makeText(c, L("Not sent") + ": " + (it.message ?: ""), android.widget.Toast.LENGTH_LONG).show() } }
    }
}
