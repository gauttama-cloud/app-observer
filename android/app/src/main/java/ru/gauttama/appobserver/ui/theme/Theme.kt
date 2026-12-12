package ru.gauttama.appobserver.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightScheme = lightColorScheme(
    primary = ObserverColors.Primary,
    onPrimary = ObserverColors.OnPrimary,
    primaryContainer = ObserverColors.PrimaryContainer,
    onPrimaryContainer = ObserverColors.OnPrimaryContainer,
    secondary = ObserverColors.Secondary,
    onSecondary = ObserverColors.OnSecondary,
    background = ObserverColors.Background,
    onBackground = ObserverColors.OnBackground,
    surface = ObserverColors.Surface,
    onSurface = ObserverColors.OnSurface,
    surfaceVariant = ObserverColors.SurfaceVariant,
    onSurfaceVariant = ObserverColors.OnSurfaceVariant,
    error = ObserverColors.Error,
    onError = ObserverColors.OnError,
    errorContainer = ObserverColors.ErrorContainer,
    onErrorContainer = ObserverColors.OnErrorContainer,
    outline = ObserverColors.Outline,
    outlineVariant = ObserverColors.OutlineVariant,
)

@Composable
fun AppObserverTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightScheme,
        content = content,
    )
}
