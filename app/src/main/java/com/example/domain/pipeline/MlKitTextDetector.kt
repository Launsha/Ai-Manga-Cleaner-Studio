package com.example.domain.pipeline

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min

data class RawTextCluster(
    val boundingBox: Rect,
    val lineBoxes: List<Rect>,
    val text: String
)

class MlKitTextDetector {

    suspend fun detectAllScripts(bitmap: Bitmap): List<RawTextCluster> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val recognizers = listOf(
            TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()),
            TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()),
            TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()),
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        )

        val rawClusters = mutableListOf<RawTextCluster>()
        try {
            for (recognizer in recognizers) {
                val result = awaitTask(recognizer.process(image))
                for (block in result.textBlocks) {
                    val box = block.boundingBox ?: continue
                    val clamped = clampRect(box, bitmap.width, bitmap.height)
                    if (clamped.width() < 4 || clamped.height() < 4) continue
                    val lines = block.lines.mapNotNull { line ->
                        line.boundingBox?.let { clampRect(it, bitmap.width, bitmap.height) }
                    }.ifEmpty { listOf(clamped) }

                    rawClusters.add(
                        RawTextCluster(
                            boundingBox = clamped,
                            lineBoxes = lines,
                            text = block.text.trim()
                        )
                    )
                }
            }
        } finally {
            recognizers.forEach { runCatching { it.close() } }
        }

        return mergeOverlappingClusters(rawClusters, bitmap.width, bitmap.height)
    }

    private suspend fun awaitTask(task: com.google.android.gms.tasks.Task<Text>): Text =
        suspendCancellableCoroutine { cont ->
            task.addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result)
            }.addOnFailureListener { e ->
                if (cont.isActive) cont.resumeWithException(e)
            }
        }

    private fun mergeOverlappingClusters(
        clusters: List<RawTextCluster>,
        maxWidth: Int,
        maxHeight: Int
    ): List<RawTextCluster> {
        if (clusters.isEmpty()) return emptyList()

        val sorted = clusters.sortedByDescending { it.boundingBox.width() * it.boundingBox.height() }
        val merged = mutableListOf<RawTextCluster>()

        for (candidate in sorted) {
            var matchedIndex = -1
            for (i in merged.indices) {
                if (shouldMerge(merged[i].boundingBox, candidate.boundingBox)) {
                    matchedIndex = i
                    break
                }
            }
            if (matchedIndex >= 0) {
                val existing = merged[matchedIndex]
                val unionRect = Rect(
                    min(existing.boundingBox.left, candidate.boundingBox.left),
                    min(existing.boundingBox.top, candidate.boundingBox.top),
                    max(existing.boundingBox.right, candidate.boundingBox.right),
                    max(existing.boundingBox.bottom, candidate.boundingBox.bottom)
                )
                val combinedText = if (existing.text.length >= candidate.text.length) {
                    existing.text
                } else {
                    candidate.text
                }
                merged[matchedIndex] = RawTextCluster(
                    boundingBox = clampRect(unionRect, maxWidth, maxHeight),
                    lineBoxes = existing.lineBoxes + candidate.lineBoxes,
                    text = combinedText
                )
            } else {
                merged.add(candidate)
            }
        }
        return merged
    }

    private fun shouldMerge(a: Rect, b: Rect): Boolean {
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        if (interRight <= interLeft || interBottom <= interTop) return false

        val interArea = (interRight - interLeft).toFloat() * (interBottom - interTop).toFloat()
        val areaA = (a.width() * a.height()).toFloat().coerceAtLeast(1f)
        val areaB = (b.width() * b.height()).toFloat().coerceAtLeast(1f)
        val overlapSmall = interArea / min(areaA, areaB)
        return overlapSmall >= 0.35f
    }

    private fun clampRect(rect: Rect, width: Int, height: Int): Rect {
        return Rect(
            rect.left.coerceIn(0, width - 1),
            rect.top.coerceIn(0, height - 1),
            rect.right.coerceIn(1, width),
            rect.bottom.coerceIn(1, height)
        )
    }
}
