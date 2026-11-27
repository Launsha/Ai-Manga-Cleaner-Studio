package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.AppSettings
import com.example.data.local.JobWithPages
import com.example.data.local.PageResult
import com.example.data.model.BlockRegionType
import com.example.data.model.CleanMode
import com.example.data.model.DetectedTextBlock
import com.example.data.model.PageStatus
import com.example.data.repository.BatchQueueState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.pressScaleClickable
import com.example.ui.theme.MangaError
import com.example.ui.theme.MangaErrorContainer
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaPrimaryContainer
import com.example.ui.theme.MangaSuccess
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant
import com.example.ui.theme.MangaWarning
import java.io.File

@Composable
fun CleanScreen(
    settings: AppSettings,
    selectedMode: CleanMode,
    batchState: BatchQueueState,
    activeJob: JobWithPages?,
    resultVersion: Long,
    parseBlocks: (PageResult) -> List<DetectedTextBlock>,
    onSelectMode: (CleanMode) -> Unit,
    onImagesPicked: (List<Uri>) -> Unit,
    onStartBatch: () -> Unit,
    onCancelBatch: () -> Unit,
    onRetryFailed: () -> Unit,
    onClearQueue: () -> Unit,
    onOpenCompare: (Long) -> Unit,
    onOpenEditor: (Long) -> Unit,
    onSavePage: (PageResult) -> Unit,
    onSharePage: (PageResult) -> Unit,
    onSaveAllDone: (List<PageResult>) -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                onImagesPicked(uris)
            }
        }
    )

    val launchPicker = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                CleanHeaderBar(
                    hasApiKey = settings.apiKey.isNotBlank(),
                    modelName = settings.geminiModel,
                    onOpenSettings = onNavigateToSettings
                )
            }

            item {
                ModeSelectorCard(
                    selectedMode = selectedMode,
                    enabled = !batchState.isRunning,
                    onSelectMode = onSelectMode
                )
            }

            item {
                AnimatedVisibility(
                    visible = selectedMode.usesGeminiOutside && settings.apiKey.isBlank(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    MissingApiKeyBanner(onClickSettings = onNavigateToSettings)
                }
            }

            if (activeJob == null || activeJob.pages.isEmpty()) {
                item {
                    EmptyStudioCard(onPickImages = launchPicker)
                }
            } else {
                val pages = activeJob.pages.sortedBy { it.pageIndex }
                val doneCount = pages.count { it.status == PageStatus.DONE.name }
                val failedCount = pages.count { it.status == PageStatus.FAILED.name }
                val pendingCount = pages.count {
                    it.status == PageStatus.PENDING.name || it.status == PageStatus.PROCESSING.name
                }

                item {
                    BatchControlCard(
                        totalPages = pages.size,
                        doneCount = doneCount,
                        failedCount = failedCount,
                        pendingCount = pendingCount,
                        batchState = batchState,
                        onStart = onStartBatch,
                        onCancel = onCancelBatch,
                        onRetryFailed = onRetryFailed,
                        onAddMore = launchPicker,
                        onSaveAll = { onSaveAllDone(pages) },
                        onClearQueue = onClearQueue
                    )
                }

                item {
                    SectionHeader(
                        title = "Antrean Halaman",
                        trailing = "$doneCount/${pages.size} selesai"
                    )
                }

                items(pages, key = { it.id }) { page ->
                    val blocks = remember(page.blocksJson) { parseBlocks(page) }
                    PageQueueItemCard(
                        page = page,
                        blocks = blocks,
                        resultVersion = resultVersion,
                        onClickCompare = { onOpenCompare(page.id) },
                        onEditText = { onOpenEditor(page.id) },
                        onSave = { onSavePage(page) },
                        onShare = { onSharePage(page) }
                    )
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun CleanHeaderBar(
    hasApiKey: Boolean,
    modelName: String,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "MangaCleaner",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Siap terjemah tanpa gangguan teks",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            color = if (hasApiKey) MangaPrimaryContainer else MangaSurfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .pressScaleClickable(onClick = onOpenSettings)
                .testTag("header_api_status_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Key,
                    contentDescription = "Status API Key",
                    tint = if (hasApiKey) MangaPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (hasApiKey) modelName.take(18) else "Atur API Key",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasApiKey) MangaPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ModeSelectorCard(
    selectedMode: CleanMode,
    enabled: Boolean,
    onSelectMode: (CleanMode) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MangaSurface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionHeader(
            title = "Mode Pembersihan",
            trailing = if (selectedMode.usesGeminiOutside) "Lokal + AI" else "100% Lokal"
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CleanMode.entries.forEach { mode ->
                val isSelected = mode == selectedMode
                Surface(
                    color = if (isSelected) MangaPrimaryContainer else MangaSurfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MangaPrimary else MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .pressScaleClickable(enabled = enabled) { onSelectMode(mode) }
                        .testTag("mode_chip_${mode.name.lowercase()}")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.titleId,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) MangaPrimary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Text(
            text = selectedMode.shortDesc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MissingApiKeyBanner(onClickSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF2B2110))
            .border(1.dp, MangaWarning.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .pressScaleClickable(onClick = onClickSettings)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.WarningAmber,
            contentDescription = null,
            tint = MangaWarning,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "API Key Gemini dibutuhkan untuk area luar balon",
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFFFDE68A)
            )
            Text(
                text = "Ketuk untuk memasukkan kunci API Anda di Pengaturan, atau pilih mode Balon Saja.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFFCD34D).copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun EmptyStudioCard(onPickImages: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MangaSurface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_manga),
                contentDescription = "Ilustrasi ruang kerja MangaCleaner",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, MangaSurface)
                        )
                    )
            )
        }

        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = MangaPrimary,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.empty_clean_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.empty_clean_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onPickImages,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .pressScaleClickable(onClick = onPickImages)
                    .testTag("pick_images_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AddPhotoAlternate,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.pick_images),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun BatchControlCard(
    totalPages: Int,
    doneCount: Int,
    failedCount: Int,
    pendingCount: Int,
    batchState: BatchQueueState,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onRetryFailed: () -> Unit,
    onAddMore: () -> Unit,
    onSaveAll: () -> Unit,
    onClearQueue: () -> Unit
) {
    val progress = if (totalPages > 0) doneCount.toFloat() / totalPages.toFloat() else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MangaSurface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (batchState.isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MangaPrimary
                    )
                } else {
                    Icon(
                        imageVector = if (doneCount == totalPages && totalPages > 0) {
                            Icons.Filled.CheckCircle
                        } else {
                            Icons.Filled.AutoFixHigh
                        },
                        contentDescription = null,
                        tint = if (doneCount == totalPages && totalPages > 0) MangaSuccess else MangaPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = if (batchState.isRunning) "Sedang Memproses..." else "Batch Siap ($totalPages hal.)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (!batchState.isRunning) {
                IconButton(
                    onClick = onClearQueue,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("clear_queue_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Tutup antrean",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = if (batchState.isRateLimitedStop) MangaError else MangaPrimary,
            trackColor = MangaSurfaceVariant
        )

        AnimatedVisibility(visible = !batchState.statusBanner.isNullOrBlank()) {
            val isError = batchState.isRateLimitedStop || failedCount > 0 && !batchState.isRunning
            Surface(
                color = if (isError) MangaErrorContainer else MangaSurfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = batchState.statusBanner.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) Color(0xFFFECACA) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (batchState.isRunning) {
                Button(
                    onClick = onCancel,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MangaErrorContainer,
                        contentColor = MangaError
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cancel_batch_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.cancel_batch))
                }
            } else {
                if (pendingCount > 0) {
                    Button(
                        onClick = onStart,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("start_cleaning_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.start_cleaning))
                    }
                }

                if (failedCount > 0) {
                    FilledTonalButton(
                        onClick = onRetryFailed,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("retry_failed_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.retry_failed))
                    }
                }

                if (doneCount > 0 && pendingCount == 0 && failedCount == 0) {
                    Button(
                        onClick = onSaveAll,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_all_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Simpan Semua")
                    }
                }

                OutlinedButton(
                    onClick = onAddMore,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_more_images_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AddPhotoAlternate,
                        contentDescription = stringResource(R.string.add_images),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Tambah")
                }
            }
        }
    }
}

@Composable
private fun PageQueueItemCard(
    page: PageResult,
    blocks: List<DetectedTextBlock>,
    resultVersion: Long,
    onClickCompare: () -> Unit,
    onEditText: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    val context = LocalContext.current
    val status = runCatching { PageStatus.valueOf(page.status) }.getOrDefault(PageStatus.PENDING)
    val isDone = status == PageStatus.DONE && !page.resultPath.isNullOrBlank()
    val bubbleCount = blocks.count { it.regionType == BlockRegionType.INSIDE_BUBBLE }
    val outsideCount = blocks.size - bubbleCount

    val previewModel = remember(page.resultPath, page.originalLocalPath, page.cachedInputPath, resultVersion) {
        val data: Any? = when {
            isDone && File(page.resultPath!!).exists() -> File(page.resultPath)
            page.originalLocalPath.isNotBlank() && File(page.originalLocalPath).exists() -> File(page.originalLocalPath)
            !page.cachedInputPath.isNullOrBlank() && File(page.cachedInputPath).exists() -> File(page.cachedInputPath)
            else -> null
        }
        data?.let {
            ImageRequest.Builder(context)
                .data(it)
                .memoryCacheKey("${page.id}_${page.status}_$resultVersion")
                .diskCacheKey("${page.id}_${page.status}_$resultVersion")
                .crossfade(true)
                .build()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MangaSurface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .pressScaleClickable(enabled = isDone, onClick = onClickCompare)
            .padding(12.dp)
            .testTag("page_item_${page.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = 64.dp, height = 84.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MangaSurfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (previewModel != null) {
                AsyncImage(
                    model = previewModel,
                    contentDescription = "Halaman ${page.pageIndex + 1}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.PhotoLibrary,
                    contentDescription = "Pratinjau tidak tersedia",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
            if (status == PageStatus.PROCESSING) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MangaPrimary
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Halaman ${page.pageIndex + 1}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                StatusPill(status = status)
            }

            if (isDone) {
                Text(
                    text = "${page.imageWidth}×${page.imageHeight}px • $bubbleCount balon, $outsideCount luar",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Ketuk untuk bandingkan & edit blok",
                    style = MaterialTheme.typography.labelSmall,
                    color = MangaPrimary
                )
            } else if (!page.errorMessage.isNullOrBlank()) {
                Text(
                    text = page.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MangaError,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = if (status == PageStatus.PROCESSING) "Menganalisis & membersihkan..." else "Siap dalam antrean",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (isDone) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row {
                    IconButton(
                        onClick = onClickCompare,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("compare_page_${page.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Compare,
                            contentDescription = "Bandingkan Sebelum dan Sesudah",
                            tint = MangaPrimary
                        )
                    }
                    IconButton(
                        onClick = onEditText,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("edit_text_page_${page.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EditNote,
                            contentDescription = "Edit Teks",
                            tint = MangaPrimary
                        )
                    }
                }
                Row {
                    IconButton(
                        onClick = onSave,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("save_page_${page.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SaveAlt,
                            contentDescription = "Simpan ke galeri",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("share_page_${page.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Bagikan halaman",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
