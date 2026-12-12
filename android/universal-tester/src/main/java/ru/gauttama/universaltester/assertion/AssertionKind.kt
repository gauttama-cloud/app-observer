package ru.gauttama.universaltester.assertion

import kotlinx.serialization.Serializable

/** Виды проверок по потоку событий App Observer (после маскирования). */
@Serializable
enum class AssertionKind {
    /** Есть ≥ minCount событий данного type. */
    EVENT_TYPE_PRESENT,

    /** Нет событий данного type. */
    EVENT_TYPE_ABSENT,

    /** Хотя бы одно window_state_changed / событие с package в payload (упрощённо — type + count). */
    MIN_EVENT_COUNT,

    /** Среди latency-событий все значения delayMs ≤ порога (если поле есть в payload). */
    MAX_LATENCY_MS,

    /** Есть событие с заданным operatorActionId (корреляция с OperatorBot). */
    HAS_OPERATOR_ACTION_ID,

    /** Нет признаков зависания: нет type=session_error и нет latency выше порога. */
    NO_HANG_OR_ERROR,
}
