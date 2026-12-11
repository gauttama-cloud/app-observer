package ru.gauttama.appobserver.core.model

/**
 * Ограничения пакетной выгрузки (WorkManager).
 * По умолчанию — только Wi-Fi и зарядка, gzip, экспоненциальный backoff.
 */
data class UploadConstraints(
    val requireWifi: Boolean = true,
    val requireCharging: Boolean = true,
    val gzip: Boolean = true,
    val initialBackoffSeconds: Long = 30,
    val maxBackoffSeconds: Long = 3_600,
    val maxAttempts: Int = 8,
)

/**
 * Бюджеты локального буфера Room.
 */
data class BufferBudgets(
    /** Максимум событий в локальном буфере. */
    val maxEvents: Int = 50_000,
    /** TTL сырых событий до выгрузки/очистки, мс (7 суток по умолчанию). */
    val ttlMs: Long = 7L * 24 * 60 * 60 * 1000,
    /** Целевой размер пачки при выгрузке. */
    val batchSize: Int = 500,
)
