package ru.gauttama.appobserver.core.model

/**
 * Детектор задержек UI: после действия пользователя ждём следующее
 * изменение экрана/контента; если интервал ≥ [LatencyConfig.thresholdMs] —
 * фиксируем latency. Если ответа нет до [LatencyConfig.hangTimeoutMs] —
 * фиксируем зависание (hung=true).
 *
 * Чистая логика без Android SDK — покрывается JVM-тестами.
 */
data class LatencyConfig(
    /** Порог задержки, мс. По умолчанию 1000. */
    val thresholdMs: Long = 1_000L,
    /** Таймаут «экран не изменился» после действия, мс. */
    val hangTimeoutMs: Long = 5_000L,
) {
    init {
        require(thresholdMs > 0) { "thresholdMs must be > 0" }
        require(hangTimeoutMs >= thresholdMs) { "hangTimeoutMs must be >= thresholdMs" }
    }
}

data class LatencyObservation(
    val latencyMs: Long,
    val actionType: String,
    val packageName: String,
    val screenClass: String?,
    val hung: Boolean,
    val actionAtMs: Long,
    val resolvedAtMs: Long,
    /** id события действия (обычно `tap`), если было передано. */
    val relatedActionEventId: String? = null,
)

/**
 * Входной сигнал для трекера (уже после allowlist-фильтра).
 */
data class LatencyInput(
    val type: String,
    val packageName: String?,
    val className: String?,
    val timestampMs: Long,
    val relatedActionEventId: String? = null,
)

class LatencyTracker(
    private var config: LatencyConfig = LatencyConfig(),
) {
    private data class PendingAction(
        val actionType: String,
        val packageName: String,
        val screenClass: String?,
        val atMs: Long,
        val relatedActionEventId: String? = null,
    )

    private var pending: PendingAction? = null

    fun updateConfig(config: LatencyConfig) {
        this.config = config
    }

    fun config(): LatencyConfig = config

    fun reset() {
        pending = null
    }

    /**
     * Обработать a11y-событие. Возвращает observation, если задержка
     * превысила порог или ответ закрыл pending выше порога.
     */
    fun onEvent(input: LatencyInput): LatencyObservation? {
        val pkg = input.packageName?.takeIf { it.isNotBlank() } ?: return null
        val type = input.type
        val now = input.timestampMs

        if (type in RESPONSE_TYPES) {
            val completed = completeIfPending(now, input.className)
            // window_state_changed — и ответ, и новое действие (смена окна).
            if (type in ACTION_TYPES) {
                pending = PendingAction(
                    actionType = type,
                    packageName = pkg,
                    screenClass = input.className,
                    atMs = now,
                    relatedActionEventId = input.relatedActionEventId,
                )
            }
            return completed
        }

        if (type in ACTION_TYPES) {
            // Новое действие до ответа: предыдущее без отклика → hang, если пора.
            val hung = emitHangIfDue(now)
            pending = PendingAction(
                actionType = type,
                packageName = pkg,
                screenClass = input.className,
                atMs = now,
                relatedActionEventId = input.relatedActionEventId,
            )
            return hung
        }
        return null
    }

    /** Периодический тик для детекции зависаний без новых событий. */
    fun onTick(nowMs: Long): LatencyObservation? = emitHangIfDue(nowMs)

    private fun completeIfPending(nowMs: Long, responseClass: String?): LatencyObservation? {
        val action = pending ?: return null
        pending = null
        val latency = (nowMs - action.atMs).coerceAtLeast(0L)
        if (latency < config.thresholdMs) return null
        return LatencyObservation(
            latencyMs = latency,
            actionType = action.actionType,
            packageName = action.packageName,
            screenClass = responseClass ?: action.screenClass,
            hung = false,
            actionAtMs = action.atMs,
            resolvedAtMs = nowMs,
            relatedActionEventId = action.relatedActionEventId,
        )
    }

    private fun emitHangIfDue(nowMs: Long): LatencyObservation? {
        val action = pending ?: return null
        val waited = nowMs - action.atMs
        if (waited < config.hangTimeoutMs) return null
        pending = null
        return LatencyObservation(
            latencyMs = waited,
            actionType = action.actionType,
            packageName = action.packageName,
            screenClass = action.screenClass,
            hung = true,
            actionAtMs = action.atMs,
            resolvedAtMs = nowMs,
            relatedActionEventId = action.relatedActionEventId,
        )
    }

    companion object {
        val ACTION_TYPES: Set<String> = setOf(
            // Пассивный tap оператора (CLICK/LONG_CLICK + bounds элемента).
            OperatorTap.EVENT_TYPE,
            "view_clicked",
            "view_long_clicked",
            "view_scrolled",
            "view_text_changed",
            "window_state_changed",
        )

        val RESPONSE_TYPES: Set<String> = setOf(
            "window_content_changed",
            "window_state_changed",
        )
    }
}
