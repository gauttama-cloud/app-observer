package ru.gauttama.appobserver.server.privacy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerPiiMaskerTest {

    @Test
    fun `masks email`() {
        val result = ServerPiiMasker.maskText("user@example.com сказал")!!
        assertFalse(result.contains("user@example.com"))
        assertTrue(result.contains(ServerPiiMasker.REDACTED))
    }

    @Test
    fun `replaces all digits with hash`() {
        assertEquals("заказ №##, код #", ServerPiiMasker.maskText("заказ №42, код 7"))
    }

    @Test
    fun `masks phone card url token fio address`() {
        val input = listOf(
            "звоните +7 (916) 123-45-67",
            "карта 4111 1111 1111 1111",
            "https://app.example/path?token=abc123&user=ivan",
            "password: secret99",
            "ФИО: Иванов Иван",
            "ул. Ленина д. 10",
        )
        for (raw in input) {
            val masked = ServerPiiMasker.maskText(raw)!!
            assertFalse(masked.any { it.isDigit() }, "digits left in: $masked")
        }
    }
}
