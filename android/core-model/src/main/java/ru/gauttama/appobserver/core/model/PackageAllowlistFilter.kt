package ru.gauttama.appobserver.core.model

/**
 * Фильтр целевых пакетов: события собираются **только** из allowlist.
 * Пустой список → ничего не собираем.
 * Собственное приложение и известные системные (лаунчер, настройки, IME) — всегда вне сбора.
 */
object PackageAllowlistFilter {

    /** Sentinel для AccessibilityServiceInfo.packageNames при пустом allowlist
     * (пустой массив у ОС означает «все пакеты» — этого допускать нельзя). */
    const val NONE_SENTINEL = "ru.gauttama.appobserver.__none__"

    private val deniedExact = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.providers.settings",
        "com.android.launcher",
        "com.android.launcher2",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.google.android.apps.pixel.launcher",
        "com.sec.android.app.launcher",
        "com.miui.home",
        "com.huawei.android.launcher",
        "com.oppo.launcher",
        "com.android.vending",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.android.keychain",
        "com.android.certinstaller",
    )

    private val deniedPrefixes = listOf(
        "com.android.inputmethod.",
        "com.google.android.inputmethod.",
        "com.samsung.android.honeyboard",
        "com.touchtype.swiftkey",
        "com.android.launcher",
    )

    fun isDeniedSystemOrSelf(packageName: String, ownPackageName: String): Boolean {
        if (packageName == ownPackageName) return true
        if (packageName == NONE_SENTINEL) return true
        if (packageName in deniedExact) return true
        return deniedPrefixes.any { packageName.startsWith(it) }
    }

    /**
     * @return true, если событие от [packageName] можно принимать.
     */
    fun shouldCollect(
        packageName: String?,
        allowlist: Set<String>,
        ownPackageName: String,
    ): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (allowlist.isEmpty()) return false
        if (isDeniedSystemOrSelf(packageName, ownPackageName)) return false
        return packageName in allowlist
    }

    /**
     * Пакеты для `AccessibilityServiceInfo.packageNames`.
     * Пустой allowlist → sentinel (не «все приложения»).
     */
    fun packageNamesForServiceInfo(allowlist: Set<String>, ownPackageName: String): Array<String> {
        val cleaned = allowlist
            .filterNot { isDeniedSystemOrSelf(it, ownPackageName) }
            .distinct()
        return if (cleaned.isEmpty()) {
            arrayOf(NONE_SENTINEL)
        } else {
            cleaned.toTypedArray()
        }
    }
}
