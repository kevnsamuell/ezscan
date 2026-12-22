package com.ezscan.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The icon's blue and amber on plain white or near-black.
private val light = lightColorScheme(
    primary = Color(0xFF1967D2),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD2E3FC),
    onPrimaryContainer = Color(0xFF052E70),
    secondary = Color(0xFF1967D2),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8F0FE),
    onSecondaryContainer = Color(0xFF174EA6),
    tertiary = Color(0xFF9A6700),
    background = Color.White,
    onBackground = Color(0xFF202124),
    surface = Color.White,
    onSurface = Color(0xFF202124),
    surfaceVariant = Color(0xFFF1F3F4),
    onSurfaceVariant = Color(0xFF5F6368),
    surfaceTint = Color(0xFF1967D2),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F9FA),
    surfaceContainer = Color(0xFFF5F6F7),
    surfaceContainerHigh = Color(0xFFF1F3F4),
    surfaceContainerHighest = Color(0xFFE8EAED),
    outline = Color(0xFF80868B),
    outlineVariant = Color(0xFFDADCE0),
)

private val dark = darkColorScheme(
    primary = Color(0xFF8AB4F8),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF174EA6),
    onPrimaryContainer = Color(0xFFD2E3FC),
    secondary = Color(0xFF8AB4F8),
    onSecondary = Color(0xFF062E6F),
    secondaryContainer = Color(0xFF26364F),
    onSecondaryContainer = Color(0xFFD2E3FC),
    tertiary = Color(0xFFFDD663),
    background = Color(0xFF121212),
    onBackground = Color(0xFFE8EAED),
    surface = Color(0xFF121212),
    onSurface = Color(0xFFE8EAED),
    surfaceVariant = Color(0xFF2D2E31),
    onSurfaceVariant = Color(0xFFBDC1C6),
    surfaceTint = Color(0xFF8AB4F8),
    surfaceContainerLowest = Color(0xFF0D0D0D),
    surfaceContainerLow = Color(0xFF1A1A1B),
    surfaceContainer = Color(0xFF1F1F20),
    surfaceContainerHigh = Color(0xFF292A2C),
    surfaceContainerHighest = Color(0xFF333437),
    outline = Color(0xFF9AA0A6),
    outlineVariant = Color(0xFF3C4043),
)

@Composable
fun EzscanTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, content = content)
}
