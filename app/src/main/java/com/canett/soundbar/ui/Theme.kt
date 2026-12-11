package com.canett.soundbar.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFFF7A2E),
    onPrimary = Color(0xFF231004),
    primaryContainer = Color(0xFF5C2A0B),
    onPrimaryContainer = Color(0xFFFFDBC9),
    secondary = Color(0xFFFFB68C),
    background = Color(0xFF141210),
    onBackground = Color(0xFFEDE0D9),
    surface = Color(0xFF141210),
    onSurface = Color(0xFFEDE0D9),
    surfaceVariant = Color(0xFF2B2521),
    onSurfaceVariant = Color(0xFFD6C3B8),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFFB84A00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBC9),
    onPrimaryContainer = Color(0xFF381300),
    secondary = Color(0xFF8A5131),
    background = Color(0xFFFFF8F5),
    surface = Color(0xFFFFF8F5),
    surfaceVariant = Color(0xFFF4DED3),
    onSurfaceVariant = Color(0xFF52443C),
)

@Composable
fun SoundBarTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkScheme else LightScheme, content = content)
}
