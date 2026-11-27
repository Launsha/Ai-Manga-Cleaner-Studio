package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.JobWithPages
import com.example.data.local.PageResult
import com.example.data.model.CleanMode
import com.example.data.model.JobTranslationStatus
import com.example.data.model.PageStatus
import com.example.data.model.PageTranslationStatus
import com.example.data.repository.TranslationBatchState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusPill
import com.example.ui.components.pressScaleClickable
import com.example.ui.theme.MangaError
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaPrimaryContainer
import com.example.ui.theme.MangaSuccess
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant
import com.example.ui.theme.MangaWarning
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class PendingBatchTranslateRequest(
    val jobId: Long,
    val retryFailedOnly: Boolean,
    val requestCount: Int,
    val hasEdited: Boolean
)

@Composable
fun HistoryScreen(
    jobs: List<JobWithPages>,
    translationBatchState: TranslationBatchState,
    estimateBatchTranslation: (JobWithPages?, Boolean) -> Pair<Int, Boolean>,
    onOpenCompare: (Long) -> Unit,
    onOpenEditor: (Long) -> Unit,
    onOpenReader: (Long) -> Unit,
    onOpenReview: (Long) -> Unit,
    onOpenGlossary: (Long) -> Unit,
    onStartBatchTranslation: (jobId: Long, retryFailedOnly: Boolean, overwriteEdited: Boolean) -> Unit,
    onCancelBatchTranslation: () -> Unit,
    onLoadInCleaner: (JobWithPages) -> Unit,
    onRetryJob: (Long) -> Unit,
    onSaveAllPages: (List<PageResult>) -> Unit,
    onExportTranslatedJob: (Long) -> Unit,
    onDeleteJob: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormatter = remember {
        SimpleDateFormat("dd MMM yyyy • HH:mm", Locale("id", "ID"))
    }
    var pendingTranslateConfirm by remember { mutableStateOf<PendingBatchTranslateRequest?>(null) }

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
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Riwayat Pembersihan",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Tersimpan lokal di perangkat Anda",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (jobs.isEmpty()) {
                item {
                    Spacer(Modifier.height(12.dp))
                    EmptyStatePanel(
                        icon = Icons.Filled.History,
                        title = stringResource(R.string.empty_history_title),
                        subtitle = stringResource(R.string.empty_history_desc)
                    )
                }
            } else {
                items(jobs, key = { it.job.id }) { jobWithPages ->
                    HistoryJobCard(
                        jobWithPages = jobWithPages,
                        formattedDate = dateFormatter.format(Date(jobWithPages.job.createdAt)),
                        translationBatchState = translationBatchState,
                        onOpenCompare = onOpenCompare,
                        onOpenEditor = onOpenEditor,
                        onOpenReader = { onOpenReader(jobWithPages.job.id) },
                        onOpenReview = { onOpenReview(jobWithPages.job.id) },
                        onOpenGlossary = { onOpenGlossary(jobWithPages.job.id) },
                        onTranslateAllClick = { retryFailedOnly ->
                            val (count, hasEdited) = estimateBatchTranslation(jobWithPages, retryFailedOnly)
                            if (count > 0) {
                                pendingTranslateConfirm = PendingBatchTranslateRequest(
                                    jobId = jobWithPages.job.id,
                                    retryFailedOnly = retryFailedOnly,
                                    requestCount = count,
                                    hasEdited = hasEdited
                                )
                            } else {
                                onStartBatchTranslation(jobWithPages.job.id, retryFailedOnly, false)
                            }
                        },
                        onCancelTranslation = onCancelBatchTranslation,
                        onLoadInCleaner = { onLoadInCleaner(jobWithPages) },
                        onRetryJob = { onRetryJob(jobWithPages.job.id) },
                        onSaveAll = { onSaveAllPages(jobWithPages.pages) },
                        onExportTranslated = { onExportTranslatedJob(jobWithPages.job.id) },
                        onDelete = { onDeleteJob(jobWithPages.job.id) }
                    )
                }
            }
        }
    }

    pendingTranslateConfirm?.let { req ->
        AlertDialog(
            onDismissRequest = { pendingTranslateConfirm = null },
            containerColor = MangaSurface,
            title = {
                Text(
                    text = if (req.retryFailedOnly) "Ulangi Terjemahan Gagal?" else "Terjemahkan AI Seluruh Pekerjaan?"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${req.requestCount} halaman = ${req.requestCount} permintaan",
                        style = MaterialTheme.typography.titleSmall,
                        color = MangaPrimary
                    )
                    Text(
                        text = if (req.hasEdited) {
                            "Beberapa halaman memiliki layer teks yang sudah diedit manual. Pilih pertahankan atau timpa."
                        } else {
                            "Halaman akan diterjemahkan berurutan dengan jeda sesuai pengaturan."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                if (req.hasEdited) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                pendingTranslateConfirm = null
                                onStartBatchTranslation(req.jobId, req.retryFailedOnly, true)
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Timpa Editan")
                        }
                        Button(
                            onClick = {
                                pendingTranslateConfirm = null
                                onStartBatchTranslation(req.jobId, req.retryFailedOnly, false)
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Pertahankan")
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            pendingTranslateConfirm = null
                            onStartBatchTranslation(req.jobId, req.retryFailedOnly, false)
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Mulai Terjemahkan")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingTranslateConfirm = null },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Batal")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryJobCard(
    jobWithPages: JobWithPages,
    formattedDate: String,
    translationBatchState: TranslationBatchState,
    onOpenCompare: (Long) -> Unit,
    onOpenEditor: (Long) -> Unit,
    onOpenReader: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenGlossary: () -> Unit,
    onTranslateAllClick: (retryFailedOnly: Boolean) -> Unit,
    onCancelTranslation: () -> Unit,
    onLoadInCleaner: () -> Unit,
    onRetryJob: () -> Unit,
    onSaveAll: () -> Unit,
    onExportTranslated: () -> Unit,
    onDelete: () -> Unit
) {
    val pages = jobWithPages.pages.sortedBy { it.pageIndex }
    val mode = CleanMode.fromName(jobWithPages.job.mode)
    val doneCount = pages.count { it.status == PageStatus.DONE.name }
    val failedCount = pages.count { it.status == PageStatus.FAILED.name }
    val firstDonePage = pages.firstOrNull { it.status == PageStatus.DONE.name && !it.resultPath.isNullOrBlank() }
    val hasEditedLayers = pages.any { it.textLayersJson.isNotBlank() && it.textLayersJson != "[]" }
    val failedTranslationCount = pages.count { it.pageTranslationStatus == PageTranslationStatus.FAILED.name }
    val translatedCount = pages.count { it.pageTranslationStatus == PageTranslationStatus.DONE.name }
    val jobTransStatus = runCatching { JobTranslationStatus.valueOf(jobWithPages.job.translationStatus) }
        .getOrDefault(JobTranslationStatus.NONE)
    val isThisJobBatchActive = translationBatchState.activeJobId == jobWithPages.job.id &&
        (translationBatchState.isRunning || translationBatchState.statusBanner != null)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MangaSurface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .padding(14.dp)
            .testTag("history_job_${jobWithPages.job.id}"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        color = MangaPrimaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = mode.titleId,
                            style = MaterialTheme.typography.labelSmall,
                            color = MangaPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = "$doneCount/${pages.size} bersih",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if (jobTransStatus != JobTranslationStatus.NONE || translatedCount > 0) {
                        val badgeColor = when (jobTransStatus) {
                            JobTranslationStatus.DONE -> MangaSuccess
                            JobTranslationStatus.PARTIAL_FAILED, JobTranslationStatus.PAUSED_RATE_LIMIT -> MangaWarning
                            else -> MangaPrimary
                        }
                        Surface(
                            color = badgeColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "AI $translatedCount/${doneCount.coerceAtLeast(1)} (${jobTransStatus.labelId})",
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("delete_job_${jobWithPages.job.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Hapus riwayat",
                    tint = MangaError
                )
            }
        }

        if (isThisJobBatchActive) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MangaSurfaceVariant)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = translationBatchState.statusBanner ?: "Menerjemahkan...",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (translationBatchState.isRateLimitedStop) MangaWarning else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (translationBatchState.isRunning) {
                        TextButton(
                            onClick = onCancelTranslation,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Batalkan")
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

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(pages, key = { it.id }) { page ->
                val status = runCatching { PageStatus.valueOf(page.status) }.getOrDefault(PageStatus.PENDING)
                val isDone = status == PageStatus.DONE && !page.resultPath.isNullOrBlank()
                val model: File? = when {
                    isDone && File(page.resultPath!!).exists() -> File(page.resultPath)
                    page.originalLocalPath.isNotBlank() && File(page.originalLocalPath).exists() -> File(page.originalLocalPath)
                    !page.cachedInputPath.isNullOrBlank() && File(page.cachedInputPath).exists() -> File(page.cachedInputPath)
                    else -> null
                }

                Box(
                    modifier = Modifier
                        .size(width = 78.dp, height = 104.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MangaSurfaceVariant)
                        .pressScaleClickable(enabled = isDone) { onOpenCompare(page.id) },
                    contentAlignment = Alignment.Center
                ) {
                    if (model != null) {
                        AsyncImage(
                            model = model,
                            contentDescription = "Halaman ${page.pageIndex + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = "Pratinjau tidak tersedia",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    StatusPill(
                        status = status,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(4.dp)
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (firstDonePage != null) {
                FilledTonalButton(
                    onClick = { onTranslateAllClick(false) },
                    enabled = !translationBatchState.isRunning,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("history_translate_ai_${jobWithPages.job.id}"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Terjemahkan AI", style = MaterialTheme.typography.labelMedium)
                }
                if (failedTranslationCount > 0 && !translationBatchState.isRunning) {
                    FilledTonalButton(
                        onClick = { onTranslateAllClick(true) },
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ulangi Terjemah Gagal", style = MaterialTheme.typography.labelMedium)
                    }
                }
                FilledTonalButton(
                    onClick = onOpenReview,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("history_review_${jobWithPages.job.id}"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.RateReview, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tinjau", style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalButton(
                    onClick = onOpenGlossary,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("history_glossary_${jobWithPages.job.id}"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.Book, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Glosarium", style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalButton(
                    onClick = onOpenReader,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("history_read_${jobWithPages.job.id}"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Baca", style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalButton(
                    onClick = { onOpenEditor(firstDonePage.id) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("history_edit_text_${jobWithPages.job.id}"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Edit Teks", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (hasEditedLayers) {
                FilledTonalButton(
                    onClick = onExportTranslated,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("history_export_translated_${jobWithPages.job.id}"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ekspor Teks", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (doneCount > 0) {
                FilledTonalButton(
                    onClick = onSaveAll,
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Simpan", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (failedCount > 0) {
                FilledTonalButton(
                    onClick = onRetryJob,
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ulangi Gagal", style = MaterialTheme.typography.labelMedium)
                }
            }
            TextButton(
                onClick = onLoadInCleaner,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Buka Antrean", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
