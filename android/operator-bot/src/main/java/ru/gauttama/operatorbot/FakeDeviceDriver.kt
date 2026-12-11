package ru.gauttama.operatorbot

/**
 * Фейковый драйвер для unit-тестов: без телефона и без adb.
 * Записывает выполненные команды; тексты экрана задаёт тест.
 */
class FakeDeviceDriver(
    private var widthPx: Int = 1080,
    private var heightPx: Int = 2400,
    initialPackage: String? = null,
) : DeviceDriver {

    data class Command(
        val kind: String,
        val args: Map<String, Any?>,
    )

    val commands = mutableListOf<Command>()
    var screenTexts: MutableList<String> = mutableListOf()
    private var pkg: String? = initialPackage

    override fun launchApp(packageName: String, activityName: String) {
        commands += Command(
            "launchApp",
            mapOf("package" to packageName, "activity" to activityName),
        )
        pkg = packageName
    }

    override fun tap(x: Int, y: Int) {
        commands += Command("tap", mapOf("x" to x, "y" to y))
    }

    override fun swipe(fromX: Int, fromY: Int, toX: Int, toY: Int, durationMs: Long) {
        commands += Command(
            "swipe",
            mapOf(
                "fromX" to fromX,
                "fromY" to fromY,
                "toX" to toX,
                "toY" to toY,
                "durationMs" to durationMs,
            ),
        )
    }

    override fun visibleTexts(): List<String> = screenTexts.toList()

    override fun screenSize(): ScreenSize = ScreenSize(widthPx, heightPx)

    override fun currentPackage(): String? = pkg

    fun setScreen(vararg texts: String) {
        screenTexts = texts.toMutableList()
    }

    fun tapCount(): Int = commands.count { it.kind == "tap" }

    fun swipeCount(): Int = commands.count { it.kind == "swipe" }
}
