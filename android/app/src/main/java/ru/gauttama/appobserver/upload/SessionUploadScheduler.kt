package ru.gauttama.appobserver.upload

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.gauttama.appobserver.config.ObserverSettingsStore
import ru.gauttama.appobserver.core.model.UploadConstraints
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Постановка выгрузки сессии в WorkManager.
 *
 * Unique work `upload-$sessionId` с [ExistingWorkPolicy.REPLACE]:
 * периодический flush и финальный Stop не блокируют друг друга (KEEP оставлял бы
 * только первый pending). Повторы при отсутствии сети — constraints + backoff worker.
 */
@Singleton
class SessionUploadScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsStore: ObserverSettingsStore,
    private val uploadConstraints: UploadConstraints,
) {
    fun enqueue(sessionId: String, reason: String = REASON_INCREMENTAL) {
        val upload = settingsStore.uploadConstraints(uploadConstraints)
        if (!upload.isServerConfigured) {
            Log.i(TAG, "Сервер/ключ не настроены — выгрузка не ставится ($reason, $sessionId)")
            return
        }
        val networkType = if (upload.requireWifiOnly) {
            NetworkType.UNMETERED
        } else {
            NetworkType.CONNECTED
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .setRequiresCharging(upload.requireCharging)
            .build()

        val request = OneTimeWorkRequestBuilder<SessionUploadWorker>()
            .setInputData(
                workDataOf(
                    SessionUploadWorker.KEY_SESSION_ID to sessionId,
                    SessionUploadWorker.KEY_DEVICE_TOKEN to upload.deviceApiKey,
                    SessionUploadWorker.KEY_GZIP to upload.gzip,
                ),
            )
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                upload.initialBackoffSeconds,
                TimeUnit.SECONDS,
            )
            .addTag(TAG_UPLOAD)
            .addTag(reason)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueWorkName(sessionId),
            ExistingWorkPolicy.REPLACE,
            request,
        )
        Log.i(TAG, "enqueue $reason → ${uniqueWorkName(sessionId)} (REPLACE)")
    }

    companion object {
        const val REASON_INCREMENTAL = "flush_incremental"
        const val REASON_FINAL = "flush_final"
        const val TAG_UPLOAD = "session_upload"
        private const val TAG = "SessionUploadScheduler"

        fun uniqueWorkName(sessionId: String): String = "upload-$sessionId"
    }
}
