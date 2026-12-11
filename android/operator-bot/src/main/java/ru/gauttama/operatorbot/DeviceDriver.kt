package ru.gauttama.operatorbot

/**
 * Абстракция устройства: все тапы/свайпы/запуски идут только через неё.
 * Прод: UiAutomator / Accessibility gesture / adb shell на стенде.
 * Тесты: [FakeDeviceDriver] без телефона.
 */
interface DeviceDriver {
    fun launchApp(packageName: String, activityName: String)

    fun tap(x: Int, y: Int)

    fun swipe(fromX: Int, fromY: Int, toX: Int, toY: Int, durationMs: Long)

    /** Тексты/описания видимых элементов (для safety-gate и поиска стрелок). */
    fun visibleTexts(): List<String>

    /** Размер экрана в px; для нормализованных якорей. */
    fun screenSize(): ScreenSize

    fun currentPackage(): String?
}

data class ScreenSize(val widthPx: Int, val heightPx: Int) {
    fun point(normalizedX: Float, normalizedY: Float): Pair<Int, Int> =
        ((normalizedX * widthPx).toInt()) to ((normalizedY * heightPx).toInt())
}
