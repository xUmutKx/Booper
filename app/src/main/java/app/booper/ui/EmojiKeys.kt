package app.booper.ui

import android.graphics.Paint
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Extra
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** All emoji this phone can draw, by kind. Made from the ranges of Unicode, so nothing has to be shipped. */
internal object AllEmoji {
    private val kinds = listOf(
        "😀" to "1F600-1F644 1F910-1F917 1F920-1F92F 1F970-1F97A 1F9D0 1FAE0-1FAE9 1F648-1F64A 1F47B-1F480 1F4A9 1F916 2764! 1FA77 1F9E1 1F49B 1F49A 1F499 1FA75 1F49C 1F90E 1F5A4 1FA76 1F90D 1F493-1F498 1F49D-1F49F 1F48B-1F48C 1F4A2-1F4A8 1F4AF",
        "👋" to "1F44B-1F450 1F446-1F44A 1F440-1F445 1F90C 1F90F 1F918-1F91F 270A-270B 270C! 261D! 1F4AA 1F64C 1F64F 1FAF0-1FAF8 1F64B 1F645-1F647 1F64D-1F64E 1F926 1F937 1F930-1F936 1F938-1F93E 1F466-1F47A 1F481-1F487 1F9B5-1F9BB 1F9CD-1F9DF 1FAC0-1FAC6 1FAE6",
        "🐶" to "1F400-1F43F 1F980-1F9AE 1FAB0-1FABF 1FACE-1FACF 1F330-1F335 1F337-1F344 1F490 1FAB4 1F30D-1F31E 2600! 2601! 26C5 1F308 26A1 2744! 1F525 1F4A7 1F30A 2728 2B50 1F31F-1F320",
        "🍔" to "1F345-1F37C 1F37E-1F37F 1F950-1F96F 1F9C0-1F9CB 1FAD0-1FADC 1F32D-1F32F 2615",
        "⚽" to "26BD-26BE 1F3C0 1F3C8 1F3BE 1F3D0 1F3C9 1F380-1F393 1F3A0-1F3BF 1F3C1-1F3C7 1F3CA 1F3CF-1F3D3 1F3F8-1F3F9 1F941 1F945 1F947-1F94F 26F3 26F8 1F579 1F004 1F0CF",
        "🚗" to "1F680-1F6C5 1F6D0-1F6D2 1F6EB-1F6EC 1F6F4-1F6FC 2708! 1F3E0-1F3F0 1F5FB-1F5FF 26EA 26F2 26F5 26FA 26FD 1F301-1F30C 1F310",
        "💡" to "1F4A1 1F4B0-1F4FC 1F4FF 1F451-1F463 1F484-1F48A 1F48D-1F48E 1F50B-1F516 1F526-1F52E 231A-231B 23F0 23F3 1F550-1F55B 1F9E0-1F9FF 1FA70-1FA74 1FA78-1FA7C 1FA80-1FAAF 260E! 2702! 270F!",
        "✅" to "2705 274C 274E 2753-2755 2757 2795-2797 2714! 27B0 1F4AC-1F4AE 1F500-1F50A 1F517 1F518 1F51E-1F524 1F52F-1F53D 1F7E0-1F7EB 26AA-26AB 2B1B-2B1C 267B! 26A0! 1F6AB 1F191-1F19A 1F201 2648-2653 23E9-23EC")
    @Volatile private var made: List<Pair<String, List<String>>>? = null

    fun all(): List<Pair<String, List<String>>> = made ?: run {
        val pen = Paint(); val had = HashSet<String>()
        fun ok(cp: Int, asked: Boolean) = (asked || Build.VERSION.SDK_INT < 28 || android.icu.lang.UCharacter.hasBinaryProperty(cp, android.icu.lang.UProperty.EMOJI_PRESENTATION)) && cp !in 0x1F3FB..0x1F3FF
        val l = kinds.map { (face, ranges) -> face to ranges.split(' ').flatMap { r ->
            val own = r.endsWith('!'); val p = r.trimEnd('!').split('-').map { it.toInt(16) }
            (p.first()..p.last()).filter { ok(it, own) }.map { String(Character.toChars(it)) + if (own) "\uFE0F" else "" }
        }.filter { had.add(it) && pen.hasGlyph(it) } }
        // a flag is the two letters of its country
        val flags = java.util.Locale.getISOCountries().map { c -> c.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") }.filter { pen.hasGlyph(it) }.sortedBy { if (it == "🇹🇷") 0 else 1 }
        (l + ("🏁" to flags)).also { made = it }
    }
    fun recent() = Extra.list("emoji_recent")
    fun used(e: String) = Extra.keep("emoji_recent", (listOf(e) + recent().filter { it != e }).take(32))
}

/** A keyboard of emoji for the bottom of the screen. */
@Composable
internal fun EmojiKeys(modifier: Modifier = Modifier, pick: (String) -> Unit) {
    var all by remember { mutableStateOf<List<Pair<String, List<String>>>>(emptyList()) }
    // what was used last stands first; it does not move while the keyboard is open
    val last = remember { AllEmoji.recent() }
    LaunchedEffect(Unit) { all = withContext(Dispatchers.Default) { AllEmoji.all() } }
    val kinds = (if (last.isEmpty()) emptyList() else listOf("🕘" to last)) + all
    var at by remember { mutableIntStateOf(0) }
    val grid = rememberLazyGridState()
    LaunchedEffect(at) { grid.scrollToItem(0) }
    Column(modifier.fillMaxWidth().height(320.dp).background(Color.Black)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            kinds.forEachIndexed { i, (face, _) -> Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (i == at) Color(0xFF262626) else Color.Transparent).clickable { at = i }.padding(vertical = 6.dp), contentAlignment = Alignment.Center) { Text(face, fontSize = 18.sp) } }
        }
        LazyVerticalGrid(GridCells.Adaptive(46.dp), Modifier.weight(1f).fillMaxWidth(), grid, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
            items(kinds.getOrNull(at)?.second.orEmpty()) { e ->
                Box(Modifier.clip(CircleShape).clickable { AllEmoji.used(e); pick(e) }.padding(vertical = 6.dp), contentAlignment = Alignment.Center) { Text(e, fontSize = 27.sp, maxLines = 1) }
            }
        }
    }
}
