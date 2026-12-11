package ru.gauttama.appobserver.privacy

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Анонимизированный идентификатор устройства: случайный UUID, хэш для отправки на сервер.
 * Не использует ANDROID_ID / GAID / персональные идентификаторы.
 */
@Singleton
class DeviceIdentity @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val anonymousDeviceId: String by lazy {
        val existing = prefs.getString(KEY_ID, null)
        if (existing != null) return@lazy existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_ID, created).apply()
        created
    }

    /** Короткий необратимый токен для заголовка/тела запросов. */
    fun hashedDeviceToken(): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(anonymousDeviceId.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS = "device_identity"
        private const val KEY_ID = "anonymous_device_id"
    }
}
