package ru.gauttama.operatorbot.correlation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.operatorbot.ActionStatus
import ru.gauttama.operatorbot.OperatorActionRecord
import ru.gauttama.operatorbot.OperatorActionType

class ActionEventMatcherTest {

    @Test
    fun `matches by operatorActionId first`() {
        val action = sampleAction(actionId = "a-1", startNanos = 100, endNanos = 200)
        val events = listOf(
            event(id = "e1", actionId = "a-1", nanos = 999),
            event(id = "e2", actionId = null, nanos = 150),
        )
        val matched = ActionEventMatcher.match(action, events)
        assertEquals(listOf("e1"), matched.map { it.id })
    }

    @Test
    fun `falls back to monotonic window and session`() {
        val action = sampleAction(actionId = "a-2", startNanos = 100, endNanos = 200, session = "s1")
        val events = listOf(
            event(id = "in", actionId = null, nanos = 150, session = "s1"),
            event(id = "out-time", actionId = null, nanos = 500, session = "s1"),
            event(id = "out-session", actionId = null, nanos = 150, session = "other"),
        )
        val matched = ActionEventMatcher.match(action, events)
        assertEquals(listOf("in"), matched.map { it.id })
    }

    @Test
    fun `stopped actions listed for correlation protocol`() {
        val records = listOf(
            sampleAction("ok", 1, 2).copy(status = ActionStatus.OK),
            sampleAction("stop", 3, 4).copy(
                type = OperatorActionType.SAFETY_STOP,
                status = ActionStatus.STOPPED,
                stopReason = "order_screen:оформление заказа",
            ),
        )
        val stopped = ActionEventMatcher.stoppedActions(records)
        assertEquals(1, stopped.size)
        assertEquals("order_screen:оформление заказа", stopped.first().stopReason)
        assertTrue(stopped.first().type == OperatorActionType.SAFETY_STOP)
    }

    private fun sampleAction(
        actionId: String,
        startNanos: Long,
        endNanos: Long,
        session: String? = "s1",
    ) = OperatorActionRecord(
        actionId = actionId,
        type = OperatorActionType.TAP_CALENDAR_NEXT_DAY,
        sessionId = session,
        startedAtUtcMs = 1L,
        startedElapsedRealtimeNanos = startNanos,
        endedAtUtcMs = 2L,
        endedElapsedRealtimeNanos = endNanos,
    )

    private fun event(
        id: String,
        actionId: String?,
        nanos: Long,
        session: String = "s1",
    ) = ObserverEvent(
        id = id,
        sessionId = session,
        timestampMs = 1L,
        source = EventSource.TARGET_APP,
        type = "view_clicked",
        payloadJson = "{}",
        elapsedRealtimeNanos = nanos,
        seq = 1L,
        operatorActionId = actionId,
    )
}
