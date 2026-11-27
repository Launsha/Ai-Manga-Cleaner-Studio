package com.example.data.remote

import com.example.data.local.AppSettings
import com.example.data.model.BlockTranslationItem
import com.example.data.model.ProposedGlossaryTerm
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class EnraiChatRequest(
    val model: String,
    val messages: List<EnraiMessage>,
    val temperature: Float = 0.3f
)

@JsonClass(generateAdapter = true)
data class EnraiMessage(
    val role: String,
    val content: String
)

@JsonClass(generateAdapter = true)
data class EnraiChatResponse(
    val choices: List<EnraiChoice>? = null,
    val error: EnraiErrorBody? = null
)

@JsonClass(generateAdapter = true)
data class EnraiChoice(
    val message: EnraiMessage? = null
)

@JsonClass(generateAdapter = true)
data class EnraiErrorBody(
    val message: String? = null,
    val type: String? = null,
    val code: String? = null
)

@JsonClass(generateAdapter = true)
data class EnraiModelsResponse(
    val data: List<EnraiModelItem>? = null,
    val error: EnraiErrorBody? = null
)

@JsonClass(generateAdapter = true)
data class EnraiModelItem(
    val id: String
)

interface EnraiRetrofitApi {
    @GET("models")
    suspend fun listModels(
        @Header("Authorization") authorization: String
    ): Response<EnraiModelsResponse>

    @POST("chat/completions")
    suspend fun chatCompletions(
        @Header("Authorization") authorization: String,
        @Body request: EnraiChatRequest
    ): Response<EnraiChatResponse>
}

class EnraiApiException(message: String) : Exception(message)

class EnraiTranslationClient {

    companion object {
        private const val MAX_REQUESTS_PER_MINUTE = 15
        private const val MINUTE_WINDOW_MS = 60_000L
        private const val MIN_INTERVAL_MS = 4_000L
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

    private val api: EnraiRetrofitApi = Retrofit.Builder()
        .baseUrl(AppSettings.ENRAI_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(EnraiRetrofitApi::class.java)

    private val rateMutex = Mutex()
    private val recentRequestTimes = ArrayDeque<Long>()
    private var lastRequestAtMs = 0L

    private suspend fun enforceRateLimit() {
        rateMutex.withLock {
            var now = System.currentTimeMillis()
            val sinceLast = now - lastRequestAtMs
            if (lastRequestAtMs > 0L && sinceLast < MIN_INTERVAL_MS) {
                delay(MIN_INTERVAL_MS - sinceLast)
                now = System.currentTimeMillis()
            }

            while (recentRequestTimes.isNotEmpty() && now - recentRequestTimes.first() >= MINUTE_WINDOW_MS) {
                recentRequestTimes.removeFirst()
            }
            if (recentRequestTimes.size >= MAX_REQUESTS_PER_MINUTE) {
                val oldest = recentRequestTimes.first()
                val waitMs = (MINUTE_WINDOW_MS - (now - oldest) + 150L).coerceAtLeast(1000L)
                delay(waitMs)
                now = System.currentTimeMillis()
                while (recentRequestTimes.isNotEmpty() && now - recentRequestTimes.first() >= MINUTE_WINDOW_MS) {
                    recentRequestTimes.removeFirst()
                }
            }

            lastRequestAtMs = now
            recentRequestTimes.addLast(now)
        }
    }

    suspend fun fetchModels(apiKey: String): List<String> {
        if (apiKey.isBlank()) {
            throw EnraiApiException("API Key Enrai belum diisi di Pengaturan.")
        }
        val response = try {
            api.listModels(authorization = "Bearer ${apiKey.trim()}")
        } catch (e: Exception) {
            throw EnraiApiException("Gagal mengambil daftar model Enrai: ${e.localizedMessage ?: "Kesalahan jaringan"}")
        }

        if (response.isSuccessful) {
            val ids = response.body()?.data.orEmpty().map { it.id.trim() }.filter { it.isNotBlank() }
            if (ids.isEmpty()) {
                throw EnraiApiException("Daftar model Enrai kosong.")
            }
            return ids
        }

        val rawError = response.errorBody()?.string()
        val parsedMsg = TranslationJsonParser.extractErrorMessage(rawError)
        throw EnraiApiException(
            parsedMsg ?: "Gagal mengambil model Enrai (${response.code()}): ${rawError?.take(200).orEmpty()}"
        )
    }

    suspend fun translateBlocks(
        promptText: String,
        expectedIds: Set<String>,
        apiKey: String,
        modelName: String,
        onRateLimitWait: (String) -> Unit
    ): List<BlockTranslationItem> {
        val fullUserPrompt = buildString {
            append(promptText)
            append("\n\nCRITICAL OUTPUT FORMAT:\n")
            append("Return ONLY a valid JSON array of objects with exact schema: [{\"id\":\"...\",\"translation\":\"...\"}]. ")
            append("Include every requested block id. Do not include markdown fences or any extra commentary.")
        }

        val request = EnraiChatRequest(
            model = modelName.trim().ifBlank { AppSettings.DEFAULT_ENRAI_MODEL },
            messages = listOf(
                EnraiMessage(
                    role = "system",
                    content = GeminiTranslationClient.MANGA_TRANSLATOR_SYSTEM_INSTRUCTION
                ),
                EnraiMessage(
                    role = "user",
                    content = fullUserPrompt
                )
            ),
            temperature = 0.3f
        )

        val content = executeWithBackoff(apiKey, request, onRateLimitWait)
        return TranslationJsonParser.parseTranslations(content, expectedIds)
    }

    suspend fun extractGlossary(
        promptText: String,
        apiKey: String,
        modelName: String,
        onRateLimitWait: (String) -> Unit
    ): List<ProposedGlossaryTerm> {
        val fullPrompt = buildString {
            append(promptText)
            append("\n\nReturn ONLY a JSON array: [{\"sourceTerm\":\"...\",\"targetTerm\":\"...\",\"note\":\"...\"}]. No explanations.")
        }

        val request = EnraiChatRequest(
            model = modelName.trim().ifBlank { AppSettings.DEFAULT_ENRAI_MODEL },
            messages = listOf(
                EnraiMessage(
                    role = "system",
                    content = "You are a manga glossary assistant. Extract recurring names, places, and honorifics. Return only JSON array."
                ),
                EnraiMessage(
                    role = "user",
                    content = fullPrompt
                )
            ),
            temperature = 0.2f
        )

        val content = executeWithBackoff(apiKey, request, onRateLimitWait)
        return TranslationJsonParser.parseGlossaryTerms(content)
    }

    private suspend fun executeWithBackoff(
        apiKey: String,
        request: EnraiChatRequest,
        onRateLimitWait: (String) -> Unit
    ): String {
        if (apiKey.isBlank()) {
            throw EnraiApiException("API Key Enrai belum diisi di Pengaturan.")
        }

        val retryDelaysMs = listOf(4_000L, 8_000L, 16_000L)
        var attempt = 0

        while (true) {
            enforceRateLimit()

            val response = try {
                api.chatCompletions(
                    authorization = "Bearer ${apiKey.trim()}",
                    request = request
                )
            } catch (e: Exception) {
                throw EnraiApiException("Gagal terhubung ke Enrai API: ${e.localizedMessage ?: "Kesalahan jaringan"}")
            }

            if (response.isSuccessful) {
                val body = response.body()
                    ?: throw EnraiApiException("Respons Enrai API kosong.")
                val content = body.choices?.firstOrNull()?.message?.content?.trim()
                if (content.isNullOrBlank()) {
                    throw EnraiApiException(body.error?.message ?: "Enrai mengembalikan isi pesan kosong.")
                }
                return content
            }

            val code = response.code()
            val rawError = response.errorBody()?.string()
            val parsedMsg = TranslationJsonParser.extractErrorMessage(rawError)

            if (code == 429 || code == 502) {
                if (attempt < retryDelaysMs.size) {
                    val waitMs = retryDelaysMs[attempt]
                    attempt++
                    onRateLimitWait("Enrai HTTP $code, menunggu ${waitMs / 1000} dtk lalu coba lagi ($attempt/3)...")
                    delay(waitMs)
                    continue
                } else {
                    val reason = parsedMsg?.let { " ($it)" }.orEmpty()
                    throw RateLimitExceededException(
                        "Batas/gangguan Enrai (HTTP $code) setelah 3 percobaan$reason. Terjemahan dijeda."
                    )
                }
            }

            val errDetail = parsedMsg ?: rawError?.take(220).orEmpty().ifBlank { "Kesalahan server ($code)" }
            throw EnraiApiException(errDetail)
        }
    }
}
