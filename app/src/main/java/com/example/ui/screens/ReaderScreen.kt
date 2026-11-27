package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.JobWithPages
import com.example.data.local.PageResult
import com.example.data.model.PageStatus
import com.example.data.model.TextLayer
import com.example.ui.editor.EditorFontManager
import com.example.ui.reader.ReaderBitmapManager
import com.example.ui.reader.ReaderViewMode
import com.example.ui.theme.MangaBackground
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaPrimaryContainer
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

@Composable
fun ReaderScreen(
    jobWithPages: JobWithPages?,
    initialFocusPageId: Long?,
    fontManager: EditorFontManager,
    parseLayers: (PageResult) -> List<TextLayer>,
    onSaveScrollPosition: (jobId: Long, pageIndex: Int, scrollOffset: Int) -> Unit,
    onBack: () -> Unit
) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
        }
    }

    BackHandler(onBack = onBack)

    if (jobWithPages == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MangaBackground),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = MangaPrimary)
        }
        return
    }

    val donePages = remember(jobWithPages.pages) {
        jobWithPages.pages
            .sortedBy { it.pageIndex }
            .filter { it.status == PageStatus.DONE.name && !it.resultPath.isNullOrBlank() }
    }

    if (donePages.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MangaBackground)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Kembali",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "Belum ada halaman selesai untuk dibaca.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        return
    }

    val initialListIndex = remember(jobWithPages.job.id, initialFocusPageId, donePages.size) {
        if (initialFocusPageId != null && initialFocusPageId > 0L) {
            val match = donePages.indexOfFirst { it.id == initialFocusPageId }
            if (match >= 0) match else jobWithPages.job.readerLastPageIndex.coerceIn(0, donePages.lastIndex)
        } else {
            jobWithPages.job.readerLastPageIndex.coerceIn(0, donePages.lastIndex)
        }
    }
    val initialScrollOffset = remember(jobWithPages.job.id, initialFocusPageId) {
        if (initialFocusPageId != null && initialFocusPageId > 0L) {
            0
        } else {
            jobWithPages.job.readerLastScrollOffset.coerceAtLeast(0)
        }
    }

    ReaderContent(
        jobId = jobWithPages.job.id,
        pages = donePages,
        initialIndex = initialListIndex,
        initialOffset = initialScrollOffset,
        fontManager = fontManager,
        parseLayers = parseLayers,
        onSaveScrollPosition = onSaveScrollPosition,
        onBack = onBack
    )
}

@OptIn(FlowPreview::class)
@Composable
private fun ReaderContent(
    jobId: Long,
    pages: List<PageResult>,
    initialIndex: Int,
    initialOffset: Int,
    fontManager: EditorFontManager,
    parseLayers: (PageResult) -> List<TextLayer>,
    onSaveScrollPosition: (jobId: Long, pageIndex: Int, scrollOffset: Int) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val bitmapManager = remember(context, fontManager) {
        ReaderBitmapManager(
            context = context.applicationContext,
            fontManager = fontManager,
            parseLayers = parseLayers
        )
    }

    DisposableEffect(bitmapManager) {
        onDispose {
            bitmapManager.clearAndRecycleAll()
        }
    }

    val hasOriginalFiles = remember(pages) {
        pages.any { it.originalLocalPath.isNotBlank() && File(it.originalLocalPath).exists() }
    }

    var viewMode by remember(hasOriginalFiles) {
        mutableStateOf(ReaderViewMode.TRANSLATED)
    }
    if (viewMode == ReaderViewMode.ORIGINAL && !hasOriginalFiles) {
        viewMode = ReaderViewMode.TRANSLATED
    }

    val availableModes = remember(hasOriginalFiles) {
        if (hasOriginalFiles) {
            listOf(ReaderViewMode.TRANSLATED, ReaderViewMode.CLEAN, ReaderViewMode.ORIGINAL)
        } else {
            listOf(ReaderViewMode.TRANSLATED, ReaderViewMode.CLEAN)
        }
    }

    var showBars by remember { mutableStateOf(true) }
    var isAutoScrolling by remember { mutableStateOf(false) }
    var autoScrollSpeed by remember { mutableFloatStateOf(2f) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }

    val lazyListState: LazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialIndex,
        initialFirstVisibleItemScrollOffset = initialOffset
    )

    val currentPageIndex by remember {
        derivedStateOf {
            val layoutInfo = lazyListState.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            val centered = layoutInfo.visibleItemsInfo.minByOrNull { item ->
                val itemCenter = item.offset + item.size / 2
                abs(itemCenter - viewportCenter)
            }
            (centered?.index ?: lazyListState.firstVisibleItemIndex).coerceIn(0, pages.lastIndex)
        }
    }

    // Update lazy bitmap window (visible pages + 1 ahead)
    LaunchedEffect(pages, viewMode) {
        snapshotFlow {
            val visible = lazyListState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: lazyListState.firstVisibleItemIndex
            val last = visible.lastOrNull()?.index ?: first
            first to last
        }
            .distinctUntilChanged()
            .collect { (first, last) ->
                bitmapManager.updateRenderWindow(
                    pages = pages,
                    firstVisibleIndex = first,
                    lastVisibleIndex = last,
                    viewMode = viewMode
                )
            }
    }

    // Save last scroll position per job periodically and on exit
    val latestOnSave by rememberUpdatedState(onSaveScrollPosition)
    LaunchedEffect(jobId) {
        snapshotFlow {
            lazyListState.firstVisibleItemIndex to lazyListState.firstVisibleItemScrollOffset
        }
            .distinctUntilChanged()
            .debounce(350L)
            .collect { (idx, off) ->
                latestOnSave(jobId, idx, off)
            }
    }

    DisposableEffect(jobId) {
        onDispose {
            latestOnSave(
                jobId,
                lazyListState.firstVisibleItemIndex,
                lazyListState.firstVisibleItemScrollOffset
            )
        }
    }

    // Smooth auto-scroll loop
    LaunchedEffect(isAutoScrolling, autoScrollSpeed) {
        if (!isAutoScrolling) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (isAutoScrolling) {
            val frameNanos = withFrameNanos { it }
            val dtSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNanos = frameNanos
            val dpPerSec = 45f + (autoScrollSpeed - 1f) * 55f
            val pxDelta = with(density) { dpPerSec.dp.toPx() } * dtSec
            val consumed = lazyListState.scrollBy(pxDelta)
            if (consumed < pxDelta * 0.1f && !lazyListState.canScrollForward) {
                isAutoScrolling = false
            }
        }
    }

    val exitReader: () -> Unit = {
        latestOnSave(
            jobId,
            lazyListState.firstVisibleItemIndex,
            lazyListState.firstVisibleItemScrollOffset
        )
        onBack()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MangaBackground)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showBars = !showBars }
                )
            }
    ) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerWDp = maxWidth

        val activeBitmaps = bitmapManager.activeBitmaps

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(containerW) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val oldScale = zoomScale
                                val newScale = (oldScale * zoomChange).coerceIn(1f, 3f)
                                val maxPanX = ((containerW * (newScale - 1f)) / 2f).coerceAtLeast(0f)

                                zoomScale = newScale
                                panX = if (newScale <= 1.01f) {
                                    0f
                                } else {
                                    (panX + panChange.x).coerceIn(-maxPanX, maxPanX)
                                }

                                if (abs(panChange.y) > 0.5f) {
                                    scope.launch {
                                        lazyListState.scrollBy(-panChange.y)
                                    }
                                }
                                event.changes.forEach { it.consume() }
                            } else if (zoomScale > 1.02f && pressed.size == 1) {
                                val change = pressed.first()
                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                if (abs(dx) > abs(dy) * 1.15f && abs(dx) > 1.5f) {
                                    val maxPanX = ((containerW * (zoomScale - 1f)) / 2f).coerceAtLeast(0f)
                                    panX = (panX + dx).coerceIn(-maxPanX, maxPanX)
                                    change.consume()
                                }
                            }
                        }
                    }
                }
        ) {
            LazyColumn(
                state = lazyListState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("reader_lazy_column"),
                contentPadding = PaddingValues(0.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                itemsIndexed(pages, key = { _, p -> p.id }) { _, page ->
                    val imgW = page.imageWidth.takeIf { it > 0 }?.toFloat() ?: 1000f
                    val imgH = page.imageHeight.takeIf { it > 0 }?.toFloat() ?: 1400f
                    val aspect = imgH / imgW
                    val pageHeightDp = containerWDp * aspect * zoomScale
                    val renderedImageBitmap = activeBitmaps[page.id]

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(pageHeightDp)
                            .clipToBounds()
                            .background(MangaBackground),
                        contentAlignment = Alignment.Center
                    ) {
                        if (renderedImageBitmap != null) {
                            Image(
                                bitmap = renderedImageBitmap,
                                contentDescription = "Halaman ${page.pageIndex + 1}",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier
                                    .requiredWidth(containerWDp * zoomScale)
                                    .height(pageHeightDp)
                                    .graphicsLayer {
                                        translationX = panX
                                    }
                            )
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                    color = MangaPrimary.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Overlay Bar
        AnimatedVisibility(
            visible = showBars,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = MangaSurface.copy(alpha = 0.94f),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .testTag("reader_top_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = exitReader,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reader_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Kembali",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "${currentPageIndex + 1}/${pages.size}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("reader_page_indicator")
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        availableModes.forEach { mode ->
                            val selected = viewMode == mode
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) MangaPrimaryContainer else MangaSurfaceVariant)
                                    .border(
                                        width = if (selected) 1.dp else 0.5.dp,
                                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { viewMode = mode }
                                    .padding(horizontal = 10.dp, vertical = 10.dp)
                                    .testTag("reader_mode_${mode.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MangaPrimary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Auto-Scroll & Zoom Overlay Bar
        AnimatedVisibility(
            visible = showBars,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = MangaSurface.copy(alpha = 0.94f),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag("reader_bottom_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = { isAutoScrolling = !isAutoScrolling },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isAutoScrolling) MangaPrimaryContainer else MangaSurfaceVariant)
                            .testTag("reader_autoscroll_toggle")
                    ) {
                        Icon(
                            imageVector = if (isAutoScrolling) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isAutoScrolling) "Jeda gulir otomatis" else "Mulai gulir otomatis",
                            tint = if (isAutoScrolling) MangaPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Speed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Gulir Otomatis: ${"%.1f".format(autoScrollSpeed)}x",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Slider(
                            value = autoScrollSpeed,
                            onValueChange = { autoScrollSpeed = it },
                            valueRange = 1f..5f,
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("reader_autoscroll_slider")
                        )
                    }

                    if (zoomScale > 1.05f) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MangaSurfaceVariant)
                                .clickable {
                                    zoomScale = 1f
                                    panX = 0f
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag("reader_zoom_reset"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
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
                                    color = MangaPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Mini pause pill when auto-scrolling with bars hidden
        AnimatedVisibility(
            visible = isAutoScrolling && !showBars,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(14.dp)
        ) {
            Surface(
                color = MangaSurface.copy(alpha = 0.85f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, MangaPrimary.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable { isAutoScrolling = false }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Pause,
                        contentDescription = "Jeda gulir otomatis",
                        tint = MangaPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Jeda",
                        style = MaterialTheme.typography.labelSmall,
                        color = MangaPrimary
                    )
                }
            }
        }
    }
}
