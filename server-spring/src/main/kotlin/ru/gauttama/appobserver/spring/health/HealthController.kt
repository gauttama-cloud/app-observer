package ru.gauttama.appobserver.spring.health

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

/** Совместимо с Ktor `GET /health` → `{"status":"ok"}`. */
@RestController
class HealthController {
    @GetMapping("/health")
    fun health(): HealthDto = HealthDto(status = "ok")
}

data class HealthDto(
    val status: String,
)
