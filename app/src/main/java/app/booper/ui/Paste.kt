package app.booper.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.view.inputmethod.EditorInfo
import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.TextToolbar
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat

/** Keyboards ask for undo and redo by a menu command the text boxes do not know; they do know the keys for it. */
@OptIn(ExperimentalComposeUiApi::class)
private val undoKeys = PlatformTextInputInterceptor { request, next ->
    next.startInputMethod(object : PlatformTextInputMethodRequest {
        override fun createInputConnection(outAttributes: EditorInfo): InputConnection =
            object : InputConnectionWrapper(request.createInputConnection(outAttributes), true) {
                override fun performContextMenuAction(id: Int): Boolean {
                    if (id != android.R.id.undo && id != android.R.id.redo) return super.performContextMenuAction(id)
                    val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or if (id == android.R.id.redo) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
                    val now = android.os.SystemClock.uptimeMillis()
                    return sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Z, 0, meta)) && sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_Z, 0, meta))
                }
            }
    })
}
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun UndoKeys(content: @Composable () -> Unit) = InterceptPlatformTextInput(undoKeys, content)

/**
 * Lets the message box inside take pictures and files, not only text: Ctrl+V, the "Paste" menu
 * and pictures sent by the keyboard all end up in [add]. Plain text is pasted as usual.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PasteTarget(add: (Uri, String?) -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val take by rememberUpdatedState(add)
    fun clipFiles(): List<Uri> {
        val clip = (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip ?: return emptyList()
        return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }.filter { it.scheme == "content" }
    }
    fun pasteFiles(): Boolean {
        val l = clipFiles()
        l.forEach { take(it, ctx.contentResolver.getType(it)) }
        return l.isNotEmpty()
    }
    val base = LocalTextToolbar.current
    val toolbar = object : TextToolbar by base {
        override fun showMenu(rect: Rect, onCopyRequested: (() -> Unit)?, onPasteRequested: (() -> Unit)?, onCutRequested: (() -> Unit)?, onSelectAllRequested: (() -> Unit)?) {
            val paste = if (clipFiles().isNotEmpty()) ({ pasteFiles(); Unit }) else onPasteRequested
            base.showMenu(rect, onCopyRequested, paste, onCutRequested, onSelectAllRequested)
        }
    }
    Box(modifier.onPreviewKeyEvent { e -> e.type == KeyEventType.KeyDown && e.isCtrlPressed && e.key == Key.V && pasteFiles() }) {
        CompositionLocalProvider(LocalTextToolbar provides toolbar) {
            InterceptPlatformTextInput({ request, next ->
                next.startInputMethod(object : PlatformTextInputMethodRequest {
                    override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
                        val inner = request.createInputConnection(outAttributes)
                        EditorInfoCompat.setContentMimeTypes(outAttributes, arrayOf("*/*", "image/*", "video/*"))
                        return InputConnectionCompat.createWrapper(inner, outAttributes) { info, flags, _ ->
                            runCatching {
                                if (flags and InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION != 0) info.requestPermission()
                                take(info.contentUri, info.description.getMimeType(0))
                            }.isSuccess
                        }
                    }
                })
            }, content)
        }
    }
}
