package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [CleanJob::class, PageResult::class],
    version = 2,
    exportSchema = false
)
abstract class MangaCleanerDatabase : RoomDatabase() {
    abstract fun mangaCleanerDao(): MangaCleanerDao

    companion object {
        @Volatile
        private var INSTANCE: MangaCleanerDatabase? = null

        fun getInstance(context: Context): MangaCleanerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MangaCleanerDatabase::class.java,
                    "mangacleaner.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
