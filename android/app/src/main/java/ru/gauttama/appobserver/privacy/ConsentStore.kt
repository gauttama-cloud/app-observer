package ru.gauttama.appobserver.privacy

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.gauttama.appobserver.core.model.ConsentState
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Локальное хранение согласия (SharedPreferences на каркасе).
 * Позже — DataStore + серверная фиксация версии политики.
 */
@Singleton
class ConsentStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun read(): ConsentState = ConsentState(
        journalConsentGranted = prefs.getBoolean(KEY_JOURNAL, false),
        consentGrantedAtMs = prefs.getLong(KEY_GRANTED_AT, -1L).takeIf { it > 0 },
        screenCaptureOptIn = prefs.getBoolean(KEY_SCREEN, false),
        voiceOptIn = prefs.getBoolean(KEY_VOICE, false),
        voiceFrustrationOptIn = prefs.getBoolean(KEY_VOICE_FRUSTRATION, false),
        aiAnalysisOptIn = prefs.getBoolean(KEY_AI_ANALYSIS, false),
        privacyPolicyVersion = prefs.getString(KEY_POLICY, ConsentState().privacyPolicyVersion)
            ?: ConsentState().privacyPolicyVersion,
    )

    fun grantJournalConsent(policyVersion: String = ConsentState().privacyPolicyVersion) {
        prefs.edit()
            .putBoolean(KEY_JOURNAL, true)
            .putLong(KEY_GRANTED_AT, System.currentTimeMillis())
            .putString(KEY_POLICY, policyVersion)
            .apply()
    }

    fun setScreenCaptureOptIn(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SCREEN, enabled).apply()
    }

    fun setVoiceOptIn(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VOICE, enabled).apply()
    }

    fun setVoiceFrustrationOptIn(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VOICE_FRUSTRATION, enabled).apply()
    }

    fun setAiAnalysisOptIn(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AI_ANALYSIS, enabled).apply()
    }

    fun revokeAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS = "consent"
        private const val KEY_JOURNAL = "journal_consent"
        private const val KEY_GRANTED_AT = "granted_at"
        private const val KEY_SCREEN = "screen_opt_in"
        private const val KEY_VOICE = "voice_opt_in"
        private const val KEY_VOICE_FRUSTRATION = "voice_frustration_opt_in"
        private const val KEY_AI_ANALYSIS = "ai_analysis_opt_in"
        private const val KEY_POLICY = "policy_version"
    }
}
