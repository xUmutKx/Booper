package app.booper.engine

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/** Keeps what follows people around out of links that leave Booper, and out of the pages it opens. */
object Clean {
    private val link = Regex("https?://[^\\s<>\"']+")
    private val always = setOf("fbclid", "gclid", "gclsrc", "dclid", "wbraid", "gbraid", "msclkid", "yclid", "twclid", "ttclid", "igsh", "igshid", "ig_rid",
        "mc_cid", "mc_eid", "mkt_tok", "_hsenc", "_hsmi", "oly_enc_id", "oly_anon_id", "vero_id", "ref_src", "ref_url", "share_id", "rdt", "li_fat_id", "trackingid")
    // short names that mean something else on other sites
    private val bySite = mapOf(
        "tiktok.com" to setOf("_t", "_r", "_d", "is_from_webapp", "sender_device", "web_id", "share_app_id", "share_link_id", "share_item_id", "sec_user_id", "u_code", "timestamp", "user_id", "source", "checksum", "tt_from", "is_copy_url", "preview_pb", "sharer_language", "social_share_type"),
        "youtube.com" to setOf("si", "feature", "pp"), "youtu.be" to setOf("si", "feature"), "spotify.com" to setOf("si", "nd"),
        "twitter.com" to setOf("s", "t"), "x.com" to setOf("s", "t"), "instagram.com" to setOf("hl", "img_index_source"),
        "linkedin.com" to setOf("rcm", "trk", "lipi", "originalsubdomain"), "reddit.com" to setOf("context_share", "ref", "ref_source"), "amazon.com" to setOf("ref", "ref_", "tag"),
    )

    fun url(u: String): String {
        val q = u.indexOf('?'); if (q < 0) return u
        val hash = u.indexOf('#', q).let { if (it < 0) u.length else it }
        val host = runCatching { Uri.parse(u).host }.getOrNull()?.lowercase().orEmpty()
        val own = bySite.entries.firstOrNull { host == it.key || host.endsWith("." + it.key) }?.value.orEmpty()
        val all = u.substring(q + 1, hash).split('&')
        val kept = all.filter { p -> val k = p.substringBefore('=').lowercase(); p.isNotEmpty() && !k.startsWith("utm_") && k !in always && k !in own }
        if (kept.size == all.size) return u
        return u.substring(0, q) + (if (kept.isEmpty()) "" else "?" + kept.joinToString("&")) + u.substring(hash)
    }

    fun text(t: String): String = if ("://" !in t) t else link.replace(t) { url(it.value) }

    // analytics only: nothing a page needs to sign in or to work
    private val hosts = listOf("google-analytics.com", "googletagmanager.com", "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "analytics.tiktok.com", "analytics-sg.tiktok.com", "mon.tiktokv.com", "mon-va.tiktokv.com", "mon.byteoversea.com", "mcs.tiktokv.com", "mcs.tiktokw.us", "mcs-va.tiktokv.com",
        "slackb.com", "events.reddit.com", "events.redditmedia.com", "alb.reddit.com", "w3-reporting.reddit.com", "px.ads.linkedin.com", "ads-twitter.com", "analytics.twitter.com",
        "sentry.io", "hotjar.com", "segment.io", "segment.com", "mixpanel.com", "amplitude.com", "scorecardresearch.com", "newrelic.com", "nr-data.net", "browser-intake-datadoghq.com",
        "bugsnag.com", "appsflyer.com", "adjust.com", "app-measurement.com", "datadoghq-browser-agent.com", "statsigapi.net", "intercom.io")
    private val paths = mapOf(
        "instagram.com" to listOf("/logging_client_events", "/ajax/bz", "/ajax/bnzai", "/ajax/qm"),
        "facebook.com" to listOf("/logging_client_events", "/ajax/bz", "/ajax/bnzai", "/tr/", "/ajax/qm"),
        "messenger.com" to listOf("/ajax/bz", "/ajax/bnzai"),
        "slack.com" to listOf("/beacon/", "/api/eventlog.history", "/clog/track"),
        "tiktok.com" to listOf("/web/report"),
        "reddit.com" to listOf("/svc/shreddit/events"),
        "linkedin.com" to listOf("/li/track"),
        "x.com" to listOf("/i/jot"), "twitter.com" to listOf("/i/jot"),
    )

    private fun of(host: String, domain: String) = host == domain || host.endsWith(".$domain")
    fun tracker(u: Uri): Boolean {
        val h = u.host?.lowercase() ?: return false
        if (hosts.any { of(h, it) }) return true
        val path = u.path.orEmpty()
        return paths.any { (d, l) -> of(h, d) && l.any { path.contains(it) } }
    }

    /** An empty "fine" for what a page tries to report, or null to let the request go. */
    fun answer(r: WebResourceRequest): WebResourceResponse? {
        if (r.isForMainFrame || !tracker(r.url)) return null
        val from = r.requestHeaders["Origin"] ?: "*"
        return WebResourceResponse("text/plain", "utf-8", 200, "OK", mapOf("Access-Control-Allow-Origin" to from, "Access-Control-Allow-Credentials" to "true", "Access-Control-Allow-Headers" to "*"), ByteArrayInputStream(ByteArray(0)))
    }

    private val film = Regex("\\.(mp4|m4s|m4v|webm|mov|m3u8|mpd|ts|m4a|mp3|aac)$", RegexOption.IGNORE_CASE)
    /** A video or its sound, by its address; also the one that only leads on to it, since what follows is not asked about any more. */
    fun film(u: Uri): Boolean {
        val h = u.host?.lowercase() ?: return false; val p = u.path.orEmpty()
        return film.containsMatchIn(p) || h == "video.twimg.com" || h == "v.redd.it" || h.endsWith(".googlevideo.com") || "/video/tos/" in p || "/aweme/v1/play" in p || "/playlist/vid/" in p ||
            u.query.orEmpty().let { "mime_type=video" in it || "mime_type=audio" in it }
    }
    /** For a page that nobody sees: it plays videos to itself, over and over, which was most of the data it used. */
    fun unseen(r: WebResourceRequest): WebResourceResponse? = if (r.isForMainFrame || !film(r.url) && !tiktokFilm(r)) null else refuse(r)
    /** Nothing comes back, and nothing went out for it. */
    fun refuse(r: WebResourceRequest) = WebResourceResponse("text/plain", "utf-8", 404, "Not Found", mapOf("Access-Control-Allow-Origin" to (r.requestHeaders["Origin"] ?: "*"), "Access-Control-Allow-Credentials" to "true"), ByteArrayInputStream(ByteArray(0)))

    private val tiktokCdn = listOf("tiktokcdn.com", "tiktokcdn-us.com", "tiktokcdn-eu.com", "byteoversea.com", "ibytedtos.com", "ibyteimg.com", "muscdn.com", "tiktokv.com", "tiktokv.us", "tiktokw.us")
    private val tiktokVideoHost = Regex("^v\\d+[a-z0-9-]*\\.")
    /**
     * TikTok's videos and their sound, under any of its names: its page in Booper is there for the messages only, and loaded half a gigabyte
     * of videos that nobody watched. Pieces asked for with a Range are videos too. Booper's own player fetches what is tapped by itself.
     */
    fun tiktokFilm(r: WebResourceRequest): Boolean {
        val u = r.url; val h = u.host?.lowercase() ?: return false
        val tt = of(h, "tiktok.com") || tiktokCdn.any { of(h, it) }
        if (!tt) return false
        if (film(u)) return true
        val p = u.path.orEmpty()
        if (tiktokVideoHost.containsMatchIn(h) || "/video/" in p || "-ve-" in p || "/aweme/v1/play" in p || "/aweme/v2/play" in p) return true
        return r.requestHeaders.keys.any { it.equals("Range", true) }
    }

    /** Beacons leave without passing the above, so the page gets one that goes nowhere. */
    const val NO_BEACON = "try{navigator.sendBeacon=function(){return true}}catch(e){};"
}

/** A page view that reports nothing about its visitor. */
open class QuietClient : android.webkit.WebViewClient() {
    override fun shouldInterceptRequest(view: android.webkit.WebView, request: WebResourceRequest): WebResourceResponse? = Clean.answer(request)
    override fun onPageStarted(view: android.webkit.WebView, url: String?, favicon: android.graphics.Bitmap?) { view.evaluateJavascript(Clean.NO_BEACON, null) }
}

/** For a page that is only read and never seen: no video is loaded in it. The address of the first one it asked for is kept. */
open class UnseenClient : QuietClient() {
    @Volatile var film: String? = null
    override fun shouldInterceptRequest(view: android.webkit.WebView, request: WebResourceRequest): WebResourceResponse? =
        super.shouldInterceptRequest(view, request) ?: Clean.unseen(request)?.also { if (film == null) film = request.url.toString() }
}
