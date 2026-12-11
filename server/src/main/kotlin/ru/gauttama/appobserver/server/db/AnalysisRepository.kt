package ru.gauttama.appobserver.server.db

import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.gauttama.appobserver.server.models.AnalysisResultDto
import java.util.UUID

object AnalysisRepository {

    fun save(result: AnalysisResultDto): AnalysisResultDto = transaction {
        val id = result.id.ifBlank { UUID.randomUUID().toString() }
        AnalysisResultsTable.insert {
            it[AnalysisResultsTable.id] = id
            it[kind] = result.kind
            it[sessionId] = result.sessionId
            it[targetPackage] = result.targetPackage
            it[fromMs] = result.fromMs
            it[toMs] = result.toMs
            it[inputHash] = result.inputHash
            it[statsJson] = result.statsJson
            it[resultJson] = result.resultJson
            it[provider] = result.provider
            it[promptTokens] = result.promptTokens
            it[completionTokens] = result.completionTokens
            it[createdAtMs] = result.createdAtMs
            it[status] = result.status
        }
        result.copy(id = id)
    }

    fun findLatestForSession(sessionId: String): AnalysisResultDto? = transaction {
        AnalysisResultsTable.selectAll()
            .where {
                (AnalysisResultsTable.sessionId eq sessionId) and
                    (AnalysisResultsTable.kind eq "SESSION")
            }
            .orderBy(AnalysisResultsTable.createdAtMs, SortOrder.DESC)
            .limit(1)
            .map { it.toDto() }
            .singleOrNull()
    }

    fun findLatestPackageReport(
        targetPackage: String,
        fromMs: Long,
        toMs: Long,
    ): AnalysisResultDto? = transaction {
        AnalysisResultsTable.selectAll()
            .where {
                (AnalysisResultsTable.kind eq "PACKAGE_REPORT") and
                    (AnalysisResultsTable.targetPackage eq targetPackage)
            }
            .orderBy(AnalysisResultsTable.createdAtMs, SortOrder.DESC)
            .map { it.toDto() }
            .firstOrNull { row ->
                row.fromMs == fromMs && row.toMs == toMs
            }
    }

    private fun org.jetbrains.exposed.sql.ResultRow.toDto(): AnalysisResultDto =
        AnalysisResultDto(
            id = this[AnalysisResultsTable.id],
            kind = this[AnalysisResultsTable.kind],
            sessionId = this[AnalysisResultsTable.sessionId],
            targetPackage = this[AnalysisResultsTable.targetPackage],
            fromMs = this[AnalysisResultsTable.fromMs],
            toMs = this[AnalysisResultsTable.toMs],
            inputHash = this[AnalysisResultsTable.inputHash],
            statsJson = this[AnalysisResultsTable.statsJson],
            resultJson = this[AnalysisResultsTable.resultJson],
            provider = this[AnalysisResultsTable.provider],
            promptTokens = this[AnalysisResultsTable.promptTokens],
            completionTokens = this[AnalysisResultsTable.completionTokens],
            createdAtMs = this[AnalysisResultsTable.createdAtMs],
            status = this[AnalysisResultsTable.status],
        )
}
