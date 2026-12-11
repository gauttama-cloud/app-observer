package ru.gauttama.appobserver.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Forest = Color(0xFF1B4D3E)
private val Moss = Color(0xFF2E7D5B)
private val Sand = Color(0xFFE8F0E9)
private val Ink = Color(0xFF0D1F17)

private val ColorScheme = darkColorScheme(
    primary = Moss,
    onPrimary = Sand,
    secondary = Forest,
    background = Ink,
    onBackground = Sand,
    surface = Forest,
    onSurface = Sand,
)

@Composable
fun AppObserverTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ColorScheme,
        content = content,
    )
}
