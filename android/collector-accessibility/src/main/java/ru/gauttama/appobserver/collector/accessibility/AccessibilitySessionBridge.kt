package ru.gauttama.appobserver.collector.accessibility

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Мост между UI/foreground-сервисом и [ObserverAccessibilityService].
 * Держит диагностику для главного экрана (Realme: служба «вкл», но не подключена).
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
        val serviceConnected: Boolean = false,
        val allowlistSize: Int = 0,
        val eventsEmitted: Long = 0,
        val lastEventAtMs: Long? = null,
        val lastEventType: String? = null,
        val lastError: String? = null,
        val lastErrorAtMs: Long? = null,
    )

    private val _diagnostics = MutableStateFlow(Diagnostics())
    val diagnostics: StateFlow<Diagnostics> = _diagnostics.asStateFlow()

    fun publishAllowlist(packages: Set<String>) {
        allowlistPackages = packages
        _diagnostics.update { it.copy(allowlistSize = packages.size) }
        onAllowlistChanged?.invoke(packages)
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

    fun recordError(message: String, atMs: Long = System.currentTimeMillis()) {
        _diagnostics.update {
            it.copy(lastError = message.take(240), lastErrorAtMs = atMs)
        }
    }

    fun clearSessionRuntime() {
        activeSessionId = null
        eventSink = null
    }
}
