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

    @Query("SELECT COUNT(*) FROM events WHERE sessionId = :sessionId AND uploaded = 0")
    suspend fun countUnuploadedBySession(sessionId: String): Int

    @Query(
        """
        SELECT * FROM events
        WHERE sessionId = :sessionId AND uploaded = 0
        ORDER BY CASE WHEN seq > 0 THEN seq ELSE 9223372036854775807 END ASC,
                 elapsedRealtimeNanos ASC,
                 timestampMs ASC
        LIMIT :limit
        """,
    )
    suspend fun listUnuploadedBySession(sessionId: String, limit: Int): List<EventEntity>

    @Query("UPDATE events SET uploaded = 1 WHERE id IN (:ids)")
    suspend fun markUploaded(ids: List<String>): Int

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
