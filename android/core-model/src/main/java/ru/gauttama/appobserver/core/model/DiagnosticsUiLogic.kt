package ru.gauttama.appobserver.core.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Тексты компактного блока «Диагностика» на главном экране. */
object DiagnosticsUiLogic {

    fun yesNo(value: Boolean): String = if (value) "да" else "нет"

    fun formatLastEventAt(
        atMs: Long?,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        if (atMs == null) return "—"
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.US)
        sdf.timeZone = timeZone
        val clock = sdf.format(Date(atMs))
        val agoSec = ((nowMs - atMs) / 1000L).coerceAtLeast(0L)
        return "$clock (${agoSec}с назад)"
    }

    fun sessionStatus(isRecording: Boolean, sessionId: String?): String = when {
        isRecording && !sessionId.isNullOrBlank() -> "идёт (${sessionId.take(8)}…)"
        isRecording -> "идёт"
        else -> "стоп"
    }

    fun errorLine(lastError: String?): String =
        lastError?.takeIf { it.isNotBlank() } ?: "нет"

    /**
     * Сводка для скриншота: одна строка на пункт.
     */
    fun snapshotLines(
        settingsEnabled: Boolean,
        serviceConnected: Boolean,
        allowlistSize: Int,
        eventCount: Int,
        lastEventAtMs: Long?,
        nowMs: Long,
        isRecording: Boolean,
        sessionId: String?,
        lastError: String?,
    ): List<String> = listOf(
        "служба в настройках: ${yesNo(settingsEnabled)}",
        "служба подключена: ${yesNo(serviceConnected)}",
        "выбрано приложений: $allowlistSize",
        "событий всего: $eventCount",
        "последнее событие: ${formatLastEventAt(lastEventAtMs, nowMs)}",
        "статус сессии: ${sessionStatus(isRecording, sessionId)}",
        "ошибка: ${errorLine(lastError)}",
    )
}
