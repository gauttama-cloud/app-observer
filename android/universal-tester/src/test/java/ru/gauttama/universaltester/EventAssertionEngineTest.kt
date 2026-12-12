package ru.gauttama.universaltester

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.universaltester.assertion.AssertionContext
import ru.gauttama.universaltester.assertion.AssertionKind
import ru.gauttama.universaltester.assertion.AssertionStatus
import ru.gauttama.universaltester.assertion.EventAssertionEngine
import ru.gauttama.universaltester.assertion.EventAssertionSpec
import ru.gauttama.universaltester.assertion.StepTimeWindow

class EventAssertionEngineTest {

    private fun event(
        id: String,
        type: String,
        nanos: Long,
        payload: String = "{}",
        operatorActionId: String? = null,
    ) = ObserverEvent(
        id = id,
        sessionId = "sess",
        timestampMs = 1_700_000_000_000L + nanos / 1_000_000,
        source = EventSource.TARGET_APP,
        type = type,
        payloadJson = payload,
        elapsedRealtimeNanos = nanos,
        seq = 1,
        operatorActionId = operatorActionId,
    )

    @Test
    fun `event type present and absent`() {
        val events = listOf(
            event("1", "window_state_changed", 100),
            event("2", "view_scrolled", 200),
        )
        val present = EventAssertionEngine.evaluate(
            EventAssertionSpec(AssertionKind.EVENT_TYPE_PRESENT, eventType = "view_scrolled"),
            events,
        )
        val absent = EventAssertionEngine.evaluate(
            EventAssertionSpec(AssertionKind.EVENT_TYPE_ABSENT, eventType = "session_error"),
            events,
        )
        assertEquals(AssertionStatus.PASSED, present.status)
        assertEquals(AssertionStatus.PASSED, absent.status)
    }

    @Test
    fun `max latency fails on offender`() {
        val events = listOf(
            event("1", "latency", 100, """{"delayMs":50}"""),
            event("2", "latency", 200, """{"delayMs":5000}"""),
        )
        val outcome = EventAssertionEngine.evaluate(
            EventAssertionSpec(AssertionKind.MAX_LATENCY_MS, maxLatencyMs = 1000),
            events,
        )
        assertEquals(AssertionStatus.FAILED, outcome.status)
        assertTrue(outcome.matchedEventIds.contains("2"))
    }

    @Test
    fun `operatorActionId correlation and step window`() {
        val events = listOf(
            event("a", "tap", 150, operatorActionId = "act-1"),
            event("b", "tap", 500, operatorActionId = "act-2"),
        )
        val byId = EventAssertionEngine.evaluate(
            EventAssertionSpec(
                kind = AssertionKind.HAS_OPERATOR_ACTION_ID,
                operatorActionId = "act-1",
            ),
            events,
        )
        assertEquals(AssertionStatus.PASSED, byId.status)

        val ctx = AssertionContext(
            stepWindows = mapOf(
                "s1" to StepTimeWindow("s1", 100, 200),
            ),
        )
        val inWindow = EventAssertionEngine.evaluate(
            EventAssertionSpec(
                kind = AssertionKind.MIN_EVENT_COUNT,
                minCount = 1,
                afterStepId = "s1",
            ),
            events,
            ctx,
        )
        assertEquals(AssertionStatus.PASSED, inWindow.status)
        assertEquals(listOf("a"), inWindow.matchedEventIds)
    }

    @Test
    fun `no hang or error passes clean journal`() {
        val events = listOf(event("1", "window_state_changed", 10))
        val outcome = EventAssertionEngine.evaluate(
            EventAssertionSpec(AssertionKind.NO_HANG_OR_ERROR, maxLatencyMs = 1000),
            events,
        )
        assertEquals(AssertionStatus.PASSED, outcome.status)
    }
}
