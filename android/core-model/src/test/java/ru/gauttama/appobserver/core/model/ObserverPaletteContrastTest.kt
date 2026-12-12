package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertTrue
import org.junit.Test

class ObserverPaletteContrastTest {

    @Test
    fun `body text on background meets WCAG AA`() {
        assertTrue(
            ColorContrast.meetsAaNormalText(
                ObserverPalette.ON_BACKGROUND,
                ObserverPalette.BACKGROUND,
            ),
        )
        assertTrue(
            ColorContrast.meetsAaNormalText(
                ObserverPalette.ON_SURFACE,
                ObserverPalette.SURFACE,
            ),
        )
        assertTrue(
            ColorContrast.meetsAaNormalText(
                ObserverPalette.ON_SURFACE_VARIANT,
                ObserverPalette.SURFACE,
            ),
        )
    }

    @Test
    fun `primary button text meets WCAG AA`() {
        assertTrue(
            ColorContrast.meetsAaNormalText(
                ObserverPalette.ON_PRIMARY,
                ObserverPalette.PRIMARY,
            ),
        )
        assertTrue(
            ColorContrast.meetsAaLargeOrUi(
                ObserverPalette.PRIMARY,
                ObserverPalette.BACKGROUND,
            ),
        )
    }

    @Test
    fun `error and warning banners meet WCAG AA`() {
        assertTrue(
            ColorContrast.meetsAaNormalText(
                ObserverPalette.ON_ERROR,
                ObserverPalette.ERROR,
            ),
        )
        assertTrue(
            ColorContrast.meetsAaNormalText(
                ObserverPalette.ON_WARNING_BANNER,
                ObserverPalette.WARNING_BANNER,
            ),
        )
        assertTrue(
            ColorContrast.meetsAaNormalText(
                ObserverPalette.ON_ERROR_CONTAINER,
                ObserverPalette.ERROR_CONTAINER,
            ),
        )
    }

    @Test
    fun `primary container text meets WCAG AA`() {
        assertTrue(
            ColorContrast.meetsAaNormalText(
                ObserverPalette.ON_PRIMARY_CONTAINER,
                ObserverPalette.PRIMARY_CONTAINER,
            ),
        )
    }
}
