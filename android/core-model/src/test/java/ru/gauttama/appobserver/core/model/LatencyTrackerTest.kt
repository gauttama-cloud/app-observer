package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LatencyTrackerTest {

    private val tracker = LatencyTracker(LatencyConfig(thresholdMs = 1_000, hangTimeoutMs = 5_000))

    @Test
    fun `click then fast content change below threshold is ignored`() {
        assertNull(
            tracker.onEvent(
                LatencyInput("view_clicked", "com.app", "MainActivity", 1_000),
            ),
        )
        assertNull(
            tracker.onEvent(
                LatencyInput("window_content_changed", "com.app", "MainActivity", 1_500),
            ),
        )
    }

    @Test
    fun `click then slow content change emits latency ms`() {
        tracker.onEvent(LatencyInput("view_clicked", "com.app", "A", 1_000))
        val obs = tracker.onEvent(
            LatencyInput("window_content_changed", "com.app", "B", 2_800),
        )
        assertNotNull(obs)
        assertEquals(1_800L, obs!!.latencyMs)
        assertEquals("view_clicked", obs.actionType)
        assertEquals("com.app", obs.packageName)
        assertEquals("B", obs.screenClass)
        assertFalse(obs.hung)
    }

    @Test
    fun `tap action carries related event id into latency`() {
        tracker.onEvent(
            LatencyInput(
                type = "tap",
                packageName = "com.app",
                className = "Main",
                timestampMs = 100,
                relatedActionEventId = "tap-1",
            ),
        )
        val obs = tracker.onEvent(
            LatencyInput("window_content_changed", "com.app", "Main", 2_100),
        )
        assertNotNull(obs)
        assertEquals("tap", obs!!.actionType)
        assertEquals("tap-1", obs.relatedActionEventId)
        assertEquals(2_000L, obs.latencyMs)
    }

    @Test
    fun `scroll and text input are actions`() {
        tracker.onEvent(LatencyInput("view_scrolled", "com.app", "List", 100))
        val scrollLatency = tracker.onEvent(
            LatencyInput("window_content_changed", "com.app", "List", 2_100),
        )
        assertEquals(2_000L, scrollLatency!!.latencyMs)
        assertEquals("view_scrolled", scrollLatency.actionType)

        tracker.onEvent(LatencyInput("view_text_changed", "com.app", "Edit", 3_000))
        val textLatency = tracker.onEvent(
            LatencyInput("window_content_changed", "com.app", "Edit", 4_500),
        )
        assertEquals(1_500L, textLatency!!.latencyMs)
        assertEquals("view_text_changed", textLatency.actionType)
    }

    @Test
    fun `window change then content change measures navigation latency`() {
        tracker.onEvent(LatencyInput("window_state_changed", "com.app", "Login", 10))
        val obs = tracker.onEvent(
            LatencyInput("window_content_changed", "com.app", "Home", 2_010),
        )
        assertEquals(2_000L, obs!!.latencyMs)
        assertEquals("window_state_changed", obs.actionType)
        assertEquals("Home", obs.screenClass)
    }

    @Test
    fun `hang timeout emits hung latency without response`() {
        tracker.onEvent(LatencyInput("view_clicked", "com.app", "A", 0))
        assertNull(tracker.onTick(4_999))
        val hung = tracker.onTick(5_000)
        assertNotNull(hung)
        assertTrue(hung!!.hung)
        assertEquals(5_000L, hung.latencyMs)
        assertEquals("view_clicked", hung.actionType)
        // Повторный тик без нового действия — ничего.
        assertNull(tracker.onTick(6_000))
    }

    @Test
    fun `new action before hang replaces pending without false hang`() {
        tracker.onEvent(LatencyInput("view_clicked", "com.app", "A", 0))
        // Новое действие через 2 с (< hang 5 с) — hang не эмитится.
        assertNull(tracker.onEvent(LatencyInput("view_clicked", "com.app", "A", 2_000)))
        val obs = tracker.onEvent(
            LatencyInput("window_content_changed", "com.app", "A", 3_500),
        )
        assertEquals(1_500L, obs!!.latencyMs)
        assertFalse(obs.hung)
    }

    @Test
    fun `ignores events without package`() {
        assertNull(tracker.onEvent(LatencyInput("view_clicked", null, "A", 0)))
        assertNull(tracker.onEvent(LatencyInput("view_clicked", "  ", "A", 0)))
    }

    @Test
    fun `reset clears pending`() {
        tracker.onEvent(LatencyInput("view_clicked", "com.app", "A", 0))
        tracker.reset()
        assertNull(tracker.onTick(10_000))
    }
}
