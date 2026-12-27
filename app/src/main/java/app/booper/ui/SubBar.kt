package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Stands unseen in front of the words, so that deleting at their start is noticed: no key event comes from a keyboard on the screen. */
private const val MARK = "\u200B"

/**
 * The one line over an opened subreddit: its name as a single piece in the search field, the words to look for in it behind
 * that. Deleting at the start of the words takes the whole name away.
 */
@Composable
internal fun SubBar(sub: String, joined: Boolean, words: String, type: (String) -> Unit, look: (String) -> Unit, drop: () -> Unit, back: () -> Unit, settings: () -> Unit) {
    val focus = LocalFocusManager.current
    // while something is typed the field takes the whole line
    var typing by remember(sub) { mutableStateOf(false) }
    var held by remember(sub) { mutableStateOf(TextFieldValue(MARK + words, TextRange(words.length + 1))) }
    val now = if (held.text == MARK + words) held else TextFieldValue(MARK + words, TextRange(words.length + 1))
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(back, Modifier.size(40.dp)) { Icon(androidx.compose.ui.res.painterResource(if (sub.startsWith("c/")) app.booper.R.drawable.ic_net_lemmy else app.booper.R.drawable.ic_net_reddit), L("Back"), Modifier.size(24.dp), tint = Color.White) }
        Row(Modifier.weight(1f).height(42.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.height(32.dp).clip(CircleShape).background(Color(0xFFFF4500)).clickable(onClick = drop).padding(start = 11.dp, end = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Lemmy.shownName(sub), Modifier.widthIn(max = if (typing) 170.dp else 140.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Outlined.Close, L("Remove"), Modifier.padding(start = 4.dp).size(14.dp), tint = Color.White)
            }
            BasicTextField(now, { v ->
                when {
                    v.text.startsWith(MARK) -> {
                        val t = MARK + v.text.replace(MARK, "")
                        fun at(i: Int) = i.coerceIn(1, t.length)
                        held = TextFieldValue(t, TextRange(at(v.selection.start), at(v.selection.end)), if (t == v.text) v.composition else null)
                        type(t.drop(1))
                    }
                    // only the unseen mark is gone: deleted at the very start
                    v.text == words -> drop()
                    else -> type(v.text.replace(MARK, ""))
                }
            }, Modifier.weight(1f).fillMaxHeight().padding(start = 8.dp).onFocusChanged { typing = it.isFocused }, singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); look(words.trim()) }),
                decorationBox = { field ->
                    Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                        if (words.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = Color.Gray)
                            Text(L("Search"), Modifier.padding(start = 6.dp), color = Color.Gray, fontSize = 15.sp, maxLines = 1)
                        }
                        field()
                    }
                })
            if (words.isNotEmpty()) IconButton({ type("") }, Modifier.size(32.dp)) { Icon(Icons.Outlined.Close, L("Clear"), Modifier.size(18.dp), tint = Color.White) }
        }
        if (!typing) Box(Modifier.padding(start = 8.dp)) { JoinButton(sub, joined) }
        if (!typing) IconButton(settings, Modifier.size(40.dp)) { Icon(Icons.Outlined.Settings, L("Settings"), tint = Color.White) }
    }
}

/** A low chip: those of the design library take 48 dp of height each. */
@Composable
internal fun LowChip(on: Boolean, click: () -> Unit, own: Color? = null, content: @Composable () -> Unit) =
    Row(Modifier.height(32.dp).clip(CircleShape).background(if (on) Color(0xFFFF4500) else own ?: Color.Black).border(1.dp, if (on) Color(0xFFFF4500) else Color.White.copy(alpha = 0.3f), CircleShape)
        .clickable(onClick = click).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { content() }
