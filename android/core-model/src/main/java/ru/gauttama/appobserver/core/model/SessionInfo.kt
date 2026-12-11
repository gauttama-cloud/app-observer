package ru.gauttama.appobserver.core.model

import kotlinx.serialization.Serializable

@Serializable
data class SessionInfo(
    val id: String,
    val targetPackage: String?,
    val startedAtMs: Long,
    val endedAtMs: Long? = null,
    val status: SessionStatus = SessionStatus.ACTIVE,
    /** Передаётся на сервер; при false данные сессии в LLM не уходят. */
    val aiAnalysisOptIn: Boolean = false,
)

enum class SessionStatus {
    ACTIVE,
    STOPPED,
    UPLOADED,
}
