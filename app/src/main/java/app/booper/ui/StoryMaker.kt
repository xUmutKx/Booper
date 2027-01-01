package app.booper.ui

import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine
import app.booper.engine.IgReady
import app.booper.engine.Planned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * One photo of a story. In a layout [zoom] 1 fills its cell and [off] is how far it was moved, in widths of the cell.
 * Loose on the page it has its middle at [mid], its width [wide] and its turn [turn]; lengths are in widths of the page.
 */
private class Shown(pic: Bitmap, val say: Say? = null) {
    var pic by mutableStateOf(pic)
    var zoom by mutableFloatStateOf(1f)
    var off by mutableStateOf(Offset.Zero)
    var mid by mutableStateOf(Offset(0.5f, TALL / 2)); var wide by mutableFloatStateOf(1f); var turn by mutableFloatStateOf(0f); var level by mutableIntStateOf(0)
    /** The turn as it is shown: nearly straight is straight. */
    val angle: Float get() { val straight = Math.round(turn / 90f) * 90f; return if (Math.abs(turn - straight) < 4f) straight else turn }
    val high: Float get() = wide * pic.height / pic.width
    /** Lays the whole photo into a cell, loose. */
    fun put(cell: RectF) { mid = Offset(cell.centerX(), cell.centerY()); wide = minOf(cell.width(), cell.height() * pic.width / pic.height); turn = 0f }
    fun under(p: Offset): Boolean { val q = spun(p - mid, -angle); return Math.abs(q.x) <= wide / 2 && Math.abs(q.y) <= high / 2 }
    /** Follows the fingers around [at]. The middle stays on the page, so that it can not get lost. */
    fun move(at: Offset, pan: Offset, by: Float, turned: Float) {
        val w = (wide * by).coerceIn(0.12f, 5f); val m = at + spun((mid - at) * (w / wide), turned) + pan
        mid = Offset(m.x.coerceIn(0f, 1f), m.y.coerceIn(0f, TALL)); wide = w; turn += turned
    }
    /** Where the photo lies for a cell; the same on the screen and in the result. It can not be pushed out of the cell. */
    fun at(cell: RectF): RectF {
        val s = maxOf(cell.width() / pic.width, cell.height() / pic.height) * zoom; val w = pic.width * s; val h = pic.height * s
        val mx = Math.abs(w - cell.width()) / 2; val my = Math.abs(h - cell.height()) / 2
        val x = cell.centerX() + (off.x * cell.width()).coerceIn(-mx, mx); val y = cell.centerY() + (off.y * cell.width()).coerceIn(-my, my)
        return RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
    }
}

/** A text, an emoji or the name of a person laid over the story. */
private class Say(val text: String, val tint: Color, val plate: Boolean, /** The number of the person who is mentioned. */ val person: String = "",
                  /** Not null: a poll with these answers, or with none of them a question people write to. Instagram draws these itself. */ val answers: List<String>? = null) {
    val big get() = answers == null && person.isEmpty() && text.length <= 16 && text.isNotBlank() && text.none { it.isLetterOrDigit() || it.isWhitespace() } && text.any { it.code > 0x2000 }
    /** The words as a picture, sharp enough to be made larger. */
    fun ink(): Bitmap {
        if (answers != null) return card(answers)
        val pen = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = if (big) 300f else 120f; color = tint.toArgb(); typeface = android.graphics.Typeface.DEFAULT_BOLD }
        val pad = if (plate && !big) 36 else 12
        val w = text.lines().maxOf { android.text.Layout.getDesiredWidth(it, pen) }.let { Math.ceil(it.toDouble()).toInt() }.coerceIn(1, 1300)
        val l = android.text.StaticLayout.Builder.obtain(text, 0, text.length, pen, w).setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).build()
        return Bitmap.createBitmap(w + 2 * pad, l.height + 2 * pad, Bitmap.Config.ARGB_8888).also { b -> val c = android.graphics.Canvas(b)
            if (plate && !big) c.drawRoundRect(0f, 0f, b.width.toFloat(), b.height.toFloat(), 40f, 40f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = (if (tint.luminance() > 0.5f) Color.Black else Color.White).toArgb() })
            c.translate(pad.toFloat(), pad.toFloat()); l.draw(c) }
    }
    /** About how Instagram shows it: a white card with the question, and under it the answers or a field. */
    private fun card(l: List<String>): Bitmap {
        val w = 800; val pad = 40
        fun lay(t: String, size: Float, c: Int, room: Int) = android.text.StaticLayout.Builder.obtain(t, 0, t.length, android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = c; typeface = android.graphics.Typeface.DEFAULT_BOLD }, room)
            .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).setMaxLines(3).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        val head = if (text.isBlank()) null else lay(text, 48f, android.graphics.Color.BLACK, w - 2 * pad)
        val rows = l.ifEmpty { listOf(L("Type something…")) }.map { lay(it, 42f, if (l.isEmpty()) android.graphics.Color.GRAY else android.graphics.Color.BLACK, w - 4 * pad) }
        val h = pad + (if (head == null) 0 else head.height + pad) + rows.sumOf { it.height + 56 + 20 } - 20 + pad
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> val c = android.graphics.Canvas(b); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.color = android.graphics.Color.WHITE; c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 44f, 44f, p); p.color = 0xFFEDEDF0.toInt()
            fun put(s: android.text.StaticLayout, x: Int, y: Int) { c.save(); c.translate(x.toFloat(), y.toFloat()); s.draw(c); c.restore() }
            var y = pad; if (head != null) { put(head, pad, y); y += head.height + pad }
            rows.forEach { r -> c.drawRoundRect(pad.toFloat(), y.toFloat(), (w - pad).toFloat(), (y + r.height + 56).toFloat(), 26f, 26f, p); put(r, 2 * pad, y + 28); y += r.height + 76 } }
    }
}
private val inks = listOf(Color.White, Color.Black, Color(0xFFFF3B5C), Color(0xFFFF9500), Color(0xFFFFD60A), Color(0xFF34C759), Color(0xFF32ADE6), Color(0xFF5E5CE6), Color(0xFFBF5AF2), Color(0xFFFF7AB6))

/** What people can touch on the story, and who may see it, as the core takes it. */
private fun extras(marks: List<Shown>, close: Boolean): String {
    fun at(m: Shown) = JSONObject().put("x", m.mid.x.toDouble()).put("y", (m.mid.y / TALL).toDouble()).put("w", m.wide.toDouble()).put("h", (m.high / TALL).toDouble()).put("turn", (((m.angle % 360) + 360) % 360 / 360).toDouble())
    val named = org.json.JSONArray(); val polls = org.json.JSONArray(); val questions = org.json.JSONArray()
    marks.forEach { m -> val s = m.say ?: return@forEach; val a = s.answers
        if (s.person.isNotEmpty()) named.put(at(m).put("id", s.person)) else if (a != null) (if (a.isEmpty()) questions else polls).put(at(m).put("text", s.text).put("options", org.json.JSONArray(a))) }
    return JSONObject().put("close", close).put("mentions", named).put("polls", polls).put("questions", questions).toString()
}
/** Those that become part of the picture. */
private fun drawn(marks: List<Shown>) = marks.filter { it.say?.answers == null }

/** The height of the page in its widths. */
private const val TALL = 16f / 9
private fun spun(p: Offset, degrees: Float): Offset { val a = Math.toRadians(degrees.toDouble()); val c = Math.cos(a).toFloat(); val s = Math.sin(a).toFloat(); return Offset(p.x * c - p.y * s, p.x * s + p.y * c) }

/** The ways to divide the page for so many photos: bands from top to bottom ('r') or from left to right ('c'), each "how thick / how many in it". */
private fun layouts(n: Int): List<List<RectF>> = when (n) {
    0, 1 -> listOf("r1/1")
    2 -> listOf("r1/1 1/1", "c1/1 1/1", "r2/1 1/1", "r1/1 2/1")
    3 -> listOf("r2/1 1/2", "r1/1 1/1 1/1", "r1/2 2/1", "c1/1 1/2", "c1/2 1/1", "c1/1 1/1 1/1")
    4 -> listOf("r1/2 1/2", "r2/1 1/3", "r1/1 1/1 1/1 1/1", "c2/1 1/3", "r1/1 1/2 1/1", "c1/2 1/2")
    5 -> listOf("r1/2 1/3", "r1/1 1/2 1/2", "r1/2 1/1 1/2", "c1/2 1/3", "r2/1 1/4")
    else -> listOf("r1/2 1/2 1/2", "r1/3 1/3", "r1/1 1/2 1/3", "r1/2 2/1 1/3", "c1/3 1/3", "c1/2 1/2 1/2")
}.distinct().map { d ->
    val bands = d.drop(1).split(' ').map { b -> b.split('/').let { it[0].toFloat() to it[1].toInt() } }; val all = bands.map { it.first }.sum(); var from = 0f
    bands.flatMap { (thick, many) -> val a = from / all; from += thick; val b = from / all
        (0 until many).map { i -> val x = i / many.toFloat(); val y = (i + 1) / many.toFloat(); if (d[0] == 'r') RectF(x, a, y, b) else RectF(a, x, b, y) } }
}
/** The cells on a page of [w] x [h] with [gap] between them and around them. */
private fun cells(l: List<RectF>, w: Float, h: Float, gap: Float) = l.map { RectF(gap / 2 + it.left * (w - gap) + gap / 2, gap / 2 + it.top * (h - gap) + gap / 2, gap / 2 + it.right * (w - gap) - gap / 2, gap / 2 + it.bottom * (h - gap) - gap / 2) }

/** Draws the page; [gap] and [round] are parts of its width. Without a layout the photos lie loose, one over the other. */
private fun page(c: android.graphics.Canvas, w: Float, h: Float, shots: List<Shown>, l: List<RectF>?, gap: Float, round: Float, back: Int) {
    c.drawRect(0f, 0f, w, h, android.graphics.Paint().apply { color = back })
    val pen = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
    fun round(r: RectF) = android.graphics.Path().apply { addRoundRect(r, round * w, round * w, android.graphics.Path.Direction.CW) }
    if (l == null) { loose(c, w, shots) { if (round > 0) c.clipPath(round(it)) }; return }
    cells(l, w, h, gap * w).forEachIndexed { i, cell -> val s = shots.getOrNull(i) ?: return@forEachIndexed
        c.save(); c.clipPath(round(cell))
        c.drawBitmap(s.pic, null, s.at(cell), pen); c.restore() }
}

private fun loose(c: android.graphics.Canvas, w: Float, l: List<Shown>, cut: (RectF) -> Unit = {}) {
    val pen = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
    l.sortedBy { it.level }.forEach { s ->
        val x = s.mid.x * w; val y = s.mid.y * w; val a = s.wide * w / 2; val b = s.high * w / 2; val r = RectF(x - a, y - b, x + a, y + b)
        c.save(); c.rotate(s.angle, x, y); cut(r); c.drawBitmap(s.pic, null, r, pen); c.restore() }
}

private val backs = listOf(Color.Black, Color.White, Color(0xFF8E8E93), Color(0xFFF5E6D3), Color(0xFFF7B6C8), Color(0xFFB39DDB), Color(0xFF90CAF9), Color(0xFFA5D6A7), Color(0xFFFFCC80), Color(0xFF1B2A49))
private const val MOST = 6

/** A new story: a video, or up to six photos, moved freely on the page or in a collage layout; with a song if wanted, for everyone or for the close friends. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun StoryMaker(accId: String, close: () -> Unit) {
    val scope = rememberCoroutineScope(); val files = Engine.appContext().contentResolver
    val shots = remember { mutableStateListOf<Shown>() }
    var film by remember { mutableStateOf<Uri?>(null) }; var cover by remember { mutableStateOf<Bitmap?>(null) }
    var song by remember { mutableStateOf<JSONObject?>(null) }
    var friends by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    // -1: no layout, the photos lie loose
    var look by remember { mutableIntStateOf(-1) }; var gap by remember { mutableFloatStateOf(0.012f) }; var round by remember { mutableFloatStateOf(0f) }
    var back by remember { mutableStateOf(Color.Black) }; var held by remember { mutableIntStateOf(-1) }
    var choosing by remember { mutableStateOf(false) }
    /** Words, emojis and people on top of it all, and the one that is chosen. */
    val marks = remember { mutableStateListOf<Shown>() }; var mark by remember { mutableStateOf<Shown?>(null) }
    /** Words being written: the mark that is changed, or null within it for a new one. */
    var writing by remember { mutableStateOf<Pair<Shown?, Say>?>(null) }; var naming by remember { mutableStateOf(false) }; var emojis by remember { mutableStateOf(false) }
    fun put(say: Say, old: Shown? = null) {
        val new = Shown(say.ink(), say)
        // Instagram takes one poll and one question
        if (old == null && say.answers != null) marks.removeAll { m -> m.say?.answers?.let { it.isEmpty() == say.answers.isEmpty() } == true }
        if (say.answers != null) { new.wide = old?.wide ?: 0.66f; new.mid = old?.mid ?: Offset(0.5f, TALL * 0.55f); new.turn = old?.turn ?: 0f; old?.let { marks.remove(it) } }
        else if (old == null) { new.wide = (new.pic.width / 1300f).coerceIn(0.12f, 0.9f); new.mid = Offset(0.5f, TALL * (0.4f + 0.07f * (marks.size % 5))) }
        else { new.mid = old.mid; new.turn = old.turn; new.wide = (old.wide * new.pic.width / old.pic.width * (if (old.say!!.big == say.big) 1f else 0.6f)).coerceIn(0.12f, 1.2f); marks.remove(old) }
        new.level = (marks.maxOfOrNull { it.level } ?: 0) + 1; marks.add(new); mark = new; held = -1
    }
    fun say(t: String?) = Toast.makeText(Engine.appContext(), t ?: L("Did not work"), Toast.LENGTH_LONG).show()
    /** Spreads the photos from [from] on over the page. */
    fun spread(from: Int) { val l = cells(layouts(shots.size)[0], 1f, TALL, if (shots.size > 1) 0.04f else 0f); for (i in from until shots.size) { shots[i].put(l[i]); shots[i].level = i + 1 + (shots.maxOfOrNull { it.level } ?: 0) } }
    fun took(l: List<Uri>) {
        if (l.isEmpty()) { if (shots.isEmpty() && film == null) close(); return }
        scope.launch {
            busy = true
            val (films, photos) = l.partition { files.getType(it)?.startsWith("video") == true }
            if (films.isNotEmpty() && (photos.isNotEmpty() || shots.isNotEmpty() || films.size > 1)) say(L("A collage takes photos only"))
            if (photos.isEmpty() && shots.isEmpty()) {
                film = films.first()
                cover = withContext(Dispatchers.IO) { runCatching { val r = android.media.MediaMetadataRetriever(); try { r.setDataSource(Engine.appContext(), films.first()); r.getFrameAtTime(0) } finally { r.release() } }.getOrNull() }
            } else if (photos.isNotEmpty()) {
                film = null; cover = null
                val had = shots.size
                photos.take(MOST - had).forEach { u -> withContext(Dispatchers.IO) { runCatching { decoded(u, 1600) } }.onSuccess { shots.add(Shown(it)) }.onFailure { say(it.message) } }
                // one alone filled the page; what was moved by hand stays where it is
                spread(if (had == 1) 0 else had); if (look >= 0) look = 0; held = -1
            }
            busy = false
            if (shots.isEmpty() && film == null) close()
        }
    }
    val one = rememberLauncherForActivityResult(PickVisualMedia()) { took(listOfNotNull(it)) }
    val many = rememberLauncherForActivityResult(PickMultipleVisualMedia(MOST)) { took(it) }
    // the system's own picker for several wants at least two places
    fun choose() = if (shots.isEmpty()) many.launch(PickVisualMediaRequest(PickVisualMedia.ImageAndVideo))
        else if (MOST - shots.size == 1) one.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) else many.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    LaunchedEffect(Unit) { choose() }
    val ways = remember(shots.size) { layouts(shots.size) }; val way = if (look < 0 || shots.size < 2) null else ways.getOrElse(look) { ways[0] }
    /** The story drawn and packed, so that it only has to be sent. */
    suspend fun ready(): IgReady {
        val source = film; val top = drawn(marks); val more = extras(marks, friends)
        val jpg = if (source != null) null else withContext(Dispatchers.Default) {
            val out = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
            page(android.graphics.Canvas(out), 1080f, 1920f, shots.toList(), way, gap, round, back.toArgb()); loose(android.graphics.Canvas(out), 1080f, top)
            ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
        }
        // a video, and a photo with a song, go out as a film
        if (jpg != null && song == null) return IgReady("story", "", "", more, listOf(Triple(jpg, 1080, 1920)))
        val over = if (source == null || top.isEmpty()) null else Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888).also { loose(android.graphics.Canvas(it), 1080f, top) }
        val made = igVideo(source ?: withContext(Dispatchers.IO) { val f = File(Engine.appContext().cacheDir, "story.jpg"); f.writeBytes(jpg!!); Uri.fromFile(f) }, source == null, true, song, over)
        return try { withContext(Dispatchers.IO) { IgReady("story", "", "", more, film = made.readBytes(), cover = igCover(made)) } } finally { made.delete() }
    }
    /** Shares it, or keeps it until [at]. */
    fun share(at: Long) {
        busy = true; held = -1; mark = null
        scope.launch {
            val r = runCatching { val it = ready()
                if (at > 0) { val id = java.util.UUID.randomUUID().toString().take(8); val rest = withContext(Dispatchers.IO) { Planned.write(id, it) }; Planned.add(id, accId, it, rest, at) }
                else withContext(Dispatchers.IO) { it.send(accId) } }
            busy = false
            r.onSuccess { say(L(if (at > 0) "Scheduled" else "Shared")); close() }.onFailure { say(it.message?.let { m -> L(m) }) }
        }
    }
    var timing by remember { mutableStateOf(false) }; var asking by remember { mutableStateOf<Pair<Shown?, Say>?>(null) }
    /** Opens what stands on [m] to change it. */
    fun change(m: Shown) { val s = m.say ?: return; if (s.answers != null) asking = m to s else if (s.person.isEmpty()) writing = m to s }
    androidx.compose.ui.window.Dialog({ if (!busy) close() }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        if (choosing) CloseFriends(accId) { choosing = false }
        if (timing) DateTimeDialog({ timing = false }) { timing = false; share(it) }
        asking?.let { (old, say) -> AskDialog(say, { asking = null }) { asking = null; put(it, old) } }
        if (naming) IgFindOne(accId, L("Whom do you want to mention?"), { naming = false }) { p -> naming = false; if (marks.none { it.say?.person == p.id }) put(Say("@" + p.user, Color.Black, true, p.id)) }
        writing?.let { (old, say) -> SayDialog(say, { writing = null }) { writing = null; put(it, old) } }
        if (emojis) Amoled { androidx.compose.material3.ModalBottomSheet({ emojis = false }, containerColor = Color.Black, contentColor = Color.White) { EmojiKeys(Modifier.fillMaxWidth().height(340.dp)) { emojis = false; put(Say(it, Color.White, false)) } } }
        CompositionLocalProvider(LocalContentColor provides Color.White) { Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ if (!busy) close() }) { Icon(Icons.Outlined.Close, L("Close")) }
                Text(L("New story"), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                if (busy) WaitRing(Modifier.padding(end = 16.dp).size(24.dp), strokeWidth = 2.dp, color = Color.White)
                else IconButton({ timing = true }, enabled = shots.isNotEmpty() || film != null) { Icon(Icons.Outlined.Schedule, L("Schedule")) }
                if (!busy) OutlinedButton({ share(0L) }, Modifier.padding(end = 12.dp), enabled = shots.isNotEmpty() || film != null) { Text(L(if (friends) "Close friends" else "Share"), color = if (friends) Color(0xFF3FCB6B) else Color.White) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                BoxWithConstraints(Modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(14.dp)).clipToBounds().border(1.dp, Color(0xFF2A2A2A), RoundedCornerShape(14.dp))
                    // a finger on a word moves it, whatever lies below; everything else gets what is left
                    .pointerInput(busy) { if (!busy) awaitEachGesture {
                        val first = awaitFirstDown(false, PointerEventPass.Initial); val hit = marks.filter { it.under(first.position / size.width.toFloat()) }.maxByOrNull { it.level }
                        if (hit == null) { mark = null; return@awaitEachGesture }
                        first.consume(); val again = mark === hit; mark = hit; held = -1; hit.level = marks.maxOf { it.level } + 1
                        var moved = false; var path = Offset.Zero
                        do {
                            val e = awaitPointerEvent(PointerEventPass.Initial); val pan = e.calculatePan(); path += pan
                            if (!moved && (e.changes.count { it.pressed } > 1 || path.getDistance() > viewConfiguration.touchSlop)) moved = true
                            if (moved) { val at = e.calculateCentroid(useCurrent = false); if (at != Offset.Unspecified) hit.move(at / size.width.toFloat(), pan / size.width.toFloat(), e.calculateZoom(), e.calculateRotation()) }
                            e.changes.forEach { it.consume() }
                        } while (e.changes.any { it.pressed })
                        if (!moved && again) change(hit)
                    } }) {
                    val dense = LocalDensity.current; val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
                    if (film != null) { cover?.let { androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }; Text(L("Video"), Modifier.align(Alignment.BottomCenter).padding(10.dp)) }
                    else {
                        Canvas(Modifier.fillMaxSize()) { drawIntoCanvas { page(it.nativeCanvas, size.width, size.height, shots, way, gap, round, back.toArgb()) } }
                        if (way == null) Canvas(Modifier.fillMaxSize().pointerInput(busy) { if (!busy) awaitEachGesture {
                            val start = awaitFirstDown(); val p = start.position / size.width.toFloat()
                            val hit = shots.filter { it.under(p) }.maxByOrNull { it.level }
                            // fingers beside the photos move the chosen one, or the only one
                            val mine = hit ?: shots.getOrNull(held) ?: shots.singleOrNull() ?: return@awaitEachGesture
                            if (hit != null) { held = shots.indexOf(hit); hit.level = shots.maxOf { it.level } + 1 }
                            var moved = false; var way = Offset.Zero
                            do {
                                val e = awaitPointerEvent(); val pan = e.calculatePan(); way += pan
                                if (!moved && (e.changes.count { it.pressed } > 1 || way.getDistance() > viewConfiguration.touchSlop)) moved = true
                                if (moved) { val at = e.calculateCentroid(useCurrent = false)
                                    if (at != Offset.Unspecified) mine.move(at / size.width.toFloat(), pan / size.width.toFloat(), e.calculateZoom(), e.calculateRotation())
                                    e.changes.forEach { it.consume() } }
                            } while (e.changes.any { it.pressed })
                            if (!moved && hit == null) held = -1
                        } }) {
                            // the frame around the chosen one is only for the eye, not for the story
                            shots.getOrNull(held)?.takeIf { shots.size > 1 }?.let { s -> val x = s.mid * size.width; val b = androidx.compose.ui.geometry.Size(s.wide * size.width, s.high * size.width)
                                rotate(s.angle, x) { drawRect(Color.White, Offset(x.x - b.width / 2, x.y - b.height / 2), b, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())) } }
                        } else cells(way, w, h, gap * w).forEachIndexed { i, cell -> val s = shots.getOrNull(i) ?: return@forEachIndexed
                            val room by rememberUpdatedState(cell); val mine by rememberUpdatedState(s); val place by rememberUpdatedState(i)
                            Box(with(dense) { Modifier.offset(cell.left.toDp(), cell.top.toDp()).size(cell.width().toDp(), cell.height().toDp()) }
                                .then(if (held == i) Modifier.border(2.dp, Color.White) else Modifier)
                                .pointerInput(busy) { if (!busy) detectTapGestures {
                                    val from = held
                                    if (from in shots.indices && from != place) { val x = shots[from]; shots[from] = shots[place]; shots[place] = x; held = -1 } else held = if (from == place) -1 else place
                                } }
                                .pointerInput(busy) { if (!busy) detectTransformGestures { at, pan, by, _ ->
                                    val x = mine; val c = room; val z = (x.zoom * by).coerceIn(1f, 6f)
                                    val was = x.at(c); val now = Offset(was.centerX() - c.centerX(), was.centerY() - c.centerY())
                                    val finger = at - Offset(c.width() / 2, c.height() / 2)
                                    x.off = (finger - (finger - now) * (z / x.zoom) + pan) / c.width(); x.zoom = z
                                } })
                        }
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        drawIntoCanvas { loose(it.nativeCanvas, size.width, marks) }
                        mark?.let { s -> val x = s.mid * size.width; val b = androidx.compose.ui.geometry.Size(s.wide * size.width, s.high * size.width)
                            rotate(s.angle, x) { drawRect(Color.White, Offset(x.x - b.width / 2, x.y - b.height / 2), b, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())) } }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                if (film != null || shots.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val m = mark
                    if (m == null) listOf<Pair<String, () -> Unit>>("Add text" to { writing = null to Say("", Color.White, false) }, "Emoji" to { emojis = true }, "Mention" to { naming = true },
                        "Poll" to { asking = null to Say("", Color.Black, true, answers = listOf("", "")) }, "Question" to { asking = null to Say("", Color.Black, true, answers = emptyList()) }).forEach { (t, f) -> TextButton(f, enabled = !busy) { Text(L(t), color = Color.White) } }
                    else {
                        if (m.say!!.person.isEmpty()) TextButton({ change(m) }, enabled = !busy) { Text(L("Edit"), color = Color.White) }
                        else TextButton({ put(Say(m.say.text, if (m.say.tint == Color.Black) Color.White else Color.Black, true, m.say.person), m) }, enabled = !busy) { Text(L("Color"), color = Color.White) }
                        TextButton({ marks.remove(m); mark = null }, enabled = !busy) { Text(L("Remove"), color = Color.White) }
                        TextButton({ mark = null }) { Text(L("Done"), color = Color.White) }
                    }
                }
                if (film != null) TextButton({ choose() }, Modifier.padding(horizontal = 8.dp), enabled = !busy) { Text(L("Pick another"), color = Color.White) }
                if (film == null && shots.isNotEmpty()) {
                    val now = shots.getOrNull(held)
                    Text(L(if (way != null) "Drag and pinch to fit. Tap a photo, then another one to swap them." else "Drag a photo anywhere, size and turn it with two fingers"), Modifier.padding(horizontal = 16.dp), color = Color(0xFF9A9A9E), fontSize = 12.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (shots.size < MOST) TextButton({ choose() }, enabled = !busy) { Text(L("Add photos"), color = Color.White) }
                        val turned = now ?: shots.singleOrNull()
                        if (turned != null) TextButton({ if (way == null) { turned.turn = turned.angle + 90f; return@TextButton }; val b = turned.pic; turned.pic = Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(90f) }, true); turned.zoom = 1f; turned.off = Offset.Zero }, enabled = !busy) { Text(L("Rotate"), color = Color.White) }
                        if (now != null && shots.size > 1) TextButton({ shots.remove(now); held = -1; if (look >= 0) look = 0 }, enabled = !busy) { Text(L("Remove"), color = Color.White) }
                    }
                    if (shots.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)).border(if (way == null) 2.dp else 1.dp, if (way == null) Color.White else Color(0xFF4A4A4E), RoundedCornerShape(6.dp)).clickable(enabled = !busy) { look = -1; held = -1 }, contentAlignment = Alignment.Center) { Text(L("Loose"), fontSize = 13.sp) }
                        ways.forEachIndexed { i, l -> Canvas(Modifier.size(34.dp, 56.dp).clip(RoundedCornerShape(6.dp)).border(if (i == look) 2.dp else 1.dp, if (i == look) Color.White else Color(0xFF4A4A4E), RoundedCornerShape(6.dp)).clickable(enabled = !busy) { look = i; held = -1 }.padding(4.dp)) {
                            cells(l, size.width, size.height, 2.dp.toPx()).forEach { drawRect(if (i == look) Color.White else Color(0xFF8E8E93), Offset(it.left, it.top), androidx.compose.ui.geometry.Size(it.width(), it.height())) } } }
                    }
                    if (shots.size > 1) {
                        listOf(Triple("Gap", gap / 0.05f) { v: Float -> gap = v * 0.05f }, Triple("Corners", round / 0.08f) { v: Float -> round = v * 0.08f }).drop(if (way == null) 1 else 0).forEach { (n, v, set) -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(L(n), Modifier.width(76.dp), fontSize = 14.sp); Slider(v, set, Modifier.weight(1f), enabled = !busy) } }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        backs.forEach { c -> Box(Modifier.size(30.dp).clip(CircleShape).background(c).border(if (c == back) 3.dp else 1.dp, if (c == back) Color(0xFF3FCB6B) else Color(0xFF5A5A5E), CircleShape).clickable(enabled = !busy) { back = c }) }
                    }
                }
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { SongPicker(accId, song) { song = it } }
                SwitchRow(Icons.Outlined.Group, L("Close friends only"), null, friends) { if (!busy) friends = it }
                TextButton({ choosing = true }, Modifier.padding(start = 8.dp), enabled = !busy) { Text(L("Choose close friends"), color = Color.White) }
            }
        } }
    }
}

/** The words, their colour, and whether they stand on a plate. */
@Composable
private fun SayDialog(say: Say, close: () -> Unit, done: (Say) -> Unit) {
    var text by remember { mutableStateOf(say.text) }; var tint by remember { mutableStateOf(say.tint) }; var plate by remember { mutableStateOf(say.plate) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); runCatching { focus.requestFocus() } }
    Amoled { androidx.compose.material3.AlertDialog(close, containerColor = Color(0xFF111111), title = { Text(L("Text")) }, text = { Column {
        androidx.compose.material3.OutlinedTextField(text, { text = it.take(300) }, Modifier.fillMaxWidth().focusRequester(focus), maxLines = 5, placeholder = { Text(L("Write something")) })
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            inks.forEach { c -> Box(Modifier.size(30.dp).clip(CircleShape).background(c).border(if (c == tint) 3.dp else 1.dp, if (c == tint) Color(0xFF3FCB6B) else Color(0xFF5A5A5E), CircleShape).clickable { tint = c }) }
        }
        SwitchRow(Icons.Outlined.FormatColorFill, L("Background"), null, plate) { plate = it }
    } }, confirmButton = { TextButton({ done(Say(text.trim(), tint, plate)) }, enabled = text.isNotBlank()) { Text(L("Done")) } }, dismissButton = { TextButton(close) { Text(L("Cancel")) } }) }
}

/** The question and, for a poll, its two to four answers. */
@Composable
private fun AskDialog(say: Say, close: () -> Unit, done: (Say) -> Unit) {
    val poll = say.answers!!.isNotEmpty(); var text by remember { mutableStateOf(say.text) }; val answers = remember { mutableStateListOf<String>().apply { addAll(say.answers) } }
    val full = answers.map { it.trim() }.filter { it.isNotEmpty() }
    Amoled { androidx.compose.material3.AlertDialog(close, containerColor = Color(0xFF111111), title = { Text(L(if (poll) "Poll" else "Question")) }, text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.OutlinedTextField(text, { text = it.take(90) }, Modifier.fillMaxWidth(), maxLines = 3, placeholder = { Text(L(if (poll) "Your question (may stay empty)" else "Ask me something")) })
        answers.forEachIndexed { i, a -> androidx.compose.material3.OutlinedTextField(a, { answers[i] = it.take(30) }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(L("Answer %d").format(i + 1)) }) }
        if (poll && answers.size < 4) TextButton({ answers.add("") }) { Text(L("Add an answer"), color = Color.White) }
        Text(L("Instagram draws this itself, so it may look a little different there. You see what comes in under \"Seen by\"."), color = Color(0xFF9A9A9E), fontSize = 12.sp)
    } }, confirmButton = { TextButton({ done(Say(text.trim(), Color.Black, true, answers = full)) }, enabled = if (poll) full.size > 1 else text.isNotBlank()) { Text(L("Done")) } }, dismissButton = { TextButton(close) { Text(L("Cancel")) } }) }
}
