package com.example.domain.pipeline

import android.graphics.Bitmap
import com.example.data.local.AppSettings
import com.example.data.local.GlossaryEntry
import com.example.data.local.PageResult
import com.example.data.model.OcrBlock
import com.example.data.model.ProposedGlossaryTerm
import com.example.data.model.ReadingOrder
import com.example.data.model.SourceLanguage
import com.example.data.model.TextAlignOption
import com.example.data.model.TextLayer
import com.example.data.model.TranslationLayerStatus
import com.example.data.model.TranslationProvider
import com.example.data.remote.EnraiTranslationClient
import com.example.data.remote.GeminiTranslationClient
import com.example.ui.editor.EditorFontManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MangaTranslationEngine(
    private val geminiClient: GeminiTranslationClient = GeminiTranslationClient(),
    private val enraiClient: EnraiTranslationClient = EnraiTranslationClient(),
    private val fontManager: EditorFontManager
) {

    fun sortOcrBlocksByReadingOrder(
        blocks: List<OcrBlock>,
        readingOrder: ReadingOrder
    ): List<OcrBlock> {
        if (blocks.size <= 1) return blocks

        // Cluster vertically overlapping blocks into horizontal reading tiers
        val sortedByTop = blocks.sortedBy { it.top }
        val clusters = mutableListOf<MutableList<OcrBlock>>()

        for (block in sortedByTop) {
            val blockHeight = (block.bottom - block.top).coerceAtLeast(0.01f)
            val targetCluster = clusters.firstOrNull { cluster ->
                val clusterTop = cluster.minOf { it.top }
                val clusterBottom = cluster.maxOf { it.bottom }
                val overlap = min(clusterBottom, block.bottom) - max(clusterTop, block.top)
                val clusterHeight = (clusterBottom - clusterTop).coerceAtLeast(0.01f)
                overlap > min(blockHeight, clusterHeight) * 0.30f
            }
            if (targetCluster != null) {
                targetCluster.add(block)
            } else {
                clusters.add(mutableListOf(block))
            }
        }

        val ordered = ArrayList<OcrBlock>(blocks.size)
        clusters.sortBy { cluster -> cluster.minOf { it.top } }
        for (cluster in clusters) {
            val sortedCluster = when (readingOrder) {
                ReadingOrder.RTL_MANGA -> cluster.sortedByDescending { (it.left + it.right) / 2f }
                ReadingOrder.LTR_MANHWA -> cluster.sortedBy { (it.left + it.right) / 2f }
            }
            ordered.addAll(sortedCluster)
        }
        return ordered
    }

    suspend fun translatePage(
        page: PageResult,
        ocrBlocks: List<OcrBlock>,
        existingLayers: List<TextLayer>,
        glossary: List<GlossaryEntry>,
        previousLines: List<String>,
        settings: AppSettings,
        overwriteEdited: Boolean,
        onStatusMessage: (String) -> Unit
    ): List<TextLayer> = withContext(Dispatchers.Default) {
        val sortedBlocks = sortOcrBlocksByReadingOrder(ocrBlocks, settings.readingOrder)
        if (sortedBlocks.isEmpty()) {
            return@withContext existingLayers
        }

        // Determine which blocks actually need translation if preserving EDITED layers
        val editedByBlockId = existingLayers
            .filter { it.translationStatus == TranslationLayerStatus.EDITED && !it.sourceBlockId.isNullOrBlank() }
            .associateBy { it.sourceBlockId!! }

        val blocksToRequest = if (overwriteEdited) {
            sortedBlocks
        } else {
            sortedBlocks.filter { block ->
                val existing = editedByBlockId[block.id] ?: findOverlappingEditedLayer(block, existingLayers)
                existing == null
            }
        }

        if (blocksToRequest.isEmpty()) {
            return@withContext existingLayers
        }

        val expectedIds = blocksToRequest.map { it.id }.toSet()
        val prompt = buildPagePrompt(
            blocksToTranslate = blocksToRequest,
            allSortedBlocks = sortedBlocks,
            glossary = glossary,
            previousLines = previousLines,
            settings = settings
        )

        val optionalBitmap = loadOptionalContextBitmap(page, settings)
        val translations = try {
            when (settings.translationProvider) {
                TranslationProvider.GEMINI -> geminiClient.translateBlocks(
                    promptText = prompt,
                    expectedIds = expectedIds,
                    pageBitmap = optionalBitmap,
                    apiKey = settings.apiKey,
                    modelName = settings.geminiModel,
                    onRateLimitWait = onStatusMessage
                )
                TranslationProvider.ENRAI -> enraiClient.translateBlocks(
                    promptText = prompt,
                    expectedIds = expectedIds,
                    apiKey = settings.enraiApiKey,
                    modelName = settings.enraiModel,
                    onRateLimitWait = onStatusMessage
                )
            }
        } finally {
            optionalBitmap?.recycle()
        }

        val translatedMap = translations.associate { it.id to it.translation }
        val defaultFontKey = fontManager.fonts.value.firstOrNull()?.key ?: "comic_neue"
        val effW = max(page.imageWidth, 1000)
        val effH = max(page.imageHeight, 1000)
        val fontOption = fontManager.getFontOption(defaultFontKey)

        // Preserve non-AI manual layers and (if not overwriting) EDITED layers
        val keptLayers = existingLayers.filter { layer ->
            !layer.aiGenerated || (!overwriteEdited && layer.translationStatus == TranslationLayerStatus.EDITED)
        }.toMutableList()

        val existingAiByBlockId = existingLayers
            .filter { it.aiGenerated && !it.sourceBlockId.isNullOrBlank() }
            .associateBy { it.sourceBlockId!! }

        val newAiLayers = mutableListOf<TextLayer>()
        for (block in sortedBlocks) {
            val isPreservedEdited = !overwriteEdited &&
                (editedByBlockId.containsKey(block.id) || findOverlappingEditedLayer(block, keptLayers) != null)
            if (isPreservedEdited) continue

            val existingLayer = existingAiByBlockId[block.id]
            val translatedText = translatedMap[block.id]?.trim()
            val hasTranslation = !translatedText.isNullOrBlank()

            val x = (existingLayer?.x ?: block.left).coerceIn(0f, 0.96f)
            val y = (existingLayer?.y ?: block.top).coerceIn(0f, 0.96f)
            val w = (existingLayer?.width ?: (block.right - block.left)).coerceIn(0.10f, 0.92f)
            val h = (existingLayer?.height ?: (block.bottom - block.top)).coerceIn(0.05f, 0.85f)
            val fontKey = existingLayer?.fontKey ?: defaultFontKey
            val resolvedFont = fontManager.getFontOption(fontKey)
            val lineSpacing = existingLayer?.lineSpacing ?: 1.15f
            val bold = existingLayer?.bold ?: false
            val italic = existingLayer?.italic ?: false

            val fittedSize = if (hasTranslation) {
                MangaTextExporter.computeAutoFitFontSize(
                    text = translatedText!!,
                    boxWidthPx = (w * effW).roundToInt().coerceAtLeast(24),
                    boxHeightPx = (h * effH).roundToInt().coerceAtLeast(24),
                    imageWidthPx = effW,
                    typeface = resolvedFont.typeface,
                    bold = bold,
                    italic = italic,
                    lineSpacing = lineSpacing
                )
            } else {
                existingLayer?.fontSize ?: 22f
            }

            newAiLayers.add(
                TextLayer(
                    id = existingLayer?.id ?: UUID.randomUUID().toString(),
                    text = translatedText.orEmpty(),
                    originalText = block.text,
                    sourceBlockId = block.id,
                    aiOriginalText = translatedText,
                    aiGenerated = true,
                    translationStatus = if (hasTranslation) TranslationLayerStatus.DONE else TranslationLayerStatus.NONE,
                    x = x,
                    y = y,
                    width = w,
                    height = h,
                    rotation = existingLayer?.rotation ?: 0f,
                    fontKey = fontKey,
                    fontSize = fittedSize,
                    colorArgb = existingLayer?.colorArgb ?: 0xFF111111.toInt(),
                    strokeColorArgb = existingLayer?.strokeColorArgb ?: 0xFFFFFFFF.toInt(),
                    strokeWidth = existingLayer?.strokeWidth ?: 5f,
                    align = existingLayer?.align ?: TextAlignOption.CENTER,
                    bold = bold,
                    italic = italic,
                    lineSpacing = lineSpacing
                )
            )
        }

        // Order returned list consistently: kept manual/edited layers + new/updated AI layers
        return@withContext keptLayers + newAiLayers
    }

    suspend fun retranslateSingleBlock(
        page: PageResult,
        targetBlock: OcrBlock,
        allOcrBlocks: List<OcrBlock>,
        existingLayers: List<TextLayer>,
        glossary: List<GlossaryEntry>,
        previousLines: List<String>,
        settings: AppSettings,
        onStatusMessage: (String) -> Unit
    ): List<TextLayer> = withContext(Dispatchers.Default) {
        val sortedBlocks = sortOcrBlocksByReadingOrder(allOcrBlocks, settings.readingOrder)
        val prompt = buildSingleBlockPrompt(
            targetBlock = targetBlock,
            allSortedBlocks = sortedBlocks,
            glossary = glossary,
            previousLines = previousLines,
            settings = settings
        )

        val optionalBitmap = loadOptionalContextBitmap(page, settings)
        val result = try {
            when (settings.translationProvider) {
                TranslationProvider.GEMINI -> geminiClient.translateBlocks(
                    promptText = prompt,
                    expectedIds = setOf(targetBlock.id),
                    pageBitmap = optionalBitmap,
                    apiKey = settings.apiKey,
                    modelName = settings.geminiModel,
                    onRateLimitWait = onStatusMessage
                )
                TranslationProvider.ENRAI -> enraiClient.translateBlocks(
                    promptText = prompt,
                    expectedIds = setOf(targetBlock.id),
                    apiKey = settings.enraiApiKey,
                    modelName = settings.enraiModel,
                    onRateLimitWait = onStatusMessage
                )
            }
        } finally {
            optionalBitmap?.recycle()
        }

        val translatedText = result.firstOrNull { it.id == targetBlock.id }?.translation?.trim().orEmpty()
        val effW = max(page.imageWidth, 1000)
        val effH = max(page.imageHeight, 1000)
        val defaultFontKey = fontManager.fonts.value.firstOrNull()?.key ?: "comic_neue"

        val existingIdx = existingLayers.indexOfFirst {
            it.sourceBlockId == targetBlock.id
        }

        if (existingIdx >= 0) {
            val cur = existingLayers[existingIdx]
            val fontOption = fontManager.getFontOption(cur.fontKey)
            val fittedSize = if (translatedText.isNotBlank()) {
                MangaTextExporter.computeAutoFitFontSize(
                    text = translatedText,
                    boxWidthPx = (cur.width * effW).roundToInt().coerceAtLeast(24),
                    boxHeightPx = (cur.height * effH).roundToInt().coerceAtLeast(24),
                    imageWidthPx = effW,
                    typeface = fontOption.typeface,
                    bold = cur.bold,
                    italic = cur.italic,
                    lineSpacing = cur.lineSpacing
                )
            } else {
                cur.fontSize
            }
            val updatedLayer = cur.copy(
                text = translatedText,
                originalText = targetBlock.text,
                aiOriginalText = translatedText.ifBlank { null },
                aiGenerated = true,
                translationStatus = if (translatedText.isNotBlank()) TranslationLayerStatus.DONE else TranslationLayerStatus.NONE,
                fontSize = fittedSize
            )
            return@withContext existingLayers.toMutableList().apply { set(existingIdx, updatedLayer) }
        } else {
            val w = (targetBlock.right - targetBlock.left).coerceIn(0.10f, 0.92f)
            val h = (targetBlock.bottom - targetBlock.top).coerceIn(0.05f, 0.85f)
            val fontOption = fontManager.getFontOption(defaultFontKey)
            val fittedSize = if (translatedText.isNotBlank()) {
                MangaTextExporter.computeAutoFitFontSize(
                    text = translatedText,
                    boxWidthPx = (w * effW).roundToInt().coerceAtLeast(24),
                    boxHeightPx = (h * effH).roundToInt().coerceAtLeast(24),
                    imageWidthPx = effW,
                    typeface = fontOption.typeface,
                    bold = false,
                    italic = false,
                    lineSpacing = 1.15f
                )
            } else {
                22f
            }
            val created = TextLayer(
                id = UUID.randomUUID().toString(),
                text = translatedText,
                originalText = targetBlock.text,
                sourceBlockId = targetBlock.id,
                aiOriginalText = translatedText.ifBlank { null },
                aiGenerated = true,
                translationStatus = if (translatedText.isNotBlank()) TranslationLayerStatus.DONE else TranslationLayerStatus.NONE,
                x = targetBlock.left.coerceIn(0f, 0.96f),
                y = targetBlock.top.coerceIn(0f, 0.96f),
                width = w,
                height = h,
                fontKey = defaultFontKey,
                fontSize = fittedSize
            )
            return@withContext existingLayers + created
        }
    }

    suspend fun extractGlossaryProposals(
        firstPagesBlocks: List<Pair<Int, List<OcrBlock>>>,
        existingGlossary: List<GlossaryEntry>,
        settings: AppSettings,
        onStatusMessage: (String) -> Unit
    ): List<ProposedGlossaryTerm> = withContext(Dispatchers.Default) {
        val sb = StringBuilder()
        sb.append("Target language: ${settings.targetLanguage}\n")
        sb.append("Source language: ${settings.sourceLanguage.promptName}\n")
        if (existingGlossary.isNotEmpty()) {
            sb.append("Already saved glossary terms (skip duplicates):\n")
            existingGlossary.forEach { sb.append("- ${it.sourceTerm} -> ${it.targetTerm}\n") }
        }
        sb.append("\nOCR dialogue from the first manga pages:\n")
        for ((pageNum, blocks) in firstPagesBlocks) {
            val ordered = sortOcrBlocksByReadingOrder(blocks, settings.readingOrder)
            sb.append("--- Page ${pageNum + 1} ---\n")
            ordered.forEach { block ->
                if (block.text.isNotBlank()) {
                    sb.append("- ${block.text.replace('\n', ' ')}\n")
                }
            }
        }
        sb.append("\nExtract recurring proper nouns (character names, places, organizations, skills, honorifics) and propose consistent translations into ${settings.targetLanguage}.")

        val rawTerms = when (settings.translationProvider) {
            TranslationProvider.GEMINI -> geminiClient.extractGlossary(
                promptText = sb.toString(),
                apiKey = settings.apiKey,
                modelName = settings.geminiModel,
                onRateLimitWait = onStatusMessage
            )
            TranslationProvider.ENRAI -> enraiClient.extractGlossary(
                promptText = sb.toString(),
                apiKey = settings.enraiApiKey,
                modelName = settings.enraiModel,
                onRateLimitWait = onStatusMessage
            )
        }

        val existingSources = existingGlossary.map { it.sourceTerm.lowercase() }.toSet()
        rawTerms
            .distinctBy { it.sourceTerm.lowercase() }
            .filter { it.sourceTerm.lowercase() !in existingSources }
    }

    suspend fun fetchEnraiModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        enraiClient.fetchModels(apiKey)
    }

    private fun loadOptionalContextBitmap(page: PageResult, settings: AppSettings): Bitmap? {
        if (settings.translationProvider != TranslationProvider.GEMINI) return null
        if (!settings.sendImageForTranslation) return null
        val path = page.originalLocalPath.takeIf { it.isNotBlank() && File(it).exists() } ?: return null
        return runCatching {
            BitmapUtils.decodeForReader(
                filePath = path,
                mutableNeeded = false,
                maxLongSide = 1024
            )
        }.getOrNull()
    }

    private fun buildPagePrompt(
        blocksToTranslate: List<OcrBlock>,
        allSortedBlocks: List<OcrBlock>,
        glossary: List<GlossaryEntry>,
        previousLines: List<String>,
        settings: AppSettings
    ): String {
        val blocksArray = JSONArray()
        blocksToTranslate.forEach { block ->
            blocksArray.put(
                JSONObject().apply {
                    put("id", block.id)
                    put("text", block.text)
                }
            )
        }

        return buildString {
            append("Source language: ${settings.sourceLanguage.promptName}\n")
            append("Target language: ${settings.targetLanguage}\n")
            append("Tone: ${settings.translationTone.labelId} (${settings.translationTone.promptDesc})\n")
            append("Reading order: ${settings.readingOrder.promptDesc}\n\n")

            if (glossary.isNotEmpty()) {
                append("Glossary (keep these terms strictly consistent):\n")
                glossary.forEach { g ->
                    append("- ${g.sourceTerm} => ${g.targetTerm}")
                    if (g.note.isNotBlank()) append(" (${g.note})")
                    append("\n")
                }
                append("\n")
            }

            if (previousLines.isNotEmpty()) {
                append("Last translated lines from the previous page (for continuity):\n")
                previousLines.takeLast(5).forEach { line ->
                    append("- $line\n")
                }
                append("\n")
            }

            if (blocksToTranslate.size < allSortedBlocks.size) {
                append("Full page context (in reading order):\n")
                allSortedBlocks.forEachIndexed { idx, b ->
                    append("${idx + 1}. [${b.id}] ${b.text.replace('\n', ' ')}\n")
                }
                append("\n")
            }

            append("Translate ONLY these OCR blocks (ordered by reading order) and return a JSON array of {id, translation}:\n")
            append(blocksArray.toString())
        }
    }

    private fun buildSingleBlockPrompt(
        targetBlock: OcrBlock,
        allSortedBlocks: List<OcrBlock>,
        glossary: List<GlossaryEntry>,
        previousLines: List<String>,
        settings: AppSettings
    ): String {
        return buildString {
            append("Source language: ${settings.sourceLanguage.promptName}\n")
            append("Target language: ${settings.targetLanguage}\n")
            append("Tone: ${settings.translationTone.labelId} (${settings.translationTone.promptDesc})\n")
            append("Reading order: ${settings.readingOrder.promptDesc}\n\n")

            if (glossary.isNotEmpty()) {
                append("Glossary:\n")
                glossary.forEach { g ->
                    append("- ${g.sourceTerm} => ${g.targetTerm}")
                    if (g.note.isNotBlank()) append(" (${g.note})")
                    append("\n")
                }
                append("\n")
            }

            if (previousLines.isNotEmpty()) {
                append("Previous page context:\n")
                previousLines.takeLast(5).forEach { append("- $it\n") }
                append("\n")
            }

            append("Full page OCR context (in reading order):\n")
            allSortedBlocks.forEachIndexed { idx, b ->
                val marker = if (b.id == targetBlock.id) " <-- TARGET TO RETRANSLATE" else ""
                append("${idx + 1}. [${b.id}] ${b.text.replace('\n', ' ')}$marker\n")
            }
            append("\nRe-translate ONLY the target block and return a 1-element JSON array: ")
            append("[{\"id\":\"${targetBlock.id}\",\"translation\":\"...\"}]")
        }
    }

    private fun findOverlappingEditedLayer(block: OcrBlock, layers: List<TextLayer>): TextLayer? {
        val bcx = (block.left + block.right) / 2f
        val bcy = (block.top + block.bottom) / 2f
        return layers.firstOrNull { layer ->
            layer.translationStatus == TranslationLayerStatus.EDITED &&
                bcx >= layer.x && bcx <= (layer.x + layer.width) &&
                bcy >= layer.y && bcy <= (layer.y + layer.height)
        }
    }
}
