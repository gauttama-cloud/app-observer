package ru.gauttama.universaltester.scenario

import kotlinx.serialization.Serializable
import ru.gauttama.universaltester.assertion.EventAssertionSpec

/**
 * Один шаг сценария прогона.
 *
 * Координаты и тексты — описание для OperatorBot; Observer их не исполняет.
 * [expect] — проверки по событиям Observer после шага.
 */
@Serializable
data class ScenarioStep(
    val id: String,
    val type: StepType,
    /** Целевой package (для LAUNCH_APP / подсказок allowlist). */
    val packageName: String? = null,
    val activityName: String? = null,
    val x: Int? = null,
    val y: Int? = null,
    val fromX: Int? = null,
    val fromY: Int? = null,
    val toX: Int? = null,
    val toY: Int? = null,
    val swipeDurationMs: Long? = null,
    /** Пауза для WAIT. */
    val waitMs: Long? = null,
    /** Человекочитаемая метка (без ПДн). */
    val label: String? = null,
    /** Таймаут ожидания реакции Observer после шага. */
    val timeoutMs: Long = 10_000L,
    val expect: List<EventAssertionSpec> = emptyList(),
) {
    init {
        require(id.isNotBlank()) { "step.id обязателен" }
        when (type) {
            StepType.LAUNCH_APP ->
                require(!packageName.isNullOrBlank()) { "LAUNCH_APP требует packageName" }
            StepType.TAP ->
                require(x != null && y != null) { "TAP требует x,y" }
            StepType.SWIPE ->
                require(fromX != null && fromY != null && toX != null && toY != null) {
                    "SWIPE требует fromX/fromY/toX/toY"
                }
            StepType.WAIT ->
                require((waitMs ?: 0L) >= 0L) { "WAIT: waitMs >= 0" }
            StepType.PRESS_BACK, StepType.PRESS_HOME -> Unit
        }
    }
}
