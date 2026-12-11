package ru.gauttama.appobserver.server.db

import org.jetbrains.exposed.sql.Table

/**
 * Ключи идемпотентности приёма пачек (Idempotency-Key / batchId).
 */
object IdempotencyTable : Table("idempotency_keys") {
    val key = varchar("key", 128)
    val sessionId = varchar("session_id", 64)
    val createdAtMs = long("created_at_ms")
    val acceptedCount = integer("accepted_count")

    override val primaryKey = PrimaryKey(key)
}
