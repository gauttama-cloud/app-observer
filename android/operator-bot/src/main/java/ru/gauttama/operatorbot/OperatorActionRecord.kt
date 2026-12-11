package ru.gauttama.operatorbot

import kotlinx.serialization.Serializable

/**
 * Запись действия OperatorBot для корреляции с событиями App Observer.
 *
 * Сопоставление (см. docs/operator-bot-correlation.md):
 * 1) точное: ObserverEvent.operatorActionId == [actionId]
 * 2) окно: elapsedRealtimeNanos ∈ [[startedElapsedRealtimeNanos], [endedElapsedRealtimeNanos]]
 *    при том же sessionId (если задан).
 */
@Serializable
data class OperatorActionRecord(
    val actionId: String,
    val type: OperatorActionType,
    val sessionId: String? = null,
    val startedAtUtcMs: Long,
    val startedElapsedRealtimeNanos: Long,
    val endedAtUtcMs: Long,
    val endedElapsedRealtimeNanos: Long,
    val status: ActionStatus = ActionStatus.OK,
    /** Причина остановки (safety / ошибка); null при OK. */
    val stopReason: String? = null,
    val targetPackage: String? = null,
    val detail: String? = null,
)
