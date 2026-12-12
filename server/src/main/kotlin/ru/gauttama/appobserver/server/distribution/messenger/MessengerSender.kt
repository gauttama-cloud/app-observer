package ru.gauttama.appobserver.server.distribution.messenger

/**
 * Порт доставки инвайта в мессенджер (Telegram по умолчанию).
 * Реализации без секретов в репозитории; в тестах — Recording / Noop / Disabled.
 */
data class MessengerDocument(
    val fileName: String,
    val bytes: ByteArray,
    val mimeType: String = "application/vnd.android.package-archive",
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MessengerDocument) return false
        return fileName == other.fileName && mimeType == other.mimeType && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + mimeType.hashCode()
        return result
    }
}

data class MessengerMessage(
    val chatId: String,
    val text: String,
    val document: MessengerDocument? = null,
)

interface MessengerSender {
    /** Провайдер (`telegram`, …). */
    val provider: String

    /** Мастер-флаг фичи (env). */
    val enabled: Boolean

    /** Есть ли credentials для реальной отправки. */
    val configured: Boolean

    fun send(message: MessengerMessage)
}

/** Запись сообщений в память — для тестов, без сети. */
class RecordingMessengerSender(
    override val provider: String = "telegram",
) : MessengerSender {
    private val _sent = mutableListOf<MessengerMessage>()
    val sent: List<MessengerMessage> get() = _sent.toList()

    override val enabled: Boolean = true
    override val configured: Boolean = true

    override fun send(message: MessengerMessage) {
        _sent += message
    }

    fun clear() = _sent.clear()
}

/** Флаг выключен — не шлёт. */
class DisabledMessengerSender(
    override val provider: String = "telegram",
) : MessengerSender {
    override val enabled: Boolean = false
    override val configured: Boolean = false
    override fun send(message: MessengerMessage) {
        // intentionally empty
    }
}

/** Флаг включён, но токен/провайдер не настроены. */
class NoopMessengerSender(
    override val provider: String = "telegram",
) : MessengerSender {
    override val enabled: Boolean = true
    override val configured: Boolean = false
    override fun send(message: MessengerMessage) {
        // intentionally empty
    }
}
