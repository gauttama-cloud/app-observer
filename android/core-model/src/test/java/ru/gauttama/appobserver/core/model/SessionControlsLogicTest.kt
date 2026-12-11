package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.gauttama.appobserver.core.model.SessionControlsLogic.StartBlockReason
import ru.gauttama.appobserver.core.model.SessionControlsLogic.StartHintAction

class SessionControlsLogicTest {

    @Test
    fun `start enabled only when consent allowlist and accessibility ready`() {
        val ok = SessionControlsLogic.compute(
            consentGranted = true,
            isRecording = false,
            allowlistEmpty = false,
            accessibilityEnabled = true,
        )
        assertTrue(ok.startEnabled)
        assertFalse(ok.stopEnabled)
        assertNull(ok.startBlockReason)
    }

    @Test
    fun `empty allowlist disables start with focus list hint`() {
        val c = SessionControlsLogic.compute(
            consentGranted = true,
            isRecording = false,
            allowlistEmpty = true,
            accessibilityEnabled = true,
        )
        assertFalse(c.startEnabled)
        assertFalse(c.stopEnabled)
        assertEquals(StartBlockReason.EMPTY_ALLOWLIST, c.startBlockReason)
        assertEquals(StartHintAction.FOCUS_APP_LIST, c.startHintAction)
        assertTrue(c.startHintMessage!!.contains("не выбрано", ignoreCase = true))
    }

    @Test
    fun `accessibility off disables start with open settings hint`() {
        val c = SessionControlsLogic.compute(
            consentGranted = true,
            isRecording = false,
            allowlistEmpty = false,
            accessibilityEnabled = false,
        )
        assertFalse(c.startEnabled)
        assertEquals(StartBlockReason.ACCESSIBILITY_OFF, c.startBlockReason)
        assertEquals(StartHintAction.OPEN_ACCESSIBILITY, c.startHintAction)
    }

    @Test
    fun `empty allowlist checked before accessibility`() {
        val c = SessionControlsLogic.compute(
            consentGranted = true,
            isRecording = false,
            allowlistEmpty = true,
            accessibilityEnabled = false,
        )
        assertEquals(StartBlockReason.EMPTY_ALLOWLIST, c.startBlockReason)
    }

    @Test
    fun `stop enabled only while recording`() {
        val idle = SessionControlsLogic.compute(true, false, false, true)
        assertFalse(idle.stopEnabled)

        val live = SessionControlsLogic.compute(true, true, false, true)
        assertTrue(live.stopEnabled)
        assertFalse(live.startEnabled)
        assertEquals(StartBlockReason.ALREADY_RECORDING, live.startBlockReason)
    }

    @Test
    fun `no consent blocks start`() {
        val c = SessionControlsLogic.compute(
            consentGranted = false,
            isRecording = false,
            allowlistEmpty = false,
            accessibilityEnabled = true,
        )
        assertFalse(c.startEnabled)
        assertEquals(StartBlockReason.NO_CONSENT, c.startBlockReason)
    }
}
