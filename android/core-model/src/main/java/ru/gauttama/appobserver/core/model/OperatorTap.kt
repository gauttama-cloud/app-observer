package ru.gauttama.appobserver.core.model

/**
 * Метаданные пассивного тапа оператора (без сырого текста UI).
 *
 * Координаты пальца на уровне Accessibility **недоступны** без touch-exploration /
 * overlay — их здесь нет. [bounds] — прямоугольник **элемента**, на который
 * система отправила CLICK/LONG_CLICK (если source есть).
 */
data class OperatorTap(
    val actionKind: String,
    val packageName: String,
    val screenClass: String?,
    val elementClass: String?,
    val viewId: String?,
    val bounds: Bounds?,
    val windowId: Int?,
) {
    data class Bounds(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    ) {
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
    }

    companion object {
        const val KIND_CLICK = "click"
        const val KIND_LONG_CLICK = "long_click"
        const val EVENT_TYPE = "tap"

        fun actionKindForA11y(eventTypeName: String): String? = when (eventTypeName) {
            "view_clicked" -> KIND_CLICK
            "view_long_clicked" -> KIND_LONG_CLICK
            else -> null
        }
    }
}
