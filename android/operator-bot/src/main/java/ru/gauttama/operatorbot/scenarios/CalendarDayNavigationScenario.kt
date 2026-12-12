package ru.gauttama.operatorbot.scenarios

import ru.gauttama.operatorbot.OperatorActionRecord
import ru.gauttama.operatorbot.OperatorBot
import ru.gauttama.operatorbot.safety.BotStoppedException

/**
 * Переход по дням календаря **стрелками** `<` / `>`.
 *
 * Не использует горизонтальный swipe по Y≈250: на Маше такой жест день не меняет
 * (попадает в timeline часов). См. internal/masha-calendar-swipe-diagnosis.md.
 *
 * При появлении экрана заказа/оплаты — немедленная остановка без подтверждения.
 */
class CalendarDayNavigationScenario(
    private val bot: OperatorBot,
    private val stepsForward: Int = 1,
    private val stepsBackward: Int = 0,
) {
    fun run(): List<OperatorActionRecord> {
        try {
            bot.assertScreenSafeOrStop()
            repeat(stepsForward) {
                bot.assertScreenSafeOrStop()
                bot.tapNextDay()
            }
            repeat(stepsBackward) {
                bot.assertScreenSafeOrStop()
                bot.tapPrevDay()
            }
        } catch (_: BotStoppedException) {
            return bot.actions
        }
        return bot.actions
    }
}
