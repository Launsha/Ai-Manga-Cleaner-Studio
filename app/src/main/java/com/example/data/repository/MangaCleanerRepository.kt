package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.local.AppSettings
import com.example.data.local.CleanJob
import com.example.data.local.GlossaryEntry
import com.example.data.local.JobWithPages
import com.example.data.local.MangaCleanerDao
import com.example.data.local.PageResult
import com.example.data.model.CleanMode
import com.example.data.model.DetectedTextBlock
import com.example.data.model.JobTranslationStatus
import com.example.data.model.PageStatus
import com.example.data.model.PageTranslationStatus
import com.example.data.model.ProposedGlossaryTerm
import com.example.data.model.TranslationProvider
import com.example.data.remote.RateLimitExceededException
import com.example.domain.pipeline.BitmapUtils
import com.example.domain.pipeline.ImageOpenException
import com.example.domain.pipeline.MangaPageProcessor
import com.example.domain.pipeline.MangaTranslationEngine
import com.example.domain.pipeline.formatImageOpenError
import com.example.ui.editor.EditorFontManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class BatchQueueState(
    val activeJobId: Long? = null,
    val isRunning: Boolean = false,
    val statusBanner: String? = null,
    val isRateLimitedStop: Boolean = false,
    val currentPageNumber: Int = 0,
    val totalPages: Int = 0
)

data class TranslationBatchState(
    val activeJobId: Long? = null,
    val isRunning: Boolean = false,
    val statusBanner: String? = null,
    val isRateLimitedStop: Boolean = false,
    val donePages: Int = 0,
    val totalPages: Int = 0
)

class MangaCleanerRepository(
    private val context: Context,
    private val dao: MangaCleanerDao,
    fontManager: EditorFontManager = EditorFontManager(context),
    val processor: MangaPageProcessor = MangaPageProcessor(context),
    val translationEngine: MangaTranslationEngine = MangaTranslationEngine(fontManager = fontManager)
) {
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeBatchJob: Job? = null
    private var activeTranslationJob: Job? = null

    private val _batchState = MutableStateFlow(BatchQueueState())
    val batchState: StateFlow<BatchQueueState> = _batchState.asStateFlow()

    private val _translationState = MutableStateFlow(TranslationBatchState())
    val translationState: StateFlow<TranslationBatchState> = _translationState.asStateFlow()

    fun observeAllJobs(): Flow<List<JobWithPages>> = dao.observeAllJobsWithPages()

    fun observeJob(jobId: Long): Flow<JobWithPages?> = dao.observeJobWithPages(jobId)

    fun observePage(pageId: Long): Flow<PageResult?> = dao.observePageById(pageId)

    suspend fun getPage(pageId: Long): PageResult? = dao.getPageById(pageId)

    suspend fun createBatchJob(uris: List<Uri>, mode: CleanMode): Long = withContext(Dispatchers.IO) {
        val jobId = dao.insertJob(
            CleanJob(
                createdAt = System.currentTimeMillis(),
                mode = mode.name,
                totalPages = uris.size,
                donePages = 0
            )
        )
        val pages = copyPickedUrisToCache(jobId = jobId, uris = uris, startIndex = 0)
        dao.insertPages(pages)

        val failedCopyCount = pages.count { it.status == PageStatus.FAILED.name }
        val banner = if (failedCopyCount == 0) {
            "${uris.size} halaman disalin ke cache dan siap dibersihkan."
        } else {
            "${uris.size - failedCopyCount} halaman siap, $failedCopyCount gagal disalin dari galeri."
        }
        _batchState.value = BatchQueueState(
            activeJobId = jobId,
            isRunning = false,
            statusBanner = banner,
            totalPages = uris.size
        )
        jobId
    }

    suspend fun appendPagesToJob(jobId: Long, uris: List<Uri>) = withContext(Dispatchers.IO) {
        val currentJob = dao.getJobWithPages(jobId) ?: return@withContext
        val startIdx = currentJob.pages.size
        val newPages = copyPickedUrisToCache(jobId = jobId, uris = uris, startIndex = startIdx)
        dao.insertPages(newPages)
        dao.updateJob(currentJob.job.copy(totalPages = currentJob.pages.size + newPages.size))
    }

    private suspend fun copyPickedUrisToCache(
        jobId: Long,
        uris: List<Uri>,
        startIndex: Int
    ): List<PageResult> = withContext(Dispatchers.IO) {
        val jobCacheDir = File(context.cacheDir, "picked_jobs/job_$jobId").apply { mkdirs() }
        uris.mapIndexed { offset, uri ->
            val pageIndex = startIndex + offset
            val destFile = File(jobCacheDir, "page_${pageIndex}_${System.currentTimeMillis()}.img")
            try {
                val copied = BitmapUtils.copyUriToCacheFile(context, uri, destFile)
                PageResult(
                    jobId = jobId,
                    originalUri = uri.toString(),
                    cachedInputPath = copied.absolutePath,
                    status = PageStatus.PENDING.name,
                    pageIndex = pageIndex
                )
            } catch (e: ImageOpenException) {
                PageResult(
                    jobId = jobId,
                    originalUri = uri.toString(),
                    cachedInputPath = null,
                    status = PageStatus.FAILED.name,
                    errorMessage = e.message,
                    pageIndex = pageIndex
                )
            } catch (e: SecurityException) {
                PageResult(
                    jobId = jobId,
                    originalUri = uri.toString(),
                    cachedInputPath = null,
                    status = PageStatus.FAILED.name,
                    errorMessage = formatImageOpenError(e),
                    pageIndex = pageIndex
                )
            } catch (e: IOException) {
                PageResult(
                    jobId = jobId,
                    originalUri = uri.toString(),
                    cachedInputPath = null,
                    status = PageStatus.FAILED.name,
                    errorMessage = formatImageOpenError(e),
                    pageIndex = pageIndex
                )
            }
        }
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

            // Reset failed pages back to PENDING only if they have a valid local cache or original copy
            for (page in pagesToProcess) {
                if (page.status == PageStatus.FAILED.name &&
                    (!page.cachedInputPath.isNullOrBlank() || page.originalLocalPath.isNotBlank())
                ) {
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
                    // If initial cache copy failed and there's no local file, keep/report the real error
                    if (freshPage.cachedInputPath.isNullOrBlank() && freshPage.originalLocalPath.isBlank()) {
                        val causeMsg = freshPage.errorMessage
                            ?: formatImageOpenError(IOException("Salinan cache lokal tidak tersedia"))
                        dao.updatePage(
                            freshPage.copy(
                                status = PageStatus.FAILED.name,
                                errorMessage = causeMsg
                            )
                        )
                        continue
                    }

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
                            cachedInputPath = freshPage.cachedInputPath,
                            existingOriginalLocalPath = freshPage.originalLocalPath,
                            mode = mode,
                            settings = settings,
                            onStatusMessage = { msg ->
                                _batchState.value = _batchState.value.copy(
                                    statusBanner = "Hal. ${freshPage.pageIndex + 1}/$total: $msg"
                                )
                            }
                        )

                        // Page succeeded: delete its temporary cache copy now that downscaled PNG is stored
                        BitmapUtils.deleteFileQuietly(freshPage.cachedInputPath)

                        dao.updatePage(
                            freshPage.copy(
                                cachedInputPath = null,
                                originalLocalPath = output.originalLocalPath,
                                resultPath = output.resultPath,
                                status = PageStatus.DONE.name,
                                errorMessage = null,
                                blocksJson = output.blocksJson,
                                ocrBlocksJson = output.ocrBlocksJson,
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
                    } catch (e: ImageOpenException) {
                        dao.updatePage(
                            freshPage.copy(
                                status = PageStatus.FAILED.name,
                                errorMessage = e.message
                            )
                        )
                    } catch (e: SecurityException) {
                        dao.updatePage(
                            freshPage.copy(
                                status = PageStatus.FAILED.name,
                                errorMessage = formatImageOpenError(e)
                            )
                        )
                    } catch (e: IOException) {
                        dao.updatePage(
                            freshPage.copy(
                                status = PageStatus.FAILED.name,
                                errorMessage = formatImageOpenError(e)
                            )
                        )
                    } catch (e: Exception) {
                        val errName = e::class.java.simpleName.ifBlank { "Exception" }
                        val detail = e.localizedMessage ?: e.message ?: "Gagal memproses halaman"
                        dao.updatePage(
                            freshPage.copy(
                                status = PageStatus.FAILED.name,
                                errorMessage = "$errName: $detail"
                            )
                        )
                    }
                }

                val updatedJob = dao.getJobWithPages(jobId)
                val failedCount = updatedJob?.pages?.count { it.status == PageStatus.FAILED.name } ?: 0
                val finalDone = updatedJob?.pages?.count { it.status == PageStatus.DONE.name } ?: doneCount
                dao.updateJobDonePages(jobId, finalDone)

                if (failedCount == 0) {
                    cleanupJobCache(jobId, updatedJob?.pages.orEmpty())
                }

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

    suspend fun saveTextLayers(pageId: Long, textLayersJson: String) {
        withContext(Dispatchers.IO) {
            dao.updatePageTextLayers(pageId, textLayersJson)
        }
    }

    suspend fun saveReaderScrollPosition(jobId: Long, pageIndex: Int, scrollOffset: Int) {
        withContext(Dispatchers.IO) {
            dao.updateJobReaderScrollPosition(
                jobId = jobId,
                pageIndex = pageIndex.coerceAtLeast(0),
                scrollOffset = scrollOffset.coerceAtLeast(0)
            )
        }
    }

    suspend fun getPagesForJob(jobId: Long): List<PageResult> = withContext(Dispatchers.IO) {
        dao.getPagesForJob(jobId)
    }

    fun observeGlossary(jobId: Long): Flow<List<GlossaryEntry>> = dao.observeGlossaryForJob(jobId)

    suspend fun getGlossary(jobId: Long): List<GlossaryEntry> = withContext(Dispatchers.IO) {
        dao.getGlossaryForJob(jobId)
    }

    suspend fun addGlossaryEntry(jobId: Long, sourceTerm: String, targetTerm: String, note: String) {
        withContext(Dispatchers.IO) {
            dao.insertGlossaryEntry(
                GlossaryEntry(
                    jobId = jobId,
                    sourceTerm = sourceTerm.trim(),
                    targetTerm = targetTerm.trim(),
                    note = note.trim()
                )
            )
        }
    }

    suspend fun updateGlossaryEntry(entry: GlossaryEntry) {
        withContext(Dispatchers.IO) {
            dao.updateGlossaryEntry(
                entry.copy(
                    sourceTerm = entry.sourceTerm.trim(),
                    targetTerm = entry.targetTerm.trim(),
                    note = entry.note.trim()
                )
            )
        }
    }

    suspend fun deleteGlossaryEntry(entryId: Long) {
        withContext(Dispatchers.IO) {
            dao.deleteGlossaryEntry(entryId)
        }
    }

    suspend fun extractGlossaryProposals(
        jobId: Long,
        settings: AppSettings,
        onStatusMessage: (String) -> Unit
    ): Result<List<ProposedGlossaryTerm>> = withContext(Dispatchers.IO) {
        runCatching {
            val pages = dao.getPagesForJob(jobId)
                .sortedBy { it.pageIndex }
                .filter { it.status == PageStatus.DONE.name }
            val firstPagesBlocks = pages.mapNotNull { page ->
                val blocks = processor.deserializeOcrBlocks(page.ocrBlocksJson)
                if (blocks.isNotEmpty()) page.pageIndex to blocks else null
            }.take(4)

            if (firstPagesBlocks.isEmpty()) {
                throw IllegalStateException("Belum ada teks OCR yang terdeteksi pada halaman yang selesai.")
            }

            val glossary = dao.getGlossaryForJob(jobId)
            translationEngine.extractGlossaryProposals(
                firstPagesBlocks = firstPagesBlocks,
                existingGlossary = glossary,
                settings = settings,
                onStatusMessage = onStatusMessage
            )
        }
    }

    suspend fun fetchEnraiModels(apiKey: String): Result<List<String>> = runCatching {
        translationEngine.fetchEnraiModels(apiKey)
    }

    fun startBatchTranslation(
        jobId: Long,
        settings: AppSettings,
        retryFailedOnly: Boolean,
        overwriteEdited: Boolean
    ) {
        if (_translationState.value.isRunning) return

        activeTranslationJob = repoScope.launch {
            val jobWithPages = dao.getJobWithPages(jobId) ?: return@launch
            val allPages = jobWithPages.pages.sortedBy { it.pageIndex }
            val candidatePages = allPages.filter { page ->
                if (page.status != PageStatus.DONE.name) return@filter false
                val ocr = processor.deserializeOcrBlocks(page.ocrBlocksJson)
                if (ocr.isEmpty()) return@filter false
                if (retryFailedOnly) {
                    val st = runCatching { PageTranslationStatus.valueOf(page.pageTranslationStatus) }
                        .getOrDefault(PageTranslationStatus.NONE)
                    st == PageTranslationStatus.FAILED || st == PageTranslationStatus.NONE || st == PageTranslationStatus.PENDING
                } else {
                    true
                }
            }

            if (candidatePages.isEmpty()) {
                _translationState.value = TranslationBatchState(
                    activeJobId = jobId,
                    isRunning = false,
                    statusBanner = "Tidak ada halaman dengan teks OCR untuk diterjemahkan.",
                    donePages = 0,
                    totalPages = 0
                )
                return@launch
            }

            for (p in candidatePages) {
                dao.updatePageTranslationStatus(p.id, PageTranslationStatus.PENDING.name, null)
            }

            val glossary = dao.getGlossaryForJob(jobId)
            val total = candidatePages.size
            var doneInRun = 0
            dao.updateJobTranslationProgress(
                jobId = jobId,
                status = JobTranslationStatus.RUNNING.name,
                translatedPages = allPages.count { it.pageTranslationStatus == PageTranslationStatus.DONE.name }
            )

            _translationState.value = TranslationBatchState(
                activeJobId = jobId,
                isRunning = true,
                statusBanner = "Memulai terjemahan AI ($total halaman)...",
                donePages = 0,
                totalPages = total
            )

            val delayMs = run {
                val configuredSec = settings.translationDelaySeconds
                val minSec = if (settings.translationProvider == TranslationProvider.ENRAI) maxOf(configuredSec, 4) else configuredSec
                minSec * 1000L
            }

            try {
                for ((idx, pageItem) in candidatePages.withIndex()) {
                    val freshPage = dao.getPageById(pageItem.id) ?: continue
                    val ocrBlocks = processor.deserializeOcrBlocks(freshPage.ocrBlocksJson)
                    val existingLayers = processor.deserializeTextLayers(freshPage.textLayersJson)
                    val prevLines = collectPreviousPageLines(jobId, freshPage.pageIndex)

                    dao.updatePageTranslationStatus(freshPage.id, PageTranslationStatus.TRANSLATING.name, null)
                    _translationState.value = _translationState.value.copy(
                        statusBanner = "Menerjemahkan hal. ${freshPage.pageIndex + 1} (${idx + 1}/$total)...",
                        donePages = doneInRun
                    )

                    try {
                        val updatedLayers = translationEngine.translatePage(
                            page = freshPage,
                            ocrBlocks = ocrBlocks,
                            existingLayers = existingLayers,
                            glossary = glossary,
                            previousLines = prevLines,
                            settings = settings,
                            overwriteEdited = overwriteEdited,
                            onStatusMessage = { msg ->
                                _translationState.value = _translationState.value.copy(statusBanner = msg)
                            }
                        )
                        val layersJson = processor.serializeTextLayers(updatedLayers)
                        dao.updatePageTranslationResult(
                            pageId = freshPage.id,
                            textLayersJson = layersJson,
                            status = PageTranslationStatus.DONE.name,
                            error = null
                        )
                        doneInRun++
                        val totalTranslatedInJob = dao.getPagesForJob(jobId)
                            .count { it.pageTranslationStatus == PageTranslationStatus.DONE.name }
                        dao.updateJobTranslationProgress(
                            jobId = jobId,
                            status = JobTranslationStatus.RUNNING.name,
                            translatedPages = totalTranslatedInJob
                        )
                        _translationState.value = _translationState.value.copy(donePages = doneInRun)
                    } catch (e: RateLimitExceededException) {
                        dao.updatePageTranslationStatus(
                            freshPage.id,
                            PageTranslationStatus.FAILED.name,
                            e.message
                        )
                        val totalTranslatedInJob = dao.getPagesForJob(jobId)
                            .count { it.pageTranslationStatus == PageTranslationStatus.DONE.name }
                        dao.updateJobTranslationProgress(
                            jobId = jobId,
                            status = JobTranslationStatus.PAUSED_RATE_LIMIT.name,
                            translatedPages = totalTranslatedInJob
                        )
                        _translationState.value = TranslationBatchState(
                            activeJobId = jobId,
                            isRunning = false,
                            statusBanner = e.message ?: "Batas rate API tercapai. Terjemahan dijeda.",
                            isRateLimitedStop = true,
                            donePages = doneInRun,
                            totalPages = total
                        )
                        return@launch
                    } catch (e: CancellationException) {
                        dao.updatePageTranslationStatus(freshPage.id, PageTranslationStatus.NONE.name, null)
                        throw e
                    } catch (e: Exception) {
                        val msg = e.localizedMessage ?: e.message ?: "Gagal menerjemahkan halaman"
                        dao.updatePageTranslationStatus(freshPage.id, PageTranslationStatus.FAILED.name, msg)
                    }

                    if (idx < candidatePages.lastIndex && delayMs > 0L) {
                        _translationState.value = _translationState.value.copy(
                            statusBanner = "Jeda ${delayMs / 1000} detik sebelum halaman berikutnya..."
                        )
                        delay(delayMs)
                    }
                }

                val latestPages = dao.getPagesForJob(jobId)
                val failedCount = latestPages.count { it.pageTranslationStatus == PageTranslationStatus.FAILED.name }
                val totalTranslatedInJob = latestPages.count { it.pageTranslationStatus == PageTranslationStatus.DONE.name }
                val finalStatus = if (failedCount > 0) {
                    JobTranslationStatus.PARTIAL_FAILED
                } else {
                    JobTranslationStatus.DONE
                }
                dao.updateJobTranslationProgress(jobId, finalStatus.name, totalTranslatedInJob)

                _translationState.value = TranslationBatchState(
                    activeJobId = jobId,
                    isRunning = false,
                    statusBanner = if (failedCount == 0) {
                        "Terjemahan AI selesai! $doneInRun halaman berhasil."
                    } else {
                        "$doneInRun selesai, $failedCount halaman gagal. Ketuk 'Ulangi Gagal' untuk mencoba lagi."
                    },
                    donePages = doneInRun,
                    totalPages = total
                )
            } catch (_: CancellationException) {
                val totalTranslatedInJob = dao.getPagesForJob(jobId)
                    .count { it.pageTranslationStatus == PageTranslationStatus.DONE.name }
                dao.updateJobTranslationProgress(jobId, JobTranslationStatus.CANCELLED.name, totalTranslatedInJob)
                _translationState.value = TranslationBatchState(
                    activeJobId = jobId,
                    isRunning = false,
                    statusBanner = "Terjemahan AI dibatalkan.",
                    donePages = doneInRun,
                    totalPages = total
                )
            }
        }
    }

    fun cancelBatchTranslation() {
        activeTranslationJob?.cancel()
        activeTranslationJob = null
    }

    suspend fun translateSinglePage(
        pageId: Long,
        settings: AppSettings,
        overwriteEdited: Boolean,
        onStatusMessage: (String) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val page = dao.getPageById(pageId)
                ?: throw IllegalStateException("Halaman tidak ditemukan.")
            val ocrBlocks = processor.deserializeOcrBlocks(page.ocrBlocksJson)
            if (ocrBlocks.isEmpty()) {
                throw IllegalStateException("Tidak ada blok teks OCR pada halaman ini.")
            }
            val existingLayers = processor.deserializeTextLayers(page.textLayersJson)
            val glossary = dao.getGlossaryForJob(page.jobId)
            val prevLines = collectPreviousPageLines(page.jobId, page.pageIndex)

            dao.updatePageTranslationStatus(page.id, PageTranslationStatus.TRANSLATING.name, null)
            try {
                val updated = translationEngine.translatePage(
                    page = page,
                    ocrBlocks = ocrBlocks,
                    existingLayers = existingLayers,
                    glossary = glossary,
                    previousLines = prevLines,
                    settings = settings,
                    overwriteEdited = overwriteEdited,
                    onStatusMessage = onStatusMessage
                )
                dao.updatePageTranslationResult(
                    pageId = page.id,
                    textLayersJson = processor.serializeTextLayers(updated),
                    status = PageTranslationStatus.DONE.name,
                    error = null
                )
                val jobPages = dao.getPagesForJob(page.jobId)
                val doneCount = jobPages.count { it.pageTranslationStatus == PageTranslationStatus.DONE.name }
                val jobStatus = if (doneCount > 0) JobTranslationStatus.DONE.name else JobTranslationStatus.NONE.name
                dao.updateJobTranslationProgress(page.jobId, jobStatus, doneCount)
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: e.message ?: "Gagal menerjemahkan halaman."
                dao.updatePageTranslationStatus(page.id, PageTranslationStatus.FAILED.name, msg)
                throw e
            }
        }
    }

    suspend fun retranslateSingleBlock(
        pageId: Long,
        blockId: String,
        settings: AppSettings,
        onStatusMessage: (String) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val page = dao.getPageById(pageId)
                ?: throw IllegalStateException("Halaman tidak ditemukan.")
            val ocrBlocks = processor.deserializeOcrBlocks(page.ocrBlocksJson)
            val targetBlock = ocrBlocks.firstOrNull { it.id == blockId }
                ?: throw IllegalStateException("Blok OCR tidak ditemukan.")
            val existingLayers = processor.deserializeTextLayers(page.textLayersJson)
            val glossary = dao.getGlossaryForJob(page.jobId)
            val prevLines = collectPreviousPageLines(page.jobId, page.pageIndex)

            val updated = translationEngine.retranslateSingleBlock(
                page = page,
                targetBlock = targetBlock,
                allOcrBlocks = ocrBlocks,
                existingLayers = existingLayers,
                glossary = glossary,
                previousLines = prevLines,
                settings = settings,
                onStatusMessage = onStatusMessage
            )
            dao.updatePageTranslationResult(
                pageId = page.id,
                textLayersJson = processor.serializeTextLayers(updated),
                status = PageTranslationStatus.DONE.name,
                error = null
            )
        }
    }

    private suspend fun collectPreviousPageLines(jobId: Long, currentPageIndex: Int): List<String> {
        val jobPages = dao.getPagesForJob(jobId).sortedBy { it.pageIndex }
        val prevPage = jobPages.lastOrNull { it.pageIndex < currentPageIndex } ?: return emptyList()
        val prevLayers = processor.deserializeTextLayers(prevPage.textLayersJson)
        return prevLayers
            .map { it.text.trim() }
            .filter { it.isNotBlank() }
            .takeLast(5)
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
        withContext(Dispatchers.IO) {
            val jobWithPages = dao.getJobWithPages(jobId)
            val pages = jobWithPages?.pages.orEmpty()
            cleanupJobCache(jobId, pages)
            for (page in pages) {
                BitmapUtils.deleteFileQuietly(page.originalLocalPath)
                BitmapUtils.deleteFileQuietly(page.resultPath)
                runCatching {
                    File(context.filesDir, "crops/page_${page.id}").deleteRecursively()
                }
            }
            dao.deleteJob(jobId)
        }
        if (_batchState.value.activeJobId == jobId) {
            _batchState.value = BatchQueueState()
        }
    }

    private fun cleanupJobCache(jobId: Long, pages: List<PageResult>) {
        for (page in pages) {
            BitmapUtils.deleteFileQuietly(page.cachedInputPath)
        }
        runCatching {
            File(context.cacheDir, "picked_jobs/job_$jobId").deleteRecursively()
        }
    }
}
