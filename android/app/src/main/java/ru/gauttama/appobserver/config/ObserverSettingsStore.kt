package ru.gauttama.appobserver.config

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.gauttama.appobserver.BuildConfig
import ru.gauttama.appobserver.core.model.LatencyConfig
import ru.gauttama.appobserver.core.model.ServerSettingsLogic
import ru.gauttama.appobserver.core.model.UploadConstraints
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Локальные настройки наблюдателя (не согласие).
 *
 * URL и ключ выгрузки по умолчанию из BuildConfig (сборка / DEVICE_SHARED_KEY).
 * Override в prefs — только для debug advanced; release UI их не пишет.
 */
@Singleton
class ObserverSettingsStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun latencyThresholdMs(): Long =
        prefs.getLong(KEY_LATENCY_THRESHOLD_MS, LatencyConfig().thresholdMs)
            .coerceAtLeast(1L)

    fun setLatencyThresholdMs(ms: Long) {
        prefs.edit().putLong(KEY_LATENCY_THRESHOLD_MS, ms.coerceAtLeast(1L)).apply()
    }

    fun latencyConfig(): LatencyConfig {
        val threshold = latencyThresholdMs()
        val hang = prefs.getLong(KEY_LATENCY_HANG_MS, LatencyConfig().hangTimeoutMs)
            .coerceAtLeast(threshold)
        return LatencyConfig(thresholdMs = threshold, hangTimeoutMs = hang)
    }

    /** Эффективный URL: debug prefs → BuildConfig. */
    fun serverBaseUrl(): String =
        ServerSettingsLogic.resolveServerBaseUrl(
            storedOrEmpty = prefs.getString(KEY_SERVER_BASE_URL, null).orEmpty(),
            buildConfigUrl = BuildConfig.SERVER_BASE_URL,
        )

    fun setServerBaseUrl(url: String) {
        prefs.edit()
            .putString(KEY_SERVER_BASE_URL, ServerSettingsLogic.normalizeBaseUrl(url))
            .apply()
    }

    /**
     * Эффективный ключ: debug prefs → BuildConfig.
     * Пустой bake-in при первом чтении ничего не ломает (выгрузка выкл).
     */
    fun deviceApiKey(): String {
        ensureDeviceApiKeyFromBuild()
        return ServerSettingsLogic.resolveDeviceApiKey(
            storedOrEmpty = prefs.getString(KEY_DEVICE_API_KEY, null).orEmpty(),
            buildConfigKey = BuildConfig.DEVICE_API_KEY,
        )
    }

    fun setDeviceApiKey(key: String) {
        prefs.edit().putString(KEY_DEVICE_API_KEY, key.trim()).apply()
    }

    /** Если локально ключа нет — подставить из BuildConfig (один раз). */
    fun ensureDeviceApiKeyFromBuild(): Boolean {
        val toPersist = ServerSettingsLogic.keyToPersistIfMissing(
            storedOrEmpty = prefs.getString(KEY_DEVICE_API_KEY, null).orEmpty(),
            buildConfigKey = BuildConfig.DEVICE_API_KEY,
        ) ?: return false
        prefs.edit().putString(KEY_DEVICE_API_KEY, toPersist).apply()
        return true
    }

    fun uploadConstraints(
        defaults: UploadConstraints = UploadConstraints(),
    ): UploadConstraints =
        defaults.copy(
            serverBaseUrl = serverBaseUrl(),
            deviceApiKey = deviceApiKey(),
        )

    companion object {
        private const val PREFS = "observer_settings"
        private const val KEY_LATENCY_THRESHOLD_MS = "latency_threshold_ms"
        private const val KEY_LATENCY_HANG_MS = "latency_hang_ms"
        private const val KEY_SERVER_BASE_URL = "server_base_url"
        private const val KEY_DEVICE_API_KEY = "device_api_key"
    }
}
