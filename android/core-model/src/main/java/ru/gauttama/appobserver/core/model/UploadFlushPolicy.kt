package ru.gauttama.appobserver.core.model

/**
 * Когда во время активной сессии ставить инкрементальную выгрузку.
 * Пороги из [UploadConstraints]: интервал секунд и/или число новых событий.
 * Ноль в соответствующем пороге = этот триггер выключен.
 */
object UploadFlushPolicy {

    fun shouldFlushByCount(eventsSinceFlush: Int, eventThreshold: Int): Boolean =
        eventThreshold > 0 && eventsSinceFlush >= eventThreshold

    fun shouldFlushByTime(
        lastFlushAtMs: Long,
        nowMs: Long,
        intervalSeconds: Long,
    ): Boolean {
        if (intervalSeconds <= 0L) return false
        if (lastFlushAtMs <= 0L) return nowMs > 0L
        return nowMs - lastFlushAtMs >= intervalSeconds * 1_000L
    }

    /** Любой включённый триггер сработал. */
    fun shouldFlush(
        eventsSinceFlush: Int,
        eventThreshold: Int,
        lastFlushAtMs: Long,
        nowMs: Long,
        intervalSeconds: Long,
    ): Boolean =
        shouldFlushByCount(eventsSinceFlush, eventThreshold) ||
            shouldFlushByTime(lastFlushAtMs, nowMs, intervalSeconds)

    /**
     * Кандидаты на отправку: ещё не выгруженные, в порядке seq, с лимитом пачки.
     * Идемпотентность на сервере — по id события; клиент не шлёт уже помеченные.
     */
    fun selectUnuploaded(
        events: List<ObserverEvent>,
        uploadedIds: Set<String>,
        limit: Int,
    ): List<ObserverEvent> {
        if (limit <= 0) return emptyList()
        return events
            .asSequence()
            .filter { it.id !in uploadedIds }
            .sortedWith(
                compareBy<ObserverEvent> { if (it.seq > 0L) it.seq else Long.MAX_VALUE }
                    .thenBy { it.elapsedRealtimeNanos }
                    .thenBy { it.timestampMs },
            )
            .take(limit)
            .toList()
    }
}
