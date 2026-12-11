package ru.gauttama.appobserver.server.models

import kotlinx.serialization.Serializable

@Serializable
data class AnalysisResultDto(
    val id: String = "",
    val kind: String,
    val sessionId: String? = null,
    val targetPackage: String? = null,
    val fromMs: Long? = null,
    val toMs: Long? = null,
    val inputHash: String,
    val statsJson: String,
    val resultJson: String,
    val provider: String,
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val createdAtMs: Long,
    val status: String,
)

@Serializable
data class AiToggleRequest(
    val enabled: Boolean,
)

@Serializable
data class AiToggleStatusDto(
    val enabled: Boolean,
    val source: String = "runtime",
)

@Serializable
data class AnalyzeSessionRequest(
    val force: Boolean = false,
)
