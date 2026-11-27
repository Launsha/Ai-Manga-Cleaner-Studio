package com.example.ui.reader

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.data.local.PageResult
import com.example.data.model.TextLayer
import com.example.domain.pipeline.BitmapUtils
import com.example.domain.pipeline.MangaTextExporter
import com.example.ui.editor.EditorFontManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

enum class ReaderViewMode(val label: String) {
    TRANSLATED("Terjemahan"),
    CLEAN("Bersih"),
    ORIGINAL("Asli")
}

data class CachedReaderPage(
    val key: String,
    val pageId: Long,
    val bitmap: Bitmap,
    val imageBitmap: ImageBitmap
)

/**
 * Memory-safe LRU bitmap cache (max 3 bitmaps) for Manhwa Reader on 2GB RAM devices.
 * Renders only visible pages plus 1 ahead, detaches evicted bitmaps from UI state first,
 * and recycles their native memory on the main thread after composition updates.
 */
class ReaderBitmapManager(
    private val context: Context,
    private val fontManager: EditorFontManager,
    private val parseLayers: (PageResult) -> List<TextLayer>
) {
    companion object {
        const val MAX_CACHED_BITMAPS = 3
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val lruCache = object : LinkedHashMap<String, CachedReaderPage>(
        MAX_CACHED_BITMAPS + 1,
        0.75f,
        true
    ) {}

    var activeBitmaps by mutableStateOf<Map<Long, ImageBitmap>>(emptyMap())
        private set

    private var windowJob: Job? = null

    fun updateRenderWindow(
        pages: List<PageResult>,
        firstVisibleIndex: Int,
        lastVisibleIndex: Int,
        viewMode: ReaderViewMode
    ) {
        if (pages.isEmpty()) return
        val start = firstVisibleIndex.coerceIn(0, pages.lastIndex)
        val end = (lastVisibleIndex + 1).coerceIn(start, pages.lastIndex)
        val targetPages = pages.subList(start, end + 1).take(MAX_CACHED_BITMAPS)

        windowJob?.cancel()
        windowJob = scope.launch {
            val neededKeys = targetPages.map { cacheKey(it, viewMode) }.toSet()

            // Publish current cache hits immediately and evict out-of-window items if > MAX
            mutex.withLock {
                val toRecycle = mutableListOf<Bitmap>()
                val iterator = lruCache.entries.iterator()
                while (iterator.hasNext() && lruCache.size > MAX_CACHED_BITMAPS) {
                    val entry = iterator.next()
                    if (entry.key !in neededKeys) {
                        toRecycle.add(entry.value.bitmap)
                        iterator.remove()
                    }
                }
                publishActiveMapLocked()
                scheduleRecycle(toRecycle)
            }

            // Render missing pages sequentially to keep peak memory strictly bounded
            for (page in targetPages) {
                val key = cacheKey(page, viewMode)
                val alreadyCached = mutex.withLock {
                    val hit = lruCache[key]
                    if (hit != null && !hit.bitmap.isRecycled) {
                        publishActiveMapLocked()
                        true
                    } else {
                        false
                    }
                }
                if (alreadyCached) continue

                val rendered = renderPageBitmap(page, viewMode) ?: continue
                mutex.withLock {
                    val toRecycle = mutableListOf<Bitmap>()
                    // Remove any old entry for the same pageId (e.g. previous view mode)
                    val samePageKeys = lruCache.keys.filter { k -> lruCache[k]?.pageId == page.id }
                    samePageKeys.forEach { k ->
                        lruCache.remove(k)?.bitmap?.let { toRecycle.add(it) }
                    }

                    lruCache[key] = CachedReaderPage(
                        key = key,
                        pageId = page.id,
                        bitmap = rendered,
                        imageBitmap = rendered.asImageBitmap()
                    )

                    while (lruCache.size > MAX_CACHED_BITMAPS) {
                        val eldestKey = lruCache.entries.firstOrNull()?.key ?: break
                        lruCache.remove(eldestKey)?.bitmap?.let { toRecycle.add(it) }
                    }

                    publishActiveMapLocked()
                    scheduleRecycle(toRecycle)
                }
            }
        }
    }

    private fun renderPageBitmap(page: PageResult, viewMode: ReaderViewMode): Bitmap? {
        val layers = if (viewMode == ReaderViewMode.TRANSLATED) parseLayers(page) else emptyList()
        val sourcePath = when (viewMode) {
            ReaderViewMode.ORIGINAL -> {
                page.originalLocalPath.takeIf { it.isNotBlank() && File(it).exists() }
                    ?: page.resultPath?.takeIf { File(it).exists() }
            }
            ReaderViewMode.CLEAN, ReaderViewMode.TRANSLATED -> {
                page.resultPath?.takeIf { File(it).exists() }
                    ?: page.originalLocalPath.takeIf { it.isNotBlank() && File(it).exists() }
            }
        } ?: return null

        val mutableNeeded = viewMode == ReaderViewMode.TRANSLATED && layers.isNotEmpty()
        return runCatching {
            val bmp = BitmapUtils.decodeForReader(
                filePath = sourcePath,
                mutableNeeded = mutableNeeded,
                maxLongSide = 1600
            )
            if (mutableNeeded) {
                MangaTextExporter.drawLayersOntoBitmap(bmp, layers, fontManager)
            }
            bmp
        }.getOrNull()
    }

    private fun cacheKey(page: PageResult, viewMode: ReaderViewMode): String {
        return "${page.id}_${viewMode.name}_${page.textLayersJson.hashCode()}"
    }

    private suspend fun publishActiveMapLocked() {
        val snapshot = HashMap<Long, ImageBitmap>(lruCache.size)
        for (entry in lruCache.values) {
            if (!entry.bitmap.isRecycled) {
                snapshot[entry.pageId] = entry.imageBitmap
            }
        }
        withContext(Dispatchers.Main) {
            activeBitmaps = snapshot
        }
    }

    private fun scheduleRecycle(bitmaps: List<Bitmap>) {
        if (bitmaps.isEmpty()) return
        mainHandler.postDelayed({
            for (bmp in bitmaps) {
                if (!bmp.isRecycled) {
                    bmp.recycle()
                }
            }
        }, 120L)
    }

    fun clearAndRecycleAll() {
        windowJob?.cancel()
        val toRecycle = lruCache.values.map { it.bitmap }
        lruCache.clear()
        activeBitmaps = emptyMap()
        scheduleRecycle(toRecycle)
        scope.cancel()
    }
}
