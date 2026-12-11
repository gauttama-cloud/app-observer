package ru.gauttama.appobserver.core.model

/**
 * Ограничения пакетной выгрузки (WorkManager).
 *
 * По умолчанию — **любая сеть** (Wi‑Fi и мобильная), gzip, экспоненциальный backoff.
 * Wi‑Fi предпочтителен; на мобильной сети действует дневной бюджет трафика (МБ)
 * и увеличенный размер пачки (меньше частых запросов).
 */
data class UploadConstraints(
    /**
     * Базовый URL сервера. Пустая строка = сервер не настроен:
     * сетевая выгрузка пропускается, события остаются в локальном буфере.
     */
    val serverBaseUrl: String = "",
    /** Если true — только UNMETERED (Wi‑Fi). По умолчанию false = любая сеть. */
    val requireWifiOnly: Boolean = false,
    /** Разрешить выгрузку по мобильной сети (при requireWifiOnly=false). */
    val allowMobile: Boolean = true,
    /** Предпочитать Wi‑Fi: при доступном unmetered сначала пробуем его. */
    val preferWifi: Boolean = true,
    val requireCharging: Boolean = true,
    val gzip: Boolean = true,
    /** Дневной лимит мобильного трафика, МБ. */
    val dailyMobileBudgetMb: Int = 50,
    /** Размер пачки на Wi‑Fi. */
    val wifiBatchSize: Int = 500,
    /** Размер пачки на мобильной сети (обычно больше). */
    val mobileBatchSize: Int = 1_000,
    val initialBackoffSeconds: Long = 30,
    val maxBackoffSeconds: Long = 3_600,
    val maxAttempts: Int = 8,
) {
    /** Сервер задан и выгрузка по сети разрешена. */
    val isServerConfigured: Boolean
        get() = serverBaseUrl.isNotBlank()

    /** @deprecated используйте [requireWifiOnly] */
    val requireWifi: Boolean get() = requireWifiOnly
}

/**
 * Бюджеты локального буфера Room.
 */
data class BufferBudgets(
    val maxEvents: Int = 50_000,
    val ttlMs: Long = 7L * 24 * 60 * 60 * 1000,
    val batchSize: Int = 500,
)
