package ru.gauttama.appobserver.server.distribution.mail

import jakarta.mail.Authenticator
import jakarta.mail.Message
import jakarta.mail.PasswordAuthentication
import jakarta.mail.Session
import jakarta.mail.Transport
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import org.slf4j.LoggerFactory
import ru.gauttama.appobserver.server.distribution.EmailMasker
import java.util.Properties

/**
 * SMTP только из env/секретов. Ключи не логируются; в логах — маска email.
 */
class SmtpMailSender(
    private val host: String,
    private val port: Int,
    private val username: String?,
    private val password: String?,
    private val from: String,
    private val startTls: Boolean = true,
) : MailSender {
    private val log = LoggerFactory.getLogger(SmtpMailSender::class.java)

    override val configured: Boolean = host.isNotBlank() && from.isNotBlank()

    override fun send(message: MailMessage) {
        check(configured) { "SMTP не настроен" }
        val props = Properties().apply {
            put("mail.smtp.host", host)
            put("mail.smtp.port", port.toString())
            put("mail.smtp.auth", (!username.isNullOrBlank()).toString())
            put("mail.smtp.starttls.enable", startTls.toString())
        }
        val session = if (!username.isNullOrBlank()) {
            Session.getInstance(
                props,
                object : Authenticator() {
                    override fun getPasswordAuthentication(): PasswordAuthentication =
                        PasswordAuthentication(username, password.orEmpty())
                },
            )
        } else {
            Session.getInstance(props)
        }
        val fromAddress = from
        val mime = MimeMessage(session).apply {
            setFrom(InternetAddress(fromAddress))
            setRecipient(Message.RecipientType.TO, InternetAddress(message.to))
            subject = message.subject
            setText(message.bodyText, "UTF-8")
        }
        Transport.send(mime)
        log.info("Invite mail sent to {}", EmailMasker.mask(message.to))
    }

    companion object {
        fun fromEnv(): MailSender {
            val host = System.getenv("SMTP_HOST").orEmpty().trim()
            val from = System.getenv("SMTP_FROM").orEmpty().trim()
            if (host.isBlank() || from.isBlank()) {
                return NoopMailSender()
            }
            return SmtpMailSender(
                host = host,
                port = System.getenv("SMTP_PORT")?.toIntOrNull() ?: 587,
                username = System.getenv("SMTP_USER")?.trim()?.takeIf { it.isNotEmpty() },
                password = System.getenv("SMTP_PASSWORD"),
                from = from,
                startTls = System.getenv("SMTP_STARTTLS")?.equals("false", ignoreCase = true) != true,
            )
        }
    }
}
