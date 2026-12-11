package ru.gauttama.appobserver.server.routes

import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.Serializable

fun Route.healthRoutes() {
    get("/health") {
        call.respond(HealthDto(status = "ok"))
    }
}

@Serializable
data class HealthDto(
    val status: String,
)
