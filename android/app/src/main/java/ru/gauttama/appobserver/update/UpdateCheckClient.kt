package ru.gauttama.appobserver.update

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import kotlinx.serialization.Serializable
import ru.gauttama.appobserver.config.ObserverSettingsStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Тихий запрос проверки обновлений. Без уведомлений и баннеров.
 */
@Singleton
class UpdateCheckClient @Inject constructor(
    private val httpClient: HttpClient,
    private val settingsStore: ObserverSettingsStore,
) {
    suspend fun check(currentVersionCode: Int): UpdateCheckDto? {
        val baseUrl = settingsStore.serverBaseUrl()
        if (baseUrl.isBlank()) return null
        return runCatching {
            httpClient.get("$baseUrl/updates/check") {
                url { parameters.append("versionCode", currentVersionCode.toString()) }
            }.body<UpdateCheckDto>()
        }.getOrNull()
    }
}

@Serializable
data class UpdateCheckDto(
    val updateAvailable: Boolean = false,
    val latestVersionCode: Int? = null,
    val latestVersionName: String? = null,
    val downloadPath: String? = null,
    val sha256: String? = null,
    val releaseNotes: String? = null,
)
