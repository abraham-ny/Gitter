package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF2B5C8A), onPrimary = Color.White,
    secondary = Color(0xFF6B4E9B), tertiary = Color(0xFF2F7D5B),
    background = Color(0xFFF7F9FB), surface = Color(0xFFF7F9FB),
    surfaceVariant = Color(0xFFE3E9EF), onSurface = Color(0xFF17202A),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8FC1EE), onPrimary = Color(0xFF06304F),
    secondary = Color(0xFFC4ABEF), tertiary = Color(0xFF83D3AC),
    background = Color(0xFF141A21), surface = Color(0xFF141A21),
    surfaceVariant = Color(0xFF27313C), onSurface = Color(0xFFE2E8EE),
)

@Composable
fun GitterTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (when (Prefs.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }) Dark else Light, content = content)
