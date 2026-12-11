package ru.gauttama.appobserver.core.model

/**
 * Логика доступности кнопок Старт/Стоп на экране сессии.
 * Кнопки не должны выглядеть «мёртвыми» без объяснения.
 */
object SessionControlsLogic {

    enum class StartBlockReason {
        NO_CONSENT,
        ALREADY_RECORDING,
        EMPTY_ALLOWLIST,
        ACCESSIBILITY_OFF,
    }

    enum class StartHintAction {
        /** Прокрутить/показать список приложений на том же экране. */
        FOCUS_APP_LIST,
        /** Открыть системные настройки Accessibility. */
        OPEN_ACCESSIBILITY,
        NONE,
    }

    data class Controls(
        val startEnabled: Boolean,
        val stopEnabled: Boolean,
        val startBlockReason: StartBlockReason?,
        val startHintMessage: String?,
        val startHintAction: StartHintAction,
        val startHintActionLabel: String?,
    )

    fun compute(
        consentGranted: Boolean,
        isRecording: Boolean,
        allowlistEmpty: Boolean,
        accessibilityEnabled: Boolean,
    ): Controls {
        val stopEnabled = isRecording

        if (!consentGranted) {
            return Controls(
                startEnabled = false,
                stopEnabled = stopEnabled,
                startBlockReason = StartBlockReason.NO_CONSENT,
                startHintMessage = "Сначала примите согласие на сбор событий.",
                startHintAction = StartHintAction.NONE,
                startHintActionLabel = null,
            )
        }
        if (isRecording) {
            return Controls(
                startEnabled = false,
                stopEnabled = true,
                startBlockReason = StartBlockReason.ALREADY_RECORDING,
                startHintMessage = "Сессия уже идёт — нажмите «Стоп», чтобы завершить.",
                startHintAction = StartHintAction.NONE,
                startHintActionLabel = null,
            )
        }
        if (allowlistEmpty) {
            return Controls(
                startEnabled = false,
                stopEnabled = false,
                startBlockReason = StartBlockReason.EMPTY_ALLOWLIST,
                startHintMessage = "Старт недоступен: не выбрано ни одного приложения. " +
                    "Включите переключатели в списке ниже.",
                startHintAction = StartHintAction.FOCUS_APP_LIST,
                startHintActionLabel = "К списку приложений",
            )
        }
        if (!accessibilityEnabled) {
            return Controls(
                startEnabled = false,
                stopEnabled = false,
                startBlockReason = StartBlockReason.ACCESSIBILITY_OFF,
                startHintMessage = "Старт недоступен: служба Accessibility выключена. " +
                    "Включите app-observer в специальных возможностях " +
                    "(на Realme сначала «Разрешить ограниченные настройки»).",
                startHintAction = StartHintAction.OPEN_ACCESSIBILITY,
                startHintActionLabel = "Открыть спец. возможности",
            )
        }
        return Controls(
            startEnabled = true,
            stopEnabled = false,
            startBlockReason = null,
            startHintMessage = null,
            startHintAction = StartHintAction.NONE,
            startHintActionLabel = null,
        )
    }
}
