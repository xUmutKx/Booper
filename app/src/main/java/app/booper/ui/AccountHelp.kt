package app.booper.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.R
import app.booper.data.Kind
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Engine

/** Where each network makes an account and gives a lost one back. Its own page asks the questions, inside Booper's sign-in. */
internal object AccountHelp {
    class Pages(val make: String, val lost: String)
    private val pages = mapOf(
        "instagram" to Pages("https://www.instagram.com/accounts/emailsignup/", "https://www.instagram.com/accounts/password/reset/"),
        // its sign-in page sends the link to the address typed there
        "discord" to Pages("https://discord.com/register", "https://discord.com/login"),
        "tiktok" to Pages("https://www.tiktok.com/signup", "https://www.tiktok.com/login/email/forget-password"),
        "reddit" to Pages("https://www.reddit.com/register/", "https://www.reddit.com/password/"),
        "messenger" to Pages("https://m.facebook.com/reg/", "https://m.facebook.com/login/identify/"),
        "twitter" to Pages("https://x.com/i/flow/signup", "https://x.com/i/flow/password_reset"),
        "snapchat" to Pages("https://accounts.snapchat.com/v2/signup", "https://accounts.snapchat.com/accounts/password_reset_request"))
    fun of(net: String) = pages[net]

    /** The page the next sign-in screen begins with. */
    private var next = ""
    fun take() = next.also { next = "" }

    /** WhatsApp and Signal know accounts only through their own app. */
    fun app(ctx: Context, net: String) {
        val id = if (net == "signal") "org.thoughtcrime.securesms" else "com.whatsapp"
        runCatching { ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(id)!!) }
            .recoverCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id"))) }
            .onFailure { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id"))) } }
    }
    fun open(ctx: Context, n: Network, lost: Boolean) {
        if (n == Network.WHATSAPP || n == Network.SIGNAL) { app(ctx, n.id); return }
        val a = Store.addAccount(n)
        of(n.id)?.let { next = if (lost) it.lost else it.make }
        if (n.kind == Kind.WEB) Engine.ensure(a)
        app.booper.service.SyncService.start(ctx); Nav.push(Screen.Login(a.id, fresh = true))
    }
}

@Composable
internal fun AccountHelpDialog(close: () -> Unit) {
    val ctx = LocalContext.current
    var lemmy by remember { mutableStateOf("") }
    if (lemmy.isNotEmpty()) { LemmyDialog(lemmy) { close() }; return }
    @Composable fun line(icon: @Composable () -> Unit, name: String, about: String, go: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            icon(); Column(Modifier.padding(start = 12.dp)) { Text(name, fontSize = 17.sp); if (about.isNotEmpty()) Text(about, fontSize = 12.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Row(Modifier.padding(start = 28.dp)) { TextButton({ go(false) }) { Text(L("Create")) }; TextButton({ go(true) }) { Text(L("Get back")) } }
    }
    AlertDialog(onDismissRequest = close, confirmButton = { TextButton(close) { Text(L("Close")) } }, title = { Text(L("Create or get back an account")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            line({ NetTile(Network.TELEGRAM, 26.dp) }, "Telegram", L("In Booper, with your number")) { close(); AccountHelp.open(ctx, Network.TELEGRAM, it) }
            line({ Icon(painterResource(R.drawable.ic_net_lemmy), null, Modifier.size(26.dp)) }, "Lemmy", L("In Booper")) { lemmy = if (it) "lost" else "make" }
            listOf(Network.WHATSAPP, Network.SIGNAL).forEach { n -> line({ NetTile(n, 26.dp) }, n.title, L("Only in its own app; Booper is linked to it afterwards")) { close(); AccountHelp.app(ctx, n.id) } }
            listOf(Network.INSTAGRAM, Network.DISCORD, Network.TIKTOK, Network.REDDIT, Network.MESSENGER, Network.TWITTER).forEach { n ->
                // a second web account needs a browser profile of its own
                if (n.kind != Kind.WEB || Engine.multiProfile || Store.accounts.value.none { it.network == n }) line({ NetTile(n, 26.dp) }, n.title, L("On its own page, inside Booper")) { close(); AccountHelp.open(ctx, n, it) }
            }
            line({ Text("S", fontSize = 20.sp, modifier = Modifier.padding(horizontal = 7.dp)) }, "Snapchat", L("On its own page; Booper has no Snapchat chats")) { lost -> close(); AccountHelp.of("snapchat")!!.let { Nav.push(Screen.Link(if (lost) it.lost else it.make, "")) } }
        }
    })
}
