package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.example.ui.components.SectionHeader
import com.example.ui.components.pressScaleClickable
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaPrimaryContainer
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSaveApiKey: (String) -> Unit,
    onSaveGeminiModel: (String) -> Unit,
    onSelectDefaultMode: (CleanMode) -> Unit,
    onSelectMaxImageSize: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var apiKeyDraft by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var modelDraft by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }

    LaunchedEffect(settings.apiKey) { apiKeyDraft = settings.apiKey }
    LaunchedEffect(settings.geminiModel) { modelDraft = settings.geminiModel }

    val modelPresets = remember {
        listOf("gemini-2.5-flash-image", "gemini-2.0-flash-exp-image-generation")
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
                        text = "Konfigurasi AI REST & kualitas pemrosesan lokal",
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
                    subtitle = "Digunakan untuk inpainting teks di luar balon melalui Gemini REST API."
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        modelPresets.forEach { preset ->
                            val selected = modelDraft.trim() == preset
                            Surface(
                                color = if (selected) MangaPrimaryContainer else MangaSurfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .pressScaleClickable {
                                        modelDraft = preset
                                        onSaveGeminiModel(preset)
                                    }
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = preset,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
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

            // 3. Default Cleaning Mode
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

            // 4. Max Image Size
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

            // 5. Pipeline info card
            item {
                SettingsGroupCard(
                    icon = Icons.Filled.Info,
                    title = "Cara Kerja Pipeline",
                    subtitle = "Diproses berurutan satu halaman per waktu untuk menjaga kestabilan memori."
                ) {
                    Text(
                        text = "1. ML Kit mendeteksi blok teks Jepang, Mandarin, Korea, dan Latin secara lokal.\n" +
                            "2. Blok diklasifikasikan otomatis: di dalam balon terang diisi warna latar balon secara instan.\n" +
                            "3. Teks luar balon (jika mode aktif) di-crop dan dikirim ke Gemini REST API untuk inpainting, lalu digabung kembali ke PNG.",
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
