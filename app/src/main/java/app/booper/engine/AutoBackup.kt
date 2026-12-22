package app.booper.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import java.io.IOException

/** Once a week everything goes, encrypted, into a folder the user picked; the last three files are kept. */
object AutoBackup {
    private const val WEEK = 7 * 24 * 3600_000L
    private const val KEEP = 3
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    private fun bytes(k: String) = Base64.decode(Safe.unlock(sp().getString(k, "").orEmpty()), Base64.NO_WRAP)
    val folder: String get() = sp().getString("abFolder", "").orEmpty()
    val on: Boolean get() = folder.isNotBlank()
    val last: Long get() = sp().getLong("abLast", 0)
    val failed: String get() = sp().getString("abError", "").orEmpty()
    @Volatile private var running = false

    /** The password itself is not stored, only the key made from it. */
    fun turnOn(tree: Uri, password: String) {
        val c = Engine.appContext()
        c.contentResolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val salt = Vault.random(16)
        sp().edit().putString("abKey", Safe.lock(Base64.encodeToString(Vault.key(password, salt), Base64.NO_WRAP))).putString("abSalt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("abFolder", tree.toString()).putString("abFiles", "").putLong("abLast", 0).putLong("abTried", 0).remove("abError").apply()
    }
    fun turnOff() {
        runCatching { Engine.appContext().contentResolver.releasePersistableUriPermission(Uri.parse(folder), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        sp().edit().remove("abFolder").remove("abKey").remove("abSalt").remove("abFiles").remove("abError").apply()
    }

    /** Runs when a week has passed; after a failure it tries again six hours later. */
    fun check() {
        val now = System.currentTimeMillis()
        if (on && now - last > WEEK && now - sp().getLong("abTried", 0) > 6 * 3600_000L) run { _ -> }
    }

    /** [done] gets null, or what went wrong. */
    fun run(done: (String?) -> Unit) {
        synchronized(this) { if (running) return; running = true }
        sp().edit().putLong("abTried", System.currentTimeMillis()).apply()
        Thread {
            val r = runCatching { save(Engine.appContext()) }
            val err = r.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
            sp().edit().apply { if (err == null) { putLong("abLast", System.currentTimeMillis()); remove("abError") } else putString("abError", err) }.apply()
            running = false
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(err) }
        }.start()
    }

    private fun save(c: Context) {
        val tree = Uri.parse(folder); val cr = c.contentResolver
        val name = "booper-" + java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".booper"
        val dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val file = DocumentsContract.createDocument(cr, dir, "application/octet-stream", name) ?: throw IOException("Could not write to the backup folder")
        try {
            val out = cr.openOutputStream(file) ?: throw IOException("Could not write to the backup folder")
            // closed only after a complete backup: the end mark must not be on a half one
            out.buffered().use { raw -> val v = Vault.seal(raw, bytes("abKey"), bytes("abSalt")); Backup.write(c, v); v.close() }
        } catch (e: Throwable) { runCatching { DocumentsContract.deleteDocument(cr, file) }; throw e }
        // only files written here are ever removed
        val files = sp().getString("abFiles", "").orEmpty().split('\n').filter { it.isNotBlank() } + file.toString()
        files.dropLast(KEEP).forEach { runCatching { DocumentsContract.deleteDocument(cr, Uri.parse(it)) } }
        sp().edit().putString("abFiles", files.takeLast(KEEP).joinToString("\n")).apply()
    }
}
