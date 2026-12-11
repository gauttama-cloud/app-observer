package ru.gauttama.appobserver.server.plugins

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.header
import io.ktor.server.response.respond
import io.ktor.util.pipeline.PipelinePhase
import ru.gauttama.appobserver.server.ErrorMessage

/**
 * Ограничение размера тела запроса по Content-Length.
 * Env: `MAX_BODY_BYTES` (по умолчанию 2 MiB).
 */
fun Application.configureBodySizeLimit(maxBytes: Long = defaultMaxBodyBytes()) {
    val phase = PipelinePhase("BodySizeLimit")
    insertPhaseBefore(ApplicationCallPipeline.Call, phase)
    intercept(phase) {
        val length = call.request.header(HttpHeaders.ContentLength)?.toLongOrNull()
        if (length != null && length > maxBytes) {
            call.respond(
                HttpStatusCode.PayloadTooLarge,
                ErrorMessage("Тело запроса больше лимита $maxBytes байт"),
            )
            finish()
        }
    }
}

fun defaultMaxBodyBytes(): Long =
    System.getenv("MAX_BODY_BYTES")?.toLongOrNull()?.takeIf { it > 0 }
        ?: (2L * 1024L * 1024L)
