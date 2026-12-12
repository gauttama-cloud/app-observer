package ru.gauttama.appobserver.server.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.http.ContentType
import io.ktor.server.response.respondBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.gauttama.appobserver.server.EventQueueKey
import ru.gauttama.appobserver.server.db.FrameRepository
import ru.gauttama.appobserver.server.db.SessionRepository
import ru.gauttama.appobserver.server.models.EventsBatchDto
import ru.gauttama.appobserver.server.models.FramesAcceptedDto
import ru.gauttama.appobserver.server.models.FramesBatchDto
import ru.gauttama.appobserver.server.models.SessionDto
import ru.gauttama.appobserver.server.plugins.receiveJsonMaybeGzip

private const val HEADER_IDEMPOTENCY = "Idempotency-Key"

fun Route.sessionRoutes() {
    route("/sessions") {
        post {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            val deviceToken = call.request.header(HEADER_DEVICE)
            val body = call.receiveJsonMaybeGzip<SessionDto>()
            require(body.id.isNotBlank()) { "id обязателен" }
            val created = SessionRepository.createSession(
                body.copy(deviceToken = deviceToken ?: body.deviceToken),
            )
            call.respond(HttpStatusCode.Created, created)
        }

        get {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            call.respond(SessionRepository.listSessions())
        }

        get("/{id}") {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            val id = call.parameters["id"] ?: throw IllegalArgumentException("id обязателен")
            call.respond(SessionRepository.getSession(id))
        }

        post("/{id}/events") {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            val id = call.parameters["id"] ?: throw IllegalArgumentException("id обязателен")
            val batch = call.receiveJsonMaybeGzip<EventsBatchDto>()
            val idempotency = call.request.header(HEADER_IDEMPOTENCY) ?: batch.batchId
            val queue = call.application.attributes[EventQueueKey]
            val accepted = queue.enqueue(id, batch.events, idempotency)
            val status = if (accepted.duplicate) HttpStatusCode.OK else HttpStatusCode.Accepted
            call.respond(status, accepted)
        }

        /**
         * Отдельный канал замаскированных кадров (не events).
         * Требует ENABLE_SESSION_FRAMES=true и таблицу session_frames.
         * Кадры с masked=false отклоняются.
         */
        post("/{id}/frames") {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            if (!FrameRepository.framesEnabled()) {
                // Без флага / testing — 503; sessions/events не затронуты.
                call.respond(
                    HttpStatusCode.ServiceUnavailable,
                    mapOf("error" to "Канал кадров выключен (ENABLE_SESSION_FRAMES)"),
                )
                return@post
            }
            val id = call.parameters["id"] ?: throw IllegalArgumentException("id обязателен")
            val batch = call.receiveJsonMaybeGzip<FramesBatchDto>()
            val (accepted, rejected) = withContext(Dispatchers.IO) {
                var ok = 0
                var bad = 0
                for (frame in batch.frames) {
                    if (!frame.masked) {
                        bad++
                        continue
                    }
                    runCatching {
                        FrameRepository.insertMaskedFrame(id, frame)
                        ok++
                    }.onFailure { bad++ }
                }
                ok to bad
            }
            call.respond(
                HttpStatusCode.Accepted,
                FramesAcceptedDto(
                    sessionId = id,
                    accepted = accepted,
                    rejected = rejected,
                    batchId = batch.batchId,
                ),
            )
        }

        get("/{id}/frames") {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            val id = call.parameters["id"] ?: throw IllegalArgumentException("id обязателен")
            call.respond(FrameRepository.listFrames(id))
        }

        get("/{id}/frames/{frameId}") {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            val id = call.parameters["id"] ?: throw IllegalArgumentException("id обязателен")
            val frameId = call.parameters["frameId"] ?: throw IllegalArgumentException("frameId обязателен")
            val payload = FrameRepository.readFrameBytes(id, frameId)
                ?: throw NoSuchElementException("кадр не найден")
            call.respondBytes(payload.second, ContentType.parse(payload.first))
        }
    }
}

class TooManyRequestsException(message: String) : RuntimeException(message)
