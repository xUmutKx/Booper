package app.booper.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** All user settings. Stored as one JSON blob so it can be exported/imported. */
data class Settings(
    val themeMode: Int = 2,            // 0 system, 1 light, 2 dark
    val amoled: Boolean = true,
    val dynamicColor: Boolean = false, // Material You
    val accent: Long = 0xFFFFFFFF,
    val bubbleOut: Long = 0xFF1C1C1E,
    val bubbleIn: Long = 0xFF121212,
    val bubbleOutText: Long = 0xFFFFFFFF,
    val bubbleInText: Long = 0xFFFFFFFF,
    val bubbleRadius: Int = 22,
    val chatWallpaper: Long = 0,
    val fontScale: Float = 1f,
    val compact: Boolean = false,
    val showFavorites: Boolean = true,
    val unreadOnly: Boolean = false,
    // notifications
    val notifications: Boolean = true,
    val notifPreview: Boolean = true,
    val keywords: String = "",
    val noisyMode: Boolean = false,
    val bypassDnd: Boolean = false,
    val backgroundSync: Boolean = true,
    val syncIntervalSec: Int = 3,
    // privacy
    val appLock: Boolean = false,
    val appLockTimeoutSec: Int = 60,
    val chatLock: Boolean = true,
    val incognito: Boolean = false,      // never auto-open chats in background (no read receipts)
    val obscureAll: Boolean = false,
    val secureScreen: Boolean = false,
    // labs
    val haptics: Boolean = true,
    val enterToSend: Boolean = false,
    val archiveInComposer: Boolean = false,
    val flippyReactions: Boolean = true,
    val jumpToDate: Boolean = true,
    val showBypassDnd: Boolean = false,
    val autoLoadMedia: Boolean = true,
    val icon: String = "Default",
    // v0.2 customisation
    val lang: Int = 0,                 // 0 system, 1 English, 2 Türkçe
    val swipeRight: String = "archive",
    val swipeLeft: String = "mute",
    val avatarSize: Int = 46,
    val dividers: Boolean = true,
    val netBadges: Boolean = true,
    val bubbleTails: Boolean = false,
    val msgFontSize: Int = 15,
    val cameraButton: Boolean = false,
    val linkPreviews: Boolean = true,
    val quickReply: Boolean = false,
    val sendStyle: Int = 0,            // 0 white circle arrow, 1 accent circle, 2 plain icon
    val senderDots: Boolean = true,
    val timeSeparators: Boolean = true,
    val swipeReply: Boolean = true,
    val collapseLines: Int = 5,        // 0 = never collapse long messages
    val longAsFile: Boolean = true,    // not used any more: long texts are split into several messages
    val igUserAgent: String = "",
    // media & storage
    val saveToGallery: Boolean = false,
    val keepMediaDays: Int = 0,        // 0 = forever
    val autoPhotos: Boolean = true,
    val autoVideos: Boolean = true,
    val autoAudio: Boolean = true,
    val persistentSyncNotif: Boolean = false,
    val lockMode: Int = 1,
    val lockBubbles: Boolean = false,
    val bubbles: Boolean = true,
    val inlineReply: Boolean = true,  // system inline reply field (its colour follows the phone theme)
    val bgAnim: Int = 0,              // chat background animation: 0 off, 1 cherry blossoms, 2 supernova, 3 snow
    val wifiOnly: Boolean = false,    // auto-download media only on Wi-Fi / unmetered networks
    val autoArchive: Int = 0,         // 0 off, 1 after reading, 2 after replying
    val autoArchiveMin: Int = 0,      // delay in minutes before auto-archiving
    val netVis: String = "",          // per-network inbox visibility: "WHATSAPP=1,TELEGRAM=2" (0 all, 1 only DMs, 2 none)
    val bubbleBorder: Boolean = false,// outline around message bubbles
    val nativeColors: Boolean = false,// outgoing bubbles use each network's own colour
    val wallpaperImage: String = "",  // file name of a chat wallpaper picture in filesDir
    val groupStyle: Int = 0,          // group icon: 0 outlined, 1 filled, 2 stacked, 3 tiles, 4 minimal
    val groupPalette: Int = 10,       // group icon colours: 10 white, 0 vivid, 1 pastel, 2 neon, 3 mono
    val autoMerge: Boolean = false,   // link same-named chats of different networks automatically
    val favRows: Int = 0,             // favorites row: 0 = two rows when more than 4, 1 = always one row
    val customNotif: Boolean = false, // Booper's own notification layout instead of Android's conversation style
    val popDetailed: Boolean = false, // the pop-up of the own layout is large; otherwise the phone's own (brief) one is used
    val netRing: Boolean = false,     // white circle around the network logo in notifications
    val photoStack: Boolean = true,   // photos sent in one go show as a pile that opens into a grid
    val quickEmojis: String = "👍 ❤️ 😂 😮 😢 🙏", // quick replies in notifications and the reaction row on messages
    val swipePages: Boolean = false,  // a sideways swipe on the list goes between Inbox and Archive (rows then have no swipe actions)
    val autoGroups: Boolean = false,  // photos and videos of groups download by themselves; off: a blurred preview, a tap loads the real one
    val rowRight: String = "pin",     // swiping a chat to the right while the sideways swipe goes between Inbox and Archive
    val favUp: String = "call",       // swiping a favorite up / down
    val favDown: String = "locked",
    val keepPlace: Boolean = false,   // a chat opens where it was left instead of at the newest message
    val folderBar: Boolean = false,   // folders above the inbox
    val webSaver: Boolean = true,     // hidden pages rest while the app is in the background
    val feedHideSeen: Boolean = true, // Social: a post that was on the screen once is not shown again
    val feedNsfwMix: Boolean = true,  // Social: NSFW posts appear in the normal feed too
    val menuHidden: String = "remind,snooze",      // actions left out of the long-press menu of a chat (ids, comma separated)
    val secondChat: Boolean = false,  // "open beside another chat"
    val mentionAlways: Boolean = true,// being named in a group rings through mute and Low Priority
    val infoHidden: String = "note,stats,bookmarks,online,lang,low,sysnotif,remind,labels,vault,pdf", // rows left off the chat info page
    val spaceOrder: String = "",      // rows of Spaces in the order chosen (ids, comma separated)
    val spaceHidden: String = "label,reminders,later",
    val aiBubbles: Boolean = false,   // conversations with Claude, ChatGPT and Gemini look like other chats
    val inboxRings: Boolean = true,   // stories and Instants as rings above the chats
    val bigPhoto: Boolean = true,     // a photo fills the notification instead of a small thumbnail
    val netBadge: Boolean = true,     // the network's mark on notification pictures and as their small icon
    val bgLight: Float = 0.65f,       // how bright the black hole is behind a chat
    val holeTint: Long = 0xFFFDF1DF,  // the colour of the black hole's light; 0 is its own gold
    val holeSize: Float = 0.675f,
    val wallDim: Float = 0f,          // black laid over the chat background
    val bubbleAlpha: Float = 1f,
    val bubbleLook: Int = 0,          // 0 plain, 1 gradient, 2 glass, 3 neon edge
    val bubbleMotion: Int = 0,        // 0 still, 1 shine, 2 rainbow edge, 3 breathing edge
    val bgSpeed: Float = 1f,          // how fast the background animation moves
) {
    fun netMode(n: Network): Int = netVis.split(',').firstOrNull { it.startsWith(n.name + "=") }?.substringAfter('=')?.toIntOrNull() ?: 0
    fun withNetMode(n: Network, m: Int): Settings = copy(netVis = (netVis.split(',').filter { it.isNotBlank() && !it.startsWith(n.name + "=") } + (if (m != 0) listOf("${n.name}=$m") else emptyList())).joinToString(","))

    fun emojis(): List<String> = quickEmojis.split(' ', ',').filter { it.isNotBlank() }.take(12)

    fun toJson(): JSONObject = JSONObject().apply {
        put("themeMode", themeMode); put("amoled", amoled); put("dyn", dynamicColor); put("accent", accent)
        put("bo", bubbleOut); put("bi", bubbleIn); put("bot", bubbleOutText); put("bit", bubbleInText); put("br", bubbleRadius)
        put("wp", chatWallpaper); put("fs", fontScale.toDouble()); put("compact", compact); put("fav", showFavorites); put("uo", unreadOnly)
        put("n", notifications); put("np", notifPreview); put("kw", keywords); put("noisy", noisyMode); put("dnd", bypassDnd)
        put("bg", backgroundSync); put("psn", persistentSyncNotif); put("lkm", lockMode); put("lkb", lockBubbles); put("bub", bubbles); put("irp2", inlineReply); put("si", syncIntervalSec)
        put("al", appLock); put("alt", appLockTimeoutSec); put("cl", chatLock); put("inc", incognito); put("oa", obscureAll); put("ss", secureScreen)
        put("hap", haptics); put("ets", enterToSend); put("aic", archiveInComposer); put("fr", flippyReactions); put("jtd", jumpToDate)
        put("sbd", showBypassDnd); put("alm", autoLoadMedia); put("icon", icon)
        put("lang", lang); put("swr", swipeRight); put("swl", swipeLeft); put("avs", avatarSize); put("div", dividers); put("nb", netBadges)
        put("bt", bubbleTails); put("mfs", msgFontSize); put("cam2", cameraButton); put("lp", linkPreviews); put("qr2", quickReply)
        put("sst", sendStyle); put("sd", senderDots); put("ts", timeSeparators); put("swrp", swipeReply); put("cll", collapseLines); put("laf", longAsFile); put("igua", igUserAgent); put("stg", saveToGallery); put("kmd", keepMediaDays)
        put("bga", bgAnim); put("bgs", bgSpeed.toDouble()); put("hv2", 1); put("htn", holeTint); put("hsz", holeSize.toDouble()); put("wdm", wallDim.toDouble()); put("bal", bubbleAlpha.toDouble()); put("blk", bubbleLook); put("bmo", bubbleMotion); put("bgl", bgLight.toDouble()); put("wfo", wifiOnly); put("aar", autoArchive); put("aam", autoArchiveMin); put("nv", netVis); put("bbd", bubbleBorder); put("ncl", nativeColors); put("wpi", wallpaperImage); put("gst", groupStyle); put("gpl2", groupPalette); put("amg", autoMerge); put("fvr", favRows); put("adp", autoPhotos); put("adv", autoVideos); put("ada", autoAudio); put("cnf2", customNotif); put("pdt", popDetailed); put("nrg", netRing); put("stk", photoStack); put("emj", quickEmojis); put("swp", swipePages); put("agr", autoGroups); put("rwr", rowRight); put("fvu", favUp); put("fvd", favDown); put("kpl", keepPlace); put("fbr", folderBar); put("wsv", webSaver); put("mnh", menuHidden); put("sec", secondChat); put("mna", mentionAlways); put("ifh", infoHidden); put("spo", spaceOrder); put("sph", spaceHidden); put("aib", aiBubbles); put("fhs", feedHideSeen); put("fnm", feedNsfwMix); put("ibr", inboxRings); put("bph", bigPhoto); put("nbd", netBadge)
    }

    companion object {
        fun from(o: JSONObject): Settings {
            val d = Settings()
            return Settings(
                o.optInt("themeMode", d.themeMode), o.optBoolean("amoled", d.amoled), o.optBoolean("dyn", d.dynamicColor), o.optLong("accent", d.accent).let { if (it == 0xFF4B6BFF) 0xFFFFFFFF else it },
                o.optLong("bo", d.bubbleOut), o.optLong("bi", d.bubbleIn), o.optLong("bot", d.bubbleOutText), o.optLong("bit", d.bubbleInText), o.optInt("br", d.bubbleRadius),
                o.optLong("wp", 0), o.optDouble("fs", 1.0).toFloat(), o.optBoolean("compact"), o.optBoolean("fav", true), o.optBoolean("uo"),
                o.optBoolean("n", true), o.optBoolean("np", true), o.optString("kw"), o.optBoolean("noisy"), o.optBoolean("dnd"),
                o.optBoolean("bg", true), o.optInt("si", 3),
                o.optBoolean("al"), o.optInt("alt", 120), o.optBoolean("cl", true), o.optBoolean("inc"), o.optBoolean("oa"), o.optBoolean("ss"),
                o.optBoolean("hap", true), o.optBoolean("ets"), o.optBoolean("aic"), o.optBoolean("fr", true), o.optBoolean("jtd", true),
                o.optBoolean("sbd"), o.optBoolean("alm", true), o.optString("icon", "Default"),
                o.optInt("lang", 0), o.optString("swr", "archive"), o.optString("swl", "mute"), o.optInt("avs", 46).let { if (it == 60 || it == 52) 46 else it }, o.optBoolean("div", true), o.optBoolean("nb", true),
                o.optBoolean("bt"), o.optInt("mfs", 15).let { if (it == 18 || it == 16) 15 else it }, o.optBoolean("cam2", false), o.optBoolean("lp", true), o.optBoolean("qr2", false),
                o.optInt("sst", 0), o.optBoolean("sd", true), o.optBoolean("ts", true), o.optBoolean("swrp", true), o.optInt("cll", 5), o.optBoolean("laf", true), o.optString("igua"),
                o.optBoolean("stg"), o.optInt("kmd"), o.optBoolean("adp", true), o.optBoolean("adv", true), o.optBoolean("ada", true), o.optBoolean("psn"), o.optInt("lkm", 1), o.optBoolean("lkb"), o.optBoolean("bub", true), o.optBoolean("irp2", true), o.optInt("bga", 0),
                o.optBoolean("wfo"), o.optInt("aar"), o.optInt("aam"), o.optString("nv"), o.optBoolean("bbd"), o.optBoolean("ncl"), o.optString("wpi"), o.optInt("gst"), o.optInt("gpl2", o.optInt("gpl").takeIf { it > 0 } ?: d.groupPalette), o.optBoolean("amg"), o.optInt("fvr"), o.optBoolean("cnf2"), o.optBoolean("pdt"), o.optBoolean("nrg"), o.optBoolean("stk", true), o.optString("emj").ifBlank { d.quickEmojis }, o.optBoolean("swp"), o.optBoolean("agr"), o.optString("rwr", d.rowRight), o.optString("fvu", d.favUp), o.optString("fvd", d.favDown), o.optBoolean("kpl"), o.optBoolean("fbr"), o.optBoolean("wsv", true), o.optBoolean("fhs", true), o.optBoolean("fnm", true), o.optString("mnh", d.menuHidden), o.optBoolean("sec"), o.optBoolean("mna", true), o.optString("ifh", d.infoHidden), o.optString("spo"), o.optString("sph", d.spaceHidden), o.optBoolean("aib"), o.optBoolean("ibr", true), o.optBoolean("bph", true), o.optBoolean("nbd", true), bgSpeed = o.optDouble("bgs", 1.0).toFloat(), holeTint = (if (o.has("hv2")) o.optLong("htn", 0xFFFDF1DF).let { if (it == 0xFFF9DAAC) 0xFFFDF1DF else it } else 0xFFFDF1DF), holeSize = (if (o.has("hv2")) o.optDouble("hsz", 0.675).toFloat() else 0.675f), wallDim = o.optDouble("wdm", 0.0).toFloat(), bubbleAlpha = o.optDouble("bal", 1.0).toFloat(), bubbleLook = o.optInt("blk"), bubbleMotion = o.optInt("bmo"), bgLight = o.optDouble("bgl", 0.65).toFloat()
            )
        }
    }
}

object Prefs {
    private lateinit var ctx: Context
    private val _s = MutableStateFlow(Settings())
    val s: StateFlow<Settings> get() = _s
    val v: Settings get() = _s.value

    fun init(c: Context) {
        ctx = c
        val sp = c.getSharedPreferences("booper", 0)
        val raw = sp.getString("settings", null)
        val read = raw == null || runCatching { _s.value = Settings.from(JSONObject(raw)) }.isSuccess
        // once: no folder chips above the inbox, and a swipe archives (right) or mutes (left)
        if (read && !sp.getBoolean("inboxPlain", false)) {
            if (raw != null) _s.value = _s.value.copy(folderBar = false, swipePages = false, swipeRight = "archive", swipeLeft = "mute")
            sp.edit().putBoolean("inboxPlain", true).putString("settings", _s.value.toJson().toString()).apply()
        }
        // once: a swipe changes the page only for who switches it on again
        if (read && !sp.getBoolean("pagesStay", false)) {
            _s.value = _s.value.copy(swipePages = false)
            sp.edit().putBoolean("pagesStay", true).putString("settings", _s.value.toJson().toString()).apply()
        }
        // once: "Remind me" and "Snooze" leave the long-press menu
        if (read && !sp.getBoolean("menuShort", false)) {
            _s.value = _s.value.copy(menuHidden = (_s.value.menuHidden.split(',').filter { it.isNotBlank() } + listOf("remind", "snooze")).distinct().joinToString(","))
            sp.edit().putBoolean("menuShort", true).putString("settings", _s.value.toJson().toString()).apply()
        }
        // once: the lock asks after a minute away (and after a restart of the phone)
        if (read && !sp.getBoolean("lockMinute", false)) {
            if (raw != null) _s.value = _s.value.copy(lockMode = 1, appLockTimeoutSec = 60)
            sp.edit().putBoolean("lockMinute", true).putString("settings", _s.value.toJson().toString()).apply()
        }
    }

    fun update(f: (Settings) -> Settings) {
        val old = _s.value
        _s.value = f(_s.value)
        val n = _s.value
        if (old.autoPhotos != n.autoPhotos || old.autoVideos != n.autoVideos || old.autoAudio != n.autoAudio || old.wifiOnly != n.wifiOnly || old.autoGroups != n.autoGroups) app.booper.engine.Native.applyAutoDownload()
        ctx.getSharedPreferences("booper", 0).edit().putString("settings", _s.value.toJson().toString()).apply()
    }

    fun import(json: String) = update { Settings.from(JSONObject(json)) }
}
