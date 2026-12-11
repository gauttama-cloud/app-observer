package ru.gauttama.appobserver.core.model

import kotlinx.serialization.Serializable

/**
 * Единая модель события журнала сессии.
 *
 * [payloadJson] — произвольный JSON с деталями типа события.
 * Поля паролей должны маскироваться до записи (см. [PasswordMasker]).
 */
@Serializable
data class ObserverEvent(
    val id: String,
    val sessionId: String,
    val timestampMs: Long,
    val source: EventSource,
    val type: String,
    val payloadJson: String,
)
