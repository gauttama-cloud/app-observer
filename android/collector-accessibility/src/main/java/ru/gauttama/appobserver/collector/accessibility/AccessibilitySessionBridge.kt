package ru.gauttama.appobserver.collector.accessibility

/**
 * Мост между UI/foreground-сервисом и [ObserverAccessibilityService].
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

    fun publishAllowlist(packages: Set<String>) {
        allowlistPackages = packages
        onAllowlistChanged?.invoke(packages)
    }
}
