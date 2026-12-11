package ru.gauttama.appobserver.collector.accessibility

/**
 * Мост между UI/foreground-сервисом и [ObserverAccessibilityService].
 * На каркасе — простая object-шина; позже заменить на DI/IPC.
 */
object AccessibilitySessionBridge {
    @Volatile
    var activeSessionId: String? = null

    @Volatile
    var targetPackage: String? = null

    @Volatile
    var eventSink: EventSink? = null
}
