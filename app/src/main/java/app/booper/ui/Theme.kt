package app.booper.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import app.booper.data.Settings

@Composable
fun BooperTheme(s: Settings, content: @Composable () -> Unit) {
    val dark = when (s.themeMode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val ctx = LocalContext.current
    val accent = s.accent.color()
    var scheme = when {
        s.dynamicColor && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(
            primary = accent, onPrimary = if (accent.luminance() > 0.5f) Color.Black else Color.White, secondary = accent, tertiary = accent,
            background = Color(0xFF101114), surface = Color(0xFF101114), surfaceVariant = Color(0xFF202124),
            onBackground = Color.White, onSurface = Color.White, onSurfaceVariant = Color(0xFFB4B6BC),
            secondaryContainer = Color(0xFF26282C), onSecondaryContainer = Color.White,
            surfaceContainer = Color(0xFF17181B), surfaceContainerHigh = Color(0xFF1E1F22), surfaceContainerHighest = Color(0xFF26272B),
            surfaceContainerLow = Color(0xFF141518), outline = Color(0xFF55575C), outlineVariant = Color(0xFF2A2B2F)
        )
        else -> { val a = if (accent.luminance() > 0.8f) Color.Black else accent; lightColorScheme(primary = a, onPrimary = if (a.luminance() > 0.5f) Color.Black else Color.White, secondary = a, tertiary = a, surfaceVariant = Color(0xFFEDEEF2)) }
    }
    if (dark && s.amoled) scheme = scheme.copy(
        // cards, dialogs and sheets are as black as the page
        background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black, surfaceContainerLow = Color.Black,
        surfaceContainer = Color.Black, surfaceContainerHigh = Color.Black, surfaceContainerHighest = Color(0xFF161616),
        surfaceVariant = Color.Black
    )
    val family = when (app.booper.data.Extra.text("font")) {
        "serif" -> androidx.compose.ui.text.font.FontFamily.Serif
        "mono" -> androidx.compose.ui.text.font.FontFamily.Monospace
        "cursive" -> androidx.compose.ui.text.font.FontFamily.Cursive
        "condensed" -> androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Typeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL)))
        else -> null
    }
    val base = androidx.compose.material3.Typography()
    val type = if (family == null) base else base.copy(
        titleLarge = base.titleLarge.copy(fontFamily = family), titleMedium = base.titleMedium.copy(fontFamily = family), titleSmall = base.titleSmall.copy(fontFamily = family),
        bodyLarge = base.bodyLarge.copy(fontFamily = family), bodyMedium = base.bodyMedium.copy(fontFamily = family), bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family), labelMedium = base.labelMedium.copy(fontFamily = family), labelSmall = base.labelSmall.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family), headlineMedium = base.headlineMedium.copy(fontFamily = family)
    )
    MaterialTheme(colorScheme = scheme, typography = type) { UndoKeys(content) }
}
