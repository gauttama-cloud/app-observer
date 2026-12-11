package ru.gauttama.appobserver.server.models

import kotlinx.serialization.Serializable

@Serializable
data class SessionDto(
    val id: String,
    val targetPackage: String? = null,
    val startedAtMs: Long,
    val endedAtMs: Long? = null,
    val status: String = "ACTIVE",
    /** Анонимизированный токен устройства (хэш), без ANDROID_ID/GAID. */
    val deviceToken: String? = null,
    /**
     * Согласие на ИИ-анализ с устройства (`ai_analysis_opt_in`).
     * По умолчанию выключено; при false данные пользователя в LLM не отправляются.
     */
    val aiAnalysisOptIn: Boolean = false,
)

@Serializable
data class EventDto(
    val id: String,
    val sessionId: String,
    val timestampMs: Long,
    val source: String,
    val type: String,
    val payloadJson: String,
)

@Serializable
data class EventsBatchDto(
    val events: List<EventDto>,
    /** Идентификатор пачки для идемпотентности (дублирует Idempotency-Key при наличии). */
    val batchId: String? = null,
)

@Serializable
data class SessionDetailDto(
    val session: SessionDto,
    val events: List<EventDto>,
)

@Serializable
data class EventsAcceptedDto(
    val sessionId: String,
    val accepted: Int,
    val duplicate: Boolean = false,
    val batchId: String? = null,
)
