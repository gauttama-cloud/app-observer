package ru.gauttama.appobserver.server.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import ru.gauttama.appobserver.server.db.TestRunRepository
import ru.gauttama.appobserver.server.models.TestRunDto
import ru.gauttama.appobserver.server.plugins.receiveJsonMaybeGzip

/**
 * Приём и чтение итогов прогонов универсального тестировщика.
 * Не исполняет жесты; принимает уже собранный отчёт (маскированные payload).
 */
fun Route.testRunRoutes() {
    route("/test-runs") {
        post {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            val body = call.receiveJsonMaybeGzip<TestRunDto>()
            require(body.runId.isNotBlank()) { "runId обязателен" }
            require(body.scenarioId.isNotBlank()) { "scenarioId обязателен" }
            require(body.targetPackage.isNotBlank()) { "targetPackage обязателен" }
            require(body.reportJson.isNotBlank()) { "reportJson обязателен" }
            require(body.endedAtMs >= body.startedAtMs) { "endedAtMs >= startedAtMs" }
            require(body.payloadsMasked) {
                "Принимаются только отчёты с payloadsMasked=true (маскирование на устройстве)"
            }
            val accepted = TestRunRepository.upsert(body)
            val status = if (accepted.duplicate) HttpStatusCode.OK else HttpStatusCode.Created
            call.respond(status, accepted)
        }

        get {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 50
            call.respond(TestRunRepository.list(limit))
        }

        get("/{id}") {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            val id = call.parameters["id"] ?: throw IllegalArgumentException("id обязателен")
            call.respond(TestRunRepository.get(id))
        }
    }
}
