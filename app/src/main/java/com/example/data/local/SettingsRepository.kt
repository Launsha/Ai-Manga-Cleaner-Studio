package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.CleanMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "manga_cleaner_settings")

data class AppSettings(
    val apiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val defaultMode: CleanMode = CleanMode.BUBBLE_ONLY,
    val maxImageSize: Int = DEFAULT_MAX_IMAGE_SIZE
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash-image"
        const val DEFAULT_MAX_IMAGE_SIZE = 2048
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model_name")
        val DEFAULT_MODE = stringPreferencesKey("default_clean_mode")
        val MAX_IMAGE_SIZE = intPreferencesKey("max_image_size")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            apiKey = prefs[Keys.API_KEY] ?: "",
            geminiModel = prefs[Keys.GEMINI_MODEL]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_GEMINI_MODEL,
            defaultMode = CleanMode.fromName(prefs[Keys.DEFAULT_MODE]),
            maxImageSize = prefs[Keys.MAX_IMAGE_SIZE] ?: AppSettings.DEFAULT_MAX_IMAGE_SIZE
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
}
