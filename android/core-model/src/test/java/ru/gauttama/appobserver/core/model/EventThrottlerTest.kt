package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventThrottlerTest {

    @Test
    fun `dedupes identical fingerprints inside window`() {
        val throttler = EventThrottler(
            EventThrottlePolicy(noisySampleDropRate = 0.0),
            random = { 1.0 },
        )
        assertTrue(throttler.shouldAccept("view_clicked", "fp-1", 1_000))
        assertFalse(throttler.shouldAccept("view_clicked", "fp-1", 1_100))
        assertTrue(throttler.shouldAccept("view_clicked", "fp-1", 2_000))
    }
}
