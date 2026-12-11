package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A11yConnectionStatusTest {

    @Test
    fun `processBound alone is connected`() {
        assertTrue(
            A11yConnectionStatus.isEffectivelyConnected(
                processBound = true,
                lastHeartbeatAtMs = null,
                nowMs = 1000L,
            ),
        )
    }

    @Test
    fun `fresh heartbeat without processBound is connected`() {
        assertTrue(
            A11yConnectionStatus.isEffectivelyConnected(
                processBound = false,
                lastHeartbeatAtMs = 900L,
                nowMs = 1000L,
                freshMs = 60_000L,
            ),
        )
    }

    @Test
    fun `stale heartbeat is not connected`() {
        assertFalse(
            A11yConnectionStatus.isEffectivelyConnected(
                processBound = false,
                lastHeartbeatAtMs = 1L,
                nowMs = 100_000L,
                freshMs = 60_000L,
            ),
        )
    }

    @Test
    fun `no bind and no heartbeat is not connected`() {
        assertFalse(
            A11yConnectionStatus.isEffectivelyConnected(
                processBound = false,
                lastHeartbeatAtMs = null,
                nowMs = 1L,
            ),
        )
    }

    @Test
    fun `stale a11y process error detection`() {
        assertTrue(
            A11yConnectionStatus.isStaleA11yProcessError(
                "a11y: в настройках вкл, но не в процессе — выключите и снова включите спец. возможности (после force-stop Realme не перепривязывает)",
            ),
        )
        assertTrue(
            A11yConnectionStatus.isStaleA11yProcessError(
                "a11y: ожидание bind службы — если события не пойдут",
            ),
        )
        assertFalse(A11yConnectionStatus.isStaleA11yProcessError("fgs: нет POST_NOTIFICATIONS"))
        assertFalse(A11yConnectionStatus.isStaleA11yProcessError(null))
    }
}
