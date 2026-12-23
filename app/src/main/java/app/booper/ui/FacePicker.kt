package app.booper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.booper.engine.Engine
import app.booper.engine.Faces

@Composable
internal fun DrawnFace(face: IntArray, size: Dp) =
    Canvas(Modifier.size(size).clip(CircleShape)) { drawIntoCanvas { Faces.draw(it.nativeCanvas, this.size.width, face) } }

/** A picture for someone: suggestions in three styles, put together part by part, or one from the gallery. */
@Composable
fun FacePicker(key: String, name: String, gallery: () -> Unit, onDismiss: () -> Unit) {
    val had = remember(key) { Faces.chosen(key) }
    var style by remember(key) { mutableStateOf(when {
        had == null -> if (Faces.style == Faces.LETTERS) Faces.SIMPLE else Faces.style
        had.size == 5 -> Faces.DRAWN
        had[0] >= 6 -> Faces.COLOUR
        else -> Faces.SIMPLE
    }) }
    var face by remember(key) { mutableStateOf(had ?: Faces.of(name, style)) }
    var round by remember(key) { mutableStateOf(0) }
    val ideas = remember(style, round) { (0 until 8).map { Faces.of("$name $round $it", style) } }
    val parts = if (style != Faces.DRAWN) listOf(L("Background"), L("Person"), L("Extra")) else listOf(L("Head"), L("Hair and hat"), L("Glasses"), L("Mouth"), L("Clothes"))
    fun step(i: Int, by: Int) { face = face.copyOf().also { it[i] = Math.floorMod(it[i] + by, Faces.counts(style)[i]) } }
    fun kind(s: Int) { if (s != style) { style = s; face = Faces.of(name, s) } }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color.Black, title = { Text(L("Set profile picture")) },
        confirmButton = { TextButton({ Faces.keep(key, face); onDismiss() }) { Text(L("Save")) } },
        dismissButton = { TextButton({ Engine.setAvatarOverride(key, null); onDismiss() }) { Text(L("Default")) } },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)) { DrawnFace(face, 120.dp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(L("Simple"), style == Faces.SIMPLE) { kind(Faces.SIMPLE) }
                    Pill(L("Colour"), style == Faces.COLOUR) { kind(Faces.COLOUR) }
                    Pill(L("Drawn"), style == Faces.DRAWN) { kind(Faces.DRAWN) }
                }
                ideas.chunked(4).forEach { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        line.forEach { f -> Box(Modifier.clip(CircleShape).border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape).clickable { face = f }) { DrawnFace(f, 52.dp) } }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(L("More suggestions"), false) { round++ }
                    Pill(L("From gallery"), false) { gallery() }
                }
                parts.forEachIndexed { i, label ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ step(i, -1) }) { Icon(Icons.Outlined.ChevronLeft, null) }
                        Text(label, Modifier.weight(1f), textAlign = TextAlign.Center)
                        IconButton({ step(i, 1) }) { Icon(Icons.Outlined.ChevronRight, null) }
                    }
                }
            }
        })
}
