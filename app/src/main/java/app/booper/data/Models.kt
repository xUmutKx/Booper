package app.booper.data

import org.json.JSONArray
import org.json.JSONObject

/** Supported networks. Each one is driven on-device by a hidden WebView + JS adapter (assets/js/<id>.js). */
enum class Network(
    val id: String,
    val title: String,
    val url: String,
    val color: Long,
    val desktop: Boolean = true,
    val short: String
) {
    WHATSAPP("whatsapp", "WhatsApp", "https://web.whatsapp.com/", 0xFF25D366, true, "WA"),
    INSTAGRAM("instagram", "Instagram", "https://www.instagram.com/direct/inbox/", 0xFFE1306C, true, "IG"),
    MESSENGER("messenger", "Messenger", "https://www.facebook.com/messages/", 0xFF0084FF, true, "FB"),
    TELEGRAM("telegram", "Telegram", "https://web.telegram.org/k/", 0xFF2AABEE, true, "TG"),
    TIKTOK("tiktok", "TikTok", "https://www.tiktok.com/messages", 0xFFFE2C55, true, "TT"),
    DISCORD("discord", "Discord", "https://discord.com/channels/@me", 0xFF5865F2, true, "DC"),
    TWITTER("twitter", "X", "https://x.com/messages", 0xFF8A8A8A, true, "X"),
    GMESSAGES("gmessages", "Google Messages", "https://messages.google.com/web/conversations", 0xFF1A73E8, true, "SMS"),
    SLACK("slack", "Slack", "https://app.slack.com/client", 0xFF611F69, true, "SL"),
    LINKEDIN("linkedin", "LinkedIn", "https://www.linkedin.com/messaging/", 0xFF0A66C2, true, "IN");

    companion object { fun of(id: String) = entries.firstOrNull { it.id == id } ?: WHATSAPP }
}

data class Account(val id: String, val network: Network, val name: String, val enabled: Boolean = true, val loggedIn: Boolean = false) {
    fun toJson() = JSONObject().put("id", id).put("net", network.id).put("name", name).put("en", enabled).put("li", loggedIn)
    companion object {
        fun from(o: JSONObject) = Account(o.getString("id"), Network.of(o.getString("net")), o.optString("name"), o.optBoolean("en", true), o.optBoolean("li"))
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

data class Media(val type: String, val src: String, val local: String? = null, val w: Int = 0, val h: Int = 0)

data class Message(
    val id: String,
    val out: Boolean,
    val text: String,
    val time: String = "",
    val sender: String = "",
    val media: List<Media> = emptyList(),
    val reactions: String = "",
    val quoted: String = ""
)

/** Local-only per-chat state (Beeper-style organisation). */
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
    val lastSeenMsg: String = ""
) {
    fun toJson(): JSONObject = JSONObject()
        .put("p", pinned).put("a", archived).put("lp", lowPriority).put("m", muted).put("s", snoozeUntil)
        .put("l", locked).put("o", obscure).put("h", hidden).put("lb", JSONArray(labels.toList()))
        .put("bc", bubbleColor).put("r", reminderAt).put("mu", markedUnread).put("bm", JSONArray(bookmarks.toList()))
        .put("ls", lastSeenMsg)

    companion object {
        fun from(o: JSONObject) = ChatMeta(
            o.optBoolean("p"), o.optBoolean("a"), o.optBoolean("lp"), o.optBoolean("m"), o.optLong("s"),
            o.optBoolean("l"), o.optBoolean("o"), o.optBoolean("h"), o.optJSONArray("lb").strings().toSet(),
            o.optLong("bc"), o.optLong("r"), o.optBoolean("mu"), o.optJSONArray("bm").strings().toSet(), o.optString("ls")
        )
    }
}

data class Label(val id: String, val name: String, val color: Long)

data class Scheduled(val id: String, val chatKey: String, val text: String, val at: Long) {
    fun toJson() = JSONObject().put("id", id).put("k", chatKey).put("t", text).put("at", at)
    companion object { fun from(o: JSONObject) = Scheduled(o.getString("id"), o.getString("k"), o.getString("t"), o.getLong("at")) }
}

fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
