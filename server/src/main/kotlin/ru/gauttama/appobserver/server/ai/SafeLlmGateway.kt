package ru.gauttama.appobserver.server.ai

import org.slf4j.LoggerFactory
import ru.gauttama.appobserver.server.privacy.RawPiiDetector
import ru.gauttama.appobserver.server.privacy.ServerPiiMasker

/**
 * Единая точка вызова LLM: тумблер → маскирование → детектор сырого ПДн → бюджет → кэш → провайдер.
 * Когда тумблер выключен, никаких вызовов LLM не выполняется.
 */
class SafeLlmGateway(
    private val provider: LlmProvider,
    private val toggle: AiAnalysisToggle,
    private val budget: TokenBudget,
    private val cache: AnalysisCache = AnalysisCache(),
) {
    private val log = LoggerFactory.getLogger(SafeLlmGateway::class.java)

    val providerName: String get() = provider.name

    suspend fun complete(systemPrompt: String, userPrompt: String): LlmResponse {
        if (!toggle.isEnabled()) {
            throw LlmDisabledException("ИИ-анализ выключен (AI_ANALYSIS_ENABLED / админ-тумблер)")
        }

        val maskedSystem = ServerPiiMasker.maskText(systemPrompt).orEmpty()
        val maskedUser = ServerPiiMasker.maskText(userPrompt).orEmpty()

        val findings = RawPiiDetector.findRawPii(maskedSystem) + RawPiiDetector.findRawPii(maskedUser)
        if (findings.isNotEmpty()) {
            val types = findings.map { it.type.name }.distinct()
            // Логируем только типы находок, без значений
            log.warn("Запрос в LLM заблокирован: сырое ПДн types={}", types)
            throw RawPiiBlockedException(types)
        }

        val inputHash = AnalysisCache.hashInput(maskedSystem, maskedUser)
        cache.get(inputHash)?.let { cached ->
            log.info("LLM cache hit hash={}", inputHash.take(12))
            return cached
        }

        val estimated = ((maskedSystem.length + maskedUser.length) / 4)
            .coerceAtMost(budget.maxTokensPerRequest)
            .coerceAtLeast(64)
        if (!budget.tryReserve(estimated)) {
            throw LlmBudgetExceededException("Дневной бюджет LLM исчерпан")
        }

        val request = LlmRequest(
            systemPrompt = maskedSystem,
            userPrompt = maskedUser,
            maxTokens = budget.maxTokensPerRequest.coerceAtMost(2048),
        )
        return try {
            val response = provider.complete(request)
            budget.reconcile(estimated, response.totalTokens)
            cache.put(inputHash, response)
            response
        } catch (e: Exception) {
            budget.reconcile(estimated, 0)
            throw e
        }
    }
}
