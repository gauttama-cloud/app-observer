package ru.gauttama.appobserver.collector.accessibility

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.FrameRedactLogic
import ru.gauttama.appobserver.core.model.ObserverEvent

class AccessibilitySessionBridgeTest {

    @Before
    fun setUp() {
        AccessibilitySessionBridge.clearSessionRuntime()
        AccessibilitySessionBridge.onAllowlistChanged = null
        AccessibilitySessionBridge.onRedactBoundsChanged = null
        AccessibilitySessionBridge.resetDiagnostics()
    }

    @After
    fun tearDown() {
        AccessibilitySessionBridge.clearSessionRuntime()
        AccessibilitySessionBridge.onAllowlistChanged = null
        AccessibilitySessionBridge.onRedactBoundsChanged = null
        AccessibilitySessionBridge.resetDiagnostics()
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
    fun `heartbeat makes effectively connected and clears stale a11y error`() {
        AccessibilitySessionBridge.recordError(
            "a11y: в настройках вкл, но не в процессе — выключите и снова включите спец. возможности (после force-stop Realme не перепривязывает)",
        )
        assertFalse(AccessibilitySessionBridge.isEffectivelyConnected())
        AccessibilitySessionBridge.heartbeat(atMs = 1_000_000L)
        assertTrue(AccessibilitySessionBridge.isEffectivelyConnected(nowMs = 1_000_100L))
        assertNull(AccessibilitySessionBridge.diagnostics.value.lastError)
    }

    @Test
    fun `recordEvent after false negative clears process error`() {
        AccessibilitySessionBridge.recordError(
            "a11y: ожидание bind службы — если события не пойдут",
        )
        assertFalse(AccessibilitySessionBridge.isEffectivelyConnected())
        AccessibilitySessionBridge.recordEvent("view_clicked", atMs = 2_000_000L)
        assertTrue(AccessibilitySessionBridge.diagnostics.value.processBound)
        assertTrue(AccessibilitySessionBridge.isEffectivelyConnected(nowMs = 2_000_100L))
        assertNull(AccessibilitySessionBridge.diagnostics.value.lastError)
        assertEquals(1, AccessibilitySessionBridge.diagnostics.value.eventsEmitted)
    }

    @Test
    fun `recordSeen and recordSkipped track filter diagnostics`() {
        AccessibilitySessionBridge.recordSeen("com.coloros.calculator", atMs = 3_000_000L)
        AccessibilitySessionBridge.recordSkipped("com.coloros.calculator", "not_in_allowlist")
        val d = AccessibilitySessionBridge.diagnostics.value
        assertTrue(d.processBound)
        assertEquals(1, d.eventsSeen)
        assertEquals(1, d.eventsSkipped)
        assertEquals("com.coloros.calculator", d.lastSeenPackage)
        assertEquals("not_in_allowlist", d.lastSkipReason)
    }

    @Test
    fun `resetSessionCounters clears emit seen skip but keeps heartbeat`() {
        AccessibilitySessionBridge.heartbeat(atMs = 50L)
        AccessibilitySessionBridge.publishAllowlist(setOf("com.a"))
        AccessibilitySessionBridge.recordEvent("x", atMs = 50L)
        AccessibilitySessionBridge.recordSeen("com.a", atMs = 50L)
        AccessibilitySessionBridge.recordSkipped("com.b", "not_in_allowlist")
        AccessibilitySessionBridge.resetSessionCounters()
        val d = AccessibilitySessionBridge.diagnostics.value
        assertEquals(0, d.eventsEmitted)
        assertEquals(0, d.eventsSeen)
        assertEquals(0, d.eventsSkipped)
        assertEquals(1, d.allowlistSize)
        assertTrue(d.processBound)
        assertEquals(50L, d.lastHeartbeatAtMs)
        assertNull(d.lastSkippedPackage)
    }

    @Test
    fun `clearSessionRuntime clears active session and sink`() {
        AccessibilitySessionBridge.activeSessionId = "s1"
        AccessibilitySessionBridge.eventSink = EventSink { }
        AccessibilitySessionBridge.publishRedactBounds(
            listOf(FrameRedactLogic.Bounds(1, 2, 3, 4)),
        )
        AccessibilitySessionBridge.clearSessionRuntime()
        assertNull(AccessibilitySessionBridge.activeSessionId)
        assertNull(AccessibilitySessionBridge.eventSink)
        assertTrue(AccessibilitySessionBridge.latestRedactBounds.isEmpty())
    }

    @Test
    fun `publishRedactBounds stores and notifies callback`() {
        var seen: List<FrameRedactLogic.Bounds>? = null
        AccessibilitySessionBridge.onRedactBoundsChanged = { seen = it }
        val bounds = listOf(FrameRedactLogic.Bounds(10, 20, 30, 40))
        AccessibilitySessionBridge.publishRedactBounds(bounds)
        assertEquals(bounds, AccessibilitySessionBridge.latestRedactBounds)
        assertEquals(bounds, seen)
    }

    @Test
    fun `assignSeqIfNeeded fills seq once and resetSessionCounters restarts`() {
        AccessibilitySessionBridge.resetSessionCounters()
        val base = ObserverEvent(
            id = "e1",
            sessionId = "s1",
            timestampMs = 10L,
            source = EventSource.TARGET_APP,
            type = "view_clicked",
            payloadJson = "{}",
            elapsedRealtimeNanos = 100L,
        )
        val first = AccessibilitySessionBridge.assignSeqIfNeeded(base)
        val second = AccessibilitySessionBridge.assignSeqIfNeeded(base)
        val kept = AccessibilitySessionBridge.assignSeqIfNeeded(first.copy(id = "e3"))
        assertEquals(1L, first.seq)
        assertEquals(2L, second.seq)
        assertEquals(1L, kept.seq)
        AccessibilitySessionBridge.resetSessionCounters()
        val again = AccessibilitySessionBridge.assignSeqIfNeeded(base)
        assertEquals(1L, again.seq)
    }
}
