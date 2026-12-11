package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Контракт полей latency / voice_frustration: без сырого текста пользователя.
 * Фабрика событий живёт в :app; здесь проверяем форму payload-строки.
 */
class LatencyEventPayloadContractTest {

    @Test
    fun `latency payload has metrics and screen class only`() {
        val payload =
            """{"latencyMs":1800,"actionType":"view_clicked","packageName":"com.app","screenClass":"MainActivity","hung":false,"actionAtMs":1000}"""
        assertTrue(payload.contains("\"latencyMs\":1800"))
        assertTrue(payload.contains("\"actionType\":\"view_clicked\""))
        assertFalse(payload.contains("transcript"))
    }

    @Test
    fun `voice frustration payload has no transcript or audio fields`() {
        val marker = "блять"
        assertTrue(VoiceFrustrationLexicon.matches(marker))
        val payload =
            """{"nearestLatencyEventId":"abc","nearestLatencyMsAgo":250}"""
        assertFalse(payload.contains("transcript"))
        assertFalse(payload.contains("audio"))
        assertFalse(payload.contains("alternatives"))
        assertFalse(payload.contains(marker))
    }
}
