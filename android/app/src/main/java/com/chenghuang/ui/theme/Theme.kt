package com.chenghuang.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = LtAccent,
    onPrimary = Color.White,
    primaryContainer = LtAccentSoft,
    onPrimaryContainer = LtAccent,
    secondary = LtInk2,
    onSecondary = Color.White,
    tertiary = LtGreen,
    onTertiary = Color.White,
    background = LtBg,
    onBackground = LtInk,
    surface = LtSurface,
    onSurface = LtInk,
    surfaceVariant = LtSurfaceSoft,
    onSurfaceVariant = LtMuted,
    surfaceContainer = LtSurface,
    surfaceContainerLow = LtSurfaceSoft,
    surfaceContainerHigh = LtSurface,
    outline = LtLineStrong,
    outlineVariant = LtLine,
    error = LtRed,
    onError = Color.White,
    scrim = Color(0x66000000),
)

@Composable
fun LifeTimelineTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = Typography,
        content = content,
    )
}
