package ru.gauttama.operatorbot.safety

import ru.gauttama.operatorbot.OperatorActionType

/**
 * Жёсткий защитный слой: бот не оформляет заказы, не платит и не подтверждает покупки.
 * Только навигация (открытие приложения, дни календаря, просмотр экранов).
 */
object SafetyPolicy {

    /** Разрешённые типы действий (allowlist). */
    val ALLOWED_ACTION_TYPES: Set<OperatorActionType> = setOf(
        OperatorActionType.LAUNCH_APP,
        OperatorActionType.TAP_CALENDAR_PREV_DAY,
        OperatorActionType.TAP_CALENDAR_NEXT_DAY,
        OperatorActionType.TAP_NAVIGATION,
        OperatorActionType.WAIT,
        OperatorActionType.SAFETY_STOP,
    )

    /**
     * Запрещённые подстроки в тексте экрана / элемента (регистр игнорируется).
     * При совпадении — немедленная остановка без тапа.
     */
    val DENY_TEXT_FRAGMENTS: List<String> = listOf(
        "оформить заказ",
        "подтвердить заказ",
        "подтвердить покупк",
        "оплатить заказ",
        "перейти к оплате",
        "оформить",
        "оплатить",
        "оплата",
        "купить",
        "покупк",
        "заказ",
        "корзин",
        "checkout",
        "purchase",
        "payment",
        "pay now",
        "buy now",
        "confirm order",
        "place order",
    )

    /** Экраны/контексты, на которых бот обязан остановиться. */
    val ORDER_SCREEN_HINTS: List<String> = listOf(
        "оформление заказа",
        "подтверждение заказа",
        "экран оплаты",
        "оплата заказа",
        "корзина",
        "checkout",
        "payment",
    )

    fun isActionTypeAllowed(type: OperatorActionType): Boolean =
        type in ALLOWED_ACTION_TYPES

    fun findDeniedFragment(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val normalized = text.lowercase()
        return DENY_TEXT_FRAGMENTS.firstOrNull { fragment ->
            fragment.lowercase() in normalized
        }
    }

    fun findOrderScreenHint(texts: List<String>): String? {
        val joined = texts.joinToString("\n").lowercase()
        return ORDER_SCREEN_HINTS.firstOrNull { hint ->
            hint.lowercase() in joined
        }
    }

    /**
     * Проверка перед тапом: тип действия + тексты элемента + контекст экрана.
     * @return null если безопасно; иначе причина остановки.
     */
    fun evaluateBeforeTap(
        actionType: OperatorActionType,
        elementTexts: List<String>,
        screenTexts: List<String>,
    ): SafetyVerdict {
        if (!isActionTypeAllowed(actionType)) {
            return SafetyVerdict.Stop("action_type_not_allowed:${actionType.name}")
        }
        if (actionType == OperatorActionType.SAFETY_STOP ||
            actionType == OperatorActionType.WAIT ||
            actionType == OperatorActionType.LAUNCH_APP
        ) {
            return SafetyVerdict.Allow
        }
        findOrderScreenHint(screenTexts)?.let { hint ->
            return SafetyVerdict.Stop("order_screen:$hint")
        }
        for (text in elementTexts + screenTexts) {
            findDeniedFragment(text)?.let { fragment ->
                return SafetyVerdict.Stop("deny_text:$fragment")
            }
        }
        return SafetyVerdict.Allow
    }
}

sealed class SafetyVerdict {
    data object Allow : SafetyVerdict()
    data class Stop(val reason: String) : SafetyVerdict()
}
