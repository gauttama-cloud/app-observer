package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskedFramePolicyTest {
    @Test
    fun `default is lean for upload budget`() {
        val p = MaskedFramePolicy.DEFAULT
        assertEquals(0.5f, p.maxFps)
        assertEquals(360, p.maxWidthPx)
        assertEquals(45, p.jpegQuality)
        assertTrue(p.captureOnWindowChange)
        assertTrue(p.captureOnGesture)
        assertTrue(p.skipNearDuplicate)
        assertTrue(p.redactDigitLikeRegions)
        assertEquals(2000L, p.minIntervalMs)
    }

    @Test
    fun `sharper and minimal presets stay in safe ranges`() {
        assertTrue(MaskedFramePolicy.SHARPER.maxWidthPx <= 480)
        assertTrue(MaskedFramePolicy.MINIMAL.maxFps <= 0.5f)
        assertTrue(MaskedFramePolicy.MINIMAL.maxWidthPx >= 160)
    }
}
