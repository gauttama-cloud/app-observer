package ru.gauttama.appobserver.core.model

/**
 * Единая политика локальной маскировки ПДн (цифры, почты, телефоны, имена, карты, токены).
 *
 * По умолчанию маскировка **включена**. Отключение — только для отладки на устройстве:
 * - локальная запись может быть сырой;
 * - выгрузка на сервер при выключенной маске **запрещена** (серверный `payloadsMasked`
 *   не ослабляем).
 *
 * Состояние **persist** (SharedPreferences через ConsentStore): остаётся выключенным,
 * пока пользователь сам не включит тоггл обратно. Нет авто-возврата по таймеру и
 * нет сброса при старте сессии.
 */
object LocalMaskingPolicy {

    data class State(
        /** false = пользователь выключил маскировку (отладка). */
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

    /** Маскировка активна ровно когда [State.maskingEnabled]. Fail-closed при битом state. */
    fun isMaskingActive(state: State, nowMs: Long = 0L): Boolean {
        if (state.maskingEnabled) return true
        // Выключено пользователем — остаётся выкл независимо от времени.
        if (state.disabledAtMs != null) return false
        // Битый state (enabled=false без timestamp) → fail-closed: считаем маску вкл.
        return true
    }

    /** Выгрузка на сервер разрешена только пока маска активна. */
    fun canUpload(state: State, nowMs: Long = 0L): Boolean = isMaskingActive(state, nowMs)

    fun disable(nowMs: Long): State =
        State(maskingEnabled = false, disabledAtMs = nowMs)

    fun enable(): State = defaultState()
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

    fun isMaskingActive(nowMs: Long = System.currentTimeMillis()): Boolean =
        LocalMaskingPolicy.isMaskingActive(state, nowMs)

    fun canUpload(nowMs: Long = System.currentTimeMillis()): Boolean =
        LocalMaskingPolicy.canUpload(state, nowMs)

    fun setMaskingEnabled(enabled: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val next = if (enabled) {
            LocalMaskingPolicy.enable()
        } else {
            LocalMaskingPolicy.disable(nowMs)
        }
        apply(next, nowMs, reason = if (enabled) "user_enable" else "user_disable")
    }

    fun resetToDefault() {
        apply(LocalMaskingPolicy.defaultState(), System.currentTimeMillis(), reason = "reset")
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
