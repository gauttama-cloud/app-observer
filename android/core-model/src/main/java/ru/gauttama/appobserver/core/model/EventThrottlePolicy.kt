package ru.gauttama.appobserver.core.model

/**
 * Политика снижения шума: дедупликация, лимит частоты, сэмплирование.
 * Без опроса — только реакция на входящие события коллекторов.
 */
data class EventThrottlePolicy(
    /** Минимальный интервал между одинаковыми событиями (тип+ключ), мс. */
    val dedupeWindowMs: Long = 750,
    /** Максимум событий одного type в скользящем окне. */
    val maxPerTypePerWindow: Int = 20,
    val rateWindowMs: Long = 1_000,
    /**
     * Доля событий CONTENT_CHANGED / шумных типов, которые пропускаем (0..1).
     * 0.0 — все, 1.0 — отбросить все сэмплируемые.
     */
    val noisySampleDropRate: Double = 0.7,
    val noisyTypes: Set<String> = setOf(
        "window_content_changed",
        "view_scrolled",
    ),
)

/**
 * Состояние троттлинга в памяти процесса (не персистится).
 */
class EventThrottler(
    private val policy: EventThrottlePolicy = EventThrottlePolicy(),
    private val random: () -> Double = { Math.random() },
) {
    private val lastFingerprintAt = HashMap<String, Long>()
    private val typeWindow = HashMap<String, ArrayDeque<Long>>()

    fun shouldAccept(type: String, fingerprint: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = lastFingerprintAt[fingerprint]
        if (last != null && nowMs - last < policy.dedupeWindowMs) {
            return false
        }

        val q = typeWindow.getOrPut(type) { ArrayDeque() }
        while (q.isNotEmpty() && nowMs - q.first() > policy.rateWindowMs) {
            q.removeFirst()
        }
        if (q.size >= policy.maxPerTypePerWindow) {
            return false
        }

        if (type in policy.noisyTypes && random() < policy.noisySampleDropRate) {
            return false
        }

        lastFingerprintAt[fingerprint] = nowMs
        q.addLast(nowMs)
        return true
    }
}
