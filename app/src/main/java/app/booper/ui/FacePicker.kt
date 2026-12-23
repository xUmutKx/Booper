package app.booper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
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

/** A chat's avatar put together part by part; it is used everywhere the chat's photo is shown. */
@Composable
fun FacePicker(key: String, name: String, onDismiss: () -> Unit) {
    var face by remember(key) { mutableStateOf(Faces.chosen(key) ?: Faces.of(name)) }
    val parts = listOf(L("Head"), L("Hair and hat"), L("Glasses"), L("Mouth"), L("Clothes"))
    fun step(i: Int, by: Int) { face = face.copyOf().also { it[i] = Math.floorMod(it[i] + by, Faces.counts[i]) } }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color.Black, title = { Text(L("Avatar")) },
        confirmButton = { TextButton({ Faces.keep(key, face); onDismiss() }) { Text(L("Save")) } },
        dismissButton = {
            Row {
                TextButton({ Engine.setAvatarOverride(key, null); onDismiss() }) { Text(L("Default")) }
                TextButton({ face = IntArray(Faces.counts.size) { (0 until Faces.counts[it]).random() } }) { Text(L("Surprise me")) }
            }
        },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)) { DrawnFace(face, 140.dp) }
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
