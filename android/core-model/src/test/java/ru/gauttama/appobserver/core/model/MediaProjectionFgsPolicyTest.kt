package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaProjectionFgsPolicyTest {
    @Test
    fun `android 14 requires mediaProjection FGS before getMediaProjection`() {
        assertTrue(MediaProjectionFgsPolicy.requiresMediaProjectionFgsBeforeGetProjection(34))
        assertTrue(MediaProjectionFgsPolicy.requiresMediaProjectionFgsBeforeGetProjection(35))
        assertFalse(MediaProjectionFgsPolicy.requiresMediaProjectionFgsBeforeGetProjection(33))
    }

    @Test
    fun `journal stays specialUse and capture is separate mediaProjection`() {
        assertEquals("specialUse", MediaProjectionFgsPolicy.journalForegroundServiceType(34))
        assertEquals("mediaProjection", MediaProjectionFgsPolicy.captureForegroundServiceType(34))
        assertEquals("none", MediaProjectionFgsPolicy.journalForegroundServiceType(33))
        assertEquals("none", MediaProjectionFgsPolicy.captureForegroundServiceType(33))
    }

    @Test
    fun `android 14 requires callback before createVirtualDisplay`() {
        assertTrue(MediaProjectionFgsPolicy.requiresCallbackBeforeCreateVirtualDisplay(34))
        assertFalse(MediaProjectionFgsPolicy.requiresCallbackBeforeCreateVirtualDisplay(33))
    }

    @Test
    fun `startup order on android 14 with capture opt-in`() {
        val steps = MediaProjectionFgsPolicy.startupSteps(apiLevel = 34, screenCaptureOptIn = true)
        assertEquals(
            listOf(
                "startJournalFgs:specialUse",
                "requestSystemMediaProjectionConsent",
                "startCaptureFgs:mediaProjection",
                "getMediaProjection",
                "registerMediaProjectionCallback",
                "createVirtualDisplay",
                "startMaskedCapture",
            ),
            steps,
        )
        val callbackIdx = steps.indexOf("registerMediaProjectionCallback")
        val vdIdx = steps.indexOf("createVirtualDisplay")
        assertTrue(callbackIdx >= 0 && vdIdx > callbackIdx)
    }

    @Test
    fun `without capture opt-in only journal FGS`() {
        val steps = MediaProjectionFgsPolicy.startupSteps(apiLevel = 34, screenCaptureOptIn = false)
        assertEquals(listOf("startJournalFgs:specialUse"), steps)
    }
}
