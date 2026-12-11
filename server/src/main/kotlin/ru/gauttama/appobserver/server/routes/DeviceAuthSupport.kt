package ru.gauttama.appobserver.server.routes

import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import ru.gauttama.appobserver.server.DeviceAuthKey
import ru.gauttama.appobserver.server.RateLimiterKey

internal const val HEADER_DEVICE = "X-Device-Token"

internal fun ApplicationCall.requireDeviceAuth(): String {
    val token = request.header(HEADER_DEVICE)
    application.attributes[DeviceAuthKey].requireValid(token)
    return token!!.trim()
}

internal fun ApplicationCall.enforceRateLimit() {
    val limiter = application.attributes[RateLimiterKey]
    val token = request.header(HEADER_DEVICE).orEmpty()
    if (!limiter.tryAcquire(token)) {
        throw TooManyRequestsException("rate limit exceeded")
    }
}
