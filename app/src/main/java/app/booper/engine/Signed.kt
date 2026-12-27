package app.booper.engine

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Fetches what only opens with the cookies of an account's own web profile. */
object Signed {
    class Got(val file: File, val mime: String, val disposition: String)

    /** Each stop of the way gets its own cookies, never those of another host. Null when nothing came. */
    fun get(accId: String, src: String, to: File, referer: String = "", agent: String = Engine.MOBILE_UA): Got? {
        val jar = Engine.cookies(accId)
        var at = src
        for (hop in 0 until 8) {
            if (!at.startsWith("https://")) return null
            val c = URL(at).openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false; c.connectTimeout = 15_000; c.readTimeout = 60_000
                jar.getCookie(at)?.let { c.setRequestProperty("Cookie", it) }
                c.setRequestProperty("User-Agent", agent); if (referer.isNotEmpty()) c.setRequestProperty("Referer", referer)
                val code = c.responseCode
                if (code in 300..399) { at = URL(URL(at), c.getHeaderField("Location") ?: return null).toString(); continue }
                if (code != 200) return null
                c.inputStream.use { i -> to.outputStream().use { i.copyTo(it) } }
                return Got(to, c.contentType.orEmpty().substringBefore(';').trim(), c.getHeaderField("Content-Disposition").orEmpty()).takeIf { to.length() > 0 }
            } finally { c.disconnect() }
        }
        return null
    }
}
