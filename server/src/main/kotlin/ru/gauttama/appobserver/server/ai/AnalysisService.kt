package ru.gauttama.appobserver.server.ai

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import ru.gauttama.appobserver.server.db.AnalysisRepository
import ru.gauttama.appobserver.server.db.SessionRepository
import ru.gauttama.appobserver.server.models.AnalysisResultDto
import ru.gauttama.appobserver.server.privacy.ServerPiiMasker
import java.util.UUID

/**
 * Фоновый / по запросу анализ: резюме сессии, вероятные причины,
 * отчёт по приложению за период с рекомендациями.
 *
 * Данные пользователя с `ai_analysis_opt_in=false` в ИИ не отправляются.
 */
class AnalysisService(
    private val gateway: SafeLlmGateway,
    private val toggle: AiAnalysisToggle,
    private val json: Json = Json { encodeDefaults = true; ignoreUnknownKeys = true },
    private val batchSize: Int = System.getenv("AI_ANALYSIS_BATCH_SIZE")?.toIntOrNull() ?: 5,
) {
    private val log = LoggerFactory.getLogger(AnalysisService::class.java)

    suspend fun analyzeSession(sessionId: String, force: Boolean = false): AnalysisResultDto {
        if (!force) {
            AnalysisRepository.findLatestForSession(sessionId)?.let { return it }
        }

        val detail = SessionRepository.getSession(sessionId)
        if (!detail.session.aiAnalysisOptIn) {
            log.info("Пропуск ИИ для сессии {}: ai_analysis_opt_in=false", sessionId)
            return persistBlocked(
                kind = "SESSION",
                sessionId = sessionId,
                targetPackage = detail.session.targetPackage,
                statsJson = "{}",
                status = "DISABLED",
                message = "Пользователь не дал согласие на ИИ-анализ (ai_analysis_opt_in=false)",
            )
        }

        if (!toggle.isEnabled()) {
            return persistBlocked(
                kind = "SESSION",
                sessionId = sessionId,
                targetPackage = detail.session.targetPackage,
                statsJson = "{}",
                status = "DISABLED",
                message = "Глобальный тумблер ИИ-анализа выключен",
            )
        }

        val stats = SessionAggregator.aggregateSession(sessionId)
        val statsJson = json.encodeToString(stats)
        // Повторное маскирование агрегатов (цифры длительности и т.п. уже числа в JSON —
        // в промпт уходит текстовое резюме без сырых payload)
        val maskedStats = ServerPiiMasker.maskText(statsJson).orEmpty()

        val system = SYSTEM_SESSION
        val user = buildString {
            appendLine("Агрегированная статистика сессии (уже замаскирована):")
            appendLine(maskedStats)
            appendLine()
            appendLine("Типы событий (без payload):")
            detail.events
                .groupingBy { it.type }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(40)
                .forEach { (type, count) -> appendLine("- $type: $count") }
        }

        return invokeAndStore(
            kind = "SESSION",
            sessionId = sessionId,
            targetPackage = detail.session.targetPackage,
            fromMs = null,
            toMs = null,
            statsJson = maskedStats,
            system = system,
            user = user,
        )
    }

    suspend fun analyzePackageReport(
        targetPackage: String,
        fromMs: Long,
        toMs: Long,
        force: Boolean = false,
    ): AnalysisResultDto {
        if (!force) {
            AnalysisRepository.findLatestPackageReport(targetPackage, fromMs, toMs)?.let { return it }
        }

        if (!toggle.isEnabled()) {
            return persistBlocked(
                kind = "PACKAGE_REPORT",
                sessionId = null,
                targetPackage = targetPackage,
                fromMs = fromMs,
                toMs = toMs,
                statsJson = "{}",
                status = "DISABLED",
                message = "Глобальный тумблер ИИ-анализа выключен",
            )
        }

        val stats = SessionAggregator.aggregatePackage(
            targetPackage = targetPackage,
            fromMs = fromMs,
            toMs = toMs,
            onlyOptIn = true,
        )
        val statsJson = ServerPiiMasker.maskText(json.encodeToString(stats)).orEmpty()

        val system = SYSTEM_REPORT
        val user = buildString {
            appendLine("Отчёт по пакету за период (только сессии с ai_analysis_opt_in=true):")
            appendLine(statsJson)
        }

        return invokeAndStore(
            kind = "PACKAGE_REPORT",
            sessionId = null,
            targetPackage = targetPackage,
            fromMs = fromMs,
            toMs = toMs,
            statsJson = statsJson,
            system = system,
            user = user,
        )
    }

    /**
     * Батчинг: обрабатывает до [batchSize] ожидающих opt-in сессий без готового анализа.
     */
    suspend fun processPendingBatch(): Int {
        if (!toggle.isEnabled()) return 0
        val ids = SessionAggregator.listOptInSessionIdsPendingAnalysis(limit = batchSize * 3)
        var done = 0
        for (id in ids) {
            if (done >= batchSize) break
            if (AnalysisRepository.findLatestForSession(id) != null) continue
            try {
                analyzeSession(id)
                done++
            } catch (e: Exception) {
                log.warn("Ошибка анализа сессии {}: {}", id, e.message)
            }
        }
        return done
    }

    private suspend fun invokeAndStore(
        kind: String,
        sessionId: String?,
        targetPackage: String?,
        fromMs: Long?,
        toMs: Long?,
        statsJson: String,
        system: String,
        user: String,
    ): AnalysisResultDto {
        val inputHash = AnalysisCache.hashInput(system, user)
        return try {
            val response = gateway.complete(system, user)
            AnalysisRepository.save(
                AnalysisResultDto(
                    id = UUID.randomUUID().toString(),
                    kind = kind,
                    sessionId = sessionId,
                    targetPackage = targetPackage,
                    fromMs = fromMs,
                    toMs = toMs,
                    inputHash = inputHash,
                    statsJson = statsJson,
                    resultJson = response.content,
                    provider = gateway.providerName,
                    promptTokens = response.promptTokens,
                    completionTokens = response.completionTokens,
                    createdAtMs = System.currentTimeMillis(),
                    status = "OK",
                ),
            )
        } catch (e: RawPiiBlockedException) {
            persistBlocked(
                kind = kind,
                sessionId = sessionId,
                targetPackage = targetPackage,
                fromMs = fromMs,
                toMs = toMs,
                statsJson = statsJson,
                status = "BLOCKED_PII",
                message = "blocked types=${e.findingTypes.joinToString()}",
                inputHash = inputHash,
            )
        } catch (e: LlmDisabledException) {
            persistBlocked(
                kind = kind,
                sessionId = sessionId,
                targetPackage = targetPackage,
                fromMs = fromMs,
                toMs = toMs,
                statsJson = statsJson,
                status = "DISABLED",
                message = e.message ?: "disabled",
                inputHash = inputHash,
            )
        } catch (e: LlmBudgetExceededException) {
            persistBlocked(
                kind = kind,
                sessionId = sessionId,
                targetPackage = targetPackage,
                fromMs = fromMs,
                toMs = toMs,
                statsJson = statsJson,
                status = "BUDGET",
                message = e.message ?: "budget",
                inputHash = inputHash,
            )
        } catch (e: Exception) {
            log.error("LLM error", e)
            persistBlocked(
                kind = kind,
                sessionId = sessionId,
                targetPackage = targetPackage,
                fromMs = fromMs,
                toMs = toMs,
                statsJson = statsJson,
                status = "ERROR",
                message = e.message ?: "error",
                inputHash = inputHash,
            )
        }
    }

    private fun persistBlocked(
        kind: String,
        sessionId: String?,
        targetPackage: String?,
        fromMs: Long? = null,
        toMs: Long? = null,
        statsJson: String,
        status: String,
        message: String,
        inputHash: String = "",
    ): AnalysisResultDto = AnalysisRepository.save(
        AnalysisResultDto(
            id = UUID.randomUUID().toString(),
            kind = kind,
            sessionId = sessionId,
            targetPackage = targetPackage,
            fromMs = fromMs,
            toMs = toMs,
            inputHash = inputHash.ifBlank { "none" },
            statsJson = statsJson,
            resultJson = """{"error":"$status","message":${json.encodeToString(message)}}""",
            provider = gateway.providerName,
            promptTokens = 0,
            completionTokens = 0,
            createdAtMs = System.currentTimeMillis(),
            status = status,
        ),
    )

    companion object {
        private const val SYSTEM_SESSION =
            "Ты аналитик UX/стабильности мобильных приложений. " +
                "На вход — только замаскированная агрегация сессии без ПДн. " +
                "Верни JSON: summary, causes (массив), recommendations (массив). Отвечай по-русски."

        private const val SYSTEM_REPORT =
            "Ты аналитик продукта. На вход — агрегаты по приложению за период " +
                "(только пользователи с opt-in на ИИ). " +
                "Верни JSON: summary, topProblems, recommendations, funnelInsights. Отвечай по-русски."
    }
}
