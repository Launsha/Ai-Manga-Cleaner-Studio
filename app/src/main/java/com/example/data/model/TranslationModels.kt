package com.example.data.model

import com.squareup.moshi.JsonClass

enum class TranslationProvider(val labelId: String) {
    GEMINI("Gemini (Google)"),
    ENRAI("Enrai (OpenAI-compatible)")
}

enum class SourceLanguage(val labelId: String, val promptName: String) {
    AUTO("Otomatis", "Auto-detect"),
    JAPANESE("Jepang", "Japanese"),
    KOREAN("Korea", "Korean"),
    CHINESE("Mandarin", "Chinese"),
    ENGLISH("Inggris", "English")
}

enum class TranslationTone(val labelId: String, val promptDesc: String) {
    SANTAI("Santai", "casual, conversational everyday manga dialogue"),
    NETRAL("Netral", "natural neutral tone"),
    FORMAL("Formal", "polite, formal register")
}

enum class ReadingOrder(val labelId: String, val promptDesc: String) {
    RTL_MANGA("Kanan-ke-Kiri (Manga)", "Right-to-left (classic manga)"),
    LTR_MANHWA("Kiri-ke-Kanan (Manhwa)", "Left-to-right (manhwa/webtoon)")
}

enum class TranslationLayerStatus(val labelId: String) {
    NONE("Perlu Tinjau"),
    DONE("Selesai AI"),
    EDITED("Diedit")
}

enum class JobTranslationStatus(val labelId: String) {
    NONE("Belum Diterjemahkan"),
    RUNNING("Menerjemahkan"),
    DONE("Selesai"),
    PAUSED_RATE_LIMIT("Dijeda (Rate Limit)"),
    CANCELLED("Dibatalkan"),
    PARTIAL_FAILED("Sebagian Gagal")
}

enum class PageTranslationStatus(val labelId: String) {
    NONE("Belum"),
    PENDING("Menunggu"),
    TRANSLATING("Menerjemahkan"),
    DONE("Selesai"),
    FAILED("Gagal")
}

@JsonClass(generateAdapter = true)
data class BlockTranslationItem(
    val id: String,
    val translation: String
)

@JsonClass(generateAdapter = true)
data class ProposedGlossaryTerm(
    val sourceTerm: String,
    val targetTerm: String,
    val note: String = ""
)
