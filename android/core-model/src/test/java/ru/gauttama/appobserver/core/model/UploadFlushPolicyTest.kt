package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadFlushPolicyTest {

    @Test
    fun `count trigger fires at threshold`() {
        assertFalse(UploadFlushPolicy.shouldFlushByCount(24, 25))
        assertTrue(UploadFlushPolicy.shouldFlushByCount(25, 25))
        assertTrue(UploadFlushPolicy.shouldFlushByCount(100, 25))
    }

    @Test
    fun `count trigger disabled when threshold zero`() {
        assertFalse(UploadFlushPolicy.shouldFlushByCount(1_000, 0))
    }

    @Test
    fun `time trigger after interval`() {
        assertFalse(UploadFlushPolicy.shouldFlushByTime(1_000L, 1_000L + 9_999L, 10L))
        assertTrue(UploadFlushPolicy.shouldFlushByTime(1_000L, 1_000L + 10_000L, 10L))
    }

    @Test
    fun `time trigger disabled when interval zero`() {
        assertFalse(UploadFlushPolicy.shouldFlushByTime(0L, 60_000L, 0L))
    }

    @Test
    fun `combined flush either trigger`() {
        assertTrue(
            UploadFlushPolicy.shouldFlush(
                eventsSinceFlush = 25,
                eventThreshold = 25,
                lastFlushAtMs = 0L,
                nowMs = 1L,
                intervalSeconds = 0L,
            ),
        )
        assertTrue(
            UploadFlushPolicy.shouldFlush(
                eventsSinceFlush = 0,
                eventThreshold = 25,
                lastFlushAtMs = 0L,
                nowMs = 20_000L,
                intervalSeconds = 10L,
            ),
        )
        assertFalse(
            UploadFlushPolicy.shouldFlush(
                eventsSinceFlush = 3,
                eventThreshold = 25,
                lastFlushAtMs = 10_000L,
                nowMs = 12_000L,
                intervalSeconds = 10L,
            ),
        )
    }

    @Test
    fun `selectUnuploaded skips already uploaded and respects limit`() {
        val events = listOf(
            event("a", seq = 1),
            event("b", seq = 2),
            event("c", seq = 3),
            event("d", seq = 4),
        )
        val batch = UploadFlushPolicy.selectUnuploaded(
            events = events,
            uploadedIds = setOf("a", "c"),
            limit = 2,
        )
        assertEquals(listOf("b", "d"), batch.map { it.id })
    }

    @Test
    fun `selectUnuploaded empty when all uploaded or limit zero`() {
        val events = listOf(event("a", seq = 1), event("b", seq = 2))
        assertTrue(
            UploadFlushPolicy.selectUnuploaded(events, uploadedIds = setOf("a", "b"), limit = 10)
                .isEmpty(),
        )
        assertTrue(
            UploadFlushPolicy.selectUnuploaded(events, uploadedIds = emptySet(), limit = 0)
                .isEmpty(),
        )
    }

    @Test
    fun `selectUnuploaded orders by seq then timing`() {
        val events = listOf(
            event("late", seq = 2, elapsed = 20L, ts = 200L),
            event("early", seq = 1, elapsed = 10L, ts = 100L),
            event("no-seq-b", seq = 0, elapsed = 5L, ts = 50L),
            event("no-seq-a", seq = 0, elapsed = 1L, ts = 40L),
        )
        val ordered = UploadFlushPolicy.selectUnuploaded(events, emptySet(), limit = 10)
        assertEquals(listOf("early", "late", "no-seq-a", "no-seq-b"), ordered.map { it.id })
    }

    private fun event(
        id: String,
        seq: Long,
        elapsed: Long = seq * 10,
        ts: Long = seq * 100,
    ): ObserverEvent =
        ObserverEvent(
            id = id,
            sessionId = "s1",
            timestampMs = ts,
            source = EventSource.TARGET_APP,
            type = "tap",
            payloadJson = "{}",
            elapsedRealtimeNanos = elapsed,
            seq = seq,
        )
}
