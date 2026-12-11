package ru.gauttama.appobserver.server.ai

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Лимиты токенов и дневной бюджет вызовов LLM.
 *
 * Env:
 * - `AI_MAX_TOKENS_PER_REQUEST` (default 4096)
 * - `AI_DAILY_TOKEN_BUDGET` (default 200000)
 * - `AI_DAILY_REQUEST_BUDGET` (default 200)
 */
class TokenBudget(
    val maxTokensPerRequest: Int = envInt("AI_MAX_TOKENS_PER_REQUEST", 4096),
    val dailyTokenBudget: Int = envInt("AI_DAILY_TOKEN_BUDGET", 200_000),
    val dailyRequestBudget: Int = envInt("AI_DAILY_REQUEST_BUDGET", 200),
) {
    private val day = AtomicReference(utcDay())
    private val usedTokens = AtomicInteger(0)
    private val usedRequests = AtomicInteger(0)
    private val totalSpentTokens = AtomicLong(0)

    @Synchronized
    fun tryReserve(estimatedTokens: Int): Boolean {
        rollDayIfNeeded()
        if (usedRequests.get() >= dailyRequestBudget) return false
        if (usedTokens.get() + estimatedTokens > dailyTokenBudget) return false
        usedRequests.incrementAndGet()
        usedTokens.addAndGet(estimatedTokens)
        return true
    }

    @Synchronized
    fun reconcile(estimated: Int, actual: Int) {
        rollDayIfNeeded()
        val delta = actual - estimated
        if (delta != 0) {
            usedTokens.addAndGet(delta)
        }
        totalSpentTokens.addAndGet(actual.toLong())
    }

    fun snapshot(): BudgetSnapshot {
        rollDayIfNeeded()
        return BudgetSnapshot(
            day = day.get(),
            usedTokens = usedTokens.get(),
            usedRequests = usedRequests.get(),
            dailyTokenBudget = dailyTokenBudget,
            dailyRequestBudget = dailyRequestBudget,
            maxTokensPerRequest = maxTokensPerRequest,
            totalSpentTokens = totalSpentTokens.get(),
        )
    }

    private fun rollDayIfNeeded() {
        val today = utcDay()
        if (day.get() != today) {
            day.set(today)
            usedTokens.set(0)
            usedRequests.set(0)
        }
    }

    @Serializable
    data class BudgetSnapshot(
        val day: String,
        val usedTokens: Int,
        val usedRequests: Int,
        val dailyTokenBudget: Int,
        val dailyRequestBudget: Int,
        val maxTokensPerRequest: Int,
        val totalSpentTokens: Long,
    )

    companion object {
        private fun utcDay(): String =
            LocalDate.now(ZoneOffset.UTC).toString()

        private fun envInt(name: String, default: Int): Int =
            System.getenv(name)?.toIntOrNull() ?: default
    }
}
