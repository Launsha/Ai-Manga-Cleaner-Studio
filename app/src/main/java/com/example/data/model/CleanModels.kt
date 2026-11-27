package com.example.data.model

enum class CleanMode(
    val titleId: String,
    val shortDesc: String,
    val usesGeminiOutside: Boolean
) {
    BUBBLE_ONLY(
        titleId = "Balon Saja",
        shortDesc = "Teks dalam balon dialog saja (100% lokal)",
        usesGeminiOutside = false
    ),
    BUBBLE_AND_SFX(
        titleId = "Balon + SFX",
        shortDesc = "Balon dialog + efek suara luar balon (AI)",
        usesGeminiOutside = true
    ),
    ALL_TEXT(
        titleId = "Semua Teks",
        shortDesc = "Seluruh teks, narasi, dan SFX (AI)",
        usesGeminiOutside = true
    );

    companion object {
        fun fromName(name: String?): CleanMode =
            entries.firstOrNull { it.name == name } ?: BUBBLE_ONLY
    }
}

enum class PageStatus(val labelId: String) {
    PENDING("Menunggu"),
    PROCESSING("Diproses"),
    DONE("Selesai"),
    FAILED("Gagal")
}

enum class BlockRegionType(val labelId: String) {
    INSIDE_BUBBLE("Balon"),
    OUTSIDE_SFX("SFX / Luar"),
    OUTSIDE_NARRATION("Narasi / Teks")
}
