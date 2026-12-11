package ru.gauttama.appobserver.server.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import ru.gauttama.appobserver.server.AnalysisServiceKey
import ru.gauttama.appobserver.server.db.AnalysisRepository
import ru.gauttama.appobserver.server.models.AnalyzeSessionRequest

fun Route.analysisRoutes() {
    route("/analysis") {
        get("/sessions/{id}") {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            val id = call.parameters["id"] ?: throw IllegalArgumentException("id обязателен")
            val service = call.application.attributes[AnalysisServiceKey]
            val existing = AnalysisRepository.findLatestForSession(id)
            if (existing != null) {
                call.respond(existing)
                return@get
            }
            val result = service.analyzeSession(id)
            call.respond(result)
        }

        post("/sessions/{id}") {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            val id = call.parameters["id"] ?: throw IllegalArgumentException("id обязателен")
            val body = runCatching { call.receive<AnalyzeSessionRequest>() }
                .getOrDefault(AnalyzeSessionRequest())
            val service = call.application.attributes[AnalysisServiceKey]
            val result = service.analyzeSession(id, force = body.force)
            call.respond(HttpStatusCode.OK, result)
        }

        get("/report") {
            call.requireDeviceAuth()
            call.enforceRateLimit()
            val pkg = call.request.queryParameters["package"]
                ?: throw IllegalArgumentException("package обязателен")
            val from = call.request.queryParameters["from"]?.toLongOrNull()
                ?: throw IllegalArgumentException("from обязателен (epoch ms)")
            val to = call.request.queryParameters["to"]?.toLongOrNull()
                ?: throw IllegalArgumentException("to обязателен (epoch ms)")
            require(to >= from) { "to должен быть >= from" }

            val service = call.application.attributes[AnalysisServiceKey]
            val existing = AnalysisRepository.findLatestPackageReport(pkg, from, to)
            if (existing != null) {
                call.respond(existing)
                return@get
            }
            val result = service.analyzePackageReport(pkg, from, to)
            call.respond(result)
        }
    }
}
