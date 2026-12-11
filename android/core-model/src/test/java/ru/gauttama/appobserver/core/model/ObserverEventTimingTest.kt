package ru.gauttama.appobserver.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObserverEventTimingTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `create stamps wall clock and elapsed nanos from clock`() {
        val clock = EventClock.fixed(wallClockUtcMs = 99L, elapsedRealtimeNanos = 1_000_000L)
        val event = ObserverEvent.create(
            sessionId = "s1",
            source = EventSource.TARGET_APP,
            type = "view_clicked",
            payloadJson = "{}",
            clock = clock,
        )
        assertEquals("s1", event.sessionId)
        assertEquals(99L, event.timestampMs)
        assertEquals(1_000_000L, event.elapsedRealtimeNanos)
        assertEquals(0L, event.seq)
        assertNull(event.operatorActionId)
    }

    @Test
    fun `create accepts seq and operatorActionId`() {
        val clock = EventClock.fixed(1L, 2L)
        val event = ObserverEvent.create(
            sessionId = "s1",
            source = EventSource.OPERATOR,
            type = "tap",
            payloadJson = "{}",
            clock = clock,
            seq = 7L,
            operatorActionId = "bot-action-42",
        )
        assertEquals(7L, event.seq)
        assertEquals("bot-action-42", event.operatorActionId)
    }

    @Test
    fun `sequencer stamps sequential events for sync`() {
        val clock = EventClock.fixed(1_700L, 500L)
        val sequencer = SessionEventSequencer()
        val first = ObserverEvent.create(
            sessionId = "sess",
            source = EventSource.SYSTEM,
            type = "session_started",
            payloadJson = "{}",
            clock = clock,
            seq = sequencer.next(),
        )
        val second = ObserverEvent.create(
            sessionId = "sess",
            source = EventSource.TARGET_APP,
            type = "window_state_changed",
            payloadJson = "{}",
            clock = clock,
            seq = sequencer.next(),
            operatorActionId = null,
        )
        assertEquals(1L, first.seq)
        assertEquals(2L, second.seq)
        assertTrue(first.elapsedRealtimeNanos == second.elapsedRealtimeNanos)
        assertEquals(first.timestampMs, second.timestampMs)
    }

    @Test
    fun `serialization round-trip keeps sync fields`() {
        val event = ObserverEvent(
            id = "e1",
            sessionId = "s1",
            timestampMs = 100L,
            source = EventSource.TARGET_APP,
            type = "view_focused",
            payloadJson = "{}",
            elapsedRealtimeNanos = 999L,
            seq = 3L,
            operatorActionId = "op-9",
        )
        val encoded = json.encodeToString(ObserverEvent.serializer(), event)
        val decoded = json.decodeFromString(ObserverEvent.serializer(), encoded)
        assertEquals(event, decoded)
        assertTrue(encoded.contains("elapsedRealtimeNanos"))
        assertTrue(encoded.contains("operatorActionId"))
    }

    @Test
    fun `legacy json without sync fields deserializes with defaults`() {
        val legacy =
            """
            {
              "id":"e1",
              "sessionId":"s1",
              "timestampMs":100,
              "source":"TARGET_APP",
              "type":"view_clicked",
              "payloadJson":"{}"
            }
            """.trimIndent()
        val decoded = json.decodeFromString(ObserverEvent.serializer(), legacy)
        assertEquals(0L, decoded.elapsedRealtimeNanos)
        assertEquals(0L, decoded.seq)
        assertNull(decoded.operatorActionId)
    }
}
