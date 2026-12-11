package ru.gauttama.operatorbot.correlation

import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.operatorbot.ActionStatus
import ru.gauttama.operatorbot.OperatorActionRecord
import ru.gauttama.operatorbot.OperatorActionType

/**
 * Правила сопоставления действий OperatorBot и событий App Observer (PR #11 поля).
 */
object ActionEventMatcher {

    /**
     * 1) Точное: [ObserverEvent.operatorActionId] == [OperatorActionRecord.actionId]
     * 2) Иначе окно monotonic: event.elapsedRealtimeNanos ∈ [start, end]
     *    и sessionId совпадает (если оба заданы).
     */
    fun match(
        action: OperatorActionRecord,
        events: List<ObserverEvent>,
    ): List<ObserverEvent> {
        val byId = events.filter { it.operatorActionId == action.actionId }
        if (byId.isNotEmpty()) return byId

        return events.filter { event ->
            val sessionOk = action.sessionId == null ||
                action.sessionId == event.sessionId
            val inWindow = event.elapsedRealtimeNanos >= action.startedElapsedRealtimeNanos &&
                event.elapsedRealtimeNanos <= action.endedElapsedRealtimeNanos
            sessionOk && inWindow && event.elapsedRealtimeNanos > 0L
        }
    }

    fun stoppedActions(records: List<OperatorActionRecord>): List<OperatorActionRecord> =
        records.filter {
            it.status == ActionStatus.STOPPED || it.type == OperatorActionType.SAFETY_STOP
        }
}
