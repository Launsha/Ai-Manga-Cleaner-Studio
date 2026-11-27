package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.PageResult
import com.example.data.model.DetectedTextBlock
import com.example.data.model.OcrBlock
import com.example.data.model.TextAlignOption
import com.example.data.model.TextLayer
import com.example.data.model.TranslationLayerStatus
import com.example.domain.pipeline.BitmapUtils
import com.example.ui.editor.EditTextLayerDialog
import com.example.ui.editor.EditorBottomToolbar
import com.example.ui.editor.EditorFontManager
import com.example.ui.editor.EditorFontOption
import com.example.ui.editor.FontPickerDialog
import com.example.ui.editor.NormalizedTargetRect
import com.example.ui.editor.PrecisionMovePanel
import com.example.ui.editor.rememberEditorController
import com.example.ui.theme.MangaBackground
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaPrimaryContainer
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

private enum class CornerHandle {
    TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
}

@Composable
fun EditorScreen(
    page: PageResult?,
    initialLayers: List<TextLayer>,
    ocrBlocks: List<OcrBlock>,
    detectedBlocks: List<DetectedTextBlock>,
    fonts: List<EditorFontOption>,
    googleFontNotice: String?,
    fontManager: EditorFontManager,
    isExporting: Boolean,
    isTranslatingAi: Boolean,
    onPersistLayers: (Long, List<TextLayer>) -> Unit,
    onImportFont: (Uri, (EditorFontOption) -> Unit) -> Unit,
    onExportCurrentPage: (PageResult, List<TextLayer>) -> Unit,
    onExportAllEditedPages: (Long) -> Unit,
    onTranslateCurrentPage: (pageId: Long, overwriteEdited: Boolean) -> Unit,
    onOpenReview: (jobId: Long, pageId: Long) -> Unit,
    onOpenGlossary: (jobId: Long) -> Unit,
    onOpenReader: (jobId: Long, pageId: Long) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val pageId = page?.id ?: -1L
    val controller = rememberEditorController(
        pageId = pageId,
        initialLayers = initialLayers,
        onPersistLayers = { layers ->
            if (pageId > 0) onPersistLayers(pageId, layers)
        }
    )

    LaunchedEffect(page?.id, page?.textLayersJson) {
        controller.syncFromExternal(initialLayers)
    }

    DisposableEffect(pageId) {
        onDispose {
            controller.flushSave()
        }
    }

    BackHandler {
        controller.flushSave()
        onBack()
    }

    var showLayers by remember { mutableStateOf(true) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showFontDialog by remember { mutableStateOf(false) }
    var showOverwriteEditedConfirm by remember { mutableStateOf(false) }
    var editingDialogLayer by remember { mutableStateOf<TextLayer?>(null) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                onImportFont(uri) { imported ->
                    controller.updateSelectedLayer { it.copy(fontKey = imported.key) }
                }
            }
        }
    )

    val launchFontImport = {
        fontPickerLauncher.launch(arrayOf("*/*"))
    }

    val defaultFontKey = fonts.firstOrNull()?.key ?: "comic_neue"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MangaBackground)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // Top App Bar (2-row layout prevents crowding on narrow screens)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MangaSurface)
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
                        onClick = {
                            controller.flushSave()
                            onBack()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Kembali",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column {
                        Text(
                            text = if (page != null) "Editor Hal. ${page.pageIndex + 1}" else "Editor Teks",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${controller.layers.size} layer teks",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (page != null) {
                        Surface(
                            color = MangaPrimaryContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    controller.flushSave()
                                    onOpenReader(page.jobId, page.id)
                                }
                                .testTag("editor_read_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = "Baca dalam mode webtoon",
                                    tint = MangaPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Baca",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MangaPrimary
                                )
                            }
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showExportMenu = true },
                            enabled = !isExporting && page != null,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("editor_export_button")
                        ) {
                            if (isExporting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MangaPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Ekspor gambar terjemahan",
                                    tint = MangaPrimary
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showExportMenu,
                            onDismissRequest = { showExportMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Ekspor Halaman Ini") },
                                onClick = {
                                    showExportMenu = false
                                    if (page != null) {
                                        onExportCurrentPage(page, controller.layers)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Ekspor Semua Halaman Diedit") },
                                onClick = {
                                    showExportMenu = false
                                    if (page != null) {
                                        controller.flushSave()
                                        onExportAllEditedPages(page.jobId)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Secondary Quick Action Strip (Undo / Redo / AI Translate / Review / Glossary / Layers / Add)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MangaSurfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { controller.undo() },
                        enabled = controller.canUndo,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_undo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Urungkan",
                            tint = if (controller.canUndo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        )
                    }

                    IconButton(
                        onClick = { controller.redo() },
                        enabled = controller.canRedo,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_redo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Redo,
                            contentDescription = "Ulangi",
                            tint = if (controller.canRedo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        )
                    }

                    if (page != null) {
                        Surface(
                            color = MangaPrimaryContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !isTranslatingAi) {
                                    controller.flushSave()
                                    val hasEdited = controller.layers.any {
                                        it.translationStatus == TranslationLayerStatus.EDITED
                                    }
                                    if (hasEdited) {
                                        showOverwriteEditedConfirm = true
                                    } else {
                                        onTranslateCurrentPage(page.id, false)
                                    }
                                }
                                .testTag("editor_translate_ai_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (isTranslatingAi) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = MangaPrimary
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = "Terjemahkan AI halaman ini",
                                        tint = MangaPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Text(
                                    text = if (isTranslatingAi) "Menerjemahkan..." else "Terjemahkan AI",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MangaPrimary
                                )
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (page != null) {
                        IconButton(
                            onClick = {
                                controller.flushSave()
                                onOpenReview(page.jobId, page.id)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("editor_review_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RateReview,
                                contentDescription = "Tinjau terjemahan",
                                tint = MangaPrimary
                            )
                        }

                        IconButton(
                            onClick = {
                                controller.flushSave()
                                onOpenGlossary(page.jobId)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("editor_glossary_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Book,
                                contentDescription = "Glosarium",
                                tint = MangaPrimary
                            )
                        }
                    }

                    IconButton(
                        onClick = { showLayers = !showLayers },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_toggle_layers_button")
                    ) {
                        Icon(
                            imageVector = if (showLayers) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            contentDescription = if (showLayers) "Sembunyikan layer" else "Tampilkan layer",
                            tint = if (showLayers) MangaPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = {
                            val added = controller.addEmptyLayer(defaultFontKey)
                            editingDialogLayer = added
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_add_box_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Tambah kotak teks",
                            tint = MangaPrimary
                        )
                    }
                }
            }
        }

        if (page == null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Halaman tidak ditemukan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }

        val imagePath = page.resultPath?.takeIf { File(it).exists() }
            ?: page.originalLocalPath.takeIf { it.isNotBlank() && File(it).exists() }

        if (imagePath == null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Gambar bersih tidak tersedia di perangkat.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }

        // Main Interactive Zoom + Pan Canvas
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(0.dp))
                .background(Color(0xFF09090C))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (zoomScale * zoom).coerceIn(1f, 5f)
                        zoomScale = newScale
                        if (newScale <= 1.01f) {
                            panOffset = Offset.Zero
                        } else {
                            panOffset += pan
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controller.selectLayer(null) }
                    )
                },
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
                    .size(2048)
                    .build()
            }

            Box(
                modifier = Modifier
                    .size(width = renderedWDp, height = renderedHDp)
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    }
            ) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = "Halaman manga bersih",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )

                if (showLayers) {
                    // OCR Block quick-add overlays
                    if (ocrBlocks.isNotEmpty()) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            for (ocr in ocrBlocks) {
                                val left = ocr.left * size.width
                                val top = ocr.top * size.height
                                val w = ((ocr.right - ocr.left) * size.width).coerceAtLeast(4f)
                                val h = ((ocr.bottom - ocr.top) * size.height).coerceAtLeast(4f)
                                drawRect(
                                    color = MangaPrimary.copy(alpha = 0.08f),
                                    topLeft = Offset(left, top),
                                    size = Size(w, h)
                                )
                                drawRect(
                                    color = MangaPrimary.copy(alpha = 0.45f),
                                    topLeft = Offset(left, top),
                                    size = Size(w, h),
                                    style = Stroke(
                                        width = 1.5.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                                    )
                                )
                            }
                        }

                        // Tappable OCR regions
                        ocrBlocks.forEach { ocr ->
                            val leftPx = (ocr.left * renderedW).roundToInt()
                            val topPx = (ocr.top * renderedH).roundToInt()
                            val wDp = with(density) { ((ocr.right - ocr.left) * renderedW).toDp() }.coerceAtLeast(24.dp)
                            val hDp = with(density) { ((ocr.bottom - ocr.top) * renderedH).toDp() }.coerceAtLeast(24.dp)

                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(leftPx, topPx) }
                                    .size(width = wDp, height = hDp)
                                    .pointerInput(ocr.id, defaultFontKey) {
                                        detectTapGestures(
                                            onTap = {
                                                val newLayer = controller.addLayerFromOcrBlock(ocr, defaultFontKey)
                                                editingDialogLayer = newLayer
                                            }
                                        )
                                    }
                            )
                        }
                    }

                    // User Translation Text Layers
                    controller.layers.forEach { layer ->
                        val isSelected = layer.id == controller.selectedLayerId
                        val fontOption = fontManager.getFontOption(layer.fontKey)

                        TextLayerBoxOverlay(
                            layer = layer,
                            fontOption = fontOption,
                            isSelected = isSelected,
                            renderedW = renderedW,
                            renderedH = renderedH,
                            onSelect = { controller.selectLayer(layer.id) },
                            onDoubleTap = {
                                controller.selectLayer(layer.id)
                                editingDialogLayer = layer
                            },
                            onBeginGesture = { controller.beginGestureMutation() },
                            onEndGesture = { controller.endGestureMutation() },
                            onDragDelta = { dxNorm, dyNorm ->
                                controller.applyGestureUpdate { cur ->
                                    cur.copy(
                                        x = (cur.x + dxNorm).coerceIn(-0.1f, 0.95f),
                                        y = (cur.y + dyNorm).coerceIn(-0.1f, 0.95f)
                                    )
                                }
                            },
                            onResizeCorner = { corner, dxNorm, dyNorm ->
                                controller.applyGestureUpdate { cur ->
                                    resizeNormalizedBox(cur, corner, dxNorm, dyNorm)
                                }
                            },
                            onRotateDelta = { degDelta ->
                                controller.applyGestureUpdate { cur ->
                                    cur.copy(rotation = (cur.rotation + degDelta) % 360f)
                                }
                            }
                        )
                    }
                }
            }

            // Zoom reset pill
            this@Column.AnimatedVisibility(
                visible = zoomScale > 1.05f,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                Surface(
                    color = MangaSurface.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ZoomOutMap,
                            contentDescription = "Reset zoom",
                            tint = MangaPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${"%.1f".format(zoomScale)}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Floating Precision Move Control (bottom-right above bottom toolbar)
            val activeSelected = controller.selectedLayer
            if (activeSelected != null && showLayers) {
                PrecisionMovePanel(
                    selectedLayer = activeSelected,
                    imageWidthPx = page.imageWidth,
                    imageHeightPx = page.imageHeight,
                    renderedWidthPx = renderedW * zoomScale,
                    containerWidthPx = containerW,
                    containerHeightPx = containerH,
                    onBeginHold = { controller.beginPrecisionHold() },
                    onEndHold = { controller.endPrecisionHold() },
                    onNudge = { dxRel, dyRel -> controller.nudgeSelectedBy(dxRel, dyRel) },
                    onResizeStep = { dwRel, dhRel -> controller.resizeSelectedBy(dwRel, dhRel) },
                    onCenterInTarget = {
                        val cx = activeSelected.x + activeSelected.width / 2f
                        val cy = activeSelected.y + activeSelected.height / 2f
                        scope.launch {
                            val bubbleRect = withContext(Dispatchers.Default) {
                                BitmapUtils.findEnclosingLightBubbleNormalized(imagePath, cx, cy)?.let {
                                    NormalizedTargetRect(it[0], it[1], it[2], it[3])
                                }
                            }
                            controller.centerSelectedInNearestTarget(
                                ocrBlocks = ocrBlocks,
                                detectedBlocks = detectedBlocks,
                                imageWidthPx = page.imageWidth,
                                imageHeightPx = page.imageHeight,
                                enclosingBubbleRect = bubbleRect
                            )
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                )
            }
        }

        // Bottom Toolbar
        EditorBottomToolbar(
            selectedLayer = controller.selectedLayer,
            fonts = fonts,
            googleFontNotice = googleFontNotice,
            onEditTextClick = { editingDialogLayer = controller.selectedLayer },
            onAutoFitClick = {
                controller.autoFitSelected(
                    imageWidthPx = page.imageWidth,
                    imageHeightPx = page.imageHeight,
                    fontManager = fontManager
                )
            },
            onDuplicateClick = { controller.duplicateSelected() },
            onDeleteClick = { controller.deleteSelected() },
            onOpenFontPicker = { showFontDialog = true },
            onImportFontClick = launchFontImport,
            onSelectFont = { option ->
                controller.updateSelectedLayer { it.copy(fontKey = option.key) }
            },
            onChangeFontSize = { newSize ->
                controller.updateSelectedLayer { it.copy(fontSize = newSize) }
            },
            onChangeLineSpacing = { spacing ->
                controller.updateSelectedLayer { it.copy(lineSpacing = spacing) }
            },
            onChangeColor = { argb ->
                controller.updateSelectedLayer { it.copy(colorArgb = argb) }
            },
            onChangeStrokeColor = { argb ->
                controller.updateSelectedLayer { it.copy(strokeColorArgb = argb) }
            },
            onChangeStrokeWidth = { sw ->
                controller.updateSelectedLayer { it.copy(strokeWidth = sw) }
            },
            onChangeAlign = { align ->
                controller.updateSelectedLayer { it.copy(align = align) }
            },
            onToggleBold = {
                controller.updateSelectedLayer { it.copy(bold = !it.bold) }
            },
            onToggleItalic = {
                controller.updateSelectedLayer { it.copy(italic = !it.italic) }
            },
            onResetRotation = {
                controller.updateSelectedLayer { it.copy(rotation = 0f) }
            },
            onAddBoxClick = {
                val added = controller.addEmptyLayer(defaultFontKey)
                editingDialogLayer = added
            }
        )
    }

    editingDialogLayer?.let { targetLayer ->
        EditTextLayerDialog(
            initialText = targetLayer.text,
            originalOcrText = targetLayer.originalText,
            onDismiss = { editingDialogLayer = null },
            onConfirm = { newText ->
                controller.selectLayer(targetLayer.id)
                controller.updateSelectedLayerText(newText)
                editingDialogLayer = null
            }
        )
    }

    if (showOverwriteEditedConfirm && page != null) {
        AlertDialog(
            onDismissRequest = { showOverwriteEditedConfirm = false },
            containerColor = MangaSurface,
            title = { Text("Ada Teks yang Sudah Diedit") },
            text = {
                Text(
                    text = "Beberapa kotak teks di halaman ini sudah diedit manual. Pertahankan editan manual atau timpa dengan hasil AI baru?",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            showOverwriteEditedConfirm = false
                            onTranslateCurrentPage(page.id, true)
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Timpa Editan")
                    }
                    Button(
                        onClick = {
                            showOverwriteEditedConfirm = false
                            onTranslateCurrentPage(page.id, false)
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Pertahankan")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showOverwriteEditedConfirm = false },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Batal")
                }
            }
        )
    }

    if (showFontDialog) {
        FontPickerDialog(
            fonts = fonts,
            selectedFontKey = controller.selectedLayer?.fontKey ?: defaultFontKey,
            googleFontNotice = googleFontNotice,
            onSelectFont = { option ->
                controller.updateSelectedLayer { it.copy(fontKey = option.key) }
            },
            onImportFontClick = launchFontImport,
            onDismiss = { showFontDialog = false }
        )
    }
}

@Composable
private fun TextLayerBoxOverlay(
    layer: TextLayer,
    fontOption: EditorFontOption,
    isSelected: Boolean,
    renderedW: Float,
    renderedH: Float,
    onSelect: () -> Unit,
    onDoubleTap: () -> Unit,
    onBeginGesture: () -> Unit,
    onEndGesture: () -> Unit,
    onDragDelta: (Float, Float) -> Unit,
    onResizeCorner: (CornerHandle, Float, Float) -> Unit,
    onRotateDelta: (Float) -> Unit
) {
    val density = LocalDensity.current
    val boxX = (layer.x * renderedW).roundToInt()
    val boxY = (layer.y * renderedH).roundToInt()
    val boxW = (layer.width * renderedW).coerceAtLeast(24f)
    val boxH = (layer.height * renderedH).coerceAtLeast(24f)
    val boxWDp = with(density) { boxW.toDp() }
    val boxHDp = with(density) { boxH.toDp() }

    val scaleRatio = renderedW / 1000f
    val textSizeSp = with(density) { (layer.fontSize * scaleRatio).coerceAtLeast(6f).toSp() }
    val strokePx = (layer.strokeWidth * scaleRatio * 2f).coerceAtLeast(0f)
    val lineHeightSp = textSizeSp * layer.lineSpacing

    val textAlign = when (layer.align) {
        TextAlignOption.LEFT -> TextAlign.Start
        TextAlignOption.CENTER -> TextAlign.Center
        TextAlignOption.RIGHT -> TextAlign.End
    }

    val baseStyle = TextStyle(
        fontFamily = fontOption.composeFontFamily,
        fontSize = textSizeSp,
        lineHeight = lineHeightSp,
        fontWeight = if (layer.bold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (layer.italic) FontStyle.Italic else FontStyle.Normal,
        textAlign = textAlign
    )

    val handleOffsetPx = with(density) { 24.dp.roundToPx() }
    val rotateHandleOffsetY = with(density) { 42.dp.roundToPx() }

    Box(
        modifier = Modifier
            .offset { IntOffset(boxX, boxY) }
            .size(width = boxWDp, height = boxHDp)
            .graphicsLayer { rotationZ = layer.rotation }
    ) {
        // Main Text Box Body
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(
                    width = if (isSelected) 1.5.dp else 0.75.dp,
                    color = if (isSelected) MangaPrimary else MangaPrimary.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(4.dp)
                )
                .pointerInput(layer.id) {
                    detectTapGestures(
                        onTap = { onSelect() },
                        onDoubleTap = { onDoubleTap() }
                    )
                }
                .pointerInput(layer.id, renderedW, renderedH) {
                    detectDragGestures(
                        onDragStart = {
                            onSelect()
                            onBeginGesture()
                        },
                        onDragEnd = { onEndGesture() },
                        onDragCancel = { onEndGesture() },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            onDragDelta(dragAmount.x / renderedW, dragAmount.y / renderedH)
                        }
                    )
                }
                .padding(2.dp),
            contentAlignment = Alignment.Center
        ) {
            if (layer.text.isBlank()) {
                Text(
                    text = "Ketuk 2x isi teks",
                    style = MaterialTheme.typography.labelSmall,
                    color = MangaPrimary,
                    textAlign = TextAlign.Center
                )
            } else {
                // Outline pass first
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
                // Fill pass on top
                Text(
                    text = layer.text,
                    style = baseStyle.copy(color = Color(layer.colorArgb)),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (isSelected) {
            // Top Rotation Handle
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, -rotateHandleOffsetY) }
                    .size(48.dp)
                    .pointerInput(layer.id) {
                        detectDragGestures(
                            onDragStart = { onBeginGesture() },
                            onDragEnd = { onEndGesture() },
                            onDragCancel = { onEndGesture() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onRotateDelta(dragAmount.x * 0.65f)
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(MangaPrimary)
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.RotateRight,
                        contentDescription = "Putar kotak teks",
                        tint = Color(0xFF0A1026),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // 4 Corner Resize Handles (48dp hit target around 14dp visual circle)
            CornerResizeHandle(
                alignment = Alignment.TopStart,
                offset = IntOffset(-handleOffsetPx, -handleOffsetPx),
                onBegin = onBeginGesture,
                onEnd = onEndGesture,
                onDrag = { dx, dy -> onResizeCorner(CornerHandle.TOP_LEFT, dx / renderedW, dy / renderedH) }
            )
            CornerResizeHandle(
                alignment = Alignment.TopEnd,
                offset = IntOffset(handleOffsetPx, -handleOffsetPx),
                onBegin = onBeginGesture,
                onEnd = onEndGesture,
                onDrag = { dx, dy -> onResizeCorner(CornerHandle.TOP_RIGHT, dx / renderedW, dy / renderedH) }
            )
            CornerResizeHandle(
                alignment = Alignment.BottomStart,
                offset = IntOffset(-handleOffsetPx, handleOffsetPx),
                onBegin = onBeginGesture,
                onEnd = onEndGesture,
                onDrag = { dx, dy -> onResizeCorner(CornerHandle.BOTTOM_LEFT, dx / renderedW, dy / renderedH) }
            )
            CornerResizeHandle(
                alignment = Alignment.BottomEnd,
                offset = IntOffset(handleOffsetPx, handleOffsetPx),
                onBegin = onBeginGesture,
                onEnd = onEndGesture,
                onDrag = { dx, dy -> onResizeCorner(CornerHandle.BOTTOM_RIGHT, dx / renderedW, dy / renderedH) }
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.CornerResizeHandle(
    alignment: Alignment,
    offset: IntOffset,
    onBegin: () -> Unit,
    onEnd: () -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    Box(
        modifier = Modifier
            .align(alignment)
            .offset { offset }
            .size(48.dp)
            .pointerInput(alignment) {
                detectDragGestures(
                    onDragStart = { onBegin() },
                    onDragEnd = { onEnd() },
                    onDragCancel = { onEnd() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDrag(dragAmount.x, dragAmount.y)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(Color.White)
                .border(2.dp, MangaPrimary, CircleShape)
        )
    }
}

private fun resizeNormalizedBox(
    layer: TextLayer,
    corner: CornerHandle,
    dx: Float,
    dy: Float
): TextLayer {
    val minSize = 0.06f
    var left = layer.x
    var top = layer.y
    var right = layer.x + layer.width
    var bottom = layer.y + layer.height

    when (corner) {
        CornerHandle.TOP_LEFT -> {
            left = (left + dx).coerceAtMost(right - minSize)
            top = (top + dy).coerceAtMost(bottom - minSize)
        }
        CornerHandle.TOP_RIGHT -> {
            right = (right + dx).coerceAtLeast(left + minSize)
            top = (top + dy).coerceAtMost(bottom - minSize)
        }
        CornerHandle.BOTTOM_LEFT -> {
            left = (left + dx).coerceAtMost(right - minSize)
            bottom = (bottom + dy).coerceAtLeast(top + minSize)
        }
        CornerHandle.BOTTOM_RIGHT -> {
            right = (right + dx).coerceAtLeast(left + minSize)
            bottom = (bottom + dy).coerceAtLeast(top + minSize)
        }
    }

    return layer.copy(
        x = left.coerceIn(-0.1f, 0.95f),
        y = top.coerceIn(-0.1f, 0.95f),
        width = (right - left).coerceIn(minSize, 1.1f),
        height = (bottom - top).coerceIn(minSize, 1.1f)
    )
}
