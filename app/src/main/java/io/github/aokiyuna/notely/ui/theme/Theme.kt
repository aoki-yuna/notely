package io.github.aokiyuna.notely.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF2E6B5E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDE8DF),
    onPrimaryContainer = Color(0xFF0B2E27),
    secondary = Color(0xFF4E635E),
    background = Color(0xFFF7FAF8),
    surface = Color(0xFFF7FAF8),
    surfaceVariant = Color(0xFFE2EAE6),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FD0BF),
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF145144),
    onPrimaryContainer = Color(0xFFCDE8DF),
    secondary = Color(0xFFB4CCC4),
    background = Color(0xFF101614),
    surface = Color(0xFF101614),
    surfaceVariant = Color(0xFF2A332F),
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun NotelyTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        content = content,
    )
}
