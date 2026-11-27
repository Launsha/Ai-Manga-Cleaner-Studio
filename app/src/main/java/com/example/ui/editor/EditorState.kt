package com.example.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.data.model.OcrBlock
import com.example.data.model.TextAlignOption
import com.example.data.model.TextLayer
import com.example.domain.pipeline.MangaTextExporter
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

class EditorController(
    initialLayers: List<TextLayer>,
    private val onPersistLayers: (List<TextLayer>) -> Unit
) {
    companion object {
        private const val MAX_HISTORY_STEPS = 40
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

    fun syncFromExternalIfEmpty(externalLayers: List<TextLayer>) {
        if (layers.isEmpty() && undoStack.isEmpty() && externalLayers.isNotEmpty()) {
            layers = externalLayers
            selectedLayerId = externalLayers.firstOrNull()?.id
        }
    }

    fun selectLayer(id: String?) {
        selectedLayerId = id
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
        if (!gestureSnapshotTaken) {
            pushSnapshot(layers)
            gestureSnapshotTaken = true
        }
    }

    fun endGestureMutation() {
        if (gestureSnapshotTaken) {
            gestureSnapshotTaken = false
            onPersistLayers(layers)
        }
    }

    fun applyGestureUpdate(transform: (TextLayer) -> TextLayer) {
        val id = selectedLayerId ?: return
        layers = layers.map { if (it.id == id) transform(it) else it }
    }

    fun commitMutation(newLayers: List<TextLayer>, newSelectedId: String? = selectedLayerId) {
        pushSnapshot(layers)
        layers = newLayers
        selectedLayerId = newSelectedId
        onPersistLayers(layers)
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
        if (undoStack.isEmpty()) return
        redoStack.addLast(layers)
        layers = undoStack.removeLast()
        if (selectedLayerId != null && layers.none { it.id == selectedLayerId }) {
            selectedLayerId = layers.lastOrNull()?.id
        }
        refreshHistoryFlags()
        onPersistLayers(layers)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack.addLast(layers)
        layers = redoStack.removeLast()
        if (selectedLayerId != null && layers.none { it.id == selectedLayerId }) {
            selectedLayerId = layers.lastOrNull()?.id
        }
        refreshHistoryFlags()
        onPersistLayers(layers)
    }

    fun flushSave() {
        onPersistLayers(layers)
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
