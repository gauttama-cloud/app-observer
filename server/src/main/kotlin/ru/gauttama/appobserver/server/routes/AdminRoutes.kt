package ru.gauttama.appobserver.server.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import ru.gauttama.appobserver.server.AiToggleKey
import ru.gauttama.appobserver.server.TokenBudgetKey
import ru.gauttama.appobserver.server.models.AiToggleRequest
import ru.gauttama.appobserver.server.models.AiToggleStatusDto

fun Route.adminRoutes() {
    route("/admin") {
        get("/ai-analysis") {
            call.requireAdmin()
            val toggle = call.application.attributes[AiToggleKey]
            call.respond(AiToggleStatusDto(enabled = toggle.isEnabled()))
        }

        post("/ai-analysis") {
            call.requireAdmin()
            val body = call.receive<AiToggleRequest>()
            val toggle = call.application.attributes[AiToggleKey]
            toggle.setEnabled(body.enabled)
            call.respond(
                HttpStatusCode.OK,
                AiToggleStatusDto(enabled = toggle.isEnabled(), source = "admin"),
            )
        }

        get("/ai-budget") {
            call.requireAdmin()
            val budget = call.application.attributes[TokenBudgetKey]
            call.respond(budget.snapshot())
        }
    }
}

class ForbiddenException(message: String) : RuntimeException(message)
