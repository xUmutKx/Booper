package app.booper.engine

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import app.booper.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Looks for a newer release on GitHub, downloads it and hands it to Android's installer. */
object Updater {
    class Release(val tag: String, val code: Int, val url: String, val size: Long, val sha256: String)

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** The newer version that was found. */
    var found by mutableStateOf<Release?>(null)
    /** Shows the question on top of the app. */
    var ask by mutableStateOf(false)
    /** 0..100 while downloading, -1 otherwise. */
    var progress by mutableStateOf(-1)
    var error by mutableStateOf("")
    var checking by mutableStateOf(false)

    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    private val auto = mutableStateOf<Boolean?>(null)
    var enabled: Boolean
        get() = auto.value ?: sp().getBoolean("autoUpdate", true)
        set(v) { auto.value = v; sp().edit().putBoolean("autoUpdate", v).apply() }

    private fun dir() = File(Engine.appContext().filesDir, "update").apply { mkdirs() }

    /** Asks GitHub at most every six hours, unless [now]. */
    fun check(now: Boolean = false, done: (String) -> Unit = {}) {
        // builds made by hand have no release number to compare
        if (checking || (!now && (!enabled || BuildConfig.VERSION_CODE <= 1))) return
        val last = sp().getLong("updateAt", 0)
        if (!now && System.currentTimeMillis() - last < 6 * 3600_000L) return
        checking = true
        io.launch {
            val r = runCatching { latest() }
            checking = false
            r.onSuccess { rel ->
                sp().edit().putLong("updateAt", System.currentTimeMillis()).apply()
                if (rel != null && rel.code > BuildConfig.VERSION_CODE) {
                    found = rel
                    if (now) ask = true
                    else if (sp().getInt("updateTold", 0) != rel.code) { sp().edit().putInt("updateTold", rel.code).apply(); ask = true; Notifier.update(rel.tag) }
                    done("")
                } else { found = null; dir().listFiles()?.forEach { it.delete() }; done("Booper is up to date") }
            }.onFailure { done("Could not check for updates") }
        }
    }

    private fun latest(): Release? {
        val cn = URL("https://api.github.com/repos/xUmutKx/Booper/releases/latest").openConnection() as HttpURLConnection
        cn.connectTimeout = 12_000; cn.readTimeout = 15_000
        cn.setRequestProperty("Accept", "application/vnd.github+json"); cn.setRequestProperty("User-Agent", "BooperAndroid")
        val o = JSONObject(cn.inputStream.bufferedReader().use { it.readText() })
        val tag = o.getString("tag_name")
        val code = Regex("^v?\\d+\\.\\d+\\.(\\d+)$").find(tag)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val list = o.getJSONArray("assets")
        val a = (0 until list.length()).map { list.getJSONObject(it) }.firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
        return Release(tag, code, a.getString("browser_download_url"), a.optLong("size"), a.optString("digest").removePrefix("sha256:"))
    }

    fun install() {
        val r = found ?: return
        if (progress >= 0) return
        progress = 0; error = ""
        io.launch {
            val apk = File(dir(), "Booper-${r.code}.apk")
            val ok = runCatching {
                if (!apk.exists()) {
                    dir().listFiles()?.forEach { it.delete() }
                    val part = File(dir(), "part")
                    val sum = MessageDigest.getInstance("SHA-256")
                    val cn = URL(r.url).openConnection() as HttpURLConnection
                    cn.connectTimeout = 15_000; cn.readTimeout = 30_000; cn.setRequestProperty("User-Agent", "BooperAndroid")
                    cn.inputStream.use { i -> part.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024); var got = 0L
                        while (true) {
                            val n = i.read(buf); if (n < 0) break
                            out.write(buf, 0, n); sum.update(buf, 0, n); got += n
                            if (r.size > 0) progress = (got * 100 / r.size).toInt().coerceIn(0, 100)
                        }
                    } }
                    val hex = sum.digest().joinToString("") { "%02x".format(it) }
                    if (r.sha256.isNotBlank() && !hex.equals(r.sha256, true)) { part.delete(); throw java.io.IOException("The download was damaged") }
                    if (!part.renameTo(apk)) throw java.io.IOException("The download could not be saved")
                }
                open(apk)
            }
            progress = -1
            ok.onFailure { error = it.message ?: "Download failed" }.onSuccess { ask = false }
        }
    }

    private fun open(apk: File) {
        val c: Context = Engine.appContext()
        val uri = FileProvider.getUriForFile(c, "app.booper.files", apk)
        c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
