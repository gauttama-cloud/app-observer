package ru.gauttama.appobserver.core.model

/**
 * Единая светлая палитра наблюдателя (ARGB).
 * Compose Theme и WCAG-тесты читают одни и те же значения — без хардкода по экранам.
 *
 * Мягкий светлый фон, тёплый акцент, тёмный текст с контрастом ≥ WCAG AA.
 */
object ObserverPalette {
    // Surfaces
    val BACKGROUND = argb(0xF6, 0xF7, 0xF9)
    val SURFACE = argb(0xFF, 0xFF, 0xFF)
    val SURFACE_VARIANT = argb(0xEE, 0xF0, 0xF4)

    // Warm accent (кнопки / primary)
    val PRIMARY = argb(0xB3, 0x5A, 0x1F)
    val ON_PRIMARY = argb(0xFF, 0xFF, 0xFF)
    val PRIMARY_CONTAINER = argb(0xF3, 0xDC, 0xC8)
    val ON_PRIMARY_CONTAINER = argb(0x3D, 0x1C, 0x05)

    // Secondary (нейтральный сланец)
    val SECONDARY = argb(0x5B, 0x6B, 0x7A)
    val ON_SECONDARY = argb(0xFF, 0xFF, 0xFF)

    // Text
    val ON_BACKGROUND = argb(0x1C, 0x24, 0x30)
    val ON_SURFACE = argb(0x1C, 0x24, 0x30)
    val ON_SURFACE_VARIANT = argb(0x4A, 0x55, 0x63)

    // Feedback
    val ERROR = argb(0xB4, 0x23, 0x18)
    val ON_ERROR = argb(0xFF, 0xFF, 0xFF)
    val ERROR_CONTAINER = argb(0xF9, 0xDE, 0xDC)
    val ON_ERROR_CONTAINER = argb(0x41, 0x0E, 0x0B)
    val OUTLINE = argb(0xC5, 0xCA, 0xD3)
    val OUTLINE_VARIANT = argb(0xD8, 0xDC, 0xE3)

    /** Предупреждающий баннер (маскировка выкл) — фон и текст. */
    val WARNING_BANNER = argb(0x8A, 0x1C, 0x12)
    val ON_WARNING_BANNER = argb(0xFF, 0xFF, 0xFF)

    private fun argb(r: Int, g: Int, b: Int, a: Int = 0xFF): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b
}

/**
 * Расчёт относительной яркости и контраста по WCAG 2.x.
 */
object ColorContrast {
    fun relativeLuminance(argb: Int): Double {
        fun channel(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        val r = channel((argb shr 16) and 0xFF)
        val g = channel((argb shr 8) and 0xFF)
        val b = channel(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastRatio(foreground: Int, background: Int): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /** WCAG AA для обычного текста: ≥ 4.5:1 */
    fun meetsAaNormalText(foreground: Int, background: Int): Boolean =
        contrastRatio(foreground, background) >= 4.5

    /** WCAG AA для крупного текста / UI: ≥ 3:1 */
    fun meetsAaLargeOrUi(foreground: Int, background: Int): Boolean =
        contrastRatio(foreground, background) >= 3.0
}
