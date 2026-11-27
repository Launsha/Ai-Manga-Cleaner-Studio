package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.CleanMode
import com.example.data.model.ReadingOrder
import com.example.data.model.SourceLanguage
import com.example.data.model.TranslationProvider
import com.example.data.model.TranslationTone
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "manga_cleaner_settings")

data class AppSettings(
    val apiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val defaultMode: CleanMode = CleanMode.BUBBLE_ONLY,
    val maxImageSize: Int = DEFAULT_MAX_IMAGE_SIZE,
    val translationProvider: TranslationProvider = TranslationProvider.GEMINI,
    val sourceLanguage: SourceLanguage = SourceLanguage.AUTO,
    val targetLanguage: String = DEFAULT_TARGET_LANGUAGE,
    val translationTone: TranslationTone = TranslationTone.SANTAI,
    val readingOrder: ReadingOrder = ReadingOrder.RTL_MANGA,
    val sendImageForTranslation: Boolean = true,
    val translationDelaySeconds: Int = DEFAULT_TRANSLATION_DELAY_SEC,
    val enraiApiKey: String = "",
    val enraiModel: String = DEFAULT_ENRAI_MODEL,
    val enraiCachedModels: List<String> = emptyList(),
    val enraiModelsFetchedAtMs: Long = 0L
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash-image"
        const val DEFAULT_MAX_IMAGE_SIZE = 2048
        const val DEFAULT_TARGET_LANGUAGE = "Indonesian"
        const val DEFAULT_TRANSLATION_DELAY_SEC = 4
        const val DEFAULT_ENRAI_MODEL = "Chatgpt"
        const val ENRAI_BASE_URL = "https://enrai.web.id/v1/"
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model_name")
        val DEFAULT_MODE = stringPreferencesKey("default_clean_mode")
        val MAX_IMAGE_SIZE = intPreferencesKey("max_image_size")
        val TRANSLATION_PROVIDER = stringPreferencesKey("translation_provider")
        val SOURCE_LANGUAGE = stringPreferencesKey("translation_source_lang")
        val TARGET_LANGUAGE = stringPreferencesKey("translation_target_lang")
        val TRANSLATION_TONE = stringPreferencesKey("translation_tone")
        val READING_ORDER = stringPreferencesKey("translation_reading_order")
        val SEND_IMAGE_FOR_TRANSLATION = booleanPreferencesKey("translation_send_image")
        val TRANSLATION_DELAY_SEC = intPreferencesKey("translation_delay_sec")
        val ENRAI_API_KEY = stringPreferencesKey("enrai_api_key")
        val ENRAI_MODEL = stringPreferencesKey("enrai_model_name")
        val ENRAI_CACHED_MODELS = stringPreferencesKey("enrai_cached_models")
        val ENRAI_MODELS_FETCHED_AT = longPreferencesKey("enrai_models_fetched_at")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val cachedRaw = prefs[Keys.ENRAI_CACHED_MODELS].orEmpty()
        val cachedModels = if (cachedRaw.isBlank()) {
            emptyList()
        } else {
            cachedRaw.split('\n').map { it.trim() }.filter { it.isNotBlank() }
        }
        AppSettings(
            apiKey = prefs[Keys.API_KEY] ?: "",
            geminiModel = prefs[Keys.GEMINI_MODEL]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_GEMINI_MODEL,
            defaultMode = CleanMode.fromName(prefs[Keys.DEFAULT_MODE]),
            maxImageSize = prefs[Keys.MAX_IMAGE_SIZE] ?: AppSettings.DEFAULT_MAX_IMAGE_SIZE,
            translationProvider = runCatching {
                TranslationProvider.valueOf(prefs[Keys.TRANSLATION_PROVIDER].orEmpty())
            }.getOrDefault(TranslationProvider.GEMINI),
            sourceLanguage = runCatching {
                SourceLanguage.valueOf(prefs[Keys.SOURCE_LANGUAGE].orEmpty())
            }.getOrDefault(SourceLanguage.AUTO),
            targetLanguage = prefs[Keys.TARGET_LANGUAGE]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_TARGET_LANGUAGE,
            translationTone = runCatching {
                TranslationTone.valueOf(prefs[Keys.TRANSLATION_TONE].orEmpty())
            }.getOrDefault(TranslationTone.SANTAI),
            readingOrder = runCatching {
                ReadingOrder.valueOf(prefs[Keys.READING_ORDER].orEmpty())
            }.getOrDefault(ReadingOrder.RTL_MANGA),
            sendImageForTranslation = prefs[Keys.SEND_IMAGE_FOR_TRANSLATION] ?: true,
            translationDelaySeconds = (prefs[Keys.TRANSLATION_DELAY_SEC]
                ?: AppSettings.DEFAULT_TRANSLATION_DELAY_SEC).coerceIn(0, 60),
            enraiApiKey = prefs[Keys.ENRAI_API_KEY] ?: "",
            enraiModel = prefs[Keys.ENRAI_MODEL]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_ENRAI_MODEL,
            enraiCachedModels = cachedModels,
            enraiModelsFetchedAtMs = prefs[Keys.ENRAI_MODELS_FETCHED_AT] ?: 0L
        )
    }

    suspend fun updateApiKey(apiKey: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.API_KEY] = apiKey.trim()
        }
    }

    suspend fun updateGeminiModel(model: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.GEMINI_MODEL] = model.trim().ifBlank { AppSettings.DEFAULT_GEMINI_MODEL }
        }
    }

    suspend fun updateDefaultMode(mode: CleanMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_MODE] = mode.name
        }
    }

    suspend fun updateMaxImageSize(maxSize: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.MAX_IMAGE_SIZE] = maxSize.coerceIn(512, 4096)
        }
    }

    suspend fun updateTranslationProvider(provider: TranslationProvider) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.TRANSLATION_PROVIDER] = provider.name
        }
    }

    suspend fun updateSourceLanguage(language: SourceLanguage) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SOURCE_LANGUAGE] = language.name
        }
    }

    suspend fun updateTargetLanguage(language: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.TARGET_LANGUAGE] = language.trim().ifBlank { AppSettings.DEFAULT_TARGET_LANGUAGE }
        }
    }

    suspend fun updateTranslationTone(tone: TranslationTone) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.TRANSLATION_TONE] = tone.name
        }
    }

    suspend fun updateReadingOrder(order: ReadingOrder) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.READING_ORDER] = order.name
        }
    }

    suspend fun updateSendImageForTranslation(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SEND_IMAGE_FOR_TRANSLATION] = enabled
        }
    }

    suspend fun updateTranslationDelaySeconds(seconds: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.TRANSLATION_DELAY_SEC] = seconds.coerceIn(0, 60)
        }
    }

    suspend fun updateEnraiApiKey(apiKey: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ENRAI_API_KEY] = apiKey.trim()
        }
    }

    suspend fun updateEnraiModel(model: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ENRAI_MODEL] = model.trim().ifBlank { AppSettings.DEFAULT_ENRAI_MODEL }
        }
    }

    suspend fun updateEnraiModelCache(models: List<String>, fetchedAtMs: Long) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ENRAI_CACHED_MODELS] = models.distinct().joinToString("\n")
            prefs[Keys.ENRAI_MODELS_FETCHED_AT] = fetchedAtMs
        }
    }
}
