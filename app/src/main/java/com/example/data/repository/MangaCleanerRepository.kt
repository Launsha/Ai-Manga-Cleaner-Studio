package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.local.AppSettings
import com.example.data.local.CleanJob
import com.example.data.local.JobWithPages
import com.example.data.local.MangaCleanerDao
import com.example.data.local.PageResult
import com.example.data.model.CleanMode
import com.example.data.model.DetectedTextBlock
import com.example.data.model.PageStatus
import com.example.data.remote.RateLimitExceededException
import com.example.domain.pipeline.MangaPageProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BatchQueueState(
    val activeJobId: Long? = null,
    val isRunning: Boolean = false,
    val statusBanner: String? = null,
    val isRateLimitedStop: Boolean = false,
    val currentPageNumber: Int = 0,
    val totalPages: Int = 0
)

class MangaCleanerRepository(
    private val context: Context,
    private val dao: MangaCleanerDao,
    val processor: MangaPageProcessor = MangaPageProcessor(context)
) {
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeBatchJob: Job? = null

    private val _batchState = MutableStateFlow(BatchQueueState())
    val batchState: StateFlow<BatchQueueState> = _batchState.asStateFlow()

    fun observeAllJobs(): Flow<List<JobWithPages>> = dao.observeAllJobsWithPages()

    fun observeJob(jobId: Long): Flow<JobWithPages?> = dao.observeJobWithPages(jobId)

    fun observePage(pageId: Long): Flow<PageResult?> = dao.observePageById(pageId)

    suspend fun getPage(pageId: Long): PageResult? = dao.getPageById(pageId)

    suspend fun createBatchJob(uris: List<Uri>, mode: CleanMode): Long {
        val jobId = dao.insertJob(
            CleanJob(
                createdAt = System.currentTimeMillis(),
                mode = mode.name,
                totalPages = uris.size,
                donePages = 0
            )
        )
        val pages = uris.mapIndexed { index, uri ->
            PageResult(
                jobId = jobId,
                originalUri = uri.toString(),
                status = PageStatus.PENDING.name,
                pageIndex = index
            )
        }
        dao.insertPages(pages)
        _batchState.value = BatchQueueState(
            activeJobId = jobId,
            isRunning = false,
            statusBanner = "${uris.size} halaman siap dibersihkan.",
            totalPages = uris.size
        )
        return jobId
    }

    suspend fun appendPagesToJob(jobId: Long, uris: List<Uri>) {
        val currentJob = dao.getJobWithPages(jobId) ?: return
        val startIdx = currentJob.pages.size
        val newPages = uris.mapIndexed { idx, uri ->
            PageResult(
                jobId = jobId,
                originalUri = uri.toString(),
                status = PageStatus.PENDING.name,
                pageIndex = startIdx + idx
            )
        }
        dao.insertPages(newPages)
        dao.updateJob(currentJob.job.copy(totalPages = currentJob.pages.size + newPages.size))
    }

    fun setActiveJob(jobId: Long?) {
        if (_batchState.value.isRunning) return
        _batchState.value = _batchState.value.copy(
            activeJobId = jobId,
            statusBanner = null,
            isRateLimitedStop = false
        )
    }

    fun startOrResumeBatch(jobId: Long, mode: CleanMode, settings: AppSettings, retryFailedOnly: Boolean = false) {
        if (_batchState.value.isRunning) return

        activeBatchJob = repoScope.launch {
            val jobWithPages = dao.getJobWithPages(jobId) ?: return@launch
            dao.updateJob(jobWithPages.job.copy(mode = mode.name))

            val pagesToProcess = jobWithPages.pages
                .sortedBy { it.pageIndex }
                .filter { page ->
                    val status = runCatching { PageStatus.valueOf(page.status) }.getOrDefault(PageStatus.PENDING)
                    if (retryFailedOnly) {
                        status == PageStatus.FAILED || status == PageStatus.PENDING
                    } else {
                        status != PageStatus.DONE
                    }
                }

            if (pagesToProcess.isEmpty()) {
                _batchState.value = BatchQueueState(
                    activeJobId = jobId,
                    isRunning = false,
                    statusBanner = "Semua halaman sudah selesai dibersihkan.",
                    currentPageNumber = jobWithPages.pages.size,
                    totalPages = jobWithPages.pages.size
                )
                return@launch
            }

            // Reset failed pages back to PENDING before starting
            for (page in pagesToProcess) {
                if (page.status == PageStatus.FAILED.name) {
                    dao.updatePage(page.copy(status = PageStatus.PENDING.name, errorMessage = null))
                }
            }

            val total = jobWithPages.pages.size
            var doneCount = jobWithPages.pages.count { it.status == PageStatus.DONE.name }

            _batchState.value = BatchQueueState(
                activeJobId = jobId,
                isRunning = true,
                statusBanner = "Memulai antrean pembersihan...",
                currentPageNumber = doneCount,
                totalPages = total
            )

            try {
                for (page in pagesToProcess) {
                    val freshPage = dao.getPageById(page.id) ?: continue
                    dao.updatePage(
                        freshPage.copy(
                            status = PageStatus.PROCESSING.name,
                            errorMessage = null
                        )
                    )

                    _batchState.value = _batchState.value.copy(
                        statusBanner = "Memproses halaman ${freshPage.pageIndex + 1} dari $total...",
                        currentPageNumber = doneCount
                    )

                    try {
                        val output = processor.processPage(
                            pageId = freshPage.id,
                            sourceUri = Uri.parse(freshPage.originalUri),
                            existingOriginalLocalPath = freshPage.originalLocalPath,
                            mode = mode,
                            settings = settings,
                            onStatusMessage = { msg ->
                                _batchState.value = _batchState.value.copy(
                                    statusBanner = "Hal. ${freshPage.pageIndex + 1}/$total: $msg"
                                )
                            }
                        )

                        dao.updatePage(
                            freshPage.copy(
                                originalLocalPath = output.originalLocalPath,
                                resultPath = output.resultPath,
                                status = PageStatus.DONE.name,
                                errorMessage = null,
                                blocksJson = output.blocksJson,
                                imageWidth = output.width,
                                imageHeight = output.height
                            )
                        )
                        doneCount++
                        dao.updateJobDonePages(jobId, doneCount)
                    } catch (e: RateLimitExceededException) {
                        dao.updatePage(
                            freshPage.copy(
                                status = PageStatus.FAILED.name,
                                errorMessage = e.message
                            )
                        )
                        _batchState.value = BatchQueueState(
                            activeJobId = jobId,
                            isRunning = false,
                            statusBanner = e.message ?: "Batas rate API (429) tercapai. Batch dihentikan.",
                            isRateLimitedStop = true,
                            currentPageNumber = doneCount,
                            totalPages = total
                        )
                        return@launch
                    } catch (e: CancellationException) {
                        dao.updatePage(
                            freshPage.copy(
                                status = PageStatus.PENDING.name,
                                errorMessage = null
                            )
                        )
                        throw e
                    } catch (e: Exception) {
                        dao.updatePage(
                            freshPage.copy(
                                status = PageStatus.FAILED.name,
                                errorMessage = e.localizedMessage ?: "Gagal memproses halaman"
                            )
                        )
                    }
                }

                val updatedJob = dao.getJobWithPages(jobId)
                val failedCount = updatedJob?.pages?.count { it.status == PageStatus.FAILED.name } ?: 0
                val finalDone = updatedJob?.pages?.count { it.status == PageStatus.DONE.name } ?: doneCount
                dao.updateJobDonePages(jobId, finalDone)

                _batchState.value = BatchQueueState(
                    activeJobId = jobId,
                    isRunning = false,
                    statusBanner = if (failedCount == 0) {
                        "Selesai! $finalDone halaman berhasil dibersihkan."
                    } else {
                        "$finalDone selesai, $failedCount halaman gagal. Ketuk 'Ulangi yang Gagal' untuk mencoba lagi."
                    },
                    currentPageNumber = finalDone,
                    totalPages = total
                )
            } catch (_: CancellationException) {
                _batchState.value = BatchQueueState(
                    activeJobId = jobId,
                    isRunning = false,
                    statusBanner = "Batch dibatalkan. Halaman tersisa ditandai Menunggu.",
                    currentPageNumber = doneCount,
                    totalPages = total
                )
            }
        }
    }

    fun cancelBatch() {
        activeBatchJob?.cancel()
        activeBatchJob = null
    }

    suspend fun toggleBlockAndRecompose(
        pageId: Long,
        blockId: String,
        settings: AppSettings,
        onStatusMessage: (String) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val page = dao.getPageById(pageId)
                ?: throw IllegalStateException("Data halaman tidak ditemukan.")
            val resultPath = page.resultPath
                ?: throw IllegalStateException("Halaman belum memiliki hasil pembersihan.")

            val blocks = processor.deserializeBlocks(page.blocksJson)
            val toggled = blocks.map { block ->
                if (block.id == blockId) block.copy(isCleanEnabled = !block.isCleanEnabled) else block
            }

            val (updatedJson, _) = processor.recomposeFromBlocks(
                pageId = page.id,
                originalLocalPath = page.originalLocalPath,
                resultPath = resultPath,
                blocks = toggled,
                settings = settings,
                onStatusMessage = onStatusMessage
            )

            dao.updatePage(page.copy(blocksJson = updatedJson))
        }
    }

    suspend fun deleteJob(jobId: Long) {
        if (_batchState.value.activeJobId == jobId && _batchState.value.isRunning) {
            cancelBatch()
        }
        dao.deleteJob(jobId)
        if (_batchState.value.activeJobId == jobId) {
            _batchState.value = BatchQueueState()
        }
    }
}
