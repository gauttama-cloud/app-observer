package ru.gauttama.appobserver.core.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: SessionEntity)

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun getById(id: String): SessionEntity?

    @Query("SELECT * FROM sessions ORDER BY startedAtMs DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("UPDATE sessions SET endedAtMs = :endedAtMs, status = :status WHERE id = :id")
    suspend fun markStopped(id: String, endedAtMs: Long, status: String = "STOPPED")

    /** Закрыть все зависшие ACTIVE (force-stop / краш без Стоп). */
    @Query("UPDATE sessions SET endedAtMs = :endedAtMs, status = 'STOPPED' WHERE status = 'ACTIVE'")
    suspend fun stopAllActive(endedAtMs: Long): Int

    @Query("UPDATE sessions SET endedAtMs = :endedAtMs, status = 'STOPPED' WHERE status = 'ACTIVE' AND id != :exceptId")
    suspend fun stopOtherActive(endedAtMs: Long, exceptId: String): Int

    @Query("DELETE FROM sessions")
    suspend fun deleteAll()
}
