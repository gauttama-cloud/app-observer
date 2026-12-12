package ru.gauttama.appobserver.server.routes

import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header

const val HEADER_ADMIN = "X-Admin-Token"

fun ApplicationCall.requireAdmin() {
    val expected = System.getenv("ADMIN_TOKEN").orEmpty()
    if (expected.isBlank()) {
        // В dev без ADMIN_TOKEN разрешаем локально; в проде задайте токен.
        return
    }
    val provided = request.header(HEADER_ADMIN).orEmpty()
    if (provided != expected) {
        throw ForbiddenException("Недостаточно прав (X-Admin-Token)")
    }
}
