package ru.gauttama.appobserver.ui.theme

import androidx.compose.ui.graphics.Color
import ru.gauttama.appobserver.core.model.ObserverPalette

/** Compose-обёртки над [ObserverPalette] — единственный источник цветов UI. */
object ObserverColors {
    val Background = Color(ObserverPalette.BACKGROUND)
    val Surface = Color(ObserverPalette.SURFACE)
    val SurfaceVariant = Color(ObserverPalette.SURFACE_VARIANT)

    val Primary = Color(ObserverPalette.PRIMARY)
    val OnPrimary = Color(ObserverPalette.ON_PRIMARY)
    val PrimaryContainer = Color(ObserverPalette.PRIMARY_CONTAINER)
    val OnPrimaryContainer = Color(ObserverPalette.ON_PRIMARY_CONTAINER)

    val Secondary = Color(ObserverPalette.SECONDARY)
    val OnSecondary = Color(ObserverPalette.ON_SECONDARY)

    val OnBackground = Color(ObserverPalette.ON_BACKGROUND)
    val OnSurface = Color(ObserverPalette.ON_SURFACE)
    val OnSurfaceVariant = Color(ObserverPalette.ON_SURFACE_VARIANT)

    val Error = Color(ObserverPalette.ERROR)
    val OnError = Color(ObserverPalette.ON_ERROR)
    val ErrorContainer = Color(ObserverPalette.ERROR_CONTAINER)
    val OnErrorContainer = Color(ObserverPalette.ON_ERROR_CONTAINER)

    val Outline = Color(ObserverPalette.OUTLINE)
    val OutlineVariant = Color(ObserverPalette.OUTLINE_VARIANT)
}

/** Семантические цвета вне стандартной Material-схемы (баннеры и т.п.). */
object ObserverSemanticColors {
    val WarningBanner = Color(ObserverPalette.WARNING_BANNER)
    val OnWarningBanner = Color(ObserverPalette.ON_WARNING_BANNER)
}
