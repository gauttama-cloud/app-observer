package ru.gauttama.appobserver.privacy

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.gauttama.appobserver.core.model.ConsentState
import ru.gauttama.appobserver.core.model.LocalMaskingGate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Локальное хранение согласия (SharedPreferences на каркасе).
 * Позже — DataStore + серверная фиксация версии политики.
 *
 * Также держит отладочный флаг «маскировка выкл» (не часть пользовательского согласия):
 * по умолчанию маска вкл; выбранное состояние **persist** до явного тоггла пользователя
 * (нет авто-возврата по таймеру и нет сброса при старте сессии).
 */
@Singleton
class ConsentStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    init {
        // Подтянуть сохранённый debug-флаг в процессный gate (между перезапусками приложения).
        syncMaskingGateFromPrefs(System.currentTimeMillis())
        LocalMaskingGate.onChanged = { state, active ->
            Log.w(
                TAG,
                "LocalMaskingGate changed: reason=${LocalMaskingGate.lastChangeReason} " +
                    "maskingEnabled=${state.maskingEnabled} active=$active " +
                    "disabledAtMs=${state.disabledAtMs}",
            )
        }
    }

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
        setMaskingDisabled(false)
    }

    /**
     * @return true если маскировка сейчас активна (persist-состояние пользователя).
     */
    fun isMaskingActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        syncMaskingGateFromPrefs(nowMs)
        return LocalMaskingGate.isMaskingActive(nowMs)
    }

    /** true = пользователь включил отладочный тоггл «отключить маскировку». */
    fun isMaskingDisableToggleOn(nowMs: Long = System.currentTimeMillis()): Boolean =
        !isMaskingActive(nowMs)

    fun setMaskingDisabled(disabled: Boolean, nowMs: Long = System.currentTimeMillis()) {
        if (disabled) {
            prefs.edit()
                .putBoolean(KEY_MASKING_DISABLED, true)
                .putLong(KEY_MASKING_DISABLED_AT, nowMs)
                .apply()
            LocalMaskingGate.setMaskingEnabled(false, nowMs)
            Log.w(TAG, "masking DISABLED for debug at=$nowMs (upload blocked until user re-enables)")
        } else {
            prefs.edit()
                .putBoolean(KEY_MASKING_DISABLED, false)
                .remove(KEY_MASKING_DISABLED_AT)
                .apply()
            LocalMaskingGate.setMaskingEnabled(true, nowMs)
            Log.i(TAG, "masking ENABLED")
        }
    }

    private fun syncMaskingGateFromPrefs(nowMs: Long) {
        val disabled = prefs.getBoolean(KEY_MASKING_DISABLED, false)
        if (!disabled) {
            if (!LocalMaskingGate.snapshot().maskingEnabled) {
                LocalMaskingGate.setMaskingEnabled(true, nowMs)
            }
            return
        }
        val at = prefs.getLong(KEY_MASKING_DISABLED_AT, -1L)
        val disabledAt = if (at > 0L) at else nowMs
        if (LocalMaskingGate.snapshot().maskingEnabled ||
            LocalMaskingGate.snapshot().disabledAtMs != disabledAt
        ) {
            LocalMaskingGate.setMaskingEnabled(false, disabledAt)
        }
    }

    companion object {
        private const val TAG = "ConsentStore"
        private const val PREFS = "consent"
        private const val KEY_JOURNAL = "journal_consent"
        private const val KEY_GRANTED_AT = "granted_at"
        private const val KEY_SCREEN = "screen_opt_in"
        private const val KEY_VOICE = "voice_opt_in"
        private const val KEY_VOICE_FRUSTRATION = "voice_frustration_opt_in"
        private const val KEY_AI_ANALYSIS = "ai_analysis_opt_in"
        private const val KEY_POLICY = "policy_version"
        private const val KEY_MASKING_DISABLED = "masking_disabled_debug"
        private const val KEY_MASKING_DISABLED_AT = "masking_disabled_at_ms"
    }
}
