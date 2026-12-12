package ru.gauttama.universaltester.assertion

/**
 * Монотонное окно шага OperatorBot для фильтрации событий Observer.
 * Observer сам окна не создаёт — их пишет оркестратор прогона.
 */
data class StepTimeWindow(
    val stepId: String,
    val startedElapsedRealtimeNanos: Long,
    val endedElapsedRealtimeNanos: Long,
) {
    init {
        require(stepId.isNotBlank())
        require(endedElapsedRealtimeNanos >= startedElapsedRealtimeNanos)
    }

    fun contains(elapsedRealtimeNanos: Long): Boolean =
        elapsedRealtimeNanos >= startedElapsedRealtimeNanos &&
            elapsedRealtimeNanos <= endedElapsedRealtimeNanos
}
