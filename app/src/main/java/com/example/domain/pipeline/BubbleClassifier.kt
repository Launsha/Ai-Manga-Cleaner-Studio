package com.example.domain.pipeline

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.example.data.model.BlockRegionType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class BubbleClassificationResult(
    val regionType: BlockRegionType,
    val sampledBackgroundColor: Int
)

object BubbleClassifier {

    /**
     * Classifies a text cluster as inside a speech bubble vs outside a speech bubble.
     * A speech bubble has a light, uniform surrounding ring & interior background pixels.
     */
    fun classify(bitmap: Bitmap, box: Rect): BubbleClassificationResult {
        val w = bitmap.width
        val h = bitmap.height
        val pad = max(8, (min(box.width(), box.height()) * 0.18f).toInt()).coerceAtMost(24)

        val outerLeft = (box.left - pad).coerceAtLeast(0)
        val outerTop = (box.top - pad).coerceAtLeast(0)
        val outerRight = (box.right + pad).coerceAtMost(w)
        val outerBottom = (box.bottom + pad).coerceAtMost(h)

        val ringSamples = ArrayList<Int>(256)
        val step = max(1, min(outerRight - outerLeft, outerBottom - outerTop) / 24)

        for (y in outerTop until outerBottom step step) {
            for (x in outerLeft until outerRight step step) {
                val inInner = x in (box.left + 2) until (box.right - 2) &&
                    y in (box.top + 2) until (box.bottom - 2)
                if (!inInner) {
                    ringSamples.add(bitmap.getPixel(x, y))
                }
            }
        }

        // Also sample interior pixels that are bright (the paper/bubble background between glyphs)
        val innerStep = max(2, min(box.width(), box.height()) / 14)
        for (y in box.top until box.bottom step innerStep) {
            for (x in box.left until box.right step innerStep) {
                val px = bitmap.getPixel(x, y)
                if (luminance(px) >= 190) {
                    ringSamples.add(px)
                }
            }
        }

        if (ringSamples.isEmpty()) {
            return BubbleClassificationResult(BlockRegionType.OUTSIDE_SFX, Color.WHITE)
        }

        val lightPixels = ringSamples.filter { luminance(it) >= 198 }
        val lightRatio = lightPixels.size.toFloat() / ringSamples.size.toFloat()

        if (lightRatio < 0.62f || lightPixels.size < 6) {
            val type = if (box.width() > w * 0.14f || box.height() > h * 0.08f) {
                BlockRegionType.OUTSIDE_SFX
            } else {
                BlockRegionType.OUTSIDE_NARRATION
            }
            return BubbleClassificationResult(type, Color.WHITE)
        }

        val rMed = lightPixels.map { Color.red(it) }.sorted()[lightPixels.size / 2]
        val gMed = lightPixels.map { Color.green(it) }.sorted()[lightPixels.size / 2]
        val bMed = lightPixels.map { Color.blue(it) }.sorted()[lightPixels.size / 2]

        // Check uniformity around the median light color
        val uniformCount = lightPixels.count { px ->
            abs(Color.red(px) - rMed) <= 26 &&
                abs(Color.green(px) - gMed) <= 26 &&
                abs(Color.blue(px) - bMed) <= 26
        }
        val uniformity = uniformCount.toFloat() / lightPixels.size.toFloat()

        return if (uniformity >= 0.72f) {
            val sampledColor = Color.rgb(rMed, gMed, bMed)
            BubbleClassificationResult(BlockRegionType.INSIDE_BUBBLE, sampledColor)
        } else {
            val type = if (box.width() > w * 0.14f || box.height() > h * 0.08f) {
                BlockRegionType.OUTSIDE_SFX
            } else {
                BlockRegionType.OUTSIDE_NARRATION
            }
            BubbleClassificationResult(type, Color.WHITE)
        }
    }

    private fun luminance(color: Int): Int {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        return (0.299f * r + 0.587f * g + 0.114f * b).toInt()
    }
}
