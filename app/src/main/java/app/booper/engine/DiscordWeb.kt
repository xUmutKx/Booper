package app.booper.engine

import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import app.booper.go.mobile.Mobile

/** Lets Discord's own pages (sign in, invites) load where the network blocks Discord: they go through a small proxy inside Booper. */
object DiscordWeb {
    private val hosts = listOf("discord.com", "discord.gg", "discordapp.com", "discordapp.net", "discord.media", "discordcdn.com")
    private var set = ""

    /** Main thread. [then] runs when pages may be loaded; other sites keep going out directly. */
    fun ready(then: () -> Unit) {
        val at = runCatching { Mobile.discordProxy() }.getOrDefault("")
        if (at.isEmpty() || at == set || !WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) || !WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE_REVERSE_BYPASS)) { then(); return }
        runCatching {
            // turned round: only the hosts in this list use the proxy
            val c = ProxyConfig.Builder().addProxyRule("http://$at").setReverseBypassEnabled(true)
            hosts.forEach { c.addBypassRule(it); c.addBypassRule("*.$it") }
            ProxyController.getInstance().setProxyOverride(c.build(), { it.run() }) { set = at; then() }
        }.onFailure { android.util.Log.w("Booper", "proxy", it); then() }
    }
}
