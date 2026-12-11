package ru.gauttama.appobserver.upload

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Дневной бюджет мобильного трафика (байты). Сбрасывается при смене календарного дня.
 */
@Singleton
class MobileTrafficBudget @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun usedBytesToday(): Long {
        rollIfNeeded()
        return prefs.getLong(KEY_USED, 0L)
    }

    fun remainingBytes(dailyLimitMb: Int): Long {
        val limit = dailyLimitMb.toLong() * 1024L * 1024L
        return (limit - usedBytesToday()).coerceAtLeast(0L)
    }

    fun canUpload(bytes: Long, dailyLimitMb: Int): Boolean =
        remainingBytes(dailyLimitMb) >= bytes

    fun recordUpload(bytes: Long) {
        rollIfNeeded()
        prefs.edit().putLong(KEY_USED, usedBytesToday() + bytes).apply()
    }

    private fun rollIfNeeded() {
        val today = dayKey()
        val stored = prefs.getString(KEY_DAY, null)
        if (stored != today) {
            prefs.edit()
                .putString(KEY_DAY, today)
                .putLong(KEY_USED, 0L)
                .apply()
        }
    }

    private fun dayKey(): String {
        val c = Calendar.getInstance()
        return "%04d-%02d-%02d".format(
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH),
        )
    }

    companion object {
        private const val PREFS = "mobile_traffic_budget"
        private const val KEY_DAY = "day"
        private const val KEY_USED = "used_bytes"
    }
}
