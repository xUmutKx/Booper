package app.booper.engine

import android.annotation.SuppressLint
import android.net.Uri
import android.text.Html
import android.util.Base64
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import app.booper.ui.L
import app.booper.ui.MAIL_PROFILE
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A mailbox the mail screens can show, whatever is behind it. All calls block: never on the main thread. */
interface MailBox {
    fun connect()
    fun close()
    fun folders(): List<MailFolder>
    /** One page of a folder; [before] is what the page before returned (0 for the newest), a result of 1 is the end. */
    fun page(folder: String, before: Int): Pair<List<MailHead>, Int>
    fun search(folder: String, text: String): List<MailHead>
    fun body(folder: String, uid: Long): MailBody
    /** The mail ahead of time: nothing on the server may notice, and a big one is left alone (null). */
    fun peek(folder: String, uid: Long): MailBody?
    fun flag(folder: String, uid: Long, flag: String, on: Boolean)
    fun move(folder: String, uid: Long, dest: String?)
    fun unseenCount(folder: String): Int
}

/**
 * Gmail with the ordinary Google sign-in: its own page runs unseen and is only read and pressed, the app draws the mails itself.
 * [n] is the account's place in the browser session (mail.google.com/mail/u/n).
 */
class GmailPage(private var n: Int, private val user: String = "") : MailBox {
    private var web: WebView? = null
    private val base get() = "https://mail.google.com/mail/u/$n/"
    /** Mail number to conversation number, both as Gmail writes them. */
    private val threads = java.util.concurrent.ConcurrentHashMap<Long, String>()

    private fun <T> main(f: suspend () -> T): T { Engine.wakeWeb(60_000); return runBlocking { withContext(Dispatchers.Main) { f() } } }
    private suspend fun js(w: WebView, code: String): String {
        val d = CompletableDeferred<String?>()
        w.evaluateJavascript(code) { d.complete(it) }
        return runCatching { JSONTokener(withTimeoutOrNull(8000) { d.await() }.orEmpty()).nextValue() as? String }.getOrNull().orEmpty()
    }

    override fun connect() { main { ready() } }
    override fun close() { val w = web; web = null; if (w != null) android.os.Handler(android.os.Looper.getMainLooper()).post { w.destroy() } }

    private suspend fun ready(): WebView {
        web?.let { return it }
        // the places move when an account signs in or out: another account's mail must never show under this name
        if (user.isNotBlank()) {
            val there = runCatching { unread(n) }.getOrNull()
            if (there == null || !there.user.equals(user, true)) {
                val at = runCatching { accounts() }.getOrDefault(emptyList()).firstOrNull { it.second.equals(user, true) }
                if (at != null) { n = at.first; app.booper.ui.MailStore.placed(user, n) } else if (there != null) throw IOException(L("Sign in to Gmail again") + ": " + user)
            }
        }
        val w = page()
        w.loadUrl("$base?hl=en#inbox")
        var away = 0L; var again = false
        val ok = withTimeoutOrNull(60_000) {
            while (true) {
                delay(400)
                val host = Uri.parse(w.url.orEmpty()).host.orEmpty()
                if (host.isNotEmpty() && host != "mail.google.com") {
                    // Google renews a sign-in by passing through its own pages, and that can take a while: only a page that
                    // stays there, or one that asks for the password, is a sign-in that is over
                    if (away == 0L) away = System.currentTimeMillis()
                    val asks = js(w, "(function(){return document.querySelector('input[type=password],input[type=email],input[name=identifier],[data-identifier]')||/\\/about/.test(location.pathname)?'y':''})()") == "y"
                    if (System.currentTimeMillis() - away < (if (asks) 3_000 else 15_000)) continue
                    // the account's own list still answers: the page is asked once more before the user is
                    if (!again && runCatching { unread(n) }.getOrNull()?.user.equals(user, true)) { again = true; away = 0L; w.loadUrl("$base?hl=en#inbox"); delay(1500); continue }
                    return@withTimeoutOrNull false
                }
                away = 0L
                if (js(w, "(function(){return document.querySelector('tr.zA,td.TC')||document.querySelector('a[href$=\"#sent\"]')&&document.querySelector('div[role=main]')?'y':''})()") == "y") break
            }
            true
        }
        if (ok != true) { w.destroy(); throw IOException(if (ok == false) L("Sign in to Gmail again") else L("Gmail did not answer")) }
        web = w
        // what Google renewed on the way must outlive the app
        runCatching { Engine.cookies(MAIL_PROFILE).flush() }
        return w
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun page(): WebView {
        val w = WebView(Engine.appContext())
        Engine.useProfile(w, MAIL_PROFILE)
        w.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; userAgentString = Engine.DESKTOP_UA; blockNetworkImage = true; useWideViewPort = true }
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: android.webkit.WebResourceRequest): android.webkit.WebResourceResponse? { DataUse.asks(DataUse.MAIL); return null }
            // the system took the page's memory: the next look opens a new one instead of asking a dead one
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean { if (web === view) web = null; view.destroy(); return true }
        }
        w.webChromeClient = WebChromeClient()
        // the page only lays its list out when it has a size
        val x = View.MeasureSpec.makeMeasureSpec(1400, View.MeasureSpec.EXACTLY); val y = View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        w.measure(x, y); w.layout(0, 0, 1400, 2400); w.onResume()
        return w
    }

    override fun folders(): List<MailFolder> {
        val own = listOf(MailFolder("INBOX", "Inbox", "Inbox"), MailFolder("starred", "Starred", "Flagged"), MailFolder("imp", "Important", "Important"), MailFolder("sent", "Sent", "Sent"),
            MailFolder("drafts", "Drafts", "Drafts"), MailFolder("all", "All mail", "All"), MailFolder("spam", "Spam", "Junk"), MailFolder("trash", "Trash", "Trash"))
        val labels = main { js(ready(), "(function(){var a=[];document.querySelectorAll('a[href*=\"#label/\"]').forEach(function(x){a.push(x.getAttribute('href').split('#')[1])});return JSON.stringify(a)})()") }
        val l = runCatching { JSONArray(labels) }.getOrNull() ?: JSONArray()
        return own + (0 until l.length()).map { l.getString(it) }.distinct().map { MailFolder(it, Uri.decode(it.removePrefix("label/").replace('+', ' ')), "") }
    }

    private fun hash(folder: String) = if (folder == "INBOX") "inbox" else folder

    private fun heads(l: JSONArray): List<MailHead> = (0 until l.length()).map { l.getJSONObject(it) }.mapNotNull { o ->
        val uid = o.optString("id").toLongOrNull(16) ?: return@mapNotNull null
        threads[uid] = o.optString("th").ifBlank { o.optString("id") }
        MailHead(uid, o.optString("from"), o.optString("addr"), "", o.optString("sub"), o.optLong("date"), o.optBoolean("un"), o.optBoolean("st"), o.optString("snip"))
    }

    /** Goes to a list of the page and reads it once it has changed over. */
    private suspend fun list(where: String): JSONObject {
        val w = ready()
        val old = runCatching { JSONObject(js(w, ROWS)) }.getOrNull()
        val same = old?.optString("at") == where
        js(w, if (same) "(function(){var b=document.querySelector('div[role=button][data-tooltip=\"Refresh\"],div[role=button][aria-label=\"Refresh\"]');if(b)['mousedown','mouseup','click'].forEach(function(t){b.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,view:window}))});return ''})()"
            else "(function(){location.hash=${JSONObject.quote("#$where")};return ''})()")
        val before = old?.optJSONArray("rows")?.toString()
        var got = JSONObject()
        val end = System.currentTimeMillis() + 25_000
        for (i in 0 until 50) {
            if (System.currentTimeMillis() > end) { if (got.length() == 0) throw IOException(L("Gmail did not answer")); break }
            delay(if (i == 0) 500 else 250)
            got = runCatching { JSONObject(js(w, ROWS)) }.getOrNull() ?: continue
            val rows = got.optJSONArray("rows")
            val changed = rows != null && rows.length() > 0 && rows.toString() != before
            // an unchanged list is believed after a moment: there may simply be nothing new
            if (changed || (i > 6 && got.optBoolean("empty")) || (same && i > 4) || (i > 24 && rows != null && rows.length() > 0)) break
        }
        return got
    }

    @Synchronized override fun page(folder: String, before: Int): Pair<List<MailHead>, Int> {
        val p = maxOf(1, before)
        val o = main { list(hash(folder) + if (p > 1) "/p$p" else "") }
        return heads(o.optJSONArray("rows") ?: JSONArray()) to if (o.optBoolean("more")) p + 1 else 1
    }
    @Synchronized override fun search(folder: String, text: String): List<MailHead> =
        heads(main { list("search/" + Uri.encode(text).replace("%20", "+")) }.optJSONArray("rows") ?: JSONArray())

    @Synchronized override fun peek(folder: String, uid: Long): MailBody? = original(uid)
    /** The mail as it was sent; null when the page does not hand it out. */
    private fun original(uid: Long): MailBody? {
        val id = java.lang.Long.toHexString(uid)
        // the mail as it was sent; the same address Gmail's own "download message" uses
        val raw = main {
            val w = ready()
            js(w, "(function(){window.__bm='';var k=window.GM_ID_KEY||(window.GLOBALS&&GLOBALS[9])||'';fetch('/mail/u/$n/?ui=2'+(k?'&ik='+k:'')+'&view=att&th=$id&attid=0&disp=comp&safe=1&zw',{credentials:'include'})" +
                ".then(function(r){if(!r.ok)throw 0;return r.blob()}).then(function(b){var f=new FileReader();f.onload=function(){window.__bm=String(f.result).split('base64,')[1]||'-'};f.readAsDataURL(b.slice(0,9000000))}).catch(function(){window.__bm='-'});return ''})()")
            withTimeoutOrNull(12_000) { var r = ""; while (r.isEmpty()) { delay(250); r = js(w, "window.__bm") }; r }.orEmpty()
        }
        val bytes = if (raw.length > 8) runCatching { Base64.decode(raw, Base64.DEFAULT) }.getOrNull() else null
        if (bytes != null && Regex("(?im)^(from|received|message-id|delivered-to):").containsMatchIn(String(bytes, 0, minOf(bytes.size, 6000), Charsets.ISO_8859_1))) return parseMessage(bytes)
        return null
    }
    @Synchronized override fun body(folder: String, uid: Long): MailBody {
        original(uid)?.let { return it }
        val id = java.lang.Long.toHexString(uid)
        // otherwise as the page shows it
        val o = main {
            val w = ready()
            js(w, "(function(){location.hash='#all/${threads[uid] ?: id}';return ''})()")
            var r = ""
            for (i in 0 until 60) { delay(250); r = js(w, OPENED); if (r.isNotEmpty()) break }
            r
        }
        val j = runCatching { JSONObject(o) }.getOrNull() ?: throw IOException(L("Gmail did not answer"))
        val html = j.optString("html")
        return MailBody(Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString().trim(), html, emptyList(), j.optString("from"), j.optString("to"), "", "")
    }

    private suspend fun press(folder: String, uid: Long, code: String): Boolean {
        val w = ready(); val id = java.lang.Long.toHexString(uid)
        val run = "(function(){var s=document.querySelector('tr.zA [data-legacy-last-message-id=\"$id\"]');var r=s&&s.closest('tr.zA');if(!r)return '';" +
            "function hit(b){['mousedown','mouseup','click'].forEach(function(t){b.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,view:window}))})}" +
            "['mouseover','mouseenter','mousemove'].forEach(function(t){r.dispatchEvent(new MouseEvent(t,{bubbles:true,view:window}))});$code})()"
        if (js(w, run) == "y") return true
        list(hash(folder))
        return js(w, run) == "y"
    }
    /** A mail further down than the list shows: its conversation is opened and the button above it pressed. */
    private suspend fun pressOpened(folder: String, uid: Long, words: String): Boolean {
        val w = ready(); val thread = threads[uid] ?: java.lang.Long.toHexString(uid)
        js(w, "(function(){location.hash=${JSONObject.quote("#" + hash(folder) + "/" + thread)};return ''})()")
        val run = "(function(){if(![].slice.call(document.querySelectorAll('.a3s')).some(function(x){return x.offsetParent!==null}))return '';" +
            "var b=[].slice.call(document.querySelectorAll('div[role=button][data-tooltip],div[role=button][aria-label]')).find(function(x){return x.offsetParent!==null&&/^($words)$/i.test(x.getAttribute('data-tooltip')||x.getAttribute('aria-label')||'')});" +
            "if(!b)return '';['mousedown','mouseup','click'].forEach(function(t){b.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,view:window}))});return 'y'})()"
        for (i in 0 until 40) { delay(250); if (js(w, run) == "y") return true }
        return false
    }
    private fun tip(words: String) = "var b=[].slice.call(r.querySelectorAll('[data-tooltip],[aria-label]')).find(function(x){return /^($words)$/i.test(x.getAttribute('data-tooltip')||x.getAttribute('aria-label')||'')});if(b){hit(b);return 'y'}return ''"

    @Synchronized override fun flag(folder: String, uid: Long, flag: String, on: Boolean) {
        main {
            if (flag == "Flagged") press(folder, uid, "var b=r.querySelector('.T-KT');if(!b)return '';if(b.classList.contains('T-KT-Jp')!==$on)hit(b);return 'y'")
            else if (!press(folder, uid, "if(r.classList.contains('zE')===${!on})return 'y';" + tip(if (on) "Mark as read" else "Mark as unread")) && on)
                // a mail that is not in the list any more: opening it on the page reads it
                js(ready(), "(function(){location.hash='#all/${threads[uid] ?: java.lang.Long.toHexString(uid)}';return ''})()")
        }
    }
    @Synchronized override fun move(folder: String, uid: Long, dest: String?) {
        val words = if (dest == null) "Archive" else "Delete|Delete forever"
        if (!main { press(folder, uid, tip(words)) || pressOpened(folder, uid, words) }) throw IOException(L("Gmail did not do this"))
    }
    override fun unseenCount(folder: String): Int = main {
        js(ready(), "(function(){var a=document.querySelector('a[href$=${JSONObject.quote("#" + hash(folder)).replace("'", "\\'")}]');var m=a&&/(\\d[\\d,.]*)/.exec(a.getAttribute('aria-label')||'');return m?m[1].replace(/\\D/g,''):''})()").toIntOrNull() ?: 0
    }

    /** Sends through Gmail's own compose window. */
    fun send(to: String, cc: String, subject: String, body: String) = main {
        val w = page()
        try {
            var closed = false
            w.webChromeClient = object : WebChromeClient() { override fun onCloseWindow(window: WebView?) { closed = true } }
            w.loadUrl("$base?hl=en&view=cm&fs=1&tf=cm&to=${Uri.encode(to)}&cc=${Uri.encode(cc)}&su=${Uri.encode(subject)}")
            val button = "document.querySelector('div[role=button][data-tooltip^=\"Send\"],div[role=button][aria-label^=\"Send\"],.T-I.aoO')"
            val written = withTimeoutOrNull(35_000) {
                while (js(w, "(function(){var e=document.querySelector('div[contenteditable=true][role=textbox],div[g_editable=true]');if(!e||!$button)return '';e.focus();" +
                        "var s=getSelection(),r=document.createRange();r.selectNodeContents(e);r.collapse(true);s.removeAllRanges();s.addRange(r);document.execCommand('insertText',false,${JSONObject.quote(body)});return e.innerText.trim()||${body.isBlank()}?'y':''})()") != "y") delay(500)
                true
            }
            if (written != true) throw IOException(L("Gmail did not answer"))
            delay(700)
            js(w, "(function(){var b=$button;['mousedown','mouseup','click'].forEach(function(t){b.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,view:window}))});return ''})()")
            val sent = withTimeoutOrNull(25_000) {
                while (!closed && js(w, "/message (has been )?sent/i.test(document.body.innerText)||!$button?'y':''") != "y") delay(400)
                true
            }
            if (sent != true) throw IOException(L("Gmail did not confirm the sending. Look in Sent before trying again."))
        } finally { w.destroy() }
    }

    companion object {
        /** The time of a row, however the account's language writes it. */
        private const val WHEN = """function atOf(e){function one(x){x=(x||'').replace(/[\u202f\u00a0\u200e\u200f]/g,' ').trim().toLowerCase();if(!x)return 0;var M={jan:0,feb:1,mar:2,apr:3,may:4,jun:5,jul:6,aug:7,sep:8,oct:9,nov:10,dec:11,oca:0,'\u015fub':1,nis:3,haz:5,tem:6,'a\u011fu':7,eyl:8,eki:9,kas:10,ara:11};var now=new Date(),y=-1,m=-1,d=0,h=0,n=0,t=false;var q=/(\d{1,2})([.\/])(\d{1,2})[.\/](\d{2,4})/.exec(x);if(q){d=+q[1];m=+q[3]-1;if(q[2]==='/'&&(m>11||d<13)){d=+q[3];m=+q[1]-1}y=+q[4];if(y<100)y+=2000;x=x.replace(q[0],' ')}var c=/(\d{1,2})[:.](\d{2})(?::\d{2})?/.exec(x);if(c){t=true;h=+c[1];n=+c[2];if(/pm|p\.m|\u00f6s/.test(x)&&h<12)h+=12;if(/am|a\.m|\u00f6\u00f6/.test(x)&&h===12)h=0;x=x.replace(c[0],' ')}if(m<0){(x.match(/[a-z\u00e7\u011f\u0131\u00f6\u015f\u00fc]+/g)||[]).forEach(function(w){var k=M[w.slice(0,3)];if(k!==undefined&&m<0)m=k});var z=/(20\d\d)/.exec(x);if(z){y=+z[1];x=x.replace(z[0],' ')}var g=/(\d{1,2})/.exec(x);if(g)d=+g[1]}if(m<0||!d){if(!t)return 0;var r=new Date(now.getFullYear(),now.getMonth(),now.getDate(),h,n).getTime();return /yesterday|d\u00fcn/.test(x)||r>now.getTime()+3600000?r-86400000:r}var v=new Date(y<0?now.getFullYear():y,m,d,h,n);if(y<0&&v.getTime()>now.getTime()+86400000)v.setFullYear(v.getFullYear()-1);return v.getTime()||0}if(!e)return 0;var s=e.querySelector('span[title]')||e;return one(s.getAttribute('title'))||one(s.getAttribute('aria-label'))||one(s.textContent)}"""
        /** The list on screen. */
        private const val ROWS = "(function(){" + WHEN + ";var rows=[].slice.call(document.querySelectorAll('tr.zA')).filter(function(r){return r.offsetParent!==null});" +
            "var out=rows.map(function(r){var s=r.querySelector('[data-legacy-last-message-id]')||r.querySelector('[data-legacy-thread-id]');if(!s)return null;" +
            "var seen={},who=[].slice.call(r.querySelectorAll('.yW span[email]')).filter(function(x){var k=x.getAttribute('email');if(seen[k])return false;seen[k]=1;return true});" +
            "var d=r.querySelector('td.xW,.xW'),sub=r.querySelector('.bog'),sn=r.querySelector('.y2');" +
            "return {id:s.getAttribute('data-legacy-last-message-id')||s.getAttribute('data-legacy-thread-id'),th:s.getAttribute('data-legacy-thread-id')||''," +
            "from:who.map(function(x){return x.getAttribute('name')||x.textContent}).join(', ')||((r.querySelector('.yW')||{}).innerText||'').trim(),addr:who.length?who[who.length-1].getAttribute('email'):''," +
            "sub:sub?sub.textContent.trim():'',snip:sn?sn.textContent.replace(/^[\\s\\u200c-]+/,'').trim():'',date:atOf(d)," +
            "un:r.classList.contains('zE'),st:!!r.querySelector('.T-KT-Jp')}}).filter(Boolean);" +
            "var o=[].slice.call(document.querySelectorAll('div[role=button][data-tooltip=\"Older\"],div[role=button][aria-label=\"Older\"]')).filter(function(b){return b.offsetParent!==null})[0];" +
            "return JSON.stringify({at:location.hash.slice(1)||'inbox',rows:out,more:o?o.getAttribute('aria-disabled')!=='true':out.length>=50,empty:!rows.length&&!!document.querySelector('td.TC,.ae4')})})()"
        /** The newest mail of the conversation that is open. */
        private const val OPENED = "(function(){var b=[].slice.call(document.querySelectorAll('.a3s')).filter(function(x){return x.offsetParent!==null&&x.innerHTML.length>1});if(!b.length)return '';" +
            "var g=[].slice.call(document.querySelectorAll('.gD[email]')),t=[].slice.call(document.querySelectorAll('.g2[email]')).map(function(x){return x.getAttribute('email')});var f=g[g.length-1];" +
            "return JSON.stringify({html:b[b.length-1].innerHTML,from:f?(f.getAttribute('name')||'')+' <'+f.getAttribute('email')+'>':'',to:t.join(', ')})})()"

        class Unread(val user: String, val entries: List<String>)
        /** Gmail's own list of unread mails of the [n]th signed-in account; null when there is no such account. */
        suspend fun unread(n: Int): Unread? {
            val url = "https://mail.google.com/mail/u/$n/feed/atom"
            val cookie = withContext(Dispatchers.Main) { runCatching { Engine.cookies(MAIL_PROFILE).getCookie(url) }.getOrNull() } ?: return null
            return withContext(Dispatchers.IO) {
                val cn = URL(url).openConnection() as HttpURLConnection
                cn.connectTimeout = 12_000; cn.readTimeout = 15_000; cn.instanceFollowRedirects = false
                cn.setRequestProperty("Cookie", cookie); cn.setRequestProperty("User-Agent", Engine.DESKTOP_UA)
                val xml = try {
                    // Google renews the sign-in's cookies with its answers: thrown away, the sign-in would run out
                    val new = cn.responseCode.let { cn.headerFields.entries.filter { (k, _) -> k.equals("Set-Cookie", true) }.flatMap { it.value } }
                    if (new.isNotEmpty() && cn.responseCode == 200) withContext(Dispatchers.Main) { runCatching { Engine.cookies(MAIL_PROFILE).let { jar -> new.forEach { c -> jar.setCookie(url, c) } } } }
                    if (cn.responseCode != 200) return@withContext null; cn.inputStream.bufferedReader().readText() } finally { cn.disconnect() }
                val head = xml.substringBefore("<entry>")
                val who = Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+").find(head.substringAfter("<title>", ""))?.value ?: return@withContext null
                Unread(who, Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { it.groupValues[1] }.toList())
            }
        }
        /** The Google accounts signed in on the mail page: place in the session and address. */
        suspend fun accounts(): List<Pair<Int, String>> {
            val out = ArrayList<Pair<Int, String>>()
            var missing = 0
            for (i in 0..9) {
                // one that has to sign in again leaves a gap, the ones after it still count
                val u = runCatching { unread(i) }.getOrNull()
                if (u == null) { if (++missing > 1) break else continue }
                if (out.any { it.second.equals(u.user, true) }) break
                out.add(i to u.user)
            }
            return out
        }
    }
}
