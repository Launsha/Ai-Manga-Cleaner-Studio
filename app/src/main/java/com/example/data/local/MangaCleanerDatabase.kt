package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CleanJob::class, PageResult::class],
    version = 3,
    exportSchema = false
)
abstract class MangaCleanerDatabase : RoomDatabase() {
    abstract fun mangaCleanerDao(): MangaCleanerDao

    companion object {
        @Volatile
        private var INSTANCE: MangaCleanerDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE page_results ADD COLUMN cachedInputPath TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE page_results ADD COLUMN textLayersJson TEXT NOT NULL DEFAULT '[]'"
                )
                db.execSQL(
                    "ALTER TABLE page_results ADD COLUMN ocrBlocksJson TEXT NOT NULL DEFAULT '[]'"
                )
            }
        }

        fun getInstance(context: Context): MangaCleanerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MangaCleanerDatabase::class.java,
                    "mangacleaner.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigrationOnDowngrade(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
