package ru.gauttama.appobserver.server.distribution.mail

data class MailMessage(
    val to: String,
    val subject: String,
    val bodyText: String,
)

interface MailSender {
    fun send(message: MailMessage)
    val configured: Boolean
}

/** Запись писем в память — для тестов, без реального SMTP. */
class RecordingMailSender : MailSender {
    private val _sent = mutableListOf<MailMessage>()
    val sent: List<MailMessage> get() = _sent.toList()

    override val configured: Boolean = true

    override fun send(message: MailMessage) {
        _sent += message
    }

    fun clear() = _sent.clear()
}

/** Нет SMTP в env — не шлёт, не падает. */
class NoopMailSender : MailSender {
    override val configured: Boolean = false
    override fun send(message: MailMessage) {
        // intentionally empty
    }
}
