package app.booper.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import app.booper.R
import app.booper.data.Chat
import app.booper.data.ChatMeta
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.Contacts
import app.booper.engine.Notifier
import app.booper.ui.L
import app.booper.ui.MainActivity
import app.booper.ui.attachmentOf
import app.booper.ui.filterChats
import app.booper.ui.shortText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/** Home screen widget: the newest chats of the inbox on black; a tap opens the chat. */
class ChatWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = draw(c)
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = draw(c)

    private fun draw(c: Context) {
        val app = c.applicationContext
        val pr = goAsync()
        io.launch { try { update(app) } finally { pr.finish() } }
    }

    companion object {
        private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Redraws the widgets when chats change, at most once every two seconds. */
        fun watch(c: Context) {
            io.launch { combine(Store.chats, Store.meta, Prefs.s) { _, _, _ -> }.conflate().collect { update(c); delay(2000) } }
        }

        @Synchronized private fun update(c: Context) {
            runCatching {
                val m = AppWidgetManager.getInstance(c) ?: return
                val ids = m.getAppWidgetIds(ComponentName(c, ChatWidget::class.java))
                if (ids.isEmpty()) return
                val meta = Store.meta.value
                val list = filterChats("inbox", Store.chats.value.values.flatten(), meta, System.currentTimeMillis(), false, "")
                ids.forEach { id ->
                    val h = m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
                    val rows = if (h <= 0) 3 else ((h - 50) / 54).coerceIn(1, 12)
                    m.updateAppWidget(id, views(c, list, meta, rows))
                }
            }
        }

        private fun open(c: Context, key: String?): PendingIntent =
            PendingIntent.getActivity(c, key.hashCode(), Intent(c, MainActivity::class.java).setAction("app.booper.WIDGET").apply { if (key != null) putExtra("chat", key) }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        private fun views(c: Context, list: List<Chat>, meta: Map<String, ChatMeta>, rows: Int): RemoteViews {
            val v = RemoteViews(c.packageName, R.layout.widget_chats)
            v.setOnClickPendingIntent(R.id.w_root, open(c, null))
            val unread = list.count { it.unread > 0 || meta[it.key]?.markedUnread == true }
            v.setTextViewText(R.id.w_count, unread.toString())
            v.setViewVisibility(R.id.w_count, if (unread > 0) View.VISIBLE else View.GONE)
            v.setTextViewText(R.id.w_empty, L("No chats"))
            v.setViewVisibility(R.id.w_empty, if (list.isEmpty()) View.VISIBLE else View.GONE)
            v.removeAllViews(R.id.w_rows)
            list.take(rows).forEach { ch -> v.addView(R.id.w_rows, row(c, ch, meta[ch.key] ?: ChatMeta())) }
            return v
        }

        private fun row(c: Context, ch: Chat, x: ChatMeta): RemoteViews {
            val r = RemoteViews(c.packageName, R.layout.widget_row)
            val name = x.nick.ifBlank { Contacts.name(ch.title) }.ifBlank { ch.title }
            val s = Prefs.v
            val text = when {
                x.locked -> L("Locked chat")
                // what notifications may not show does not belong on the home screen either
                !s.notifPreview || s.obscureAll || x.obscure -> if (ch.unread > 0) L("New message") else ""
                else -> attachmentOf(ch.preview)?.label ?: shortText(ch.preview)
            }
            r.setImageViewBitmap(R.id.w_avatar, Notifier.face(ch.key, ch.avatar, name))
            r.setTextViewText(R.id.w_name, name); r.setTextViewText(R.id.w_text, text); r.setTextViewText(R.id.w_time, ch.time)
            val new = ch.unread > 0 || x.markedUnread
            r.setViewVisibility(R.id.w_new, if (new) View.VISIBLE else View.GONE)
            r.setTextViewText(R.id.w_new, if (ch.unread > 99) "99+" else if (ch.unread > 0) ch.unread.toString() else " ")
            r.setOnClickPendingIntent(R.id.w_row, open(c, ch.key))
            return r
        }
    }
}
