package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventClockTest {

    @Test
    fun `fixed clock returns same stamp repeatedly`() {
        val clock = EventClock.fixed(wallClockUtcMs = 1_700_000_000_100L, elapsedRealtimeNanos = 42L)
        val a = clock.stamp()
        val b = clock.stamp()
        assertEquals(1_700_000_000_100L, a.wallClockUtcMs)
        assertEquals(42L, a.elapsedRealtimeNanos)
        assertEquals(a, b)
    }

    @Test
    fun `system clock produces non-negative elapsed nanos`() {
        val stamp = EventClock.system().stamp()
        assertTrue(stamp.wallClockUtcMs > 0L)
        assertTrue(stamp.elapsedRealtimeNanos >= 0L)
    }
}
