package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.booper.engine.Engine

private val palm: ImageVector by lazy {
    ImageVector.Builder("Palm", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            // trunk
            moveTo(10f, 21f); curveTo(11.5f, 16f, 12.5f, 12f, 12f, 8f)
            // leaves
            moveTo(12f, 8f); curveTo(10f, 4.5f, 6f, 4.5f, 3.5f, 7.5f)
            moveTo(12f, 8f); curveTo(9f, 7.5f, 6f, 9.5f, 5.5f, 13f)
            moveTo(12f, 8f); curveTo(13.5f, 4f, 17f, 3f, 20f, 5f)
            moveTo(12f, 8f); curveTo(15.5f, 7f, 19.5f, 8.5f, 20.5f, 12f)
            // shore
            moveTo(4f, 21f); lineTo(20f, 21f)
        }
    }.build()
}

private val groupIcons: List<ImageVector> by lazy {
    listOf(Icons.Outlined.Groups, palm, Icons.Outlined.Park, Icons.Outlined.BeachAccess, Icons.Outlined.Home, Icons.Outlined.Apartment, Icons.Outlined.Bed,
        Icons.Outlined.School, Icons.Outlined.MenuBook, Icons.Outlined.MedicalServices, Icons.Outlined.Science, Icons.Outlined.Work, Icons.Outlined.Code,
        Icons.Outlined.Campaign, Icons.Outlined.Celebration, Icons.Outlined.MusicNote, Icons.Outlined.Movie, Icons.Outlined.SportsEsports,
        Icons.Outlined.SportsSoccer, Icons.Outlined.FitnessCenter, Icons.Outlined.Restaurant, Icons.Outlined.LocalCafe, Icons.Outlined.Flight,
        Icons.Outlined.DirectionsCar, Icons.Outlined.Pets, Icons.Outlined.Favorite, Icons.Outlined.Star, Icons.Outlined.Bolt)
}

/** A group with no photo and too few known members for a collage: a group sign, never one person's letter. */
@Composable
fun GroupDefault(size: Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Groups, null, Modifier.size(size * 0.58f), tint = Color.White)
    }
}

/** Pick a black-and-white picture for a chat; it is used everywhere the chat's photo is shown. */
@Composable
fun GroupIconPicker(key: String, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color(0xFF0B0B0B), title = { Text(L("Group icon")) },
        confirmButton = { TextButton(onDismiss) { Text(L("Close")) } },
        dismissButton = { TextButton({ Engine.setAvatarOverride(key, null); onDismiss() }) { Text(L("Default")) } },
        text = {
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(groupIcons.size) { i -> IconChoice(groupIcons[i]) { png -> Engine.setAvatarOverride(key, png); onDismiss() } }
            }
        })
}

@Composable
private fun IconChoice(icon: ImageVector, onPick: (ByteArray) -> Unit) {
    val painter = rememberVectorPainter(icon)
    val density = LocalDensity.current
    Box(Modifier.size(58.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape).clickable {
        val px = 256
        val bmp = ImageBitmap(px, px)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bmp), Size(px.toFloat(), px.toFloat())) {
            drawRect(Color.Black)
            drawCircle(Color.White.copy(alpha = 0.25f), radius = px / 2f - 3f, center = Offset(px / 2f, px / 2f), style = Stroke(4f))
            translate(px * 0.22f, px * 0.22f) { with(painter) { draw(Size(px * 0.56f, px * 0.56f), colorFilter = ColorFilter.tint(Color.White)) } }
        }
        val out = java.io.ByteArrayOutputStream()
        bmp.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        onPick(out.toByteArray())
    }, contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(30.dp), tint = Color.White) }
}
