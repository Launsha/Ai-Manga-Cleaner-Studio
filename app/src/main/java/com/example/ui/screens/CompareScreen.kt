package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.PageResult
import com.example.data.model.BlockRegionType
import com.example.data.model.DetectedTextBlock
import com.example.ui.theme.MangaBackground
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaSecondary
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant
import com.example.ui.theme.MangaWarning
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun CompareScreen(
    page: PageResult?,
    blocks: List<DetectedTextBlock>,
    isRecomposing: Boolean,
    resultVersion: Long,
    onToggleBlock: (String) -> Unit,
    onOpenEditor: (Long) -> Unit,
    onSave: (PageResult) -> Unit,
    onShare: (PageResult) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var sliderFraction by remember { mutableFloatStateOf(0.5f) }
    var showBlocksOverlay by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MangaBackground)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MangaSurface)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("compare_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Kembali",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Column {
                    Text(
                        text = if (page != null) "Halaman ${page.pageIndex + 1}" else "Pembanding",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Sebelum / Sesudah",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { showBlocksOverlay = !showBlocksOverlay },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("toggle_overlay_button")
                ) {
                    Icon(
                        imageVector = if (showBlocksOverlay) Icons.Filled.Layers else Icons.Filled.LayersClear,
                        contentDescription = if (showBlocksOverlay) "Sembunyikan kotak teks" else "Tampilkan kotak teks",
                        tint = if (showBlocksOverlay) MangaPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (page == null || page.originalLocalPath.isBlank() || page.resultPath.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Gambar hasil tidak tersedia.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }

        // Interactive Canvas Area
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val density = LocalDensity.current
            val context = LocalContext.current
            val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            val imgW = page.imageWidth.takeIf { it > 0 }?.toFloat() ?: containerW
            val imgH = page.imageHeight.takeIf { it > 0 }?.toFloat() ?: containerH
            val scale = min(containerW / imgW, containerH / imgH)
            val renderedW = imgW * scale
            val renderedH = imgH * scale

            val renderedWDp = with(density) { renderedW.toDp() }
            val renderedHDp = with(density) { renderedH.toDp() }

            val beforeRequest = remember(page.originalLocalPath) {
                ImageRequest.Builder(context)
                    .data(File(page.originalLocalPath))
                    .build()
            }
            val afterRequest = remember(page.resultPath, resultVersion) {
                ImageRequest.Builder(context)
                    .data(File(page.resultPath))
                    .memoryCacheKey("compare_after_${page.id}_$resultVersion")
                    .diskCacheKey("compare_after_${page.id}_$resultVersion")
                    .build()
            }

            val afterClipShape = remember(sliderFraction) {
                GenericShape { size, _ ->
                    val startX = size.width * sliderFraction
                    moveTo(startX, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo(startX, size.height)
                    close()
                }
            }

            Box(
                modifier = Modifier
                    .size(width = renderedWDp, height = renderedHDp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black)
                    .pointerInput(blocks, showBlocksOverlay, scale) {
                        detectTapGestures { tapOffset ->
                            if (showBlocksOverlay && blocks.isNotEmpty()) {
                                val imgTapX = tapOffset.x / scale
                                val imgTapY = tapOffset.y / scale
                                val hit = blocks
                                    .filter {
                                        imgTapX >= it.left && imgTapX <= it.right &&
                                            imgTapY >= it.top && imgTapY <= it.bottom
                                    }
                                    .minByOrNull { (it.right - it.left) * (it.bottom - it.top) }
                                if (hit != null) {
                                    onToggleBlock(hit.id)
                                    return@detectTapGestures
                                }
                            }
                            sliderFraction = (tapOffset.x / size.width.toFloat()).coerceIn(0.02f, 0.98f)
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            val delta = dragAmount / size.width.toFloat()
                            sliderFraction = (sliderFraction + delta).coerceIn(0.02f, 0.98f)
                        }
                    }
            ) {
                // Before (Original) on Left
                AsyncImage(
                    model = beforeRequest,
                    contentDescription = "Gambar Asli Sebelum Dibersihkan",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )

                // After (Cleaned) clipped to right of slider
                AsyncImage(
                    model = afterRequest,
                    contentDescription = "Gambar Sesudah Dibersihkan",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(afterClipShape)
                )

                // Interactive Detected Text Block Overlay
                if (showBlocksOverlay) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        for (block in blocks) {
                            val left = block.left * scale
                            val top = block.top * scale
                            val width = (block.right - block.left) * scale
                            val height = (block.bottom - block.top) * scale

                            val borderColor = when {
                                !block.isCleanEnabled -> MangaSecondary
                                block.regionType == BlockRegionType.INSIDE_BUBBLE -> MangaPrimary
                                else -> MangaWarning
                            }
                            val fillAlpha = if (block.isCleanEnabled) 0.14f else 0.06f

                            drawRect(
                                color = borderColor.copy(alpha = fillAlpha),
                                topLeft = Offset(left, top),
                                size = Size(width, height)
                            )
                            drawRect(
                                color = borderColor,
                                topLeft = Offset(left, top),
                                size = Size(width, height),
                                style = Stroke(
                                    width = 2.dp.toPx(),
                                    pathEffect = if (block.isCleanEnabled) null else PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                                )
                            )
                        }
                    }
                }

                // Vertical Divider Line & Handle
                val dividerX = (renderedW * sliderFraction).roundToInt()
                Box(
                    modifier = Modifier
                        .offset { IntOffset(dividerX - 1, 0) }
                        .width(2.dp)
                        .height(renderedHDp)
                        .background(Color.White.copy(alpha = 0.9f))
                )
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = dividerX - with(density) { 18.dp.roundToPx() },
                                y = (renderedH / 2f).roundToInt() - with(density) { 18.dp.roundToPx() }
                            )
                        }
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MangaPrimary)
                        .border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CompareArrows,
                        contentDescription = "Geser pembanding",
                        tint = Color(0xFF0A1026),
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Labels: Sebelum / Sesudah
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "Sebelum",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    color = MangaPrimary.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "Sesudah",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF0A1026),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                this@Column.AnimatedVisibility(
                    visible = isRecomposing,
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Surface(
                        color = MangaSurface.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MangaPrimary
                            )
                            Text(
                                text = "Memperbarui gambar...",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Bottom Controls & Legend
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MangaSurface)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val cleanedCount = blocks.count { it.isCleanEnabled }
            val keptCount = blocks.size - cleanedCount
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Ketuk kotak teks untuk ubah bersih/pertahankan",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = MangaSurfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "$cleanedCount bersih • $keptCount simpan",
                        style = MaterialTheme.typography.labelSmall,
                        color = MangaPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onSave(page) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("compare_save_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Simpan", maxLines = 1, softWrap = false)
                }
                FilledTonalButton(
                    onClick = { onOpenEditor(page.id) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("compare_edit_text_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit Teks", maxLines = 1, softWrap = false)
                }
                FilledTonalButton(
                    onClick = { onShare(page) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("compare_share_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Bagikan", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
