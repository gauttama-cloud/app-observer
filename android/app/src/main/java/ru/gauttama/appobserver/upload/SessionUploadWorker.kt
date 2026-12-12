package ru.gauttama.appobserver.upload

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import ru.gauttama.appobserver.config.ObserverSettingsStore
import ru.gauttama.appobserver.core.model.LocalMaskingGate
import ru.gauttama.appobserver.core.model.UploadConstraints
import ru.gauttama.appobserver.core.storage.EventRepository
import ru.gauttama.appobserver.core.storage.ObserverDatabase
import ru.gauttama.appobserver.privacy.ConsentStore

/**
 * Инкрементальная выгрузка **невыгруженных** событий сессии.
 * Пачки помечаются uploaded только после успешного HTTP; сервер идемпотентен по id /
 * Idempotency-Key. Любая сеть; на mobile — дневной бюджет МБ и gzip.
 * Очередь и повторы — WorkManager (exponential backoff + NetworkType.CONNECTED).
 */
@HiltWorker
class SessionUploadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: EventRepository,
    private val database: ObserverDatabase,
    private val uploadClient: SessionUploadClient,
    private val uploadConstraints: UploadConstraints,
    private val settingsStore: ObserverSettingsStore,
    private val mobileTrafficBudget: MobileTrafficBudget,
    private val consentStore: ConsentStore,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionId = inputData.getString(KEY_SESSION_ID) ?: return Result.failure()
        val gzip = inputData.getBoolean(KEY_GZIP, uploadConstraints.gzip)
        val effective = settingsStore.uploadConstraints(uploadConstraints)
        val deviceToken = effective.deviceApiKey.ifBlank {
            inputData.getString(KEY_DEVICE_TOKEN).orEmpty()
        }

        return try {
            repository.enforceBudgets()

            uploadClient.baseUrl = effective.serverBaseUrl

            // URL или ключ не заданы: не падаем, события остаются в Room.
            if (!effective.isServerConfigured || !uploadClient.isConfigured) {
                Log.i(TAG, "Сервер/ключ не настроены — выгрузка пропущена, буфер сохранён ($sessionId)")
                return Result.success()
            }

            // Отладка: маска выключена → сырые данные на сервер не уходят (fail-closed).
            if (!LocalMaskingGate.canUpload()) {
                Log.w(
                    TAG,
                    "LocalMaskingGate: маскировка выкл — выгрузка событий/кадров ЗАБЛОКИРОВАНА ($sessionId)",
                )
                return Result.success()
            }

            val kind = applicationContext.currentNetworkKind()
            if (kind == NetworkKind.NONE) return Result.retry()

            if (kind == NetworkKind.MOBILE) {
                if (!effective.allowMobile || effective.requireWifiOnly) {
                    Log.i(TAG, "Мобильная сеть запрещена настройками — откладываем")
                    return Result.retry()
                }
                if (mobileTrafficBudget.remainingBytes(effective.dailyMobileBudgetMb) <= 0L) {
                    Log.i(TAG, "Дневной бюджет мобильного трафика исчерпан")
                    return Result.retry()
                }
            }

            val sessionEntity = database.sessionDao().getById(sessionId)
            val consentAi = consentStore.read().aiAnalysisOptIn
            if (sessionEntity != null) {
                val session = sessionEntity.toDomain().copy(aiAnalysisOptIn = consentAi)
                runCatching {
                    uploadClient.createSession(session, deviceToken)
                }.onFailure { e ->
                    Log.w(TAG, "createSession: ${e.message}")
                }
            }

            val batchSize = when (kind) {
                NetworkKind.MOBILE -> effective.mobileBatchSize
                else -> effective.wifiBatchSize
            }
            val useGzip = gzip || kind == NetworkKind.MOBILE
            var totalEvents = 0
            var totalBytes = 0L
            var rounds = 0

            while (rounds < MAX_BATCH_ROUNDS) {
                rounds++
                val events = repository.listUnuploadedEvents(sessionId, batchSize)
                if (events.isEmpty()) break

                val uploadedBytes = uploadClient.uploadEvents(
                    sessionId = sessionId,
                    events = events,
                    deviceToken = deviceToken,
                    gzip = useGzip,
                )
                repository.markEventsUploaded(events.map { it.id })
                totalEvents += events.size
                totalBytes += uploadedBytes
                if (kind == NetworkKind.MOBILE) {
                    mobileTrafficBudget.recordUpload(uploadedBytes)
                    if (mobileTrafficBudget.remainingBytes(effective.dailyMobileBudgetMb) <= 0L) {
                        Log.i(TAG, "Бюджет мобильного трафика исчерпан после пачки — отложим остаток")
                        return if (totalEvents > 0) Result.success() else Result.retry()
                    }
                }
                if (events.size < batchSize) break
            }

            // Opt-in masked frames: отдельный канал; без ENABLE_SESSION_FRAMES сервер → 503.
            val frames = FrameUploadBuffer.drain(limit = 20)
            var frameBytes = 0L
            if (frames.isNotEmpty()) {
                runCatching {
                    frameBytes = uploadClient.uploadFrames(
                        sessionId = sessionId,
                        frames = frames,
                        deviceToken = deviceToken,
                        gzip = useGzip,
                    )
                    totalBytes += frameBytes
                    if (kind == NetworkKind.MOBILE) {
                        mobileTrafficBudget.recordUpload(frameBytes)
                    }
                }.onFailure { e ->
                    frames.forEach { FrameUploadBuffer.enqueue(it) }
                    throw e
                }
            }

            if (totalEvents == 0 && frames.isEmpty()) {
                Log.i(TAG, "Нет невыгруженных событий/кадров ($sessionId)")
            } else {
                Log.i(
                    TAG,
                    "Выгружено $totalEvents событий + ${frames.size} кадров " +
                        "($kind, gzip=$useGzip, ~${totalBytes}B, rounds=$rounds, aiOptIn=$consentAi)",
                )
            }
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Ошибка выгрузки сессии $sessionId", e)
            Result.retry()
        }
    }

    companion object {
        const val KEY_SESSION_ID = "session_id"
        const val KEY_DEVICE_TOKEN = "device_token"
        const val KEY_GZIP = "gzip"
        private const val MAX_BATCH_ROUNDS = 32
        private const val TAG = "SessionUploadWorker"
    }
}
