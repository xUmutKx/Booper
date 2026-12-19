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
        c.contentResolver.openOutputStream(uri)!!.use { os ->
            ZipOutputStream(os.buffered()).use { z ->
                for ((name, dir) in roots(c)) {
                    if (!dir.exists()) continue
                    dir.walkTopDown().filter { it.isFile }.forEach { f ->
                        z.putNextEntry(ZipEntry(name + "/" + f.relativeTo(dir).path))
                        f.inputStream().use { it.copyTo(z) }
                        z.closeEntry()
                    }
                }
            }
        }
    }

    fun import(c: Context, uri: Uri) {
        val map = roots(c).toMap()
        c.contentResolver.openInputStream(uri)!!.use { ins ->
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
                f.appendText("=== ${java.util.Date()} · thread ${t.name} · ${app.booper.BuildConfig.VERSION_NAME}\n${e.stackTraceToString()}\n")
            }
            prev?.uncaughtException(t, e)
        }
    }

    /** Crash log plus this app's recent logcat lines (own process only, no root needed). */
    fun report(c: Context): String {
        val crash = crashFile(c).takeIf { it.exists() }?.readText().orEmpty()
        val log = runCatching { Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "400", "--pid=${android.os.Process.myPid()}")).inputStream.bufferedReader().readText() }.getOrDefault("")
        return "Booper ${app.booper.BuildConfig.VERSION_NAME} · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}\n\n--- crashes ---\n${crash.ifBlank { "(none)" }}\n\n--- logcat ---\n$log"
    }
}
