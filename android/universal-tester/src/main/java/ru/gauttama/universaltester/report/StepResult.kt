package ru.gauttama.universaltester.report

import kotlinx.serialization.Serializable
import ru.gauttama.universaltester.assertion.AssertionOutcome
import ru.gauttama.universaltester.scenario.StepType

@Serializable
enum class StepStatus {
    OK,
    FAILED,
    SKIPPED,
    STOPPED,
}

@Serializable
data class StepResult(
    val stepId: String,
    val type: StepType,
    val status: StepStatus,
    val operatorActionId: String? = null,
    val startedElapsedRealtimeNanos: Long = 0L,
    val endedElapsedRealtimeNanos: Long = 0L,
    val detail: String? = null,
    val assertionResults: List<AssertionOutcome> = emptyList(),
)
