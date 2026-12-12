package ru.gauttama.appobserver.core.model

/**
 * Единая политика локальной маскировки ПДн (цифры, почты, телефоны, имена, карты, токены).
 *
 * По умолчанию маскировка **включена**. Отключение — только для отладки на устройстве:
 * - локальная запись может быть сырой;
 * - выгрузка на сервер при выключенной маске **запрещена** (серверный `payloadsMasked`
 *   не ослабляем).
 *
 * Авто-возврат: через [AUTO_REENABLE_MS] и при старте новой сессии.
 */
object LocalMaskingPolicy {

    /** Таймаут авто-возврата маскировки после ручного отключения (отладка). */
    const val AUTO_REENABLE_MS: Long = 30L * 60L * 1000L

    data class State(
        /** false = пользователь временно выключил маскировку. */
        val maskingEnabled: Boolean = true,
        /** Когда выключили (wall-clock UTC ms); null если маска включена. */
        val disabledAtMs: Long? = null,
    ) {
        init {
            if (maskingEnabled) {
                require(disabledAtMs == null) { "disabledAtMs must be null when masking enabled" }
            } else {
                require(disabledAtMs != null) { "disabledAtMs required when masking disabled" }
            }
        }
    }

    fun defaultState(): State = State(maskingEnabled = true, disabledAtMs = null)

    /** Маскировка активна сейчас (с учётом таймаута). Fail-closed при битом state. */
    fun isMaskingActive(state: State, nowMs: Long): Boolean {
        if (state.maskingEnabled) return true
        val disabledAt = state.disabledAtMs ?: return true
        if (nowMs < disabledAt) return true
        return nowMs - disabledAt >= AUTO_REENABLE_MS
    }

    /** Выгрузка на сервер разрешена только пока маска активна. */
    fun canUpload(state: State, nowMs: Long): Boolean = isMaskingActive(state, nowMs)

    fun disable(nowMs: Long): State =
        State(maskingEnabled = false, disabledAtMs = nowMs)

    fun enable(): State = defaultState()

    /** Старт новой сессии всегда возвращает маскировку. */
    fun onSessionStart(state: State): State =
        if (state.maskingEnabled) state else enable()

    /**
     * Если таймаут истёк — вернуть включённую маску.
     * Иначе оставить state без изменений.
     */
    fun tick(state: State, nowMs: Long): State {
        if (state.maskingEnabled) return state
        return if (isMaskingActive(state, nowMs)) enable() else state
    }

    fun remainingDisabledMs(state: State, nowMs: Long): Long {
        if (state.maskingEnabled) return 0L
        val disabledAt = state.disabledAtMs ?: return 0L
        val elapsed = (nowMs - disabledAt).coerceAtLeast(0L)
        return (AUTO_REENABLE_MS - elapsed).coerceAtLeast(0L)
    }
}

/**
 * Процессный холдер политики (без Android SDK).
 * UI / ConsentStore синхронизируют сюда; коллекторы и upload читают отсюда.
 */
object LocalMaskingGate {
    @Volatile
    private var state: LocalMaskingPolicy.State = LocalMaskingPolicy.defaultState()

    @Volatile
    var onChanged: ((LocalMaskingPolicy.State, Boolean /* maskingActive */) -> Unit)? = null

    fun snapshot(): LocalMaskingPolicy.State = state

    fun isMaskingActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        val next = LocalMaskingPolicy.tick(state, nowMs)
        if (next != state) {
            apply(next, nowMs, reason = "auto_reenable_timeout")
        }
        return LocalMaskingPolicy.isMaskingActive(state, nowMs)
    }

    fun canUpload(nowMs: Long = System.currentTimeMillis()): Boolean =
        LocalMaskingPolicy.canUpload(snapshotAfterTick(nowMs), nowMs)

    fun setMaskingEnabled(enabled: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val next = if (enabled) {
            LocalMaskingPolicy.enable()
        } else {
            LocalMaskingPolicy.disable(nowMs)
        }
        apply(next, nowMs, reason = if (enabled) "user_enable" else "user_disable")
    }

    fun onSessionStart(nowMs: Long = System.currentTimeMillis()) {
        val next = LocalMaskingPolicy.onSessionStart(state)
        if (next != state) {
            apply(next, nowMs, reason = "session_start")
        } else {
            // Даже если уже включено — tick на всякий случай.
            snapshotAfterTick(nowMs)
        }
    }

    fun resetToDefault() {
        apply(LocalMaskingPolicy.defaultState(), System.currentTimeMillis(), reason = "reset")
    }

    private fun snapshotAfterTick(nowMs: Long): LocalMaskingPolicy.State {
        val next = LocalMaskingPolicy.tick(state, nowMs)
        if (next != state) {
            apply(next, nowMs, reason = "auto_reenable_timeout")
        }
        return state
    }

    /** Последняя причина смены (для локального лога UI/сервиса). */
    @Volatile
    var lastChangeReason: String? = null
        private set

    private fun apply(next: LocalMaskingPolicy.State, nowMs: Long, reason: String) {
        val prev = state
        state = next
        val active = LocalMaskingPolicy.isMaskingActive(next, nowMs)
        if (prev != next) {
            lastChangeReason = reason
            onChanged?.invoke(next, active)
        }
    }
}
