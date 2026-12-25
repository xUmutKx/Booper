package app.booper.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine
import app.booper.engine.GmailPage
import app.booper.engine.ImapSession
import app.booper.engine.MailBox
import app.booper.engine.MailHead
import app.booper.engine.MailWatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Came(val user: String, val head: MailHead)
private class Read(val codes: List<String>, val links: List<Pair<String, String>>, val text: String)

private val CODE = Regex("(?<![\\w#./-])(\\d{4,8}|\\d{3}[- ]\\d{3})(?![\\w/-])")
private val LINK = Regex("<a\\b[^>]*?href=[\"'](https?://[^\"']+)[\"'][^>]*>(.*?)</a>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val SIGN = Regex("sign.?in|log.?in|verify|verif|confirm|magic|continue|activate|secure link|giriş|doğrula|onayla|devam", RegexOption.IGNORE_CASE)

private fun read(subject: String, text: String, html: String): Read {
    fun bare(s: String) = android.text.Html.fromHtml(s, android.text.Html.FROM_HTML_MODE_LEGACY).toString().replace('\uFFFC', ' ').trim()
    val plain = text.ifBlank { bare(html.replace(Regex("<(style|script|head)\\b.*?</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")) }
    val codes = CODE.findAll("$subject\n$plain").map { it.value }.filter { it.length != 4 || !it.startsWith("20") }.distinct().take(4).toList()
    val links = LINK.findAll(html).map { it.groupValues[1].replace("&amp;", "&") to bare(it.groupValues[2]) }
        .filter { (url, name) -> SIGN.containsMatchIn(name) || SIGN.containsMatchIn(url.substringBefore('?')) }.distinctBy { it.first }.take(3).toList()
    return Read(codes, links, plain.take(3000))
}

private val ABOUT = Regex("sign.?in|log.?in|verif|confirm|one.?time|passcode|security|code\\b|giriş|doğrula|onay|kod|şifre", RegexOption.IGNORE_CASE)
/** The mail is from the site that is being signed in to, or carries a code or a sign-in link. */
private fun concerns(h: MailHead, names: List<String>): Boolean {
    val head = (h.from + " " + h.fromAddr + " " + h.subject).lowercase()
    if (names.any { it in head }) return true
    return ABOUT.containsMatchIn(h.subject) && read(h.subject, h.snippet, "").let { it.codes.isNotEmpty() || SIGN.containsMatchIn(h.subject) }
}

/** Under a sign-in page: the mail that has just come, so that its code or link can be used without leaving the page. */
@Composable
internal fun LoginMail(accId: String, all: Boolean = false) {
    val accounts = remember { MailStore.accounts() }
    var mails by remember { mutableStateOf<List<Came>>(emptyList()) }
    var open by remember(all) { mutableStateOf(true) }
    var picked by remember { mutableStateOf<Came?>(null) }
    var shown by remember { mutableStateOf<Read?>(null) }
    val boxes = remember { HashMap<String, MailBox>() }
    val names = remember(accId) { app.booper.data.Store.account(accId)?.network?.title.orEmpty().substringBefore(" ·").lowercase().let { t -> when {
        "messenger" in t || "facebook" in t -> listOf("facebook", "messenger", "meta"); t == "x" || "twitter" in t -> listOf("twitter", "@x.com"); "gemini" in t || "google" in t -> listOf("google")
        "chatgpt" in t -> listOf("openai", "chatgpt"); "claude" in t -> listOf("anthropic", "claude"); else -> listOf(t).filter { it.length > 2 } } } }
    // the box opened from the top shows what is there; the strip below only what has just come
    val since = if (all) 0L else remember { System.currentTimeMillis() - 30 * 60_000L }
    val clip = LocalClipboardManager.current; val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { boxes.values.toList().forEach { b -> Thread { runCatching { b.close() } }.start() } } }
    LaunchedEffect(all) {
        val found = HashMap<String, List<MailHead>>()
        val imaps = HashMap<String, ImapSession>()
        try {
            while (true) {
                Engine.front.first { it > 0 }
                // without an account under Mail, the Google sign-in of the mail page is still tried
                val who = accounts.map { it.user to it }.ifEmpty { listOf("" to null) }
                who.forEach { (user, a) ->
                    runCatching {
                        found[user] = if (a == null || a.page >= 0) GmailPage.unread(a?.page ?: 0)?.takeIf { user.isBlank() || it.user.equals(user, true) }?.let { MailWatch.heads(it) }.orEmpty()
                        else withContext(Dispatchers.IO) {
                            val s = imaps[user] ?: ImapSession(a.imap, a.user, a.pass).also { it.connect(); imaps[user] = it }
                            try { s.page("INBOX", 0, 20).first } catch (e: Exception) { imaps.remove(user); s.close(); throw e }
                        }
                    }
                }
                mails = found.flatMap { (u, l) -> l.filter { it.date >= since && (all || concerns(it, names)) }.map { Came(u, it) } }.sortedByDescending { it.head.date }.take(if (all) 20 else 3)
                delay(3000)
            }
        } finally { imaps.values.forEach { s -> Thread { runCatching { s.close() } }.start() } }
    }
    fun pick(c: Came) {
        picked = c; shown = read(c.head.subject, c.head.snippet, "")
        scope.launch {
            val a = accounts.firstOrNull { it.user == c.user }
            val b = withContext(Dispatchers.IO) {
                runCatching {
                    val box = boxes.getOrPut(c.user) { (a?.open() ?: GmailPage(0)).also { it.connect() } }
                    box.body("INBOX", c.head.uid)
                }.getOrNull()
            }
            if (picked === c) {
                if (b != null) shown = read(c.head.subject, b.text, b.html)
                else Toast.makeText(ctx, L("Could not read the mail"), Toast.LENGTH_SHORT).show()
            }
        }
    }
    // the newest one is read by itself, so that its code or link is there without a tap
    val newest = mails.firstOrNull()
    LaunchedEffect(newest?.user, newest?.head?.uid) { if (!all && newest != null) pick(newest) }
    fun full(c: Came) = Nav.push(Screen.MailView("INBOX", c.head.uid, c.head.from, c.head.subject, c.head.date, c.user))
    fun copy(s: String) { clip.setText(AnnotatedString(s)); Toast.makeText(ctx, L("Copied"), Toast.LENGTH_SHORT).show() }
    @Composable fun Pill(t: String, click: () -> Unit) = Text(t, Modifier.clip(CircleShape).background(Color.White).clickable(onClick = click).padding(horizontal = 14.dp, vertical = 7.dp), color = Color.Black, fontSize = 14.sp, maxLines = 1)

    Column(Modifier.fillMaxWidth().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().clickable { val c = mails.firstOrNull(); if (c != null && !all) full(c) else open = !open }.padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Mail, null, Modifier.size(18.dp), tint = Color.White); Spacer(Modifier.width(10.dp))
            Text(mails.firstOrNull()?.let { it.head.from + ": " + it.head.subject } ?: L("Waiting for mail"), Modifier.weight(1f), color = Color.White, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(42.dp).clip(CircleShape).clickable { open = !open }, contentAlignment = Alignment.Center) { Icon(if (open) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, null, tint = Color.White) }
        }
        if (open && mails.isNotEmpty()) Column(Modifier.fillMaxWidth().heightIn(max = if (all) 420.dp else 260.dp).verticalScroll(rememberScrollState())) {
            mails.forEach { c ->
                val on = picked?.let { it.user == c.user && it.head.uid == c.head.uid } == true
                Column(Modifier.fillMaxWidth().clickable { if (all && !on) pick(c) else full(c) }.padding(horizontal = 16.dp, vertical = 7.dp)) {
                    Text(c.head.from, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(c.head.subject, color = Color(0xFF9A9A9E), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val r = if (on) shown else remember(c.head.uid) { read(c.head.subject, c.head.snippet, "") }
                if (r != null && (r.codes.isNotEmpty() || r.links.isNotEmpty())) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    r.codes.forEach { code -> Pill(L("Copy") + " " + code) { copy(code.filter { it.isDigit() }) } }
                    // the link is opened in the page above, so that the sign-in lands there
                    r.links.forEach { (url, name) -> Pill(name.ifBlank { L("Open link") }.take(30)) { Engine.openUrl(accId, url) } }
                }
                if (on && r != null && r.text.isNotBlank()) Text(r.text, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Color(0xFFD5D5D8), fontSize = 13.sp)
            }
        }
    }
}
