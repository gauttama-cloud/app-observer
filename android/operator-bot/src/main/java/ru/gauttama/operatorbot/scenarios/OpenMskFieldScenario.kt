package ru.gauttama.operatorbot.scenarios

import ru.gauttama.operatorbot.OperatorActionRecord
import ru.gauttama.operatorbot.OperatorBot
import ru.gauttama.operatorbot.safety.BotStoppedException

/** Сценарий: открыть MSK Field и убедиться, что экран не заказ/оплата. */
class OpenMskFieldScenario(
    private val bot: OperatorBot,
) {
    fun run(): List<OperatorActionRecord> {
        bot.launchMskField()
        try {
            bot.assertScreenSafeOrStop()
        } catch (e: BotStoppedException) {
            return bot.actions
        }
        return bot.actions
    }
}
