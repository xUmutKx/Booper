package app.booper.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.booper.engine.Engine
import app.booper.engine.Mail
import app.booper.engine.MailItem
import kotlinx.coroutines.launch

/** Inbox of the e-mail accounts (IMAP), newest first. */
@Composable
fun MailScreen() {
    val accs by Mail.accounts.collectAsState()
    val all by Mail.mails.collectAsState()
    val st by Mail.state.collectAsState()
    val loading by Mail.loading.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var cur by remember { mutableStateOf(accs.firstOrNull()?.id) }
    if (cur == null || accs.none { it.id == cur }) cur = accs.firstOrNull()?.id
    if (accs.isEmpty() || adding) { MailLogin(onDone = { adding = false }, canCancel = accs.isNotEmpty()); return }
    val acc = cur!!
    val list = all[acc].orEmpty()
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
                Box(Modifier.weight(1f)) {
                    Column(Modifier.clickable { menu = true }) {
                        Text(L("Mail"), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        Text(accs.first { it.id == acc }.email, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    DropdownMenu(menu, { menu = false }, containerColor = Color.Black) {
                        accs.forEach { a -> DropdownMenuItem(text = { Text(a.email) }, onClick = { cur = a.id; menu = false }) }
                        DropdownMenuItem(text = { Text(L("Add mail account")) }, leadingIcon = { Icon(Icons.Outlined.Add, null) }, onClick = { menu = false; adding = true })
                        DropdownMenuItem(text = { Text(L("Remove this account")) }, leadingIcon = { Icon(Icons.Outlined.Logout, null) }, onClick = { menu = false; Mail.logout(acc) })
                    }
                }
                if (loading) CircularProgressIndicator(Modifier.size(22.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                IconButton({ Mail.refresh(acc) }) { Icon(Icons.Outlined.Refresh, null) }
            }
            st[acc]?.takeIf { it.isNotBlank() }?.let { e ->
                Text(L("Can't reach the mail server") + ": " + e, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 90.dp)) {
                if (list.isEmpty()) item { Text(if (loading) L("Loading…") else L("No mail yet"), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(list, key = { it.uid }) { m -> MailRow(m) { Nav.push(Screen.MailRead(acc, m.uid)) } }
                if (list.size >= 30) item {
                    TextButton({ Mail.older(acc) }, Modifier.fillMaxWidth().padding(8.dp)) { Text(L("Load older")) }
                }
            }
        }
        ExtendedFloatingActionButton(onClick = { Nav.push(Screen.MailCompose(acc, "", "", "", "")) }, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
            containerColor = Color.White, contentColor = Color.Black, icon = { Icon(Icons.Outlined.Edit, null) }, text = { Text(L("Write")) })
    }
}

@Composable
private fun MailRow(m: MailItem, open: () -> Unit) {
    val who = m.from.ifBlank { m.fromAddr }
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(nameColor(who).copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            Text(who.trim().take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(who, Modifier.weight(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (m.seen) FontWeight.Normal else FontWeight.Bold)
                if (m.attach) Icon(Icons.Outlined.AttachFile, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(shortDate(m), fontSize = 12.sp, color = if (m.seen) MaterialTheme.colorScheme.onSurfaceVariant else Color.White, modifier = Modifier.padding(start = 6.dp))
            }
            Text(m.subject.ifBlank { L("(no subject)") }, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (m.seen) MaterialTheme.colorScheme.onSurfaceVariant else Color.White, fontWeight = if (m.seen) FontWeight.Normal else FontWeight.SemiBold)
        }
    }
}

private fun shortDate(m: MailItem): String {
    if (m.ts <= 0) return m.date
    val c = java.util.Calendar.getInstance(); val now = java.util.Calendar.getInstance(); c.timeInMillis = m.ts
    return if (c.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) && c.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR))
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(m.ts)
    else java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(m.ts)
}

@Composable
private fun MailLogin(onDone: () -> Unit, canCancel: Boolean) {
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var imap by remember { mutableStateOf("") }
    var smtp by remember { mutableStateOf("") }
    var adv by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val dom = email.substringAfter('@', "").lowercase()
    val hint = when {
        dom.contains("gmail") || dom.contains("googlemail") -> L("Gmail: turn on 2-Step Verification, then make an app password at myaccount.google.com/apppasswords and use it here.")
        dom.contains("outlook") || dom.contains("hotmail") || dom.contains("live") -> L("Outlook/Hotmail: use an app password from account.microsoft.com > Security (needs 2-step verification).")
        dom.contains("yahoo") -> L("Yahoo: make an app password in Account security.")
        dom.contains("icloud") || dom.contains("me.com") -> L("iCloud: make an app-specific password at appleid.apple.com.")
        else -> L("Use your mail password, or an app password if your provider asks for one.")
    }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            IconButton({ if (canCancel) onDone() else Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(L("Add mail account"), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(L("Booper reads your mail straight from your mail server (IMAP) and sends with SMTP. No Booper server in between."), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text(L("E-mail address")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), label = { Text(L("Password or app password")) }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        if (email.contains('@')) Text(hint, Modifier.padding(top = 8.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(L("Your name (shown to people you write to)")) }, singleLine = true)
        TextButton({ adv = !adv }) { Text(if (adv) L("Hide server settings") else L("Server settings (optional)")) }
        if (adv) {
            OutlinedTextField(imap, { imap = it }, Modifier.fillMaxWidth(), label = { Text("IMAP  (imap.example.com:993)") }, singleLine = true)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(smtp, { smtp = it }, Modifier.fillMaxWidth(), label = { Text("SMTP  (smtp.example.com:465 / 587)") }, singleLine = true)
        }
        if (err.isNotBlank()) Text(err, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        Button({
            busy = true; err = ""
            scope.launch { val e = Mail.login(email, pass, imap, smtp, name); busy = false; if (e == null) onDone() else err = e }
        }, Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 30.dp).height(50.dp), enabled = !busy && email.contains('@') && pass.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.Black, strokeWidth = 2.dp) else Text(L("Sign in"))
        }
    }
}

/** One mail: header, text (selectable), attachments, reply / delete. */
@Composable
fun MailReadScreen(acc: String, uid: Long) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val all by Mail.mails.collectAsState()
    val m = all[acc]?.firstOrNull { it.uid == uid }
    var body by remember { mutableStateOf<org.json.JSONObject?>(null) }
    var failed by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf(false) }
    var confirmDel by remember { mutableStateOf(false) }
    LaunchedEffect(uid) { body = Mail.body(acc, uid); failed = body == null }
    val text = body?.optString("text").orEmpty()
    val html = body?.optString("html").orEmpty()
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Spacer(Modifier.weight(1f))
            if (html.isNotBlank()) IconButton({ original = !original }) { Icon(if (original) Icons.Outlined.Notes else Icons.Outlined.Web, null) }
            IconButton({ confirmDel = true }) { Icon(Icons.Outlined.DeleteOutline, null) }
            IconButton({
                val re = m?.subject.orEmpty().let { if (it.startsWith("Re:", true)) it else "Re: $it" }
                val quoted = "\n\n" + (m?.let { "${it.date}, ${it.from.ifBlank { it.fromAddr }}:" } ?: "") + "\n" + text.lines().take(40).joinToString("\n") { "> $it" }
                Nav.push(Screen.MailCompose(acc, m?.fromAddr.orEmpty(), re, m?.msgId.orEmpty(), quoted))
            }) { Icon(Icons.AutoMirrored.Outlined.Reply, null) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            Text(m?.subject?.ifBlank { L("(no subject)") } ?: "", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            Text((m?.from?.ifBlank { null }?.let { "$it  <${m.fromAddr}>" } ?: m?.fromAddr.orEmpty()), Modifier.padding(top = 8.dp), fontSize = 14.sp)
            Text(listOfNotNull(m?.date, m?.to?.takeIf { it.isNotBlank() }?.let { L("to") + " " + it }).joinToString(" · "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Color.White.copy(alpha = 0.12f))
            when {
                body == null && !failed -> CircularProgressIndicator(Modifier.padding(30.dp))
                failed -> Text(L("Couldn't load this mail"), color = MaterialTheme.colorScheme.error)
                original -> androidx.compose.ui.viewinterop.AndroidView({ c ->
                    android.webkit.WebView(c).apply {
                        settings.javaScriptEnabled = false; settings.blockNetworkImage = false; setBackgroundColor(android.graphics.Color.WHITE)
                        loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                    }
                }, Modifier.fillMaxWidth().heightIn(min = 400.dp))
                else -> SelectionContainer { Text(linkified(text), fontSize = 16.sp, lineHeight = 23.sp) }
            }
            body?.optJSONArray("attachments")?.let { a ->
                if (a.length() > 0) Text(L("Attachments"), Modifier.padding(top = 18.dp, bottom = 6.dp), fontWeight = FontWeight.SemiBold)
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i); val f = java.io.File(Engine.mediaDir(), o.optString("path")); val nm = o.optString("name")
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E)).clickable {
                        runCatching {
                            val uri = FileProvider.getUriForFile(ctx, "app.booper.files", f)
                            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(nm.substringAfterLast('.', "").lowercase()) ?: "*/*"
                            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure { Toast.makeText(ctx, L("No app can open this file"), Toast.LENGTH_SHORT).show() }
                    }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.AttachFile, null); Spacer(Modifier.width(8.dp))
                        Text(nm, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton({ val ok = saveToDownloads(ctx, f, nm); Toast.makeText(ctx, if (ok) L("Saved to Download") else L("Couldn't save"), Toast.LENGTH_SHORT).show() }) {
                            Icon(Icons.Outlined.Download, null)
                        }
                    }
                }
            }
            Spacer(Modifier.height(60.dp))
        }
    }
    if (confirmDel) AlertDialog({ confirmDel = false }, confirmButton = {
        TextButton({ confirmDel = false; scope.launch { val e = Mail.delete(acc, uid); if (e == null) Nav.pop() else Toast.makeText(ctx, e, Toast.LENGTH_LONG).show() } }) { Text(L("Delete")) }
    }, dismissButton = { TextButton({ confirmDel = false }) { Text(L("Cancel")) } }, text = { Text(L("Delete this mail from the server?")) })
}

@Composable
fun MailComposeScreen(acc: String, to0: String, subject0: String, replyId: String, quote: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var to by remember { mutableStateOf(to0) }
    var subject by remember { mutableStateOf(subject0) }
    var body by remember { mutableStateOf(quote) }
    var busy by remember { mutableStateOf(false) }
    val from = Mail.accounts.value.firstOrNull { it.id == acc }?.email.orEmpty()
    BackHandler { Nav.pop() }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.Outlined.Close, null) }
            Text(if (replyId.isBlank()) L("New mail") else L("Reply"), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (busy) CircularProgressIndicator(Modifier.size(22.dp).padding(end = 6.dp), strokeWidth = 2.dp)
            IconButton({
                busy = true
                scope.launch {
                    val e = Mail.send(acc, to, subject, body, replyId); busy = false
                    if (e == null) { Toast.makeText(ctx, L("Sent"), Toast.LENGTH_SHORT).show(); Nav.pop() } else Toast.makeText(ctx, L("Send failed") + ": " + e, Toast.LENGTH_LONG).show()
                }
            }, enabled = !busy && to.contains('@')) { Icon(Icons.AutoMirrored.Outlined.Send, null) }
        }
        Text(L("From") + ": " + from, Modifier.padding(horizontal = 18.dp, vertical = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val tf = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent)
        TextField(to, { to = it }, Modifier.fillMaxWidth(), label = { Text(L("To")) }, singleLine = true, colors = tf, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        TextField(subject, { subject = it }, Modifier.fillMaxWidth(), label = { Text(L("Subject")) }, singleLine = true, colors = tf)
        TextField(body, { body = it }, Modifier.fillMaxWidth().weight(1f), placeholder = { Text(L("Write your mail")) }, colors = tf)
    }
}
