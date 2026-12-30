package com.cutit.videocutter.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

private val CutItDarkColorScheme = darkColorScheme(
    primary = CutItAccent,
    onPrimary = CutItOnAccent,
    primaryContainer = CutItAccentContainer,
    onPrimaryContainer = CutItAccent,
    secondary = CutItAccentSecondary,
    onSecondary = CutItOnAccent,
    secondaryContainer = CutItAccentContainer,
    onSecondaryContainer = CutItText,
    tertiary = CutItAccentTertiary,
    background = CutItBackground,
    onBackground = CutItText,
    surface = CutItSurface,
    onSurface = CutItText,
    surfaceVariant = CutItSurfaceVariant,
    onSurfaceVariant = CutItMuted,
    surfaceContainerLowest = CutItBackground,
    surfaceContainerLow = CutItSurfaceLow,
    surfaceContainer = CutItSurface,
    surfaceContainerHigh = CutItSurfaceHigh,
    surfaceContainerHighest = CutItSurfaceVariant,
    outline = CutItSurfaceVariant,
    outlineVariant = CutItSurfaceHigh,
    error = CutItError,
    onError = CutItOnAccent,
    errorContainer = CutItErrorContainer,
    onErrorContainer = CutItOnErrorContainer
)

private val CutItLightColorScheme = lightColorScheme(
    primary = CutItLightAccent,
    onPrimary = CutItLightOnAccent,
    primaryContainer = CutItLightAccentContainer,
    onPrimaryContainer = CutItLightOnAccentContainer,
    secondary = CutItLightAccent,
    onSecondary = CutItLightOnAccent,
    secondaryContainer = CutItLightAccentContainer,
    onSecondaryContainer = CutItLightOnAccentContainer,
    tertiary = CutItAccentSecondary,
    background = CutItLightBackground,
    onBackground = CutItLightText,
    surface = CutItLightSurface,
    onSurface = CutItLightText,
    surfaceVariant = CutItLightSurfaceVariant,
    onSurfaceVariant = CutItLightMuted,
    surfaceContainerLowest = CutItLightSurface,
    surfaceContainerLow = CutItLightSurfaceLow,
    surfaceContainer = CutItLightSurface,
    surfaceContainerHigh = CutItLightSurfaceHigh,
    surfaceContainerHighest = CutItLightSurfaceVariant,
    outline = CutItLightSurfaceVariant,
    outlineVariant = CutItLightSurfaceHigh,
    error = CutItLightError,
    onError = CutItLightOnAccent,
    errorContainer = CutItLightErrorContainer,
    onErrorContainer = CutItLightOnErrorContainer
)

@Composable
fun CutItTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    dynamicColor: Boolean = false,
    appFont: AppFont = AppFont.SYSTEM,
    useMonoLabels: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> CutItDarkColorScheme
        else -> CutItLightColorScheme
    }
    val typography = remember(appFont, useMonoLabels) {
        buildTypography(appFont = appFont, useMonoLabels = useMonoLabels)
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        content = content
    )
}
