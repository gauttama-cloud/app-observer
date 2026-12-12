package ru.gauttama.appobserver.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import ru.gauttama.appobserver.collector.screen.MediaProjectionStub
import ru.gauttama.appobserver.collector.voice.VoiceCommentCollector
import ru.gauttama.appobserver.collector.voice.VoiceFrustrationMonitor
import ru.gauttama.appobserver.config.ObserverSettingsStore
import ru.gauttama.appobserver.core.model.BufferBudgets
import ru.gauttama.appobserver.core.model.UploadConstraints
import ru.gauttama.appobserver.core.storage.AllowlistRepository
import ru.gauttama.appobserver.core.storage.EventRepository
import ru.gauttama.appobserver.core.storage.ObserverDatabase
import ru.gauttama.appobserver.upload.SessionUploadClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ObserverDatabase =
        ObserverDatabase.create(context)

    @Provides
    @Singleton
    fun provideBufferBudgets(): BufferBudgets = BufferBudgets()

    /**
     * Базовая политика сети/пачек. URL и ключ подставляются из [ObserverSettingsStore]
     * в момент выгрузки (не замораживаются при старте процесса).
     */
    @Provides
    @Singleton
    fun provideUploadConstraints(): UploadConstraints = UploadConstraints(
        requireWifiOnly = false,
        allowMobile = true,
        preferWifi = true,
        // Выгрузка всех логов (сессии/события/метрики) не ждёт зарядку — WorkManager + retries.
        requireCharging = false,
        gzip = true,
        dailyMobileBudgetMb = 50,
        // Near-realtime: таймер в FGS + порог событий; Stop — финальный flush.
        flushIntervalSeconds = 10,
        flushEventThreshold = 25,
    )

    @Provides
    @Singleton
    fun provideEventRepository(
        db: ObserverDatabase,
        budgets: BufferBudgets,
    ): EventRepository = EventRepository(db.eventDao(), db.sessionDao(), budgets)

    @Provides
    @Singleton
    fun provideAllowlistRepository(db: ObserverDatabase): AllowlistRepository =
        AllowlistRepository(db.allowlistDao())

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    @Provides
    @Singleton
    fun provideHttpClient(json: Json): HttpClient = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
    }

    @Provides
    @Singleton
    fun provideUploadClient(
        httpClient: HttpClient,
        json: Json,
        settingsStore: ObserverSettingsStore,
    ): SessionUploadClient =
        SessionUploadClient(
            httpClient = httpClient,
            json = json,
            baseUrl = settingsStore.serverBaseUrl(),
        )

    @Provides
    @Singleton
    fun provideVoiceCollector(@ApplicationContext context: Context): VoiceCommentCollector =
        VoiceCommentCollector(context)

    @Provides
    @Singleton
    fun provideVoiceFrustrationMonitor(
        @ApplicationContext context: Context,
    ): VoiceFrustrationMonitor = VoiceFrustrationMonitor(context)

    @Provides
    @Singleton
    fun provideMediaProjectionStub(@ApplicationContext context: Context): MediaProjectionStub =
        MediaProjectionStub(context)
}
