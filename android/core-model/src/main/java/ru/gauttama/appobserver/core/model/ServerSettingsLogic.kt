package ru.gauttama.appobserver.core.model

/**
 * Чистая логика конфигурации сервера и состава экрана настройки.
 *
 * URL и `X-Device-Token` задаются при сборке (BuildConfig), не вводятся пользователем.
 * В release на экране только поиск/выбор приложений; URL/ключ — только в debug advanced.
 */
object ServerSettingsLogic {

    /** Нормализация URL: trim + без завершающего `/`. */
    fun normalizeBaseUrl(raw: String): String = raw.trim().trimEnd('/')

    /**
     * Эффективный ключ: непустой override (debug prefs) → иначе bake-in из сборки.
     */
    fun resolveDeviceApiKey(storedOrEmpty: String, buildConfigKey: String): String {
        val stored = storedOrEmpty.trim()
        if (stored.isNotEmpty()) return stored
        return buildConfigKey.trim()
    }

    /**
     * Эффективный URL: непустой override (debug prefs) → иначе bake-in из сборки.
     */
    fun resolveServerBaseUrl(storedOrEmpty: String, buildConfigUrl: String): String {
        val stored = normalizeBaseUrl(storedOrEmpty)
        if (stored.isNotEmpty()) return stored
        return normalizeBaseUrl(buildConfigUrl)
    }

    /** При отсутствии локального ключа — вернуть bake-in для записи в prefs. */
    fun keyToPersistIfMissing(storedOrEmpty: String, buildConfigKey: String): String? {
        if (storedOrEmpty.trim().isNotEmpty()) return null
        val baked = buildConfigKey.trim()
        return baked.takeIf { it.isNotEmpty() }
    }

    fun uploadHint(serverConfigured: Boolean): String =
        if (serverConfigured) {
            "Вкл · события уходят на сервер из сборки."
        } else {
            "Выкл: в APK нет адреса или ключа (DEVICE_SHARED_KEY при сборке)."
        }

    fun allowlistSavedMessage(selectedCount: Int): String =
        when {
            selectedCount <= 0 -> "Сохранено. Приложения не выбраны — сбор событий выключен."
            selectedCount == 1 -> "Сохранено. Выбрано 1 приложение."
            else -> "Сохранено. Выбрано приложений: $selectedCount."
        }

    /**
     * Какие поля показывает экран настройки.
     * [isDebuggable] = BuildConfig.DEBUG (не release).
     */
    fun setupFields(isDebuggable: Boolean): SetupFields =
        SetupFields(
            showAppSearch = true,
            showAppPicker = true,
            showSaveAllowlistButton = true,
            showServerUrlField = isDebuggable,
            showDeviceKeyField = isDebuggable,
            showAdvancedServerSection = isDebuggable,
        )

    data class SetupFields(
        val showAppSearch: Boolean,
        val showAppPicker: Boolean,
        val showSaveAllowlistButton: Boolean,
        val showServerUrlField: Boolean,
        val showDeviceKeyField: Boolean,
        val showAdvancedServerSection: Boolean,
    )
}
