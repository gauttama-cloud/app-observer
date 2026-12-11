package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadConstraintsTest {

    @Test
    fun `upload disabled without url or key`() {
        assertFalse(UploadConstraints().isServerConfigured)
        assertFalse(UploadConstraints(serverBaseUrl = "https://observer.example.com").isServerConfigured)
        assertFalse(UploadConstraints(deviceApiKey = "secret").isServerConfigured)
    }

    @Test
    fun `upload enabled when url and key set`() {
        assertTrue(
            UploadConstraints(
                serverBaseUrl = "https://observer.example.com",
                deviceApiKey = "secret",
            ).isServerConfigured,
        )
    }

    @Test
    fun `realtime flush defaults are positive`() {
        val defaults = UploadConstraints()
        assertTrue(defaults.flushIntervalSeconds > 0L)
        assertTrue(defaults.flushEventThreshold > 0)
    }
}
