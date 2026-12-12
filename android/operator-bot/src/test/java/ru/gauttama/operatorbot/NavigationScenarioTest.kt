package ru.gauttama.operatorbot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.gauttama.operatorbot.scenarios.CalendarDayNavigationScenario
import ru.gauttama.operatorbot.scenarios.NavigationSuite
import ru.gauttama.operatorbot.scenarios.OpenMskFieldScenario

class NavigationScenarioTest {

    private fun newBot(driver: FakeDeviceDriver): OperatorBot {
        val clock = OperatorClock.sequence(2_000L, 50_000L)
        return OperatorBot(driver, ActionJournal(clock, "sess-nav"))
    }

    @Test
    fun `open msk field launches target component`() {
        val driver = FakeDeviceDriver()
        driver.setScreen("Назначенные наряды", "Сегодня")
        val bot = newBot(driver)
        OpenMskFieldScenario(bot).run()
        assertEquals(1, driver.commands.count { it.kind == "launchApp" })
        val launch = driver.commands.first { it.kind == "launchApp" }
        assertEquals(MskFieldTargets.PACKAGE, launch.args["package"])
        assertEquals(MskFieldTargets.MAIN_ACTIVITY, launch.args["activity"])
        assertTrue(bot.actions.any { it.type == OperatorActionType.LAUNCH_APP && it.status == ActionStatus.OK })
    }

    @Test
    fun `calendar navigation uses arrow taps not timeline swipe`() {
        val driver = FakeDeviceDriver()
        driver.setScreen("Назначенные наряды", "Сегодня")
        val bot = newBot(driver)
        CalendarDayNavigationScenario(bot, stepsForward = 2, stepsBackward = 1).run()
        assertEquals(3, driver.tapCount())
        assertEquals(0, driver.swipeCount())
        // Y≈250 на 2400px ≈ 0.104 — наши якоря на ~0.28, не timeline.
        val ys = driver.commands.filter { it.kind == "tap" }.map { it.args["y"] as Int }
        assertTrue(ys.all { it > 500 })
    }

    @Test
    fun `navigation suite stops without taps when order screen appears`() {
        val driver = FakeDeviceDriver()
        driver.setScreen("Оформление заказа", "Подтвердить")
        val bot = newBot(driver)
        val actions = NavigationSuite(bot, daysForward = 2).run()
        assertEquals(0, driver.tapCount())
        assertTrue(actions.any { it.status == ActionStatus.STOPPED })
        assertTrue(actions.any { it.type == OperatorActionType.SAFETY_STOP })
        assertTrue(actions.any { it.stopReason != null })
    }
}
