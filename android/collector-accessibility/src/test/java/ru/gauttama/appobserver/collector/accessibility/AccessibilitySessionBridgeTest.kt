package ru.gauttama.appobserver.collector.accessibility

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AccessibilitySessionBridgeTest {

    @Before
    fun setUp() {
        AccessibilitySessionBridge.clearSessionRuntime()
        AccessibilitySessionBridge.onAllowlistChanged = null
        AccessibilitySessionBridge.publishAllowlist(emptySet())
        AccessibilitySessionBridge.markServiceConnected(false)
        AccessibilitySessionBridge.resetSessionCounters()
    }

    @After
    fun tearDown() {
        AccessibilitySessionBridge.clearSessionRuntime()
        AccessibilitySessionBridge.onAllowlistChanged = null
    }

    @Test
    fun `publishAllowlist updates size and notifies callback`() {
        var seen: Set<String>? = null
        AccessibilitySessionBridge.onAllowlistChanged = { seen = it }
        val applied = AccessibilitySessionBridge.publishAllowlist(setOf("com.a", "com.b"))
        assertTrue(applied)
        assertEquals(2, AccessibilitySessionBridge.diagnostics.value.allowlistSize)
        assertEquals(setOf("com.a", "com.b"), seen)
        assertTrue(AccessibilitySessionBridge.diagnostics.value.allowlistAppliedToService)
    }

    @Test
    fun `publishAllowlist without callback reports not applied`() {
        AccessibilitySessionBridge.onAllowlistChanged = null
        val applied = AccessibilitySessionBridge.publishAllowlist(setOf("com.a"))
        assertFalse(applied)
        assertFalse(AccessibilitySessionBridge.diagnostics.value.allowlistAppliedToService)
    }

    @Test
    fun `markServiceConnected toggles diagnostics`() {
        AccessibilitySessionBridge.markServiceConnected(true)
        assertTrue(AccessibilitySessionBridge.diagnostics.value.serviceConnected)
        AccessibilitySessionBridge.markServiceConnected(false)
        assertFalse(AccessibilitySessionBridge.diagnostics.value.serviceConnected)
    }

    @Test
    fun `recordEvent increments counter and last type`() {
        val before = AccessibilitySessionBridge.diagnostics.value.eventsEmitted
        AccessibilitySessionBridge.recordEvent("view_clicked", atMs = 42L)
        val d = AccessibilitySessionBridge.diagnostics.value
        assertEquals(before + 1, d.eventsEmitted)
        assertEquals(42L, d.lastEventAtMs)
        assertEquals("view_clicked", d.lastEventType)
    }

    @Test
    fun `recordSeen and recordSkipped track filter diagnostics`() {
        AccessibilitySessionBridge.recordSeen("com.coloros.calculator", atMs = 10L)
        AccessibilitySessionBridge.recordSkipped("com.coloros.calculator", "not_in_allowlist")
        val d = AccessibilitySessionBridge.diagnostics.value
        assertTrue(d.serviceConnected)
        assertEquals(1, d.eventsSeen)
        assertEquals(1, d.eventsSkipped)
        assertEquals("com.coloros.calculator", d.lastSeenPackage)
        assertEquals("com.coloros.calculator", d.lastSkippedPackage)
        assertEquals("not_in_allowlist", d.lastSkipReason)
    }

    @Test
    fun `resetSessionCounters clears emit seen skip but keeps allowlist`() {
        AccessibilitySessionBridge.publishAllowlist(setOf("com.a"))
        AccessibilitySessionBridge.recordEvent("x")
        AccessibilitySessionBridge.recordSeen("com.a")
        AccessibilitySessionBridge.recordSkipped("com.b", "not_in_allowlist")
        AccessibilitySessionBridge.resetSessionCounters()
        val d = AccessibilitySessionBridge.diagnostics.value
        assertEquals(0, d.eventsEmitted)
        assertEquals(0, d.eventsSeen)
        assertEquals(0, d.eventsSkipped)
        assertEquals(1, d.allowlistSize)
        assertNull(d.lastSkippedPackage)
    }

    @Test
    fun `recordError stores truncated message`() {
        AccessibilitySessionBridge.recordError("x".repeat(300), atMs = 7L)
        val d = AccessibilitySessionBridge.diagnostics.value
        assertEquals(240, d.lastError!!.length)
        assertEquals(7L, d.lastErrorAtMs)
    }

    @Test
    fun `clearSessionRuntime clears active session and sink`() {
        AccessibilitySessionBridge.activeSessionId = "s1"
        AccessibilitySessionBridge.eventSink = EventSink { }
        AccessibilitySessionBridge.clearSessionRuntime()
        assertNull(AccessibilitySessionBridge.activeSessionId)
        assertNull(AccessibilitySessionBridge.eventSink)
    }
}
