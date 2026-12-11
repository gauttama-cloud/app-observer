package ru.gauttama.appobserver.server.ai

/**
 * Заменяемый провайдер облачного LLM.
 * Ключи API — только из переменных окружения, никогда из кода или конфига в репозитории.
 */
interface LlmProvider {
    val name: String

    /**
     * Отправляет уже замаскированный промпт. Вызывающий обязан
     * прогнать [ru.gauttama.appobserver.server.privacy.ServerPiiMasker]
     * и [ru.gauttama.appobserver.server.privacy.RawPiiDetector] до вызова.
     */
    suspend fun complete(request: LlmRequest): LlmResponse
}

data class LlmRequest(
    val systemPrompt: String,
    val userPrompt: String,
    val maxTokens: Int = 1024,
    val temperature: Double = 0.2,
)

data class LlmResponse(
    val content: String,
    val promptTokens: Int,
    val completionTokens: Int,
) {
    val totalTokens: Int get() = promptTokens + completionTokens
}

class LlmDisabledException(message: String) : RuntimeException(message)

class LlmBudgetExceededException(message: String) : RuntimeException(message)

class RawPiiBlockedException(
    val findingTypes: List<String>,
) : RuntimeException("Запрос в LLM заблокирован: обнаружено сырое ПДн (${findingTypes.joinToString()})")
