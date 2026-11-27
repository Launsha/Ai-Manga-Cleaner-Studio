package com.example.domain.pipeline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.example.data.local.AppSettings
import com.example.data.model.BlockRegionType
import com.example.data.model.CleanMode
import com.example.data.model.DetectedTextBlock
import com.example.data.model.OcrBlock
import com.example.data.model.RectBox
import com.example.data.model.TextLayer
import com.example.data.remote.GeminiInpaintClient
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

data class ProcessedPageOutput(
    val originalLocalPath: String,
    val resultPath: String,
    val width: Int,
    val height: Int,
    val blocks: List<DetectedTextBlock>,
    val blocksJson: String,
    val ocrBlocksJson: String
)

class MangaPageProcessor(
    private val context: Context,
    private val detector: MlKitTextDetector = MlKitTextDetector(),
    private val geminiClient: GeminiInpaintClient = GeminiInpaintClient()
) {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val blockListType = Types.newParameterizedType(List::class.java, DetectedTextBlock::class.java)
    private val blockAdapter = moshi.adapter<List<DetectedTextBlock>>(blockListType)
    private val ocrListType = Types.newParameterizedType(List::class.java, OcrBlock::class.java)
    private val ocrAdapter = moshi.adapter<List<OcrBlock>>(ocrListType)
    private val layerListType = Types.newParameterizedType(List::class.java, TextLayer::class.java)
    private val layerAdapter = moshi.adapter<List<TextLayer>>(layerListType)

    fun serializeBlocks(blocks: List<DetectedTextBlock>): String =
        blockAdapter.toJson(blocks)

    fun deserializeBlocks(json: String?): List<DetectedTextBlock> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { blockAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())
    }

    fun serializeOcrBlocks(blocks: List<OcrBlock>): String =
        ocrAdapter.toJson(blocks)

    fun deserializeOcrBlocks(json: String?): List<OcrBlock> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { ocrAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())
    }

    fun serializeTextLayers(layers: List<TextLayer>): String =
        layerAdapter.toJson(layers)

    fun deserializeTextLayers(json: String?): List<TextLayer> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { layerAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())
    }

    suspend fun processPage(
        pageId: Long,
        cachedInputPath: String?,
        existingOriginalLocalPath: String?,
        mode: CleanMode,
        settings: AppSettings,
        onStatusMessage: (String) -> Unit
    ): ProcessedPageOutput {
        val importedDir = File(context.filesDir, "imported").apply { mkdirs() }
        val cleanedDir = File(context.filesDir, "cleaned").apply { mkdirs() }
        val cropCacheDir = File(context.filesDir, "crops/page_$pageId").apply { mkdirs() }

        val originalFile = if (!existingOriginalLocalPath.isNullOrBlank() && File(existingOriginalLocalPath).exists()) {
            File(existingOriginalLocalPath)
        } else {
            val localCachePath = cachedInputPath?.takeIf { it.isNotBlank() }
                ?: throw ImageOpenException(
                    FileNotFoundException("Path file cache lokal kosong")
                )
            val target = File(importedDir, "orig_${pageId}_${System.currentTimeMillis()}.png")
            val decoded = BitmapUtils.decodeAndDownscaleFromFile(localCachePath, settings.maxImageSize)
            try {
                BitmapUtils.saveBitmapAsPng(decoded, target)
            } catch (e: SecurityException) {
                throw ImageOpenException(e)
            } catch (e: IOException) {
                throw ImageOpenException(e)
            } finally {
                decoded.recycle()
            }
            target
        }

        val workingBitmap = BitmapUtils.decodeMutableBitmap(originalFile.absolutePath)
        val width = workingBitmap.width
        val height = workingBitmap.height

        try {
            onStatusMessage("Mendeteksi teks (JP/CN/KO/Latin)...")
            val rawClusters = detector.detectAllScripts(workingBitmap)

            val classifiedBlocks = rawClusters.map { cluster ->
                val classification = BubbleClassifier.classify(workingBitmap, cluster.boundingBox)
                val shouldClean = when (mode) {
                    CleanMode.BUBBLE_ONLY -> classification.regionType == BlockRegionType.INSIDE_BUBBLE
                    CleanMode.BUBBLE_AND_SFX -> classification.regionType == BlockRegionType.INSIDE_BUBBLE ||
                        classification.regionType == BlockRegionType.OUTSIDE_SFX
                    CleanMode.ALL_TEXT -> true
                }
                DetectedTextBlock(
                    id = UUID.randomUUID().toString(),
                    left = cluster.boundingBox.left,
                    top = cluster.boundingBox.top,
                    right = cluster.boundingBox.right,
                    bottom = cluster.boundingBox.bottom,
                    lineRects = cluster.lineBoxes.map { RectBox(it.left, it.top, it.right, it.bottom) },
                    text = cluster.text,
                    regionType = classification.regionType,
                    sampledColorArgb = classification.sampledBackgroundColor,
                    isCleanEnabled = shouldClean,
                    inpaintCropPath = null
                )
            }.toMutableList()

            val updatedBlocks = mutableListOf<DetectedTextBlock>()
            for ((index, block) in classifiedBlocks.withIndex()) {
                if (!block.isCleanEnabled || block.regionType == BlockRegionType.INSIDE_BUBBLE) {
                    updatedBlocks.add(block)
                    continue
                }

                onStatusMessage("Inpainting AI area luar balon (${index + 1}/${classifiedBlocks.size})...")
                val pad = 36
                val cropLeft = (block.left - pad).coerceAtLeast(0)
                val cropTop = (block.top - pad).coerceAtLeast(0)
                val cropRight = (block.right + pad).coerceAtMost(width)
                val cropBottom = (block.bottom + pad).coerceAtMost(height)
                val cropW = (cropRight - cropLeft).coerceAtLeast(1)
                val cropH = (cropBottom - cropTop).coerceAtLeast(1)

                val cropBmp = Bitmap.createBitmap(workingBitmap, cropLeft, cropTop, cropW, cropH)
                val inpaintedBmp = try {
                    geminiClient.inpaintCrop(
                        cropBitmap = cropBmp,
                        detectedText = block.text,
                        apiKey = settings.apiKey,
                        modelName = settings.geminiModel,
                        onRateLimitWait = onStatusMessage
                    )
                } finally {
                    cropBmp.recycle()
                }

                val cropFile = File(cropCacheDir, "crop_${block.id}.png")
                try {
                    BitmapUtils.saveBitmapAsPng(inpaintedBmp, cropFile)
                } finally {
                    inpaintedBmp.recycle()
                }
                updatedBlocks.add(block.copy(inpaintCropPath = cropFile.absolutePath))
            }

            applyCleanBlocksToBitmap(workingBitmap, updatedBlocks)

            val resultFile = File(cleanedDir, "clean_${pageId}.png")
            BitmapUtils.saveBitmapAsPng(workingBitmap, resultFile)

            val ocrBlocks = updatedBlocks.map { block ->
                val imgW = width.toFloat().coerceAtLeast(1f)
                val imgH = height.toFloat().coerceAtLeast(1f)
                OcrBlock(
                    id = block.id,
                    text = block.text,
                    left = (block.left / imgW).coerceIn(0f, 1f),
                    top = (block.top / imgH).coerceIn(0f, 1f),
                    right = (block.right / imgW).coerceIn(0f, 1f),
                    bottom = (block.bottom / imgH).coerceIn(0f, 1f)
                )
            }

            return ProcessedPageOutput(
                originalLocalPath = originalFile.absolutePath,
                resultPath = resultFile.absolutePath,
                width = width,
                height = height,
                blocks = updatedBlocks,
                blocksJson = serializeBlocks(updatedBlocks),
                ocrBlocksJson = serializeOcrBlocks(ocrBlocks)
            )
        } finally {
            workingBitmap.recycle()
        }
    }

    /**
     * Re-renders the cleaned PNG from the cached original bitmap and updated block toggles.
     * If a newly enabled outside-bubble block doesn't have an inpainted crop cached yet,
     * calls Gemini REST inpainting on-demand and caches it.
     */
    suspend fun recomposeFromBlocks(
        pageId: Long,
        originalLocalPath: String,
        resultPath: String,
        blocks: List<DetectedTextBlock>,
        settings: AppSettings,
        onStatusMessage: (String) -> Unit
    ): Pair<String, List<DetectedTextBlock>> {
        val workingBitmap = BitmapUtils.decodeMutableBitmap(originalLocalPath)
        val width = workingBitmap.width
        val height = workingBitmap.height
        val cropCacheDir = File(context.filesDir, "crops/page_$pageId").apply { mkdirs() }

        try {
            val resolvedBlocks = blocks.map { block ->
                if (block.isCleanEnabled &&
                    block.regionType != BlockRegionType.INSIDE_BUBBLE &&
                    (block.inpaintCropPath == null || !File(block.inpaintCropPath).exists())
                ) {
                    onStatusMessage("Menjalankan inpainting AI untuk blok yang diaktifkan...")
                    val pad = 36
                    val cropLeft = (block.left - pad).coerceAtLeast(0)
                    val cropTop = (block.top - pad).coerceAtLeast(0)
                    val cropRight = (block.right + pad).coerceAtMost(width)
                    val cropBottom = (block.bottom + pad).coerceAtMost(height)
                    val cropBmp = Bitmap.createBitmap(
                        workingBitmap,
                        cropLeft,
                        cropTop,
                        (cropRight - cropLeft).coerceAtLeast(1),
                        (cropBottom - cropTop).coerceAtLeast(1)
                    )
                    val inpainted = try {
                        geminiClient.inpaintCrop(
                            cropBitmap = cropBmp,
                            detectedText = block.text,
                            apiKey = settings.apiKey,
                            modelName = settings.geminiModel,
                            onRateLimitWait = onStatusMessage
                        )
                    } finally {
                        cropBmp.recycle()
                    }
                    val cropFile = File(cropCacheDir, "crop_${block.id}.png")
                    try {
                        BitmapUtils.saveBitmapAsPng(inpainted, cropFile)
                    } finally {
                        inpainted.recycle()
                    }
                    block.copy(inpaintCropPath = cropFile.absolutePath)
                } else {
                    block
                }
            }

            applyCleanBlocksToBitmap(workingBitmap, resolvedBlocks)
            val targetFile = File(resultPath)
            BitmapUtils.saveBitmapAsPng(workingBitmap, targetFile)
            return Pair(serializeBlocks(resolvedBlocks), resolvedBlocks)
        } finally {
            workingBitmap.recycle()
        }
    }

    private fun applyCleanBlocksToBitmap(
        bitmap: Bitmap,
        blocks: List<DetectedTextBlock>
    ) {
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        // Pass 1: Inside bubble blocks - preserve dark bubble outline pixels while cleanly erasing text
        for (block in blocks) {
            if (!block.isCleanEnabled || block.regionType != BlockRegionType.INSIDE_BUBBLE) continue
            paint.color = block.sampledColorArgb
            val rects = block.lineRects.ifEmpty {
                listOf(RectBox(block.left, block.top, block.right, block.bottom))
            }
            for (r in rects) {
                val expand = 5
                val left = (r.left - expand).coerceAtLeast(0)
                val top = (r.top - expand).coerceAtLeast(0)
                val right = (r.right + expand).coerceAtMost(bitmap.width)
                val bottom = (r.bottom + expand).coerceAtMost(bitmap.height)
                if (right > left && bottom > top) {
                    fillBubbleInteriorSafe(bitmap, Rect(left, top, right, bottom), block.sampledColorArgb)
                }
            }
        }

        // Pass 2: Outside bubble blocks - paste Gemini inpainted crops with feathered edges
        for (block in blocks) {
            if (!block.isCleanEnabled || block.regionType == BlockRegionType.INSIDE_BUBBLE) continue
            val cropPath = block.inpaintCropPath ?: continue
            val cropFile = File(cropPath)
            if (!cropFile.exists()) continue

            val patch = BitmapFactory.decodeFile(cropFile.absolutePath) ?: continue
            try {
                val pad = 36
                val destX = (block.left - pad).coerceAtLeast(0)
                val destY = (block.top - pad).coerceAtLeast(0)
                val clampedW = min(patch.width, bitmap.width - destX)
                val clampedH = min(patch.height, bitmap.height - destY)
                if (clampedW > 0 && clampedH > 0) {
                    val finalPatch = if (clampedW != patch.width || clampedH != patch.height) {
                        Bitmap.createBitmap(patch, 0, 0, clampedW, clampedH)
                    } else {
                        patch
                    }
                    BitmapUtils.pasteWithFeatheredEdges(bitmap, finalPatch, destX, destY, featherPx = 4)
                    if (finalPatch !== patch) finalPatch.recycle()
                }
            } finally {
                patch.recycle()
            }
        }

        // Keep canvas reference live until after loop if needed
        canvas.hashCode()
    }

    /**
     * Fills a text line rect inside a speech bubble while protecting dark structural
     * bubble outline edges on the outermost border pixels.
     */
    private fun fillBubbleInteriorSafe(bitmap: Bitmap, rect: Rect, fillColor: Int) {
        val w = rect.width()
        val h = rect.height()
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, rect.left, rect.top, w, h)

        for (y in 0 until h) {
            val isEdgeY = y <= 1 || y >= h - 2
            for (x in 0 until w) {
                val isEdgeX = x <= 1 || x >= w - 2
                val idx = y * w + x
                if (isEdgeX || isEdgeY) {
                    val px = pixels[idx]
                    val lum = (0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px))
                    // If the outermost 2px margin hits a very dark bubble line, leave it intact
                    if (lum > 95f) {
                        pixels[idx] = fillColor
                    }
                } else {
                    pixels[idx] = fillColor
                }
            }
        }
        bitmap.setPixels(pixels, 0, w, rect.left, rect.top, w, h)
    }
}
