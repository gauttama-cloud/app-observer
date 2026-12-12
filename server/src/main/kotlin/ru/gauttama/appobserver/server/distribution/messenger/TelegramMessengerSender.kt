package ru.gauttama.appobserver.server.distribution.messenger

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.slf4j.LoggerFactory

/**
 * Telegram Bot API: sendMessage + опциональный sendDocument.
 * Токен только из конструктора/env — в репозиторий не попадает.
 *
 * Лимит Bot API на документ ~50 МБ; при большем размере вызывающий код
 * должен слать только ссылку (см. DistributionService).
 */
class TelegramMessengerSender(
    private val botToken: String,
    private val httpClient: HttpClient = defaultClient(),
    private val apiBaseUrl: String = "https://api.telegram.org",
) : MessengerSender {
    private val log = LoggerFactory.getLogger(TelegramMessengerSender::class.java)
    private val json = Json { ignoreUnknownKeys = true }

    override val provider: String = "telegram"
    override val enabled: Boolean = true
    override val configured: Boolean = botToken.isNotBlank()

    override fun send(message: MessengerMessage) {
        check(configured) { "Telegram bot token не настроен" }
        require(message.chatId.isNotBlank()) { "chatId required" }
        require(message.text.isNotBlank()) { "text required" }

        runBlocking {
            sendMessage(message.chatId, message.text)
            val doc = message.document
            if (doc != null) {
                if (doc.bytes.size > MAX_DOCUMENT_BYTES) {
                    log.warn(
                        "APK too large for Telegram document ({} bytes); link-only already sent to {}",
                        doc.bytes.size,
                        ChatIdMasker.mask(message.chatId),
                    )
                } else {
                    sendDocument(message.chatId, doc, caption = message.text.take(1024))
                }
            }
        }
        log.info("Messenger invite sent via telegram to {}", ChatIdMasker.mask(message.chatId))
    }

    private suspend fun sendMessage(chatId: String, text: String) {
        val url = "$apiBaseUrl/bot$botToken/sendMessage"
        val body = buildJsonObject {
            put("chat_id", chatId)
            put("text", text)
            put("disable_web_page_preview", false)
        }
        val response = httpClient.post(url) {
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        ensureOk(response.status, response.bodyAsText(), "sendMessage")
    }

    private suspend fun sendDocument(chatId: String, document: MessengerDocument, caption: String) {
        val url = "$apiBaseUrl/bot$botToken/sendDocument"
        val response = httpClient.post(url) {
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("chat_id", chatId)
                        append("caption", caption)
                        append(
                            "document",
                            document.bytes,
                            Headers.build {
                                append(HttpHeaders.ContentType, document.mimeType)
                                append(
                                    HttpHeaders.ContentDisposition,
                                    "filename=\"${document.fileName}\"",
                                )
                            },
                        )
                    },
                ),
            )
        }
        ensureOk(response.status, response.bodyAsText(), "sendDocument")
    }

    private fun ensureOk(status: HttpStatusCode, body: String, method: String) {
        if (status == HttpStatusCode.OK) {
            val ok = runCatching {
                json.parseToJsonElement(body).jsonObject["ok"]?.jsonPrimitive?.content == "true"
            }.getOrDefault(false)
            if (ok) return
        }
        val description = runCatching {
            json.parseToJsonElement(body).jsonObject["description"]?.jsonPrimitive?.content
        }.getOrNull()
        throw IllegalStateException(
            "Telegram $method failed: HTTP ${status.value}" +
                (description?.let { " — $it" } ?: ""),
        )
    }

    companion object {
        /** Практический потолок Bot API для sendDocument. */
        const val MAX_DOCUMENT_BYTES: Int = 50 * 1024 * 1024

        fun fromEnv(): MessengerSender {
            val enabled = System.getenv("MESSENGER_DISTRIBUTION_ENABLED")
                ?.equals("true", ignoreCase = true) == true
            val provider = System.getenv("MESSENGER_PROVIDER")
                ?.trim()
                ?.lowercase()
                .orEmpty()
                .ifBlank { "telegram" }

            if (!enabled) {
                return DisabledMessengerSender(provider)
            }

            return when (provider) {
                "telegram" -> {
                    val token = System.getenv("TELEGRAM_BOT_TOKEN").orEmpty().trim()
                    if (token.isBlank()) {
                        NoopMessengerSender(provider)
                    } else {
                        TelegramMessengerSender(botToken = token)
                    }
                }
                else -> NoopMessengerSender(provider)
            }
        }

        private fun defaultClient(): HttpClient =
            HttpClient(CIO) {
                expectSuccess = false
                install(HttpTimeout) {
                    requestTimeoutMillis = 120_000
                    connectTimeoutMillis = 15_000
                    socketTimeoutMillis = 120_000
                }
            }
    }
}
