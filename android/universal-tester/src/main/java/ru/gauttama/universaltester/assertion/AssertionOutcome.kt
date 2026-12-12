package ru.gauttama.universaltester.assertion

import kotlinx.serialization.Serializable

@Serializable
enum class AssertionStatus {
    PASSED,
    FAILED,
    SKIPPED,
}

@Serializable
data class AssertionOutcome(
    val kind: AssertionKind,
    val status: AssertionStatus,
    val message: String,
    val matchedEventIds: List<String> = emptyList(),
    val afterStepId: String? = null,
    val description: String? = null,
)
