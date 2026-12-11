package ru.gauttama.appobserver.core.model

/**
 * Единый критерий «служба подключена» для UI:
 * process bind (onServiceConnected) **или** свежий heartbeat/событие.
 *
 * На Xiaomi/Realme флаг processBound иногда запаздывает или сбрасывается,
 * пока dumpsys уже показывает Bound и события пишутся.
 */
object A11yConnectionStatus {
    const val HEARTBEAT_FRESH_MS = 60_000L

    fun isEffectivelyConnected(
        processBound: Boolean,
        lastHeartbeatAtMs: Long?,
        nowMs: Long,
        freshMs: Long = HEARTBEAT_FRESH_MS,
    ): Boolean {
        if (processBound) return true
        if (lastHeartbeatAtMs == null) return false
        return nowMs - lastHeartbeatAtMs in 0..freshMs
    }

    /** Ошибки про bind/процесс — сбрасывать, как только есть heartbeat/события. */
    fun isStaleA11yProcessError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        if (!message.startsWith("a11y:")) return false
        return message.contains("не в процессе") ||
            message.contains("ожидание bind") ||
            message.contains("force-stop") ||
            message.contains("перепривязыва") ||
            message.contains("callback allowlist")
    }
}
