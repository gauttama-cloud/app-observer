package ru.gauttama.appobserver.server.distribution

import kotlin.test.Test
import kotlin.test.assertEquals

class EmailMaskerTest {
    @Test
    fun `masks local part keeping first char and domain`() {
        assertEquals("a***@example.com", EmailMasker.mask("alice@example.com"))
        assertEquals("j***@corp.ru", EmailMasker.mask("  j.doe@corp.ru "))
    }

    @Test
    fun `handles invalid input`() {
        assertEquals("***", EmailMasker.mask(null))
        assertEquals("***", EmailMasker.mask(""))
        assertEquals("***", EmailMasker.mask("not-an-email"))
    }

    @Test
    fun `normalize lowercases`() {
        assertEquals("user@example.com", EmailMasker.normalize("  User@Example.COM "))
    }
}
