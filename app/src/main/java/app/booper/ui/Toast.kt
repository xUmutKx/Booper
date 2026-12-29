package app.booper.ui

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView

/**
 * A short word at the bottom of the screen: a black card of Booper's own in the place of the system's grey toast. It has the
 * toast's name and shape, so whatever says something this way inside this package gets the card. With no screen of
 * Booper's in front there is nothing to put it on: then the system's toast says it.
 */
object Toast {
    const val LENGTH_SHORT = 0
    const val LENGTH_LONG = 1
    private val main = Handler(Looper.getMainLooper())
    private var up: Pair<WindowManager, View>? = null
    private val gone = Runnable { take() }

    fun makeText(ctx: Context, text: CharSequence?, length: Int) = Said(ctx.applicationContext, text?.toString().orEmpty(), length)

    class Said(private val ctx: Context, private val text: String, private val length: Int) {
        fun show() { main.post { put(ctx, text, length) } }
    }

    private fun take() { up?.let { (w, v) -> runCatching { w.removeViewImmediate(v) } }; up = null }

    private fun put(ctx: Context, text: String, length: Int) {
        main.removeCallbacks(gone); take()
        // work that ended with its screen is no failure, and its English words tell nobody anything
        if (text.isBlank() || "left the composition" in text || "was cancelled" in text) return
        val a = Nav.activity?.takeIf { it.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }
        val on = a != null && runCatching {
            fun dp(v: Int) = (v * a.resources.displayMetrics.density).toInt()
            val card = TextView(a).apply {
                this.text = text; setTextColor(Color.WHITE); textSize = 14f; maxLines = 4
                setPadding(dp(18), dp(12), dp(18), dp(12))
                background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(22).toFloat(); setStroke(dp(1), Color.rgb(48, 48, 52)) }
                maxWidth = a.resources.displayMetrics.widthPixels - dp(48)
            }
            val at = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(96); windowAnimations = android.R.style.Animation_Toast
            }
            a.windowManager.addView(card, at); up = a.windowManager to card
        }.isSuccess
        if (on) main.postDelayed(gone, if (length == LENGTH_LONG) 3500L else 2000L)
        else android.widget.Toast.makeText(ctx, text, length).show()
    }
}
