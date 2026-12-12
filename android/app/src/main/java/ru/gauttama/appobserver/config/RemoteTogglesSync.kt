package ru.gauttama.appobserver.config

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import ru.gauttama.appobserver.privacy.ConsentStore
import ru.gauttama.appobserver.upload.SessionUploadClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AO-26: poll/push тоглов с сервера (LWW по updatedAtMs).
 * Локальные изменения публикуются с source=phone.
 */
@Singleton
class RemoteTogglesSync @Inject constructor(
    private val httpClient: HttpClient,
    private val settingsStore: ObserverSettingsStore,
    private val consentStore: ConsentStore,
) {
    @Volatile
    private var lastAppliedServerMs: Long = 0L

    suspend fun pollAndApply(deviceToken: String): ObserverTogglesDto? {
        val baseUrl = settingsStore.serverBaseUrl()
        val key = settingsStore.deviceApiKey().ifBlank { deviceToken }
        if (baseUrl.isBlank() || key.isBlank()) return null
        return runCatching {
            val dto = httpClient.get("$baseUrl/config/toggles") {
                header(SessionUploadClient.HEADER_DEVICE, key)
                url { parameters.append("device", key) }
            }.body<ObserverTogglesDto>()
            applyFromServer(dto)
            dto
        }.onFailure { e ->
            Log.i(TAG, "GET /config/toggles недоступен: ${e.message}")
        }.getOrNull()
    }

    suspend fun pushLocal(deviceToken: String) {
        val baseUrl = settingsStore.serverBaseUrl()
        val key = settingsStore.deviceApiKey().ifBlank { deviceToken }
        if (baseUrl.isBlank() || key.isBlank()) return
        val consent = consentStore.read()
        val patch = ObserverTogglesPatch(
            maskingEnabled = !consentStore.isMaskingDisableToggleOn(),
            aiAnalysisOptIn = consent.aiAnalysisOptIn,
            voiceOptIn = consent.voiceOptIn,
            voiceFrustrationOptIn = consent.voiceFrustrationOptIn,
            screenCaptureOptIn = consent.screenCaptureOptIn,
            updatedAtMs = System.currentTimeMillis(),
            source = "phone",
        )
        runCatching {
            val dto = httpClient.put("$baseUrl/config/toggles") {
                header(SessionUploadClient.HEADER_DEVICE, key)
                url { parameters.append("device", key) }
                contentType(ContentType.Application.Json)
                setBody(patch)
            }.body<ObserverTogglesDto>()
            lastAppliedServerMs = dto.updatedAtMs
        }.onFailure { e ->
            Log.i(TAG, "PUT /config/toggles: ${e.message}")
        }
    }

    private fun applyFromServer(dto: ObserverTogglesDto) {
        if (dto.updatedAtMs > 0L && dto.updatedAtMs < lastAppliedServerMs) return
        // Не затирать локальное, если сервер ещё на дефолтах без метки времени.
        if (dto.updatedAtMs == 0L && lastAppliedServerMs == 0L && dto.source == "default") {
            return
        }
        consentStore.setMaskingDisabled(!dto.maskingEnabled)
        consentStore.setAiAnalysisOptIn(dto.aiAnalysisOptIn)
        consentStore.setVoiceOptIn(dto.voiceOptIn)
        consentStore.setVoiceFrustrationOptIn(dto.voiceFrustrationOptIn)
        consentStore.setScreenCaptureOptIn(dto.screenCaptureOptIn)
        lastAppliedServerMs = dto.updatedAtMs
        Log.i(TAG, "applied server toggles source=${dto.source} at=${dto.updatedAtMs}")
    }

    companion object {
        private const val TAG = "RemoteTogglesSync"
    }
}

@Serializable
data class ObserverTogglesDto(
    val deviceToken: String = "_default",
    val maskingEnabled: Boolean = true,
    val aiAnalysisOptIn: Boolean = false,
    val voiceOptIn: Boolean = false,
    val voiceFrustrationOptIn: Boolean = false,
    val screenCaptureOptIn: Boolean = false,
    val updatedAtMs: Long = 0L,
    val source: String = "default",
)

@Serializable
data class ObserverTogglesPatch(
    val maskingEnabled: Boolean? = null,
    val aiAnalysisOptIn: Boolean? = null,
    val voiceOptIn: Boolean? = null,
    val voiceFrustrationOptIn: Boolean? = null,
    val screenCaptureOptIn: Boolean? = null,
    val updatedAtMs: Long,
    val source: String,
)
