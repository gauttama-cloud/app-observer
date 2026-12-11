package ru.gauttama.appobserver.server.routes

import io.ktor.server.application.call
import io.ktor.server.request.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.Serializable
import ru.gauttama.appobserver.server.RateLimiterKey

private const val HEADER_DEVICE = "X-Device-Token"

/**
 * Опциональный конфиг: suggested allowlist пакетов.
 * Клиент мержит предложения; локальный выбор пользователя приоритетен.
 */
fun Route.configRoutes() {
    get("/config") {
        call.enforceRateLimit()
        call.respond(
            ObserverConfigDto(
                suggestedPackages = emptyList(),
            ),
        )
    }
}

private fun io.ktor.server.application.ApplicationCall.enforceRateLimit() {
    val limiter = application.attributes[RateLimiterKey]
    val token = request.header(HEADER_DEVICE).orEmpty()
    if (!limiter.tryAcquire(token)) {
        throw TooManyRequestsException("rate limit exceeded")
    }
}

@Serializable
data class ObserverConfigDto(
    val suggestedPackages: List<SuggestedPackageDto> = emptyList(),
)

@Serializable
data class SuggestedPackageDto(
    val packageName: String,
    val label: String? = null,
)
