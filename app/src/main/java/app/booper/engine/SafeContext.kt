package app.booper.engine

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.MutableContextWrapper
import android.os.Bundle

/**
 * The context of the web pages. Android's autofill starts its own window through it, and when the password
 * service names one that is not there, the system throws on the main thread and takes the whole app down.
 */
class SafeContext(base: Context) : MutableContextWrapper(base) {
    override fun startIntentSender(intent: IntentSender?, fillInIntent: Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int) {
        quietly { super.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags) }
    }
    override fun startIntentSender(intent: IntentSender?, fillInIntent: Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int, options: Bundle?) {
        quietly { super.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags, options) }
    }
}

inline fun quietly(start: () -> Unit) {
    try { start() } catch (e: android.content.ActivityNotFoundException) { android.util.Log.w("booper", "no window for it", e) }
}
