package com.example.domain.pipeline

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.local.PageResult
import com.example.data.model.TextAlignOption
import com.example.data.model.TextLayer
import com.example.ui.editor.EditorFontManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object MangaTextExporter {

    private const val REFERENCE_WIDTH = 1000f

    fun computeAutoFitFontSize(
        text: String,
        boxWidthPx: Int,
        boxHeightPx: Int,
        imageWidthPx: Int,
        typeface: Typeface,
        bold: Boolean,
        italic: Boolean,
        lineSpacing: Float,
        minFontSize: Float = 8f,
        maxFontSize: Float = 72f
    ): Float {
        if (text.isBlank() || boxWidthPx <= 4 || boxHeightPx <= 4 || imageWidthPx <= 0) {
            return 20f
        }
        val styledTypeface = resolveStyledTypeface(typeface, bold, italic)
        val scale = imageWidthPx.toFloat() / REFERENCE_WIDTH

        var low = minFontSize
        var high = maxFontSize
        var best = minFontSize

        repeat(16) {
            val mid = (low + high) / 2f
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = styledTypeface
                this.textSize = (mid * scale).coerceAtLeast(4f)
            }
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, boxWidthPx)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, lineSpacing)
                .setIncludePad(false)
                .build()

            val fitsHeight = layout.height <= boxHeightPx
            var maxLineWidth = 0f
            for (i in 0 until layout.lineCount) {
                maxLineWidth = max(maxLineWidth, layout.getLineWidth(i))
            }
            val fitsWidth = maxLineWidth <= boxWidthPx + 1f

            if (fitsHeight && fitsWidth) {
                best = mid
                low = mid
            } else {
                high = mid
            }
        }
        return best.coerceIn(minFontSize, maxFontSize)
    }

    suspend fun exportPagesSequentially(
        context: Context,
        pagesWithLayers: List<Pair<PageResult, List<TextLayer>>>,
        fontManager: EditorFontManager,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<List<String>> = withContext(Dispatchers.Default) {
        runCatching {
            val savedPaths = mutableListOf<String>()
            val total = pagesWithLayers.size

            for ((index, pair) in pagesWithLayers.withIndex()) {
                val (page, layers) = pair
                onProgress(index + 1, total)

                val sourcePath = page.resultPath?.takeIf { File(it).exists() }
                    ?: page.originalLocalPath.takeIf { it.isNotBlank() && File(it).exists() }
                    ?: throw IllegalStateException("Gambar bersih halaman ${page.pageIndex + 1} tidak ditemukan.")

                val bitmap = BitmapUtils.decodeMutableBitmap(sourcePath)
                try {
                    drawLayersOntoBitmap(bitmap, layers, fontManager)
                    val displayName = "MangaCleaner_Translated_Hal${page.pageIndex + 1}_${page.id}_${System.currentTimeMillis()}.png"
                    val savedLocation = saveBitmapToTranslatedPictures(context, bitmap, displayName)
                    savedPaths.add(savedLocation)
                } finally {
                    bitmap.recycle()
                }
            }
            savedPaths
        }
    }

    private fun drawLayersOntoBitmap(
        bitmap: Bitmap,
        layers: List<TextLayer>,
        fontManager: EditorFontManager
    ) {
        if (layers.isEmpty()) return

        val canvas = Canvas(bitmap)
        val imgW = bitmap.width.toFloat()
        val imgH = bitmap.height.toFloat()
        val scale = imgW / REFERENCE_WIDTH

        for (layer in layers) {
            if (layer.text.isBlank()) continue

            val boxLeft = layer.x * imgW
            val boxTop = layer.y * imgH
            val boxW = (layer.width * imgW).roundToInt().coerceAtLeast(16)
            val boxH = (layer.height * imgH).roundToInt().coerceAtLeast(16)

            val fontOption = fontManager.getFontOption(layer.fontKey)
            val styledTypeface = resolveStyledTypeface(fontOption.typeface, layer.bold, layer.italic)
            val alignment = when (layer.align) {
                TextAlignOption.LEFT -> Layout.Alignment.ALIGN_NORMAL
                TextAlignOption.CENTER -> Layout.Alignment.ALIGN_CENTER
                TextAlignOption.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            }

            val textSizePx = (layer.fontSize * scale).coerceAtLeast(6f)
            val strokePx = (layer.strokeWidth * scale).coerceAtLeast(0f)

            val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = styledTypeface
                textSize = textSizePx
                color = layer.colorArgb
                style = Paint.Style.FILL
            }

            val fillLayout = StaticLayout.Builder
                .obtain(layer.text, 0, layer.text.length, fillPaint, boxW)
                .setAlignment(alignment)
                .setLineSpacing(0f, layer.lineSpacing)
                .setIncludePad(false)
                .build()

            val verticalOffset = ((boxH - fillLayout.height) / 2f).coerceAtLeast(0f)

            canvas.save()
            val centerX = boxLeft + boxW / 2f
            val centerY = boxTop + boxH / 2f
            if (layer.rotation != 0f) {
                canvas.rotate(layer.rotation, centerX, centerY)
            }
            canvas.translate(boxLeft, boxTop + verticalOffset)

            // Draw outline first
            if (strokePx > 0.2f && ((layer.strokeColorArgb ushr 24) and 0xFF) > 0) {
                val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = styledTypeface
                    textSize = textSizePx
                    color = layer.strokeColorArgb
                    style = Paint.Style.STROKE
                    strokeWidth = strokePx * 2f
                    strokeJoin = Paint.Join.ROUND
                    strokeCap = Paint.Cap.ROUND
                }
                val strokeLayout = StaticLayout.Builder
                    .obtain(layer.text, 0, layer.text.length, strokePaint, boxW)
                    .setAlignment(alignment)
                    .setLineSpacing(0f, layer.lineSpacing)
                    .setIncludePad(false)
                    .build()
                strokeLayout.draw(canvas)
            }

            // Draw fill on top
            fillLayout.draw(canvas)
            canvas.restore()
        }
    }

    private fun resolveStyledTypeface(base: Typeface, bold: Boolean, italic: Boolean): Typeface {
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(base, style)
    }

    private fun saveBitmapToTranslatedPictures(
        context: Context,
        bitmap: Bitmap,
        displayName: String
    ): String {
        val safeName = if (displayName.endsWith(".png", ignoreCase = true)) displayName else "$displayName.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MangaCleaner/Translated")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gagal membuat entri MediaStore.")

            resolver.openOutputStream(itemUri)?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IllegalStateException("Gagal menulis PNG terjemahan.")
                }
            } ?: throw IllegalStateException("Gagal membuka stream output galeri.")

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            return "Pictures/MangaCleaner/Translated/$safeName"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "MangaCleaner/Translated")
            dir.mkdirs()
            val outFile = File(dir, safeName)
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            return outFile.absolutePath
        }
    }
}
