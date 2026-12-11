package ru.gauttama.appobserver.upload

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import ru.gauttama.appobserver.core.model.UploadConstraints
import ru.gauttama.appobserver.core.storage.EventRepository
import ru.gauttama.appobserver.core.storage.ObserverDatabase
import ru.gauttama.appobserver.privacy.ConsentStore

/**
 * Пакетная выгрузка: любая сеть по умолчанию; на мобильной — дневной бюджет МБ,
 * увеличенный batch и обязательный gzip.
 * При создании сессии на сервер передаётся `aiAnalysisOptIn` из согласия.
 */
@HiltWorker
class SessionUploadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: EventRepository,
    private val database: ObserverDatabase,
    private val uploadClient: SessionUploadClient,
    private val uploadConstraints: UploadConstraints,
    private val mobileTrafficBudget: MobileTrafficBudget,
    private val consentStore: ConsentStore,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionId = inputData.getString(KEY_SESSION_ID) ?: return Result.failure()
        val deviceToken = inputData.getString(KEY_DEVICE_TOKEN).orEmpty()
        val gzip = inputData.getBoolean(KEY_GZIP, uploadConstraints.gzip)

        return try {
            repository.enforceBudgets()

            // Сервер не настроен: не падаем, события остаются в Room.
            if (!uploadConstraints.isServerConfigured || !uploadClient.isConfigured) {
                Log.i(TAG, "Сервер не настроен — выгрузка пропущена, буфер сохранён ($sessionId)")
                return Result.success()
            }

            val kind = applicationContext.currentNetworkKind()
            if (kind == NetworkKind.NONE) return Result.retry()

            if (kind == NetworkKind.MOBILE) {
                if (!uploadConstraints.allowMobile || uploadConstraints.requireWifiOnly) {
                    Log.i(TAG, "Мобильная сеть запрещена настройками — откладываем")
                    return Result.retry()
                }
                if (mobileTrafficBudget.remainingBytes(uploadConstraints.dailyMobileBudgetMb) <= 0L) {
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
                NetworkKind.MOBILE -> uploadConstraints.mobileBatchSize
                else -> uploadConstraints.wifiBatchSize
            }
            val events = repository.listEventsLimited(sessionId, batchSize)
            if (events.isEmpty()) return Result.success()

            val useGzip = gzip || kind == NetworkKind.MOBILE
            val uploadedBytes = uploadClient.uploadEvents(
                sessionId = sessionId,
                events = events,
                deviceToken = deviceToken,
                gzip = useGzip,
            )
            if (kind == NetworkKind.MOBILE) {
                mobileTrafficBudget.recordUpload(uploadedBytes)
            }
            Log.i(
                TAG,
                "Выгружено ${events.size} событий ($kind, gzip=$useGzip, ~${uploadedBytes}B, aiOptIn=$consentAi)",
            )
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
        private const val TAG = "SessionUploadWorker"
    }
}
