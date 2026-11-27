package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CleanJob::class, PageResult::class],
    version = 4,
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

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE clean_jobs ADD COLUMN readerLastPageIndex INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE clean_jobs ADD COLUMN readerLastScrollOffset INTEGER NOT NULL DEFAULT 0"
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
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigrationOnDowngrade(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
