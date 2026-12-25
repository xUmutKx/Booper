package app.booper.engine

import java.io.File

/** The last look of a conversation with an assistant, sealed, so that it stands there at once while the page is still asked. */
internal object TalkShelf {
    private fun dir(acc: String) = File(Engine.appContext().cacheDir, "cltalk/$acc")
    private fun file(acc: String, id: String) = File(dir(acc), java.security.MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }.take(32))
    fun read(acc: String, id: String): String = runCatching { file(acc, id).takeIf { it.exists() }?.let { Safe.read(it) } }.getOrNull().orEmpty()
    fun keep(acc: String, id: String, text: String) {
        if (id.isEmpty() || text.length > 3_000_000) return
        runCatching {
            val d = dir(acc); d.mkdirs(); Safe.write(file(acc, id), text)
            d.listFiles()?.sortedByDescending { it.lastModified() }?.drop(40)?.forEach { it.delete() }
        }
    }
    fun drop(acc: String) { runCatching { dir(acc).deleteRecursively() } }
}
