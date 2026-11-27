package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.JobWithPages
import com.example.data.local.PageResult
import com.example.data.model.OcrBlock
import com.example.data.model.PageStatus
import com.example.data.model.PageTranslationStatus
import com.example.data.model.TextAlignOption
import com.example.data.model.TextLayer
import com.example.data.model.TranslationLayerStatus
import com.example.data.repository.TranslationBatchState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.editor.EditorFontManager
import com.example.ui.theme.MangaBackground
import com.example.ui.theme.MangaError
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaPrimaryContainer
import com.example.ui.theme.MangaSuccess
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant
import com.example.ui.theme.MangaWarning
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

private sealed interface ReviewConfirmAction {
    data class TranslateAll(val requestCount: Int, val hasEdited: Boolean) : ReviewConfirmAction
    data class RetranslatePage(val pageId: Long, val hasEdited: Boolean) : ReviewConfirmAction
}

@Composable
fun ReviewScreen(
    jobWithPages: JobWithPages?,
    initialFocusPageId: Long?,
    translationBatchState: TranslationBatchState,
    translatingSinglePageId: Long?,
    retranslatingBlockId: String?,
    fontManager: EditorFontManager,
    parseOcrBlocks: (PageResult?) -> List<OcrBlock>,
    sortOcrBlocks: (List<OcrBlock>) -> List<OcrBlock>,
    parseTextLayers: (PageResult?) -> List<TextLayer>,
    estimateBatchTranslation: (JobWithPages?, Boolean) -> Pair<Int, Boolean>,
    onUpdateBlockText: (pageId: Long, block: OcrBlock, newText: String) -> Unit,
    onRetranslateBlock: (pageId: Long, blockId: String) -> Unit,
    onRestoreAiText: (pageId: Long, blockId: String) -> Unit,
    onTranslateSinglePage: (pageId: Long, overwriteEdited: Boolean) -> Unit,
    onStartBatchTranslation: (jobId: Long, retryFailedOnly: Boolean, overwriteEdited: Boolean) -> Unit,
    onCancelBatchTranslation: () -> Unit,
    onOpenEditor: (pageId: Long) -> Unit,
    onOpenGlossary: (jobId: Long) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val donePages = remember(jobWithPages?.pages) {
        jobWithPages?.pages
            ?.filter { it.status == PageStatus.DONE.name }
            ?.sortedBy { it.pageIndex }
            .orEmpty()
    }

    var currentPageIdx by remember(jobWithPages?.job?.id, initialFocusPageId) {
        val idx = if (initialFocusPageId != null) {
            donePages.indexOfFirst { it.id == initialFocusPageId }.coerceAtLeast(0)
        } else {
            0
        }
        mutableIntStateOf(idx)
    }

    LaunchedEffect(donePages.size) {
        if (currentPageIdx >= donePages.size && donePages.isNotEmpty()) {
            currentPageIdx = donePages.lastIndex
        }
    }

    val currentPage = donePages.getOrNull(currentPageIdx)
    var selectedBlockId by remember(currentPage?.id) { mutableStateOf<String?>(null) }
    var showPreview by remember { mutableStateOf(true) }
    var pendingConfirm by remember { mutableStateOf<ReviewConfirmAction?>(null) }

    val sortedOcrBlocks = remember(currentPage?.ocrBlocksJson, currentPage?.id) {
        sortOcrBlocks(parseOcrBlocks(currentPage))
    }
    val layers = remember(currentPage?.textLayersJson, currentPage?.id) {
        parseTextLayers(currentPage)
    }
    val layerByBlockId = remember(layers) {
        layers.filter { !it.sourceBlockId.isNullOrBlank() }.associateBy { it.sourceBlockId!! }
    }

    val jobId = jobWithPages?.job?.id ?: -1L
    val isBatchForThisJob = translationBatchState.activeJobId == jobId &&
        (translationBatchState.isRunning || translationBatchState.statusBanner != null)
    val isCurrentPageTranslating = currentPage != null && translatingSinglePageId == currentPage.id

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MangaBackground)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // Top App Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MangaSurface)
                .padding(bottom = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("review_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Kembali",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column {
                        Text(
                            text = "Tinjau Terjemahan",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (currentPage != null) {
                                "Halaman ${currentPageIdx + 1}/${donePages.size}"
                            } else {
                                "Tidak ada halaman selesai"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Page Switcher & Glossary & Editor
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (donePages.size > 1) {
                        IconButton(
                            onClick = { if (currentPageIdx > 0) currentPageIdx-- },
                            enabled = currentPageIdx > 0,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Halaman sebelumnya",
                                tint = if (currentPageIdx > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            )
                        }
                        IconButton(
                            onClick = { if (currentPageIdx < donePages.lastIndex) currentPageIdx++ },
                            enabled = currentPageIdx < donePages.lastIndex,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Halaman berikutnya",
                                tint = if (currentPageIdx < donePages.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            )
                        }
                    }

                    if (jobId > 0) {
                        IconButton(
                            onClick = { onOpenGlossary(jobId) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("review_glossary_button")
                        ) {
                            Icon(
                                Icons.Filled.Book,
                                contentDescription = "Buka Glosarium",
                                tint = MangaPrimary
                            )
                        }
                    }

                    if (currentPage != null) {
                        IconButton(
                            onClick = { onOpenEditor(currentPage.id) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("review_open_editor_button")
                        ) {
                            Icon(
                                Icons.Filled.EditNote,
                                contentDescription = "Buka di Editor",
                                tint = MangaPrimary
                            )
                        }
                    }
                }
            }

            // Action strip: Retranslate Page / Translate All / Toggle Preview
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = {
                        if (currentPage != null) {
                            val hasEdited = layers.any { it.translationStatus == TranslationLayerStatus.EDITED }
                            if (hasEdited) {
                                pendingConfirm = ReviewConfirmAction.RetranslatePage(currentPage.id, true)
                            } else {
                                onTranslateSinglePage(currentPage.id, false)
                            }
                        }
                    },
                    enabled = currentPage != null && !isCurrentPageTranslating && !translationBatchState.isRunning,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("review_retranslate_page_button"),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    if (isCurrentPageTranslating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Terjemah ulang halaman", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                }

                Button(
                    onClick = {
                        val (count, hasEdited) = estimateBatchTranslation(jobWithPages, false)
                        if (count > 0) {
                            pendingConfirm = ReviewConfirmAction.TranslateAll(count, hasEdited)
                        } else if (jobId > 0) {
                            onStartBatchTranslation(jobId, false, false)
                        }
                    },
                    enabled = jobId > 0 && !translationBatchState.isRunning && !isCurrentPageTranslating,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("review_translate_all_button"),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Terjemahkan semua", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                }

                IconButton(
                    onClick = { showPreview = !showPreview },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = if (showPreview) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (showPreview) "Sembunyikan pratinjau" else "Tampilkan pratinjau",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Batch translation progress banner
        if (isBatchForThisJob) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MangaSurfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = translationBatchState.statusBanner ?: "Memproses terjemahan...",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (translationBatchState.isRateLimitedStop) MangaWarning else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (translationBatchState.isRunning) {
                        TextButton(
                            onClick = onCancelBatchTranslation,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Batalkan")
                        }
                    } else if (donePages.any { it.pageTranslationStatus == PageTranslationStatus.FAILED.name }) {
                        TextButton(
                            onClick = { onStartBatchTranslation(jobId, true, false) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Ulangi Gagal")
                        }
                    }
                }
                if (translationBatchState.totalPages > 0) {
                    val progress = (translationBatchState.donePages.toFloat() / translationBatchState.totalPages.toFloat())
                        .coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = MangaPrimary
                    )
                }
            }
        }

        if (currentPage == null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyStatePanel(
                    icon = Icons.Filled.Translate,
                    title = "Belum ada halaman selesai",
                    subtitle = "Bersihkan halaman manga terlebih dahulu sebelum meninjau terjemahan."
                )
            }
            return@Column
        }

        // Collapsible Page Preview with Selected Block Highlight
        if (showPreview) {
            val previewPath = currentPage.resultPath?.takeIf { File(it).exists() }
                ?: currentPage.originalLocalPath.takeIf { it.isNotBlank() && File(it).exists() }
            if (previewPath != null) {
                ReviewPagePreview(
                    page = currentPage,
                    imagePath = previewPath,
                    ocrBlocks = sortedOcrBlocks,
                    layers = layers,
                    selectedBlockId = selectedBlockId,
                    fontManager = fontManager,
                    onSelectBlock = { blockId -> selectedBlockId = blockId },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 170.dp, max = 250.dp)
                        .background(Color(0xFF09090C))
                )
            }
        }

        // Page translation error banner
        if (currentPage.pageTranslationStatus == PageTranslationStatus.FAILED.name &&
            !currentPage.translationError.isNullOrBlank()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MangaError.copy(alpha = 0.14f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MangaError, modifier = Modifier.size(18.dp))
                Text(
                    text = currentPage.translationError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MangaError
                )
            }
        }

        // Blocks List
        if (sortedOcrBlocks.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyStatePanel(
                    icon = Icons.Filled.Translate,
                    title = "Tidak ada blok OCR",
                    subtitle = "Halaman ini tidak memiliki blok teks OCR yang terdeteksi."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(sortedOcrBlocks, key = { _, b -> "${currentPage.id}_${b.id}" }) { index, block ->
                    val matchingLayer = layerByBlockId[block.id]
                    val isSelected = selectedBlockId == block.id
                    val isRetranslatingThis = retranslatingBlockId == block.id

                    ReviewBlockCard(
                        index = index,
                        block = block,
                        layer = matchingLayer,
                        isSelected = isSelected,
                        isRetranslating = isRetranslatingThis,
                        onSelect = { selectedBlockId = block.id },
                        onTextChange = { newText ->
                            selectedBlockId = block.id
                            onUpdateBlockText(currentPage.id, block, newText)
                        },
                        onRetranslateBlock = {
                            selectedBlockId = block.id
                            onRetranslateBlock(currentPage.id, block.id)
                        },
                        onRestoreAi = {
                            selectedBlockId = block.id
                            onRestoreAiText(currentPage.id, block.id)
                        }
                    )
                }
            }
        }
    }

    pendingConfirm?.let { action ->
        when (action) {
            is ReviewConfirmAction.TranslateAll -> {
                AlertDialog(
                    onDismissRequest = { pendingConfirm = null },
                    containerColor = MangaSurface,
                    title = { Text("Terjemahkan Semua Halaman?") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "${action.requestCount} halaman = ${action.requestCount} permintaan",
                                style = MaterialTheme.typography.titleSmall,
                                color = MangaPrimary
                            )
                            Text(
                                text = if (action.hasEdited) {
                                    "Beberapa halaman memiliki teks yang sudah diedit manual. Pilih apakah editan manual dipertahankan atau ditimpa."
                                } else {
                                    "AI akan menerjemahkan seluruh halaman selesai yang memiliki teks OCR secara berurutan."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    confirmButton = {
                        if (action.hasEdited) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        pendingConfirm = null
                                        onStartBatchTranslation(jobId, false, true)
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Timpa Editan")
                                }
                                Button(
                                    onClick = {
                                        pendingConfirm = null
                                        onStartBatchTranslation(jobId, false, false)
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Pertahankan Editan")
                                }
                            }
                        } else {
                            Button(
                                onClick = {
                                    pendingConfirm = null
                                    onStartBatchTranslation(jobId, false, false)
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Mulai")
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = { pendingConfirm = null },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Batal")
                        }
                    }
                )
            }

            is ReviewConfirmAction.RetranslatePage -> {
                AlertDialog(
                    onDismissRequest = { pendingConfirm = null },
                    containerColor = MangaSurface,
                    title = { Text("Ada Teks yang Sudah Diedit") },
                    text = {
                        Text(
                            text = "Halaman ini berisi terjemahan yang sudah diedit manual. Pertahankan editan manual atau timpa seluruh blok dengan terjemahan AI baru?",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    confirmButton = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    pendingConfirm = null
                                    onTranslateSinglePage(action.pageId, true)
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Timpa Editan")
                            }
                            Button(
                                onClick = {
                                    pendingConfirm = null
                                    onTranslateSinglePage(action.pageId, false)
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Pertahankan")
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = { pendingConfirm = null },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Batal")
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ReviewPagePreview(
    page: PageResult,
    imagePath: String,
    ocrBlocks: List<OcrBlock>,
    layers: List<TextLayer>,
    selectedBlockId: String?,
    fontManager: EditorFontManager,
    onSelectBlock: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val context = LocalContext.current
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val imgW = page.imageWidth.takeIf { it > 0 }?.toFloat() ?: containerW
        val imgH = page.imageHeight.takeIf { it > 0 }?.toFloat() ?: containerH
        val fitScale = min(containerW / imgW, containerH / imgH)
        val renderedW = imgW * fitScale
        val renderedH = imgH * fitScale
        val renderedWDp = with(density) { renderedW.toDp() }
        val renderedHDp = with(density) { renderedH.toDp() }

        val imageRequest = remember(imagePath) {
            ImageRequest.Builder(context)
                .data(File(imagePath))
                .size(1024)
                .build()
        }

        Box(modifier = Modifier.size(width = renderedWDp, height = renderedHDp)) {
            AsyncImage(
                model = imageRequest,
                contentDescription = "Pratinjau halaman tinjauan",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )

            // Draw text layers
            layers.forEach { layer ->
                val scaleRatio = renderedW / 1000f
                val textSizeSp = with(density) { (layer.fontSize * scaleRatio).coerceAtLeast(5f).toSp() }
                val strokePx = (layer.strokeWidth * scaleRatio * 2f).coerceAtLeast(0f)
                val fontOption = fontManager.getFontOption(layer.fontKey)
                val textAlign = when (layer.align) {
                    TextAlignOption.LEFT -> TextAlign.Start
                    TextAlignOption.CENTER -> TextAlign.Center
                    TextAlignOption.RIGHT -> TextAlign.End
                }
                val baseStyle = TextStyle(
                    fontFamily = fontOption.composeFontFamily,
                    fontSize = textSizeSp,
                    lineHeight = textSizeSp * layer.lineSpacing,
                    fontWeight = if (layer.bold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (layer.italic) FontStyle.Italic else FontStyle.Normal,
                    textAlign = textAlign
                )

                val bx = (layer.x * renderedW).roundToInt()
                val by = (layer.y * renderedH).roundToInt()
                val bwDp = with(density) { (layer.width * renderedW).coerceAtLeast(12f).toDp() }
                val bhDp = with(density) { (layer.height * renderedH).coerceAtLeast(12f).toDp() }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(bx, by) }
                        .size(width = bwDp, height = bhDp)
                        .graphicsLayer { rotationZ = layer.rotation },
                    contentAlignment = Alignment.Center
                ) {
                    if (layer.text.isNotBlank()) {
                        if (strokePx > 0.2f && ((layer.strokeColorArgb ushr 24) and 0xFF) > 0) {
                            Text(
                                text = layer.text,
                                style = baseStyle.copy(
                                    color = Color(layer.strokeColorArgb),
                                    drawStyle = Stroke(
                                        width = strokePx,
                                        join = StrokeJoin.Round,
                                        cap = StrokeCap.Round
                                    )
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Text(
                            text = layer.text,
                            style = baseStyle.copy(color = Color(layer.colorArgb)),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Highlight selected OCR block + allow tapping any block on preview
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (block in ocrBlocks) {
                    val isSel = block.id == selectedBlockId
                    val left = block.left * size.width
                    val top = block.top * size.height
                    val w = ((block.right - block.left) * size.width).coerceAtLeast(4f)
                    val h = ((block.bottom - block.top) * size.height).coerceAtLeast(4f)
                    if (isSel) {
                        drawRect(
                            color = MangaPrimary.copy(alpha = 0.20f),
                            topLeft = Offset(left, top),
                            size = Size(w, h)
                        )
                        drawRect(
                            color = MangaPrimary,
                            topLeft = Offset(left, top),
                            size = Size(w, h),
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    } else {
                        drawRect(
                            color = MangaPrimary.copy(alpha = 0.28f),
                            topLeft = Offset(left, top),
                            size = Size(w, h),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
            }

            ocrBlocks.forEach { block ->
                val bx = (block.left * renderedW).roundToInt()
                val by = (block.top * renderedH).roundToInt()
                val bwDp = with(density) { ((block.right - block.left) * renderedW).toDp() }.coerceAtLeast(20.dp)
                val bhDp = with(density) { ((block.bottom - block.top) * renderedH).toDp() }.coerceAtLeast(20.dp)
                Box(
                    modifier = Modifier
                        .offset { IntOffset(bx, by) }
                        .size(width = bwDp, height = bhDp)
                        .clickable { onSelectBlock(block.id) }
                )
            }
        }
    }
}

@Composable
private fun ReviewBlockCard(
    index: Int,
    block: OcrBlock,
    layer: TextLayer?,
    isSelected: Boolean,
    isRetranslating: Boolean,
    onSelect: () -> Unit,
    onTextChange: (String) -> Unit,
    onRetranslateBlock: () -> Unit,
    onRestoreAi: () -> Unit
) {
    val externalText = layer?.text.orEmpty()
    var textDraft by remember(block.id, externalText) { mutableStateOf(externalText) }
    LaunchedEffect(externalText) {
        if (textDraft != externalText) {
            textDraft = externalText
        }
    }

    val status = layer?.translationStatus ?: TranslationLayerStatus.NONE
    val statusColor = when (status) {
        TranslationLayerStatus.DONE -> MangaSuccess
        TranslationLayerStatus.EDITED -> MangaPrimary
        TranslationLayerStatus.NONE -> MangaWarning
    }

    val canRestoreAi = layer != null &&
        layer.aiGenerated &&
        !layer.aiOriginalText.isNullOrBlank() &&
        textDraft.trim() != layer.aiOriginalText.trim()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) MangaPrimaryContainer.copy(alpha = 0.22f) else MangaSurface)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) MangaPrimary else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable { onSelect() }
            .padding(12.dp)
            .testTag("review_block_card_${block.id}"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Blok #${index + 1}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                color = statusColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = status.labelId,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        // Side-by-side OCR original & Editable AI Translation
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier
                    .weight(0.42f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MangaSurfaceVariant)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "OCR Asli",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = block.text.ifBlank { "(kosong)" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            OutlinedTextField(
                value = textDraft,
                onValueChange = { updated ->
                    textDraft = updated
                    onTextChange(updated)
                },
                label = { Text("Terjemahan") },
                placeholder = { Text("Isi terjemahan...") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier
                    .weight(0.58f)
                    .testTag("review_block_input_${block.id}")
            )
        }

        // Block actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = onRetranslateBlock,
                enabled = !isRetranslating,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                if (isRetranslating) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text("Terjemah ulang", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            OutlinedButton(
                onClick = onRestoreAi,
                enabled = canRestoreAi,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Kembalikan AI", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
