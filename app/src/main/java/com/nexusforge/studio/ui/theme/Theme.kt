package com.nexusforge.studio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.lerp
import com.nexusforge.studio.data.ThemeMode

private fun scheme(id: PaletteId, dark: Boolean): ColorScheme {
    val t = DesignTokens.of(id, dark)
    val surface = Color(t.surface); val elevated = Color(t.elevated); val text = Color(t.text)
    val accent = Color(t.accent); val onAccent = Color(t.onAccent); val outline = Color(t.outline)
    val wash = lerp(surface, accent, if (dark) 0.18f else 0.12f)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent, onPrimary = onAccent, primaryContainer = wash, onPrimaryContainer = text,
        secondary = Color(t.accentAlt), onSecondary = onAccent, secondaryContainer = wash, onSecondaryContainer = text,
        tertiary = Color(t.accentAlt), onTertiary = onAccent,
        background = Color(t.background), onBackground = text, surface = surface, onSurface = text,
        surfaceVariant = elevated, onSurfaceVariant = Color(t.textMuted), outline = outline, outlineVariant = outline,
        surfaceTint = surface, error = ErrorRed, surfaceContainerLowest = Color(t.background),
        surfaceContainerLow = surface, surfaceContainer = surface,
        surfaceContainerHigh = elevated, surfaceContainerHighest = elevated
    )
}

@Composable
fun NexusForgeTheme(themeMode: ThemeMode = ThemeMode.SYSTEM, palette: PaletteId = PaletteId.CLAUDE, content: @Composable () -> Unit) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = scheme(palette, useDarkTheme),
        typography = NexusTypography, shapes = androidx.compose.material3.Shapes(
                small = androidx.compose.foundation.shape.RoundedCornerShape(androidx.compose.ui.unit.Dp(12f)),
                medium = androidx.compose.foundation.shape.RoundedCornerShape(androidx.compose.ui.unit.Dp(18f)),
                large = androidx.compose.foundation.shape.RoundedCornerShape(androidx.compose.ui.unit.Dp(24f))
            ),
        content = content
    )
}
