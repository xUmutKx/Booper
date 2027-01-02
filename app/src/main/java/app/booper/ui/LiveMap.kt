package app.booper.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Message
import app.booper.data.Store
import app.booper.engine.Native
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.math.roundToInt

/** A location in a message; [at] is when a live one was last heard of, [period] for how many seconds it is shared (0: not known). */
class Place(val lat: Double, val lng: Double, val live: Boolean, val at: Long, val period: Long)

private val placeRx = Regex("^(?:Location )?(Live location )?https://maps\\.google\\.com/\\?q=(-?[\\d.]+),(-?[\\d.]+)(?:&t=(\\d+)&p=(\\d+))?$")

fun placeOf(text: String): Place? {
    if ("maps.google.com" !in text) return null
    val m = placeRx.find(text.trim()) ?: return null
    val lat = m.groupValues[2].toDoubleOrNull() ?: return null
    val lng = m.groupValues[3].toDoubleOrNull() ?: return null
    if (lat !in -85.0..85.0 || lng !in -180.0..180.0) return null
    return Place(lat, lng, m.groupValues[1].isNotEmpty(), m.groupValues[4].toLongOrNull() ?: 0, m.groupValues[5].toLongOrNull() ?: 0)
}

// Web Mercator, 0..1 over the whole world
private fun mx(lng: Double) = (lng + 180) / 360
private fun my(lat: Double) = Math.toRadians(lat).let { r -> (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 }

private const val TILE = 180

/** OpenStreetMap turned AMOLED black: grey is inverted so that the land, its lightest large area, ends up black. */
private val night = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    -0.34f, -0.68f, -0.13f, 0f, 275f,
    -0.34f, -0.68f, -0.13f, 0f, 275f,
    -0.34f, -0.68f, -0.13f, 0f, 275f,
    0f, 0f, 0f, 1f, 0f)))

/** OpenStreetMap around ([x], [y]) in map units, with the pin at ([px], [py]). */
@Composable
private fun TileMap(x: Double, y: Double, px: Double, py: Double, zoom: Int, live: Boolean, modifier: Modifier, way: List<Pair<Double, Double>> = emptyList()) {
    val ctx = LocalContext.current
    BoxWithConstraints(modifier.clipToBounds().background(Color.Black)) {
        val ts = with(LocalDensity.current) { TILE.dp.toPx() }.roundToInt()
        val n = 1 shl zoom
        val w = constraints.maxWidth; val h = constraints.maxHeight
        val left = x * n * ts - w / 2.0; val top = y * n * ts - h / 2.0
        val size = with(LocalDensity.current) { ts.toDp() }
        for (ty in floor(top / ts).toInt()..floor((top + h) / ts).toInt()) for (tx in floor(left / ts).toInt()..floor((left + w) / ts).toInt()) {
            if (ty < 0 || ty >= n) continue
            androidx.compose.runtime.key(zoom, tx, ty) {
                val req = remember { ImageRequest.Builder(ctx).data("https://tile.openstreetmap.org/$zoom/${Math.floorMod(tx, n)}/$ty.png").setHeader("User-Agent", "BooperAndroid/0.2").build() }
                AsyncImage(req, null, colorFilter = night, modifier = Modifier.offset { IntOffset((tx.toLong() * ts - left).roundToInt(), (ty.toLong() * ts - top).roundToInt()) }.size(size))
            }
        }
        // the way it has come, up to where it is now
        if (way.size > 1) androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val line = androidx.compose.ui.graphics.Path()
            way.forEachIndexed { i, (la, lo) ->
                val ax = (mx(lo) * n * ts - left).toFloat(); val ay = (my(la) * n * ts - top).toFloat()
                if (i == 0) line.moveTo(ax, ay) else line.lineTo(ax, ay)
            }
            drawPath(line, Color(0xFF1FA855), style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        val half = with(LocalDensity.current) { 11.dp.toPx() }
        Box(Modifier.offset { IntOffset((px * n * ts - left - half).roundToInt(), (py * n * ts - top - half).roundToInt()) }.size(22.dp).clip(CircleShape)
            .background(if (live) Color(0xFF1FA855) else Color(0xFFE5484D)).border(3.dp, Color.White, CircleShape))
        Text("© OpenStreetMap", Modifier.align(Alignment.BottomEnd).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 4.dp), color = Color.LightGray, fontSize = 9.sp, lineHeight = 12.sp)
    }
}

/** What stands under a live location: still running, last heard of, or over. */
@Composable
private fun placeState(p: Place, start: Long): String {
    if (!p.live) return L("Location")
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() / 1000 } }
    if (p.period > 0 && start > 0 && now > start / 1000 + p.period) return L("Live location ended")
    val ago = now - p.at
    return L("Live location") + when { p.at <= 0 -> ""; ago < 60 -> " · " + L("just now"); ago < 3600 -> " · " + L("%d min ago").format(ago / 60); else -> " · " + L("%d h ago").format(ago / 3600) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlaceCard(key: String, msg: Message, p: Place, bg: Color, fg: Color, shape: Shape, onLong: () -> Unit) {
    val at = glide(p)
    Column(Modifier.padding(vertical = 2.dp).width(270.dp).clip(shape).background(bg).combinedClickable(onClick = { Nav.push(Screen.Place(key, msg.id, msg.text)) }, onLongClick = onLong)) {
        TileMap(at.first, at.second, at.first, at.second, 15, p.live, Modifier.fillMaxWidth().height(160.dp), app.booper.engine.Trail.of(msg.id))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(placeState(p, msg.ts), Modifier.weight(1f), color = fg, fontSize = 14.sp)
            if (msg.out && p.live && Native.sharing[key] == true) Text(L("Stop"), Modifier.clickable { Native.stopLocation(key) }.padding(start = 8.dp), color = Color(0xFFFF6B6B), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Map position that moves smoothly from the last one to the new one. */
@Composable
private fun glide(p: Place): Pair<Double, Double> {
    val tx = mx(p.lng); val ty = my(p.lat)
    var fx by remember { mutableDoubleStateOf(tx) }
    var fy by remember { mutableDoubleStateOf(ty) }
    LaunchedEffect(tx, ty) {
        val sx = fx; val sy = fy
        if (sx == tx && sy == ty) return@LaunchedEffect
        androidx.compose.animation.core.animate(0f, 1f, animationSpec = tween(900)) { v, _ -> fx = sx + (tx - sx) * v; fy = sy + (ty - sy) * v }
    }
    return fx to fy
}

/** The whole map. It follows a live location until it is dragged; the round button goes back to following. */
@Composable
fun PlaceScreen(key: String, id: String, first: String) {
    val all by Store.messages.collectAsState()
    val msg = all[key]?.firstOrNull { it.id == id }
    val p = (msg?.text ?: first).let { placeOf(it) } ?: placeOf(first) ?: return
    val ctx = LocalContext.current
    val at = glide(p)
    var follow by remember { mutableStateOf(true) }
    var cx by remember { mutableDoubleStateOf(at.first) }
    var cy by remember { mutableDoubleStateOf(at.second) }
    var zoom by remember { mutableIntStateOf(16) }
    var pinch by remember { mutableFloatStateOf(1f) }
    val now by rememberUpdatedState(at)
    val px = with(LocalDensity.current) { TILE.dp.toPx() }
    Box(Modifier.fillMaxSize()) {
        TileMap(if (follow) at.first else cx, if (follow) at.second else cy, at.first, at.second, zoom, p.live, way = app.booper.engine.Trail.of(id), modifier = Modifier.fillMaxSize().pointerInput(Unit) {
            detectTransformGestures { _, pan, z, _ ->
                if (follow) { cx = now.first; cy = now.second; follow = false }
                val world = (1 shl zoom) * px
                cx = (cx - pan.x / world).coerceIn(0.0, 1.0); cy = (cy - pan.y / world).coerceIn(0.0, 1.0)
                pinch *= z
                if (pinch > 1.5f && zoom < 19) { zoom++; pinch = 1f } else if (pinch < 0.67f && zoom > 3) { zoom--; pinch = 1f }
            }
        })
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = 0.85f)).statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Text(placeState(p, msg?.ts ?: 0), Modifier.weight(1f), fontSize = 17.sp)
            TextButton({ runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lng}?q=${p.lat},${p.lng}"))) } }) { Text(L("Directions")) }
        }
        Column(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val round = Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background)
            if (!follow) IconButton({ follow = true }, round) { Icon(Icons.Outlined.MyLocation, null) }
            IconButton({ if (zoom < 19) zoom++ }, round) { Icon(Icons.Outlined.Add, null) }
            IconButton({ if (zoom > 3) zoom-- }, round) { Icon(Icons.Outlined.Remove, null) }
        }
    }
}
