package ru.gauttama.appobserver.server.distribution

import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import ru.gauttama.appobserver.server.distribution.db.EmployeesTable
import java.security.SecureRandom
import java.util.UUID

class EmployeeRepository {
    private val random = SecureRandom()

    fun insert(email: String, messengerChatId: String? = null): EmployeeRecord = transaction {
        val normalized = EmailMasker.normalize(email)
        require(normalized.contains('@') && normalized.length <= 320) { "invalid email" }
        val chatId = messengerChatId?.trim()?.takeIf { it.isNotEmpty() }
        if (chatId != null) {
            require(chatId.length <= 128) { "messengerChatId too long" }
        }
        val existing = EmployeesTable
            .selectAll()
            .where { EmployeesTable.email eq normalized }
            .map { it.toRecord() }
            .firstOrNull()
        if (existing != null) {
            var updated = existing
            if (!existing.active) {
                EmployeesTable.update({ EmployeesTable.id eq existing.id }) {
                    it[active] = true
                }
                updated = updated.copy(active = true)
            }
            if (chatId != null && chatId != existing.messengerChatId) {
                EmployeesTable.update({ EmployeesTable.id eq existing.id }) {
                    it[EmployeesTable.messengerChatId] = chatId
                }
                updated = updated.copy(messengerChatId = chatId)
            }
            return@transaction updated
        }
        val record = EmployeeRecord(
            id = UUID.randomUUID().toString(),
            email = normalized,
            inviteToken = newToken(),
            createdAtMs = System.currentTimeMillis(),
            lastInviteSentAtMs = null,
            active = true,
            messengerChatId = chatId,
        )
        EmployeesTable.insert {
            it[id] = record.id
            it[EmployeesTable.email] = record.email
            it[inviteToken] = record.inviteToken
            it[createdAtMs] = record.createdAtMs
            it[lastInviteSentAtMs] = record.lastInviteSentAtMs
            it[active] = record.active
            it[EmployeesTable.messengerChatId] = record.messengerChatId
        }
        record
    }

    fun list(activeOnly: Boolean = true): List<EmployeeRecord> = transaction {
        EmployeesTable
            .selectAll()
            .orderBy(EmployeesTable.createdAtMs to SortOrder.DESC)
            .map { it.toRecord() }
            .filter { !activeOnly || it.active }
    }

    fun findById(id: String): EmployeeRecord? = transaction {
        EmployeesTable
            .selectAll()
            .where { EmployeesTable.id eq id }
            .map { it.toRecord() }
            .firstOrNull()
    }

    fun findByToken(token: String): EmployeeRecord? = transaction {
        EmployeesTable
            .selectAll()
            .where { EmployeesTable.inviteToken eq token }
            .map { it.toRecord() }
            .firstOrNull()
            ?.takeIf { it.active }
    }

    fun setMessengerChatId(id: String, chatId: String): EmployeeRecord? = transaction {
        val normalized = chatId.trim()
        require(normalized.isNotEmpty()) { "chatId required" }
        require(normalized.length <= 128) { "messengerChatId too long" }
        val updated = EmployeesTable.update({ EmployeesTable.id eq id }) {
            it[messengerChatId] = normalized
        }
        if (updated == 0) return@transaction null
        EmployeesTable
            .selectAll()
            .where { EmployeesTable.id eq id }
            .map { it.toRecord() }
            .firstOrNull()
    }

    fun markInviteSent(id: String, atMs: Long = System.currentTimeMillis()) = transaction {
        EmployeesTable.update({ EmployeesTable.id eq id }) {
            it[lastInviteSentAtMs] = atMs
        }
    }

    fun deactivate(id: String): Boolean = transaction {
        EmployeesTable.update({ EmployeesTable.id eq id }) {
            it[active] = false
        } > 0
    }

    private fun newToken(): String {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun org.jetbrains.exposed.sql.ResultRow.toRecord() = EmployeeRecord(
        id = this[EmployeesTable.id],
        email = this[EmployeesTable.email],
        inviteToken = this[EmployeesTable.inviteToken],
        createdAtMs = this[EmployeesTable.createdAtMs],
        lastInviteSentAtMs = this[EmployeesTable.lastInviteSentAtMs],
        active = this[EmployeesTable.active],
        messengerChatId = this[EmployeesTable.messengerChatId],
    )
}
