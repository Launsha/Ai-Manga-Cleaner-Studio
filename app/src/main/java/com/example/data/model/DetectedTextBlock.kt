package com.example.data.model

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class DetectedTextBlock(
    val id: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val lineRects: List<RectBox>,
    val text: String,
    val regionType: BlockRegionType,
    val sampledColorArgb: Int,
    val isCleanEnabled: Boolean,
    val inpaintCropPath: String? = null
)

@JsonClass(generateAdapter = true)
data class RectBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)
