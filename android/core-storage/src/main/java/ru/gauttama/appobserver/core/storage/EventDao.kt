package ru.gauttama.appobserver.core.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: EventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<EventEntity>)

    @Query(
        """
        SELECT * FROM events WHERE sessionId = :sessionId
        ORDER BY CASE WHEN seq > 0 THEN seq ELSE 9223372036854775807 END ASC,
                 elapsedRealtimeNanos ASC,
                 timestampMs ASC
        """,
    )
    fun observeBySession(sessionId: String): Flow<List<EventEntity>>

    @Query(
        """
        SELECT * FROM events WHERE sessionId = :sessionId
        ORDER BY CASE WHEN seq > 0 THEN seq ELSE 9223372036854775807 END ASC,
                 elapsedRealtimeNanos ASC,
                 timestampMs ASC
        """,
    )
    suspend fun listBySession(sessionId: String): List<EventEntity>

    @Query("SELECT COUNT(*) FROM events WHERE sessionId = :sessionId")
    suspend fun countBySession(sessionId: String): Int

    @Query("SELECT COUNT(*) FROM events")
    suspend fun countAll(): Int

    @Query("DELETE FROM events WHERE timestampMs < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long): Int

    @Query(
        """
        DELETE FROM events WHERE id IN (
            SELECT id FROM events ORDER BY timestampMs ASC LIMIT :count
        )
        """,
    )
    suspend fun deleteOldest(count: Int): Int

    @Query("DELETE FROM events")
    suspend fun deleteAll()
}
