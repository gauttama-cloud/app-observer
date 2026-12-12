package ru.gauttama.appobserver.collector.accessibility

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import ru.gauttama.appobserver.core.model.A11yConnectionStatus
import ru.gauttama.appobserver.core.model.FrameRedactLogic
import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.appobserver.core.model.SessionEventSequencer

/**
 * Мост между UI/foreground-сервисом и [ObserverAccessibilityService].
 *
 * «Служба подключена» для UI = [A11yConnectionStatus.isEffectivelyConnected]:
 * onServiceConnected **или** свежий heartbeat (событие).
 */
object AccessibilitySessionBridge {
    @Volatile
    var activeSessionId: String? = null

    /** Allowlist пакетов; пустой = ничего не собираем. */
    @Volatile
    var allowlistPackages: Set<String> = emptySet()

    @Volatile
    var eventSink: EventSink? = null

    /** Порядковый номер событий текущей сессии (для синхронизации с OperatorBot). */
    val eventSequencer = SessionEventSequencer()

    /** Callback для применения packageNames в живом AccessibilityService. */
    @Volatile
    var onAllowlistChanged: ((Set<String>) -> Unit)? = null

    /**
     * Bounds текстовых узлов с цифрами / password (экранные координаты)
     * для маски кадров до выгрузки. Без сырого текста.
     */
    @Volatile
    var latestRedactBounds: List<FrameRedactLogic.Bounds> = emptyList()
        private set

    @Volatile
    var onRedactBoundsChanged: ((List<FrameRedactLogic.Bounds>) -> Unit)? = null

    /**
     * Хинт ScreenCapture: смена окна / жест → форс-кадр (обход near-duplicate).
     * Ставит [ScreenCaptureProjectionService], читает a11y.
     */
    @Volatile
    var onWindowCaptureHint: (() -> Unit)? = null

    @Volatile
    var onGestureCaptureHint: (() -> Unit)? = null

    fun publishRedactBounds(bounds: List<FrameRedactLogic.Bounds>) {
        latestRedactBounds = bounds
        onRedactBoundsChanged?.invoke(bounds)
    }

    fun hintWindowCapture() {
        runCatching { onWindowCaptureHint?.invoke() }
    }

    fun hintGestureCapture() {
        runCatching { onGestureCaptureHint?.invoke() }
    }

    /**
     * Класс последнего окна (TYPE_WINDOW_STATE_CHANGED) для привязки tap → экран.
     * Без текста UI.
     */
    @Volatile
    var lastScreenClass: String? = null

    data class Diagnostics(
        /** Сырой флаг onServiceConnected / onDestroy в этом процессе. */
        val processBound: Boolean = false,
        /** Последний heartbeat: onServiceConnected или onAccessibilityEvent. */
        val lastHeartbeatAtMs: Long? = null,
        val allowlistSize: Int = 0,
        /** События, дошедшие до sink (после allowlist). */
        val eventsEmitted: Long = 0,
        /** Любые a11y-события, увиденные службой при активной сессии. */
        val eventsSeen: Long = 0,
        val eventsSkipped: Long = 0,
        val lastEventAtMs: Long? = null,
        val lastEventType: String? = null,
        val lastSeenPackage: String? = null,
        val lastSkippedPackage: String? = null,
        val lastSkipReason: String? = null,
        val lastError: String? = null,
        val lastErrorAtMs: Long? = null,
        /** false = publishAllowlist не дошёл до serviceInfo (callback null). */
        val allowlistAppliedToService: Boolean = false,
    ) {
        /** Для UI: bind или свежий heartbeat. */
        fun isEffectivelyConnected(nowMs: Long = System.currentTimeMillis()): Boolean =
            A11yConnectionStatus.isEffectivelyConnected(
                processBound = processBound,
                lastHeartbeatAtMs = lastHeartbeatAtMs,
                nowMs = nowMs,
            )

        @Deprecated("Use isEffectivelyConnected()", ReplaceWith("isEffectivelyConnected()"))
        val serviceConnected: Boolean get() = isEffectivelyConnected()
    }

    private val _diagnostics = MutableStateFlow(Diagnostics())
    val diagnostics: StateFlow<Diagnostics> = _diagnostics.asStateFlow()

    fun publishAllowlist(packages: Set<String>): Boolean {
        allowlistPackages = packages
        val applied = onAllowlistChanged != null
        if (applied) {
            onAllowlistChanged?.invoke(packages)
        }
        _diagnostics.update {
            it.copy(
                allowlistSize = packages.size,
                allowlistAppliedToService = applied,
            )
        }
        return applied
    }

    fun markServiceConnected(connected: Boolean, atMs: Long = System.currentTimeMillis()) {
        _diagnostics.update { d ->
            val next = d.copy(
                processBound = connected,
                lastHeartbeatAtMs = if (connected) atMs else d.lastHeartbeatAtMs,
            )
            clearStaleError(next)
        }
    }

    fun heartbeat(atMs: Long = System.currentTimeMillis()) {
        _diagnostics.update { d ->
            clearStaleError(
                d.copy(
                    processBound = true,
                    lastHeartbeatAtMs = atMs,
                ),
            )
        }
    }

    fun recordEvent(type: String, atMs: Long = System.currentTimeMillis()) {
        _diagnostics.update { d ->
            clearStaleError(
                d.copy(
                    processBound = true,
                    lastHeartbeatAtMs = atMs,
                    eventsEmitted = d.eventsEmitted + 1,
                    lastEventAtMs = atMs,
                    lastEventType = type,
                ),
            )
        }
    }

    fun recordSeen(packageName: String?, atMs: Long = System.currentTimeMillis()) {
        _diagnostics.update { d ->
            clearStaleError(
                d.copy(
                    processBound = true,
                    lastHeartbeatAtMs = atMs,
                    eventsSeen = d.eventsSeen + 1,
                    lastSeenPackage = packageName,
                    lastEventAtMs = atMs,
                ),
            )
        }
    }

    fun recordSkipped(packageName: String?, reason: String) {
        _diagnostics.update {
            it.copy(
                eventsSkipped = it.eventsSkipped + 1,
                lastSkippedPackage = packageName,
                lastSkipReason = reason.take(120),
            )
        }
    }

    fun recordError(message: String, atMs: Long = System.currentTimeMillis()) {
        _diagnostics.update {
            it.copy(lastError = message.take(240), lastErrorAtMs = atMs)
        }
    }

    fun clearError() {
        _diagnostics.update { it.copy(lastError = null, lastErrorAtMs = null) }
    }

    /** Полный сброс диагностики (тесты / отзыв согласия). */
    fun resetDiagnostics() {
        _diagnostics.value = Diagnostics()
    }

    /** Сброс счётчиков при новой сессии (bind/heartbeat сохраняем). */
    fun resetSessionCounters() {
        eventSequencer.reset()
        _diagnostics.update {
            it.copy(
                eventsEmitted = 0,
                eventsSeen = 0,
                eventsSkipped = 0,
                lastEventAtMs = null,
                lastEventType = null,
                lastSeenPackage = null,
                lastSkippedPackage = null,
                lastSkipReason = null,
            )
        }
    }

    fun clearSessionRuntime() {
        activeSessionId = null
        eventSink = null
        lastScreenClass = null
        latestRedactBounds = emptyList()
        // seq не сбрасываем здесь: session_stopped ещё пишет в Room после clear.
    }

    /**
     * Проставляет [ObserverEvent.seq], если ещё не задан.
     * Временные метки и [ObserverEvent.operatorActionId] не трогает.
     */
    fun assignSeqIfNeeded(event: ObserverEvent): ObserverEvent =
        if (event.seq > 0L) event else event.copy(seq = eventSequencer.next())

    fun isEffectivelyConnected(nowMs: Long = System.currentTimeMillis()): Boolean =
        _diagnostics.value.isEffectivelyConnected(nowMs)

    private fun clearStaleError(d: Diagnostics): Diagnostics {
        return if (d.isEffectivelyConnected() &&
            A11yConnectionStatus.isStaleA11yProcessError(d.lastError)
        ) {
            d.copy(lastError = null, lastErrorAtMs = null)
        } else {
            d
        }
    }
}
