package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordMaskerTest {

    @Test
    fun `masks when isPassword flag is set`() {
        val result = PasswordMasker.maskIfNeeded(
            text = "secret123",
            isPassword = true,
        )
        assertEquals(PasswordMasker.MASK, result)
    }

    @Test
    fun `masks when hint mentions password`() {
        val result = PasswordMasker.maskIfNeeded(
            text = "qwerty",
            isPassword = false,
            hintText = "Введите пароль",
        )
        assertEquals(PasswordMasker.MASK, result)
    }

    @Test
    fun `does not mask ordinary text`() {
        val result = PasswordMasker.maskIfNeeded(
            text = "hello",
            isPassword = false,
            hintText = "Имя",
        )
        assertEquals("hello", result)
        assertFalse(PasswordMasker.isPasswordField(false, "username"))
        assertTrue(PasswordMasker.isPasswordField(false, "password"))
    }
}
