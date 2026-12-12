package ru.gauttama.operatorbot.scenarios

import ru.gauttama.operatorbot.OperatorActionRecord
import ru.gauttama.operatorbot.OperatorBot
import ru.gauttama.operatorbot.safety.BotStoppedException

/**
 * Базовый набор: открыть MSK Field → пройти дни стрелками.
 * Только навигация; заказы/оплаты запрещены safety-gate.
 */
class NavigationSuite(
    private val bot: OperatorBot,
    private val daysForward: Int = 1,
) {
    fun run(): List<OperatorActionRecord> {
        try {
            OpenMskFieldScenario(bot).run()
            CalendarDayNavigationScenario(
                bot = bot,
                stepsForward = daysForward,
                stepsBackward = 0,
            ).run()
        } catch (_: BotStoppedException) {
            // Уже в журнале.
        }
        return bot.actions
    }
}
