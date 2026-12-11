package ru.gauttama.appobserver.server.security

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DeviceAuthTest {

    @Test
    fun `rejects blank token`() {
        val auth = DeviceAuth(allowedTokens = setOf("secret"), enforceAllowlist = true)
        assertFailsWith<UnauthorizedException> { auth.requireValid(null) }
        assertFailsWith<UnauthorizedException> { auth.requireValid("  ") }
    }

    @Test
    fun `accepts shared or listed token`() {
        val auth = DeviceAuth(
            allowedTokens = setOf("shared-key", "device-a"),
            enforceAllowlist = true,
        )
        auth.requireValid("shared-key")
        auth.requireValid("device-a")
        assertFailsWith<UnauthorizedException> { auth.requireValid("other") }
    }

    @Test
    fun `testing without allowlist accepts any non-blank`() {
        val auth = DeviceAuth(allowedTokens = emptySet(), enforceAllowlist = false)
        auth.requireValid("any-token")
        assertFailsWith<UnauthorizedException> { auth.requireValid("") }
        assertTrue(true)
    }

    @Test
    fun `empty allowlist with enforce rejects everything`() {
        val auth = DeviceAuth(allowedTokens = emptySet(), enforceAllowlist = true)
        assertFailsWith<UnauthorizedException> { auth.requireValid("anything") }
    }
}
