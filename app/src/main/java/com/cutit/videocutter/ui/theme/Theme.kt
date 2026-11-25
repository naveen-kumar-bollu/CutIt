package com.cutit.videocutter.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ColorOnDark = androidx.compose.ui.graphics.Color(0xFF10140C)

private val CutItColorScheme = darkColorScheme(
    primary = CutItLime,
    onPrimary = ColorOnDark,
    secondary = CutItTeal,
    onSecondary = ColorOnDark,
    tertiary = CutItViolet,
    background = CutItBackground,
    onBackground = CutItText,
    surface = CutItSurface,
    onSurface = CutItText,
    surfaceVariant = CutItSurfaceVariant,
    onSurfaceVariant = CutItMuted,
    surfaceContainerLowest = CutItBackground,
    surfaceContainerLow = androidx.compose.ui.graphics.Color(0xFF0E1219),
    surfaceContainer = CutItSurface,
    surfaceContainerHigh = CutItSurfaceHigh,
    surfaceContainerHighest = CutItSurfaceVariant,
    outline = CutItSurfaceVariant,
    outlineVariant = CutItSurfaceHigh,
    error = CutItError,
    onError = ColorOnDark
)

@Composable
fun CutItTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CutItColorScheme,
        typography = Typography,
        content = content
    )
}
