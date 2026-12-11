package ru.gauttama.appobserver.core.model

/**
 * Явное информированное согласие. Без него коллекторы не пишут журнал.
 * MediaProjection и голос — отдельные opt-in, выключены по умолчанию.
 */
data class ConsentState(
    val journalConsentGranted: Boolean = false,
    val consentGrantedAtMs: Long? = null,
    val screenCaptureOptIn: Boolean = false,
    val voiceOptIn: Boolean = false,
    val privacyPolicyVersion: String = "2026-03-skeleton",
)
