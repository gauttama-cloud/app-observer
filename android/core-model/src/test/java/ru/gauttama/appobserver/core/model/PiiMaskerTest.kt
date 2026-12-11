package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PiiMaskerTest {

    @Test
    fun `masks email`() {
        val result = PiiMasker.maskText("user@example.com сказал")
        assertFalse(result!!.contains("user@example.com"))
        assertEquals(true, result.contains(PiiMasker.MASK))
    }
}
