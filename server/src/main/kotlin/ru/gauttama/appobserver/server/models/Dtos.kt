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
    /** Wall-clock UTC epoch ms. */
    val timestampMs: Long,
    val source: String,
    val type: String,
    val payloadJson: String,
    /** Монотонные наносекунды (elapsedRealtimeNanos) для синхронизации с OperatorBot. */
    val elapsedRealtimeNanos: Long = 0L,
    /** Порядковый номер в сессии (1-based); 0 = неизвестен / legacy. */
    val seq: Long = 0L,
    /** Внешний id действия OperatorBot; null пока бот не передаёт корреляцию. */
    val operatorActionId: String? = null,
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

/** Загрузка одного замаскированного кадра (байты — base64). */
@Serializable
data class MaskedFrameUploadDto(
    val id: String,
    val sessionId: String,
    val timestampMs: Long,
    val seq: Long = 0L,
    val width: Int,
    val height: Int,
    val mime: String = "image/jpeg",
    val masked: Boolean,
    val pixelateBlock: Int = 8,
    val packageName: String? = null,
    val screenClass: String? = null,
    val bytesBase64: String,
)

@Serializable
data class FramesBatchDto(
    val frames: List<MaskedFrameUploadDto>,
    val batchId: String? = null,
)

@Serializable
data class FramesAcceptedDto(
    val sessionId: String,
    val accepted: Int,
    val rejected: Int = 0,
    val batchId: String? = null,
)

@Serializable
data class FrameMetaDto(
    val id: String,
    val sessionId: String,
    val timestampMs: Long,
    val seq: Long,
    val width: Int,
    val height: Int,
    val mime: String,
    val masked: Boolean,
    val pixelateBlock: Int,
    val packageName: String? = null,
    val screenClass: String? = null,
)

/** Приём итогов прогона универсального тестировщика (AO-15). */
@Serializable
data class TestRunDto(
    val runId: String,
    val scenarioId: String,
    val scenarioName: String,
    val targetPackage: String,
    val observerSessionId: String? = null,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val status: String,
    val observerEventCount: Int = 0,
    val payloadsMasked: Boolean = true,
    val deviceHint: String? = null,
    val stopReason: String? = null,
    /** Полный JSON отчёта (маскированные данные). */
    val reportJson: String,
)

@Serializable
data class TestRunAcceptedDto(
    val runId: String,
    val stored: Boolean,
    val duplicate: Boolean = false,
)

@Serializable
data class TestRunSummaryDto(
    val runId: String,
    val scenarioId: String,
    val scenarioName: String,
    val targetPackage: String,
    val status: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val observerSessionId: String? = null,
    val payloadsMasked: Boolean = true,
)
