package app.booper.engine

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import app.booper.ui.isStoryChat
import android.content.Intent
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import app.booper.R
import app.booper.ui.L
import app.booper.data.Account
import app.booper.data.glyph
import app.booper.data.Network
import app.booper.data.tile
import app.booper.data.Chat
import app.booper.data.Message
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.service.ActionReceiver
import app.booper.ui.MainActivity
import app.booper.ui.QuickReplyActivity
import app.booper.ui.BubbleActivity
import java.util.Locale

object Notifier {
    private lateinit var app: Context
    private var tts: TextToSpeech? = null
    const val CH_MSG = "messages2"
    const val CH_KEY = "keywords"
    const val CH_SYNC = "sync"
    const val CH_REM = "reminders"

    fun init(c: Context) {
        app = c.applicationContext
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_MSG, L("Messages"), NotificationManager.IMPORTANCE_HIGH).apply {
            if (Build.VERSION.SDK_INT >= 29) setAllowBubbles(true)
            setSound(android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION), android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        })
        nm.createNotificationChannel(NotificationChannel(CH_KEY, L("Keywords / Important"), NotificationManager.IMPORTANCE_HIGH).apply { setBypassDnd(true); if (Build.VERSION.SDK_INT >= 29) setAllowBubbles(true) })
        nm.createNotificationChannel(NotificationChannel(CH_REM, L("Reminders"), NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_SYNC, L("Background connection"), NotificationManager.IMPORTANCE_MIN))
    }

    private fun canPost() = Prefs.v.notifications && NotificationManagerCompat.from(app).areNotificationsEnabled()

    /** Called with every chat-list snapshot: unread counter going up == new message. */
    fun diff(acc: Account, prev: Map<String, Chat>, now: List<Chat>) {
        for (c in now) {
            val p = prev[c.id]
            val newer = (p == null && c.unread > 0) || (p != null && c.unread > p.unread) ||
                (p != null && c.unread > 0 && c.preview != p.preview)
            if (newer) message(acc, c)
        }
    }

    /** Native core: one notification per incoming message. */
    fun native(acc: Account, key: String, m: Message) {
        val c = Store.chat(key) ?: Chat(acc.id, key.substringAfter('|'), m.sender.ifBlank { acc.network.title })
        // plain words, no emoji: notification text can't carry icons
        val kind = if (m.viewOnce) L("View-once message")
            else if (m.media.isNotEmpty()) when (m.media[0].type) { "audio" -> L("Voice message"); "video" -> L("Video"); "sticker" -> L("Sticker"); "file" -> L("Document") + ": " + m.media[0].dur.substringBefore('|'); else -> L("Photo") } else ""
        val body = if (m.viewOnce || m.text.isBlank()) kind else if (kind.isNotBlank() && m.media[0].type != "file") "$kind: ${m.text}" else m.text
        if (m.sender.isNotBlank()) synchronized(lastSender) { lastSender[key] = m.sender }
        val md = if (m.viewOnce) null else m.media.firstOrNull { it.type == "image" || it.type == "video" || it.type == "sticker" }
        val preview = c.copy(preview = if (m.sender.isNotBlank()) "${m.sender}: $body" else body)
        if (md == null || !Prefs.v.notifPreview) { message(acc, preview); return }
        // wait briefly for the media download so the notification can show the picture
        Thread {
            var f: java.io.File? = null
            // the notification shows the real picture: fetch the full photo when only the small preview is on the phone
            if (md.type == "image" && Engine.isPreviewOnly(md.src)) Native.downloadMedia(key, md.src)
            repeat(48) { if (f == null || (md.type == "image" && Engine.isPreviewOnly(md.src))) {
                f = Engine.mediaFile(md.src)?.takeIf { it.length() > 0 && !md.src.endsWith(".webm") }
                if (f == null || (md.type == "image" && Engine.isPreviewOnly(md.src))) Thread.sleep(250)
            } }
            message(acc, preview, f)
        }.start()
    }

    private val lastSender = HashMap<String, String>()
    private val recentWeb = HashMap<String, Long>()
    fun fromWeb(acc: Account, title: String, body: String, tag: String) {
        // Web notifications are used only when the list diff can't see the chat (e.g. list not rendered).
        val chat = Store.chats.value[acc.id]?.firstOrNull { it.title == title }
        if (chat != null) return
        val k = "$title|$body"; val t = System.currentTimeMillis()
        if ((recentWeb[k] ?: 0) > t - 5000) return
        recentWeb[k] = t
        message(acc, Chat(acc.id, "web:" + title, title, body))
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** Builds off the main thread so avatar files/URLs can be loaded before posting. */
    private fun message(acc: Account, c: Chat, image: java.io.File? = null) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) worker.execute { runCatching { post(acc, c, image) } }
        else runCatching { post(acc, c, image) }
    }

    private fun post(acc: Account, c: Chat, image: java.io.File? = null) {
        val m = Store.meta(c.key)
        if (Engine.visibleChat == c.key) return
        if (m.muted || c.mutedRemote || m.hidden || m.lowPriority || isStoryChat(c.id)) return
        if (m.snoozeUntil > System.currentTimeMillis()) return
        if (!canPost()) return
        val s = Prefs.v
        val kws = s.keywords.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val hit = kws.any { c.preview.contains(it, true) || c.title.contains(it, true) }
        val body = when {
            m.locked || s.obscureAll || m.obscure -> L("New message")
            !s.notifPreview -> L("New message")
            else -> c.preview
        }
        val id = c.key.hashCode()
        val target = if (Prefs.v.quickReply) QuickReplyActivity::class.java else MainActivity::class.java
        val open = PendingIntent.getActivity(app, id, Intent(app, target).putExtra("chat", c.key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val replyPi = PendingIntent.getBroadcast(app, id, Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.REPLY).putExtra("chat", c.key),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val quickPi = PendingIntent.getActivity(app, id + 3, Intent(app, QuickReplyActivity::class.java).putExtra("chat", c.key)
            .setData(android.net.Uri.parse("booper://reply/" + android.net.Uri.encode(c.key)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val readPi = PendingIntent.getBroadcast(app, id + 1, Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.READ).putExtra("chat", c.key),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val hidden = m.locked
        val chatTitle = if (hidden) acc.network.title else Store.meta(c.key).nick.ifBlank { Contacts.name(Store.chat(c.key)?.title?.takeIf { it.isNotBlank() } ?: c.title) }
        val known = synchronized(lastSender) { lastSender[c.key] }?.takeIf { c.group && c.preview.startsWith("$it: ") }
        val senderName = Contacts.name(known ?: c.preview.substringBefore(": ", "")).takeIf { c.group && it.isNotBlank() && it.length < 60 } ?: chatTitle
        val text = Contacts.preview(body).let { b -> if (senderName != chatTitle && b.startsWith("$senderName: ")) b.removePrefix("$senderName: ") else b }
        // Chat photo when there is one, otherwise an AMOLED circle with the first letter.
        val photo = if (hidden) null else avatarBitmap(Engine.avatarOverride(c.key) ?: c.avatar ?: Store.chat(c.key)?.avatar)
        val plain = photo ?: initialsBitmap(if (hidden) acc.network.title else chatTitle)
        // with a conversation shortcut Android puts the app badge on the avatar itself: then ours would be a second one
        val convo = ((Prefs.v.bubbles && m.bubble != 2) || m.bubble == 1) && Build.VERSION.SDK_INT >= 30
        val avatar = if (convo) plain else withNetBadge(plain, acc.network)
        // In groups the message author gets their own letter avatar; the group photo stays on the conversation.
        val senderIcon = if (c.group && senderName != chatTitle) (Native.senderAvatars[senderName]?.let { avatarBitmap(it) } ?: initialsBitmap(senderName)) else avatar
        val person = androidx.core.app.Person.Builder().setName(senderName).setKey(c.key + senderName).setImportant(true)
            .setIcon(androidx.core.graphics.drawable.IconCompat.createWithBitmap(senderIcon)).build()
        val me = androidx.core.app.Person.Builder().setName(acc.name).build()
        val msg = NotificationCompat.MessagingStyle.Message(text.ifBlank { L("Photo") }, System.currentTimeMillis(), person)
        if (image != null && !hidden && !(s.obscureAll || m.obscure)) runCatching {
            // stickers (webp, often animated) don't show in many notification shades: send a PNG of the first frame
            val img = if (image.name.endsWith(".webp")) java.io.File(image.parentFile, image.name + ".notif.png").also { png ->
                if (!png.exists()) android.graphics.BitmapFactory.decodeFile(image.absolutePath)?.let { b -> png.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
            }.takeIf { it.exists() } ?: image else image
            val uri = androidx.core.content.FileProvider.getUriForFile(app, "app.booper.files", img)
            app.grantUriPermission("com.android.systemui", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            msg.setData(if (img.name.endsWith(".png")) "image/png" else if (img.name.endsWith(".webp")) "image/webp" else "image/jpeg", uri)
        }
        val style = NotificationCompat.MessagingStyle(me).setConversationTitle(if (c.group) chatTitle else null).setGroupConversation(c.group)
        if (!hidden) runCatching {
            val old = app.getSystemService(NotificationManager::class.java).activeNotifications.firstOrNull { it.id == id }?.notification
                ?.let { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it) }
            old?.messages?.takeLast(6)?.forEach { style.addMessage(it) }
        }
        style.addMessage(msg)
        // bubbles take their picture from the shortcut: plain photo, no badge cut off by the circle
        shortcut(c.key, chatTitle, plain)
        val nb = NotificationCompat.Builder(app, if (hit || (s.bypassDnd && s.showBypassDnd)) CH_KEY else CH_MSG)
            .setSmallIcon(acc.network.glyph.takeIf { it != 0 } ?: R.drawable.ic_notify)
            .setContentTitle(chatTitle)
            .setContentText(body)
            .setSubText(acc.name)
            .setStyle(style)
            .apply {
                // a shortcut makes Android overlay the Booper app icon on the avatar; only attach one when bubbles need it
                if (((Prefs.v.bubbles && m.bubble != 2) || m.bubble == 1) && Build.VERSION.SDK_INT >= 30) setShortcutId(c.key)
                if (((Prefs.v.bubbles && m.bubble != 2) || m.bubble == 1) && Build.VERSION.SDK_INT >= 30) runCatching {
                    val bi = PendingIntent.getActivity(app, id + 2, Intent(app, BubbleActivity::class.java).putExtra("chat", c.key).putExtra("bubble", true)
                        .setData(android.net.Uri.parse("booper://bubble/" + android.net.Uri.encode(c.key))), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    val icon = plain.let { androidx.core.graphics.drawable.IconCompat.createWithAdaptiveBitmap(padded(it)) }
                        ?: androidx.core.graphics.drawable.IconCompat.createWithResource(app, R.drawable.ic_notify)
                    setBubbleMetadata(NotificationCompat.BubbleMetadata.Builder(bi, icon).setDesiredHeight(640).setAutoExpandBubble(false).setSuppressNotification(false).build())
                }
            }
            .apply { avatar?.let { setLargeIcon(it) } }
            .setColor(0xFF000000.toInt())
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setGroup(acc.id)
            .addAction(if (s.inlineReply) NotificationCompat.Action.Builder(0, L("Reply"), replyPi)
                .addRemoteInput(RemoteInput.Builder("reply").setLabel(L("Message")).build()).setAllowGeneratedReplies(true)
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).build()
                else NotificationCompat.Action.Builder(0, L("Reply"), quickPi).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                    .setShowsUserInterface(true).build())
            .addAction(0, L("Mark read"), readPi)
        synchronized(threads) { threads[c.key] = nb to style }
        val n = nb.build()
        runCatching { NotificationManagerCompat.from(app).notify(id, n) }
        if (s.noisyMode && !m.locked) main.post { speak("${c.title}: ${if (s.obscureAll || m.obscure) L("new message") else c.preview}") }
    }

    /** Adaptive icons only show the middle 72/108 of the picture; pad so the whole round photo fits. */
    private fun padded(b: android.graphics.Bitmap): android.graphics.Bitmap = runCatching {
        val size = (b.width * 108f / 72f).toInt()
        val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(out).apply { drawColor(android.graphics.Color.BLACK); drawBitmap(b, (size - b.width) / 2f, (size - b.height) / 2f, null) }
        out
    }.getOrDefault(b)

    private val avatarCache = HashMap<String, android.graphics.Bitmap?>()
    /** Circular avatar for conversation-style notifications (file or https). */
    /** Network logo tile drawn in the avatar's bottom-right corner, like Beeper. */
    private fun withNetBadge(base: android.graphics.Bitmap, n: Network): android.graphics.Bitmap = runCatching {
        val res = n.tile.takeIf { it != 0 } ?: return base
        val tile = android.graphics.BitmapFactory.decodeResource(app.resources, res) ?: return base
        val out = base.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
        val cv = android.graphics.Canvas(out)
        // bottom-left: Android draws the app's own badge on the bottom-right corner and would cover it
        val d = out.width * 0.42f; val x = 0f; val y = out.height - d
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color = android.graphics.Color.BLACK; cv.drawCircle(x + d / 2, y + d / 2, d / 2 + 3f, p)
        val clip = android.graphics.Path().apply { addCircle(x + d / 2, y + d / 2, d / 2, android.graphics.Path.Direction.CW) }
        cv.save(); cv.clipPath(clip)
        cv.drawBitmap(tile, null, android.graphics.RectF(x, y, x + d, y + d), p)
        cv.restore()
        out
    }.getOrDefault(base)

    private fun avatarBitmap(src: String?): android.graphics.Bitmap? {
        if (src.isNullOrBlank()) return null
        synchronized(avatarCache) { avatarCache[src] }?.let { return it }
        val bmp = runCatching {
            val f = Engine.mediaFile(src)
            val raw = if (f != null) android.graphics.BitmapFactory.decodeFile(f.absolutePath)
            else if (src.startsWith("http")) (java.net.URL(src).openConnection().apply { connectTimeout = 4000; readTimeout = 4000 }).getInputStream().use { android.graphics.BitmapFactory.decodeStream(it) }
            else if (src.startsWith("data:")) android.util.Base64.decode(src.substringAfter(','), android.util.Base64.DEFAULT).let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
            else null
            raw?.let { circle(it) }
        }.getOrNull()
        if (bmp != null) synchronized(avatarCache) { if (avatarCache.size > 300) avatarCache.clear(); avatarCache[src] = bmp }
        return bmp
    }
    /** AMOLED black circle with white initials, used when a chat has no photo. */
    private fun initialsBitmap(title: String): android.graphics.Bitmap {
        val size = 192
        val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(out)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color = android.graphics.Color.BLACK; cv.drawCircle(size / 2f, size / 2f, size / 2f, p)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0x55FFFFFF; cv.drawCircle(size / 2f, size / 2f, size / 2f - 2f, p)
        val cp = title.codePoints().toArray().firstOrNull { Character.isLetterOrDigit(it) }
        // names made only of emoji show their first emoji instead of a question mark
        val firstGlyph = run { val bi = java.text.BreakIterator.getCharacterInstance(); bi.setText(title.trim()); val e = bi.next(); if (e > 0) title.trim().substring(0, e) else "" }
        val ini = cp?.let { String(Character.toChars(it)).uppercase(Locale.getDefault()) } ?: firstGlyph.ifBlank { "?" }
        p.style = android.graphics.Paint.Style.FILL; p.color = android.graphics.Color.WHITE; p.textAlign = android.graphics.Paint.Align.CENTER
        p.textSize = size * 0.46f; p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        cv.drawText(ini, size / 2f, size / 2f - (p.ascent() + p.descent()) / 2f, p)
        return out
    }
    private fun circle(b: android.graphics.Bitmap): android.graphics.Bitmap {
        val size = minOf(b.width, b.height, 256)
        val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(out)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        cv.drawCircle(size / 2f, size / 2f, size / 2f, p)
        p.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
        cv.drawBitmap(b, null, android.graphics.Rect(0, 0, size, size), p)
        return out
    }
    /** Long-lived conversation shortcut so Android shows the message in the "Conversations" section. */
    private fun shortcut(key: String, title: String, avatar: android.graphics.Bitmap?) = runCatching {
        val intent = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("chat", key)
        val sc = androidx.core.content.pm.ShortcutInfoCompat.Builder(app, key).setShortLabel(title).setLongLabel(title).setLongLived(true).setIntent(intent)
            .setLocusId(androidx.core.content.LocusIdCompat(key))
            .setIcon(avatar?.let { androidx.core.graphics.drawable.IconCompat.createWithBitmap(it) } ?: androidx.core.graphics.drawable.IconCompat.createWithResource(app, R.drawable.ic_notify))
            .setPerson(androidx.core.app.Person.Builder().setName(title).setKey(key).setImportant(true).apply { avatar?.let { setIcon(androidx.core.graphics.drawable.IconCompat.createWithBitmap(it)) } }.build()).build()
        androidx.core.content.pm.ShortcutManagerCompat.pushDynamicShortcut(app, sc)
    }

    /** After an inline reply: keep the notification and show the sent message in the thread. */
    private val threads = HashMap<String, Pair<NotificationCompat.Builder, NotificationCompat.MessagingStyle>>()
    fun replied(key: String, text: String) = runCatching {
        val (b, st) = synchronized(threads) { threads[key] } ?: return@runCatching
        st.addMessage(text, System.currentTimeMillis(), null as androidx.core.app.Person?)
        b.setStyle(st).setOnlyAlertOnce(true)
        NotificationManagerCompat.from(app).notify(key.hashCode(), b.build())
    }

    fun cancel(key: String) = NotificationManagerCompat.from(app).cancel(key.hashCode())

    fun speak(text: String) {
        val t = tts
        if (t == null) {
            var created: TextToSpeech? = null
            created = TextToSpeech(app) { st -> if (st == TextToSpeech.SUCCESS) { created?.language = Locale.getDefault(); created?.speak(text, TextToSpeech.QUEUE_ADD, null, "b") } }
            tts = created
        } else t.speak(text, TextToSpeech.QUEUE_ADD, null, "b")
    }

    fun reminder(key: String, title: String) {
        if (!canPost()) return
        val open = PendingIntent.getActivity(app, key.hashCode() + 7, Intent(app, MainActivity::class.java).putExtra("chat", key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(app, CH_REM).setSmallIcon(R.drawable.ic_notify).setContentTitle(L("Reminder") + ": $title")
            .setContentText(L("Get back to this chat")).setAutoCancel(true).setContentIntent(open).build()
        runCatching { NotificationManagerCompat.from(app).notify(key.hashCode() + 7, n) }
    }

    // ---------- alarms (reminders, snooze end, send later)
    fun alarm(at: Long, action: String, extra: String, reqCode: Int) {
        val am = app.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(app, reqCode, Intent(app, ActionReceiver::class.java).setAction(action).putExtra("x", extra),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
}
