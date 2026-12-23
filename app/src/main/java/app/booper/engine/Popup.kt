package app.booper.engine

import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Booper's own small pop-up, drawn over other apps: some phones hold back Android's pop-up while a game or a video
 * fills the screen. Needs "display over other apps".
 */
object Popup {
    const val OFF = 0
    const val FULL_SCREEN = 1
    const val ALWAYS = 2
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    var mode: Int
        get() = sp().getInt("overPop", OFF)
        set(v) { sp().edit().putInt("overPop", v).apply() }

    private val main = Handler(Looper.getMainLooper())
    private var shown: View? = null
    private val hide = Runnable { remove() }

    private fun remove() {
        val v = shown ?: return
        shown = null
        runCatching { v.context.getSystemService(WindowManager::class.java).removeViewImmediate(v) }
    }

    fun show(title: String, text: String, picture: Bitmap, open: PendingIntent) {
        val c: Context = Engine.appContext()
        val mode = mode
        if (mode == OFF || !Settings.canDrawOverlays(c) || Engine.front.value > 0) return
        if (!c.getSystemService(PowerManager::class.java).isInteractive || c.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        // "do not disturb" holds this back like any other pop-up
        if (c.getSystemService(NotificationManager::class.java).currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return
        main.post { runCatching {
            main.removeCallbacks(hide); remove()
            val d = c.resources.displayMetrics.density
            fun px(v: Int) = (v * d).toInt()
            fun line(t: String, size: Float, color: Int) = TextView(c).apply { this.text = t; textSize = size; setTextColor(color); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = px(220) }
            val row = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(px(8), px(8), px(16), px(8))
                background = GradientDrawable().apply { setColor(0xFF000000.toInt()); cornerRadius = px(28).toFloat(); setStroke(px(1), 0x40FFFFFF) }
                addView(ImageView(c).apply { setImageBitmap(picture); clipToOutline = true
                    outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setOval(0, 0, v.width, v.height) } },
                    LinearLayout.LayoutParams(px(36), px(36)).apply { marginEnd = px(10) })
                addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(line(title, 13f, 0xFFFFFFFF.toInt())); addView(line(text, 13f, 0xFFB0B0B5.toInt())) })
                setOnClickListener { runCatching { open.send() }; remove() }
                alpha = 0f
            }
            val p = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT)
            p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; p.y = px(8)
            c.getSystemService(WindowManager::class.java).addView(row, p)
            shown = row
            // once it is on the window it can tell whether the status bar is showing
            main.postDelayed({
                if (shown === row) {
                    val bar = ViewCompat.getRootWindowInsets(row)?.isVisible(WindowInsetsCompat.Type.statusBars()) ?: true
                    if (mode == FULL_SCREEN && bar) remove() else { row.animate().alpha(1f).setDuration(120).start(); main.postDelayed(hide, 4500) }
                }
            }, 80)
        } }
    }
}
