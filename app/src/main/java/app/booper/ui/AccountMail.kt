package app.booper.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.booper.data.Account
import app.booper.data.Extra
import app.booper.data.Network
import app.booper.engine.ClaudeApp
import app.booper.engine.Engine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** The e-mail address an AI account is signed in with, so that two accounts of one network can be told apart. */
@Composable
fun accountMail(a: Account): String {
    val known = Extra.text("mail_${a.id}")
    LaunchedEffect(a.id, a.loggedIn, a.enabled) {
        if (!a.loggedIn || !a.enabled) return@LaunchedEffect
        // the page may still be loading: asked a few times
        repeat(4) {
            val found = runCatching { mailOf(a) }.getOrNull().orEmpty()
            if ("@" in found) { Extra.put("mail_${a.id}", found); return@LaunchedEffect }
            delay(4000)
        }
    }
    return if (a.loggedIn) known else ""
}

private val address = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

private suspend fun mailOf(a: Account): String? = when (a.network) {
    Network.CLAUDE_WEB -> ClaudeApp.of(a.id).ask("GET", "/api/account", org = "").optString("email_address")
    Network.CHATGPT_WEB -> page(a, "(function(){try{var x=new XMLHttpRequest();x.open('GET','/api/auth/session',false);x.send();return JSON.parse(x.responseText).user.email}catch(e){return ''}})()")
    Network.GEMINI_WEB -> page(a, "[].map.call(document.querySelectorAll('[aria-label*=\"@\"]'),function(e){return e.getAttribute('aria-label')}).join(' ')")
    else -> null
}

private suspend fun page(a: Account, code: String): String? {
    val d = CompletableDeferred<String?>()
    Engine.eval(a, code) { d.complete(it) }
    return withTimeoutOrNull(8000) { d.await() }?.let { address.find(it)?.value }
}
