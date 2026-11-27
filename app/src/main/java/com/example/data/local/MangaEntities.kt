package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.example.data.model.CleanMode
import com.example.data.model.JobTranslationStatus
import com.example.data.model.PageStatus
import com.example.data.model.PageTranslationStatus

@Entity(tableName = "clean_jobs")
data class CleanJob(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val mode: String = CleanMode.BUBBLE_ONLY.name,
    val totalPages: Int,
    val donePages: Int = 0,
    val readerLastPageIndex: Int = 0,
    val readerLastScrollOffset: Int = 0,
    val translationStatus: String = JobTranslationStatus.NONE.name,
    val translatedPages: Int = 0
)

@Entity(
    tableName = "page_results",
    foreignKeys = [
        ForeignKey(
            entity = CleanJob::class,
            parentColumns = ["id"],
            childColumns = ["jobId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("jobId")]
)
data class PageResult(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val jobId: Long,
    val originalUri: String,
    val cachedInputPath: String? = null,
    val originalLocalPath: String = "",
    val resultPath: String? = null,
    val status: String = PageStatus.PENDING.name,
    val errorMessage: String? = null,
    val blocksJson: String? = null,
    val textLayersJson: String = "[]",
    val ocrBlocksJson: String = "[]",
    val imageWidth: Int = 0,
    val imageHeight: Int = 0,
    val pageIndex: Int = 0,
    val pageTranslationStatus: String = PageTranslationStatus.NONE.name,
    val translationError: String? = null
)

@Entity(
    tableName = "glossary",
    foreignKeys = [
        ForeignKey(
            entity = CleanJob::class,
            parentColumns = ["id"],
            childColumns = ["jobId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("jobId")]
)
data class GlossaryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val jobId: Long,
    val sourceTerm: String,
    val targetTerm: String,
    val note: String = ""
)

data class JobWithPages(
    @Embedded val job: CleanJob,
    @Relation(
        parentColumn = "id",
        entityColumn = "jobId"
    )
    val pages: List<PageResult>
)
