package ru.gauttama.appobserver.server.distribution

import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import ru.gauttama.appobserver.server.distribution.db.ApkVersionsTable
import java.util.UUID

class ApkVersionRepository {
    fun insert(record: ApkVersionRecord): ApkVersionRecord = transaction {
        if (record.isLatest) {
            ApkVersionsTable.update({ ApkVersionsTable.isLatest eq true }) {
                it[isLatest] = false
            }
        }
        ApkVersionsTable.insert {
            it[id] = record.id
            it[versionCode] = record.versionCode
            it[versionName] = record.versionName
            it[sha256] = record.sha256
            it[fileName] = record.fileName
            it[storageKey] = record.storageKey
            it[sizeBytes] = record.sizeBytes
            it[releaseNotes] = record.releaseNotes
            it[publishedAtMs] = record.publishedAtMs
            it[isLatest] = record.isLatest
        }
        record
    }

    fun findLatest(): ApkVersionRecord? = transaction {
        ApkVersionsTable
            .selectAll()
            .where { ApkVersionsTable.isLatest eq true }
            .limit(1)
            .map { it.toRecord() }
            .firstOrNull()
            ?: ApkVersionsTable
                .selectAll()
                .orderBy(ApkVersionsTable.versionCode to SortOrder.DESC)
                .limit(1)
                .map { it.toRecord() }
                .firstOrNull()
    }

    fun findByVersionCode(versionCode: Int): ApkVersionRecord? = transaction {
        ApkVersionsTable
            .selectAll()
            .where { ApkVersionsTable.versionCode eq versionCode }
            .map { it.toRecord() }
            .firstOrNull()
    }

    fun findById(id: String): ApkVersionRecord? = transaction {
        ApkVersionsTable
            .selectAll()
            .where { ApkVersionsTable.id eq id }
            .map { it.toRecord() }
            .firstOrNull()
    }

    fun list(): List<ApkVersionRecord> = transaction {
        ApkVersionsTable
            .selectAll()
            .orderBy(ApkVersionsTable.versionCode to SortOrder.DESC)
            .map { it.toRecord() }
    }

    fun delete(id: String): Boolean = transaction {
        ApkVersionsTable.deleteWhere { ApkVersionsTable.id eq id } > 0
    }

    fun newId(): String = UUID.randomUUID().toString()

    private fun org.jetbrains.exposed.sql.ResultRow.toRecord() = ApkVersionRecord(
        id = this[ApkVersionsTable.id],
        versionCode = this[ApkVersionsTable.versionCode],
        versionName = this[ApkVersionsTable.versionName],
        sha256 = this[ApkVersionsTable.sha256],
        fileName = this[ApkVersionsTable.fileName],
        storageKey = this[ApkVersionsTable.storageKey],
        sizeBytes = this[ApkVersionsTable.sizeBytes],
        releaseNotes = this[ApkVersionsTable.releaseNotes],
        publishedAtMs = this[ApkVersionsTable.publishedAtMs],
        isLatest = this[ApkVersionsTable.isLatest],
    )
}
