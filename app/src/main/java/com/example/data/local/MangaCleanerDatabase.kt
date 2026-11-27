package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CleanJob::class, PageResult::class, GlossaryEntry::class],
    version = 5,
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

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE clean_jobs ADD COLUMN translationStatus TEXT NOT NULL DEFAULT 'NONE'"
                )
                db.execSQL(
                    "ALTER TABLE clean_jobs ADD COLUMN translatedPages INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE page_results ADD COLUMN pageTranslationStatus TEXT NOT NULL DEFAULT 'NONE'"
                )
                db.execSQL(
                    "ALTER TABLE page_results ADD COLUMN translationError TEXT"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS glossary (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        jobId INTEGER NOT NULL,
                        sourceTerm TEXT NOT NULL,
                        targetTerm TEXT NOT NULL,
                        note TEXT NOT NULL,
                        FOREIGN KEY(jobId) REFERENCES clean_jobs(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_glossary_jobId ON glossary(jobId)")
            }
        }

        fun getInstance(context: Context): MangaCleanerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MangaCleanerDatabase::class.java,
                    "mangacleaner.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigrationOnDowngrade(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
