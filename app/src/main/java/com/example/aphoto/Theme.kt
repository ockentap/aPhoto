package com.example.aphoto

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val scheme = darkColorScheme(
    primary = Color(0xFFFFC46B),
    onPrimary = Color(0xFF3A2400),
    primaryContainer = Color(0xFF4A3313),
    onPrimaryContainer = Color(0xFFFFE2B8),
    secondary = Color(0xFF9FD0FF),
    onSecondary = Color(0xFF00243D),
    background = Color(0xFF07090C),
    onBackground = Color(0xFFECECEC),
    surface = Color(0xFF101418),
    onSurface = Color(0xFFECECEC),
    surfaceVariant = Color(0xFF1B2127),
    onSurfaceVariant = Color(0xFFB9C0C7),
    error = Color(0xFFFF8A80),
)

@Composable
fun APhotoTheme(content: @Composable () -> Unit) {
    // Dark only, on purpose: when a photo is on screen nothing else should compete with it.
    MaterialTheme(colorScheme = scheme, content = content)
}
