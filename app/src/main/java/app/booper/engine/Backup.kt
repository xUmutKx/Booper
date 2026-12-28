package app.booper.engine

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Full data backup (accounts, sessions, chats, settings) as a zip; media cache is skipped. */
object Backup {
    private fun roots(c: Context) = listOf("files" to c.filesDir, "shared_prefs" to File(c.applicationInfo.dataDir, "shared_prefs"), "databases" to File(c.applicationInfo.dataDir, "databases"))

    fun export(c: Context, uri: Uri) {
        c.contentResolver.openOutputStream(uri)!!.use { os -> write(c, os.buffered()) }
    }

    /** Writes the whole backup as a zip; [os] is flushed but left open. */
    fun write(c: Context, os: java.io.OutputStream) {
        run {
            ZipOutputStream(os).let { z ->
                for ((name, dir) in roots(c)) {
                    if (!dir.exists()) continue
                    dir.walkTopDown().onEnter { !(dir == c.filesDir && it.parentFile == dir && it.name in setOf("media", "mail", "feed", "git", "image_cache", "offline")) }.filter { it.isFile && !it.name.endsWith(".lost") && !it.name.endsWith(".tmp") }.forEach { f ->
                        // the phone's own key does not go along: another phone could not use it
                        val open = Safe.portable(f)
                        z.putNextEntry(ZipEntry(name + "/" + f.relativeTo(dir).path))
                        if (open != null) z.write(open) else f.inputStream().use { it.copyTo(z) }
                        z.closeEntry()
                    }
                }
                z.finish(); z.flush()
            }
        }
    }

    fun encrypted(c: Context, uri: Uri): Boolean = c.contentResolver.openInputStream(uri)!!.use { Vault.isVault(it) }

    /** Restores an encrypted backup: it is opened and checked completely before anything is replaced. */
    fun import(c: Context, uri: Uri, password: String) {
        val tmp = File(c.noBackupFilesDir, "restore.zip")
        try {
            c.contentResolver.openInputStream(uri)!!.buffered().use { i -> tmp.outputStream().buffered().use { Vault.open(i, password, it) } }
            unpack(c, tmp.inputStream())
        } finally { tmp.delete() }
    }

    fun import(c: Context, uri: Uri) = unpack(c, c.contentResolver.openInputStream(uri)!!)

    private fun unpack(c: Context, from: java.io.InputStream) {
        val map = roots(c).toMap()
        from.use { ins ->
            ZipInputStream(ins.buffered()).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    val root = map[e.name.substringBefore('/')]
                    val rel = e.name.substringAfter('/', "")
                    if (root != null && rel.isNotEmpty() && !e.isDirectory && ".." !in rel) {
                        val out = File(root, rel); out.parentFile?.mkdirs()
                        out.outputStream().use { z.copyTo(it) }
                    }
                    e = z.nextEntry
                }
            }
        }
    }

    fun crashFile(c: Context) = File(c.filesDir, "crash.log")

    fun installCrashLogger(c: Context) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val f = crashFile(c)
                if (f.length() > 512_000) f.writeText("")
                val entry = "=== ${java.util.Date()} · thread ${t.name} · ${app.booper.BuildConfig.VERSION_NAME}\n${e.stackTraceToString()}\n"
                f.appendText(entry)
                pendingFile(c).writeText("Crash\n" + entry.take(12000))
            }
            prev?.uncaughtException(t, e)
        }
    }

    private fun pendingFile(c: Context) = File(c.filesDir, "problem.pending")

    /**
     * A crash or ANR since the last check, as text for a bug report; null when there is none.
     * Crashes come from our own handler; ANRs (and native crashes) from the system's exit records (Android 11+).
     */
    fun pendingProblem(c: Context): String? {
        val sp = c.getSharedPreferences("booper", 0)
        var out = pendingFile(c).takeIf { it.exists() }?.readText()
        if (android.os.Build.VERSION.SDK_INT >= 30) runCatching {
            val since = sp.getLong("exitChecked", System.currentTimeMillis())
            val am = c.getSystemService(android.app.ActivityManager::class.java)
            val r = am.getHistoricalProcessExitReasons(c.packageName, 0, 5).firstOrNull {
                it.timestamp > since && (it.reason == android.app.ApplicationExitInfo.REASON_ANR || it.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE)
            }
            sp.edit().putLong("exitChecked", System.currentTimeMillis()).apply()
            if (r != null && out == null) {
                val kind = if (r.reason == android.app.ApplicationExitInfo.REASON_ANR) "ANR (app not responding)" else "Native crash"
                val trace = runCatching { r.traceInputStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                    .lines().filter { "app.booper" in it || it.startsWith("\"main\"") || "at " in it }.take(80).joinToString("\n")
                out = "$kind\n=== ${java.util.Date(r.timestamp)} · ${r.description ?: ""}\n$trace"
                runCatching { crashFile(c).appendText(out + "\n") }
            }
        }
        return out
    }
    fun clearProblem(c: Context) { pendingFile(c).delete() }

    /** GitHub "new issue" link prefilled with the problem (the user reviews it before submitting). */
    fun issueUrl(problem: String): String {
        val title = "Crash: " + problem.lineSequence().drop(1).firstOrNull { "Exception" in it || "Error" in it || "ANR" in it }?.trim()?.take(90).orEmpty().ifBlank { problem.lineSequence().first() }
        val body = "**Booper ${app.booper.BuildConfig.VERSION_NAME}** · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}\n\n" +
            "What were you doing when it happened?\n\n\n```\n" + problem.take(5500) + "\n```"
        fun e(x: String) = java.net.URLEncoder.encode(x, "UTF-8")
        return "https://github.com/xUmutKx/Booper/issues/new?title=${e(title)}&labels=bug&body=${e(body)}"
    }

    /** Crash log plus this app's recent logcat lines (own process only, no root needed). */
    fun report(c: Context): String {
        val crash = crashFile(c).takeIf { it.exists() }?.readText().orEmpty()
        val log = runCatching { Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "400", "--pid=${android.os.Process.myPid()}")).inputStream.bufferedReader().readText() }.getOrDefault("")
        return "Booper ${app.booper.BuildConfig.VERSION_NAME} · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}\n\n--- crashes ---\n${crash.ifBlank { "(none)" }}\n\n--- logcat ---\n$log"
    }
}
