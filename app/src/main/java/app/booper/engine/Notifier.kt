package app.booper.engine

import app.booper.ui.MailStore
import app.booper.ui.CallActivity
import app.booper.ui.shortText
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
import app.booper.data.Extra
import app.booper.data.Account
import app.booper.data.glyph
import app.booper.data.Network
import app.booper.data.tile
import app.booper.data.Chat
import app.booper.data.Message
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.ui.aiSites
import app.booper.data.Kind
import app.booper.service.ActionReceiver
import app.booper.ui.MainActivity
import app.booper.ui.QuickReplyActivity
import app.booper.ui.BubbleActivity
import java.util.Locale

object Notifier {
    private lateinit var app: Context
    private var tts: TextToSpeech? = null
    // The sound lives in the channel, and a channel keeps the sound it was created with: every sound choice gets its own channel ids.
    private fun soundPref(): String = (if (::app.isInitialized) app else Engine.appContext()).getSharedPreferences("booper", 0).getString("notifSound", "") ?: ""
    private fun tag() = if (soundPref().isEmpty()) "b" else Integer.toHexString(soundPref().hashCode())
    val CH_MSG: String get() = "msg_" + tag()
    val CH_KEY: String get() = "key_" + tag()
    val CH_REM: String get() = "rem_" + tag()
    const val CH_SYNC = "sync"
    /** Calls ring by themselves only when WhatsApp, which would ring anyway, is not on this phone. */
    const val CH_RING = "call_ring"
    const val CH_CALL = "call_shake"
    const val CH_TALK = "call_now"
    const val CH_MAIL = "mail"
    const val CH_GIT = "github"
    const val CH_GIT_QUIET = "github_quiet"
    const val CH_ONLINE = "online"

    /** "" Booper's own sound, "default" system default, "none" silent, anything else a sound picked on the device. */
    fun soundUri(p: String = soundPref()): android.net.Uri? = when (p) {
        "", "booper" -> android.net.Uri.parse("android.resource://" + app.packageName + "/" + R.raw.booper_push)
        "none" -> null
        "default" -> android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        else -> android.net.Uri.parse(p)
    }
    fun setSound(c: Context, pref: String) {
        c.applicationContext.getSharedPreferences("booper", 0).edit().putString("notifSound", pref).apply()
        init(c)
    }
    fun soundLabel(pref: String): String = when (pref) {
        "", "booper" -> "Booper"; "none" -> L("Silent"); "default" -> L("System default")
        else -> runCatching { android.media.RingtoneManager.getRingtone(app, android.net.Uri.parse(pref)).getTitle(app) }.getOrNull() ?: L("Custom")
    }
    fun currentSound() = soundPref()

    fun init(c: Context) {
        app = c.applicationContext
        val nm = app.getSystemService(NotificationManager::class.java)
        val keep = setOf(CH_MSG, CH_KEY, CH_REM, CH_SYNC, CH_RING, CH_CALL, CH_TALK, CH_MAIL, CH_ONLINE, CH_UP)
        nm.notificationChannels.filter { it.id !in keep && !it.id.startsWith("chat_") }.forEach { runCatching { nm.deleteNotificationChannel(it.id) } }
        val snd = soundUri()
        val attrs = android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        nm.createNotificationChannel(NotificationChannel(CH_MSG, L("Messages"), NotificationManager.IMPORTANCE_HIGH).apply {
            if (Build.VERSION.SDK_INT >= 29) setAllowBubbles(true)
            setSound(snd, attrs)
        })
        nm.createNotificationChannel(NotificationChannel(CH_KEY, L("Keywords / Important"), NotificationManager.IMPORTANCE_HIGH).apply { setBypassDnd(true); setSound(snd, attrs); if (Build.VERSION.SDK_INT >= 29) setAllowBubbles(true) })
        nm.createNotificationChannel(NotificationChannel(CH_REM, L("Reminders"), NotificationManager.IMPORTANCE_HIGH).apply { setSound(snd, attrs) })
        nm.createNotificationChannel(NotificationChannel(CH_GIT, "GitHub", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_GIT_QUIET, "GitHub · " + L("Quiet"), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_MAIL, L("New mail"), NotificationManager.IMPORTANCE_HIGH).apply { setSound(snd, attrs) })
        nm.createNotificationChannel(NotificationChannel(CH_ONLINE, L("Someone comes online"), NotificationManager.IMPORTANCE_HIGH).apply { setSound(snd, attrs) })
        nm.createNotificationChannel(NotificationChannel(CH_RING, L("Incoming calls"), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE),
                android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true); vibrationPattern = longArrayOf(0, 800, 700, 800)
        })
        nm.createNotificationChannel(NotificationChannel(CH_CALL, L("Incoming calls (WhatsApp rings itself)"), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(true); vibrationPattern = longArrayOf(0, 800, 700, 800, 700, 800) })
        nm.createNotificationChannel(NotificationChannel(CH_LIVE, L("Assistants at work"), NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) })
        nm.createNotificationChannel(NotificationChannel(CH_UP, L("Uploads"), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_TALK, L("Running call"), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_SYNC, L("Background connection"), NotificationManager.IMPORTANCE_MIN))
    }

    // ---- own sound and vibration of one chat: Android keeps both in the channel, so such a chat has its own
    private fun own(key: String) = "chat_" + Integer.toHexString(Store.linked(key).min().hashCode()) + "_"
    private fun dropChannel(key: String) {
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.notificationChannels.filter { it.id.startsWith(own(key)) }.forEach { nm.deleteNotificationChannel(it.id) }
    }
    /** The channel messages of this chat are posted in; made new when its sound or vibration changed. */
    fun channel(key: String): String {
        val m = Store.linked(key).map { Store.meta(it) }.firstOrNull { it.sound.isNotEmpty() || it.vibrate != 0 } ?: return CH_MSG
        val id = own(key) + Integer.toHexString((m.sound + "|" + m.vibrate + "|" + if (m.sound.isEmpty()) soundPref() else "").hashCode())
        val nm = app.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(id) != null) return id
        dropChannel(key)
        val name = if (m.locked) L("Locked chat") else m.nick.ifBlank { Contacts.name(Store.chat(key)?.title.orEmpty()) }.ifBlank { L("Chat") }
        nm.createNotificationChannel(NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
            if (Build.VERSION.SDK_INT >= 29) setAllowBubbles(true)
            setSound(if (m.sound.isEmpty()) soundUri() else soundUri(m.sound), android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            when (m.vibrate) {
                1 -> { enableVibration(true); vibrationPattern = longArrayOf(0, 120) }
                2 -> { enableVibration(true); vibrationPattern = longArrayOf(0, 900) }
                3 -> { enableVibration(true); vibrationPattern = longArrayOf(0, 160, 130, 160, 130, 160) }
                4 -> enableVibration(false)
                5 -> { enableVibration(true); vibrationPattern = longArrayOf(0, 90, 90, 220, 600, 90, 90, 220) }
                6 -> { enableVibration(true); vibrationPattern = longArrayOf(0, 90, 90, 90, 90, 90, 200, 260, 90, 260, 90, 260, 200, 90, 90, 90, 90, 90) }
                7 -> { enableVibration(true); vibrationPattern = longArrayOf(0, 600, 150, 100) }
            }
        })
        return id
    }
    /** A chat went into the hidden vault: nothing of it stays in the shade, the share menu or the system settings. */
    fun forget(key: String) { runCatching {
        cancel(key); dropChannel(key)
        androidx.core.content.pm.ShortcutManagerCompat.removeLongLivedShortcuts(app, listOf(key))
    } }

    private val toldOnline = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** A person with "tell me when online" just came online; at most once in ten minutes. */
    fun online(acc: Account, key: String) {
        val m = Store.meta(key); val now = System.currentTimeMillis()
        if (!canPost() || m.hidden || m.lowPriority || Engine.looking(key) || now - (toldOnline[key] ?: 0L) < 10 * 60_000L) return
        toldOnline[key] = now
        worker.execute { runCatching {
            val c = Store.chat(key)
            val plain = m.locked || Prefs.v.obscureAll
            val name = if (plain) L("Locked chat") else m.nick.ifBlank { Contacts.name(c?.title.orEmpty()) }
            val id = ("online_$key").hashCode()
            val open = PendingIntent.getActivity(app, id, Intent(app, MainActivity::class.java).putExtra("chat", key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            NotificationManagerCompat.from(app).notify(id, NotificationCompat.Builder(app, CH_ONLINE).setSmallIcon(acc.network.glyph.takeIf { it != 0 && Prefs.v.netBadge } ?: R.drawable.ic_notify)
                .setContentTitle(name).setContentText(L("is online now")).setSubText(acc.network.title).setAutoCancel(true).setTimeoutAfter(30 * 60_000L).setContentIntent(open)
                .apply { if (!plain) setLargeIcon(avatarBitmap(Engine.avatarOverride(key) ?: c?.avatar) ?: initialsBitmap(name)) }.build())
        } }
    }

    /** Why nothing pops up, as far as an app can see it: 0 it should, 1 notifications are off, 2 the channel was turned down. */
    fun popProblem(): Int = runCatching {
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) 1
        else if ((app.getSystemService(NotificationManager::class.java).getNotificationChannel(CH_MSG)?.importance ?: 4) < NotificationManager.IMPORTANCE_HIGH) 2 else 0
    }.getOrDefault(0)

    private fun canPost() = Prefs.v.notifications && NotificationManagerCompat.from(app).areNotificationsEnabled()

    private fun whatsApp(): Intent? = listOf("com.whatsapp", "com.whatsapp.w4b").firstNotNullOfOrNull { p -> app.packageManager.getLaunchIntentForPackage(p) }
    private fun callId(id: String) = ("call_$id").hashCode()

    /** Someone is calling on WhatsApp. With [here] the call can be taken in Booper itself, group calls only in WhatsApp. */
    fun call(acc: Account, key: String, id: String, who: String, video: Boolean, group: Boolean, here: Boolean) {
        if (!canPost()) return
        val m = Store.meta(key)
        if (m.muted || m.hidden || m.lowPriority || Store.chat(key)?.mutedRemote == true) return
        val secret = m.locked || Prefs.v.obscureAll
        if (here) Voip.incoming(acc.id, key, id, if (secret) L("Incoming call") else m.nick.ifBlank { Contacts.name(who) }.ifBlank { Store.chat(key)?.title.orEmpty() },
            if (secret) null else Engine.avatarOverride(key) ?: Store.chat(key)?.avatar, video)
        worker.execute { runCatching {
            val name = if (m.locked || Prefs.v.obscureAll) L("Incoming call") else m.nick.ifBlank { Contacts.name(who) }.ifBlank { Store.chat(key)?.title.orEmpty() }
            val wa = whatsApp()
            // another call may be running already
            val take = here && Voip.now.value?.id == id
            fun screen(answer: Boolean) = PendingIntent.getActivity(app, callId(id) + if (answer) 2 else 1, Intent(app, CallActivity::class.java).putExtra("answer", answer).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val open = if (take) screen(false) else PendingIntent.getActivity(app, callId(id), wa ?: Intent(app, MainActivity::class.java).putExtra("chat", key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val no = PendingIntent.getBroadcast(app, callId(id), Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.DECLINE).putExtra("x", id).putExtra("acc", acc.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val face = avatarBitmap(Engine.avatarOverride(key) ?: Store.chat(key)?.avatar) ?: initialsBitmap(name)
            val b = NotificationCompat.Builder(app, if (wa == null) CH_RING else CH_CALL)
                .setSmallIcon(acc.network.glyph.takeIf { it != 0 && Prefs.v.netBadge } ?: R.drawable.ic_notify)
                .setContentTitle(name).setLargeIcon(face)
                .setContentText((if (video) L("Incoming video call") else L("Incoming voice call")) + if (wa == null && !take) " · " + L("Answer it on your phone") else "")
                .setSubText(if (group) L("Group call") else null)
                .setCategory(NotificationCompat.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_MAX)
                .setOngoing(true).setTimeoutAfter(75_000).setContentIntent(open)
                .addAction(0, L("Decline"), no)
            if (take) { b.addAction(0, L("Answer"), screen(true)); b.setFullScreenIntent(open, true) }
            else if (wa != null) b.addAction(0, L("Open WhatsApp"), open)
            val n = b.build()
            // a ringtone goes on until the call ends
            n.flags = n.flags or android.app.Notification.FLAG_INSISTENT
            NotificationManagerCompat.from(app).notify(callId(id), n)
        } }
    }
    fun callEnd(id: String) = worker.execute { runCatching { NotificationManagerCompat.from(app).cancel(callId(id)) } }

    private fun humanId(id: String) = "human_$id".hashCode()
    /** A site wants to see a person before it hands out messages: the tap opens its page. */
    fun human(acc: Account) {
        if (!canPost()) return
        val n = humanId(acc.id)
        val open = PendingIntent.getActivity(app, n, Intent(app, MainActivity::class.java).putExtra("human", acc.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching { NotificationManagerCompat.from(app).notify(n, NotificationCompat.Builder(app, CH_REM).setSmallIcon(acc.network.glyph.takeIf { it != 0 && Prefs.v.netBadge } ?: R.drawable.ic_notify).setColor(0xFF000000.toInt())
            .setContentTitle(L("%s wants to see that you are a person").format(acc.network.title)).setContentText(L("Until then no messages come. Tap to pass its check."))
            .setAutoCancel(true).setContentIntent(open).build()) }
    }
    fun humanGone(id: String) { runCatching { NotificationManagerCompat.from(app).cancel(humanId(id)) } }

    /** A new mail; [uid] is its number in the inbox, 0 when it can only be opened on the mail page. */
    fun mail(id: String, from: String, subject: String, text: String, uid: Long, date: Long, account: String = "") {
        if (GitWatch.doubles(from, subject)) return
        if (!canPost() || !firstTime(id, "$from|$subject|${text.take(80)}|$date")) return
        val n = ("mail_$id").hashCode()
        val open = PendingIntent.getActivity(app, n, Intent(app, MainActivity::class.java).putExtra("mail", true).putExtra("mailAcc", account).putExtra("uid", uid).putExtra("from", from).putExtra("subject", subject).putExtra("date", date)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val show = Prefs.v.notifPreview && !Prefs.v.obscureAll
        val box = MailStore.account(account)
        val mark = if (box == null || box.page >= 0 || "gmail" in box.imap) R.drawable.ic_net_gmail else R.drawable.ic_net_mail
        val b = NotificationCompat.Builder(app, CH_MAIL).setSmallIcon(mark).setColor(0xFF000000.toInt())
            .setContentTitle(if (show) from.ifBlank { L("New mail") } else L("New mail")).setContentText(if (show) subject else null).setSubText(L("Mail"))
            .setCategory(NotificationCompat.CATEGORY_EMAIL).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(open)
        if (show) b.setLargeIcon(initialsBitmap(from)).setStyle(NotificationCompat.BigTextStyle().bigText(if (text.isBlank()) subject else subject + "\n" + text.replace(Regex("\\s+"), " ").take(140)))
        if (date > 0) b.setWhen(date)
        // a mail of an app-password account is answered right here; one from the mail page is answered on the page
        if (uid > 0) b.addAction(NotificationCompat.Action.Builder(0, L("Reply"), PendingIntent.getBroadcast(app, n, Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.MAIL_REPLY)
            .putExtra("mailAcc", account).putExtra("uid", uid).putExtra("subject", subject).putExtra("mailAcc", account), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .addRemoteInput(RemoteInput.Builder("reply").setLabel(L("Reply")).build()).setAllowGeneratedReplies(false).build())
        else b.addAction(0, L("Reply"), open)
        if (uid > 0) b.addAction(0, L("Mark as read"), PendingIntent.getBroadcast(app, n, Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.MAIL_READ).putExtra("mailAcc", account).putExtra("uid", uid), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        runCatching { NotificationManagerCompat.from(app).notify(n, b.build()) }
    }
    /** The same mail rings once, however many times the server lists it. */
    @Synchronized private fun firstTime(id: String, what: String): Boolean {
        val sp = app.getSharedPreferences("mailRung", 0)
        val seen = sp.getString("k", "").orEmpty().split('\n')
        val keys = listOf(id, "#" + what.hashCode())
        if (keys.any { it in seen }) return false
        sp.edit().putString("k", (seen + keys).takeLast(400).joinToString("\n")).apply()
        return true
    }
    /** Something new on GitHub; [no] is the number of an issue or pull request. */
    fun git(id: String, repo: String, title: String, type: String, no: Int, quiet: Boolean = false, run: Long = 0) {
        if (!canPost()) return
        val n = ("git_$id").hashCode()
        val tab = when (type) { "Release" -> "releases"; "CheckSuite" -> "builds"; else -> "code" }
        val open = PendingIntent.getActivity(app, n, Intent(app, MainActivity::class.java).putExtra("gitRepo", repo).putExtra("gitTab", tab)
            .putExtra("gitNo", if (type == "Issue" || type == "PullRequest") no else 0).putExtra("gitRun", run)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val show = Prefs.v.notifPreview && !Prefs.v.obscureAll
        val kind = when (type) { "Release" -> L("Release"); "Issue" -> "Issue"; "PullRequest" -> "Pull request"; "CheckSuite" -> L("Build"); else -> "GitHub" }
        val b = NotificationCompat.Builder(app, if (quiet) CH_GIT_QUIET else CH_GIT).setSmallIcon(R.drawable.ic_net_github).setColor(0xFF000000.toInt())
            .setContentTitle(if (show) repo else "GitHub").setContentText(if (show) "$kind: $title" else kind)
            .setAutoCancel(true).setContentIntent(open)
        if (show) b.setStyle(NotificationCompat.BigTextStyle().bigText("$kind: $title"))
        runCatching { NotificationManagerCompat.from(app).notify(n, b.build()) }
    }
    private fun talkId(repo: String, no: Int) = "gittalk_${repo.lowercase()}#$no".hashCode()
    /** What was said under each issue since its notification came up. */
    private val gitSaid = java.util.concurrent.ConcurrentHashMap<Int, List<String>>()
    fun gitGone(repo: String, no: Int) { val n = talkId(repo, no); gitSaid.remove(n); runCatching { NotificationManagerCompat.from(app).cancel(n) } }
    /** An issue or an answer below it, with its first words; answered right in the notification. [silent]: only the text changes. */
    fun gitTalk(user: String, repo: String, no: Int, title: String, pull: Boolean, by: String, text: String, quiet: Boolean, silent: Boolean = false) {
        if (!canPost()) return
        val n = talkId(repo, no)
        val open = PendingIntent.getActivity(app, n, Intent(app, MainActivity::class.java).putExtra("gitRepo", repo).putExtra("gitNo", no)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val show = Prefs.v.notifPreview && !Prefs.v.obscureAll
        val kind = if (pull) "Pull request" else "Issue"
        val said = (gitSaid[n].orEmpty() + (by + ": " + text.ifBlank { L("No text") })).takeLast(4); gitSaid[n] = said
        val b = NotificationCompat.Builder(app, if (quiet) CH_GIT_QUIET else CH_GIT).setSmallIcon(R.drawable.ic_net_github).setColor(0xFF000000.toInt())
            .setContentTitle(if (show) title else "GitHub").setContentText(if (show) said.last() else kind).setAutoCancel(true).setContentIntent(open).setSilent(silent)
        if (show) b.setSubText("$repo #$no").setStyle(NotificationCompat.BigTextStyle().bigText(said.joinToString("\n") { if (it.length > 220) it.take(220) + "…" else it }))
        val i = Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.GIT_REPLY).putExtra("user", user).putExtra("repo", repo).putExtra("no", no).putExtra("title", title).putExtra("pull", pull).putExtra("quiet", quiet)
        b.addAction(NotificationCompat.Action.Builder(0, L("Reply"), PendingIntent.getBroadcast(app, n, i, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .addRemoteInput(RemoteInput.Builder("reply").setLabel(L("Reply")).build()).setAllowGeneratedReplies(false).build())
        runCatching { NotificationManagerCompat.from(app).notify(n, b.build()) }
    }
    fun mailGone(id: String) { runCatching { NotificationManagerCompat.from(app).cancel(("mail_$id").hashCode()) } }

    /** Round picture of a chat, small enough for the home screen widget. */
    fun face(key: String, avatar: String?, name: String): android.graphics.Bitmap =
        android.graphics.Bitmap.createScaledBitmap(avatarBitmap(Engine.avatarOverride(key) ?: avatar) ?: initialsBitmap(name), 112, 112, true)

    /** A new version of Booper is out. */
    fun update(tag: String) {
        if (!canPost()) return
        val open = PendingIntent.getActivity(app, 77, Intent(app, MainActivity::class.java).putExtra("update", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            NotificationManagerCompat.from(app).notify(77, NotificationCompat.Builder(app, CH_REM).setSmallIcon(R.drawable.ic_notify).setContentTitle(L("New version of Booper") + " " + tag)
                .setContentText(L("Tap to download and install")).setAutoCancel(true).setContentIntent(open).build())
        }
    }

    /** Called with every chat-list snapshot: unread counter going up == new message. */
    fun diff(acc: Account, prev: Map<String, Chat>, now: List<Chat>) {
        for (c in now) {
            val p = prev[c.id]
            val newer = (p == null && c.unread > 0) || (p != null && c.unread > p.unread) ||
                (p != null && c.unread > 0 && c.preview != p.preview)
            if (newer) { if (p != null) AutoArchive.onIncoming(c.key); message(acc, c.copy(unread = Store.unreadOf(c.key, c.unread, 0L))) }
        }
    }

    private val everyone = Regex("""(^|\s)@(all|everyone|here|herkes)(?![\p{L}\p{N}_])""", RegexOption.IGNORE_CASE)
    private fun calledOut(text: String) = Prefs.v.mentionAlways && everyone.containsMatchIn(text)
    /** I am named in a group (or everyone is): rings although the group is muted or in Low Priority, if that is switched on. */
    fun named(key: String, m: Message): Boolean = Prefs.v.mentionAlways && !m.out && (m.mention || calledOut(m.text)) && Store.chat(key)?.group == true

    /** Native core: one notification per incoming message. */
    fun native(acc: Account, key: String, m: Message) {
        val named = named(key, m)
        val c = Store.chat(key) ?: run {
            val id = key.substringAfter('|'); val dg = id.substringBefore('@').filter { it.isDigit() }.takeLast(10)
            // same person under another id form (phone number vs. LID): reuse the stored chat for its name and picture
            Store.chats.value[acc.id]?.firstOrNull { x -> dg.length >= 10 && x.id.substringBefore('@').filter { it.isDigit() }.takeLast(10) == dg }?.copy(id = id)
                ?: Chat(acc.id, id, m.sender.ifBlank { Contacts.name(id.substringBefore('@')).takeUnless { Contacts.isLid(it) || it == id.substringBefore('@') && it.all { ch -> ch.isDigit() } } ?: "" }.ifBlank { Contacts.fmt(id.substringBefore('@')) })
        }
        val body = if (m.viewOnce) L("View-once message") else shortText(m.text).ifBlank { if (m.media.isNotEmpty()) when (m.media[0].type) { "audio" -> L("Voice message"); "video" -> L("Video"); "sticker" -> L("Sticker"); "file" -> L("File") + ": " + m.media[0].dur.substringBefore('|').ifBlank { "file" }; else -> L("Photo") } else "" }
        val md = if (m.viewOnce) null else m.media.firstOrNull { it.type == "image" || it.type == "video" || it.type == "sticker" }
        val preview = c.copy(preview = if (m.sender.isNotBlank()) "${m.sender}: $body" else body)
        // group members' pictures are fetched when their message arrives: give that a moment too
        val face = c.group && m.sender.isNotBlank() && Native.senderAvatars[m.sender] == null
        if ((md == null || !Prefs.v.notifPreview) && !face) { message(acc, preview, named = named, at = m.ts); return }
        // wait briefly for the media download so the notification can show the picture
        val was = Store.readUntil(key)
        // opened and read while the picture was loading: nothing to announce any more
        fun read() = Store.readUntil(key).let { it > was && it >= m.ts }
        Thread {
            if (face) for (i in 0 until 8) { if (Native.senderAvatars[m.sender] != null) break; Thread.sleep(250) }
            if (md == null || !Prefs.v.notifPreview) { if (!read()) message(acc, preview, named = named, at = m.ts); return@Thread }
            // WhatsApp first stores a tiny blurry preview under the final name: give the real picture time to replace it
            // (groups keep the preview: the real picture is only loaded with a tap)
            val tap = Engine.tapToLoad(key)
            val wanted = if (md.type == "image" && !tap) minOf(if (md.w > 0) md.w else 640, 640) * 3 / 4 else 0
            fun width(f: java.io.File) = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true; android.graphics.BitmapFactory.decodeFile(f.absolutePath, this) }.outWidth
            // a waiting picture is still read in the notification: a clear copy is fetched for it, on mobile data too unless only Wi-Fi is allowed
            val clear = tap && md.type == "image" && (Native.freeNet() || !Prefs.v.wifiOnly)
            if (clear) Native.sharpen(key, md.src)
            var f: java.io.File? = null
            for (i in 0 until if (clear) 32 else if (tap) 8 else 40) {
                if (clear) { f = Engine.sharp(md.src); if (f != null) break }
                f = Engine.mediaFile(md.src)?.takeIf { it.length() > 0 }
                if (f != null && !clear && width(f) >= wanted) break
                // not fetched by itself (auto download off): ask for it, unless only Wi-Fi is allowed
                if (i == 6 && !tap && md.type == "image" && !Prefs.v.wifiOnly) Native.downloadMedia(key, md.src)
                Thread.sleep(250)
            }
            if (!read()) message(acc, preview, f, named, m.ts)
        }.start()
    }

    /** An assistant finished its answer while nobody was looking at it. [id]: the chat's address, as in the inbox. */
    fun answer(acc: Account, id: String, title: String, text: String) {
        val key = acc.id + "|" + id
        val plain = text.replace(Regex("(?m)^\\s*#+\\s*|\\*\\*|`+"), "").replace(Regex("\\s*\\n\\s*"), "\n").trim().take(500)
        val c = Store.chat(key) ?: Chat(acc.id, id, title.ifBlank { acc.network.title.substringBefore(" ·") })
        message(acc, c.copy(title = title.ifBlank { c.title }, preview = plain.ifBlank { L("The answer is ready") }))
    }

    private const val CH_UP = "uploads"
    const val CH_LIVE = "ailive"
    private fun up(accId: String) = NotificationCompat.Builder(app, CH_UP).setSmallIcon(R.drawable.ic_notify).setOnlyAlertOnce(true)
        .setContentIntent(app.packageManager.getLaunchIntentForPackage(app.packageName)?.let { PendingIntent.getActivity(app, ("up" + accId).hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) })
    /** Files on their way into a notebook. */
    fun uploading(accId: String, files: List<String>, progress: Float, name: String) { runCatching {
        NotificationManagerCompat.from(app).notify("up|$accId", 1, up(accId).setContentTitle(if (progress >= 1f && name != "Claude") L("Uploaded, Google is reading them…") else L("Uploading files…")).setContentText(name.ifBlank { "Gemini Notebook" } + " · " + files.joinToString(", "))
            .setProgress(100, (progress.coerceIn(0f, 1f) * 100).toInt(), progress < 0f || progress >= 1f).setOngoing(true).build())
    } }
    fun uploadGone(accId: String) { runCatching { NotificationManagerCompat.from(app).cancel("up|$accId", 1) } }
    fun uploaded(accId: String, files: List<String>, ok: Boolean, name: String, seen: Boolean) { runCatching {
        val nm = NotificationManagerCompat.from(app)
        nm.cancel("up|$accId", 1)
        if (ok && !seen) nm.notify("up|$accId", 2, up(accId).setContentTitle(L("Files uploaded")).setContentText(name.ifBlank { "Gemini Notebook" } + " · " + files.joinToString(", ")).setAutoCancel(true).build())
    } }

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
    private fun message(acc: Account, c: Chat, image: java.io.File? = null, named: Boolean = false, at: Long = 0) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) worker.execute { runCatching { post(acc, c, image, named, at) } }
        else runCatching { post(acc, c, image, named, at) }
    }

    private fun post(acc: Account, c: Chat, image: java.io.File? = null, named: Boolean = false, at: Long = 0) {
        val m = Store.meta(c.key)
        if (Engine.looking(c.key)) return
        // a conversation with an assistant has a screen of its own
        if (Engine.front.value > 0 && (acc.network == Network.CLAUDE_WEB && ClaudeApp.of(acc.id).onScreen(c.id) || PageAi.has(acc.network) && PageAi.of(acc.id).onScreen(c.id))) return
        if (m.hidden || isStoryChat(c.id)) return
        val urgent = Store.linked(c.key).any { k -> Extra.text("urgent_$k").split(',').map { it.trim() }.any { it.isNotEmpty() && c.preview.contains(it, true) } }
        // a web page only gives the text of the list: "@all" in it counts
        if (!(urgent || named || (c.group && calledOut(c.preview)))) {
            // muted or Low Priority under any of the ids of the same person (phone number / hidden id, merged chats) counts
            if ((c.mutedRemote && !m.mentions) || Store.linked(c.key).any { Store.meta(it).let { x -> x.muted || x.lowPriority } || (!m.mentions && Store.chat(it)?.mutedRemote == true) }) return
        }
        if (m.snoozeUntil > System.currentTimeMillis()) return
        if (!canPost()) return
        val s = Prefs.v
        val kws = s.keywords.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val hit = urgent || kws.any { c.preview.contains(it, true) || c.title.contains(it, true) }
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
        val chatTitle = Store.meta(c.key).nick.ifBlank { Contacts.name(Store.chat(c.key)?.title?.takeIf { it.isNotBlank() } ?: c.title) }
        val senderName = Contacts.name(c.preview.substringBefore(": ", "")).takeIf { c.group && it.isNotBlank() && it.length < 40 } ?: chatTitle
        val text = Contacts.preview(body).let { b -> if (senderName != chatTitle && b.startsWith("$senderName: ")) b.removePrefix("$senderName: ") else b }
        // Chat photo when there is one, otherwise an AMOLED circle with the first letter.
        val photo = avatarBitmap(Engine.avatarOverride(c.key) ?: c.avatar ?: Store.chat(c.key)?.avatar)
        // an assistant without a picture shows its own mark
        val ai = photo == null && acc.network in setOf(Network.CLAUDE, Network.CLAUDE_WEB, Network.CHATGPT, Network.CHATGPT_WEB, Network.GEMINI, Network.GEMINI_WEB, Network.ANTIGRAVITY, Network.JULES, Network.OPENCODE)
        val avatar = photo ?: if (ai) markBitmap(acc.network.glyph) else initialsBitmap(chatTitle)
        val canBubble = Build.VERSION.SDK_INT >= 30 && ((s.bubbles && m.bubble != 2 && !s.customNotif) || m.bubble == 1)
        val custom = s.customNotif && !canBubble
        // In groups the message author gets their own letter avatar; the group photo stays on the conversation.
        val badged = pictured(avatar, pair = custom)
        val single = if (custom) avatar else badged
        val senderIcon = if (c.group && senderName != chatTitle)
            avatarBitmap(Native.senderAvatars[senderName] ?: Native.senderAvatars[c.preview.substringBefore(": ", "")]) ?: initialsBitmap(senderName)
            else single
        val person = androidx.core.app.Person.Builder().setName(senderName).setKey(c.key + senderName).setImportant(true)
            .setIcon(androidx.core.graphics.drawable.IconCompat.createWithBitmap(senderIcon)).build()
        val me = androidx.core.app.Person.Builder().setName(acc.name).build()
        // Android shows the words beside a bubble only when they differ from the last ones: the same words twice, or
        // "New message" for a chat that is not to be read, get a mark nobody sees
        val before = if (canBubble) runCatching { app.getSystemService(NotificationManager::class.java).activeNotifications.firstOrNull { it.id == id }?.notification?.extras?.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString() }.getOrNull() else null
        // when it was written, not when it came: a late one says so
        val sent = at.takeIf { it > 1_000_000_000_000L }?.coerceAtMost(System.currentTimeMillis()) ?: System.currentTimeMillis()
        val said = text.ifBlank { L("Photo") }
        val mark = if (before != null && (before == said || before == body)) "\u200B" else ""
        val msg = NotificationCompat.MessagingStyle.Message(said + mark, sent, person)
        if (image != null && !hidden && !(s.obscureAll || m.obscure)) runCatching {
            // stickers (webp, often animated) don't show in many notification shades: send a PNG of the first frame
            val img = if (image.name.endsWith(".webp")) java.io.File(image.parentFile, image.name + ".notif.png").also { png ->
                if (!png.exists()) android.graphics.BitmapFactory.decodeFile(image.absolutePath)?.let { b -> png.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
            }.takeIf { it.exists() } ?: image else image
            val uri = androidx.core.content.FileProvider.getUriForFile(app, "app.booper.files", img)
            app.grantUriPermission("com.android.systemui", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            msg.setData(if (img.name.endsWith(".png")) "image/png" else if (img.name.endsWith(".webp")) "image/webp" else "image/jpeg", uri)
        }
        // a bubble lives only on a conversation: with the large picture in its place Android closed it. There the picture goes
        // along inside the conversation.
        val large = if (s.bigPhoto && !custom && !canBubble && !hidden && !(s.obscureAll || m.obscure) && image != null && !image.name.endsWith(".webp"))
            picture(image, 1080)?.takeIf { maxOf(it.width, it.height) >= 400 } else null
        val style = NotificationCompat.MessagingStyle(me).setConversationTitle(if (c.group) chatTitle else null).setGroupConversation(c.group)
        if (!hidden) runCatching {
            val old = app.getSystemService(NotificationManager::class.java).activeNotifications.firstOrNull { it.id == id }?.notification
                ?.let { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it) ?: synchronized(threads) { threads[c.key]?.second } }
            old?.messages?.takeLast(6)?.forEach { style.addMessage(it) }
        }
        style.addMessage(msg)
        shortcut(c.key, chatTitle, single)
        fun make(own: Boolean): NotificationCompat.Builder {
        val nb = NotificationCompat.Builder(app, if (hit || (s.bypassDnd && s.showBypassDnd)) CH_KEY else channel(c.key))
            .setSmallIcon(acc.network.glyph.takeIf { it != 0 && s.netBadge } ?: R.drawable.ic_notify)
            .setContentTitle(chatTitle)
            .setContentText(body + mark)
            .setWhen(sent).setShowWhen(true)
            .apply {
                if (own) return@apply
                if (large != null) setStyle(NotificationCompat.BigPictureStyle().bigPicture(large).setBigContentTitle(chatTitle)
                    .setSummaryText(if (c.group && senderName != chatTitle) "$senderName: ${text.ifBlank { L("Photo") }}" else text.ifBlank { L("Photo") }))
                else setStyle(style)
                // the shortcut makes this a conversation notification: large picture, one face per sender, bubble button
                setShortcutId(c.key)
                if (canBubble && Build.VERSION.SDK_INT >= 30) runCatching {
                    val bi = PendingIntent.getActivity(app, id + 2, Intent(app, BubbleActivity::class.java).putExtra("chat", c.key).putExtra("bubble", true)
                        .setData(android.net.Uri.parse("booper://bubble/" + android.net.Uri.encode(c.key))), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    // the bubble itself shows the plain picture, no network logo on it
                    val icon = androidx.core.graphics.drawable.IconCompat.createWithBitmap(avatar)
                    setBubbleMetadata(NotificationCompat.BubbleMetadata.Builder(bi, icon).setDesiredHeight(640).setAutoExpandBubble(false).setSuppressNotification(false).build())
                }
            }
            .apply { if (!own) setLargeIcon(single) }
            .apply {
                if (!own) return@apply
                val line = (if (c.group && senderName != chatTitle) "$senderName: " else "") + text.ifBlank { L("Photo") }
                val lines = synchronized(history) {
                    if (app.getSystemService(NotificationManager::class.java).activeNotifications.none { it.id == id }) history.remove(c.key)
                    history.getOrPut(c.key) { mutableListOf() }.also { if (!hidden) { it.add(line); while (it.size > 7) it.removeAt(0) } }.toList()
                }
                val picture = if (image != null && !hidden && !(s.obscureAll || m.obscure)) picture(image, 1080)?.let { wide(it) } else null
                val thumb = if (picture != null) picture(image!!, 320) else null
                val count = if (hidden) 0 else maxOf(c.unread, lines.size)
                fun views(layout: Int, body2: CharSequence) = android.widget.RemoteViews(app.packageName, layout).apply {
                    setImageViewBitmap(R.id.n_avatar, badged)
                    setTextViewText(R.id.n_title, chatTitle)
                    setTextViewText(R.id.n_text, body2)
                    if (count > 1) { setTextViewText(R.id.n_count, if (count > 99) "99+" else count.toString()); setViewVisibility(R.id.n_count, android.view.View.VISIBLE) }
                }
                val last = bold(if (hidden) body else lines.lastOrNull() ?: body, c.group)
                setStyle(NotificationCompat.DecoratedCustomViewStyle())
                // closed and popping up it is one row, like a compact Android notification; opening it shows the large view
                fun row() = android.widget.RemoteViews(app.packageName, R.layout.notif_line).apply {
                    setImageViewBitmap(R.id.n_avatar, badged)
                    setTextViewText(R.id.n_text, oneLine(chatTitle, last))
                    if (thumb != null) { setImageViewBitmap(R.id.n_thumb, thumb); setViewVisibility(R.id.n_thumb, android.view.View.VISIBLE) }
                }
                setCustomContentView(row())
                setCustomHeadsUpContentView(row())
                val full = bold(if (hidden) body else lines.joinToString("\n").ifBlank { body }, c.group)
                setCustomBigContentView(views(R.layout.notif_big, full).apply {
                    // with a picture the text makes room
                    if (picture != null) { setImageViewBitmap(R.id.n_picture, picture); setViewVisibility(R.id.n_picture, android.view.View.VISIBLE); setInt(R.id.n_text, "setMaxLines", 1) }
                })
            }
            .setColor(0xFF000000.toInt())
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setGroup(acc.id)
        // Android gives a notification three buttons: emojis and words (a tap on either shows three to choose from) and Reply
        marks().firstOrNull()?.let { nb.addAction(NotificationCompat.Action.Builder(0, it, pickPi(c.key, "emoji")).setShowsUserInterface(false).build()) }
        words().firstOrNull()?.let { nb.addAction(NotificationCompat.Action.Builder(0, it + "…", pickPi(c.key, "words")).setShowsUserInterface(false).build()) }
        val input = RemoteInput.Builder("reply").setLabel(L("Message")).build()
        nb.addAction(if (s.inlineReply) NotificationCompat.Action.Builder(0, L("Reply"), replyPi)
            .addRemoteInput(input).setAllowGeneratedReplies(false)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).build()
            else NotificationCompat.Action.Builder(0, L("Reply"), quickPi).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                .setShowsUserInterface(true).build())
        nb.setAllowSystemGeneratedContextualActions(false)
        if (Extra.flag("hideOnLock")) {
            nb.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            nb.setPublicVersion(NotificationCompat.Builder(app, CH_MSG).setSmallIcon(R.drawable.ic_notify).setContentTitle("Booper").setContentText(L("New message")).build())
        }
        return nb
        }
        val nb = make(custom)
        synchronized(threads) { threads[c.key] = nb to style }
        // Samsung's brief style draws its own pop-up and may leave out one whose layout the app made. So an ordinary message
        // goes first, and Booper's layout takes its place in the shade, without a sound, once the pop-up is over.
        val first = if (custom && !s.popDetailed) make(false) else nb
        runCatching { NotificationManagerCompat.from(app).notify(id, first.build()) }
        Popup.show(chatTitle, if (hidden || s.obscureAll || m.obscure || !s.notifPreview) L("New message") else Contacts.preview(c.preview), single, open)
        if (first !== nb) main.postDelayed({
            if (synchronized(threads) { threads[c.key]?.first } === nb) worker.execute { runCatching {
                if (app.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == id }) NotificationManagerCompat.from(app).notify(id, nb.setOnlyAlertOnce(true).setSilent(true).build())
            } }
        }, 7000)
        if (CarMode.on) CarMode.incoming(c.key, chatTitle, if (m.locked || s.obscureAll || m.obscure) L("New message") else c.preview)
        else if (s.noisyMode && !m.locked) main.post { speak("${c.title}: ${if (s.obscureAll || m.obscure) L("new message") else c.preview}") }
    }

    /**
     * The chat picture as it is: no network mark is drawn into it. Only in Booper's own layout, where Android
     * hangs no app badge on the picture, is Booper's drawn in its corner.
     */
    private fun pictured(avatar: android.graphics.Bitmap, pair: Boolean = false): android.graphics.Bitmap {
        if (!pair) return avatar
        val size = 192
        val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(out)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
        cv.drawBitmap(avatar, null, android.graphics.Rect(0, 0, size, size), p)
        androidx.core.content.ContextCompat.getDrawable(app, R.drawable.ic_notify)?.let { badge(cv, p, size - 22f - BADGE, R.drawable.ic_notify, it) }
        return out
    }
    private val BADGE = 58f
    /** One black disc with a mark in its middle, in the lower part of the 192 px picture. */
    private fun badge(cv: android.graphics.Canvas, p: android.graphics.Paint, left: Float, res: Int, logo: android.graphics.drawable.Drawable) {
        val w = BADGE; val bottom = 170f; val top = bottom - w
        val shape = android.graphics.Path().apply { addOval(android.graphics.RectF(left, top, left + w, bottom), android.graphics.Path.Direction.CW) }
        p.style = android.graphics.Paint.Style.FILL; p.color = android.graphics.Color.BLACK; cv.drawPath(shape, p)
        // the mark itself, without the empty margin of its file
        val m = markBounds(res, logo)
        val k = 36f / maxOf(m.height(), m.width())
        cv.save(); cv.clipPath(shape)
        cv.translate(left + w / 2 - m.centerX() * k, top + w / 2 - m.centerY() * k); cv.scale(k, k)
        logo.setBounds(0, 0, MARK, MARK); logo.draw(cv)
        cv.restore()
        if (Prefs.v.netRing) {
            p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 3f; p.color = android.graphics.Color.WHITE
            cv.drawOval(android.graphics.RectF(left + 1.5f, top + 1.5f, left + w - 1.5f, bottom - 1.5f), p)
        }
    }
    /** The rounded square the launcher cuts app icons into. */
    private fun squircle(r: android.graphics.RectF) = android.graphics.Path().apply {
        fun part(v: Double) = Math.signum(v) * Math.pow(Math.abs(v), 2 / 2.7)
        for (i in 0 until 120) {
            val t = i * Math.PI / 60
            val x = r.centerX() + (r.width() / 2 * part(Math.cos(t))).toFloat(); val y = r.centerY() + (r.height() / 2 * part(Math.sin(t))).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    private const val MARK = 160
    private val markCache = java.util.concurrent.ConcurrentHashMap<Int, android.graphics.RectF>()
    /** Where the white mark sits inside a network tile drawn at [MARK] pixels. */
    private fun markBounds(tile: Int, logo: android.graphics.drawable.Drawable): android.graphics.RectF = markCache.getOrPut(tile) {
        val b = android.graphics.Bitmap.createBitmap(MARK, MARK, android.graphics.Bitmap.Config.ARGB_8888)
        logo.setBounds(0, 0, MARK, MARK); logo.draw(android.graphics.Canvas(b))
        val px = IntArray(MARK * MARK); b.getPixels(px, 0, MARK, 0, 0, MARK, MARK); b.recycle()
        var l = MARK; var t = MARK; var r = -1; var d = -1
        for (i in px.indices) {
            val c = px[i]
            if (android.graphics.Color.alpha(c) > 128 && maxOf(android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c)) > 110) {
                val x = i % MARK; val y = i / MARK
                if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > d) d = y
            }
        }
        if (r - l < 20 || d - t < 20) android.graphics.RectF(MARK * 0.2f, MARK * 0.2f, MARK * 0.8f, MARK * 0.8f)
        else android.graphics.RectF(l.toFloat(), t.toFloat(), r + 1f, d + 1f)
    }
    /** "Name  message" with the name in bold, for the one-row notification. */
    private fun oneLine(title: String, message: CharSequence): CharSequence =
        android.text.SpannableStringBuilder(title).apply { setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, length, 0); append("  "); append(message) }
    /** Sender names in bold: every "name: text" line in groups, and the own replies. */
    private fun bold(text: String, group: Boolean): CharSequence {
        val out = android.text.SpannableString(text)
        var at = 0
        for (line in text.split('\n')) {
            val colon = line.indexOf(": ")
            if (colon in 1..39 && (group || line.startsWith(L("You") + ": ")))
                out.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, at + colon + 1, 0)
            at += line.length + 1
        }
        return out
    }

    private val avatarCache = HashMap<String, android.graphics.Bitmap?>()
    /** Circular avatar for conversation-style notifications (file or https). */
    /** Lines shown so far in each custom notification. */
    private val history = HashMap<String, MutableList<String>>()
    /** A tall picture would stand as a narrow strip: its middle, a little towards the top, fills the whole width. */
    private fun wide(b: android.graphics.Bitmap): android.graphics.Bitmap {
        val h = (b.width / 1.5f).toInt()
        return if (h < 1 || b.height <= h) b else android.graphics.Bitmap.createBitmap(b, 0, (b.height - h) * 2 / 5, b.width, h)
    }
    /** The picture file decoded to at most [max] pixels on its longer side. */
    private fun picture(f: java.io.File, max: Int): android.graphics.Bitmap? = runCatching {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.absolutePath, o)
        var ss = 1; while (maxOf(o.outWidth, o.outHeight) / (ss * 2) >= max) ss *= 2
        val b = android.graphics.BitmapFactory.decodeFile(f.absolutePath, android.graphics.BitmapFactory.Options().apply { inSampleSize = ss })
        val k = max.toFloat() / maxOf(b.width, b.height)
        if (k < 1f) android.graphics.Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) else b
    }.getOrNull()

    private fun avatarBitmap(src: String?): android.graphics.Bitmap? {
        if (src.isNullOrBlank()) return null
        // a picture that was changed keeps its name: the file's time tells them apart
        val at = src + "@" + (Engine.mediaFile(src)?.lastModified() ?: 0L)
        synchronized(avatarCache) { avatarCache[at] }?.let { return it }
        val bmp = runCatching {
            val f = Engine.mediaFile(src)?.let { if (src.startsWith("av:") && Engine.isClip(it)) Engine.still(it) else it }
            val raw = if (f != null) picture(f, 256)
            else if (src.startsWith("http")) (java.net.URL(src).openConnection().apply { connectTimeout = 4000; readTimeout = 4000 }).getInputStream().use { android.graphics.BitmapFactory.decodeStream(it) }
            else if (src.startsWith("data:")) android.util.Base64.decode(src.substringAfter(','), android.util.Base64.DEFAULT).let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
            else null
            raw?.let { circle(it) }
        }.getOrNull()
        if (bmp != null) synchronized(avatarCache) { if (avatarCache.size > 80) avatarCache.clear(); avatarCache[at] = bmp }
        return bmp
    }
    /** AMOLED black circle with a white mark in its middle. */
    private fun markBitmap(res: Int): android.graphics.Bitmap {
        val size = 192
        val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(out)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color = android.graphics.Color.BLACK; cv.drawCircle(size / 2f, size / 2f, size / 2f, p)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0x55FFFFFF; cv.drawCircle(size / 2f, size / 2f, size / 2f - 2f, p)
        androidx.core.content.ContextCompat.getDrawable(app, res)?.let { it.setBounds(44, 44, size - 44, size - 44); it.draw(cv) }
        return out
    }
    /** AMOLED black circle with white initials, used when a chat has no photo. */
    private fun initialsBitmap(title: String): android.graphics.Bitmap {
        val size = 192
        if (Faces.style > 0) return circle(Faces.bitmap(Faces.of(title), size)).also { b ->
            // the thin ring keeps a black figure apart from a black notification
            android.graphics.Canvas(b).drawCircle(size / 2f, size / 2f, size / 2f - 2f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 3f; color = 0x55FFFFFF })
        }
        val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(out)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color = android.graphics.Color.BLACK; cv.drawCircle(size / 2f, size / 2f, size / 2f, p)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0x55FFFFFF; cv.drawCircle(size / 2f, size / 2f, size / 2f - 2f, p)
        val cp = title.codePoints().toArray().firstOrNull { Character.isLetterOrDigit(it) }
        val ini = cp?.let { String(Character.toChars(it)).uppercase(Locale.getDefault()) } ?: "?"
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
        val sc = androidx.core.content.pm.ShortcutInfoCompat.Builder(app, key).setShortLabel(title.take(25)).setLongLived(true).setIntent(intent)
            .setLocusId(androidx.core.content.LocusIdCompat(key))
            .setCategories(if (assistant(key) || Store.meta(key).let { it.locked || it.lowPriority }) emptySet() else setOf("app.booper.category.SHARE"))
            .setIcon(avatar?.let { androidx.core.graphics.drawable.IconCompat.createWithBitmap(it) } ?: androidx.core.graphics.drawable.IconCompat.createWithResource(app, R.drawable.ic_notify))
            .setPerson(androidx.core.app.Person.Builder().setName(title).setKey(key).setImportant(true).apply { avatar?.let { setIcon(androidx.core.graphics.drawable.IconCompat.createWithBitmap(it)) } }.build()).build()
        androidx.core.content.pm.ShortcutManagerCompat.pushDynamicShortcut(app, sc)
    }

    private fun assistant(key: String) = Store.account(key.substringBefore('|'))?.network?.let { it.kind == Kind.AI || it in aiSites } == true
    /** Puts the latest chats (inbox and archive) into Android's share menu; locked and hidden ones stay out. */
    fun publishShare() = worker.execute {
        runCatching {
            // Android keeps the pictures of conversations it was given once; earlier versions drew a network mark into them
            val sp = app.getSharedPreferences("booper", 0)
            if (!sp.getBoolean("shortcutsClean", false)) {
                val flags = androidx.core.content.pm.ShortcutManagerCompat.FLAG_MATCH_CACHED or androidx.core.content.pm.ShortcutManagerCompat.FLAG_MATCH_DYNAMIC
                val old = androidx.core.content.pm.ShortcutManagerCompat.getShortcuts(app, flags).map { it.id }.filterNot { it.startsWith("home_") }
                if (old.isNotEmpty()) androidx.core.content.pm.ShortcutManagerCompat.removeLongLivedShortcuts(app, old)
                sp.edit().putBoolean("shortcutsClean", true).apply()
            }
            val enabled = Store.accounts.value.filter { it.enabled }.associateBy { it.id }
            // ones offered earlier that may not be any more
            val gone = androidx.core.content.pm.ShortcutManagerCompat.getDynamicShortcuts(app).map { it.id }
                .filter { id -> assistant(id) || Store.meta(id).let { it.locked || it.hidden || it.lowPriority } }
            if (gone.isNotEmpty()) androidx.core.content.pm.ShortcutManagerCompat.removeDynamicShortcuts(app, gone)
            Store.chats.value.filterKeys { it in enabled }.values.flatten()
                .filter { c -> !isStoryChat(c.id) && !assistant(c.key) && Store.meta(c.key).let { !it.locked && !it.hidden && !it.lowPriority } }
                .sortedByDescending { it.order }.distinctBy { Store.meta(it.key).link.ifBlank { it.key } }.take(8)
                // the most recent one is pushed last, so it ranks first
                .asReversed().forEach { c ->
                    val title = Store.meta(c.key).nick.ifBlank { Contacts.name(c.title) }
                    val avatar = avatarBitmap(Engine.avatarOverride(c.key) ?: c.avatar) ?: initialsBitmap(title)
                    shortcut(c.key, title, avatar)
                }
        }
    }

    /** After an inline reply: keep the notification and show the sent message in the thread. */
    // each one holds its large picture, up to 1080 points: kept for every chat that ever rang, they filled the memory over a day
    private val threads = object : LinkedHashMap<String, Pair<NotificationCompat.Builder, NotificationCompat.MessagingStyle>>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<NotificationCompat.Builder, NotificationCompat.MessagingStyle>>?) = size > 12
    }

    /** Plain signs on the buttons unless coloured emojis are asked for. */
    private fun marks(): List<String> = if (Extra.flag("emojiButtons")) Prefs.v.emojis().take(3) else listOf("\u2713", "\u2717", "\u2665\uFE0E")

    /** The ready answers offered as words, the person's own when written in settings. */
    fun words(): List<String> = Extra.text("quickWords").split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(3)
        .ifEmpty { listOf(L("Okay"), L("In a bit"), L("Sure")) }

    private fun pickPi(key: String, set: String) = PendingIntent.getBroadcast(app, key.hashCode(), Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.PICK)
        .setData(android.net.Uri.parse("booper:pick/$set/${android.net.Uri.encode(key)}")).putExtra("chat", key).putExtra("set", set), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** A tap on one of the two quick buttons: its three suggestions take the place of the buttons. */
    fun pick(key: String, set: String) = runCatching {
        val (b, _) = synchronized(threads) { threads[key] } ?: return@runCatching
        b.clearActions()
        (if (set == "words") words() else marks()).forEachIndexed { i, e ->
            val pi = PendingIntent.getBroadcast(app, key.hashCode(), Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.REPLY)
                .setData(android.net.Uri.parse("booper:$set/$i/${android.net.Uri.encode(key)}")).putExtra("chat", key).putExtra("emoji", e),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            b.addAction(NotificationCompat.Action.Builder(0, e, pi).setShowsUserInterface(false).build())
        }
        NotificationManagerCompat.from(app).notify(key.hashCode(), b.setOnlyAlertOnce(true).setSilent(true).build())
    }
    fun replied(key: String, text: String) = runCatching {
        val (b, st) = synchronized(threads) { threads[key] } ?: return@runCatching
        val own = synchronized(history) { history[key]?.also { it.add(L("You") + ": " + text) }?.joinToString("\n") }
        if (own != null && Prefs.v.customNotif && Store.meta(key).bubble != 1) {
            val group = Store.chat(key)?.group == true
            val title = Store.meta(key).nick.ifBlank { Contacts.clean(Store.chat(key)?.title.orEmpty()) }
            val row = oneLine(title, bold(own.substringAfterLast("\n"), group))
            b.contentView?.setTextViewText(R.id.n_text, row)
            b.headsUpContentView?.setTextViewText(R.id.n_text, row)
            b.bigContentView?.setTextViewText(R.id.n_text, bold(own, group))
        } else { st.addMessage(text, System.currentTimeMillis(), null as androidx.core.app.Person?); b.setStyle(st) }
        b.setOnlyAlertOnce(true)
        NotificationManagerCompat.from(app).notify(key.hashCode(), b.build())
    }

    /** Without its notification Android closes the bubble as well: one that is open right now keeps it. */
    fun cancel(key: String) {
        val up = Engine.bubbleUp.value
        if (up.isNotEmpty() && (key in up || Store.linked(key).any { it in up })) return
        NotificationManagerCompat.from(app).cancel(key.hashCode())
    }

    /** After an answer from the notification it goes away. It is updated first: Android ignores a cancel while its reply box still waits. */
    fun answered(key: String, text: String) {
        replied(key, text)
        main.postDelayed({
            cancel(key)
            synchronized(threads) { threads.remove(key) }
            synchronized(history) { history.remove(key) }
        }, 700)
    }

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
        val n = NotificationCompat.Builder(app, CH_REM).setSmallIcon(R.drawable.ic_notify).setContentTitle(L("Reminder") + if (Store.meta(key).hidden) "" else ": $title")
            .setContentText(L("Get back to this chat")).setAutoCancel(true).setContentIntent(open).build()
        runCatching { NotificationManagerCompat.from(app).notify(key.hashCode() + 7, n) }
    }

    /** What became of something scheduled for Instagram. */
    fun planned(id: String, title: String, text: String) {
        if (!canPost()) return
        val open = PendingIntent.getActivity(app, id.hashCode(), Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(app, CH_REM).setSmallIcon(R.drawable.ic_notify).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open).build()
        runCatching { NotificationManagerCompat.from(app).notify(id.hashCode(), n) }
    }

    /** Someone you have not written with for [days] days. */
    fun nudge(key: String, days: Int) {
        if (!canPost()) return
        val id = key.hashCode() + 8
        val open = PendingIntent.getActivity(app, id, Intent(app, MainActivity::class.java).putExtra("chat", key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val off = PendingIntent.getBroadcast(app, id, Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.NUDGE_OFF).putExtra("x", key),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val name = Store.meta(key).nick.ifBlank { Contacts.name(Store.chat(key)?.title ?: return) }
        val n = NotificationCompat.Builder(app, CH_REM).setSmallIcon(R.drawable.ic_notify).setContentTitle(name)
            .setContentText(L("You have not written for %d days").format(days)).setAutoCancel(true).setContentIntent(open)
            .addAction(0, L("Never for this person"), off).build()
        runCatching { NotificationManagerCompat.from(app).notify(id, n) }
    }
    fun nudgeGone(key: String) = NotificationManagerCompat.from(app).cancel(key.hashCode() + 8)

    // ---------- alarms (reminders, snooze end, send later)
    fun alarm(at: Long, action: String, extra: String, reqCode: Int) {
        val am = app.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(app, reqCode, Intent(app, ActionReceiver::class.java).setAction(action).putExtra("x", extra),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
}
