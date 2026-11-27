package com.example.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.data.model.BlockRegionType
import com.example.data.model.DetectedTextBlock
import com.example.data.model.OcrBlock
import com.example.data.model.TextAlignOption
import com.example.data.model.TextLayer
import com.example.data.model.TranslationLayerStatus
import com.example.domain.pipeline.MangaTextExporter
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

data class NormalizedTargetRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

class EditorController(
    initialLayers: List<TextLayer>,
    private val onPersistLayers: (List<TextLayer>) -> Unit
) {
    companion object {
        private const val MAX_HISTORY_STEPS = 40
        private const val NUDGE_MERGE_WINDOW_MS = 1000L
    }

    var layers by mutableStateOf(initialLayers)
        private set

    var selectedLayerId by mutableStateOf<String?>(initialLayers.firstOrNull()?.id)
        private set

    private val undoStack = ArrayDeque<List<TextLayer>>()
    private val redoStack = ArrayDeque<List<TextLayer>>()

    var canUndo by mutableStateOf(false)
        private set

    var canRedo by mutableStateOf(false)
        private set

    val selectedLayer: TextLayer?
        get() = layers.firstOrNull { it.id == selectedLayerId }

    private var gestureSnapshotTaken = false
    private var precisionHoldActive = false
    private var lastNudgeTimestampMs = 0L
    private var lastNudgeLayerId: String? = null
    private var lastPersistedSnapshot: List<TextLayer> = initialLayers

    private fun persistNow(updated: List<TextLayer>) {
        lastPersistedSnapshot = updated
        onPersistLayers(updated)
    }

    fun syncFromExternal(externalLayers: List<TextLayer>) {
        if (externalLayers == layers || externalLayers == lastPersistedSnapshot) return
        if (layers.isNotEmpty() && externalLayers.isNotEmpty()) {
            pushSnapshot(layers)
        }
        layers = externalLayers
        lastPersistedSnapshot = externalLayers
        if (selectedLayerId == null || layers.none { it.id == selectedLayerId }) {
            selectedLayerId = layers.firstOrNull()?.id
        }
    }

    fun syncFromExternalIfEmpty(externalLayers: List<TextLayer>) {
        if (layers.isEmpty() && undoStack.isEmpty() && externalLayers.isNotEmpty()) {
            layers = externalLayers
            lastPersistedSnapshot = externalLayers
            selectedLayerId = externalLayers.firstOrNull()?.id
        }
    }

    fun selectLayer(id: String?) {
        if (selectedLayerId != id) {
            resetNudgeMergeWindow()
            selectedLayerId = id
        }
    }

    private fun resetNudgeMergeWindow() {
        precisionHoldActive = false
        lastNudgeTimestampMs = 0L
        lastNudgeLayerId = null
    }

    private fun pushSnapshot(snapshot: List<TextLayer>) {
        undoStack.addLast(snapshot)
        while (undoStack.size > MAX_HISTORY_STEPS) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        refreshHistoryFlags()
    }

    private fun refreshHistoryFlags() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    fun beginGestureMutation() {
        resetNudgeMergeWindow()
        if (!gestureSnapshotTaken) {
            pushSnapshot(layers)
            gestureSnapshotTaken = true
        }
    }

    fun endGestureMutation() {
        if (gestureSnapshotTaken) {
            gestureSnapshotTaken = false
            persistNow(layers)
        }
    }

    fun beginPrecisionHold() {
        val id = selectedLayerId ?: return
        val now = System.currentTimeMillis()
        if (!precisionHoldActive) {
            val shouldPushNew = (now - lastNudgeTimestampMs > NUDGE_MERGE_WINDOW_MS) ||
                lastNudgeLayerId != id
            if (shouldPushNew) {
                pushSnapshot(layers)
            }
            precisionHoldActive = true
            lastNudgeLayerId = id
            lastNudgeTimestampMs = now
        }
    }

    fun applyPrecisionUpdate(transform: (TextLayer) -> TextLayer) {
        val id = selectedLayerId ?: return
        val now = System.currentTimeMillis()
        if (!precisionHoldActive) {
            val shouldPushNew = (now - lastNudgeTimestampMs > NUDGE_MERGE_WINDOW_MS) ||
                lastNudgeLayerId != id
            if (shouldPushNew) {
                pushSnapshot(layers)
            }
        }
        layers = layers.map { if (it.id == id) transform(it) else it }
        lastNudgeLayerId = id
        lastNudgeTimestampMs = now
    }

    fun endPrecisionHold() {
        if (precisionHoldActive) {
            precisionHoldActive = false
            lastNudgeTimestampMs = System.currentTimeMillis()
            persistNow(layers)
        }
    }

    fun nudgeSelectedBy(dxRel: Float, dyRel: Float) {
        applyPrecisionUpdate { cur ->
            cur.copy(
                x = (cur.x + dxRel).coerceIn(-0.1f, 0.95f),
                y = (cur.y + dyRel).coerceIn(-0.1f, 0.95f)
            )
        }
    }

    fun resizeSelectedBy(dWidthRel: Float, dHeightRel: Float) {
        applyPrecisionUpdate { cur ->
            cur.copy(
                width = (cur.width + dWidthRel).coerceIn(0.04f, 1.1f),
                height = (cur.height + dHeightRel).coerceIn(0.04f, 1.1f)
            )
        }
    }

    fun centerSelectedInNearestTarget(
        ocrBlocks: List<OcrBlock>,
        detectedBlocks: List<DetectedTextBlock>,
        imageWidthPx: Int,
        imageHeightPx: Int,
        enclosingBubbleRect: NormalizedTargetRect? = null
    ): Boolean {
        val cur = selectedLayer ?: return false
        val effW = imageWidthPx.takeIf { it > 0 }?.toFloat() ?: 1000f
        val effH = imageHeightPx.takeIf { it > 0 }?.toFloat() ?: 1000f

        val curCenterX = cur.x + cur.width / 2f
        val curCenterY = cur.y + cur.height / 2f

        val candidates = buildList {
            ocrBlocks.forEach { block ->
                add(NormalizedTargetRect(block.left, block.top, block.right, block.bottom))
            }
            detectedBlocks
                .filter { it.regionType == BlockRegionType.INSIDE_BUBBLE }
                .forEach { block ->
                    add(
                        NormalizedTargetRect(
                            left = block.left / effW,
                            top = block.top / effH,
                            right = block.right / effW,
                            bottom = block.bottom / effH
                        )
                    )
                }
            if (enclosingBubbleRect != null) {
                add(enclosingBubbleRect)
            }
        }

        val nearest = if (enclosingBubbleRect != null) {
            // If a probed bubble encloses the current box center, prefer the tightest match or nearest OCR block
            val nearestBlock = candidates
                .filter { it != enclosingBubbleRect }
                .minByOrNull { hypot(it.centerX - curCenterX, it.centerY - curCenterY) }
            val blockDist = nearestBlock?.let { hypot(it.centerX - curCenterX, it.centerY - curCenterY) } ?: Float.MAX_VALUE
            if (blockDist < 0.14f) nearestBlock else enclosingBubbleRect
        } else {
            candidates.minByOrNull { hypot(it.centerX - curCenterX, it.centerY - curCenterY) }
        }

        val targetX = if (nearest != null) {
            (nearest.centerX - cur.width / 2f).coerceIn(0f, (1f - cur.width).coerceAtLeast(0f))
        } else {
            (0.5f - cur.width / 2f).coerceIn(0f, (1f - cur.width).coerceAtLeast(0f))
        }
        val targetY = if (nearest != null) {
            (nearest.centerY - cur.height / 2f).coerceIn(0f, (1f - cur.height).coerceAtLeast(0f))
        } else {
            cur.y
        }

        updateSelectedLayer { it.copy(x = targetX, y = targetY) }
        return nearest != null
    }

    fun applyGestureUpdate(transform: (TextLayer) -> TextLayer) {
        val id = selectedLayerId ?: return
        layers = layers.map { if (it.id == id) transform(it) else it }
    }

    fun commitMutation(newLayers: List<TextLayer>, newSelectedId: String? = selectedLayerId) {
        resetNudgeMergeWindow()
        pushSnapshot(layers)
        layers = newLayers
        selectedLayerId = newSelectedId
        persistNow(layers)
    }

    fun addEmptyLayer(defaultFontKey: String): TextLayer {
        val created = TextLayer(
            id = UUID.randomUUID().toString(),
            text = "Teks terjemahan",
            originalText = null,
            x = 0.25f,
            y = 0.38f,
            width = 0.50f,
            height = 0.14f,
            fontKey = defaultFontKey
        )
        commitMutation(layers + created, created.id)
        return created
    }

    fun addLayerFromOcrBlock(block: OcrBlock, defaultFontKey: String): TextLayer {
        val w = (block.right - block.left).coerceIn(0.12f, 0.85f)
        val h = (block.bottom - block.top).coerceIn(0.06f, 0.65f)
        val x = block.left.coerceIn(0f, 1f - w)
        val y = block.top.coerceIn(0f, 1f - h)
        val created = TextLayer(
            id = UUID.randomUUID().toString(),
            text = "",
            originalText = block.text,
            sourceBlockId = block.id,
            x = x,
            y = y,
            width = w,
            height = h,
            fontKey = defaultFontKey
        )
        commitMutation(layers + created, created.id)
        return created
    }

    fun updateSelectedLayer(transform: (TextLayer) -> TextLayer) {
        val id = selectedLayerId ?: return
        val updated = layers.map { if (it.id == id) transform(it) else it }
        commitMutation(updated, id)
    }

    fun updateSelectedLayerText(newText: String) {
        updateSelectedLayer { cur ->
            val nextStatus = when {
                cur.aiGenerated -> {
                    if (newText.trim() == cur.aiOriginalText?.trim()) {
                        TranslationLayerStatus.DONE
                    } else {
                        TranslationLayerStatus.EDITED
                    }
                }
                newText.isNotBlank() -> TranslationLayerStatus.EDITED
                else -> cur.translationStatus
            }
            cur.copy(
                text = newText,
                translationStatus = nextStatus
            )
        }
    }

    fun duplicateSelected() {
        val current = selectedLayer ?: return
        val copy = current.copy(
            id = UUID.randomUUID().toString(),
            x = (current.x + 0.04f).coerceIn(0f, (1f - current.width).coerceAtLeast(0f)),
            y = (current.y + 0.04f).coerceIn(0f, (1f - current.height).coerceAtLeast(0f))
        )
        commitMutation(layers + copy, copy.id)
    }

    fun deleteSelected() {
        val id = selectedLayerId ?: return
        val remaining = layers.filterNot { it.id == id }
        commitMutation(remaining, remaining.lastOrNull()?.id)
    }

    fun autoFitSelected(imageWidthPx: Int, imageHeightPx: Int, fontManager: EditorFontManager) {
        val current = selectedLayer ?: return
        if (current.text.isBlank()) return
        val effW = max(imageWidthPx, 1000)
        val effH = max(imageHeightPx, 1000)
        val boxW = (current.width * effW).roundToInt().coerceAtLeast(24)
        val boxH = (current.height * effH).roundToInt().coerceAtLeast(24)
        val fontOption = fontManager.getFontOption(current.fontKey)

        val fittedSize = MangaTextExporter.computeAutoFitFontSize(
            text = current.text,
            boxWidthPx = boxW,
            boxHeightPx = boxH,
            imageWidthPx = effW,
            typeface = fontOption.typeface,
            bold = current.bold,
            italic = current.italic,
            lineSpacing = current.lineSpacing
        )
        updateSelectedLayer { it.copy(fontSize = fittedSize) }
    }

    fun undo() {
        resetNudgeMergeWindow()
        if (undoStack.isEmpty()) return
        redoStack.addLast(layers)
        layers = undoStack.removeLast()
        if (selectedLayerId != null && layers.none { it.id == selectedLayerId }) {
            selectedLayerId = layers.lastOrNull()?.id
        }
        refreshHistoryFlags()
        persistNow(layers)
    }

    fun redo() {
        resetNudgeMergeWindow()
        if (redoStack.isEmpty()) return
        undoStack.addLast(layers)
        layers = redoStack.removeLast()
        if (selectedLayerId != null && layers.none { it.id == selectedLayerId }) {
            selectedLayerId = layers.lastOrNull()?.id
        }
        refreshHistoryFlags()
        persistNow(layers)
    }

    fun flushSave() {
        persistNow(layers)
    }
}

@Composable
fun rememberEditorController(
    pageId: Long,
    initialLayers: List<TextLayer>,
    onPersistLayers: (List<TextLayer>) -> Unit
): EditorController {
    return remember(pageId) {
        EditorController(
            initialLayers = initialLayers,
            onPersistLayers = onPersistLayers
        )
    }
}
