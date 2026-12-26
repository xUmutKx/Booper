package app.booper.ui

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clipToBounds
import kotlinx.coroutines.withContext
import kotlin.math.abs

private class Shot(val uri: Uri, val mime: String, val at: Long)

/** The newest pictures and videos of the phone; [since]: only those that came at or after this second. */
private suspend fun shots(ctx: android.content.Context, since: Long = 0): List<Shot> = withContext(Dispatchers.IO) {
    val out = ArrayList<Shot>()
    val f = MediaStore.Files.FileColumns.MEDIA_TYPE
    runCatching {
        ctx.contentResolver.query(MediaStore.Files.getContentUri("external"), arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MIME_TYPE, f, MediaStore.Files.FileColumns.DATE_ADDED),
            "$f IN (${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE},${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}) AND ${MediaStore.Files.FileColumns.DATE_ADDED}>=$since", null, "${MediaStore.Files.FileColumns.DATE_ADDED} DESC")?.use { c ->
            while (c.moveToNext() && out.size < 1500) {
                val base = if (c.getInt(2) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                out += Shot(ContentUris.withAppendedId(base, c.getLong(0)), c.getString(1) ?: "image/*", c.getLong(3))
            }
        }
    }
    out
}

/** The phone's own camera, opened from an attach menu: what it takes meanwhile is chosen in the grid on the way back. */
internal class PhoneCamera {
    var left by mutableLongStateOf(0L)
    fun open(ctx: android.content.Context) {
        left = System.currentTimeMillis() / 1000
        runCatching { ctx.startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }.onFailure { left = 0; Toast.makeText(ctx, L("Failed"), Toast.LENGTH_SHORT).show() }
    }
}

/**
 * The newest pictures and videos of the phone in a grid. A tap chooses one or lets go of it; a finger drawn sideways, or held
 * and then drawn, takes every one it passes. [chosen] are those taken, in their order; [change] adds and takes away.
 */
@Composable
internal fun RecentMedia(big: Boolean, chosen: List<Uri>, phone: PhoneCamera, camera: () -> Unit, close: () -> Unit, change: (List<Pair<Uri, String>>, List<Uri>) -> Unit) {
    val ctx = LocalContext.current
    val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    fun granted() = perms.any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED } ||
        (Build.VERSION.SDK_INT >= 34 && ContextCompat.checkSelfPermission(ctx, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED)
    var ok by remember { mutableStateOf(granted()) }
    var turn by remember { mutableIntStateOf(0) }
    val req = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { ok = granted(); turn++ }
    LaunchedEffect(Unit) { if (!ok) req.launch(perms) }
    var media by remember { mutableStateOf<List<Shot>>(emptyList()) }
    val taken by rememberUpdatedState(chosen)
    val tell by rememberUpdatedState(change)
    val life = LocalLifecycleOwner.current
    DisposableEffect(life) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_START) turn++ }
        life.lifecycle.addObserver(o)
        onDispose { life.lifecycle.removeObserver(o) }
    }
    LaunchedEffect(ok, turn) {
        if (!ok) return@LaunchedEffect
        val from = phone.left
        // the camera may still be writing the last one
        if (from > 0) for (i in 0 until 6) {
            val new = shots(ctx, from).reversed().filter { it.uri !in taken }
            if (new.isNotEmpty()) tell(new.map { it.uri to it.mime }, emptyList())
            if (i == 0) media = shots(ctx)
            delay(800)
        }
        phone.left = 0
        media = shots(ctx)
    }
    if (!ok) {
        TextButton({ req.launch(perms) }, Modifier.padding(horizontal = 16.dp)) { Text(L("Allow access to photos")) }
        return
    }
    val grid = rememberLazyGridState()
    val hap = LocalHapticFeedback.current
    val pad = with(LocalDensity.current) { 6.dp.toPx() }
    // the camera is the first tile, so the pictures start at one
    fun under(at: Offset): Int? = grid.layoutInfo.visibleItemsInfo.firstOrNull { item ->
        val x = at.x - pad - item.offset.x; val y = at.y - pad - item.offset.y
        x >= 0 && y >= 0 && x < item.size.width && y < item.size.height
    }?.let { it.index - 1 }?.takeIf { it >= 0 }
    var first by remember { mutableIntStateOf(-1) }
    var before by remember { mutableStateOf<Set<Uri>>(emptySet()) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var scrolling by remember { mutableFloatStateOf(0f) }
    // everything between the first picture and the finger is like the first one became, the rest as it was before
    fun reach() {
        val i = under(finger) ?: return
        if (first < 0) return
        val span = (if (i >= first) first..i else first downTo i).mapNotNull { media.getOrNull(it) }
        val add = media.getOrNull(first)?.uri !in before
        val inSpan = span.mapTo(HashSet()) { it.uri }
        val new = if (add) span.filter { it.uri !in taken } else emptyList()
        val back = if (add) emptyList() else media.filter { it.uri in before && it.uri !in inSpan && it.uri !in taken }
        val drop = taken.filter { if (add) it !in before && it !in inSpan else it in inSpan }
        if (new.isNotEmpty() || back.isNotEmpty() || drop.isNotEmpty()) tell((new + back).map { it.uri to it.mime }, drop)
    }
    LaunchedEffect(scrolling) { while (scrolling != 0f) { grid.scrollBy(scrolling); reach(); delay(16) } }
    val tall = (LocalConfiguration.current.screenHeightDp * 0.55f).dp
    val full = if (big) tall else 330.dp
    val away by rememberUpdatedState(close)
    var pulled by remember { mutableFloatStateOf(0f) }
    var place by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // drawn down from its first row (or by the small bar on top) it follows the finger, and goes when it is let go far enough
    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().navigationBarsPadding().height((full - with(LocalDensity.current) { pulled.toDp() }).coerceAtLeast(0.dp)).clipToBounds()
        .onGloballyPositioned { place = it }
        .pointerInput(full) {
            val slop = viewConfiguration.touchSlop; val whole = full.toPx()
            // the panel moves under the finger, so the finger is measured on the screen
            fun y(o: Offset) = place?.takeIf { it.isAttached }?.localToWindow(o)?.y ?: o.y
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val from = y(down.position); val speed = androidx.compose.ui.input.pointer.util.VelocityTracker()
                val bar = down.position.y < 18.dp.toPx()
                if (!bar && (grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 0)) return@awaitEachGesture
                var mine = false; var begin = 0f
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    val dy = y(c.position) - from
                    if (!mine) {
                        // held first, or sideways: that chooses pictures
                        if (!c.pressed || (!bar && c.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis)) return@awaitEachGesture
                        if (abs(c.position.x - down.position.x) > slop || dy < -slop) return@awaitEachGesture
                        if (dy > slop) { mine = true; begin = dy }
                    }
                    if (mine) {
                        c.consume(); speed.addPosition(c.uptimeMillis, Offset(0f, y(c.position)))
                        pulled = (dy - begin).coerceIn(0f, whole)
                        if (!c.pressed) break
                    }
                }
                if (!mine) return@awaitEachGesture
                val gone = pulled > whole * 0.3f || (pulled > 0f && speed.calculateVelocity().y > 1200f)
                scope.launch {
                    androidx.compose.animation.core.animate(pulled, if (gone) whole else 0f, animationSpec = androidx.compose.animation.core.tween(180)) { v, _ -> pulled = v }
                    if (gone) away()
                }
            }
        }) {
    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxWidth().padding(top = 12.dp).wrapContentHeight(Alignment.Top, unbounded = true).height(full - 12.dp)
        .pointerInput(media) {
            val slop = viewConfiguration.touchSlop
            val edge = 56.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val start = under(down.position) ?: return@awaitEachGesture
                // sideways, or held for a moment, it chooses; up and down it stays scrolling, and a short touch a tap
                val mine = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    var r: Boolean? = null
                    while (r == null) {
                        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                        val d = (c?.position ?: down.position) - down.position
                        r = if (c == null || !c.pressed) false
                            else if (abs(d.x) > slop && abs(d.x) > abs(d.y)) { c.consume(); true }
                            else if (abs(d.y) > slop) false else null
                    }
                    r
                } ?: true
                if (!mine) return@awaitEachGesture
                before = taken.toSet(); first = start; finger = down.position
                hap.performHapticFeedback(HapticFeedbackType.LongPress)
                reach()
                try {
                    while (true) {
                        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        c.consume()
                        if (!c.pressed) break
                        finger = c.position
                        scrolling = if (finger.y > size.height - edge) 18f else if (finger.y < edge) -18f else 0f
                        reach()
                    }
                } finally { first = -1; scrolling = 0f }
            }
        },
        state = grid, contentPadding = PaddingValues(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Column(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C1C1E)).clickable(onClick = camera), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(30.dp), tint = Color.White)
                Text(L("Camera"), Modifier.padding(top = 6.dp, start = 6.dp, end = 6.dp), color = Color.White, fontSize = 12.sp, lineHeight = 14.sp, textAlign = TextAlign.Center)
            }
        }
        items(media, key = { it.uri.toString() }) { x ->
            val no = chosen.indexOf(x.uri)
            Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF111111))
                .clickable { if (x.uri in taken) tell(emptyList(), listOf(x.uri)) else tell(listOf(x.uri to x.mime), emptyList()) }) {
                AsyncImage(x.uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (x.mime.startsWith("video")) Icon(Icons.Outlined.PlayArrow, null, Modifier.align(Alignment.Center).size(30.dp), tint = Color.White)
                if (no >= 0) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).border(3.dp, Color.White, RoundedCornerShape(10.dp)))
                    Text("${no + 1}", Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Color.White).padding(horizontal = 8.dp, vertical = 2.dp), color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    androidx.compose.foundation.layout.Box(Modifier.align(Alignment.TopCenter).padding(top = 4.dp).size(38.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.4f)))
    }
}
