package ru.gauttama.appobserver.server.db

import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.gauttama.appobserver.server.models.TestRunAcceptedDto
import ru.gauttama.appobserver.server.models.TestRunDto
import ru.gauttama.appobserver.server.models.TestRunSummaryDto

object TestRunRepository {

    fun upsert(dto: TestRunDto): TestRunAcceptedDto = transaction {
        val existing = TestRunsTable.selectAll()
            .where { TestRunsTable.id eq dto.runId }
            .limit(1)
            .firstOrNull()
        if (existing != null) {
            return@transaction TestRunAcceptedDto(
                runId = dto.runId,
                stored = true,
                duplicate = true,
            )
        }
        TestRunsTable.insert {
            it[id] = dto.runId
            it[scenarioId] = dto.scenarioId
            it[scenarioName] = dto.scenarioName
            it[targetPackage] = dto.targetPackage
            it[observerSessionId] = dto.observerSessionId
            it[startedAtMs] = dto.startedAtMs
            it[endedAtMs] = dto.endedAtMs
            it[status] = dto.status
            it[observerEventCount] = dto.observerEventCount
            it[payloadsMasked] = dto.payloadsMasked
            it[deviceHint] = dto.deviceHint
            it[stopReason] = dto.stopReason
            it[reportJson] = dto.reportJson
            it[receivedAtMs] = System.currentTimeMillis()
        }
        TestRunAcceptedDto(runId = dto.runId, stored = true, duplicate = false)
    }

    fun get(runId: String): TestRunDto = transaction {
        val row = TestRunsTable.selectAll()
            .where { TestRunsTable.id eq runId }
            .limit(1)
            .firstOrNull()
            ?: throw NoSuchElementException("test run $runId не найден")
        TestRunDto(
            runId = row[TestRunsTable.id],
            scenarioId = row[TestRunsTable.scenarioId],
            scenarioName = row[TestRunsTable.scenarioName],
            targetPackage = row[TestRunsTable.targetPackage],
            observerSessionId = row[TestRunsTable.observerSessionId],
            startedAtMs = row[TestRunsTable.startedAtMs],
            endedAtMs = row[TestRunsTable.endedAtMs],
            status = row[TestRunsTable.status],
            observerEventCount = row[TestRunsTable.observerEventCount],
            payloadsMasked = row[TestRunsTable.payloadsMasked],
            deviceHint = row[TestRunsTable.deviceHint],
            stopReason = row[TestRunsTable.stopReason],
            reportJson = row[TestRunsTable.reportJson],
        )
    }

    fun list(limit: Int = 50): List<TestRunSummaryDto> = transaction {
        TestRunsTable.selectAll()
            .orderBy(TestRunsTable.startedAtMs, SortOrder.DESC)
            .limit(limit.coerceIn(1, 200))
            .map { row ->
                TestRunSummaryDto(
                    runId = row[TestRunsTable.id],
                    scenarioId = row[TestRunsTable.scenarioId],
                    scenarioName = row[TestRunsTable.scenarioName],
                    targetPackage = row[TestRunsTable.targetPackage],
                    status = row[TestRunsTable.status],
                    startedAtMs = row[TestRunsTable.startedAtMs],
                    endedAtMs = row[TestRunsTable.endedAtMs],
                    observerSessionId = row[TestRunsTable.observerSessionId],
                    payloadsMasked = row[TestRunsTable.payloadsMasked],
                )
            }
    }
}
