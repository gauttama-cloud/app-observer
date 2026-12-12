package ru.gauttama.appobserver.core.model

/**
 * Ограничения пакетной выгрузки (WorkManager).
 *
 * По умолчанию — **любая сеть** (Wi‑Fi и мобильная), gzip, экспоненциальный backoff.
 * Wi‑Fi предпочтителен; на мобильной сети действует дневной бюджет трафика (МБ)
 * и увеличенный размер пачки (меньше частых запросов).
 *
 * Во время активной сессии — инкрементальный flush по [flushIntervalSeconds]
 * и/или [flushEventThreshold] (Stop остаётся финальным flush).
 *
 * Выгрузка включается только когда заданы и [serverBaseUrl], и [deviceApiKey].
 */
data class UploadConstraints(
    /**
     * Базовый URL сервера (без завершающего `/`).
     * Пустая строка = сервер не настроен: сетевая выгрузка пропускается.
     */
    val serverBaseUrl: String = "",
    /**
     * Ключ устройства / общий ingest-ключ (`X-Device-Token`).
     * Должен совпадать с `DEVICE_SHARED_KEY` или входить в `DEVICE_ALLOWED_TOKENS` на сервере.
     * Задаётся при сборке (BuildConfig / gradle property), не вводится на экране.
     */
    val deviceApiKey: String = "",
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
    /**
     * Периодический flush во время записи (секунды). `0` = только по порогу событий / Stop.
     */
    val flushIntervalSeconds: Long = 10,
    /**
     * Flush после стольких новых событий с прошлой постановки в очередь.
     * `0` = только по таймеру / Stop.
     */
    val flushEventThreshold: Int = 25,
) {
    /** URL и ключ заданы — сетевая выгрузка разрешена. */
    val isServerConfigured: Boolean
        get() = serverBaseUrl.isNotBlank() && deviceApiKey.isNotBlank()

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
