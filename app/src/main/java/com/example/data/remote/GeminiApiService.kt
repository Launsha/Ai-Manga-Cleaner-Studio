package com.example.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

interface GeminiRetrofitApi {
    @POST("v1beta/models/{model}:generateContent")
    suspend fun generateContent(
        @Path("model") model: String,
        @Header("x-goog-api-key") apiKey: String,
        @Body request: GeminiGenerateContentRequest
    ): Response<GeminiGenerateContentResponse>
}

class RateLimitExceededException(message: String) : Exception(message)
class GeminiApiException(message: String) : Exception(message)

class GeminiInpaintClient {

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

    suspend fun inpaintCrop(
        cropBitmap: Bitmap,
        detectedText: String,
        apiKey: String,
        modelName: String,
        onRateLimitWait: (String) -> Unit
    ): Bitmap {
        if (apiKey.isBlank()) {
            throw GeminiApiException("API Key Gemini belum diisi di menu Pengaturan.")
        }
        val cleanModel = modelName.trim().removePrefix("models/")
        if (cleanModel.isBlank()) {
            throw GeminiApiException("Nama model Gemini belum diatur di Pengaturan.")
        }

        val byteOut = ByteArrayOutputStream()
        cropBitmap.compress(Bitmap.CompressFormat.PNG, 100, byteOut)
        val base64Input = Base64.encodeToString(byteOut.toByteArray(), Base64.NO_WRAP)

        val prompt = buildString {
            append("You are an expert manga cleaner and redrawer. ")
            append("Remove all printed text, sound effects (SFX), and lettering from this cropped manga panel region")
            if (detectedText.isNotBlank()) {
                append(" (including text like \"${detectedText.take(60)}\")")
            }
            append(". Seamlessly inpaint and reconstruct the background artwork, screentones, halftones, speed lines, shading, and line art behind the removed text. ")
            append("Preserve the exact dimensions, black-and-white/color palette, and original art style. Do not add any new text or watermarks.")
        }

        val request = GeminiGenerateContentRequest(
            contents = listOf(
                GeminiContent(
                    parts = listOf(
                        GeminiPart(text = prompt),
                        GeminiPart(
                            inlineData = GeminiInlineData(
                                mimeType = "image/png",
                                data = base64Input
                            )
                        )
                    )
                )
            ),
            generationConfig = GeminiGenerationConfig(
                responseModalities = listOf("IMAGE", "TEXT")
            )
        )

        val retryDelaysMs = listOf(5_000L, 10_000L)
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
                val imagePart = body.candidates
                    ?.firstOrNull()
                    ?.content
                    ?.parts
                    ?.firstNotNullOfOrNull { part ->
                        part.inlineData ?: part.inlineDataSnake
                    }
                    ?: throw GeminiApiException(
                        "Model '$cleanModel' tidak mengembalikan gambar inpaint. Pastikan model mendukung output gambar."
                    )

                val bytes = Base64.decode(imagePart.data, Base64.DEFAULT)
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: throw GeminiApiException("Gagal mendekode gambar hasil inpaint dari Gemini.")
                return if (decoded.width != cropBitmap.width || decoded.height != cropBitmap.height) {
                    val scaled = Bitmap.createScaledBitmap(
                        decoded,
                        cropBitmap.width,
                        cropBitmap.height,
                        true
                    )
                    if (scaled !== decoded) decoded.recycle()
                    scaled
                } else {
                    decoded
                }
            }

            val code = response.code()
            val errorMsg = response.errorBody()?.string()?.take(240).orEmpty()

            if (code == 429) {
                if (attempt < retryDelaysMs.size) {
                    val waitMs = retryDelaysMs[attempt]
                    attempt++
                    onRateLimitWait("Batas rate API (429), menunggu ${waitMs / 1000} dtk lalu coba lagi...")
                    delay(waitMs)
                    continue
                } else {
                    throw RateLimitExceededException(
                        "Batas permintaan Gemini API (429) tercapai setelah percobaan ulang. Batch dihentikan dengan aman."
                    )
                }
            }

            when (code) {
                400 -> throw GeminiApiException("Permintaan ditolak (400): Periksa nama model '$cleanModel' atau ukuran gambar.")
                401, 403 -> throw GeminiApiException("API Key Gemini tidak valid atau tidak memiliki izin ($code).")
                404 -> throw GeminiApiException("Model '$cleanModel' tidak ditemukan (404). Ubah di Pengaturan.")
                else -> throw GeminiApiException("Gemini API gagal ($code): ${errorMsg.ifBlank { "Kesalahan server" }}")
            }
        }
    }
}
