package ru.gauttama.appobserver

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import ru.gauttama.appobserver.update.UpdateCheckWorker
import javax.inject.Inject

@HiltAndroidApp
class ObserverApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Тихая периодическая проверка обновлений (без UI).
        UpdateCheckWorker.schedule(this)
    }
}
