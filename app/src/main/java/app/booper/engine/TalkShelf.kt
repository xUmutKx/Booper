package app.booper.engine

import org.json.JSONArray
import org.json.JSONObject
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
    fun drop(acc: String) { runCatching { dir(acc).deleteRecursively() }; runCatching { pics(acc).deleteRecursively() } }

    // ---------- pictures: they come inside the conversation and are many times larger than its words
    private fun pics(acc: String) = File(Engine.appContext().cacheDir, "clpics/$acc")
    private const val REF = "_pic"
    private var written = 0
    /** Takes the pictures out of [v] and puts each in a file of its own, once; what stays behind is a name. A picture that can not be written stays where it is. */
    fun pack(acc: String, v: Any?) {
        when (v) {
            is JSONArray -> for (i in 0 until v.length()) pack(acc, v.opt(i))
            is JSONObject -> {
                val data = v.opt("data") as? String
                if (data != null && data.length > 4_000 && v.has("media_type")) runCatching {
                    val n = java.security.MessageDigest.getInstance("SHA-256").digest(data.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
                    val f = File(pics(acc).apply { mkdirs() }, n)
                    synchronized(this) { if (!f.exists()) { Safe.write(f, data); if (written++ % 40 == 0) trim(acc) } }
                    if (f.exists()) { v.remove("data"); v.put(REF, n) }
                }
                // the same picture a second time, which nothing here reads
                if ((v.opt("base64") as? String).orEmpty().length > 4_000) v.remove("base64")
                v.keys().asSequence().toList().forEach { k -> v.opt(k).let { if (it is JSONObject || it is JSONArray) pack(acc, it) } }
            }
        }
    }
    /** The newest pictures, 400 MB of them. */
    private fun trim(acc: String) {
        var room = 400_000_000L
        pics(acc).listFiles()?.sortedByDescending { it.lastModified() }?.forEach { f -> room -= f.length(); if (room < 0) f.delete() }
    }
    /** The picture of [source], as it came; empty when it is gone. */
    fun picture(acc: String, source: JSONObject): String {
        (source.opt("data") as? String)?.takeIf { it.isNotEmpty() }?.let { return it }
        val f = File(pics(acc), source.optString(REF).ifEmpty { return "" })
        return runCatching { Safe.read(f).also { f.setLastModified(System.currentTimeMillis()) } }.getOrDefault("")
    }
    /** Every picture that [v] names is still there. */
    fun complete(acc: String, v: Any?): Boolean = when (v) {
        is JSONArray -> (0 until v.length()).all { complete(acc, v.opt(it)) }
        is JSONObject -> (!v.has(REF) || File(pics(acc), v.optString(REF)).exists()) && v.keys().asSequence().all { k -> v.opt(k).let { (it !is JSONObject && it !is JSONArray) || complete(acc, it) } }
        else -> true
    }
}
