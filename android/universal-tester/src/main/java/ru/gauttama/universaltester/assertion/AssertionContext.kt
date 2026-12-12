package ru.gauttama.universaltester.assertion

/**
 * Контекст прогона для assertions: окна шагов и порог «зависания».
 */
data class AssertionContext(
    val stepWindows: Map<String, StepTimeWindow> = emptyMap(),
    /** Порог latency (мс) для NO_HANG_OR_ERROR, если maxLatencyMs в spec не задан. */
    val defaultHangLatencyMs: Long = 30_000L,
)
