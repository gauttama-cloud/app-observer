package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceFrustrationLexiconTest {

    @Test
    fun `detects common markers case-insensitively`() {
        assertTrue(VoiceFrustrationLexicon.matches("Ну блять опять"))
        assertTrue(VoiceFrustrationLexicon.matches("СУКА"))
        assertTrue(VoiceFrustrationLexicon.matches("это пиздец"))
        assertTrue(VoiceFrustrationLexicon.matches("нахуй"))
    }

    @Test
    fun `ignores neutral speech`() {
        assertFalse(VoiceFrustrationLexicon.matches(null))
        assertFalse(VoiceFrustrationLexicon.matches(""))
        assertFalse(VoiceFrustrationLexicon.matches("открой настройки"))
        assertFalse(VoiceFrustrationLexicon.matches("задержка слишком большая"))
        assertFalse(VoiceFrustrationLexicon.matches("hello world"))
    }

    @Test
    fun `prefix stems catch declined forms`() {
        assertTrue(VoiceFrustrationLexicon.matches("заебало уже"))
        assertTrue(VoiceFrustrationLexicon.matches("охуел"))
    }
}
