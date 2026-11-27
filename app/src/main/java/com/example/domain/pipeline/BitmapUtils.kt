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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

class ImageOpenException(cause: Throwable) : Exception(
    formatImageOpenError(cause),
    cause
)

fun formatImageOpenError(cause: Throwable): String {
    val name = cause::class.java.simpleName.ifBlank { "Exception" }
    val msg = cause.localizedMessage ?: cause.message ?: "Tidak ada detail kesalahan"
    return "Gagal membuka gambar: $name: $msg"
}

object BitmapUtils {

    private const val HARD_MAX_LONG_SIDE = 2048

    suspend fun copyUriToCacheFile(
        context: Context,
        uri: Uri,
        destFile: File
    ): File = withContext(Dispatchers.IO) {
        try {
            destFile.parentFile?.mkdirs()
            val inputStream = context.contentResolver.openInputStream(uri)
                ?: throw IOException("contentResolver.openInputStream mengembalikan null untuk $uri")

            inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }

            if (!destFile.exists() || destFile.length() <= 0L) {
                throw IOException("File salinan cache kosong (0 byte)")
            }
            destFile
        } catch (e: SecurityException) {
            runCatching { destFile.delete() }
            throw ImageOpenException(e)
        } catch (e: IOException) {
            runCatching { destFile.delete() }
            throw ImageOpenException(e)
        }
    }

    fun decodeAndDownscaleFromFile(
        localFilePath: String,
        maxLongSide: Int
    ): Bitmap {
        val file = File(localFilePath)
        if (!file.exists()) {
            throw ImageOpenException(FileNotFoundException("File cache tidak ditemukan: $localFilePath"))
        }

        val cappedMaxLongSide = maxLongSide.coerceIn(512, HARD_MAX_LONG_SIDE)

        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            BitmapFactory.decodeFile(localFilePath, boundsOptions)
        } catch (e: SecurityException) {
            throw ImageOpenException(e)
        } catch (e: IOException) {
            throw ImageOpenException(e)
        }

        val rawWidth = boundsOptions.outWidth
        val rawHeight = boundsOptions.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) {
            throw ImageOpenException(
                IOException("Format gambar tidak valid atau rusak (${rawWidth}x${rawHeight})")
            )
        }

        var currentSampleSize = calculateInSampleSize(rawWidth, rawHeight, cappedMaxLongSide)
        var currentConfig = chooseBitmapConfig(rawWidth, rawHeight, currentSampleSize)

        var sampled: Bitmap? = null
        var lastOom: OutOfMemoryError? = null

        for (attempt in 0 until 4) {
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = currentSampleSize
                inPreferredConfig = currentConfig
            }
            try {
                sampled = BitmapFactory.decodeFile(localFilePath, decodeOptions)
                if (sampled != null) break
                throw ImageOpenException(IOException("BitmapFactory.decodeFile mengembalikan null"))
            } catch (oom: OutOfMemoryError) {
                lastOom = oom
                System.gc()
                if (currentConfig == Bitmap.Config.ARGB_8888) {
                    currentConfig = Bitmap.Config.RGB_565
                } else {
                    currentSampleSize *= 2
                }
            } catch (e: SecurityException) {
                throw ImageOpenException(e)
            } catch (e: IOException) {
                throw ImageOpenException(e)
            }
        }

        val decodedBitmap = sampled
            ?: throw ImageOpenException(
                IOException("Memori tidak cukup untuk membuka gambar (${rawWidth}x${rawHeight})", lastOom)
            )

        val exifOrientation = try {
            ExifInterface(localFilePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        } catch (_: SecurityException) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val rotated = try {
            applyExifRotation(decodedBitmap, exifOrientation)
        } catch (oom: OutOfMemoryError) {
            System.gc()
            decodedBitmap
        }
        if (rotated !== decodedBitmap) {
            decodedBitmap.recycle()
        }

        val longSide = max(rotated.width, rotated.height)
        if (longSide <= cappedMaxLongSide) {
            return rotated
        }

        val scale = cappedMaxLongSide.toFloat() / longSide.toFloat()
        val targetW = (rotated.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (rotated.height * scale).roundToInt().coerceAtLeast(1)
        val finalBitmap = try {
            Bitmap.createScaledBitmap(rotated, targetW, targetH, true)
        } catch (_: OutOfMemoryError) {
            System.gc()
            rotated
        }
        if (finalBitmap !== rotated) {
            rotated.recycle()
        }
        return finalBitmap
    }

    fun decodeMutableBitmap(filePath: String): Bitmap {
        val file = File(filePath)
        if (!file.exists()) {
            throw ImageOpenException(FileNotFoundException("File gambar lokal tidak ditemukan: $filePath"))
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, bounds)
        val w = bounds.outWidth.coerceAtLeast(1)
        val h = bounds.outHeight.coerceAtLeast(1)

        var sampleSize = calculateInSampleSize(w, h, HARD_MAX_LONG_SIDE)
        var config = chooseBitmapConfig(w, h, sampleSize)
        var lastOom: OutOfMemoryError? = null

        for (attempt in 0 until 4) {
            val opts = BitmapFactory.Options().apply {
                inMutable = true
                inSampleSize = sampleSize
                inPreferredConfig = config
            }
            try {
                val bmp = BitmapFactory.decodeFile(filePath, opts)
                    ?: throw ImageOpenException(IOException("BitmapFactory.decodeFile mengembalikan null"))
                return bmp
            } catch (oom: OutOfMemoryError) {
                lastOom = oom
                System.gc()
                if (config == Bitmap.Config.ARGB_8888) {
                    config = Bitmap.Config.RGB_565
                } else {
                    sampleSize *= 2
                }
            } catch (e: SecurityException) {
                throw ImageOpenException(e)
            } catch (e: IOException) {
                throw ImageOpenException(e)
            }
        }
        throw ImageOpenException(IOException("Memori tidak cukup untuk membuka file gambar", lastOom))
    }

    fun decodeForReader(
        filePath: String,
        mutableNeeded: Boolean,
        maxLongSide: Int = 1600
    ): Bitmap {
        val file = File(filePath)
        if (!file.exists()) {
            throw ImageOpenException(FileNotFoundException("File gambar lokal tidak ditemukan: $filePath"))
        }

        val cappedMax = maxLongSide.coerceIn(720, HARD_MAX_LONG_SIDE)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, bounds)
        val w = bounds.outWidth.coerceAtLeast(1)
        val h = bounds.outHeight.coerceAtLeast(1)

        var sampleSize = calculateInSampleSize(w, h, cappedMax)
        var config = if (mutableNeeded) {
            chooseBitmapConfig(w, h, sampleSize)
        } else {
            // Prefer RGB_565 when we don't need alpha/canvas mutations to halve RAM on 2GB devices
            Bitmap.Config.RGB_565
        }
        var lastOom: OutOfMemoryError? = null

        for (attempt in 0 until 4) {
            val opts = BitmapFactory.Options().apply {
                inMutable = mutableNeeded
                inSampleSize = sampleSize
                inPreferredConfig = config
            }
            try {
                val bmp = BitmapFactory.decodeFile(filePath, opts)
                    ?: throw ImageOpenException(IOException("BitmapFactory.decodeFile mengembalikan null"))
                if (mutableNeeded && !bmp.isMutable) {
                    val copy = bmp.copy(config, true)
                    bmp.recycle()
                    return copy
                }
                return bmp
            } catch (oom: OutOfMemoryError) {
                lastOom = oom
                System.gc()
                if (config == Bitmap.Config.ARGB_8888) {
                    config = Bitmap.Config.RGB_565
                } else {
                    sampleSize *= 2
                }
            } catch (e: SecurityException) {
                throw ImageOpenException(e)
            } catch (e: IOException) {
                throw ImageOpenException(e)
            }
        }
        throw ImageOpenException(IOException("Memori tidak cukup untuk merender halaman pembaca", lastOom))
    }

    fun findEnclosingLightBubbleNormalized(
        filePath: String,
        centerXNorm: Float,
        centerYNorm: Float
    ): FloatArray? {
        val file = File(filePath)
        if (!file.exists()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(rawW, rawH, 512)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val bmp = runCatching { BitmapFactory.decodeFile(filePath, opts) }.getOrNull() ?: return null
        try {
            val w = bmp.width
            val h = bmp.height
            val cx = (centerXNorm * w).roundToInt().coerceIn(0, w - 1)
            val cy = (centerYNorm * h).roundToInt().coerceIn(0, h - 1)

            fun isLight(x: Int, y: Int): Boolean {
                val px = bmp.getPixel(x, y)
                val r = android.graphics.Color.red(px)
                val g = android.graphics.Color.green(px)
                val b = android.graphics.Color.blue(px)
                val lum = (0.299f * r + 0.587f * g + 0.114f * b)
                return lum >= 205f
            }

            if (!isLight(cx, cy)) return null

            var left = cx
            while (left > 0 && isLight(left - 1, cy) && (cx - left) < w * 0.45f) left--
            var right = cx
            while (right < w - 1 && isLight(right + 1, cy) && (right - cx) < w * 0.45f) right++
            var top = cy
            while (top > 0 && isLight(cx, top - 1) && (cy - top) < h * 0.45f) top--
            var bottom = cy
            while (bottom < h - 1 && isLight(cx, bottom + 1) && (bottom - cy) < h * 0.45f) bottom++

            val bw = right - left
            val bh = bottom - top
            if (bw < 8 || bh < 8 || bw > w * 0.85f || bh > h * 0.85f) return null

            return floatArrayOf(
                left.toFloat() / w.toFloat(),
                top.toFloat() / h.toFloat(),
                right.toFloat() / w.toFloat(),
                bottom.toFloat() / h.toFloat()
            )
        } finally {
            bmp.recycle()
        }
    }

    private fun chooseBitmapConfig(width: Int, height: Int, sampleSize: Int): Bitmap.Config {
        val runtime = Runtime.getRuntime()
        val usedMem = runtime.totalMemory() - runtime.freeMemory()
        val availableMem = (runtime.maxMemory() - usedMem).coerceAtLeast(0L)
        val sampledW = (width / sampleSize).coerceAtLeast(1)
        val sampledH = (height / sampleSize).coerceAtLeast(1)
        val argbBytes = sampledW.toLong() * sampledH.toLong() * 4L
        return if (availableMem > argbBytes * 4L) {
            Bitmap.Config.ARGB_8888
        } else {
            Bitmap.Config.RGB_565
        }
    }

    fun deleteFileQuietly(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists()) {
                file.delete()
            }
        }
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
        while (longSide / inSampleSize > maxLongSide) {
            inSampleSize *= 2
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
