package ru.gauttama.appobserver.update

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Локальный снимок последней тихой проверки (без UI-попапов). */
@Singleton
class UpdateStatusStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun record(result: UpdateCheckDto) {
        prefs.edit()
            .putBoolean(KEY_AVAILABLE, result.updateAvailable)
            .putInt(KEY_LATEST_CODE, result.latestVersionCode ?: -1)
            .putString(KEY_LATEST_NAME, result.latestVersionName)
            .putString(KEY_DOWNLOAD_PATH, result.downloadPath)
            .putLong(KEY_CHECKED_AT, System.currentTimeMillis())
            .apply()
    }

    fun updateAvailable(): Boolean = prefs.getBoolean(KEY_AVAILABLE, false)

    fun latestVersionName(): String? = prefs.getString(KEY_LATEST_NAME, null)

    companion object {
        private const val PREFS = "observer_update_status"
        private const val KEY_AVAILABLE = "available"
        private const val KEY_LATEST_CODE = "latest_code"
        private const val KEY_LATEST_NAME = "latest_name"
        private const val KEY_DOWNLOAD_PATH = "download_path"
        private const val KEY_CHECKED_AT = "checked_at"
    }
}
