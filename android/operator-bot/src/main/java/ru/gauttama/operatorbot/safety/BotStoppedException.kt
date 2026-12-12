package ru.gauttama.operatorbot.safety

/**
 * Бот остановился без подтверждения заказа/оплаты.
 * [reason] попадает в журнал действий (протокол корреляции).
 */
class BotStoppedException(
    val reason: String,
    val actionId: String? = null,
) : Exception("OperatorBot stopped: $reason")
