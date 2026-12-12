package ru.gauttama.appobserver.server.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
import ru.gauttama.appobserver.server.AdminPasswordAuthKey
import ru.gauttama.appobserver.server.AdminSessionStoreKey
import ru.gauttama.appobserver.server.LoginRateLimiterKey
import ru.gauttama.appobserver.server.security.ServiceUnavailableException
import ru.gauttama.appobserver.server.security.UnauthorizedException
import ru.gauttama.appobserver.server.toggles.ObserverTogglesDto
import ru.gauttama.appobserver.server.toggles.ObserverTogglesPatch
import ru.gauttama.appobserver.server.toggles.ObserverTogglesRepository

// TooManyRequestsException объявлен в SessionRoutes.kt (тот же пакет).

@Serializable
data class AdminLoginRequest(val password: String)

@Serializable
data class AdminLoginResponse(
    val token: String,
    val expiresAtMs: Long,
)

@Serializable
data class AdminAuthStatusDto(
    val configured: Boolean,
    val message: String,
)

fun Route.toggleRoutes() {
    // Phone poll / push (device auth)
    get("/config/toggles") {
        val token = call.requireDeviceAuth()
        call.enforceRateLimit()
        val device = call.request.queryParameters["device"].orEmpty().ifBlank { token }
        call.respond(ObserverTogglesRepository.getOrDefault(device))
    }

    put("/config/toggles") {
        val token = call.requireDeviceAuth()
        call.enforceRateLimit()
        val body = call.receive<ObserverTogglesPatch>()
        require(body.source == "phone") { "device PUT must use source=phone" }
        val device = call.request.queryParameters["device"].orEmpty().ifBlank { token }
        call.respond(ObserverTogglesRepository.applyPatch(device, body))
    }

    route("/admin/auth") {
        get("/status") {
            val auth = call.application.attributes[AdminPasswordAuthKey]
            if (!auth.isConfigured()) {
                call.respond(
                    HttpStatusCode.ServiceUnavailable,
                    AdminAuthStatusDto(
                        configured = false,
                        message = "ADMIN_PASSWORD_HASH не задан — экран настроек закрыт (fail-closed)",
                    ),
                )
            } else {
                call.respond(
                    AdminAuthStatusDto(
                        configured = true,
                        message = "ok",
                    ),
                )
            }
        }

        post("/login") {
            val auth = call.application.attributes[AdminPasswordAuthKey]
            if (!auth.isConfigured()) {
                throw ServiceUnavailableException(
                    "ADMIN_PASSWORD_HASH не задан — задайте пароль через scripts/set-admin-password.sh",
                )
            }
            val limiter = call.application.attributes[LoginRateLimiterKey]
            val ip = call.request.header("X-Forwarded-For")
                ?.substringBefore(',')
                ?.trim()
                .orEmpty()
                .ifBlank { call.request.local.remoteHost }
            if (!limiter.tryAcquire("login:$ip")) {
                throw TooManyRequestsException("too many login attempts")
            }
            val body = call.receive<AdminLoginRequest>()
            // Не логируем пароль.
            if (!auth.verify(body.password)) {
                throw UnauthorizedException("invalid credentials")
            }
            val session = call.application.attributes[AdminSessionStoreKey].create()
            call.respond(AdminLoginResponse(token = session.token, expiresAtMs = session.expiresAtMs))
        }
    }

    route("/admin/toggles") {
        get {
            call.requireAdminSession()
            val device = call.request.queryParameters["device"].orEmpty()
                .ifBlank { ObserverTogglesDto.DEFAULT_DEVICE }
            call.respond(ObserverTogglesRepository.getOrDefault(device))
        }
        put {
            call.requireAdminSession()
            val body = call.receive<ObserverTogglesPatch>()
            require(body.source == "web") { "admin PUT must use source=web" }
            val device = call.request.queryParameters["device"].orEmpty()
                .ifBlank { ObserverTogglesDto.DEFAULT_DEVICE }
            call.respond(ObserverTogglesRepository.applyPatch(device, body))
        }
    }
}

private const val HEADER_ADMIN_SESSION = "X-Admin-Session"

fun io.ktor.server.application.ApplicationCall.requireAdminSession() {
    val store = application.attributes[AdminSessionStoreKey]
    val header = request.header(HEADER_ADMIN_SESSION).orEmpty()
    val bearer = request.header("Authorization").orEmpty()
        .let { if (it.startsWith("Bearer ", ignoreCase = true)) it.substring(7).trim() else "" }
    val token = header.ifBlank { bearer }
    if (!store.valid(token)) {
        throw UnauthorizedException("admin session required")
    }
}
