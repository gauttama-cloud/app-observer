package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class DiagnosticsUiLogicTest {

    @Test
    fun `yesNo maps boolean`() {
        assertEquals("да", DiagnosticsUiLogic.yesNo(true))
        assertEquals("нет", DiagnosticsUiLogic.yesNo(false))
    }

    @Test
    fun `formatLastEventAt null is dash`() {
        assertEquals("—", DiagnosticsUiLogic.formatLastEventAt(null, 1_000L))
    }

    @Test
    fun `formatLastEventAt shows clock and age`() {
        // 12:00:00 UTC
        val at = 12L * 3600L * 1000L
        val now = at + 45_000L
        val text = DiagnosticsUiLogic.formatLastEventAt(
            at,
            now,
            timeZone = TimeZone.getTimeZone("UTC"),
        )
        assertEquals("12:00:00 (45с назад)", text)
    }

    @Test
    fun `sessionStatus covers idle and live`() {
        assertEquals("стоп", DiagnosticsUiLogic.sessionStatus(false, null))
        assertEquals("идёт", DiagnosticsUiLogic.sessionStatus(true, null))
        assertEquals(
            "идёт (abcdef12…)",
            DiagnosticsUiLogic.sessionStatus(true, "abcdef1234567890"),
        )
    }

    @Test
    fun `errorLine defaults to net`() {
        assertEquals("нет", DiagnosticsUiLogic.errorLine(null))
        assertEquals("нет", DiagnosticsUiLogic.errorLine("  "))
        assertEquals("boom", DiagnosticsUiLogic.errorLine("boom"))
    }

    @Test
    fun `snapshotLines has required diagnostic fields`() {
        val lines = DiagnosticsUiLogic.snapshotLines(
            settingsEnabled = true,
            serviceConnected = false,
            allowlistSize = 2,
            eventCount = 7,
            lastEventAtMs = null,
            nowMs = 0L,
            isRecording = false,
            sessionId = null,
            lastError = "fgs: нет POST_NOTIFICATIONS",
        )
        assertEquals(7, lines.size)
        assertTrue(lines[0].contains("да"))
        assertTrue(lines[1].contains("нет"))
        assertTrue(lines[2].contains("2"))
        assertTrue(lines[3].contains("7"))
        assertTrue(lines[4].contains("—"))
        assertTrue(lines[5].contains("стоп"))
        assertTrue(lines[6].contains("POST_NOTIFICATIONS"))
    }
}
