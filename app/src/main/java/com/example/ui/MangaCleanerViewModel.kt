package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettings
import com.example.data.local.GlossaryEntry
import com.example.data.local.JobWithPages
import com.example.data.local.MangaCleanerDatabase
import com.example.data.local.PageResult
import com.example.data.local.SettingsRepository
import com.example.data.model.CleanMode
import com.example.data.model.DetectedTextBlock
import com.example.data.model.OcrBlock
import com.example.data.model.PageStatus
import com.example.data.model.ProposedGlossaryTerm
import com.example.data.model.ReadingOrder
import com.example.data.model.SourceLanguage
import com.example.data.model.TextLayer
import com.example.data.model.TranslationLayerStatus
import com.example.data.model.TranslationProvider
import com.example.data.model.TranslationTone
import com.example.data.repository.BatchQueueState
import com.example.data.repository.MangaCleanerRepository
import com.example.data.repository.TranslationBatchState
import com.example.domain.pipeline.BitmapUtils
import com.example.domain.pipeline.MangaTextExporter
import com.example.ui.editor.EditorFontManager
import com.example.ui.editor.EditorFontOption
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class MangaCleanerViewModel(application: Application) : AndroidViewModel(application) {

    private val database = MangaCleanerDatabase.getInstance(application)
    private val settingsRepository = SettingsRepository(application)
    val fontManager = EditorFontManager(application)
    private val repository = MangaCleanerRepository(application, database.mangaCleanerDao(), fontManager)

    init {
        viewModelScope.launch {
            fontManager.loadAndVerifyFonts()
        }
    }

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

    private val _isExportingTranslation = MutableStateFlow(false)
    val isExportingTranslation: StateFlow<Boolean> = _isExportingTranslation.asStateFlow()

    val translationState: StateFlow<TranslationBatchState> = repository.translationState

    private val reviewEditMutex = Mutex()
    private val _translatingSinglePageId = MutableStateFlow<Long?>(null)
    val translatingSinglePageId: StateFlow<Long?> = _translatingSinglePageId.asStateFlow()

    private val _retranslatingBlockId = MutableStateFlow<String?>(null)
    val retranslatingBlockId: StateFlow<String?> = _retranslatingBlockId.asStateFlow()

    private val _isFetchingEnraiModels = MutableStateFlow(false)
    val isFetchingEnraiModels: StateFlow<Boolean> = _isFetchingEnraiModels.asStateFlow()

    private val _extractingGlossaryJobId = MutableStateFlow<Long?>(null)
    val extractingGlossaryJobId: StateFlow<Long?> = _extractingGlossaryJobId.asStateFlow()

    private val _proposedGlossaryTerms = MutableStateFlow<Pair<Long, List<ProposedGlossaryTerm>>?>(null)
    val proposedGlossaryTerms: StateFlow<Pair<Long, List<ProposedGlossaryTerm>>?> = _proposedGlossaryTerms.asStateFlow()

    val editorFonts: StateFlow<List<EditorFontOption>> = fontManager.fonts
    val googleFontNotice: StateFlow<String?> = fontManager.googleFontNotice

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

    fun observeJob(jobId: Long) = repository.observeJob(jobId)

    fun saveReaderScrollPosition(jobId: Long, pageIndex: Int, scrollOffset: Int) {
        viewModelScope.launch {
            repository.saveReaderScrollPosition(jobId, pageIndex, scrollOffset)
        }
    }

    fun parseBlocks(page: PageResult?): List<DetectedTextBlock> {
        return repository.processor.deserializeBlocks(page?.blocksJson)
    }

    fun parseOcrBlocks(page: PageResult?): List<OcrBlock> {
        return repository.processor.deserializeOcrBlocks(page?.ocrBlocksJson)
    }

    fun parseTextLayers(page: PageResult?): List<TextLayer> {
        return repository.processor.deserializeTextLayers(page?.textLayersJson)
    }

    fun serializeTextLayers(layers: List<TextLayer>): String {
        return repository.processor.serializeTextLayers(layers)
    }

    fun autosaveTextLayers(pageId: Long, layers: List<TextLayer>) {
        viewModelScope.launch {
            repository.saveTextLayers(pageId, repository.processor.serializeTextLayers(layers))
        }
    }

    fun importCustomFont(uri: Uri, onImported: (EditorFontOption) -> Unit = {}) {
        viewModelScope.launch {
            val result = fontManager.importFontFromUri(uri)
            result.onSuccess { option ->
                _uiMessages.tryEmit("Font '${option.displayName}' berhasil diimpor.")
                onImported(option)
            }.onFailure { err ->
                _uiMessages.tryEmit(err.localizedMessage ?: "Gagal mengimpor file font.")
            }
        }
    }

    fun exportTranslatedPage(page: PageResult, layers: List<TextLayer>) {
        if (_isExportingTranslation.value) return
        viewModelScope.launch {
            _isExportingTranslation.value = true
            repository.saveTextLayers(page.id, repository.processor.serializeTextLayers(layers))
            val result = MangaTextExporter.exportPagesSequentially(
                context = getApplication(),
                pagesWithLayers = listOf(page to layers),
                fontManager = fontManager
            )
            _isExportingTranslation.value = false
            result.onSuccess { paths ->
                val target = paths.firstOrNull() ?: "Pictures/MangaCleaner/Translated"
                _uiMessages.tryEmit("Terjemahan diekspor ke $target")
            }.onFailure { err ->
                _uiMessages.tryEmit(err.localizedMessage ?: "Gagal mengekspor halaman terjemahan.")
            }
        }
    }

    fun exportAllEditedPagesInJob(jobId: Long) {
        if (_isExportingTranslation.value) return
        viewModelScope.launch {
            _isExportingTranslation.value = true
            val jobPages = repository.getPagesForJob(jobId)
                .sortedBy { it.pageIndex }
                .filter { it.status == PageStatus.DONE.name }
                .mapNotNull { page ->
                    val layers = repository.processor.deserializeTextLayers(page.textLayersJson)
                    if (layers.isNotEmpty()) page to layers else null
                }

            if (jobPages.isEmpty()) {
                _isExportingTranslation.value = false
                _uiMessages.tryEmit("Belum ada halaman dengan layer teks terjemahan untuk diekspor.")
                return@launch
            }

            val result = MangaTextExporter.exportPagesSequentially(
                context = getApplication(),
                pagesWithLayers = jobPages,
                fontManager = fontManager
            )
            _isExportingTranslation.value = false
            result.onSuccess { paths ->
                _uiMessages.tryEmit("${paths.size} halaman terjemahan diekspor ke Pictures/MangaCleaner/Translated.")
            }.onFailure { err ->
                _uiMessages.tryEmit(err.localizedMessage ?: "Gagal mengekspor halaman terjemahan.")
            }
        }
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

    fun saveTranslationProvider(provider: TranslationProvider) {
        viewModelScope.launch {
            settingsRepository.updateTranslationProvider(provider)
            _uiMessages.tryEmit("Penyedia terjemahan diatur ke ${provider.labelId}.")
        }
    }

    fun saveSourceLanguage(language: SourceLanguage) {
        viewModelScope.launch {
            settingsRepository.updateSourceLanguage(language)
        }
    }

    fun saveTargetLanguage(language: String) {
        viewModelScope.launch {
            settingsRepository.updateTargetLanguage(language)
            _uiMessages.tryEmit("Bahasa target disimpan.")
        }
    }

    fun saveTranslationTone(tone: TranslationTone) {
        viewModelScope.launch {
            settingsRepository.updateTranslationTone(tone)
        }
    }

    fun saveReadingOrder(order: ReadingOrder) {
        viewModelScope.launch {
            settingsRepository.updateReadingOrder(order)
        }
    }

    fun saveSendImageForTranslation(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateSendImageForTranslation(enabled)
        }
    }

    fun saveTranslationDelaySeconds(seconds: Int) {
        viewModelScope.launch {
            settingsRepository.updateTranslationDelaySeconds(seconds)
            _uiMessages.tryEmit("Jeda antar permintaan diatur ke ${seconds.coerceIn(0, 60)} detik.")
        }
    }

    fun saveEnraiApiKey(apiKey: String) {
        viewModelScope.launch {
            settingsRepository.updateEnraiApiKey(apiKey)
            _uiMessages.tryEmit("API Key Enrai disimpan.")
        }
    }

    fun saveEnraiModel(model: String) {
        viewModelScope.launch {
            settingsRepository.updateEnraiModel(model)
            _uiMessages.tryEmit("Model Enrai diperbarui.")
        }
    }

    fun fetchEnraiModels(draftApiKey: String? = null) {
        if (_isFetchingEnraiModels.value) return
        val key = (draftApiKey ?: settings.value.enraiApiKey).trim()
        if (key.isBlank()) {
            _uiMessages.tryEmit("Masukkan API Key Enrai terlebih dahulu.")
            return
        }
        val now = System.currentTimeMillis()
        val elapsedMs = now - settings.value.enraiModelsFetchedAtMs
        if (elapsedMs in 0 until 60_000L) {
            val remainingSec = ((60_000L - elapsedMs) / 1000L).coerceAtLeast(1L)
            _uiMessages.tryEmit("Tunggu $remainingSec detik sebelum mengambil daftar model lagi.")
            return
        }
        viewModelScope.launch {
            _isFetchingEnraiModels.value = true
            if (!draftApiKey.isNullOrBlank() && draftApiKey.trim() != settings.value.enraiApiKey) {
                settingsRepository.updateEnraiApiKey(key)
            }
            val res = repository.fetchEnraiModels(key)
            _isFetchingEnraiModels.value = false
            res.onSuccess { models ->
                settingsRepository.updateEnraiModelCache(models, System.currentTimeMillis())
                _uiMessages.tryEmit("${models.size} model Enrai ditemukan.")
            }.onFailure { err ->
                _uiMessages.tryEmit(err.localizedMessage ?: "Gagal mengambil daftar model Enrai.")
            }
        }
    }

    fun sortOcrBlocks(blocks: List<OcrBlock>): List<OcrBlock> {
        return repository.translationEngine.sortOcrBlocksByReadingOrder(
            blocks = blocks,
            readingOrder = settings.value.readingOrder
        )
    }

    fun estimateBatchTranslation(jobWithPages: JobWithPages?, retryFailedOnly: Boolean = false): Pair<Int, Boolean> {
        if (jobWithPages == null) return 0 to false
        val candidates = jobWithPages.pages
            .sortedBy { it.pageIndex }
            .filter { page ->
                if (page.status != PageStatus.DONE.name) return@filter false
                if (parseOcrBlocks(page).isEmpty()) return@filter false
                if (retryFailedOnly) {
                    val st = page.pageTranslationStatus
                    st == com.example.data.model.PageTranslationStatus.FAILED.name ||
                        st == com.example.data.model.PageTranslationStatus.NONE.name ||
                        st == com.example.data.model.PageTranslationStatus.PENDING.name
                } else {
                    true
                }
            }
        val hasEdited = candidates.any { page ->
            parseTextLayers(page).any { it.translationStatus == TranslationLayerStatus.EDITED }
        }
        return candidates.size to hasEdited
    }

    fun pageHasEditedLayers(page: PageResult?): Boolean {
        return parseTextLayers(page).any { it.translationStatus == TranslationLayerStatus.EDITED }
    }

    fun startBatchTranslation(jobId: Long, retryFailedOnly: Boolean = false, overwriteEdited: Boolean = false) {
        repository.startBatchTranslation(
            jobId = jobId,
            settings = settings.value,
            retryFailedOnly = retryFailedOnly,
            overwriteEdited = overwriteEdited
        )
    }

    fun cancelBatchTranslation() {
        repository.cancelBatchTranslation()
    }

    fun translateSinglePage(pageId: Long, overwriteEdited: Boolean) {
        if (_translatingSinglePageId.value != null) return
        viewModelScope.launch {
            _translatingSinglePageId.value = pageId
            val res = repository.translateSinglePage(
                pageId = pageId,
                settings = settings.value,
                overwriteEdited = overwriteEdited,
                onStatusMessage = { msg -> _uiMessages.tryEmit(msg) }
            )
            _translatingSinglePageId.value = null
            res.onSuccess {
                _uiMessages.tryEmit("Halaman berhasil diterjemahkan AI.")
            }.onFailure { err ->
                _uiMessages.tryEmit(err.localizedMessage ?: "Gagal menerjemahkan halaman.")
            }
        }
    }

    fun retranslateSingleBlock(pageId: Long, blockId: String) {
        if (_retranslatingBlockId.value != null) return
        viewModelScope.launch {
            _retranslatingBlockId.value = blockId
            val res = repository.retranslateSingleBlock(
                pageId = pageId,
                blockId = blockId,
                settings = settings.value,
                onStatusMessage = { msg -> _uiMessages.tryEmit(msg) }
            )
            _retranslatingBlockId.value = null
            res.onSuccess {
                _uiMessages.tryEmit("Blok teks berhasil diterjemahkan ulang.")
            }.onFailure { err ->
                _uiMessages.tryEmit(err.localizedMessage ?: "Gagal menerjemahkan ulang blok.")
            }
        }
    }

    fun updateReviewBlockText(pageId: Long, block: OcrBlock, newText: String) {
        viewModelScope.launch {
            reviewEditMutex.withLock {
                val page = repository.getPage(pageId) ?: return@launch
                val currentLayers = parseTextLayers(page)
                val idx = currentLayers.indexOfFirst { it.sourceBlockId == block.id }
                val updatedLayers = if (idx >= 0) {
                    val cur = currentLayers[idx]
                    val nextStatus = when {
                        cur.aiGenerated -> {
                            if (newText.trim() == cur.aiOriginalText?.trim()) {
                                TranslationLayerStatus.DONE
                            } else {
                                TranslationLayerStatus.EDITED
                            }
                        }
                        newText.isNotBlank() -> TranslationLayerStatus.EDITED
                        else -> TranslationLayerStatus.NONE
                    }
                    currentLayers.toMutableList().apply {
                        set(idx, cur.copy(text = newText, translationStatus = nextStatus))
                    }
                } else {
                    val w = (block.right - block.left).coerceIn(0.10f, 0.92f)
                    val h = (block.bottom - block.top).coerceIn(0.05f, 0.85f)
                    val defaultFontKey = fontManager.fonts.value.firstOrNull()?.key ?: "comic_neue"
                    val effW = max(page.imageWidth, 1000)
                    val effH = max(page.imageHeight, 1000)
                    val fontOpt = fontManager.getFontOption(defaultFontKey)
                    val fitted = if (newText.isNotBlank()) {
                        MangaTextExporter.computeAutoFitFontSize(
                            text = newText,
                            boxWidthPx = (w * effW).roundToInt().coerceAtLeast(24),
                            boxHeightPx = (h * effH).roundToInt().coerceAtLeast(24),
                            imageWidthPx = effW,
                            typeface = fontOpt.typeface,
                            bold = false,
                            italic = false,
                            lineSpacing = 1.15f
                        )
                    } else {
                        22f
                    }
                    currentLayers + TextLayer(
                        id = UUID.randomUUID().toString(),
                        text = newText,
                        originalText = block.text,
                        sourceBlockId = block.id,
                        aiOriginalText = null,
                        aiGenerated = false,
                        translationStatus = if (newText.isNotBlank()) TranslationLayerStatus.EDITED else TranslationLayerStatus.NONE,
                        x = block.left.coerceIn(0f, 0.96f),
                        y = block.top.coerceIn(0f, 0.96f),
                        width = w,
                        height = h,
                        fontKey = defaultFontKey,
                        fontSize = fitted
                    )
                }
                repository.saveTextLayers(pageId, serializeTextLayers(updatedLayers))
            }
        }
    }

    fun restoreAiTextForBlock(pageId: Long, blockId: String) {
        viewModelScope.launch {
            reviewEditMutex.withLock {
                val page = repository.getPage(pageId) ?: return@launch
                val currentLayers = parseTextLayers(page)
                val idx = currentLayers.indexOfFirst { it.sourceBlockId == blockId }
                if (idx < 0) return@launch
                val cur = currentLayers[idx]
                val aiText = cur.aiOriginalText ?: return@launch
                val effW = max(page.imageWidth, 1000)
                val effH = max(page.imageHeight, 1000)
                val fontOpt = fontManager.getFontOption(cur.fontKey)
                val fitted = if (aiText.isNotBlank()) {
                    MangaTextExporter.computeAutoFitFontSize(
                        text = aiText,
                        boxWidthPx = (cur.width * effW).roundToInt().coerceAtLeast(24),
                        boxHeightPx = (cur.height * effH).roundToInt().coerceAtLeast(24),
                        imageWidthPx = effW,
                        typeface = fontOpt.typeface,
                        bold = cur.bold,
                        italic = cur.italic,
                        lineSpacing = cur.lineSpacing
                    )
                } else {
                    cur.fontSize
                }
                val updated = currentLayers.toMutableList().apply {
                    set(
                        idx,
                        cur.copy(
                            text = aiText,
                            fontSize = fitted,
                            translationStatus = if (aiText.isNotBlank()) TranslationLayerStatus.DONE else TranslationLayerStatus.NONE
                        )
                    )
                }
                repository.saveTextLayers(pageId, serializeTextLayers(updated))
                _uiMessages.tryEmit("Teks dikembalikan ke versi AI awal.")
            }
        }
    }

    fun observeGlossary(jobId: Long) = repository.observeGlossary(jobId)

    fun addGlossaryTerm(jobId: Long, sourceTerm: String, targetTerm: String, note: String) {
        if (sourceTerm.isBlank() || targetTerm.isBlank()) return
        viewModelScope.launch {
            repository.addGlossaryEntry(jobId, sourceTerm, targetTerm, note)
            _uiMessages.tryEmit("Istilah glosarium ditambahkan.")
        }
    }

    fun updateGlossaryTerm(entry: GlossaryEntry) {
        if (entry.sourceTerm.isBlank() || entry.targetTerm.isBlank()) return
        viewModelScope.launch {
            repository.updateGlossaryEntry(entry)
            _uiMessages.tryEmit("Istilah glosarium diperbarui.")
        }
    }

    fun deleteGlossaryTerm(entryId: Long) {
        viewModelScope.launch {
            repository.deleteGlossaryEntry(entryId)
            _uiMessages.tryEmit("Istilah glosarium dihapus.")
        }
    }

    fun extractGlossaryTerms(jobId: Long) {
        if (_extractingGlossaryJobId.value != null) return
        viewModelScope.launch {
            _extractingGlossaryJobId.value = jobId
            val res = repository.extractGlossaryProposals(
                jobId = jobId,
                settings = settings.value,
                onStatusMessage = { msg -> _uiMessages.tryEmit(msg) }
            )
            _extractingGlossaryJobId.value = null
            res.onSuccess { terms ->
                if (terms.isEmpty()) {
                    _uiMessages.tryEmit("Tidak ditemukan istilah baru untuk diekstrak.")
                    _proposedGlossaryTerms.value = null
                } else {
                    _proposedGlossaryTerms.value = jobId to terms
                    _uiMessages.tryEmit("${terms.size} usulan istilah ditemukan. Konfirmasi satu per satu.")
                }
            }.onFailure { err ->
                _uiMessages.tryEmit(err.localizedMessage ?: "Gagal mengekstrak glosarium.")
            }
        }
    }

    fun confirmProposedGlossaryTerm(jobId: Long, term: ProposedGlossaryTerm) {
        viewModelScope.launch {
            repository.addGlossaryEntry(jobId, term.sourceTerm, term.targetTerm, term.note)
            val current = _proposedGlossaryTerms.value
            if (current != null && current.first == jobId) {
                val remaining = current.second.filterNot { it == term }
                _proposedGlossaryTerms.value = if (remaining.isEmpty()) null else jobId to remaining
            }
        }
    }

    fun dismissProposedGlossaryTerm(jobId: Long, term: ProposedGlossaryTerm) {
        val current = _proposedGlossaryTerms.value
        if (current != null && current.first == jobId) {
            val remaining = current.second.filterNot { it == term }
            _proposedGlossaryTerms.value = if (remaining.isEmpty()) null else jobId to remaining
        }
    }

    fun clearProposedGlossaryTerms() {
        _proposedGlossaryTerms.value = null
    }
}
