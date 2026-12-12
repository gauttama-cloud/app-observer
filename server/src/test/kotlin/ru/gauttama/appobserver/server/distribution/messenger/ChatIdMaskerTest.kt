package ru.gauttama.appobserver.server.distribution.messenger

import kotlin.test.Test
import kotlin.test.assertEquals

class ChatIdMaskerTest {
    @Test
    fun `masks blank and short ids`() {
        assertEquals("***", ChatIdMasker.mask(null))
        assertEquals("***", ChatIdMasker.mask(""))
        assertEquals("***", ChatIdMasker.mask("1234"))
    }

    @Test
    fun `keeps last four digits`() {
        assertEquals("***6789", ChatIdMasker.mask("123456789"))
        assertEquals("***abcd", ChatIdMasker.mask("-1001234abcd"))
    }
}
