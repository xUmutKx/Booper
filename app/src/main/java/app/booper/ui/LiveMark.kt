package app.booper.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MotionPhotosOn
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.booper.engine.Engine
import app.booper.engine.Upright
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What a live photo carries in the place of a duration. */
internal const val LIVE = "live"
internal fun app.booper.data.Media.live() = type == "image" && dur == LIVE
internal fun GalleryItem.live() = msg?.media?.any { it.src == src && it.live() } == true

/** The small sign in the corner of a live photo. */
@Composable
internal fun LiveMark(m: Modifier, size: Dp = 22.dp) = Box(m.padding(6.dp).size(size).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = androidx.compose.ui.Alignment.Center) {
    Icon(Icons.Outlined.MotionPhotosOn, L("Live photo"), Modifier.size(size * 0.7f), tint = Color.White)
}

private val known = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
private val oneByOne = Mutex()
/** Whether a picked picture is a live one; they are read one after another, a pile of them would not fit in memory. */
@Composable
internal fun isLive(u: Uri, mime: String): Boolean {
    var on by remember(u) { mutableStateOf(known[u.toString()] == true) }
    LaunchedEffect(u, mime) {
        if (mime !in setOf("image/jpeg", "image/jpg", "image/heic", "image/heif") || known.containsKey(u.toString())) return@LaunchedEffect
        on = oneByOne.withLock { withContext(Dispatchers.IO) { runCatching { Engine.appContext().contentResolver.openInputStream(u)!!.use { it.readBytes() }.let { Upright.clipAt(it) != null } }.getOrDefault(false) } }
        known[u.toString()] = on
    }
    return on
}
