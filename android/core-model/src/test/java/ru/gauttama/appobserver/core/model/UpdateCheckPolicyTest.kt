package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckPolicyTest {
    @Test
    fun `newer version is available`() {
        assertTrue(UpdateCheckPolicy.isUpdateAvailable(1, 2))
        assertTrue(UpdateCheckPolicy.isUpdateAvailable(41, 42))
    }

    @Test
    fun `same or older is not an update`() {
        assertFalse(UpdateCheckPolicy.isUpdateAvailable(42, 42))
        assertFalse(UpdateCheckPolicy.isUpdateAvailable(50, 42))
        assertFalse(UpdateCheckPolicy.isUpdateAvailable(1, null))
    }
}
