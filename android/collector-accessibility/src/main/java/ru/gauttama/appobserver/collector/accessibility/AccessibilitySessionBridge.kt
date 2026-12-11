package ru.gauttama.appobserver.collector.accessibility

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Мост между UI/foreground-сервисом и [ObserverAccessibilityService].
 * Держит диагностику для главного экрана (Realme: служба «вкл», но не в процессе /
 * события отфильтрованы allowlist’ом).
 */
object AccessibilitySessionBridge {
    @Volatile
    var activeSessionId: String? = null

    /** Allowlist пакетов; пустой = ничего не собираем. */
    @Volatile
    var allowlistPackages: Set<String> = emptySet()

    @Volatile
    var eventSink: EventSink? = null

    /** Callback для применения packageNames в живом AccessibilityService. */
    @Volatile
    var onAllowlistChanged: ((Set<String>) -> Unit)? = null

    data class Diagnostics(
        /** onServiceConnected в этом процессе (или heartbeat из onAccessibilityEvent). */
        val serviceConnected: Boolean = false,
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
        /** false = publishAllowlist не дошёл до serviceInfo (служба не в процессе). */
        val allowlistAppliedToService: Boolean = false,
    )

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

    fun markServiceConnected(connected: Boolean) {
        _diagnostics.update { it.copy(serviceConnected = connected) }
    }

    fun recordEvent(type: String, atMs: Long = System.currentTimeMillis()) {
        _diagnostics.update {
            it.copy(
                eventsEmitted = it.eventsEmitted + 1,
                lastEventAtMs = atMs,
                lastEventType = type,
            )
        }
    }

    fun recordSeen(packageName: String?, atMs: Long = System.currentTimeMillis()) {
        _diagnostics.update {
            it.copy(
                serviceConnected = true,
                eventsSeen = it.eventsSeen + 1,
                lastSeenPackage = packageName,
                lastEventAtMs = atMs,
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

    /** Сброс счётчиков при новой сессии (allowlist/connected сохраняем). */
    fun resetSessionCounters() {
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
    }
}
