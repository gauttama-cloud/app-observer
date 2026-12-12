package ru.gauttama.appobserver.server.distribution.messenger

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * fromEnv читает System.getenv — проверяем контракт через явные реализации,
 * которые fromEnv возвращает при типичных комбинациях флаг/токен.
 */
class TelegramMessengerSenderEnvTest {
    @Test
    fun `disabled sender rejects as feature off`() {
        val sender: MessengerSender = DisabledMessengerSender("telegram")
        assertFalse(sender.enabled)
        assertFalse(sender.configured)
        assertEquals("telegram", sender.provider)
    }

    @Test
    fun `noop sender is enabled but not configured`() {
        val sender: MessengerSender = NoopMessengerSender("telegram")
        assertTrue(sender.enabled)
        assertFalse(sender.configured)
    }

    @Test
    fun `recording sender accepts messages`() {
        val sender = RecordingMessengerSender()
        sender.send(MessengerMessage(chatId = "1", text = "hi"))
        assertEquals(1, sender.sent.size)
        assertEquals("hi", sender.sent.single().text)
    }
}
