package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerSettingsLogicTest {

    @Test
    fun `normalizeBaseUrl trims and strips trailing slash`() {
        assertEquals(
            "https://45-67-59-150.sslip.io",
            ServerSettingsLogic.normalizeBaseUrl("  https://45-67-59-150.sslip.io/  "),
        )
        assertEquals("", ServerSettingsLogic.normalizeBaseUrl("   "))
    }

    @Test
    fun `resolve prefers stored override then BuildConfig`() {
        assertEquals(
            "https://custom.example",
            ServerSettingsLogic.resolveServerBaseUrl(
                "https://custom.example/",
                "https://45-67-59-150.sslip.io",
            ),
        )
        assertEquals(
            "https://45-67-59-150.sslip.io",
            ServerSettingsLogic.resolveServerBaseUrl("", "https://45-67-59-150.sslip.io/"),
        )
        assertEquals(
            "stored-key",
            ServerSettingsLogic.resolveDeviceApiKey("stored-key", "baked-key"),
        )
        assertEquals(
            "baked-key",
            ServerSettingsLogic.resolveDeviceApiKey("  ", "baked-key"),
        )
    }

    @Test
    fun `keyToPersistIfMissing only when prefs empty and bake-in present`() {
        assertEquals("baked", ServerSettingsLogic.keyToPersistIfMissing("", "baked"))
        assertNull(ServerSettingsLogic.keyToPersistIfMissing("already", "baked"))
        assertNull(ServerSettingsLogic.keyToPersistIfMissing("", "  "))
    }

    @Test
    fun `release setup has no URL or key fields`() {
        val release = ServerSettingsLogic.setupFields(isDebuggable = false)
        assertTrue(release.showAppSearch)
        assertTrue(release.showAppPicker)
        assertTrue(release.showSaveAllowlistButton)
        assertFalse(release.showServerUrlField)
        assertFalse(release.showDeviceKeyField)
        assertFalse(release.showAdvancedServerSection)
    }

    @Test
    fun `debug setup may show advanced server fields`() {
        val debug = ServerSettingsLogic.setupFields(isDebuggable = true)
        assertTrue(debug.showAdvancedServerSection)
        assertTrue(debug.showServerUrlField)
        assertTrue(debug.showDeviceKeyField)
    }

    @Test
    fun `allowlistSavedMessage is russian and count-aware`() {
        assertTrue(ServerSettingsLogic.allowlistSavedMessage(0).contains("не выбраны"))
        assertTrue(ServerSettingsLogic.allowlistSavedMessage(1).contains("1"))
        assertTrue(ServerSettingsLogic.allowlistSavedMessage(3).contains("3"))
    }

    @Test
    fun `upload configured only with BuildConfig url and key`() {
        val configured = UploadConstraints(
            serverBaseUrl = ServerSettingsLogic.resolveServerBaseUrl(
                "",
                "https://45-67-59-150.sslip.io",
            ),
            deviceApiKey = ServerSettingsLogic.resolveDeviceApiKey("", "from-build"),
        )
        assertTrue(configured.isServerConfigured)
        assertEquals("https://45-67-59-150.sslip.io", configured.serverBaseUrl)

        val missingKey = UploadConstraints(
            serverBaseUrl = "https://45-67-59-150.sslip.io",
            deviceApiKey = ServerSettingsLogic.resolveDeviceApiKey("", ""),
        )
        assertFalse(missingKey.isServerConfigured)
    }
}
