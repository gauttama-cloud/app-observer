package ru.gauttama.appobserver.config

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import kotlinx.serialization.Serializable
import ru.gauttama.appobserver.upload.SessionUploadClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Опциональная подгрузка suggested allowlist с сервера (GET /config).
 * Локальный выбор пользователя всегда приоритетнее.
 */
@Singleton
class RemoteConfigClient @Inject constructor(
    private val httpClient: HttpClient,
    private val settingsStore: ObserverSettingsStore,
) {
    suspend fun fetchSuggestedAllowlist(deviceToken: String): Map<String, String> {
        val baseUrl = settingsStore.serverBaseUrl()
        val key = settingsStore.deviceApiKey().ifBlank { deviceToken }
        if (baseUrl.isBlank() || key.isBlank()) return emptyMap()
        val dto = httpClient.get("$baseUrl/config") {
            header(SessionUploadClient.HEADER_DEVICE, key)
        }.body<ObserverConfigDto>()
        return dto.suggestedPackages.associate { it.packageName to it.label.orEmpty() }
    }
}

@Serializable
data class ObserverConfigDto(
    val suggestedPackages: List<SuggestedPackageDto> = emptyList(),
)

@Serializable
data class SuggestedPackageDto(
    val packageName: String,
    val label: String? = null,
)
