package com.saulpichardo.sonora.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF3DDC97),
    onPrimary = Color(0xFF04140C),
    secondary = Color(0xFF3DDC97),
    background = Color(0xFF0B0B0D),
    onBackground = Color(0xFFF3F3F5),
    surface = Color(0xFF0B0B0D),
    onSurface = Color(0xFFF3F3F5),
    surfaceVariant = Color(0xFF1E1E23),
    onSurfaceVariant = Color(0xFF9B9BA6),
    surfaceContainer = Color(0xFF141418),
    surfaceContainerHigh = Color(0xFF1A1A1F),
    surfaceContainerHighest = Color(0xFF222228),
    outline = Color(0xFF3A3A42),
    outlineVariant = Color(0xFF26262C),
    error = Color(0xFFFF6B6B),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF12A36A),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF12A36A),
    background = Color(0xFFF6F6F7),
    onBackground = Color(0xFF121216),
    surface = Color(0xFFF6F6F7),
    onSurface = Color(0xFF121216),
    surfaceVariant = Color(0xFFEAEAEE),
    onSurfaceVariant = Color(0xFF6C6C78),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFF0F0F3),
    outline = Color(0xFFD0D0D6),
    outlineVariant = Color(0xFFE4E4E8),
    error = Color(0xFFD93A3A),
)

@Composable
fun SonoraTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = Typography(),
        content = content,
    )
}
