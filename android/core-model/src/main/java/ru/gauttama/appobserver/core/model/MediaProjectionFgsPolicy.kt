package ru.gauttama.appobserver.core.model

/**
 * Политика FGS для opt-in MediaProjection (без Android Framework-зависимостей).
 *
 * Android 14 (API 34+): перед [getMediaProjection] нужен foreground-сервис
 * с типом mediaProjection. Журнал сессии остаётся specialUse отдельно.
 */
object MediaProjectionFgsPolicy {
    const val ANDROID_14_API = 34

    /** Нужен отдельный FGS mediaProjection до getMediaProjection. */
    fun requiresMediaProjectionFgsBeforeGetProjection(apiLevel: Int): Boolean =
        apiLevel >= ANDROID_14_API

    /** Тип FGS журнала событий (без захвата экрана). */
    fun journalForegroundServiceType(apiLevel: Int): String =
        if (apiLevel >= ANDROID_14_API) "specialUse" else "none"

    /** Тип FGS пассивного захвата кадров. */
    fun captureForegroundServiceType(apiLevel: Int): String =
        if (apiLevel >= ANDROID_14_API) "mediaProjection" else "none"

    /** Android 14+: registerCallback обязателен до createVirtualDisplay. */
    fun requiresCallbackBeforeCreateVirtualDisplay(apiLevel: Int): Boolean =
        apiLevel >= ANDROID_14_API

    /**
     * Порядок старта: journal specialUse → системный Allow → capture FGS → getMediaProjection
     * → registerCallback → createVirtualDisplay.
     */
    fun startupSteps(apiLevel: Int, screenCaptureOptIn: Boolean): List<String> {
        val steps = mutableListOf("startJournalFgs:${journalForegroundServiceType(apiLevel)}")
        if (screenCaptureOptIn) {
            steps += "requestSystemMediaProjectionConsent"
            if (requiresMediaProjectionFgsBeforeGetProjection(apiLevel)) {
                steps += "startCaptureFgs:${captureForegroundServiceType(apiLevel)}"
            }
            steps += "getMediaProjection"
            if (requiresCallbackBeforeCreateVirtualDisplay(apiLevel)) {
                steps += "registerMediaProjectionCallback"
            }
            steps += "createVirtualDisplay"
            steps += "startMaskedCapture"
        }
        return steps
    }
}
