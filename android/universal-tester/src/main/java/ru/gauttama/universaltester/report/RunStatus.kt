package ru.gauttama.universaltester.report

import kotlinx.serialization.Serializable

@Serializable
enum class RunStatus {
    PASSED,
    FAILED,
    STOPPED,
}
