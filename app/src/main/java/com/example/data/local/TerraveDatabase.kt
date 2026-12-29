package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CachedBlobEntity::class,
        CachedUnitEntity::class,
        CachedGardenEntity::class,
        OutboxEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class TerraveDatabase : RoomDatabase() {
    abstract fun terraveDao(): TerraveDao

    companion object {
        @Volatile
        private var INSTANCE: TerraveDatabase? = null

        fun getInstance(context: Context): TerraveDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TerraveDatabase::class.java,
                    "terrave_offline.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
