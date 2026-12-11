package ru.gauttama.appobserver.server

import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.callloging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import io.ktor.util.AttributeKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.slf4j.event.Level
import ru.gauttama.appobserver.server.db.DatabaseFactory
import ru.gauttama.appobserver.server.ingress.EventQueue
import ru.gauttama.appobserver.server.ingress.PostgresEventQueue
import ru.gauttama.appobserver.server.routes.TooManyRequestsException
import ru.gauttama.appobserver.server.routes.configRoutes
import ru.gauttama.appobserver.server.routes.sessionRoutes
import ru.gauttama.appobserver.server.security.RateLimiter

val EventQueueKey = AttributeKey<EventQueue>("EventQueue")
val RateLimiterKey = AttributeKey<RateLimiter>("RateLimiter")

@Serializable
data class ErrorMessage(val error: String)

fun main() {
    embeddedServer(Netty, port = System.getenv("PORT")?.toIntOrNull() ?: 8080, host = "0.0.0.0") {
        module()
    }.start(wait = true)
}

fun Application.module(
    testing: Boolean = false,
    eventQueue: EventQueue = PostgresEventQueue(),
    rateLimiter: RateLimiter = RateLimiter(),
) {
    install(CallLogging) {
        level = Level.INFO
    }
    install(ContentNegotiation) {
        json(
            Json {
                prettyPrint = true
                ignoreUnknownKeys = true
                encodeDefaults = true
            },
        )
    }
    install(StatusPages) {
        exception<IllegalArgumentException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, ErrorMessage(cause.message ?: "bad request"))
        }
        exception<NoSuchElementException> { call, cause ->
            call.respond(HttpStatusCode.NotFound, ErrorMessage(cause.message ?: "not found"))
        }
        exception<TooManyRequestsException> { call, cause ->
            call.respond(HttpStatusCode.TooManyRequests, ErrorMessage(cause.message ?: "rate limit"))
        }
        exception<Throwable> { call, cause ->
            call.application.environment.log.error("Unhandled error", cause)
            call.respond(HttpStatusCode.InternalServerError, ErrorMessage(cause.message ?: "internal error"))
        }
    }

    attributes.put(EventQueueKey, eventQueue)
    attributes.put(RateLimiterKey, rateLimiter)
    DatabaseFactory.init(testing = testing)
    routing {
        configRoutes()
        sessionRoutes()
    }
}
