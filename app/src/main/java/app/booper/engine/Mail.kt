package app.booper.engine

import android.util.Base64
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Locale
import javax.net.ssl.SSLSocketFactory

/** Plain IMAP/SMTP mail client (Gmail app password or any provider): no server, no Google services, no extra libraries. */

data class MailHead(val uid: Long, val from: String, val fromAddr: String, val to: String, val subject: String, val date: Long, val unread: Boolean, val starred: Boolean, val snippet: String = "")
data class MailFolder(val raw: String, val name: String, val use: String)
data class MailBody(val text: String, val html: String, val attachments: List<String>, val replyTo: String, val to: String, val cc: String, val messageId: String,
    /** The attached files themselves; only there right after the mail was fetched. */
    val files: List<MailFile> = emptyList())
class MailFile(val name: String, val mime: String, val bytes: ByteArray)

private class Untagged { val parts = ArrayList<Any>(); val line get() = parts.filterIsInstance<String>().joinToString(" ") }

class ImapSession(private val host: String, private val user: String, private val pass: String) : MailBox {
    private var sock: java.net.Socket? = null
    private var ins: BufferedInputStream? = null
    private var out: OutputStream? = null
    private var tag = 0
    private var selected = ""
    var exists = 0

    private fun readLine(): String {
        val b = ByteArrayOutputStream()
        while (true) {
            val c = ins!!.read(); if (c < 0) throw java.io.IOException("connection closed")
            if (c == '\n'.code) break
            if (c != '\r'.code) b.write(c)
        }
        return b.toString("ISO-8859-1")
    }

    @Synchronized override fun connect() {
        close()
        // a server that cannot be reached is given up after a moment, not after minutes
        val raw = java.net.Socket().apply { connect(java.net.InetSocketAddress(host, 993), 12_000); soTimeout = 20_000 }
        val s = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, host, 993, true)
        s.soTimeout = 30000
        sock = s; ins = BufferedInputStream(object : java.io.FilterInputStream(s.getInputStream()) {
            override fun read(b: ByteArray, o: Int, l: Int) = super.read(b, o, l).also { DataUse.add(DataUse.MAIL, it.toLong()) }
        }, 1 shl 16); out = s.getOutputStream()
        readLine() // greeting
        val r = cmd("LOGIN ${q(user)} ${q(pass)}")
        if (!r.first) throw java.io.IOException("Login failed — use an app password (Google account › Security › App passwords)")
        selected = ""
    }

    override fun close() { runCatching { sock?.close() }; sock = null; ins = null; out = null; selected = "" }
    private fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun cmd(c: String): Pair<Boolean, List<Untagged>> {
        val t = "A${++tag}"
        out!!.write("$t $c\r\n".toByteArray(Charsets.ISO_8859_1)); out!!.flush()
        val list = ArrayList<Untagged>()
        while (true) {
            var line = readLine()
            if (line.startsWith("$t ")) return line.startsWith("$t OK") to list
            if (!line.startsWith("*")) continue
            val u = Untagged()
            while (true) {
                val m = Regex("""\{(\d+)\}$""").find(line)
                if (m == null) { u.parts.add(line); break }
                u.parts.add(line.substring(0, m.range.first))
                val n = m.groupValues[1].toInt(); val buf = ByteArray(n); var got = 0
                while (got < n) { val k = ins!!.read(buf, got, n - got); if (k < 0) throw java.io.IOException("closed"); got += k }
                u.parts.add(buf)
                line = readLine()
            }
            list.add(u)
        }
    }

    /** Waits on the open inbox until the server itself tells of a mail: true then, false after [ms] without one, null when it cannot do that. */
    @Synchronized fun idle(ms: Int): Boolean? {
        select("INBOX")
        val t = "A${++tag}"; var news = false; val told = Regex("""^\* \d+ EXISTS""", RegexOption.IGNORE_CASE)
        fun say(s: String) { out!!.write("$s\r\n".toByteArray()); out!!.flush() }
        say("$t IDLE")
        while (true) { val l = readLine(); if (l.startsWith("+")) break; if (l.startsWith("$t ")) return null; if (told.containsMatchIn(l)) news = true }
        if (!news) { sock!!.soTimeout = ms; try { while (!news) { val l = readLine(); if (told.containsMatchIn(l)) news = true; if (l.startsWith("* BYE", true)) throw java.io.IOException("connection closed") } } catch (e: java.net.SocketTimeoutException) { } }
        sock!!.soTimeout = 30_000
        say("DONE")
        while (true) { val l = readLine(); if (l.startsWith("$t ")) break; if (told.containsMatchIn(l)) news = true }
        return news
    }

    @Synchronized override fun folders(): List<MailFolder> {
        val (ok, res) = cmd("LIST \"\" \"*\""); if (!ok) return emptyList()
        return res.mapNotNull { u ->
            val m = Regex("""\* LIST \(([^)]*)\) (?:"(?:[^"\\]|\\.)*"|NIL) (.+)""").find(u.parts.filterIsInstance<String>().joinToString(" ")) ?: return@mapNotNull null
            val fl = m.groupValues[1]; var raw = m.groupValues[2].trim()
            if (raw.startsWith("\"")) raw = raw.substring(1, raw.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
            if (fl.contains("\\Noselect", true)) return@mapNotNull null
            val use = listOf("Sent", "Trash", "Junk", "Drafts", "All", "Flagged", "Important").firstOrNull { fl.contains("\\$it", true) } ?: ""
            MailFolder(raw, utf7(raw.substringAfterLast('/')), if (raw.equals("INBOX", true)) "Inbox" else use)
        }
    }

    @Synchronized private fun select(folder: String) {
        if (selected == folder) return
        val (ok, res) = cmd("SELECT ${q(folder)}"); if (!ok) throw java.io.IOException("Cannot open $folder")
        exists = res.firstNotNullOfOrNull { Regex("""\* (\d+) EXISTS""").find(it.line)?.groupValues?.get(1)?.toInt() } ?: 0
        selected = folder
    }

    /** Newest-first page of headers; [before] = lowest sequence number already shown (0 = start from the newest). */
    override fun page(folder: String, before: Int) = page(folder, before, 30)
    @Synchronized fun page(folder: String, before: Int, size: Int): Pair<List<MailHead>, Int> {
        selected = ""; select(folder)
        val top = if (before <= 0) exists else before - 1
        if (top < 1) return emptyList<MailHead>() to 1
        val low = maxOf(1, top - size + 1)
        val (ok, res) = cmd("FETCH $low:$top $HEADS")
        if (!ok) throw java.io.IOException("Fetch failed")
        return heads(res) to low
    }

    private val HEADS = "(UID FLAGS BODY.PEEK[HEADER.FIELDS (FROM TO SUBJECT DATE CONTENT-TYPE CONTENT-TRANSFER-ENCODING)] BODY.PEEK[TEXT]<0.1500>)"

    private fun heads(res: List<Untagged>): List<MailHead> = res.mapNotNull { u ->
        val txt = u.parts.filterIsInstance<String>().joinToString(" ")
        val uid = Regex("""UID (\d+)""").find(txt)?.groupValues?.get(1)?.toLongOrNull() ?: return@mapNotNull null
        val flags = Regex("""FLAGS \(([^)]*)\)""").find(txt)?.groupValues?.get(1).orEmpty()
        // each block of bytes is named by the text in front of it
        fun part(name: String) = u.parts.indices.firstOrNull { u.parts[it] is ByteArray && (u.parts.getOrNull(it - 1) as? String)?.substringAfterLast("BODY[")?.startsWith(name) == true }?.let { u.parts[it] as ByteArray }
        val head = part("HEADER") ?: ByteArray(0)
        val hdr = parseHeaders(head.toString(Charsets.ISO_8859_1))
        val from = decodeWords(hdr["from"].orEmpty())
        val (nm, ad) = splitAddr(from)
        val start = part("TEXT")?.let { body -> runCatching {
            val m = parseMessage(head + body)
            m.text.ifBlank { android.text.Html.fromHtml(m.html.replace(Regex("(?is)<(style|head|script)\\b.*?(</\\1>|$)"), " "), android.text.Html.FROM_HTML_MODE_LEGACY).toString() }
                .replace(Regex("[\\s\u00a0\u200c\ufffc]+"), " ").trim().take(120)
        }.getOrNull() }.orEmpty()
        MailHead(uid, nm.ifBlank { ad }, ad, decodeWords(hdr["to"].orEmpty()), decodeWords(hdr["subject"].orEmpty()).ifBlank { "(no subject)" }, parseDate(hdr["date"].orEmpty()),
            !flags.contains("\\Seen", true), flags.contains("\\Flagged", true), start)
    }.sortedByDescending { it.date }

    /** The newest mails of [folder] that hold [text] anywhere. */
    @Synchronized override fun search(folder: String, text: String): List<MailHead> {
        select(folder)
        val bytes = text.toByteArray(Charsets.UTF_8)
        val t = "A${++tag}"
        out!!.write("$t UID SEARCH CHARSET UTF-8 TEXT {${bytes.size}}\r\n".toByteArray()); out!!.flush()
        var line = readLine()
        while (!line.startsWith("+")) { if (line.startsWith("$t ")) throw java.io.IOException("Search failed"); line = readLine() }
        out!!.write(bytes); out!!.write("\r\n".toByteArray()); out!!.flush()
        val ids = ArrayList<Long>()
        while (true) {
            line = readLine()
            if (line.startsWith("$t ")) break
            if (line.startsWith("* SEARCH")) ids += line.removePrefix("* SEARCH").trim().split(' ').mapNotNull { it.toLongOrNull() }
        }
        if (ids.isEmpty()) return emptyList()
        val (ok, res) = cmd("UID FETCH ${ids.takeLast(40).joinToString(",")} $HEADS"); if (!ok) throw java.io.IOException("Fetch failed")
        return heads(res)
    }

    @Synchronized override fun body(folder: String, uid: Long): MailBody {
        select(folder)
        val (ok, res) = cmd("UID FETCH $uid BODY.PEEK[]"); if (!ok) throw java.io.IOException("Fetch failed")
        val raw = res.firstNotNullOfOrNull { u -> u.parts.firstOrNull { it is ByteArray } as? ByteArray } ?: throw java.io.IOException("Empty message")
        return parseMessage(raw)
    }

    @Synchronized override fun peek(folder: String, uid: Long): MailBody? {
        select(folder)
        val size = cmd("UID FETCH $uid RFC822.SIZE").second.firstNotNullOfOrNull { Regex("""RFC822\.SIZE (\d+)""").find(it.line)?.groupValues?.get(1)?.toLongOrNull() }
        return if (size == null || size > 1_500_000) null else body(folder, uid)
    }

    @Synchronized override fun flag(folder: String, uid: Long, flag: String, on: Boolean) { select(folder); cmd("UID STORE $uid ${if (on) "+" else "-"}FLAGS.SILENT (\\$flag)") }

    /** Moves a message to [dest] (null = just remove from this folder, which archives it in Gmail). */
    @Synchronized override fun move(folder: String, uid: Long, dest: String?) {
        select(folder)
        if (dest != null) { val (ok, _) = cmd("UID COPY $uid ${q(dest)}"); if (!ok) throw java.io.IOException("Move failed") }
        cmd("UID STORE $uid +FLAGS.SILENT (\\Deleted)"); cmd("EXPUNGE"); selected = ""
    }

    @Synchronized override fun unseenCount(folder: String): Int {
        val (ok, res) = cmd("STATUS ${q(folder)} (UNSEEN)"); if (!ok) return 0
        return res.firstNotNullOfOrNull { Regex("""UNSEEN (\d+)""").find(it.line)?.groupValues?.get(1)?.toInt() } ?: 0
    }
}

object MailSmtp {
    fun send(host: String, user: String, pass: String, to: String, cc: String, subject: String, body: String, inReplyTo: String = "") {
        val s = SSLSocketFactory.getDefault().createSocket(host, 465); s.soTimeout = 30000
        val i = BufferedInputStream(s.getInputStream()); val o = s.getOutputStream()
        fun line(): String { val b = ByteArrayOutputStream(); while (true) { val c = i.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) b.write(c) }; return b.toString("ISO-8859-1") }
        fun reply(): String { var l = line(); val all = StringBuilder(l); while (l.length > 3 && l[3] == '-') { l = line(); all.append('\n').append(l) }; return all.toString() }
        fun cmd(c: String, expect: String): String { o.write("$c\r\n".toByteArray()); o.flush(); val r = reply(); if (!r.startsWith(expect)) throw java.io.IOException("SMTP: " + r.lines().last()); return r }
        try {
            reply(); cmd("EHLO booper", "250")
            cmd("AUTH PLAIN " + Base64.encodeToString("\u0000$user\u0000$pass".toByteArray(), Base64.NO_WRAP), "235")
            cmd("MAIL FROM:<$user>", "250")
            (to.split(',', ';') + cc.split(',', ';')).map { splitAddr(it).second }.filter { it.contains("@") }.distinct().forEach { cmd("RCPT TO:<$it>", "25") }
            cmd("DATA", "354")
            val sb = StringBuilder()
            sb.append("From: <$user>\r\nTo: $to\r\n")
            if (cc.isNotBlank()) sb.append("Cc: $cc\r\n")
            sb.append("Subject: ${encWord(subject)}\r\nDate: ${SimpleDateFormat("EEE, d MMM yyyy HH:mm:ss Z", Locale.US).format(java.util.Date())}\r\n")
            sb.append("Message-ID: <${java.util.UUID.randomUUID()}@booper>\r\nMIME-Version: 1.0\r\n")
            if (inReplyTo.isNotBlank()) sb.append("In-Reply-To: $inReplyTo\r\nReferences: $inReplyTo\r\n")
            sb.append("Content-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n")
            sb.append(Base64.encodeToString(body.toByteArray(Charsets.UTF_8), Base64.DEFAULT).replace("\n", "\r\n"))
            sb.append("\r\n.\r\n")
            o.write(sb.toString().toByteArray(Charsets.ISO_8859_1)); o.flush()
            val r = reply(); if (!r.startsWith("250")) throw java.io.IOException("SMTP: $r")
            runCatching { o.write("QUIT\r\n".toByteArray()); o.flush() }
        } finally { runCatching { s.close() } }
    }
    private fun encWord(t: String) = if (t.all { it.code < 128 }) t else "=?UTF-8?B?" + Base64.encodeToString(t.toByteArray(Charsets.UTF_8), Base64.NO_WRAP) + "?="
}

// ---- parsing helpers ----

fun splitAddr(s: String): Pair<String, String> {
    val m = Regex("""^\s*"?([^"<]*?)"?\s*<([^>]+)>""").find(s)
    return if (m != null) m.groupValues[1].trim() to m.groupValues[2].trim() else "" to s.trim()
}

fun parseHeaders(h: String): Map<String, String> {
    val out = LinkedHashMap<String, String>(); var key: String? = null
    for (l in h.split("\n").map { it.trimEnd('\r') }) {
        if (l.isEmpty()) break
        if ((l.startsWith(" ") || l.startsWith("\t")) && key != null) out[key] = out[key] + " " + l.trim()
        else { val i = l.indexOf(':'); if (i > 0) { key = l.substring(0, i).trim().lowercase(); out.putIfAbsent(key, l.substring(i + 1).trim()) } }
    }
    return out
}

fun decodeWords(s: String): String {
    if (!s.contains("=?")) return s
    val re = Regex("""=\?([^?]+)\?([bBqQ])\?([^?]*)\?=""")
    val collapsed = s.replace(Regex("""(\?=)\s+(=\?)"""), "$1$2")
    return re.replace(collapsed) { m ->
        runCatching {
            val cs = Charset.forName(m.groupValues[1])
            val bytes = if (m.groupValues[2].equals("b", true)) Base64.decode(m.groupValues[3], Base64.DEFAULT) else qpBytes(m.groupValues[3].replace('_', ' '))
            String(bytes, cs)
        }.getOrDefault(m.value)
    }
}

private fun qpBytes(s: String): ByteArray {
    val o = ByteArrayOutputStream(); var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == '=' && i + 2 < s.length + 0 && i + 2 <= s.length - 1 + 0 && s.substring(i + 1, i + 3).all { it.isDigit() || it.uppercaseChar() in 'A'..'F' }) { o.write(s.substring(i + 1, i + 3).toInt(16)); i += 3 }
        else if (c == '=' && i + 1 < s.length && (s[i + 1] == '\r' || s[i + 1] == '\n')) { i += if (s[i + 1] == '\r' && i + 2 < s.length && s[i + 2] == '\n') 3 else 2 }
        else if (c == '=' && i + 1 >= s.length) { i++ }
        else { o.write(c.code and 0xFF); i++ }
    }
    return o.toByteArray()
}

fun parseDate(s: String): Long = runCatching {
    val t = s.replace(Regex("""\s*\(.*\)"""), "").trim().replace(Regex("""^\w{3},\s*"""), "")
    for (f in listOf("d MMM yyyy HH:mm:ss Z", "d MMM yyyy HH:mm Z", "d MMM yyyy HH:mm:ss z")) runCatching { return SimpleDateFormat(f, Locale.US).parse(t)!!.time }
    0L
}.getOrDefault(0L)

/** IMAP modified UTF-7 → text (folder names). */
fun utf7(s: String): String {
    if (!s.contains('&')) return s
    return Regex("""&([^-]*)-""").replace(s) { m ->
        if (m.groupValues[1].isEmpty()) "&" else runCatching {
            var b = m.groupValues[1].replace(',', '/'); while (b.length % 4 != 0) b += "="
            String(Base64.decode(b, Base64.DEFAULT), Charsets.UTF_16BE)
        }.getOrDefault(m.value)
    }
}

private data class Entity(val headers: Map<String, String>, val body: ByteArray)

private fun splitEntity(raw: ByteArray): Entity {
    val s = String(raw, Charsets.ISO_8859_1)
    var i = s.indexOf("\r\n\r\n"); var skip = 4
    val j = s.indexOf("\n\n"); if (i < 0 || (j in 0 until i)) { i = j; skip = 2 }
    if (i < 0) return Entity(parseHeaders(s), ByteArray(0))
    return Entity(parseHeaders(s.substring(0, i)), raw.copyOfRange(i + skip, raw.size))
}

private fun param(h: String, name: String): String =
    Regex("""$name\*?=\s*(?:"([^"]*)"|([^;\s]*))""", RegexOption.IGNORE_CASE).find(h)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }.orEmpty()

private fun decodeBody(e: Entity): ByteArray {
    val enc = e.headers["content-transfer-encoding"].orEmpty().lowercase()
    return when {
        enc.contains("base64") -> runCatching { Base64.decode(String(e.body, Charsets.ISO_8859_1), Base64.DEFAULT) }.getOrDefault(e.body)
        enc.contains("quoted") -> qpBytes(String(e.body, Charsets.ISO_8859_1))
        else -> e.body
    }
}

private fun textOf(e: Entity): String {
    val ct = e.headers["content-type"].orEmpty()
    val cs = runCatching { Charset.forName(param(ct, "charset").ifBlank { "utf-8" }) }.getOrDefault(Charsets.UTF_8)
    return String(decodeBody(e), cs)
}

fun parseMessage(raw: ByteArray): MailBody {
    var text = ""; var html = ""; val att = ArrayList<MailFile>()
    val inside = HashMap<String, MailFile>() // pictures the text itself shows
    val top = splitEntity(raw)
    fun walk(e: Entity) {
        val ct = e.headers["content-type"].orEmpty().ifBlank { "text/plain" }
        val low = ct.lowercase()
        val disp = e.headers["content-disposition"].orEmpty()
        if (low.startsWith("multipart/")) {
            val b = param(ct, "boundary"); if (b.isBlank()) return
            val s = String(e.body, Charsets.ISO_8859_1); val delim = "--$b"
            val chunks = s.split(delim).drop(1)
            for (c in chunks) {
                if (c.startsWith("--")) break
                val part = c.removePrefix("\r\n").removePrefix("\n")
                walk(splitEntity(part.toByteArray(Charsets.ISO_8859_1)))
            }
        } else if (disp.lowercase().startsWith("attachment") || param(disp, "filename").isNotBlank() || param(ct, "name").isNotBlank()) {
            val name = param(disp, "filename").ifBlank { param(ct, "name") }.let { n -> if (n.startsWith("utf-8''", true)) android.net.Uri.decode(n.substring(7)) else decodeWords(n) }
            val f = MailFile(name, low.substringBefore(';').trim(), decodeBody(e))
            val id = e.headers["content-id"].orEmpty().trim().removeSurrounding("<", ">")
            if (id.isNotEmpty() && f.mime.startsWith("image/")) inside[id] = f else att.add(f)
        } else if (low.startsWith("text/html")) { if (html.isEmpty()) html = textOf(e) }
        else if (low.startsWith("text/plain") || low.startsWith("text")) { if (text.isEmpty()) text = textOf(e) }
        else if (low.startsWith("image/") && e.headers["content-id"] != null) inside[e.headers["content-id"].orEmpty().trim().removeSurrounding("<", ">")] = MailFile("", low.substringBefore(';').trim(), decodeBody(e))
        else if (low.startsWith("message/rfc822")) att.add(MailFile("message.eml", "message/rfc822", e.body))
    }
    walk(top)
    inside.forEach { (id, f) ->
        if ("cid:$id" in html) { if (f.bytes.size < 1_500_000) html = html.replace("cid:$id", "data:${f.mime};base64," + Base64.encodeToString(f.bytes, Base64.NO_WRAP)) }
        else if (f.name.isNotBlank()) att.add(f)
    }
    val h = top.headers
    return MailBody(text.trim(), html, att.map { it.name }, decodeWords(h["reply-to"] ?: h["from"].orEmpty()), decodeWords(h["to"].orEmpty()), decodeWords(h["cc"].orEmpty()), h["message-id"].orEmpty(), att)
}
