package ru.gauttama.operatorbot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.gauttama.operatorbot.safety.SafetyPolicy
import ru.gauttama.operatorbot.safety.SafetyVerdict

class SafetyPolicyTest {

    @Test
    fun `allowlist includes only navigation types`() {
        assertTrue(SafetyPolicy.isActionTypeAllowed(OperatorActionType.LAUNCH_APP))
        assertTrue(SafetyPolicy.isActionTypeAllowed(OperatorActionType.TAP_CALENDAR_NEXT_DAY))
        assertTrue(SafetyPolicy.isActionTypeAllowed(OperatorActionType.SAFETY_STOP))
    }

    @Test
    fun `denylist catches purchase words`() {
        assertEquals("оплатить", SafetyPolicy.findDeniedFragment("Нажмите Оплатить"))
        assertEquals("купить", SafetyPolicy.findDeniedFragment("Купить сейчас"))
        assertEquals("подтвердить заказ", SafetyPolicy.findDeniedFragment("Подтвердить заказ"))
        assertNull(SafetyPolicy.findDeniedFragment("Назначенные наряды"))
        assertNull(SafetyPolicy.findDeniedFragment("Сегодня"))
    }

    @Test
    fun `order screen hints stop navigation taps`() {
        val verdict = SafetyPolicy.evaluateBeforeTap(
            actionType = OperatorActionType.TAP_CALENDAR_NEXT_DAY,
            elementTexts = listOf(">"),
            screenTexts = listOf("Оформление заказа", "Итого"),
        )
        assertTrue(verdict is SafetyVerdict.Stop)
        assertTrue((verdict as SafetyVerdict.Stop).reason.contains("order_screen"))
    }

    @Test
    fun `safe calendar screen allows arrow tap`() {
        val verdict = SafetyPolicy.evaluateBeforeTap(
            actionType = OperatorActionType.TAP_CALENDAR_NEXT_DAY,
            elementTexts = listOf(">"),
            screenTexts = listOf("Назначенные наряды", "Сегодня", "Период недоступности"),
        )
        assertEquals(SafetyVerdict.Allow, verdict)
    }
}
