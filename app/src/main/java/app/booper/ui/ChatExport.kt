package app.booper.ui

import android.content.Context
import android.net.Uri
import app.booper.data.Media
import app.booper.data.Message
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Native
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A chat as it is written out: as text, or as a ZIP with a page that looks like the chat and the files beside it. */
object ChatExport {
    /** A merged chat goes out as the one it is on the screen. */
    private fun messages(key: String): List<Pair<String, Message>> = Store.linked(key).flatMap { k -> Store.messages.value[k].orEmpty().map { k to it } }.sortedBy { it.second.ts }

    private fun stampOf(ts: Long) = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date(ts))

    /** The name a file has in the ZIP: when it was sent, and what it was called or a few letters that tell it apart. The same in every export, so that two can be put into one folder. */
    private fun fileName(k: String, m: Message, i: Int, md: Media): String {
        val own = if (md.type == "file") md.dur.substringBefore('|').replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().takeLast(80) else ""
        val ext = when (md.type) { "image" -> "jpg"; "video" -> "mp4"; "audio" -> "ogg"; "sticker" -> "webp"; else -> own.substringAfterLast('.', "bin") }
        val mark = Engine.hash("$k|${m.id}|$i").take(6)
        return if (own.isEmpty()) "${stampOf(m.ts)}_$mark.$ext" else "${stampOf(m.ts)}_${mark}_$own"
    }

    private fun who(k: String, m: Message) = if (m.out) L("You") else m.sender.ifBlank { Store.chat(k)?.title.orEmpty() }
    private fun secret(m: Message) = m.viewOnce

    fun text(key: String, title: String, net: String, names: Map<String, String> = emptyMap()): String = buildString {
        val all = messages(key)
        appendLine("$title \u00b7 $net \u00b7 ${all.size}"); appendLine()
        all.forEach { (k, m) ->
            append("[${m.date} ${m.time}] ").append(who(k, m)).append(": ")
            if (secret(m)) append("<" + L("View-once message") + ">") else {
                append(m.text)
                m.media.forEachIndexed { i, md -> val n = fileName(k, m, i, md); append(" <${names["$k|${m.id}|$i"] ?: n}>") }
            }
            appendLine()
        }
    }

    /** The file of a picture, video, voice message or document, fetched first when it is only on the net. The second value: it is a copy to throw away. */
    private fun fileOf(k: String, md: Media, tries: Int): Pair<File, Boolean>? {
        val video = md.type == "video"
        val src = if ("#v=" in md.src) md.src.substringAfter("#v=") else md.src
        if (src.startsWith("/")) return File(src).takeIf { it.length() > 0 }?.let { it to false }
        if (src.startsWith("http")) {
            if (md.type == "audio") File(Engine.mediaDir(), Engine.hash(src.substringBefore('?')) + ".m4a").takeIf { it.exists() }?.let { return it to false }
            val t = File.createTempFile("export", null, Engine.appContext().cacheDir)
            return runCatching {
                val c = java.net.URL(src).openConnection().apply { connectTimeout = 10_000; readTimeout = 20_000 }
                c.getInputStream().use { i -> t.outputStream().use { o -> i.copyTo(o) } }
                t to true
            }.getOrElse { t.delete(); null }
        }
        val name = if (video) src.replace(".thumb.jpg", ".mp4") else src
        fun there() = (Engine.sharp(name) ?: Engine.fullFile(name))?.takeIf { it.length() > 0 }
        there()?.let { return it to false }
        if (tries <= 0) return null
        // the network is asked for it; a big one may take a while
        runCatching { Native.downloadMedia(k, name) }
        for (i in 0 until tries) { Thread.sleep(500); there()?.let { return it to false } }
        return null
    }

    /** Writes the ZIP and says how many files were not on the phone. [step] is told how far it is. */
    fun zip(ctx: Context, key: String, title: String, net: String, uri: Uri, step: (Int, Int) -> Unit): Int {
        val all = messages(key)
        val total = all.sumOf { (_, m) -> if (secret(m)) 0 else m.media.size }
        var done = 0; var missing = 0
        // when several in a row do not come, the rest is not waited for: old files are often gone from the network
        var failed = 0
        val msgs = JSONArray(); val names = HashMap<String, String>()
        ZipOutputStream(ctx.contentResolver.openOutputStream(uri, "wt")!!.buffered()).use { z ->
            all.forEach { (k, m) ->
                val media = JSONArray()
                if (!secret(m)) m.media.forEachIndexed { i, md ->
                    var name = fileName(k, m, i, md)
                    val label = if (md.type == "file") md.dur.substringBefore('|').ifBlank { name } else name
                    val found = fileOf(k, md, if (failed < 4) 30 else 0)
                    failed = if (found == null) failed + 1 else 0
                    if (found == null) { missing++; names["$k|${m.id}|$i"] = "$name, " + L("not on this phone"); media.put(JSONObject().put("t", md.type).put("f", "").put("n", label)) }
                    else {
                        // a voice message of Instagram is not what its name says
                        if (md.type == "audio" && found.first.name.endsWith(".m4a")) name = name.removeSuffix(".ogg") + ".m4a"
                        names["$k|${m.id}|$i"] = name
                        z.putNextEntry(ZipEntry("media/$name")); found.first.inputStream().use { it.copyTo(z) }; z.closeEntry()
                        media.put(JSONObject().put("t", md.type).put("f", "media/$name").put("n", label))
                        if (found.second) found.first.delete()
                    }
                    step(++done, total)
                }
                msgs.put(JSONObject().put("k", Engine.hash("$k|${m.id}")).put("ts", m.ts).put("day", m.date).put("time", m.time).put("out", m.out).put("who", who(k, m))
                    .put("text", if (secret(m)) "" else m.text).put("media", media)
                    .put("quoted", if (secret(m)) "" else m.quoted).put("re", m.reactions).put("edited", m.edits.isNotEmpty())
                    .put("fwd", if (m.fwd > 0 || m.fwdFrom.isNotBlank()) (L("Forwarded") + " " + m.fwdFrom).trim() else "")
                    .put("gone", if (secret(m)) L("View-once message") else if (m.deleted) L("Deleted message") else ""))
            }
            val say = JSONObject().put("missing", L("not on this phone")).put("edited", L("edited")).put("messages", L("messages")).put("search", L("Search"))
                .put("add", L("Add exports or files")).put("open", L("If pictures do not show: unpack the whole ZIP, or tap the button above and pick the files in the media folder."))
            // no "<" stays in it, so that no message can end the script it stands in
            val data = JSONObject().put("title", title).put("net", net).put("say", say).put("msgs", msgs).toString().replace("<", "\\u003c")
            val page = ctx.assets.open("chat_export.html").use { it.readBytes().decodeToString() }.replace("__DATA__", data)
            val base = title.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifBlank { "chat" }.take(60) + " " + stampOf(System.currentTimeMillis())
            z.putNextEntry(ZipEntry("$base.html")); z.write(page.toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("$base.txt")); z.write(text(key, title, net, names).toByteArray()); z.closeEntry()
        }
        return missing
    }
}
