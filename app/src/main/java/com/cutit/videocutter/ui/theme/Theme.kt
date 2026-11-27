package com.cutit.videocutter.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val CutItColorScheme = darkColorScheme(
    primary = CutItAccent,
    onPrimary = CutItOnAccent,
    primaryContainer = CutItAccentContainer,
    onPrimaryContainer = CutItAccent,
    secondary = CutItTeal,
    onSecondary = CutItOnAccent,
    secondaryContainer = CutItAccentContainer,
    onSecondaryContainer = CutItText,
    tertiary = CutItViolet,
    background = CutItBackground,
    onBackground = CutItText,
    surface = CutItSurface,
    onSurface = CutItText,
    surfaceVariant = CutItSurfaceVariant,
    onSurfaceVariant = CutItMuted,
    surfaceContainerLowest = CutItBackground,
    surfaceContainerLow = Color(0xFF131316),
    surfaceContainer = CutItSurface,
    surfaceContainerHigh = CutItSurfaceHigh,
    surfaceContainerHighest = CutItSurfaceVariant,
    outline = CutItSurfaceVariant,
    outlineVariant = CutItSurfaceHigh,
    error = CutItError,
    onError = CutItOnAccent
)

@Composable
fun CutItTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CutItColorScheme,
        typography = Typography,
        content = content
    )
}
