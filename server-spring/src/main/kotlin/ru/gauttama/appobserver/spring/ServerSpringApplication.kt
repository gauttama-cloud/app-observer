package ru.gauttama.appobserver.spring

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

/**
 * Каркас Spring Boot рядом с существующим Ktor `server/`.
 * На переходный период Ktor остаётся основным ingest; этот сервис
 * поднимается параллельно (другой порт) до cutover по слову Ilia.
 */
@SpringBootApplication
class ServerSpringApplication

fun main(args: Array<String>) {
    runApplication<ServerSpringApplication>(*args)
}
