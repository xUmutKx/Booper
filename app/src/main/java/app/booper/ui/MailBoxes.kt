package app.booper.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.booper.engine.Engine
import app.booper.engine.MailBody
import app.booper.engine.MailFolder
import app.booper.engine.MailHead
import app.booper.engine.Native
import app.booper.engine.Safe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A file on a mail of the inbox. */
internal class MailFile(val acc: String, val uid: Long, val name: String, val from: String, val subject: String, val date: Long)

/** One folder of one account with everything known of it. */
internal class MailList(val acc: String, val folder: String) {
    val heads = mutableStateOf<List<MailHead>>(emptyList())
    val more = mutableStateOf(true)
    val busy = mutableStateOf(false)
    val err = mutableStateOf("")
    /** What the page before returned: where the next one begins. */
    var low = 0
    /** When it was last read from the server. */
    var at = 0L
    var restored = false
    /** Archived or deleted here a moment ago; the server may still list them. */
    val gone = HashSet<Long>()
    fun oldest() = heads.value.minOfOrNull { if (it.date > 0) it.date else Long.MAX_VALUE } ?: Long.MAX_VALUE
}

/**
 * The mails that were read once, in memory and (encrypted) on the phone: a folder and an opened mail are there at once,
 * the server is asked behind them. All of it is only touched on the main thread.
 */
internal object MailBoxes {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    init { scope.launch { Engine.front.collectLatest { if (it <= 0) { kotlinx.coroutines.delay(10 * 60_000L); MailStore.rest() } } } }
    var folder by mutableStateOf("INBOX")
    val state = LazyListState()
    private val lists = HashMap<String, MailList>()
    fun of(acc: String, folder: String) = lists.getOrPut(acc.lowercase() + "\n" + folder) { MailList(acc, folder) }

    private fun dir() = File(Engine.appContext().filesDir, "mail").apply { mkdirs() }
    private fun file(l: MailList) = File(dir(), "l_" + Engine.hash(l.acc.lowercase() + "\n" + l.folder))
    private fun bodyFile(acc: String, folder: String, uid: Long) = File(dir(), "b_" + Engine.hash(acc.lowercase() + "\n" + folder + "\n" + uid))
    fun attachment(name: String) = File(File(dir(), "files").apply { mkdirs() }, name.replace(Regex("[/\\\\\\p{Cntrl}]"), "_").takeLast(80).trimStart('.').ifBlank { "file" })

    private fun save(l: MailList) {
        val o = JSONObject().put("at", l.at).put("low", l.low).put("more", l.more.value).put("m", JSONArray(l.heads.value.take(150).map { h ->
            JSONArray(listOf(h.uid, h.from, h.fromAddr, h.to, h.subject, h.date, h.unread, h.starred, h.snippet)) }))
        scope.launch(Dispatchers.IO) { runCatching { val f = file(l); val t = File(f.path + ".tmp"); t.writeText(Safe.lock(o.toString())); t.renameTo(f) } }
    }
    suspend fun restore(l: MailList) {
        if (l.restored) return
        l.restored = true
        val o = withContext(Dispatchers.IO) { runCatching { JSONObject(Safe.unlock(file(l).readText())) }.getOrNull() } ?: return
        val a = o.optJSONArray("m") ?: return
        val old = runCatching { (0 until a.length()).map { a.getJSONArray(it) }.map { MailHead(it.getLong(0), it.getString(1), it.getString(2), it.getString(3), it.getString(4), it.getLong(5), it.getBoolean(6), it.getBoolean(7), it.getString(8)) } }.getOrDefault(emptyList())
        // something newer may have come in meanwhile
        val have = l.heads.value.mapTo(HashSet()) { it.uid }
        l.heads.value = (l.heads.value + old.filter { it.uid !in have && it.uid !in l.gone }).sortedByDescending { it.date }
        if (l.at == 0L) { l.at = o.optLong("at"); l.low = o.optInt("low"); l.more.value = o.optBoolean("more", true) }
    }

    /** The newest page; unless [force] is set only when the last look is a while ago. */
    suspend fun refresh(l: MailList, force: Boolean = false) {
        restore(l)
        // Gmail's new mails come in through its small list of unread ones; its whole page is asked seldom
        val pause = if ((MailStore.account(l.acc)?.page ?: -1) >= 0) 10 * 60_000L else 2 * 60_000L
        if (!force && System.currentTimeMillis() - l.at < pause) return
        if (load(l, true) && l.folder == "INBOX") ahead(l)
    }
    suspend fun next(l: MailList) { if (l.more.value) load(l, false) }

    /** Runs on when the screen is left. */
    private var waited = 0
    private suspend fun load(l: MailList, first: Boolean): Boolean {
        if (l.busy.value) return false
        l.busy.value = true; waited++
        return withContext(scope.coroutineContext) {
            try {
                val from = if (first) 0 else l.low
                val (page, low) = MailStore.run(l.acc) { it.page(l.folder, from) }
                merge(l, page.filter { it.uid !in l.gone }, low, first)
                l.err.value = ""; l.at = System.currentTimeMillis(); save(l)
                true
            } catch (e: CancellationException) { throw e } catch (e: Exception) { l.err.value = if (e is java.net.UnknownHostException || e is java.net.SocketTimeoutException || e is java.net.ConnectException) L("The server does not answer") else e.message ?: L("The server does not answer"); false }
            finally { l.busy.value = false; waited-- }
        }
    }
    /** The page takes the place of what was known of the time it covers: mails deleted elsewhere disappear. */
    private fun merge(l: MailList, page: List<MailHead>, low: Int, first: Boolean) {
        l.low = low; l.more.value = low > 1
        val ids = page.mapTo(HashSet()) { it.uid }; val dates = page.map { it.date }.filter { it > 0 }
        val until = if (first) Long.MAX_VALUE else dates.maxOrNull() ?: 0L
        val since = if (low <= 1) 0L else dates.minOrNull() ?: Long.MAX_VALUE
        l.heads.value = (page + l.heads.value.filter { it.uid !in ids && (it.date > until || it.date < since) }).distinctBy { it.uid }.sortedByDescending { it.date }
    }

    /** The newest mails, unread ones first, are fetched before they are opened; not on mobile data. */
    private fun ahead(l: MailList) {
        if (!Native.freeNet()) return
        scope.launch {
            l.heads.value.take(40).sortedByDescending { it.unread }.take(15).forEach { h ->
                if (withContext(Dispatchers.IO) { bodyFile(l.acc, l.folder, h.uid).exists() }) return@forEach
                // whoever waits for the list or for a mail goes first: there is one page for all of it
                if (waited > 0) return@launch
                val b = runCatching { MailStore.run(l.acc) { it.peek(l.folder, h.uid) } }.getOrNull() ?: return@launch
                keep(l.acc, l.folder, h.uid, b)
            }
        }
    }

    /** What the look for new mail in the background found, from any thread. [all]: nothing else in the inbox is unread. */
    fun found(acc: String, new: List<MailHead>, all: Boolean) { scope.launch {
        val l = of(acc, "INBOX"); restore(l)
        // the account answers again: the old complaint goes, and the list is read anew
        if (l.err.value.isNotBlank()) { l.err.value = ""; scope.launch { refresh(l, true) } }
        fun same(a: MailHead, b: MailHead) = a.uid == b.uid || (a.subject == b.subject && kotlin.math.abs(a.date - b.date) < 90_000L)
        val add = new.filter { n -> n.uid !in l.gone && l.heads.value.none { same(it, n) } }
        val changed = l.heads.value.map { h -> val n = new.firstOrNull { same(it, h) }; if (n != null) h.copy(unread = n.unread) else if (all && h.unread) h.copy(unread = false) else h }
        // a folder never opened stays empty, or its first page would look complete
        if (l.heads.value.isEmpty() || (add.isEmpty() && changed == l.heads.value)) return@launch
        l.heads.value = (add + changed).sortedByDescending { it.date }; save(l)
    } }

    /** Changes a mail here at once; null takes it out. */
    fun edit(acc: String, folder: String, uid: Long, f: (MailHead) -> MailHead?) {
        val l = of(acc, folder)
        l.heads.value = l.heads.value.mapNotNull { if (it.uid == uid) f(it).also { n -> if (n == null) l.gone.add(uid) } else it }
        save(l)
    }
    private val toSee = HashSet<String>()
    /** An unread mail is opened: read here at once, the server is told by the mail's own screen. */
    fun opened(acc: String, folder: String, uid: Long) { toSee.add("$acc\n$folder\n$uid"); edit(acc, folder, uid) { it.copy(unread = false) } }
    fun wasUnread(acc: String, folder: String, uid: Long): Boolean =
        toSee.remove("$acc\n$folder\n$uid") || of(acc, folder).heads.value.firstOrNull { it.uid == uid }?.unread != false
    /** Does something on the server without anybody waiting; when it fails the list is read again. */
    fun act(acc: String, folder: String, uid: Long, f: (app.booper.engine.MailBox) -> Unit) { scope.launch {
        try { MailStore.run(acc, f) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            Toast.makeText(Engine.appContext(), e.message ?: "Error", Toast.LENGTH_LONG).show()
            of(acc, folder).let { it.gone.remove(uid); refresh(it, true) }
        }
    } }

    /** Takes a mail away on the server: into the Trash (for good when it already is there), or with [archive] out of the inbox. */
    fun remove(acc: String, folder: String, uid: Long, archive: Boolean) {
        edit(acc, folder, uid) { null }
        act(acc, folder, uid) { s ->
            if (archive) s.move(folder, uid, null) else {
                val trash = (folders(acc).firstOrNull { it.use == "Trash" } ?: s.folders().firstOrNull { it.use == "Trash" })?.raw ?: throw java.io.IOException(L("No Trash folder found"))
                s.move(folder, uid, if (trash == folder && s is app.booper.engine.ImapSession) null else trash)
            }
        }
    }

    private suspend fun keep(acc: String, folder: String, uid: Long, b: MailBody) = withContext(Dispatchers.IO) { runCatching {
        if (b.html.length + b.text.length > 3_000_000) return@runCatching
        val o = JSONObject().put("t", b.text).put("h", b.html).put("a", JSONArray(b.attachments)).put("r", b.replyTo).put("to", b.to).put("cc", b.cc).put("id", b.messageId)
        bodyFile(acc, folder, uid).writeText(Safe.lock(o.toString()))
        // the oldest go when there are many
        dir().listFiles { f -> f.name.startsWith("b_") }?.takeIf { it.size > 400 }?.sortedBy { it.lastModified() }?.dropLast(300)?.forEach { it.delete() }
    } }
    suspend fun kept(acc: String, folder: String, uid: Long): MailBody? = withContext(Dispatchers.IO) { runCatching {
        val o = JSONObject(Safe.unlock(bodyFile(acc, folder, uid).readText()))
        MailBody(o.getString("t"), o.getString("h"), Engine.stringsOf(o.getJSONArray("a")), o.getString("r"), o.getString("to"), o.getString("cc"), o.getString("id"))
    }.getOrNull() }
    /** The files that hang on the inbox mails read so far. */
    suspend fun files(): List<MailFile> = MailStore.accounts().flatMap { a ->
        val l = of(a.user, "INBOX"); restore(l)
        l.heads.value.take(150).flatMap { h -> kept(a.user, "INBOX", h.uid)?.attachments.orEmpty().map { MailFile(a.user, h.uid, it, h.from, h.subject, h.date) } }
    }
    suspend fun body(acc: String, folder: String, uid: Long): MailBody = (try { waited++; MailStore.run(acc) { it.body(folder, uid) } } finally { waited-- }).also { b -> scope.launch { keep(acc, folder, uid, b) } }

    // the folders hardly ever change
    private fun sp() = Engine.appContext().getSharedPreferences("booper_mail", 0)
    fun folders(acc: String): List<MailFolder> = runCatching { val a = JSONArray(sp().getString("f_" + acc.lowercase(), "[]")); (0 until a.length()).map { a.getJSONArray(it) }.map { MailFolder(it.getString(0), it.getString(1), it.getString(2)) } }.getOrDefault(emptyList())
    suspend fun readFolders(acc: String): List<MailFolder> = MailStore.run(acc) { it.folders() }.also { l ->
        if (l.isNotEmpty()) sp().edit().putString("f_" + acc.lowercase(), JSONArray(l.map { JSONArray(listOf(it.raw, it.name, it.use)) }).toString()).putLong("ft_" + acc.lowercase(), System.currentTimeMillis()).apply() }
    fun foldersOld(acc: String) = System.currentTimeMillis() - sp().getLong("ft_" + acc.lowercase(), 0) > 12 * 3_600_000L

    /** An account that was signed out leaves nothing behind. */
    fun drop(acc: String) {
        val mine = lists.values.filter { it.acc.equals(acc, true) }
        lists.values.removeAll(mine.toSet())
        val files = (mine.map { it.folder } + folders(acc).map { it.raw } + "INBOX").distinct().map { file(MailList(acc, it)) } +
            mine.flatMap { l -> l.heads.value.map { bodyFile(acc, l.folder, it.uid) } }
        sp().edit().remove("f_" + acc.lowercase()).remove("ft_" + acc.lowercase()).apply()
        scope.launch(Dispatchers.IO) { files.forEach { it.delete() } }
    }
    /** The saved mails were deleted from the phone. */
    fun forget() { scope.launch { lists.clear() } }
}
