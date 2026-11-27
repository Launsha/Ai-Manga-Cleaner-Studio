package com.example.data.model

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class OcrBlock(
    val id: String,
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

enum class TextAlignOption(val labelId: String) {
    LEFT("Kiri"),
    CENTER("Tengah"),
    RIGHT("Kanan")
}

@JsonClass(generateAdapter = true)
data class TextLayer(
    val id: String,
    val text: String,
    val originalText: String? = null,
    val sourceBlockId: String? = null,
    val aiOriginalText: String? = null,
    val aiGenerated: Boolean = false,
    val translationStatus: TranslationLayerStatus = TranslationLayerStatus.NONE,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotation: Float = 0f,
    val fontKey: String = "comic_neue",
    val fontSize: Float = 26f,
    val colorArgb: Int = 0xFF111111.toInt(),
    val strokeColorArgb: Int = 0xFFFFFFFF.toInt(),
    val strokeWidth: Float = 5f,
    val align: TextAlignOption = TextAlignOption.CENTER,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val lineSpacing: Float = 1.15f
)
