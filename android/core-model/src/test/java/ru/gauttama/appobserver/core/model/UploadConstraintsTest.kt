package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadConstraintsTest {

    @Test
    fun `upload disabled without url or key`() {
        assertFalse(UploadConstraints().isServerConfigured)
        assertFalse(UploadConstraints(serverBaseUrl = "http://115.186.9.41").isServerConfigured)
        assertFalse(UploadConstraints(deviceApiKey = "secret").isServerConfigured)
    }

    @Test
    fun `upload enabled when url and key set`() {
        assertTrue(
            UploadConstraints(
                serverBaseUrl = "http://115.186.9.41",
                deviceApiKey = "secret",
            ).isServerConfigured,
        )
    }
}
