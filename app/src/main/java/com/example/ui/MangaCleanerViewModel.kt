package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettings
import com.example.data.local.JobWithPages
import com.example.data.local.MangaCleanerDatabase
import com.example.data.local.PageResult
import com.example.data.local.SettingsRepository
import com.example.data.model.CleanMode
import com.example.data.model.DetectedTextBlock
import com.example.data.model.PageStatus
import com.example.data.repository.BatchQueueState
import com.example.data.repository.MangaCleanerRepository
import com.example.domain.pipeline.BitmapUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class MangaCleanerViewModel(application: Application) : AndroidViewModel(application) {

    private val database = MangaCleanerDatabase.getInstance(application)
    private val settingsRepository = SettingsRepository(application)
    private val repository = MangaCleanerRepository(application, database.mangaCleanerDao())

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AppSettings()
        )

    private val _selectedMode = MutableStateFlow<CleanMode?>(null)
    val effectiveMode: StateFlow<CleanMode> = settings
        .flatMapLatest { s ->
            _selectedMode.map { override -> override ?: s.defaultMode }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = CleanMode.BUBBLE_ONLY
        )

    val batchState: StateFlow<BatchQueueState> = repository.batchState

    val activeJob: StateFlow<JobWithPages?> = batchState
        .map { it.activeJobId }
        .flatMapLatest { jobId ->
            if (jobId == null) flowOf(null) else repository.observeJob(jobId)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null
        )

    val historyJobs: StateFlow<List<JobWithPages>> = repository.observeAllJobs()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _isRecomposingBlock = MutableStateFlow(false)
    val isRecomposingBlock: StateFlow<Boolean> = _isRecomposingBlock.asStateFlow()

    private val _resultVersion = MutableStateFlow(0L)
    val resultVersion: StateFlow<Long> = _resultVersion.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

    fun setMode(mode: CleanMode) {
        _selectedMode.value = mode
    }

    fun onImagesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val currentJobId = batchState.value.activeJobId
            val isRunning = batchState.value.isRunning
            val activeHasOnlyPending = activeJob.value?.pages?.all {
                it.status == PageStatus.PENDING.name
            } == true

            if (currentJobId != null && !isRunning && activeHasOnlyPending) {
                repository.appendPagesToJob(currentJobId, uris)
                _uiMessages.tryEmit("${uris.size} halaman ditambahkan ke antrean.")
            } else {
                val mode = effectiveMode.value
                repository.createBatchJob(uris, mode)
            }
        }
    }

    fun startBatch() {
        val jobId = batchState.value.activeJobId ?: return
        val mode = effectiveMode.value
        val currentSettings = settings.value
        repository.startOrResumeBatch(
            jobId = jobId,
            mode = mode,
            settings = currentSettings,
            retryFailedOnly = false
        )
    }

    fun retryFailed(jobId: Long? = batchState.value.activeJobId) {
        val targetId = jobId ?: return
        val mode = effectiveMode.value
        repository.setActiveJob(targetId)
        repository.startOrResumeBatch(
            jobId = targetId,
            mode = mode,
            settings = settings.value,
            retryFailedOnly = true
        )
    }

    fun cancelBatch() {
        repository.cancelBatch()
    }

    fun clearActiveQueue() {
        if (!batchState.value.isRunning) {
            repository.setActiveJob(null)
        }
    }

    fun openJobInCleaner(jobWithPages: JobWithPages) {
        if (batchState.value.isRunning) {
            _uiMessages.tryEmit("Hentikan antrean aktif terlebih dahulu.")
            return
        }
        _selectedMode.value = CleanMode.fromName(jobWithPages.job.mode)
        repository.setActiveJob(jobWithPages.job.id)
    }

    fun deleteJob(jobId: Long) {
        viewModelScope.launch {
            repository.deleteJob(jobId)
            _uiMessages.tryEmit("Riwayat pekerjaan dihapus.")
        }
    }

    fun observePage(pageId: Long) = repository.observePage(pageId)

    fun parseBlocks(page: PageResult?): List<DetectedTextBlock> {
        return repository.processor.deserializeBlocks(page?.blocksJson)
    }

    fun toggleTextBlock(pageId: Long, blockId: String) {
        if (_isRecomposingBlock.value) return
        viewModelScope.launch {
            _isRecomposingBlock.value = true
            val result = repository.toggleBlockAndRecompose(
                pageId = pageId,
                blockId = blockId,
                settings = settings.value,
                onStatusMessage = { msg -> _uiMessages.tryEmit(msg) }
            )
            _isRecomposingBlock.value = false
            result.onSuccess {
                _resultVersion.value = System.currentTimeMillis()
            }.onFailure { err ->
                _uiMessages.tryEmit(err.localizedMessage ?: "Gagal memperbarui blok teks.")
            }
        }
    }

    fun savePageToGallery(page: PageResult) {
        val path = page.resultPath ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                BitmapUtils.saveToPicturesMangaCleaner(
                    context = getApplication(),
                    sourcePngPath = path,
                    displayName = "MangaCleaner_Hal${page.pageIndex + 1}_${page.id}.png"
                )
            }
            res.onSuccess { savedLoc ->
                _uiMessages.tryEmit("Disimpan ke $savedLoc")
            }.onFailure { err ->
                _uiMessages.tryEmit(err.localizedMessage ?: "Gagal menyimpan ke galeri.")
            }
        }
    }

    fun saveJobPagesToGallery(pages: List<PageResult>) {
        val donePages = pages.filter { it.status == PageStatus.DONE.name && !it.resultPath.isNullOrBlank() }
        if (donePages.isEmpty()) {
            _uiMessages.tryEmit("Belum ada halaman selesai untuk disimpan.")
            return
        }
        viewModelScope.launch {
            var successCount = 0
            withContext(Dispatchers.IO) {
                for (page in donePages) {
                    val path = page.resultPath ?: continue
                    val res = BitmapUtils.saveToPicturesMangaCleaner(
                        context = getApplication(),
                        sourcePngPath = path,
                        displayName = "MangaCleaner_Hal${page.pageIndex + 1}_${page.id}.png"
                    )
                    if (res.isSuccess) successCount++
                }
            }
            _uiMessages.tryEmit("$successCount dari ${donePages.size} halaman disimpan ke Pictures/MangaCleaner.")
        }
    }

    fun buildShareIntent(paths: List<String>): Intent? {
        return BitmapUtils.createShareIntent(getApplication(), paths)
    }

    fun saveApiKey(key: String) {
        viewModelScope.launch {
            settingsRepository.updateApiKey(key)
            _uiMessages.tryEmit("API Key Gemini disimpan.")
        }
    }

    fun saveGeminiModel(model: String) {
        viewModelScope.launch {
            settingsRepository.updateGeminiModel(model)
            _uiMessages.tryEmit("Model Gemini diperbarui.")
        }
    }

    fun saveDefaultMode(mode: CleanMode) {
        viewModelScope.launch {
            settingsRepository.updateDefaultMode(mode)
            _selectedMode.value = mode
            _uiMessages.tryEmit("Mode default diubah ke ${mode.titleId}.")
        }
    }

    fun saveMaxImageSize(size: Int) {
        viewModelScope.launch {
            settingsRepository.updateMaxImageSize(size)
            _uiMessages.tryEmit("Ukuran maksimal gambar diatur ke ${size}px.")
        }
    }
}
