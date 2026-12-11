package ru.gauttama.appobserver.core.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AllowlistDao {
    @Query("SELECT * FROM package_allowlist ORDER BY label ASC, packageName ASC")
    fun observeAll(): Flow<List<AllowlistEntity>>

    @Query("SELECT packageName FROM package_allowlist")
    suspend fun listPackageNames(): List<String>

    @Query("SELECT * FROM package_allowlist")
    suspend fun listAll(): List<AllowlistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AllowlistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<AllowlistEntity>)

    @Query("DELETE FROM package_allowlist WHERE packageName = :packageName")
    suspend fun delete(packageName: String)

    @Query("DELETE FROM package_allowlist")
    suspend fun deleteAll()

    @Query("DELETE FROM package_allowlist WHERE localOverride = 0")
    suspend fun deleteServerSuggested()
}
