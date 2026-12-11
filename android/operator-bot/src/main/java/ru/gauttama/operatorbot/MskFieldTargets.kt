package ru.gauttama.operatorbot

/**
 * Целевое приложение MSK Field. Только навигация — никаких заказов/оплат.
 */
object MskFieldTargets {
    const val PACKAGE = "com.mts.msk.field"
    const val MAIN_ACTIVITY = "com.mts.field.mts_flutter_master.MainActivity"
    const val COMPONENT = "$PACKAGE/$MAIN_ACTIVITY"

    /**
     * Примерные якоря UI для смены дня (стрелки), не свайп timeline.
     * Координаты нормализованы 0..1 относительно ширины/высоты экрана —
     * драйвер масштабирует под реальное разрешение.
     *
     * Диагноз Маша: swipe Y≈250 день не меняет; день — через `<` / `>` под шкалой.
     */
    val PREV_DAY_ARROW = UiAnchor(
        id = "calendar_prev_day",
        labels = listOf("<", "prev", "предыдущ", "назад"),
        normalizedX = 0.12f,
        normalizedY = 0.28f,
    )

    val NEXT_DAY_ARROW = UiAnchor(
        id = "calendar_next_day",
        labels = listOf(">", "next", "следующ", "вперёд", "вперед"),
        normalizedX = 0.88f,
        normalizedY = 0.28f,
    )
}

/** Описание цели тапа без привязки к конкретному драйверу. */
data class UiAnchor(
    val id: String,
    val labels: List<String>,
    val normalizedX: Float,
    val normalizedY: Float,
)
