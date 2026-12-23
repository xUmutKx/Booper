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
 * Drawn avatars, white lines on black, for people who have no photo. Every part is path data in a square of 100;
 * a face is one choice of each part, told apart by its hat, glasses or clothes.
 */
object Faces {
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    private var read: Boolean? by mutableStateOf(null)
    /** Whether people without a photo are drawn instead of shown by their letters. */
    var on: Boolean
        get() = read ?: sp().getBoolean("drawnFaces", false)
        set(v) { read = v; sp().edit().putBoolean("drawnFaces", v).apply() }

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

    /** How many there are of each part, in the order a face is written: head, hair or hat, glasses, mouth, clothes. */
    val counts = listOf(heads.size, tops.size, glasses.size, mouths.size, clothes.size)

    /** The face a name gets by itself, the same every time. */
    fun of(name: String): IntArray {
        var h = Engine.hash(name.trim().lowercase()).hashCode().toLong() and 0xffffffffL
        return IntArray(counts.size) { i -> (h % counts[i]).toInt().also { h /= counts[i] } }
    }

    fun draw(c: Canvas, size: Float, face: IntArray) {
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
    fun chosen(key: String): IntArray? = sp().getString("face_$key", null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == counts.size }?.toIntArray()
    fun keep(key: String, face: IntArray) {
        Engine.setAvatarOverride(key, java.io.ByteArrayOutputStream().also { bitmap(face).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())
        sp().edit().putString("face_$key", face.joinToString(",")).apply()
    }
}
