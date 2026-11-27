package com.example.data.remote

import android.graphics.Bitmap
import android.util.Base64
import com.example.data.model.BlockTranslationItem
import com.example.data.model.ProposedGlossaryTerm
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

class GeminiTranslationClient {

    companion object {
        const val MANGA_TRANSLATOR_SYSTEM_INSTRUCTION =
            "You are a professional manga translator. Translate each block naturally into the target language. Keep names consistent with the glossary. Keep sound effects short. Fix obvious OCR mistakes using context. Never add explanations. Return only JSON."
    }

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
        )
        .build()

    private val api: GeminiRetrofitApi = Retrofit.Builder()
        .baseUrl("https://generativelanguage.googleapis.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(GeminiRetrofitApi::class.java)

    suspend fun translateBlocks(
        promptText: String,
        expectedIds: Set<String>,
        pageBitmap: Bitmap?,
        apiKey: String,
        modelName: String,
        onRateLimitWait: (String) -> Unit
    ): List<BlockTranslationItem> {
        val schema = GeminiSchema(
            type = "ARRAY",
            items = GeminiSchema(
                type = "OBJECT",
                properties = mapOf(
                    "id" to GeminiSchema(type = "STRING"),
                    "translation" to GeminiSchema(type = "STRING")
                ),
                required = listOf("id", "translation")
            )
        )

        val parts = mutableListOf(GeminiPart(text = promptText))
        if (pageBitmap != null) {
            val byteOut = ByteArrayOutputStream()
            pageBitmap.compress(Bitmap.CompressFormat.JPEG, 85, byteOut)
            val base64 = Base64.encodeToString(byteOut.toByteArray(), Base64.NO_WRAP)
            parts.add(
                GeminiPart(
                    inlineData = GeminiInlineData(
                        mimeType = "image/jpeg",
                        data = base64
                    )
                )
            )
        }

        val request = GeminiGenerateContentRequest(
            systemInstruction = GeminiContent(parts = listOf(GeminiPart(text = MANGA_TRANSLATOR_SYSTEM_INSTRUCTION))),
            contents = listOf(GeminiContent(parts = parts)),
            generationConfig = GeminiGenerationConfig(
                responseMimeType = "application/json",
                responseSchema = schema,
                temperature = 0.3f
            )
        )

        val rawText = executeWithBackoff(apiKey, modelName, request, onRateLimitWait)
        return TranslationJsonParser.parseTranslations(rawText, expectedIds)
    }

    suspend fun extractGlossary(
        promptText: String,
        apiKey: String,
        modelName: String,
        onRateLimitWait: (String) -> Unit
    ): List<ProposedGlossaryTerm> {
        val schema = GeminiSchema(
            type = "ARRAY",
            items = GeminiSchema(
                type = "OBJECT",
                properties = mapOf(
                    "sourceTerm" to GeminiSchema(type = "STRING"),
                    "targetTerm" to GeminiSchema(type = "STRING"),
                    "note" to GeminiSchema(type = "STRING")
                ),
                required = listOf("sourceTerm", "targetTerm", "note")
            )
        )

        val request = GeminiGenerateContentRequest(
            systemInstruction = GeminiContent(
                parts = listOf(
                    GeminiPart(
                        text = "You are a manga glossary assistant. Extract recurring character names, place names, special terms, and honorifics. Return only JSON array."
                    )
                )
            ),
            contents = listOf(GeminiContent(parts = listOf(GeminiPart(text = promptText)))),
            generationConfig = GeminiGenerationConfig(
                responseMimeType = "application/json",
                responseSchema = schema,
                temperature = 0.2f
            )
        )

        val rawText = executeWithBackoff(apiKey, modelName, request, onRateLimitWait)
        return TranslationJsonParser.parseGlossaryTerms(rawText)
    }

    private suspend fun executeWithBackoff(
        apiKey: String,
        modelName: String,
        request: GeminiGenerateContentRequest,
        onRateLimitWait: (String) -> Unit
    ): String {
        if (apiKey.isBlank()) {
            throw GeminiApiException("API Key Gemini belum diisi di Pengaturan.")
        }
        val cleanModel = modelName.trim().removePrefix("models/")
        if (cleanModel.isBlank()) {
            throw GeminiApiException("Nama model Gemini belum diatur di Pengaturan.")
        }

        val retryDelaysMs = listOf(4_000L, 8_000L, 16_000L)
        var attempt = 0

        while (true) {
            val response = try {
                api.generateContent(
                    model = cleanModel,
                    apiKey = apiKey.trim(),
                    request = request
                )
            } catch (e: Exception) {
                throw GeminiApiException("Gagal terhubung ke Gemini API: ${e.localizedMessage ?: "Kesalahan jaringan"}")
            }

            if (response.isSuccessful) {
                val body = response.body()
                    ?: throw GeminiApiException("Respons Gemini API kosong.")
                val text = body.candidates
                    ?.firstOrNull()
                    ?.content
                    ?.parts
                    ?.mapNotNull { it.text }
                    ?.joinToString("")
                    ?.trim()
                if (text.isNullOrBlank()) {
                    throw GeminiApiException("Model '$cleanModel' tidak mengembalikan teks terjemahan JSON.")
                }
                return text
            }

            val code = response.code()
            val rawError = response.errorBody()?.string()
            val parsedMsg = TranslationJsonParser.extractErrorMessage(rawError)

            if (code == 429) {
                if (attempt < retryDelaysMs.size) {
                    val waitMs = retryDelaysMs[attempt]
                    attempt++
                    onRateLimitWait("Batas rate Gemini (429), menunggu ${waitMs / 1000} dtk (percobaan $attempt/3)...")
                    delay(waitMs)
                    continue
                } else {
                    throw RateLimitExceededException(
                        "Batas permintaan Gemini (429) tercapai setelah 3 percobaan. Terjemahan dijeda."
                    )
                }
            }

            val detail = parsedMsg ?: rawError?.take(220).orEmpty().ifBlank { "Kesalahan server ($code)" }
            when (code) {
                400 -> throw GeminiApiException("Permintaan ditolak (400): $detail")
                401, 403 -> throw GeminiApiException("API Key Gemini tidak valid ($code): $detail")
                404 -> throw GeminiApiException("Model '$cleanModel' tidak ditemukan (404): $detail")
                else -> throw GeminiApiException("Gemini API gagal ($code): $detail")
            }
        }
    }
}
