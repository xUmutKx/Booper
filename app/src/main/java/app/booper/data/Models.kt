package app.booper.data

import org.json.JSONArray
import org.json.JSONObject

/** How a network is connected. */
enum class Kind { NATIVE, WEB, AI }

/**
 * Supported networks.
 * NATIVE = in-process Go core (no browser): WhatsApp (whatsmeow), Telegram (gotd), Instagram (private mobile API), Discord (its own gateway), Signal (signalmeow + libsignal).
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
    SIGNAL("signal", "Signal", "", 0xFF3A76F0, Kind.NATIVE, "SG"),
    TIKTOK("tiktok", "TikTok", "https://www.tiktok.com/messages", 0xFFFE2C55, Kind.WEB, "TT", "https://www.tiktok.com/login/phone-or-email/email"),
    MESSENGER("messenger", "Messenger", "https://www.facebook.com/messages/", 0xFF0084FF, Kind.WEB, "FB", "https://m.facebook.com/login/"),
    REDDIT("reddit", "Reddit", "https://chat.reddit.com/", 0xFFFF4500, Kind.WEB, "RD", "https://www.reddit.com/login/"),
    DISCORD("discord", "Discord", "https://discord.com/channels/@me", 0xFF5865F2, Kind.NATIVE, "DC", "https://discord.com/login"),
    TWITTER("twitter", "X", "https://x.com/messages", 0xFF8A8A8A, Kind.WEB, "X", "https://x.com/i/flow/login"),
    GMESSAGES("gmessages", "Google Messages", "https://messages.google.com/web/conversations", 0xFF1A73E8, Kind.WEB, "SMS", "https://messages.google.com/web/authentication", false),
    SLACK("slack", "Slack", "https://app.slack.com/client", 0xFF611F69, Kind.WEB, "SL", "https://slack.com/signin"),
    LINKEDIN("linkedin", "LinkedIn", "https://www.linkedin.com/messaging/", 0xFF0A66C2, Kind.WEB, "IN", "https://www.linkedin.com/login"),
    CHATGPT_WEB("chatgptweb", "ChatGPT · account", "https://chatgpt.com/", 0xFF10A37F, Kind.WEB, "GPT", "https://chatgpt.com/auth/login"),
    CLAUDE_WEB("claudeweb", "Claude · account", "https://claude.ai/recents", 0xFFD97757, Kind.WEB, "CL", "https://claude.ai/login"),
    GEMINI_WEB("geminiweb", "Gemini · account", "https://gemini.google.com/app?hl=en", 0xFF4285F4, Kind.WEB, "GM", "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fgemini.google.com%2Fapp"),
    CHATGPT("chatgpt", "ChatGPT", "https://api.openai.com/v1/chat/completions", 0xFF10A37F, Kind.AI, "AI"),
    CLAUDE("claude", "Claude", "https://api.anthropic.com/v1/messages", 0xFFD97757, Kind.AI, "C"),
    GEMINI("gemini", "Gemini", "https://generativelanguage.googleapis.com/v1beta/models/", 0xFF4285F4, Kind.AI, "G"),
    ANTIGRAVITY("antigravity", "Antigravity", "https://generativelanguage.googleapis.com/v1beta/interactions", 0xFF3186FF, Kind.AI, "AG"),
    JULES("jules", "Jules", "https://jules.googleapis.com/v1alpha/", 0xFF715CD7, Kind.AI, "J"),
    OPENCODE("opencode", "OpenCode", "https://opencode.ai/inference", 0xFF8A8A8A, Kind.AI, "OC");

    val native get() = kind == Kind.NATIVE
    /** Max characters per text message; longer texts go out as several messages. */
    val textLimit get() = when (this) { WHATSAPP -> 60000; TELEGRAM -> 4096; INSTAGRAM -> 1000; TIKTOK -> 6000; TWITTER -> 10000; DISCORD -> 2000; else -> 20000 }
    val defaultModel get() = when (this) { CHATGPT -> "gpt-5-mini"; CLAUDE -> "claude-sonnet-5-5"; GEMINI -> "gemini-2.5-flash"; ANTIGRAVITY -> "antigravity-preview-09-2026"; OPENCODE -> "glm-5.3"; else -> "" }

    companion object { fun of(id: String) = entries.firstOrNull { it.id == id } ?: WHATSAPP }
}

/** [text] in pieces of at most [limit] characters, cut between paragraphs, lines or words where one is near enough. */
fun splitText(text: String, limit: Int): List<String> {
    val out = ArrayList<String>()
    var rest = text
    while (rest.length > limit) {
        val head = rest.substring(0, limit + 1)
        var cut = listOf("\n\n", "\n", " ").firstNotNullOfOrNull { s -> head.lastIndexOf(s).takeIf { it > limit / 2 } } ?: limit
        // an emoji is never cut in half
        if (rest[cut - 1].isHighSurrogate()) cut--
        out += rest.substring(0, cut).trimEnd()
        rest = rest.substring(cut).trimStart()
    }
    if (rest.isNotEmpty()) out += rest
    return out
}

data class Account(val id: String, val network: Network, val name: String, val enabled: Boolean = true, val loggedIn: Boolean = false,
                   /** AI: api key / model; Telegram: api id+hash shown in settings */
                   val key: String = "", val model: String = "",
                   /** The name was typed by the user: the network's own does not replace it. */
                   val custom: Boolean = false) {
    fun toJson() = JSONObject().put("id", id).put("net", network.id).put("name", name).put("en", enabled).put("li", loggedIn).put("k", key).put("mo", model).put("cu", custom)
    companion object {
        fun from(o: JSONObject): Account {
            val net = Network.of(o.getString("net"))
            // a profile name that is only a dash or an emoji says nothing: the network's name is shown instead
            val name = o.optString("name").takeIf { o.optBoolean("cu") || it.any(Char::isLetterOrDigit) } ?: net.title
            return Account(o.getString("id"), net, name, o.optBoolean("en", true), o.optBoolean("li"), o.optString("k"), o.optString("mo"), o.optBoolean("cu"))
        }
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
    val order: Long = 0,
    /** Channels and admin-only groups where the user may not write. */
    val readOnly: Boolean = false
) {
    val key get() = "$accountId|$id"
}

data class Media(val type: String, val src: String, val local: String? = null, val w: Int = 0, val h: Int = 0, val dur: String = "")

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
    /** WhatsApp view-once: opens one time, then the file is deleted. */
    val viewOnce: Boolean = false,
    /** The sender took it back; it is kept here and marked. */
    val deleted: Boolean = false,
    /** What an edited message said before, oldest first. */
    val edits: List<String> = emptyList(),
    /** Id of the message this one answers; [quoted] is its text, which may be missing. */
    val replyId: String = "",
    /** I am named in it, or it answers something I wrote. */
    val mention: Boolean = false,
    /** How often it was passed on before it came here; [fwdFrom] is the channel it is from. */
    val fwd: Int = 0,
    val fwdFrom: String = "",
    /** When they first listened to it, or opened it when it can be seen once; 0 not yet. */
    val heard: Long = 0,
    /** Who reacted with what, as far as it is known; [reactions] are the emoji of all of them. */
    val reactors: List<Reactor> = emptyList()
) {
    /** One person has one reaction: a new one takes the place of the old one, an empty one takes it back. */
    fun reacted(emoji: String, who: String, mine: Boolean): Message {
        // reactions from before the names were kept stay as somebody's
        val known = reactors.ifEmpty { if (reactions.isBlank()) emptyList() else listOf(Reactor(reactions, "", false)) }
        fun same(r: Reactor) = r.mine == mine && (mine || r.who == who)
        val had = known.any(::same)
        val l = known.filterNot(::same).let { if (emoji.isNotEmpty()) it + Reactor(emoji, who, mine) else if (had) it else it.filterNot { r -> !r.mine && r.who.isEmpty() } }
        return copy(reactions = l.map { it.emoji }.distinct().joinToString(""), reactors = l)
    }
}
data class Reactor(val emoji: String, val who: String, val mine: Boolean)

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
    val archivedAt: Long = 0,        // when it was archived, for the order of the archive
    val gallery: Boolean = false,    // media visibility: downloaded media also goes to the phone's gallery
    val watch: Boolean = false,      // tell when this person comes online
    val mentions: Boolean = false,   // group: notify only when I am named or answered
    val sound: String = "",          // "" like the other chats, "none", "default", "booper" or the address of a sound
    val vibrate: Int = 0,            // 0 like the other chats, 1 short, 2 long, 3 three times, 4 off
    val note: String = "",           // a private remark about this person or group
    val bubbleIn: Long = 0,          // own look of this chat: their bubbles, background colour and picture (a file in filesDir)
    val wall: Long = 0,
    val wallImage: String = "",
    val lang: String = "",           // language of this chat, "" the phone's: keyboard, reading out, Booper's own words
    val anim: Int = 0                // moving background of this chat: 0 like the other chats, else the setting's number + 1
) {
    fun toJson(): JSONObject = JSONObject()
        .put("p", pinned).put("a", archived).put("lp", lowPriority).put("m", muted).put("s", snoozeUntil)
        .put("l", locked).put("o", obscure).put("h", hidden).put("lb", JSONArray(labels.toList()))
        .put("bc", bubbleColor).put("r", reminderAt).put("mu", markedUnread).put("bm", JSONArray(bookmarks.toList()))
        .put("ls", lastSeenMsg).put("nk", nick).put("po", pinOrder).put("bu", bubble).put("lk", link).put("nm", noMerge).put("gv", gallery).put("aat", archivedAt)
        .apply { if (watch) put("wt", true); if (mentions) put("mo", true); if (sound.isNotEmpty()) put("sd", sound); if (vibrate != 0) put("vb", vibrate)
            if (lang.isNotEmpty()) put("lg", lang)
            if (anim != 0) put("an", anim)
            if (note.isNotEmpty()) put("nt", note); if (bubbleIn != 0L) put("bbi", bubbleIn); if (wall != 0L) put("wc", wall); if (wallImage.isNotEmpty()) put("wi", wallImage) }

    companion object {
        fun from(o: JSONObject) = ChatMeta(
            o.optBoolean("p"), o.optBoolean("a"), o.optBoolean("lp"), o.optBoolean("m"), o.optLong("s"),
            o.optBoolean("l"), o.optBoolean("o"), o.optBoolean("h"), o.optJSONArray("lb").strings().toSet(),
            o.optLong("bc"), o.optLong("r"), o.optBoolean("mu"), o.optJSONArray("bm").strings().toSet(), o.optString("ls"), o.optString("nk"), o.optLong("po"), o.optInt("bu"), o.optString("lk"), o.optBoolean("nm"), o.optLong("aat"), o.optBoolean("gv"),
            o.optBoolean("wt"), o.optBoolean("mo"), o.optString("sd"), o.optInt("vb"),
            o.optString("nt"), o.optLong("bbi"), o.optLong("wc"), o.optString("wi"), o.optString("lg"), o.optInt("an")
        )
    }
}

data class Label(val id: String, val name: String, val color: Long)

data class Scheduled(val id: String, val chatKey: String, val text: String, val at: Long) {
    fun toJson() = JSONObject().put("id", id).put("k", chatKey).put("t", text).put("at", at)
    companion object { fun from(o: JSONObject) = Scheduled(o.getString("id"), o.getString("k"), o.getString("t"), o.getLong("at")) }
}

fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }

/** White line marks of the networks, for the status bar. */
val Network.glyph: Int get() = when (this) {
    Network.WHATSAPP -> app.booper.R.drawable.ic_net_whatsapp
    Network.TELEGRAM -> app.booper.R.drawable.ic_net_telegram
    Network.INSTAGRAM -> app.booper.R.drawable.ic_net_instagram
    Network.TIKTOK -> app.booper.R.drawable.ic_net_tiktok
    Network.SIGNAL -> app.booper.R.drawable.ic_net_signal
    Network.MESSENGER -> app.booper.R.drawable.ic_net_messenger
    Network.REDDIT -> app.booper.R.drawable.ic_net_reddit
    Network.DISCORD -> app.booper.R.drawable.ic_net_discord
    Network.TWITTER -> app.booper.R.drawable.ic_net_x
    Network.GMESSAGES -> app.booper.R.drawable.ic_net_gmessages
    Network.SLACK -> app.booper.R.drawable.ic_net_slack
    Network.LINKEDIN -> app.booper.R.drawable.ic_net_linkedin
    Network.CHATGPT_WEB, Network.CHATGPT -> app.booper.R.drawable.ic_net_chatgpt
    Network.CLAUDE_WEB, Network.CLAUDE -> app.booper.R.drawable.ic_net_claude
    Network.GEMINI_WEB, Network.GEMINI -> app.booper.R.drawable.ic_net_gemini
    Network.ANTIGRAVITY -> app.booper.R.drawable.ic_net_antigravity
    Network.JULES -> app.booper.R.drawable.ic_net_jules
    Network.OPENCODE -> app.booper.R.drawable.ic_net_opencode
}

/** Full network tile (black squircle with a white line logo); 0 = none. */
val Network.tile: Int get() = when (this) {
    Network.WHATSAPP -> app.booper.R.drawable.net_whatsapp
    Network.TELEGRAM -> app.booper.R.drawable.net_telegram
    Network.INSTAGRAM -> app.booper.R.drawable.net_instagram
    Network.TIKTOK -> app.booper.R.drawable.net_tiktok
    Network.SIGNAL -> app.booper.R.drawable.net_signal
    Network.MESSENGER -> app.booper.R.drawable.net_messenger
    Network.REDDIT -> app.booper.R.drawable.net_reddit
    Network.DISCORD -> app.booper.R.drawable.net_discord
    Network.TWITTER -> app.booper.R.drawable.net_twitter
    Network.GMESSAGES -> app.booper.R.drawable.net_gmessages
    Network.SLACK -> app.booper.R.drawable.net_slack
    Network.LINKEDIN -> app.booper.R.drawable.net_linkedin
    Network.CHATGPT_WEB -> app.booper.R.drawable.net_chatgptweb
    Network.CLAUDE_WEB -> app.booper.R.drawable.net_claudeweb
    Network.GEMINI_WEB -> app.booper.R.drawable.net_gemini
    Network.ANTIGRAVITY -> app.booper.R.drawable.net_antigravity
    Network.JULES -> app.booper.R.drawable.net_jules
    Network.OPENCODE -> app.booper.R.drawable.net_opencode
    Network.CHATGPT -> app.booper.R.drawable.net_chatgpt
    Network.CLAUDE -> app.booper.R.drawable.net_claude
    Network.GEMINI -> app.booper.R.drawable.net_gemini
}
