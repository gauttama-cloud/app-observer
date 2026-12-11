package ru.gauttama.appobserver.core.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [EventEntity::class, SessionEntity::class, AllowlistEntity::class],
    version = 4,
    exportSchema = false,
)
abstract class ObserverDatabase : RoomDatabase() {
    abstract fun eventDao(): EventDao
    abstract fun sessionDao(): SessionDao
    abstract fun allowlistDao(): AllowlistDao

    companion object {
        const val NAME = "app_observer.db"

        fun create(context: Context): ObserverDatabase =
            Room.databaseBuilder(context, ObserverDatabase::class.java, NAME)
                .fallbackToDestructiveMigration()
                .build()
    }
}

