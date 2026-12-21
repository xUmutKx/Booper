package app.booper.data

import org.json.JSONArray
import org.json.JSONObject

/** How a network is connected. */
enum class Kind { NATIVE, WEB, AI }

/**
 * Supported networks.
 * NATIVE = in-process Go core (no browser): WhatsApp (whatsmeow), Telegram (gotd), Instagram (private mobile API).
 * WEB    = networks without any open protocol library (TikTok etc.): official site in a hidden session, native UI on top.
 * AI     = chat assistants over their official HTTP APIs with your own key.
 */
enum class Network(
    val id: String,
    val title: String,
    val url: String,
    val color: Long,
    val kind: Kind,
    val short: String,
    val loginUrl: String = url,
    /** WEB only: login on the touch-friendly mobile site. */
    val mobileLogin: Boolean = true
) {
    WHATSAPP("whatsapp", "WhatsApp", "", 0xFF25D366, Kind.NATIVE, "WA"),
    TELEGRAM("telegram", "Telegram", "", 0xFF2AABEE, Kind.NATIVE, "TG"),
    INSTAGRAM("instagram", "Instagram", "", 0xFFE1306C, Kind.NATIVE, "IG"),
    TIKTOK("tiktok", "TikTok", "https://www.tiktok.com/messages", 0xFFFE2C55, Kind.WEB, "TT", "https://www.tiktok.com/login/phone-or-email/email"),
    MESSENGER("messenger", "Messenger", "https://www.facebook.com/messages/", 0xFF0084FF, Kind.WEB, "FB", "https://m.facebook.com/login/"),
    REDDIT("reddit", "Reddit", "https://chat.reddit.com/", 0xFFFF4500, Kind.WEB, "RD", "https://www.reddit.com/login/"),
    DISCORD("discord", "Discord", "https://discord.com/channels/@me", 0xFF5865F2, Kind.WEB, "DC", "https://discord.com/login"),
    TWITTER("twitter", "X", "https://x.com/messages", 0xFF8A8A8A, Kind.WEB, "X", "https://x.com/i/flow/login"),
    GMESSAGES("gmessages", "Google Messages", "https://messages.google.com/web/conversations", 0xFF1A73E8, Kind.WEB, "SMS", "https://messages.google.com/web/authentication", false),
    SLACK("slack", "Slack", "https://app.slack.com/client", 0xFF611F69, Kind.WEB, "SL", "https://slack.com/signin"),
    LINKEDIN("linkedin", "LinkedIn", "https://www.linkedin.com/messaging/", 0xFF0A66C2, Kind.WEB, "IN", "https://www.linkedin.com/login"),
    CHATGPT_WEB("chatgptweb", "ChatGPT · account", "https://chatgpt.com/", 0xFF10A37F, Kind.WEB, "GPT", "https://chatgpt.com/auth/login"),
    CLAUDE_WEB("claudeweb", "Claude · account", "https://claude.ai/recents", 0xFFD97757, Kind.WEB, "CL", "https://claude.ai/login"),
    CHATGPT("chatgpt", "ChatGPT", "https://api.openai.com/v1/chat/completions", 0xFF10A37F, Kind.AI, "AI"),
    CLAUDE("claude", "Claude", "https://api.anthropic.com/v1/messages", 0xFFD97757, Kind.AI, "C"),
    GEMINI("gemini", "Gemini", "https://generativelanguage.googleapis.com/v1beta/models/", 0xFF4285F4, Kind.AI, "G");

    val native get() = kind == Kind.NATIVE
    /** Max characters per text message; longer texts are sent as a .txt file. */
    val textLimit get() = when (this) { WHATSAPP -> 60000; TELEGRAM -> 4096; INSTAGRAM -> 1000; TIKTOK -> 6000; TWITTER -> 10000; DISCORD -> 2000; else -> 20000 }
    val defaultModel get() = when (this) { CHATGPT -> "gpt-5-mini"; CLAUDE -> "claude-sonnet-5-5"; GEMINI -> "gemini-2.5-flash"; else -> "" }

    companion object { fun of(id: String) = entries.firstOrNull { it.id == id } ?: WHATSAPP }
}

data class Account(val id: String, val network: Network, val name: String, val enabled: Boolean = true, val loggedIn: Boolean = false,
                   /** AI: api key / model; Telegram: api id+hash shown in settings */
                   val key: String = "", val model: String = "") {
    fun toJson() = JSONObject().put("id", id).put("net", network.id).put("name", name).put("en", enabled).put("li", loggedIn).put("k", key).put("mo", model)
    companion object {
        fun from(o: JSONObject) = Account(o.getString("id"), Network.of(o.getString("net")), o.optString("name"), o.optBoolean("en", true), o.optBoolean("li"),
            o.optString("k"), o.optString("mo"))
    }
}

data class Chat(
    val accountId: String,
    val id: String,
    val title: String,
    val preview: String = "",
    val time: String = "",
    val unread: Int = 0,
    val avatar: String? = null,
    val mutedRemote: Boolean = false,
    val group: Boolean = false,
    val order: Long = 0
) {
    val key get() = "$accountId|$id"
}

data class Media(val type: String, val src: String, val local: String? = null, val w: Int = 0, val h: Int = 0, val dur: String = "",
                 /** Web link behind the media (e.g. a shared TikTok video). */
                 val url: String = "",
                 /** Directly playable video of a shared post/reel, when the network gives one. */
                 val video: String = "")

data class Message(
    val id: String,
    val out: Boolean,
    val text: String,
    val time: String = "",
    val sender: String = "",
    val media: List<Media> = emptyList(),
    val reactions: String = "",
    val quoted: String = "",
    val date: String = "",
    val ts: Long = 0,
    val seen: Boolean = false,
    val delivered: Boolean = false,
    /** Who wrote the quoted message: "me", a name, or "" when unknown. */
    val quoteFrom: String = "",
    val quoteId: String = "",
    /** Local send state: "" sent/received, "sending", or the error text when it failed. */
    val failed: String = "",
    /** WhatsApp view-once: opens one time, then the file is deleted. */
    val viewOnce: Boolean = false
)

/** Local-only per-chat state (pin, archive, labels, snooze…). */
data class ChatMeta(
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val lowPriority: Boolean = false,
    val muted: Boolean = false,
    val snoozeUntil: Long = 0,
    val locked: Boolean = false,
    val obscure: Boolean = false,
    val hidden: Boolean = false,
    val labels: Set<String> = emptySet(),
    val bubbleColor: Long = 0,
    val reminderAt: Long = 0,
    val markedUnread: Boolean = false,
    val bookmarks: Set<String> = emptySet(),
    val lastSeenMsg: String = "",
    val nick: String = "",
    val pinOrder: Long = 0,
    val bubble: Int = 0,             // 0 follow global setting, 1 always, 2 never
    val link: String = "",           // merged-chat group id (same person on several networks)
    val noMerge: Boolean = false,    // user split this chat: never auto-merge it again
    val autoDl: Int = 0,             // media auto-download: 0 follow settings, 1 always, 2 never (preview only)
    val sendVia: String = "",        // merged chats: chat key new messages go to ("" = most recent network)
    val showVia: Boolean = false,    // merged chats: show the "Send to …" switcher above the composer
    val streakMsg: String = "",      // TikTok streak keeper: message sent once a day when I haven't written yet ("" = off)
    val streakDay: String = ""       // day (yyyy-MM-dd) the streak message was last sent
) {
    fun toJson(): JSONObject = JSONObject()
        .put("p", pinned).put("a", archived).put("lp", lowPriority).put("m", muted).put("s", snoozeUntil)
        .put("l", locked).put("o", obscure).put("h", hidden).put("lb", JSONArray(labels.toList()))
        .put("bc", bubbleColor).put("r", reminderAt).put("mu", markedUnread).put("bm", JSONArray(bookmarks.toList()))
        .put("ls", lastSeenMsg).put("nk", nick).put("po", pinOrder).put("bu", bubble).put("lk", link).put("nm", noMerge)
        .put("ad", autoDl).put("sv", sendVia).put("shv", showVia).put("stm", streakMsg).put("std", streakDay)

    companion object {
        fun from(o: JSONObject) = ChatMeta(
            o.optBoolean("p"), o.optBoolean("a"), o.optBoolean("lp"), o.optBoolean("m"), o.optLong("s"),
            o.optBoolean("l"), o.optBoolean("o"), o.optBoolean("h"), o.optJSONArray("lb").strings().toSet(),
            o.optLong("bc"), o.optLong("r"), o.optBoolean("mu"), o.optJSONArray("bm").strings().toSet(), o.optString("ls"), o.optString("nk"), o.optLong("po"), o.optInt("bu"), o.optString("lk"), o.optBoolean("nm"),
            o.optInt("ad"), o.optString("sv"), o.optBoolean("shv"), o.optString("stm"), o.optString("std")
        )
    }
}

data class Label(val id: String, val name: String, val color: Long)

data class Scheduled(val id: String, val chatKey: String, val text: String, val at: Long) {
    fun toJson() = JSONObject().put("id", id).put("k", chatKey).put("t", text).put("at", at)
    companion object { fun from(o: JSONObject) = Scheduled(o.getString("id"), o.getString("k"), o.getString("t"), o.getLong("at")) }
}

fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }

/** User-drawn monochrome network glyphs (0 = letter tile). */
val Network.glyph: Int get() = when (this) {
    Network.WHATSAPP -> app.booper.R.drawable.ic_net_whatsapp
    Network.TELEGRAM -> app.booper.R.drawable.ic_net_telegram
    Network.INSTAGRAM -> app.booper.R.drawable.ic_net_instagram
    Network.TIKTOK -> app.booper.R.drawable.ic_net_tiktok
    else -> 0
}

/** Full network tile (black squircle with a white line logo); 0 = none. */
val Network.tile: Int get() = when (this) {
    Network.WHATSAPP -> app.booper.R.drawable.net_whatsapp
    Network.TELEGRAM -> app.booper.R.drawable.net_telegram
    Network.INSTAGRAM -> app.booper.R.drawable.net_instagram
    Network.TIKTOK -> app.booper.R.drawable.net_tiktok
    Network.MESSENGER -> app.booper.R.drawable.net_messenger
    Network.REDDIT -> app.booper.R.drawable.net_reddit
    Network.DISCORD -> app.booper.R.drawable.net_discord
    Network.TWITTER -> app.booper.R.drawable.net_twitter
    Network.GMESSAGES -> app.booper.R.drawable.net_gmessages
    Network.SLACK -> app.booper.R.drawable.net_slack
    Network.LINKEDIN -> app.booper.R.drawable.net_linkedin
    Network.CHATGPT_WEB -> app.booper.R.drawable.net_chatgptweb
    Network.CLAUDE_WEB -> app.booper.R.drawable.net_claudeweb
    Network.CHATGPT -> app.booper.R.drawable.net_chatgpt
    Network.CLAUDE -> app.booper.R.drawable.net_claude
    Network.GEMINI -> app.booper.R.drawable.net_gemini
}
