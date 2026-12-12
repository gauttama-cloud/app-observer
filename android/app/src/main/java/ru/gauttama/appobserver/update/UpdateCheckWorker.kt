package ru.gauttama.appobserver.update

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import ru.gauttama.appobserver.BuildConfig
import ru.gauttama.appobserver.core.model.UpdateCheckPolicy
import java.util.concurrent.TimeUnit

/**
 * Фоновая тихая проверка обновлений. Без notification / диалогов.
 */
@HiltWorker
class UpdateCheckWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val client: UpdateCheckClient,
    private val statusStore: UpdateStatusStore,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dto = client.check(BuildConfig.VERSION_CODE) ?: return Result.success()
        statusStore.record(dto)
        val available = UpdateCheckPolicy.isUpdateAvailable(
            currentVersionCode = BuildConfig.VERSION_CODE,
            latestVersionCode = dto.latestVersionCode,
        ) && dto.updateAvailable
        if (available) {
            Log.i(TAG, "Update available: ${dto.latestVersionName} (${dto.latestVersionCode})")
        }
        return Result.success()
    }

    companion object {
        private const val TAG = "UpdateCheck"
        private const val UNIQUE = "observer_update_check"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
