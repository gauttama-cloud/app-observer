package ru.gauttama.universaltester.assertion

import kotlinx.serialization.Serializable

/**
 * Декларативная проверка над событиями Observer.
 * Смотрит только на журнал; ничего не нажимает.
 */
@Serializable
data class EventAssertionSpec(
    val kind: AssertionKind,
    val eventType: String? = null,
    val minCount: Int = 1,
    val maxLatencyMs: Long? = null,
    val operatorActionId: String? = null,
    /**
     * Если задан — события фильтруются окном после шага
     * (по elapsedRealtimeNanos относительно [AssertionContext.stepWindows]).
     */
    val afterStepId: String? = null,
    val description: String? = null,
)
