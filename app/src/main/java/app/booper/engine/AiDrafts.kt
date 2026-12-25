package app.booper.engine

import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What was typed and attached but not sent yet, kept per conversation so that it is still there after the app was closed. */
object AiDrafts {
    private fun dir(key: String) = File(File(Engine.appContext().filesDir, "drafts"), Engine.hash(key))

    fun text(key: String): String = runCatching { Safe.unlock(File(dir(key), "text").readText()) }.getOrDefault("")
    fun setText(key: String, text: String) {
        val f = File(dir(key), "text")
        if (text.isEmpty()) f.delete() else runCatching { f.parentFile?.mkdirs(); f.writeText(Safe.lock(text)) }
    }

    fun files(key: String): List<ClaudeFile> = runCatching {
        val d = dir(key); val a = JSONArray(File(d, "files").readText())
        (0 until a.length()).map { a.getJSONObject(it) }.map { ClaudeFile(it.getString("n"), it.getString("m"), File(d, it.getString("f")).readBytes()) }
    }.getOrDefault(emptyList())
    fun setFiles(key: String, files: List<ClaudeFile>) {
        val d = dir(key)
        d.listFiles { f -> f.name != "text" }?.forEach { it.delete() }
        if (files.isEmpty()) return
        runCatching {
            d.mkdirs()
            val a = JSONArray()
            files.forEachIndexed { i, f -> File(d, "f$i").writeBytes(f.bytes); a.put(JSONObject().put("n", f.name).put("m", f.mime).put("f", "f$i")) }
            File(d, "files").writeText(a.toString())
        }
    }

    /** Attachments of an ordinary chat: what was picked is copied, the permission for the original ends with the app. */
    fun keepPicked(key: String, picked: List<Pair<Uri, String?>>) {
        val c = Engine.appContext(); val d = dir("chat|$key")
        val a = JSONArray(); val used = HashSet<String>()
        picked.forEach { (uri, mime) ->
            runCatching {
                val mine = uri.authority == "app.booper.files" && uri.path.orEmpty().contains("/drafts/")
                var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
                if (!mine) c.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) name = it.getString(0) ?: name }
                val m = mime ?: c.contentResolver.getType(uri) ?: ""
                val folder = if (mine) uri.pathSegments.dropLast(1).last() else "p" + Engine.hash(uri.toString())
                val f = File(File(d, folder), name.replace('/', '_'))
                if (!mine && (!f.exists() || uri.authority == "app.booper.files")) { f.parentFile?.mkdirs(); c.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } } }
                f.parentFile?.setLastModified(System.currentTimeMillis()) // still wanted: a send that is reading it keeps it
                used.add(folder); a.put(JSONObject().put("d", folder).put("n", f.name).put("m", m))
            }
        }
        d.listFiles()?.filter { it.isDirectory && it.name !in used && System.currentTimeMillis() - it.lastModified() > 3600_000 }?.forEach { it.deleteRecursively() }
        if (a.length() == 0) File(d, "list").delete() else runCatching { d.mkdirs(); File(d, "list").writeText(a.toString()) }
    }
    fun picked(key: String): List<Pair<Uri, String?>> = runCatching {
        val c = Engine.appContext(); val d = dir("chat|$key"); val a = JSONArray(File(d, "list").readText())
        (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { o ->
            val f = File(File(d, o.getString("d")), o.getString("n"))
            if (!f.exists()) null else FileProvider.getUriForFile(c, "app.booper.files", f) to o.getString("m").ifBlank { null }
        }
    }.getOrDefault(emptyList())
}
