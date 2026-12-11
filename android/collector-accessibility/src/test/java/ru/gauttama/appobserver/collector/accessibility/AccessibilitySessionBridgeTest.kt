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
        AccessibilitySessionBridge.publishAllowlist(emptySet())
        AccessibilitySessionBridge.markServiceConnected(false)
        AccessibilitySessionBridge.onAllowlistChanged = null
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
        AccessibilitySessionBridge.publishAllowlist(setOf("com.a", "com.b"))
        assertEquals(2, AccessibilitySessionBridge.diagnostics.value.allowlistSize)
        assertEquals(setOf("com.a", "com.b"), seen)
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
