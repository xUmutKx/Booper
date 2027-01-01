package app.booper.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import app.booper.data.Chat
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Contacts
import app.booper.engine.Native
import app.booper.engine.Engine
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt

/** The picture of a chat grows out of its little circle in the list, and goes back into it. The sharp one lies itself over it when it is there. */
@Composable
internal fun FaceFly(c: Chat, src: String, from: Rect?, info: (() -> Unit)?, close: () -> Unit) = PictureFly(Contacts.name(c.name()), src, from, {
    val net = Store.account(c.accountId)?.network
    if (c.group || Engine.avatarOverride(c.key) != null) null
    else if (net == Network.WHATSAPP || net == Network.TELEGRAM) largeFace(Screen.Face(c.accountId, c.title, c.id))
    else if (net == Network.INSTAGRAM) igHandle(c.key)?.let { igFace(c.accountId, it) } else null
}, info, close)

/** The large profile picture of an Instagram account. */
internal suspend fun igFace(acc: String, user: String): String? = withContext(Dispatchers.IO) {
    runCatching { JSONObject(Native.igProfile(acc, user)).getJSONObject("person").optString("pic").ifBlank { null } }.getOrNull() }

/** A profile picture over everything, to zoom and to keep. Without a place to come [from] it grows out of the middle; [sharp] looks for a larger one. */
@Composable
internal fun PictureFly(name: String, src: String, from: Rect?, sharp: suspend () -> String?, info: (() -> Unit)?, close: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    var leaving by remember { mutableStateOf(false) }
    Dialog({ leaving = true }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        WholeScreen()
        val view = LocalView.current
        SideEffect { (view.parent as? DialogWindowProvider)?.window?.let { it.setDimAmount(0f); it.setWindowAnimations(0) } }
        val a = remember { Animatable(0f) }
        LaunchedEffect(leaving) {
            a.animateTo(if (leaving) 0f else 1f, tween(if (leaving) 220 else 280, easing = FastOutSlowInEasing))
            if (leaving) close()
        }
        var large by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) { large = sharp() }
        val scope = rememberCoroutineScope(); var saving by remember { mutableStateOf(false) }
        var zoom by remember { mutableFloatStateOf(1f) }
        var pan by remember { mutableStateOf(Offset.Zero) }
        val pinch = rememberTransformableState { z, p, _ -> zoom = (zoom * z).coerceIn(1f, 5f); pan = if (zoom <= 1f) Offset.Zero else pan + p }
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = a.value)).transformable(pinch)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { leaving = true }) {
            val d = LocalDensity.current
            val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat(); val side = minOf(w, h * 0.8f)
            val r = lerp(from ?: Rect(Offset(w / 2, h / 2), 1f), Rect(Offset((w - side) / 2, (h - side) / 2), Size(side, side)), a.value)
            Box(Modifier.offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }.size(with(d) { r.width.toDp() }, with(d) { r.height.toDp() })
                .graphicsLayer { val z = 1f + (zoom - 1f) * a.value; scaleX = z; scaleY = z; translationX = pan.x * a.value; translationY = pan.y * a.value }
                .clip(RoundedCornerShape(((1f - a.value) * 50).roundToInt().coerceIn(0, 50)))) {
                AsyncImage(Engine.mediaFile(src) ?: src, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                large?.let { l -> AsyncImage(Engine.mediaFile(l) ?: l, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Row(Modifier.fillMaxWidth().graphicsLayer { alpha = a.value }.background(Color.Black.copy(alpha = 0.4f)).statusBarsPadding().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ leaving = true }) { Icon(Icons.Outlined.Close, L("Close"), tint = Color.White) }
                Text(name, Modifier.weight(1f).padding(horizontal = 6.dp), color = Color.White, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton({ saving = true; scope.launch {
                    val ok = large?.let { saveItem(ctx, GalleryItem(it, false)) } == true || saveItem(ctx, GalleryItem(src, false))
                    saving = false; Toast.makeText(ctx, L(if (ok) "Saved to gallery" else "Could not save"), Toast.LENGTH_SHORT).show()
                } }, enabled = !saving) { Icon(Icons.Outlined.Download, L("Download"), tint = Color.White) }
                if (info != null) IconButton({ close(); info() }) { Icon(Icons.Outlined.Info, L("Chat info"), tint = Color.White) }
            }
        }
    }
}
