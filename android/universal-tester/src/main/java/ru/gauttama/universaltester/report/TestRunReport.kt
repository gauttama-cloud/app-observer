package ru.gauttama.universaltester.report

import kotlinx.serialization.Serializable
import ru.gauttama.universaltester.assertion.AssertionOutcome

/**
 * Итог прогона универсального тестировщика.
 *
 * [payloadsMasked] всегда true в штатном контуре: Observer маскирует ПДн/цифры
 * до Room; тестировщик работает с уже санитизированным журналом.
 */
@Serializable
data class TestRunReport(
    val runId: String,
    val scenarioId: String,
    val scenarioName: String,
    val targetPackage: String,
    val observerSessionId: String? = null,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val status: RunStatus,
    val stepResults: List<StepResult> = emptyList(),
    val assertionResults: List<AssertionOutcome> = emptyList(),
    val observerEventCount: Int = 0,
    val payloadsMasked: Boolean = true,
    /** Подсказка устройства (например «eva»); serial в отчёт не обязателен. */
    val deviceHint: String? = null,
    val stopReason: String? = null,
) {
    init {
        require(runId.isNotBlank())
        require(scenarioId.isNotBlank())
        require(endedAtMs >= startedAtMs)
    }

    val passed: Boolean get() = status == RunStatus.PASSED
}
