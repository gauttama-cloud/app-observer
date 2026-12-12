package ru.gauttama.appobserver.core.model

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LocalMaskingPolicyTest {

    @Before
    fun setUp() {
        LocalMaskingGate.resetToDefault()
        LocalMaskingGate.onChanged = null
    }

    @After
    fun tearDown() {
        LocalMaskingGate.resetToDefault()
        LocalMaskingGate.onChanged = null
    }

    @Test
    fun `default state has masking enabled`() {
        val s = LocalMaskingPolicy.defaultState()
        assertTrue(s.maskingEnabled)
        assertTrue(LocalMaskingPolicy.isMaskingActive(s, nowMs = 1_000L))
        assertTrue(LocalMaskingPolicy.canUpload(s, nowMs = 1_000L))
    }

    @Test
    fun `disable blocks upload until re-enabled`() {
        val t0 = 1_000_000L
        val disabled = LocalMaskingPolicy.disable(t0)
        assertFalse(disabled.maskingEnabled)
        assertFalse(LocalMaskingPolicy.isMaskingActive(disabled, t0))
        assertFalse(LocalMaskingPolicy.canUpload(disabled, t0))
        assertFalse(LocalMaskingPolicy.canUpload(disabled, t0 + 60_000L))
    }

    @Test
    fun `auto reenable after timeout`() {
        val t0 = 5_000_000L
        val disabled = LocalMaskingPolicy.disable(t0)
        val almost = t0 + LocalMaskingPolicy.AUTO_REENABLE_MS - 1
        assertFalse(LocalMaskingPolicy.isMaskingActive(disabled, almost))
        val after = t0 + LocalMaskingPolicy.AUTO_REENABLE_MS
        assertTrue(LocalMaskingPolicy.isMaskingActive(disabled, after))
        assertTrue(LocalMaskingPolicy.canUpload(disabled, after))
        val ticked = LocalMaskingPolicy.tick(disabled, after)
        assertTrue(ticked.maskingEnabled)
        assertEquals(null, ticked.disabledAtMs)
    }

    @Test
    fun `session start forces masking on`() {
        val disabled = LocalMaskingPolicy.disable(10L)
        val next = LocalMaskingPolicy.onSessionStart(disabled)
        assertTrue(next.maskingEnabled)
        assertTrue(LocalMaskingPolicy.canUpload(next, 20L))
    }

    @Test
    fun `gate canUpload false while user disabled`() {
        val t0 = 100L
        LocalMaskingGate.setMaskingEnabled(false, t0)
        assertFalse(LocalMaskingGate.isMaskingActive(t0))
        assertFalse(LocalMaskingGate.canUpload(t0))
        LocalMaskingGate.setMaskingEnabled(true, t0 + 1)
        assertTrue(LocalMaskingGate.canUpload(t0 + 1))
    }

    @Test
    fun `gate auto reenable via isMaskingActive tick`() {
        val t0 = 1_000L
        LocalMaskingGate.setMaskingEnabled(false, t0)
        assertFalse(LocalMaskingGate.canUpload(t0 + 1))
        assertTrue(LocalMaskingGate.isMaskingActive(t0 + LocalMaskingPolicy.AUTO_REENABLE_MS))
        assertTrue(LocalMaskingGate.snapshot().maskingEnabled)
        assertTrue(LocalMaskingGate.canUpload(t0 + LocalMaskingPolicy.AUTO_REENABLE_MS))
    }

    @Test
    fun `gate onSessionStart reenables`() {
        LocalMaskingGate.setMaskingEnabled(false, 50L)
        LocalMaskingGate.onSessionStart(60L)
        assertTrue(LocalMaskingGate.snapshot().maskingEnabled)
        assertTrue(LocalMaskingGate.canUpload(60L))
        assertEquals("session_start", LocalMaskingGate.lastChangeReason)
    }

    @Test
    fun `remainingDisabledMs counts down`() {
        val t0 = 10_000L
        val s = LocalMaskingPolicy.disable(t0)
        assertEquals(
            LocalMaskingPolicy.AUTO_REENABLE_MS - 1_000L,
            LocalMaskingPolicy.remainingDisabledMs(s, t0 + 1_000L),
        )
        assertEquals(0L, LocalMaskingPolicy.remainingDisabledMs(LocalMaskingPolicy.enable(), t0))
    }
}
