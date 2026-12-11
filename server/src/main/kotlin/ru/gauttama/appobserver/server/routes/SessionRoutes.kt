package ru.gauttama.appobserver.server.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import ru.gauttama.appobserver.server.EventQueueKey
import ru.gauttama.appobserver.server.RateLimiterKey
import ru.gauttama.appobserver.server.db.SessionRepository
import ru.gauttama.appobserver.server.models.EventsBatchDto
import ru.gauttama.appobserver.server.models.SessionDto

private const val HEADER_DEVICE = "X-Device-Token"
private const val HEADER_IDEMPOTENCY = "Idempotency-Key"

fun Route.sessionRoutes() {
    route("/sessions") {
        post {
            call.enforceRateLimit()
            val deviceToken = call.request.header(HEADER_DEVICE)
            val body = call.receive<SessionDto>()
            require(body.id.isNotBlank()) { "id обязателен" }
            val created = SessionRepository.createSession(
                body.copy(deviceToken = deviceToken ?: body.deviceToken),
            )
            call.respond(HttpStatusCode.Created, created)
        }

        get {
            call.enforceRateLimit()
            call.respond(SessionRepository.listSessions())
        }

        get("/{id}") {
            call.enforceRateLimit()
            val id = call.parameters["id"] ?: throw IllegalArgumentException("id обязателен")
            call.respond(SessionRepository.getSession(id))
        }

        post("/{id}/events") {
            call.enforceRateLimit()
            val id = call.parameters["id"] ?: throw IllegalArgumentException("id обязателен")
            val batch = call.receive<EventsBatchDto>()
            val idempotency = call.request.header(HEADER_IDEMPOTENCY) ?: batch.batchId
            val queue = call.application.attributes[EventQueueKey]
            val accepted = queue.enqueue(id, batch.events, idempotency)
            val status = if (accepted.duplicate) HttpStatusCode.OK else HttpStatusCode.Accepted
            call.respond(status, accepted)
        }
    }
}

private fun ApplicationCall.enforceRateLimit() {
    val limiter = application.attributes[RateLimiterKey]
    val token = request.header(HEADER_DEVICE).orEmpty()
    if (!limiter.tryAcquire(token)) {
        throw TooManyRequestsException("rate limit exceeded")
    }
}

class TooManyRequestsException(message: String) : RuntimeException(message)
