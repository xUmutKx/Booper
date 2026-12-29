package app.booper.engine

import java.io.File

/** The last look of a conversation with an assistant, sealed, so that it stands there at once while the page is still asked. */
internal object TalkShelf {
    private fun dir(acc: String) = File(Engine.appContext().cacheDir, "cltalk/$acc")
    private fun file(acc: String, id: String) = File(dir(acc), java.security.MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }.take(32))
    fun read(acc: String, id: String): String = runCatching { file(acc, id).takeIf { it.exists() }?.let { Safe.read(it) } }.getOrNull().orEmpty()
    fun keep(acc: String, id: String, text: String) {
        if (id.isEmpty() || text.length > 8_000_000) return
        runCatching {
            val d = dir(acc); d.mkdirs(); Safe.write(file(acc, id), text)
            // the newest hundred, and not more than 150 MB of them
            var room = 150_000_000L
            d.listFiles()?.sortedByDescending { it.lastModified() }?.forEachIndexed { i, f -> room -= f.length(); if (i > 0 && (i >= 100 || room < 0)) f.delete() }
        }
    }
    fun drop(acc: String) { runCatching { dir(acc).deleteRecursively() } }
}
