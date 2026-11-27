package com.example.ui.editor

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.provider.OpenableColumns
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font as GoogleComposeFont
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.core.provider.FontRequest
import androidx.core.provider.FontsContractCompat
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

data class EditorFontOption(
    val key: String,
    val displayName: String,
    val composeFontFamily: FontFamily,
    val typeface: Typeface,
    val isCustomImported: Boolean = false,
    val isFallbackDefault: Boolean = false
)

class EditorFontManager(private val context: Context) {

    private data class GoogleFontSpec(
        val key: String,
        val displayName: String,
        val googleName: String
    )

    private val googleSpecs = listOf(
        GoogleFontSpec("comic_neue", "Comic Neue", "Comic Neue"),
        GoogleFontSpec("bangers", "Bangers", "Bangers"),
        GoogleFontSpec("patrick_hand", "Patrick Hand", "Patrick Hand"),
        GoogleFontSpec("kalam", "Kalam", "Kalam"),
        GoogleFontSpec("londrina_solid", "Londrina Solid", "Londrina Solid"),
        GoogleFontSpec("luckiest_guy", "Luckiest Guy", "Luckiest Guy")
    )

    private val provider = GoogleFont.Provider(
        providerAuthority = "com.google.android.gms.fonts",
        providerPackage = "com.google.android.gms",
        certificates = R.array.com_google_android_gms_fonts_certs
    )

    private val customFontsDir: File
        get() = File(context.filesDir, "custom_fonts").apply { mkdirs() }

    private val _fonts = MutableStateFlow<List<EditorFontOption>>(buildInitialFallbackList())
    val fonts: StateFlow<List<EditorFontOption>> = _fonts.asStateFlow()

    private val _googleFontNotice = MutableStateFlow<String?>(null)
    val googleFontNotice: StateFlow<String?> = _googleFontNotice.asStateFlow()

    private fun buildInitialFallbackList(): List<EditorFontOption> {
        val googleDefaults = googleSpecs.map { spec ->
            EditorFontOption(
                key = spec.key,
                displayName = spec.displayName,
                composeFontFamily = createGoogleComposeFontFamily(spec.googleName),
                typeface = Typeface.DEFAULT,
                isCustomImported = false,
                isFallbackDefault = false
            )
        }
        val imported = loadCustomFontsFromDisk()
        return googleDefaults + imported
    }

    private fun createGoogleComposeFontFamily(googleFontName: String): FontFamily {
        val gf = GoogleFont(googleFontName)
        return FontFamily(
            GoogleComposeFont(googleFont = gf, fontProvider = provider, weight = FontWeight.Normal),
            GoogleComposeFont(googleFont = gf, fontProvider = provider, weight = FontWeight.Bold),
            GoogleComposeFont(
                googleFont = gf,
                fontProvider = provider,
                weight = FontWeight.Normal,
                style = FontStyle.Italic
            )
        )
    }

    suspend fun loadAndVerifyFonts() = withContext(Dispatchers.IO) {
        var anyGoogleFailed = false
        val resolvedGoogle = googleSpecs.map { spec ->
            val downloadedTypeface = requestGoogleTypeface(spec.googleName)
            if (downloadedTypeface != null) {
                EditorFontOption(
                    key = spec.key,
                    displayName = spec.displayName,
                    composeFontFamily = createGoogleComposeFontFamily(spec.googleName),
                    typeface = downloadedTypeface,
                    isCustomImported = false,
                    isFallbackDefault = false
                )
            } else {
                anyGoogleFailed = true
                EditorFontOption(
                    key = spec.key,
                    displayName = spec.displayName,
                    composeFontFamily = FontFamily.Default,
                    typeface = Typeface.DEFAULT,
                    isCustomImported = false,
                    isFallbackDefault = true
                )
            }
        }

        val imported = loadCustomFontsFromDisk()
        _fonts.value = resolvedGoogle + imported
        _googleFontNotice.value = if (anyGoogleFailed) {
            "Sebagian font Google gagal diunduh, menggunakan font default. Gunakan Impor Font (.ttf/.otf) untuk font lokal."
        } else {
            null
        }
    }

    private suspend fun requestGoogleTypeface(fontName: String): Typeface? {
        return try {
            val request = FontRequest(
                "com.google.android.gms.fonts",
                "com.google.android.gms",
                fontName,
                R.array.com_google_android_gms_fonts_certs
            )
            val thread = HandlerThread("GoogleFontFetch_$fontName").apply { start() }
            try {
                suspendCancellableCoroutine { cont ->
                    val handler = Handler(thread.looper)
                    FontsContractCompat.requestFont(
                        context,
                        request,
                        object : FontsContractCompat.FontRequestCallback() {
                            override fun onTypefaceRetrieved(typeface: Typeface) {
                                if (cont.isActive) cont.resume(typeface)
                            }

                            override fun onTypefaceRequestFailed(reason: Int) {
                                if (cont.isActive) cont.resume(null)
                            }
                        },
                        handler
                    )
                }
            } finally {
                thread.quitSafely()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun loadCustomFontsFromDisk(): List<EditorFontOption> {
        val files = customFontsDir.listFiles { file ->
            val ext = file.extension.lowercase()
            file.isFile && (ext == "ttf" || ext == "otf")
        }?.sortedBy { it.name.lowercase() } ?: emptyList()

        return files.mapNotNull { file ->
            runCatching {
                val tf = Typeface.createFromFile(file)
                val cleanName = file.nameWithoutExtension
                    .replace('_', ' ')
                    .replace('-', ' ')
                    .trim()
                    .ifBlank { file.name }
                EditorFontOption(
                    key = "custom:${file.name}",
                    displayName = cleanName,
                    composeFontFamily = FontFamily(Font(file)),
                    typeface = tf,
                    isCustomImported = true,
                    isFallbackDefault = false
                )
            }.getOrNull()
        }
    }

    suspend fun importFontFromUri(uri: Uri): Result<EditorFontOption> = withContext(Dispatchers.IO) {
        runCatching {
            val rawName = resolveDisplayName(uri) ?: "custom_font_${System.currentTimeMillis()}.ttf"
            val ext = rawName.substringAfterLast('.', "").lowercase()
            if (ext != "ttf" && ext != "otf") {
                throw IllegalArgumentException("Pilih file font berformat .ttf atau .otf.")
            }

            val baseName = rawName.substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .trim('_')
                .ifBlank { "font_${System.currentTimeMillis()}" }
            val destFile = File(customFontsDir, "$baseName.$ext")

            val stream = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Tidak dapat membuka file font.")
            stream.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }

            val typeface = runCatching { Typeface.createFromFile(destFile) }.getOrNull()
            if (typeface == null) {
                destFile.delete()
                throw IllegalArgumentException("File font rusak atau tidak didukung.")
            }

            val option = EditorFontOption(
                key = "custom:${destFile.name}",
                displayName = baseName.replace('_', ' '),
                composeFontFamily = FontFamily(Font(destFile)),
                typeface = typeface,
                isCustomImported = true
            )

            // Refresh font list keeping Google font states intact
            val currentGoogle = _fonts.value.filterNot { it.isCustomImported }
            val allCustom = loadCustomFontsFromDisk()
            _fonts.value = currentGoogle + allCustom
            option
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    fun getFontOption(fontKey: String): EditorFontOption {
        return _fonts.value.firstOrNull { it.key == fontKey }
            ?: _fonts.value.firstOrNull()
            ?: EditorFontOption(
                key = "default",
                displayName = "Default",
                composeFontFamily = FontFamily.Default,
                typeface = Typeface.DEFAULT,
                isFallbackDefault = true
            )
    }
}
