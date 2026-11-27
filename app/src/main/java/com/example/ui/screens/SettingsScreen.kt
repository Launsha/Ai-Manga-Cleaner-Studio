package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AppSettings
import com.example.data.model.CleanMode
import com.example.data.model.ReadingOrder
import com.example.data.model.SourceLanguage
import com.example.data.model.TranslationProvider
import com.example.data.model.TranslationTone
import com.example.ui.components.pressScaleClickable
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaPrimaryContainer
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant
import com.example.ui.theme.MangaWarning

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    isFetchingEnraiModels: Boolean,
    onSaveApiKey: (String) -> Unit,
    onSaveGeminiModel: (String) -> Unit,
    onSelectDefaultMode: (CleanMode) -> Unit,
    onSelectMaxImageSize: (Int) -> Unit,
    onSelectTranslationProvider: (TranslationProvider) -> Unit,
    onSelectSourceLanguage: (SourceLanguage) -> Unit,
    onSaveTargetLanguage: (String) -> Unit,
    onSelectTranslationTone: (TranslationTone) -> Unit,
    onSelectReadingOrder: (ReadingOrder) -> Unit,
    onToggleSendImageForTranslation: (Boolean) -> Unit,
    onSaveTranslationDelaySeconds: (Int) -> Unit,
    onSaveEnraiApiKey: (String) -> Unit,
    onSaveEnraiModel: (String) -> Unit,
    onFetchEnraiModels: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var apiKeyDraft by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var modelDraft by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }

    var enraiKeyDraft by remember(settings.enraiApiKey) { mutableStateOf(settings.enraiApiKey) }
    var showEnraiKey by remember { mutableStateOf(false) }
    var enraiModelDraft by remember(settings.enraiModel) { mutableStateOf(settings.enraiModel) }
    var targetLangDraft by remember(settings.targetLanguage) { mutableStateOf(settings.targetLanguage) }
    var delayDraft by remember(settings.translationDelaySeconds) {
        mutableIntStateOf(settings.translationDelaySeconds)
    }

    LaunchedEffect(settings.apiKey) { apiKeyDraft = settings.apiKey }
    LaunchedEffect(settings.geminiModel) { modelDraft = settings.geminiModel }
    LaunchedEffect(settings.enraiApiKey) { enraiKeyDraft = settings.enraiApiKey }
    LaunchedEffect(settings.enraiModel) { enraiModelDraft = settings.enraiModel }
    LaunchedEffect(settings.targetLanguage) { targetLangDraft = settings.targetLanguage }
    LaunchedEffect(settings.translationDelaySeconds) { delayDraft = settings.translationDelaySeconds }

    val modelPresets = remember {
        listOf(
            "gemini-2.5-flash-image",
            "gemini-2.5-flash",
            "gemini-2.0-flash-exp-image-generation"
        )
    }
    val sizeOptions = remember { listOf(1024, 1536, 2048, 2560) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Pengaturan",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Konfigurasi AI REST, terjemahan, & kualitas pemrosesan lokal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 1. Gemini API Key
            item {
                SettingsGroupCard(
                    icon = Icons.Filled.Key,
                    title = "Kunci API Gemini",
                    subtitle = "Disimpan aman di DataStore lokal perangkat Anda, tidak pernah di-hardcode."
                ) {
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text("Gemini API Key") },
                        placeholder = { Text("AIza...") },
                        singleLine = true,
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(
                                onClick = { showApiKey = !showApiKey },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showApiKey) "Sembunyikan API Key" else "Tampilkan API Key"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_api_key_input")
                    )

                    PrivacyNoticeBanner(
                        text = "Halaman manga dan teks OCR dikirim ke server Google saat menggunakan API Gemini."
                    )

                    Button(
                        onClick = { onSaveApiKey(apiKeyDraft) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .pressScaleClickable { onSaveApiKey(apiKeyDraft) }
                            .testTag("settings_save_api_key_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Simpan API Key")
                    }
                }
            }

            // 2. Gemini Model Name (editable text)
            item {
                SettingsGroupCard(
                    icon = Icons.Filled.Memory,
                    title = "Nama Model Gemini",
                    subtitle = "Digunakan untuk inpainting & terjemahan Gemini REST API."
                ) {
                    OutlinedTextField(
                        value = modelDraft,
                        onValueChange = { modelDraft = it },
                        label = { Text("Model ID") },
                        placeholder = { Text("gemini-2.5-flash-image") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_model_input")
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        modelPresets.forEach { preset ->
                            val selected = modelDraft.trim() == preset
                            SettingsChip(
                                label = preset,
                                selected = selected,
                                onClick = {
                                    modelDraft = preset
                                    onSaveGeminiModel(preset)
                                }
                            )
                        }
                    }

                    Button(
                        onClick = { onSaveGeminiModel(modelDraft) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .pressScaleClickable { onSaveGeminiModel(modelDraft) }
                            .testTag("settings_save_model_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Simpan Model")
                    }
                }
            }

            // 3. Translation Provider & Enrai Settings
            item {
                SettingsGroupCard(
                    icon = Icons.Filled.CloudQueue,
                    title = "Penyedia Terjemahan AI",
                    subtitle = "Pilih Gemini (default) atau Enrai khusus untuk menerjemahkan teks."
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TranslationProvider.entries.forEach { provider ->
                            val selected = provider == settings.translationProvider
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) MangaPrimaryContainer else MangaSurfaceVariant)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .pressScaleClickable { onSelectTranslationProvider(provider) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("settings_provider_${provider.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = provider.labelId,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (provider == TranslationProvider.GEMINI) {
                                            "Mendukung konteks gambar halaman opsional & JSON schema."
                                        } else {
                                            "REST kompatibel OpenAI (teks OCR saja, maks 15 RPM)."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Terpilih",
                                        tint = MangaPrimary
                                    )
                                }
                            }
                        }
                    }

                    PrivacyNoticeBanner(
                        text = "Teks OCR dikirim ke server pihak ketiga (${settings.translationProvider.labelId}) saat menerjemahkan."
                    )

                    if (settings.translationProvider == TranslationProvider.ENRAI) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MangaSurfaceVariant.copy(alpha = 0.55f))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Konfigurasi Enrai",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Endpoint tetap: ${AppSettings.ENRAI_BASE_URL} • Gambar halaman tidak pernah dikirim ke Enrai.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OutlinedTextField(
                                value = enraiKeyDraft,
                                onValueChange = { enraiKeyDraft = it },
                                label = { Text("Enrai API Key") },
                                placeholder = { Text("Bearer token...") },
                                singleLine = true,
                                visualTransformation = if (showEnraiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(
                                        onClick = { showEnraiKey = !showEnraiKey },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = if (showEnraiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = if (showEnraiKey) "Sembunyikan API Key Enrai" else "Tampilkan API Key Enrai"
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_enrai_api_key_input")
                            )

                            Button(
                                onClick = { onSaveEnraiApiKey(enraiKeyDraft) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_save_enrai_key_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Simpan API Key Enrai")
                            }

                            OutlinedTextField(
                                value = enraiModelDraft,
                                onValueChange = { enraiModelDraft = it },
                                label = { Text("Nama Model Enrai") },
                                placeholder = { Text(AppSettings.DEFAULT_ENRAI_MODEL) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_enrai_model_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { onSaveEnraiModel(enraiModelDraft) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("settings_save_enrai_model_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Simpan Model", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                FilledTonalButton(
                                    onClick = { onFetchEnraiModels(enraiKeyDraft) },
                                    enabled = !isFetchingEnraiModels,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("settings_fetch_enrai_models_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    if (isFetchingEnraiModels) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text("Ambil daftar model", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }

                            if (settings.enraiCachedModels.isNotEmpty()) {
                                Text(
                                    text = "Model tersedia (${settings.enraiCachedModels.size}) — ketuk untuk memilih:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    settings.enraiCachedModels.forEach { modelName ->
                                        SettingsChip(
                                            label = modelName,
                                            selected = enraiModelDraft.trim() == modelName,
                                            onClick = {
                                                enraiModelDraft = modelName
                                                onSaveEnraiModel(modelName)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Translation Language, Tone, Reading Order, Context Image & Delay
            item {
                SettingsGroupCard(
                    icon = Icons.Filled.Translate,
                    title = "Pengaturan Terjemahan AI",
                    subtitle = "Bahasa, gaya bahasa, arah baca, konteks gambar, dan jeda antar halaman."
                ) {
                    Text(
                        text = "Bahasa Sumber",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SourceLanguage.entries.forEach { lang ->
                            SettingsChip(
                                label = lang.labelId,
                                selected = lang == settings.sourceLanguage,
                                onClick = { onSelectSourceLanguage(lang) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = targetLangDraft,
                        onValueChange = { targetLangDraft = it },
                        label = { Text("Bahasa Target") },
                        placeholder = { Text(AppSettings.DEFAULT_TARGET_LANGUAGE) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_target_language_input")
                    )
                    FilledTonalButton(
                        onClick = { onSaveTargetLanguage(targetLangDraft) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Simpan Bahasa Target")
                    }

                    Text(
                        text = "Gaya Bahasa (Tone)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TranslationTone.entries.forEach { tone ->
                            val selected = tone == settings.translationTone
                            Box(modifier = Modifier.weight(1f)) {
                                SettingsChip(
                                    label = tone.labelId,
                                    selected = selected,
                                    fillWidth = true,
                                    onClick = { onSelectTranslationTone(tone) }
                                )
                            }
                        }
                    }

                    Text(
                        text = "Urutan Baca",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReadingOrder.entries.forEach { order ->
                            val selected = order == settings.readingOrder
                            SettingsChip(
                                label = order.labelId,
                                selected = selected,
                                fillWidth = true,
                                onClick = { onSelectReadingOrder(order) }
                            )
                        }
                    }

                    // Send page image toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MangaSurfaceVariant)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Kirim gambar halaman untuk konteks",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (settings.translationProvider == TranslationProvider.GEMINI) {
                                    "Aktif jika file gambar asli masih ada; membantu Gemini membaca ekspresi & konteks."
                                } else {
                                    "Nonaktif otomatis saat memakai Enrai (hanya teks OCR yang dikirim)."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.sendImageForTranslation && settings.translationProvider == TranslationProvider.GEMINI,
                            enabled = settings.translationProvider == TranslationProvider.GEMINI,
                            onCheckedChange = onToggleSendImageForTranslation,
                            modifier = Modifier.testTag("settings_send_image_switch")
                        )
                    }

                    // Delay between requests
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Jeda Antar Permintaan: ${delayDraft} detik",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (settings.translationProvider == TranslationProvider.ENRAI) {
                            Text(
                                text = "Enrai memberlakukan jeda minimal 4 detik (maks 15 permintaan/menit).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MangaWarning
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    val next = (delayDraft - 1).coerceAtLeast(0)
                                    delayDraft = next
                                    onSaveTranslationDelaySeconds(next)
                                },
                                modifier = Modifier.size(48.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Filled.Remove, contentDescription = "Kurangi jeda")
                            }

                            FlowRow(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(0, 2, 4, 8, 12).forEach { sec ->
                                    SettingsChip(
                                        label = "${sec}d",
                                        selected = delayDraft == sec,
                                        onClick = {
                                            delayDraft = sec
                                            onSaveTranslationDelaySeconds(sec)
                                        }
                                    )
                                }
                            }

                            FilledTonalButton(
                                onClick = {
                                    val next = (delayDraft + 1).coerceAtMost(60)
                                    delayDraft = next
                                    onSaveTranslationDelaySeconds(next)
                                },
                                modifier = Modifier.size(48.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Tambah jeda")
                            }
                        }
                    }
                }
            }

            // 5. Default Cleaning Mode
            item {
                SettingsGroupCard(
                    icon = Icons.Filled.Tune,
                    title = "Mode Pembersihan Default",
                    subtitle = "Mode awal yang dipilih saat membuka layar Bersihkan."
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CleanMode.entries.forEach { mode ->
                            val selected = mode == settings.defaultMode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) MangaPrimaryContainer else MangaSurfaceVariant)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .pressScaleClickable { onSelectDefaultMode(mode) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.titleId,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = mode.shortDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Terpilih",
                                        tint = MangaPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Max Image Size
            item {
                SettingsGroupCard(
                    icon = Icons.Filled.PhotoSizeSelectLarge,
                    title = "Ukuran Maksimal Gambar",
                    subtitle = "Sisi terpanjang gambar di-downscale sebelum diproses & disimpan sebagai PNG agar hemat RAM."
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        sizeOptions.forEach { sizePx ->
                            val selected = settings.maxImageSize == sizePx
                            Surface(
                                color = if (selected) MangaPrimaryContainer else MangaSurfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .pressScaleClickable { onSelectMaxImageSize(sizePx) }
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${sizePx}px",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7. Pipeline info card
            item {
                SettingsGroupCard(
                    icon = Icons.Filled.Info,
                    title = "Cara Kerja Pipeline",
                    subtitle = "Diproses berurutan satu halaman per waktu untuk menjaga kestabilan memori."
                ) {
                    Text(
                        text = "1. ML Kit mendeteksi blok teks Jepang, Mandarin, Korea, dan Latin secara lokal.\n" +
                            "2. Blok diklasifikasikan otomatis: di dalam balon terang diisi warna latar balon secara instan.\n" +
                            "3. Teks luar balon (jika mode aktif) di-crop dan dikirim ke Gemini REST API untuk inpainting.\n" +
                            "4. Terjemahan AI menggunakan teks OCR terurut dan glosarium untuk mengisi kotak teks siap edit & baca.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PrivacyNoticeBanner(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MangaSurfaceVariant.copy(alpha = 0.7f))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.PrivacyTip,
            contentDescription = null,
            tint = MangaWarning,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsChip(
    label: String,
    selected: Boolean,
    fillWidth: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) MangaPrimaryContainer else MangaSurfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = (if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MangaPrimary else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(10.dp)
            )
            .pressScaleClickable { onClick() }
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MangaPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsGroupCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MangaSurface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MangaPrimary,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        content()
    }
}
