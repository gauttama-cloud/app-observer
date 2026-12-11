package ru.gauttama.appobserver.upload

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import ru.gauttama.appobserver.core.storage.EventRepository

/**
 * Пакетная выгрузка с учётом ограничений сети/зарядки (задаются в WorkRequest)
 * и gzip на стороне клиента.
 */
@HiltWorker
class SessionUploadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: EventRepository,
    private val uploadClient: SessionUploadClient,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionId = inputData.getString(KEY_SESSION_ID) ?: return Result.failure()
        val deviceToken = inputData.getString(KEY_DEVICE_TOKEN).orEmpty()
        val gzip = inputData.getBoolean(KEY_GZIP, true)
        return try {
            repository.enforceBudgets()
            val events = repository.listEvents(sessionId)
            uploadClient.uploadEvents(
                sessionId = sessionId,
                events = events,
                deviceToken = deviceToken,
                gzip = gzip,
            )
            Log.i(TAG, "Выгружено ${events.size} событий сессии $sessionId (gzip=$gzip)")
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
