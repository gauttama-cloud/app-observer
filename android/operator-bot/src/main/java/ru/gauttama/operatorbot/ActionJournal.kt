package ru.gauttama.operatorbot

import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Журнал действий бота (протокол корреляции на стороне OperatorBot).
 */
class ActionJournal(
    private val clock: OperatorClock,
    private val sessionId: String? = null,
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
) {
    private val records = CopyOnWriteArrayList<OperatorActionRecord>()

    fun snapshot(): List<OperatorActionRecord> = records.toList()

    fun begin(
        type: OperatorActionType,
        targetPackage: String? = null,
        detail: String? = null,
    ): OpenAction {
        val start = clock.stamp()
        return OpenAction(
            actionId = idFactory(),
            type = type,
            sessionId = sessionId,
            startedAtUtcMs = start.wallClockUtcMs,
            startedElapsedRealtimeNanos = start.elapsedRealtimeNanos,
            targetPackage = targetPackage,
            detail = detail,
        )
    }

    fun commit(
        open: OpenAction,
        status: ActionStatus = ActionStatus.OK,
        stopReason: String? = null,
        detail: String? = open.detail,
    ): OperatorActionRecord {
        val end = clock.stamp()
        val record = OperatorActionRecord(
            actionId = open.actionId,
            type = open.type,
            sessionId = open.sessionId,
            startedAtUtcMs = open.startedAtUtcMs,
            startedElapsedRealtimeNanos = open.startedElapsedRealtimeNanos,
            endedAtUtcMs = end.wallClockUtcMs,
            endedElapsedRealtimeNanos = end.elapsedRealtimeNanos,
            status = status,
            stopReason = stopReason,
            targetPackage = open.targetPackage,
            detail = detail,
        )
        records += record
        return record
    }

    data class OpenAction(
        val actionId: String,
        val type: OperatorActionType,
        val sessionId: String?,
        val startedAtUtcMs: Long,
        val startedElapsedRealtimeNanos: Long,
        val targetPackage: String?,
        val detail: String?,
    )
}
