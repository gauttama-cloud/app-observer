package ru.gauttama.appobserver.server.ai

/**
 * Мок для тестов и локальной разработки без сетевых вызовов.
 */
class MockLlmProvider(
    private val cannedContent: String = DEFAULT_CONTENT,
) : LlmProvider {

    override val name: String = "mock"

    var callCount: Int = 0
        private set

    var lastRequest: LlmRequest? = null
        private set

    override suspend fun complete(request: LlmRequest): LlmResponse {
        callCount++
        lastRequest = request
        val promptTokens = (request.systemPrompt.length + request.userPrompt.length) / 4
        return LlmResponse(
            content = cannedContent,
            promptTokens = promptTokens.coerceAtLeast(1),
            completionTokens = cannedContent.length / 4 + 1,
        )
    }

    companion object {
        const val DEFAULT_CONTENT =
            """{"summary":"Сессия проанализирована (мок).","causes":["вероятная задержка UI"],"recommendations":["проверить экран с отсевом"]}"""
    }
}
