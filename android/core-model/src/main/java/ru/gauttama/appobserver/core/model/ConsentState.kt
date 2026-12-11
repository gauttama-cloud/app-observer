package ru.gauttama.appobserver.core.model

/**
 * Явное информированное согласие. Без него коллекторы не пишут журнал.
 * MediaProjection, голос, voice_frustration и ИИ-анализ — отдельные opt-in, выключены по умолчанию.
 */
data class ConsentState(
    val journalConsentGranted: Boolean = false,
    val consentGrantedAtMs: Long? = null,
    val screenCaptureOptIn: Boolean = false,
    val voiceOptIn: Boolean = false,
    /**
     * On-device триггер голосового раздражения (мат). По умолчанию выкл.
     * Текст/аудио не сохраняются — только факт `voice_frustration`.
     */
    val voiceFrustrationOptIn: Boolean = false,
    /** Согласие на облачный ИИ-анализ статистики. По умолчанию выключено. */
    val aiAnalysisOptIn: Boolean = false,
    val privacyPolicyVersion: String = "2026-03-skeleton",
)
