package app.booper.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.PathParser

/**
 * Avatars for people who have no photo, without colour. Every part is path data in a square of 100. Two kinds: a simple
 * filled figure on a grey of choice with one thing that tells it apart (3 numbers), and a detailed line drawing (5 numbers).
 */
object Faces {
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    const val LETTERS = 0
    const val SIMPLE = 1
    const val DRAWN = 2
    const val COLOUR = 3
    private var read: Int? by mutableStateOf(null)
    /** What people without a photo are shown as. */
    var style: Int
        get() = read ?: sp().getInt("faceStyle", LETTERS)
        set(v) { read = v; sp().edit().putInt("faceStyle", v).apply() }

    private val grounds = intArrayOf(0xFF000000.toInt(), 0xFF1C1C1E.toInt(), 0xFF3A3A3C.toInt(), 0xFF636366.toInt(), 0xFFAEAEB2.toInt(), 0xFFF2F2F7.toInt(),
        0xFFE5484D.toInt(), 0xFFF76808.toInt(), 0xFFD9A400.toInt(), 0xFF30A46C.toInt(), 0xFF12A594.toInt(), 0xFF0090FF.toInt(), 0xFF6E56CF.toInt(), 0xFFD6409F.toInt())
    /** From here on the backgrounds are colours; before it greys. */
    private const val GREYS = 6
    private const val SHOULDERS = "M17 100 C19 74 35 65 50 65 C65 65 81 74 83 100 Z"
    private const val HEAD = "M32 40 a18 19 0 1 0 36 0 a18 19 0 1 0 -36 0 Z"
    /** Neither, short hair, long hair, a bun, curls: drawn behind the head, then on it. */
    private val behind = listOf("", "", "M28 40 C26 12 74 12 72 40 L76 68 H24 Z", "M41 17 a9 9 0 1 1 18 0 a9 9 0 1 1 -18 0 Z",
        "M50 14 q10 -6 16 3 q11 1 9 12 q8 8 0 16 q2 10 -9 11 H34 q-11 -1 -9 -11 q-8 -8 0 -16 q-2 -11 9 -12 q6 -9 16 -3 Z")
    private val above = listOf("", "M32 38 C30 14 68 14 68 38 C60 36 54 32 52 27 C46 34 40 37 32 38 Z", "M32 38 C32 16 68 16 68 38 C58 34 50 28 46 24 C43 31 38 36 32 38 Z",
        "M32 37 C32 16 68 16 68 37 C60 27 40 27 32 37 Z", "M33 34 C34 18 66 18 67 34 C58 29 42 29 33 34 Z")
    /** Nothing, cap, beanie, brimmed hat, glasses, sunglasses, headphones, bow tie. */
    private val extras = listOf("",
        "M31 31 C31 10 69 10 69 31 Z M60 26 H86 Q86 32 78 32 H60 Z",
        "M30 33 C30 8 70 8 70 33 Z M30 27 H70 V35 H30 Z M45 12 a5 5 0 1 1 10 0 a5 5 0 1 1 -10 0 Z",
        "M20 28 H80 V33 H20 Z M34 30 L37 11 Q50 7 63 11 L66 30 Z",
        "M34 40 a7.5 7.5 0 1 0 15 0 a7.5 7.5 0 1 0 -15 0 Z M51 40 a7.5 7.5 0 1 0 15 0 a7.5 7.5 0 1 0 -15 0 Z",
        "M33 35 H49 Q49 48 41 48 Q33 48 33 35 Z M51 35 H67 Q67 48 59 48 Q51 48 51 35 Z M47 36 H53 V39 H47 Z",
        "M29 40 C29 8 71 8 71 40 L66 40 C66 14 34 14 34 40 Z M26 36 H35 V54 H26 Z M65 36 H74 V54 H65 Z",
        "M50 74 L36 66 V82 Z M50 74 L64 66 V82 Z")

    private val heads = listOf(
        "M33 40 a17 19 0 1 0 34 0 a17 19 0 1 0 -34 0 Z",
        "M34 30 Q34 21 44 21 H56 Q66 21 66 30 V46 Q66 60 50 60 Q34 60 34 46 Z",
        "M33 38 C33 15 67 15 67 38 C67 52 57 61 50 61 C43 61 33 52 33 38 Z")
    private val tops = listOf(
        "",
        "M33 36 C30 16 66 12 68 36 C58 34 52 29 50 24 C46 31 40 35 33 36 Z",
        "M33 37 C29 12 71 12 67 37 M33 30 C27 46 29 58 24 68 M67 30 C73 46 71 58 76 68",
        "M32 31 C32 11 68 11 68 31 Z M62 31 H83",
        "M31 32 C31 9 69 9 69 32 Z M31 26 H69 M47 12 a3.5 3.5 0 1 1 6 0",
        "M22 29 H34 L37 12 Q50 8 63 12 L66 29 H78 Z M35 23 H65",
        "M33 36 C30 17 70 17 67 36 M43 20 a8 8 0 1 1 14 0",
        "M33 36 q-8 -5 0 -11 q-3 -10 8 -9 q3 -8 11 -4 q9 -5 11 4 q11 0 8 10 q7 6 -4 11 q-4 -12 -17 -12 q-13 0 -17 11 Z")
    private val glasses = listOf(
        "",
        "M36 40 a7 7 0 1 0 14 0 a7 7 0 1 0 -14 0 M50 40 a7 7 0 1 0 14 0 a7 7 0 1 0 -14 0",
        "M36 35 H48 V45 H36 Z M52 35 H64 V45 H52 Z M48 39 H52",
        "M35 36 H49 Q49 46 42 46 Q35 46 35 36 Z M51 36 H65 Q65 46 58 46 Q51 46 51 36 Z")
    private val mouths = listOf(
        "M43 50 Q50 56 57 50",
        "M44 52 H56",
        "M44 50 Q50 60 56 50 Z",
        "M39 53 Q44 46 50 50 Q56 46 61 53 Q55 54 50 51 Q45 54 39 53 Z",
        "M34 44 C34 70 66 70 66 44 C61 54 56 48 50 49 C44 48 39 54 34 44 Z")
    private val clothes = listOf(
        "M18 100 C20 74 34 68 42 66 Q50 75 58 66 C66 68 80 74 82 100",
        "M18 100 C20 74 34 68 42 66 L50 74 L58 66 C66 68 80 74 82 100 M42 66 L38 78 L50 74 L62 78 L58 66 M50 74 V100",
        "M18 100 C20 74 30 66 40 63 Q50 82 60 63 C70 66 80 74 82 100 M45 75 V87 M55 75 V87",
        "M18 100 C20 74 34 68 42 66 Q50 75 58 66 C66 68 80 74 82 100 M24 83 H76 M20 93 H80",
        "M18 100 C20 74 34 68 42 66 L50 72 L58 66 C66 68 80 74 82 100 M50 72 L46 78 L50 96 L54 78 Z")

    /** How many there are of each part. Simple: background, person, extra. Drawn: head, hair or hat, glasses, mouth, clothes. */
    fun counts(style: Int) = if (style != DRAWN) listOf(grounds.size, behind.size, extras.size) else listOf(heads.size, tops.size, glasses.size, mouths.size, clothes.size)

    /** The face a name gets by itself, the same every time. */
    fun of(name: String, style: Int = this.style): IntArray {
        var h = Engine.hash(name.trim().lowercase()).hashCode().toLong() and 0xffffffffL
        val n = counts(style)
        val f = IntArray(n.size) { i -> (h % n[i]).toInt().also { h /= n[i] } }
        // by itself a figure stays on the darker greys, or on a colour
        if (style == SIMPLE) f[0] %= 4
        if (style == COLOUR) f[0] = GREYS + f[0] % (grounds.size - GREYS)
        return f
    }

    private fun simple(c: Canvas, face: IntArray) {
        val ground = Math.floorMod(face[0], grounds.size)
        val colour = ground >= GREYS
        val dark = ground < 4 || colour
        fun paint(v: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = v }
        val back = paint(grounds[ground])
        val skin = paint(if (dark) 0xFFF2F2F7.toInt() else 0xFF1C1C1E.toInt())
        val soft = paint(if (colour) 0xFF1C1C1E.toInt() else if (dark) 0xFF8E8E93.toInt() else 0xFF48484A.toInt())
        val gap = Paint(back).apply { style = Paint.Style.STROKE; strokeWidth = 2.4f; strokeJoin = Paint.Join.ROUND }
        fun part(d: String, p: Paint) {
            if (d.isEmpty()) return
            val path = PathParser.createPathFromPathData(d) ?: return
            c.drawPath(path, p); c.drawPath(path, gap)
        }
        c.drawRect(0f, 0f, 100f, 100f, back)
        val who = Math.floorMod(face[1], behind.size)
        val extra = Math.floorMod(face[2], extras.size)
        part(behind[who], soft)
        part(SHOULDERS, skin)
        part(HEAD, skin)
        // a hat takes the place of the hair on top
        if (extra !in 1..3) part(above[who], soft)
        when (extra) {
            4 -> PathParser.createPathFromPathData(extras[4])?.let { c.drawPath(it, Paint(soft).apply { style = Paint.Style.STROKE; strokeWidth = 3.4f }); c.drawLine(49f, 39f, 51f, 39f, Paint(soft).apply { strokeWidth = 3.4f }) }
            else -> part(extras[extra], soft)
        }
    }

    fun draw(c: Canvas, size: Float, face: IntArray) {
        if (face.size == 3) { c.save(); c.scale(size / 100f, size / 100f); simple(c, face); c.restore(); return }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Color.WHITE }
        val black = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        fun part(d: String, fill: Paint? = black) {
            if (d.isEmpty()) return
            val p = PathParser.createPathFromPathData(d) ?: return
            // only a closed shape hides what is behind it
            if (fill != null && d.trimEnd().endsWith("Z")) c.drawPath(p, fill)
            c.drawPath(p, line)
        }
        fun pick(l: List<String>, i: Int) = l[Math.floorMod(face.getOrElse(i) { 0 }, l.size)]
        c.save()
        c.scale(size / 100f, size / 100f)
        c.drawRect(0f, 0f, 100f, 100f, black)
        c.scale(0.94f, 0.94f, 50f, 50f)
        part(pick(clothes, 4))
        part(pick(heads, 0))
        c.drawCircle(43f, 40f, 2.4f, white); c.drawCircle(57f, 40f, 2.4f, white)
        val mouth = Math.floorMod(face.getOrElse(3) { 0 }, mouths.size)
        part(mouths[mouth], if (mouth == 3) white else black)
        val g = Math.floorMod(face.getOrElse(2) { 0 }, glasses.size)
        part(glasses[g], if (g == 3) white else null)
        part(pick(tops, 1))
        c.restore()
    }

    fun bitmap(face: IntArray, size: Int = 256): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), size.toFloat(), face) }

    /** The face the user put together for a chat, to go on from there next time. */
    fun chosen(key: String): IntArray? = sp().getString("face_$key", null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 || it.size == 5 }?.toIntArray()
    fun keep(key: String, face: IntArray) {
        Engine.setAvatarOverride(key, java.io.ByteArrayOutputStream().also { bitmap(face).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())
        sp().edit().putString("face_$key", face.joinToString(",")).apply()
    }
}
