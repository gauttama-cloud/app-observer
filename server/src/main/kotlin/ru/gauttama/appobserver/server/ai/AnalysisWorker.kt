package ru.gauttama.appobserver.server.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory

/**
 * Фоновая задача батч-анализа opt-in сессий.
 * Интервал: `AI_ANALYSIS_POLL_MS` (по умолчанию 60_000). Не вызывает LLM, если тумблер выключен.
 */
class AnalysisWorker(
    private val service: AnalysisService,
    private val toggle: AiAnalysisToggle,
    private val pollMs: Long = System.getenv("AI_ANALYSIS_POLL_MS")?.toLongOrNull() ?: 60_000L,
) {
    private val log = LoggerFactory.getLogger(AnalysisWorker::class.java)
    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        if (job != null) return
        job = scope.launch(Dispatchers.Default) {
            log.info("AnalysisWorker запущен, pollMs={}", pollMs)
            while (isActive) {
                try {
                    if (toggle.isEnabled()) {
                        val n = service.processPendingBatch()
                        if (n > 0) log.info("AnalysisWorker обработал {} сессий", n)
                    }
                } catch (e: Exception) {
                    log.warn("AnalysisWorker: {}", e.message)
                }
                delay(pollMs)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
