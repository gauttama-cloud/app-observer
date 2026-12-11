package ru.gauttama.appobserver.upload

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.appobserver.core.model.SessionInfo
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.GZIPOutputStream

/**
 * Клиент выгрузки. Пачки сжимаются gzip; заголовок идемпотентности и анонимный device token.
 * @return число байт тела запроса (для учёта мобильного бюджета).
 */
class SessionUploadClient(
    private val httpClient: HttpClient,
    private val json: Json,
    var baseUrl: String = "",
) {
    val isConfigured: Boolean get() = baseUrl.isNotBlank()

    suspend fun createSession(session: SessionInfo, deviceToken: String) {
        require(isConfigured) { "server base URL not configured" }
        httpClient.post("$baseUrl/sessions") {
            contentType(ContentType.Application.Json)
            header(HEADER_DEVICE, deviceToken)
            header(HEADER_IDEMPOTENCY, session.id)
            setBody(session)
        }
    }

    suspend fun uploadEvents(
        sessionId: String,
        events: List<ObserverEvent>,
        deviceToken: String,
        gzip: Boolean,
    ): Long {
        require(isConfigured) { "server base URL not configured" }
        val batchId = UUID.nameUUIDFromBytes(
            (sessionId + ":" + events.joinToString(",") { it.id }).toByteArray(),
        ).toString()
        val payload = EventsBatch(events = events, batchId = batchId)
        val bodyText = json.encodeToString(payload)
        val bodyBytes = if (gzip) gzipBytes(bodyText) else bodyText.toByteArray(Charsets.UTF_8)

        httpClient.post("$baseUrl/sessions/$sessionId/events") {
            header(HEADER_DEVICE, deviceToken)
            header(HEADER_IDEMPOTENCY, batchId)
            if (gzip) {
                header("Content-Encoding", "gzip")
            }
            contentType(ContentType.Application.Json)
            setBody(bodyBytes)
        }
        return bodyBytes.size.toLong()
    }

    private fun gzipBytes(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gzip ->
            gzip.write(text.toByteArray(Charsets.UTF_8))
        }
        return out.toByteArray()
    }

    @Serializable
    data class EventsBatch(
        val events: List<ObserverEvent>,
        val batchId: String,
    )

    companion object {
        /** Эмулятор → host; на устройстве задайте через [UploadConstraints.serverBaseUrl]. */
        const val DEFAULT_BASE_URL = "http://10.0.2.2:8080"
        const val HEADER_DEVICE = "X-Device-Token"
        const val HEADER_IDEMPOTENCY = "Idempotency-Key"
    }
}
