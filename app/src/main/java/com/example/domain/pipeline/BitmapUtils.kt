package com.example.domain.pipeline

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object BitmapUtils {

    fun decodeAndDownscaleFromUri(
        context: Context,
        uri: Uri,
        maxLongSide: Int
    ): Bitmap {
        val resolver = context.contentResolver

        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        } ?: throw IllegalStateException("Tidak dapat membuka gambar dari galeri.")

        val rawWidth = boundsOptions.outWidth
        val rawHeight = boundsOptions.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) {
            throw IllegalStateException("Format gambar tidak valid atau rusak.")
        }

        val sampleSize = calculateInSampleSize(rawWidth, rawHeight, maxLongSide)
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val sampled = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: throw IllegalStateException("Gagal membaca piksel gambar.")

        val exifOrientation = resolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val rotated = applyExifRotation(sampled, exifOrientation)
        if (rotated !== sampled) {
            sampled.recycle()
        }

        val longSide = max(rotated.width, rotated.height)
        if (longSide <= maxLongSide) {
            return rotated
        }

        val scale = maxLongSide.toFloat() / longSide.toFloat()
        val targetW = (rotated.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (rotated.height * scale).roundToInt().coerceAtLeast(1)
        val finalBitmap = Bitmap.createScaledBitmap(rotated, targetW, targetH, true)
        if (finalBitmap !== rotated) {
            rotated.recycle()
        }
        return finalBitmap
    }

    fun decodeMutableBitmap(filePath: String): Bitmap {
        val opts = BitmapFactory.Options().apply {
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(filePath, opts)
            ?: throw IllegalStateException("File gambar lokal tidak ditemukan.")
    }

    fun saveBitmapAsPng(bitmap: Bitmap, destination: File) {
        destination.parentFile?.mkdirs()
        FileOutputStream(destination).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    fun pasteWithFeatheredEdges(
        canvasBitmap: Bitmap,
        patch: Bitmap,
        destX: Int,
        destY: Int,
        featherPx: Int = 4
    ) {
        val w = patch.width
        val h = patch.height
        val patchPixels = IntArray(w * h)
        patch.getPixels(patchPixels, 0, w, 0, 0, w, h)

        val bgPixels = IntArray(w * h)
        canvasBitmap.getPixels(bgPixels, 0, w, destX, destY, w, h)

        for (y in 0 until h) {
            val dy = minOf(y, h - 1 - y)
            for (x in 0 until w) {
                val dx = minOf(x, w - 1 - x)
                val edgeDist = minOf(dx, dy)
                val idx = y * w + x
                if (edgeDist < featherPx && featherPx > 0) {
                    val alpha = (edgeDist + 1).toFloat() / (featherPx + 1).toFloat()
                    bgPixels[idx] = blendArgb(bgPixels[idx], patchPixels[idx], alpha)
                } else {
                    bgPixels[idx] = patchPixels[idx]
                }
            }
        }
        canvasBitmap.setPixels(bgPixels, 0, w, destX, destY, w, h)
    }

    private fun blendArgb(bg: Int, fg: Int, alpha: Float): Int {
        val inv = 1f - alpha
        val r = (((bg shr 16) and 0xFF) * inv + ((fg shr 16) and 0xFF) * alpha).roundToInt().coerceIn(0, 255)
        val g = (((bg shr 8) and 0xFF) * inv + ((fg shr 8) and 0xFF) * alpha).roundToInt().coerceIn(0, 255)
        val b = ((bg and 0xFF) * inv + (fg and 0xFF) * alpha).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxLongSide: Int): Int {
        var inSampleSize = 1
        val longSide = max(width, height)
        if (longSide > maxLongSide) {
            val halfLong = longSide / 2
            while (halfLong / inSampleSize >= maxLongSide) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun applyExifRotation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    fun saveToPicturesMangaCleaner(
        context: Context,
        sourcePngPath: String,
        displayName: String
    ): Result<String> = runCatching {
        val sourceFile = File(sourcePngPath)
        if (!sourceFile.exists()) {
            throw IllegalStateException("File hasil pembersihan tidak ditemukan.")
        }
        val safeName = if (displayName.endsWith(".png", ignoreCase = true)) displayName else "$displayName.png"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MangaCleaner")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gagal membuat entri galeri MediaStore.")

            resolver.openOutputStream(itemUri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("Gagal menulis file PNG ke galeri.")

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            "Pictures/MangaCleaner/$safeName"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "MangaCleaner")
            dir.mkdirs()
            val outFile = File(dir, safeName)
            sourceFile.copyTo(outFile, overwrite = true)
            outFile.absolutePath
        }
    }

    fun createShareIntent(context: Context, pngPaths: List<String>): Intent? {
        val uris = pngPaths.mapNotNull { path ->
            val file = File(path)
            if (file.exists()) {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            } else {
                null
            }
        }
        if (uris.isEmpty()) return null

        return if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/png"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}
