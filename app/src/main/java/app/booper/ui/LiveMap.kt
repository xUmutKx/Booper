package app.booper.ui

import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.foundation.layout.requiredSize
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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

/** A point of the map: where it is, and the colour of its dot. */
private class Dot(val lat: Double, val lng: Double, val color: Color)

private val red = Color(0xFFE5484D); private val green = Color(0xFF1FA855); private val mine = Color(0xFF2F7CF6)

/**
 * OpenStreetMap with ([x], [y]), in map units, in its middle, at any [zoom] between the levels and turned by [turn] degrees.
 * Under the level shown lies a coarser one, so that while sharper pieces come in there is never a hole or a jump.
 */
@Composable
private fun TileMap(x: Double, y: Double, zoom: Float, turn: Float, dots: List<Dot>, modifier: Modifier, way: List<Pair<Double, Double>> = emptyList()) {
    val ctx = LocalContext.current
    BoxWithConstraints(modifier.clipToBounds().background(Color.Black)) {
        val ts = with(LocalDensity.current) { TILE.dp.toPx() }.roundToInt()
        val w = constraints.maxWidth; val h = constraints.maxHeight
        val level = floor(zoom + 0.5f).toInt().coerceIn(2, 19)
        // as far as a corner reaches, however the map is turned
        val reach = kotlin.math.hypot(w.toDouble(), h.toDouble()) / 2
        val size = with(LocalDensity.current) { (ts + 1).toDp() }
        for (l in listOf(level - 2, level).filter { it >= 0 }) {
            val n = 1 shl l
            val scale = Math.pow(2.0, (zoom - l).toDouble()).toFloat()
            val cx = x * n * ts; val cy = y * n * ts; val r = reach / scale
            Box(Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; rotationZ = turn }) {
                for (ty in floor((cy - r) / ts).toInt()..floor((cy + r) / ts).toInt()) for (tx in floor((cx - r) / ts).toInt()..floor((cx + r) / ts).toInt()) {
                    if (ty < 0 || ty >= n) continue
                    androidx.compose.runtime.key(l, tx, ty) {
                        val req = remember { ImageRequest.Builder(ctx).data("https://tile.openstreetmap.org/$l/${Math.floorMod(tx, n)}/$ty.png").size(256).setHeader("User-Agent", "BooperAndroid/0.2").build() }
                        AsyncImage(req, null, colorFilter = night, modifier = Modifier.align(Alignment.Center).offset { IntOffset((tx.toLong() * ts - cx + ts / 2.0).roundToInt(), (ty.toLong() * ts - cy + ts / 2.0).roundToInt()) }.requiredSize(size))
                    }
                }
            }
        }
        // the way and the dots are drawn over it, each turned to its place: they stay the same size at any zoom
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val world = Math.pow(2.0, zoom.toDouble()) * ts
            val a = Math.toRadians(turn.toDouble()); val cos = Math.cos(a); val sin = Math.sin(a)
            fun at(la: Double, lo: Double): androidx.compose.ui.geometry.Offset {
                val dx = (mx(lo) - x) * world; val dy = (my(la) - y) * world
                return androidx.compose.ui.geometry.Offset((this.size.width / 2 + dx * cos - dy * sin).toFloat(), (this.size.height / 2 + dx * sin + dy * cos).toFloat())
            }
            if (way.size > 1) {
                val line = androidx.compose.ui.graphics.Path()
                way.forEachIndexed { i, (la, lo) -> val o = at(la, lo); if (i == 0) line.moveTo(o.x, o.y) else line.lineTo(o.x, o.y) }
                drawPath(line, green, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
            dots.forEach { d -> val o = at(d.lat, d.lng); drawCircle(Color.White, 11.dp.toPx(), o); drawCircle(d.color, 8.dp.toPx(), o) }
        }
        Text("© OpenStreetMap", Modifier.align(Alignment.BottomEnd).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 4.dp), color = Color.LightGray, fontSize = 9.sp, lineHeight = 12.sp)
    }
}

/** Where this phone is while a map is open: only when Booper may already ask and location is on; nothing is asked for here. */
@Composable
private fun whereAmI(): android.location.Location? {
    val ctx = LocalContext.current
    var here by remember { mutableStateOf<android.location.Location?>(null) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val may = listOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION).any { ctx.checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }
        val lm = ctx.getSystemService(android.location.LocationManager::class.java)
        val listener = object : android.location.LocationListener {
            override fun onLocationChanged(l: android.location.Location) {
                // a rough fix does not take the place of a sharp one just heard
                val old = here
                if (old == null || l.accuracy <= old.accuracy * 2 || l.time - old.time > 20_000) here = l
            }
            @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, b: android.os.Bundle?) {}
            override fun onProviderEnabled(p: String) {}
            override fun onProviderDisabled(p: String) {}
        }
        if (may && lm != null) runCatching {
            val on = lm.getProviders(true)
            here = on.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.filter { System.currentTimeMillis() - it.time < 10 * 60_000L }.maxByOrNull { it.time }
            listOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER).filter { it in on }.forEach { runCatching { lm.requestLocationUpdates(it, 3000L, 2f, listener, android.os.Looper.getMainLooper()) } }
        }
        onDispose { runCatching { lm?.removeUpdates(listener) } }
    }
    return here
}

private fun far(m: Float) = if (m < 1000) "${m.roundToInt()} m" else if (m < 100_000) "%.1f km".format(m / 1000) else "${(m / 1000).roundToInt()} km"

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
        TileMap(at.first, at.second, 15f, 0f, listOf(Dot(p.lat, p.lng, if (p.live) green else red)), Modifier.fillMaxWidth().height(160.dp), app.booper.engine.Trail.of(msg.id))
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

/**
 * The whole map: two fingers zoom and turn it, one drags it. It follows the shared place until it is dragged; the round button goes
 * back to following. This phone's own place stands on it as a blue dot, with how far apart the two are.
 */
@Composable
fun PlaceScreen(key: String, id: String, first: String) {
    val all by Store.messages.collectAsState()
    val msg = all[key]?.firstOrNull { it.id == id }
    val p = (msg?.text ?: first).let { placeOf(it) } ?: placeOf(first) ?: return
    val ctx = LocalContext.current
    val at = glide(p)
    val me = whereAmI()
    var follow by remember { mutableStateOf(true) }
    var cx by remember { mutableDoubleStateOf(at.first) }
    var cy by remember { mutableDoubleStateOf(at.second) }
    // opens as the small map looked and comes closer by itself, without a jump
    var zoom by remember { mutableFloatStateOf(15f) }
    var turn by remember { mutableFloatStateOf(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var moving by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun glideZoom(to: Float) { moving?.cancel(); moving = scope.launch { androidx.compose.animation.core.animate(zoom, to.coerceIn(3f, 19f), animationSpec = tween(350)) { v, _ -> zoom = v } } }
    LaunchedEffect(Unit) { glideZoom(16.5f) }
    val now by rememberUpdatedState(at)
    val px = with(LocalDensity.current) { TILE.dp.toPx() }.roundToInt()
    val slack = with(LocalDensity.current) { 24.dp.toPx() }
    val dots = listOfNotNull(me?.let { Dot(it.latitude, it.longitude, mine) }, Dot(p.lat, p.lng, if (p.live) green else red))
    // one's own share is this phone: there is no distance to tell
    val apart = me?.takeIf { msg?.out != true }?.let { val r = FloatArray(1); android.location.Location.distanceBetween(it.latitude, it.longitude, p.lat, p.lng, r); r[0] }
    Box(Modifier.fillMaxSize()) {
        TileMap(if (follow) at.first else cx, if (follow) at.second else cy, zoom, turn, dots, way = app.booper.engine.Trail.of(id), modifier = Modifier.fillMaxSize().pointerInput(Unit) {
            var dragged = androidx.compose.ui.geometry.Offset.Zero
            detectTransformGestures { _, pan, z, r ->
                moving?.cancel()
                // two fingers zoom and turn without letting go of the place; a drag of some length does
                if (z != 1f || r != 0f) dragged = androidx.compose.ui.geometry.Offset.Zero else if (follow) dragged += pan
                if (z > 0f) zoom = (zoom + (kotlin.math.ln(z) / kotlin.math.ln(2f))).coerceIn(3f, 19f)
                turn = (turn + r) % 360f
                if (follow && dragged.getDistance() > slack) { cx = now.first; cy = now.second; follow = false }
                if (!follow) {
                    val world = Math.pow(2.0, zoom.toDouble()) * px
                    val a = Math.toRadians(-turn.toDouble())
                    cx = (cx - (pan.x * Math.cos(a) - pan.y * Math.sin(a)) / world).coerceIn(0.0, 1.0)
                    cy = (cy - (pan.x * Math.sin(a) + pan.y * Math.cos(a)) / world).coerceIn(0.0, 1.0)
                }
            }
        })
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = 0.85f)).statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
            Column(Modifier.weight(1f)) {
                Text(placeState(p, msg?.ts ?: 0), fontSize = 17.sp)
                apart?.let { Text(L("%s away from you").format(far(it)), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            TextButton({ runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lng}?q=${p.lat},${p.lng}"))) } }) { Text(L("Directions")) }
        }
        Column(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val round = Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background)
            // turned: a needle that shows where north is; a tap sets it upright
            if (turn != 0f) IconButton({ moving?.cancel(); val from = if (turn > 180f) turn - 360f else if (turn < -180f) turn + 360f else turn
                moving = scope.launch { androidx.compose.animation.core.animate(from, 0f, animationSpec = tween(300)) { v, _ -> turn = v } } }, round) { Icon(Icons.Outlined.Navigation, L("North up"), Modifier.graphicsLayer { rotationZ = turn }) }
            if (!follow) IconButton({ follow = true }, round) { Icon(Icons.Outlined.MyLocation, null) }
            IconButton({ glideZoom(zoom + 1f) }, round) { Icon(Icons.Outlined.Add, null) }
            IconButton({ glideZoom(zoom - 1f) }, round) { Icon(Icons.Outlined.Remove, null) }
        }
    }
}
