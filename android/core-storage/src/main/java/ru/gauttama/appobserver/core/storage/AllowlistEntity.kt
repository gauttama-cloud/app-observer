package ru.gauttama.appobserver.core.storage

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "package_allowlist")
data class AllowlistEntity(
    @PrimaryKey val packageName: String,
    val label: String = "",
    val addedAtMs: Long = System.currentTimeMillis(),
    /** true — добавлено пользователем локально (приоритет над сервером). */
    val localOverride: Boolean = true,
)
