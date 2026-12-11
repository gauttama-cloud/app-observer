package ru.gauttama.appobserver.config

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.gauttama.appobserver.BuildConfig
import ru.gauttama.appobserver.core.model.LatencyConfig
import ru.gauttama.appobserver.core.model.UploadConstraints
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Локальные настройки наблюдателя (не согласие).
 * Порог latency; URL/ключ выгрузки (перекрывают BuildConfig).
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

    /** Эффективный URL: настройка → BuildConfig → пусто. */
    fun serverBaseUrl(): String {
        val fromPrefs = prefs.getString(KEY_SERVER_BASE_URL, null)?.trim().orEmpty()
        if (fromPrefs.isNotEmpty()) return fromPrefs.trimEnd('/')
        return BuildConfig.SERVER_BASE_URL.trim().trimEnd('/')
    }

    fun setServerBaseUrl(url: String) {
        prefs.edit().putString(KEY_SERVER_BASE_URL, url.trim().trimEnd('/')).apply()
    }

    /** Эффективный ключ: настройка → BuildConfig → пусто. */
    fun deviceApiKey(): String {
        val fromPrefs = prefs.getString(KEY_DEVICE_API_KEY, null)?.trim().orEmpty()
        if (fromPrefs.isNotEmpty()) return fromPrefs
        return BuildConfig.DEVICE_API_KEY.trim()
    }

    fun setDeviceApiKey(key: String) {
        prefs.edit().putString(KEY_DEVICE_API_KEY, key.trim()).apply()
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
