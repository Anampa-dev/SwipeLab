package dev.swipelab.agent.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF0F0D14)
val CardBg = Color(0xFF1A1722)
val Accent = Color(0xFFB388FF)
val Muted = Color(0xFFA29CB3)
val Good = Color(0xFF66BB6A)
val Bad = Color(0xFFEF5350)
val Warn = Color(0xFFFFB74D)

private val colors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF1B0A3A),
    secondary = Color(0xFFFF80AB),
    background = Bg,
    surface = CardBg,
    surfaceVariant = Color(0xFF252130),
    onSurface = Color(0xFFEDE9F5),
    onSurfaceVariant = Muted,
)

@Composable
fun SwipeLabTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
