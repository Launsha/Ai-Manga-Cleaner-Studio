package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MangaCleanerDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJob(job: CleanJob): Long

    @Update
    suspend fun updateJob(job: CleanJob)

    @Query("UPDATE clean_jobs SET donePages = :donePages WHERE id = :jobId")
    suspend fun updateJobDonePages(jobId: Long, donePages: Int)

    @Query("UPDATE clean_jobs SET readerLastPageIndex = :pageIndex, readerLastScrollOffset = :scrollOffset WHERE id = :jobId")
    suspend fun updateJobReaderScrollPosition(jobId: Long, pageIndex: Int, scrollOffset: Int)

    @Query("DELETE FROM clean_jobs WHERE id = :jobId")
    suspend fun deleteJob(jobId: Long)

    @Transaction
    @Query("SELECT * FROM clean_jobs ORDER BY createdAt DESC")
    fun observeAllJobsWithPages(): Flow<List<JobWithPages>>

    @Transaction
    @Query("SELECT * FROM clean_jobs WHERE id = :jobId LIMIT 1")
    fun observeJobWithPages(jobId: Long): Flow<JobWithPages?>

    @Transaction
    @Query("SELECT * FROM clean_jobs WHERE id = :jobId LIMIT 1")
    suspend fun getJobWithPages(jobId: Long): JobWithPages?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPages(pages: List<PageResult>): List<Long>

    @Update
    suspend fun updatePage(page: PageResult)

    @Query("UPDATE page_results SET textLayersJson = :textLayersJson WHERE id = :pageId")
    suspend fun updatePageTextLayers(pageId: Long, textLayersJson: String)

    @Query("SELECT * FROM page_results WHERE id = :pageId LIMIT 1")
    suspend fun getPageById(pageId: Long): PageResult?

    @Query("SELECT * FROM page_results WHERE id = :pageId LIMIT 1")
    fun observePageById(pageId: Long): Flow<PageResult?>

    @Query("SELECT * FROM page_results WHERE jobId = :jobId ORDER BY pageIndex ASC, id ASC")
    suspend fun getPagesForJob(jobId: Long): List<PageResult>

    @Query("UPDATE clean_jobs SET translationStatus = :status, translatedPages = :translatedPages WHERE id = :jobId")
    suspend fun updateJobTranslationProgress(jobId: Long, status: String, translatedPages: Int)

    @Query("UPDATE page_results SET pageTranslationStatus = :status, translationError = :error WHERE id = :pageId")
    suspend fun updatePageTranslationStatus(pageId: Long, status: String, error: String?)

    @Query("UPDATE page_results SET textLayersJson = :textLayersJson, pageTranslationStatus = :status, translationError = :error WHERE id = :pageId")
    suspend fun updatePageTranslationResult(
        pageId: Long,
        textLayersJson: String,
        status: String,
        error: String?
    )

    @Query("SELECT * FROM glossary WHERE jobId = :jobId ORDER BY id ASC")
    fun observeGlossaryForJob(jobId: Long): Flow<List<GlossaryEntry>>

    @Query("SELECT * FROM glossary WHERE jobId = :jobId ORDER BY id ASC")
    suspend fun getGlossaryForJob(jobId: Long): List<GlossaryEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGlossaryEntry(entry: GlossaryEntry): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGlossaryEntries(entries: List<GlossaryEntry>): List<Long>

    @Update
    suspend fun updateGlossaryEntry(entry: GlossaryEntry)

    @Query("DELETE FROM glossary WHERE id = :entryId")
    suspend fun deleteGlossaryEntry(entryId: Long)
}
