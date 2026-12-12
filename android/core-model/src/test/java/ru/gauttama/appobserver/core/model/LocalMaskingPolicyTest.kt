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
    fun `disable blocks upload until user re-enables`() {
        val t0 = 1_000_000L
        val disabled = LocalMaskingPolicy.disable(t0)
        assertFalse(disabled.maskingEnabled)
        assertFalse(LocalMaskingPolicy.isMaskingActive(disabled, t0))
        assertFalse(LocalMaskingPolicy.canUpload(disabled, t0))
        assertFalse(LocalMaskingPolicy.canUpload(disabled, t0 + 60_000L))
        val enabled = LocalMaskingPolicy.enable()
        assertTrue(LocalMaskingPolicy.canUpload(enabled, t0 + 120_000L))
    }

    @Test
    fun `OFF stays OFF after long time`() {
        val t0 = 5_000_000L
        val disabled = LocalMaskingPolicy.disable(t0)
        val later = t0 + 24L * 60L * 60L * 1000L // сутки
        assertFalse(LocalMaskingPolicy.isMaskingActive(disabled, later))
        assertFalse(LocalMaskingPolicy.canUpload(disabled, later))
        assertFalse(disabled.maskingEnabled)
        assertEquals(t0, disabled.disabledAtMs)
    }

    @Test
    fun `OFF stays OFF across simulated new session timestamps`() {
        val disabled = LocalMaskingPolicy.disable(10L)
        // Старты «новых сессий» больше не трогают state — только пользователь.
        assertFalse(LocalMaskingPolicy.isMaskingActive(disabled, 20L))
        assertFalse(LocalMaskingPolicy.canUpload(disabled, 20L))
        assertFalse(LocalMaskingPolicy.isMaskingActive(disabled, 999_999L))
        assertFalse(LocalMaskingPolicy.canUpload(disabled, 999_999L))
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
    fun `gate OFF does not auto reenable over time`() {
        val t0 = 1_000L
        LocalMaskingGate.setMaskingEnabled(false, t0)
        assertFalse(LocalMaskingGate.canUpload(t0 + 1))
        val dayLater = t0 + 24L * 60L * 60L * 1000L
        assertFalse(LocalMaskingGate.isMaskingActive(dayLater))
        assertFalse(LocalMaskingGate.snapshot().maskingEnabled)
        assertFalse(LocalMaskingGate.canUpload(dayLater))
        assertEquals("user_disable", LocalMaskingGate.lastChangeReason)
    }

    @Test
    fun `gate OFF survives new session wall clock without user toggle`() {
        LocalMaskingGate.setMaskingEnabled(false, 50L)
        // Нет onSessionStart — состояние должно остаться OFF.
        assertFalse(LocalMaskingGate.snapshot().maskingEnabled)
        assertFalse(LocalMaskingGate.canUpload(60L))
        assertFalse(LocalMaskingGate.canUpload(1_000_000L))
        assertEquals("user_disable", LocalMaskingGate.lastChangeReason)
    }
}
