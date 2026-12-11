package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PiiMaskerTest {

    @Test
    fun `masks email before digit pass`() {
        val result = PiiMasker.maskText("user@example.com сказал")!!
        assertFalse(result.contains("user@example.com"))
        assertTrue(result.contains(PiiMasker.REDACTED))
    }

    @Test
    fun `replaces all remaining digits with hash preserving length`() {
        val result = PiiMasker.maskText("заказ №42, код 7")!!
        assertEquals("заказ №##, код #", result)
    }

    @Test
    fun `masks phone digits preserving separators`() {
        val result = PiiMasker.maskText("звоните +7 (916) 123-45-67")!!
        assertFalse(result.any { it.isDigit() })
        assertTrue(result.contains('+'))
        assertTrue(result.contains('('))
    }

    @Test
    fun `masks card number digits`() {
        val result = PiiMasker.maskText("карта 4111 1111 1111 1111")!!
        assertFalse(result.any { it.isDigit() })
        assertTrue(result.contains('#'))
    }

    @Test
    fun `masks url query parameters`() {
        val result = PiiMasker.maskText("открыл https://app.example/path?token=abc123&user=ivan")!!
        assertFalse("raw token leaked: $result", result.contains("abc123"))
        assertFalse("raw user leaked: $result", result.contains("ivan"))
        assertTrue("expected masked query in: $result", result.contains("token="))
        assertTrue("expected redacted marker in: $result", result.contains(PiiMasker.REDACTED))
    }

    @Test
    fun `masks password assignment`() {
        val result = PiiMasker.maskText("""password: secret99""")!!
        assertTrue(result.contains("password=${PiiMasker.REDACTED}"))
        assertFalse(result.contains("secret"))
    }

    @Test
    fun `masks labeled fio`() {
        val result = PiiMasker.maskText("ФИО: Иванов Иван Иванович")!!
        assertTrue(result.contains(PiiMasker.REDACTED))
        assertFalse(result.contains("Иванов"))
    }

    @Test
    fun `masks address fragment`() {
        val result = PiiMasker.maskText("ул. Ленина д. 10 кв. 5")!!
        assertTrue(result.contains(PiiMasker.REDACTED))
        assertFalse(result.contains("Ленина"))
    }

    @Test
    fun `maskDigitsPreservingLength keeps non-digits`() {
        assertEquals("+# (###) ###-##-##", PiiMasker.maskDigitsPreservingLength("+7 (916) 123-45-67"))
    }
}
