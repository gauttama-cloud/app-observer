package ru.gauttama.operatorbot

import ru.gauttama.operatorbot.safety.BotStoppedException
import ru.gauttama.operatorbot.safety.SafetyPolicy
import ru.gauttama.operatorbot.safety.SafetyVerdict

/**
 * Робот-эмулятор пользователя. Управляющий код только здесь (не в App Observer).
 *
 * Перед каждым тапом — [SafetyPolicy]: при экране заказа/оплаты/запрещённом тексте
 * бот немедленно останавливается, ничего не подтверждая.
 */
class OperatorBot(
    private val driver: DeviceDriver,
    private val journal: ActionJournal,
) {
    val actions: List<OperatorActionRecord> get() = journal.snapshot()

    fun launchMskField(): OperatorActionRecord {
        val open = journal.begin(
            type = OperatorActionType.LAUNCH_APP,
            targetPackage = MskFieldTargets.PACKAGE,
            detail = MskFieldTargets.COMPONENT,
        )
        return try {
            driver.launchApp(MskFieldTargets.PACKAGE, MskFieldTargets.MAIN_ACTIVITY)
            journal.commit(open)
        } catch (t: Throwable) {
            journal.commit(open, ActionStatus.FAILED, stopReason = t.message)
            throw t
        }
    }

    /**
     * Тап по якорю с предварительной safety-проверкой.
     * @throws BotStoppedException если экран/элемент в denylist.
     */
    fun safeTap(
        type: OperatorActionType,
        anchor: UiAnchor,
        elementTexts: List<String> = anchor.labels,
    ): OperatorActionRecord {
        val open = journal.begin(
            type = type,
            targetPackage = driver.currentPackage(),
            detail = anchor.id,
        )
        val screen = driver.visibleTexts()
        when (val verdict = SafetyPolicy.evaluateBeforeTap(type, elementTexts, screen)) {
            is SafetyVerdict.Allow -> {
                val (x, y) = driver.screenSize().point(anchor.normalizedX, anchor.normalizedY)
                driver.tap(x, y)
                return journal.commit(open)
            }
            is SafetyVerdict.Stop -> {
                val stopOpen = journal.begin(
                    type = OperatorActionType.SAFETY_STOP,
                    targetPackage = driver.currentPackage(),
                    detail = verdict.reason,
                )
                // Не тапаем. Фиксируем остановку в протоколе.
                journal.commit(
                    open,
                    status = ActionStatus.STOPPED,
                    stopReason = verdict.reason,
                )
                journal.commit(
                    stopOpen,
                    status = ActionStatus.STOPPED,
                    stopReason = verdict.reason,
                )
                throw BotStoppedException(verdict.reason, actionId = open.actionId)
            }
        }
    }

    fun tapPrevDay(): OperatorActionRecord =
        safeTap(OperatorActionType.TAP_CALENDAR_PREV_DAY, MskFieldTargets.PREV_DAY_ARROW)

    fun tapNextDay(): OperatorActionRecord =
        safeTap(OperatorActionType.TAP_CALENDAR_NEXT_DAY, MskFieldTargets.NEXT_DAY_ARROW)

    /** Явная проверка экрана без тапа (сценарий может вызвать до шага). */
    fun assertScreenSafeOrStop() {
        val hint = SafetyPolicy.findOrderScreenHint(driver.visibleTexts())
        if (hint != null) {
            val open = journal.begin(
                type = OperatorActionType.SAFETY_STOP,
                targetPackage = driver.currentPackage(),
                detail = "order_screen:$hint",
            )
            journal.commit(open, ActionStatus.STOPPED, stopReason = "order_screen:$hint")
            throw BotStoppedException("order_screen:$hint", actionId = open.actionId)
        }
        for (text in driver.visibleTexts()) {
            val denied = SafetyPolicy.findDeniedFragment(text)
            if (denied != null) {
                val reason = "deny_text:$denied"
                val open = journal.begin(
                    type = OperatorActionType.SAFETY_STOP,
                    targetPackage = driver.currentPackage(),
                    detail = reason,
                )
                journal.commit(open, ActionStatus.STOPPED, stopReason = reason)
                throw BotStoppedException(reason, actionId = open.actionId)
            }
        }
    }
}
