package ru.gauttama.operatorbot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ru.gauttama.operatorbot.safety.BotStoppedException

class OperatorBotSafetyTest {

    private fun bot(driver: FakeDeviceDriver): OperatorBot {
        val clock = OperatorClock.sequence(1_000L, 10_000L)
        return OperatorBot(
            driver = driver,
            journal = ActionJournal(clock, sessionId = "sess-test"),
        )
    }

    @Test
    fun `does not tap forbidden purchase element`() {
        val driver = FakeDeviceDriver()
        driver.setScreen("Каталог", "Кнопка Купить")
        val bot = bot(driver)
        try {
            bot.safeTap(
                type = OperatorActionType.TAP_NAVIGATION,
                anchor = UiAnchor("buy", listOf("Купить"), 0.5f, 0.5f),
                elementTexts = listOf("Купить"),
            )
            fail("expected BotStoppedException")
        } catch (e: BotStoppedException) {
            assertTrue(e.reason.contains("deny_text"))
        }
        assertEquals(0, driver.tapCount())
        val stopped = bot.actions.filter { it.status == ActionStatus.STOPPED }
        assertTrue(stopped.isNotEmpty())
        assertTrue(stopped.any { it.stopReason?.contains("deny_text") == true })
    }

    @Test
    fun `stops on order screen and records SAFETY_STOP`() {
        val driver = FakeDeviceDriver()
        driver.setScreen("Оформление заказа", "Подтвердить заказ", "Оплатить")
        val bot = bot(driver)
        try {
            bot.tapNextDay()
            fail("expected stop")
        } catch (e: BotStoppedException) {
            assertTrue(e.reason.contains("order_screen") || e.reason.contains("deny_text"))
        }
        assertEquals(0, driver.tapCount())
        assertTrue(bot.actions.any { it.type == OperatorActionType.SAFETY_STOP })
        assertTrue(bot.actions.any { it.status == ActionStatus.STOPPED && it.stopReason != null })
    }

    @Test
    fun `calendar arrow tap allowed on duties screen`() {
        val driver = FakeDeviceDriver()
        driver.setScreen("Назначенные наряды", "Сегодня, 11 декабря", "<", ">")
        val bot = bot(driver)
        val record = bot.tapNextDay()
        assertEquals(ActionStatus.OK, record.status)
        assertEquals(1, driver.tapCount())
        assertEquals(0, driver.swipeCount())
    }
}
