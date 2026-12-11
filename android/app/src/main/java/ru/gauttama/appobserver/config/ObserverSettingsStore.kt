package ru.gauttama.appobserver.config

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.gauttama.appobserver.core.model.LatencyConfig
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Локальные настройки наблюдателя (не согласие).
 * Порог latency настраиваемый; по умолчанию 1000 мс.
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

    companion object {
        private const val PREFS = "observer_settings"
        private const val KEY_LATENCY_THRESHOLD_MS = "latency_threshold_ms"
        private const val KEY_LATENCY_HANG_MS = "latency_hang_ms"
    }
}
