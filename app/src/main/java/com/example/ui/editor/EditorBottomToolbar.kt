package com.example.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.TextAlignOption
import com.example.data.model.TextLayer
import com.example.ui.components.pressScaleClickable
import com.example.ui.theme.MangaError
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaPrimaryContainer
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant
import com.example.ui.theme.MangaWarning
import kotlin.math.roundToInt

private enum class EditorToolTab(val label: String, val icon: ImageVector) {
    FONT("Font", Icons.Filled.FontDownload),
    SIZE("Ukuran", Icons.Filled.FormatSize),
    COLOR("Warna", Icons.Filled.Palette),
    OUTLINE("Outline", Icons.Filled.BorderColor),
    STYLE("Gaya", Icons.Filled.Tune)
}

private val TEXT_COLORS = listOf(
    0xFF111111.toInt(),
    0xFFFFFFFF.toInt(),
    0xFF334155.toInt(),
    0xFFEF4444.toInt(),
    0xFF3B82F6.toInt(),
    0xFFF59E0B.toInt(),
    0xFF10B981.toInt(),
    0xFFEC4899.toInt()
)

private val OUTLINE_COLORS = listOf(
    0x00000000,
    0xFFFFFFFF.toInt(),
    0xFF111111.toInt(),
    0xFFFDE047.toInt(),
    0xFF7C9CFF.toInt(),
    0xFFEF4444.toInt()
)

@Composable
fun EditorBottomToolbar(
    selectedLayer: TextLayer?,
    fonts: List<EditorFontOption>,
    googleFontNotice: String?,
    onEditTextClick: () -> Unit,
    onAutoFitClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onOpenFontPicker: () -> Unit,
    onImportFontClick: () -> Unit,
    onSelectFont: (EditorFontOption) -> Unit,
    onChangeFontSize: (Float) -> Unit,
    onChangeLineSpacing: (Float) -> Unit,
    onChangeColor: (Int) -> Unit,
    onChangeStrokeColor: (Int) -> Unit,
    onChangeStrokeWidth: (Float) -> Unit,
    onChangeAlign: (TextAlignOption) -> Unit,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onResetRotation: () -> Unit,
    onAddBoxClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(EditorToolTab.FONT) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MangaSurface)
            .border(1.dp, MaterialTheme.colorScheme.outline)
            .padding(top = 8.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (selectedLayer == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Ketuk blok OCR atau kotak teks untuk mengedit, atau tambah kotak baru.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(10.dp))
                FilledTonalButton(
                    onClick = onAddBoxClick,
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tambah")
                }
            }
            return@Column
        }

        // Quick Action Row for Selected Box
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                QuickActionChip(
                    icon = Icons.Filled.Edit,
                    label = "Ubah Teks",
                    tint = MangaPrimary,
                    onClick = onEditTextClick,
                    testTag = "editor_quick_edit_text"
                )
            }
            item {
                QuickActionChip(
                    icon = Icons.Filled.AutoAwesome,
                    label = "Auto-fit",
                    tint = MangaPrimary,
                    onClick = onAutoFitClick,
                    testTag = "editor_autofit_button"
                )
            }
            item {
                QuickActionChip(
                    icon = Icons.Filled.ContentCopy,
                    label = "Duplikat",
                    tint = MaterialTheme.colorScheme.onSurface,
                    onClick = onDuplicateClick,
                    testTag = "editor_duplicate_button"
                )
            }
            item {
                QuickActionChip(
                    icon = Icons.Filled.DeleteOutline,
                    label = "Hapus",
                    tint = MangaError,
                    onClick = onDeleteClick,
                    testTag = "editor_delete_button"
                )
            }
        }

        // Active Tool Detail Panel
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
        ) {
            when (activeTab) {
                EditorToolTab.FONT -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!googleFontNotice.isNullOrBlank()) {
                            Text(
                                text = googleFontNotice,
                                style = MaterialTheme.typography.labelSmall,
                                color = MangaWarning,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item {
                                Surface(
                                    color = MangaPrimaryContainer,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .pressScaleClickable(onClick = onImportFontClick)
                                        .testTag("editor_import_font_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = null,
                                            tint = MangaPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Impor Font",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MangaPrimary
                                        )
                                    }
                                }
                            }
                            items(fonts, key = { it.key }) { option ->
                                val selected = option.key == selectedLayer.fontKey
                                Surface(
                                    color = if (selected) MangaPrimaryContainer else MangaSurfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) MangaPrimary else MaterialTheme.colorScheme.outline,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .pressScaleClickable { onSelectFont(option) }
                                ) {
                                    Text(
                                        text = option.displayName,
                                        fontFamily = option.composeFontFamily,
                                        fontSize = 15.sp,
                                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                            item {
                                Surface(
                                    color = MangaSurfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .pressScaleClickable(onClick = onOpenFontPicker)
                                ) {
                                    Text(
                                        text = "Semua Font...",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                EditorToolTab.SIZE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Ukuran Font: ${selectedLayer.fontSize.roundToInt()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Spasi Baris: ${"%.2f".format(selectedLayer.lineSpacing)}x",
                                style = MaterialTheme.typography.labelSmall,
                                color = MangaPrimary
                            )
                        }
                        Slider(
                            value = selectedLayer.fontSize.coerceIn(8f, 72f),
                            onValueChange = onChangeFontSize,
                            valueRange = 8f..72f,
                            modifier = Modifier.height(32.dp)
                        )
                        Slider(
                            value = selectedLayer.lineSpacing.coerceIn(0.8f, 2.2f),
                            onValueChange = onChangeLineSpacing,
                            valueRange = 0.8f..2.2f,
                            modifier = Modifier.height(32.dp)
                        )
                    }
                }

                EditorToolTab.COLOR -> {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(TEXT_COLORS) { argb ->
                            val selected = selectedLayer.colorArgb == argb
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .pressScaleClickable { onChangeColor(argb) }
                            )
                        }
                    }
                }

                EditorToolTab.OUTLINE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            items(OUTLINE_COLORS) { argb ->
                                val selected = selectedLayer.strokeColorArgb == argb
                                val isTransparent = ((argb ushr 24) and 0xFF) == 0
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(if (isTransparent) MangaSurfaceVariant else Color(argb))
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MangaPrimary else MaterialTheme.colorScheme.outline,
                                            shape = CircleShape
                                        )
                                        .pressScaleClickable { onChangeStrokeColor(argb) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isTransparent) {
                                        Text(
                                            text = "0",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Tebal: ${selectedLayer.strokeWidth.roundToInt()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = selectedLayer.strokeWidth.coerceIn(0f, 14f),
                                onValueChange = onChangeStrokeWidth,
                                valueRange = 0f..14f,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                            )
                        }
                    }
                }

                EditorToolTab.STYLE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StyleToggleIconButton(
                                icon = Icons.AutoMirrored.Filled.FormatAlignLeft,
                                contentDescription = "Rata Kiri",
                                selected = selectedLayer.align == TextAlignOption.LEFT,
                                onClick = { onChangeAlign(TextAlignOption.LEFT) }
                            )
                            StyleToggleIconButton(
                                icon = Icons.Filled.FormatAlignCenter,
                                contentDescription = "Rata Tengah",
                                selected = selectedLayer.align == TextAlignOption.CENTER,
                                onClick = { onChangeAlign(TextAlignOption.CENTER) }
                            )
                            StyleToggleIconButton(
                                icon = Icons.AutoMirrored.Filled.FormatAlignRight,
                                contentDescription = "Rata Kanan",
                                selected = selectedLayer.align == TextAlignOption.RIGHT,
                                onClick = { onChangeAlign(TextAlignOption.RIGHT) }
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StyleToggleIconButton(
                                icon = Icons.Filled.FormatBold,
                                contentDescription = "Tebal",
                                selected = selectedLayer.bold,
                                onClick = onToggleBold
                            )
                            StyleToggleIconButton(
                                icon = Icons.Filled.FormatItalic,
                                contentDescription = "Miring",
                                selected = selectedLayer.italic,
                                onClick = onToggleItalic
                            )
                            StyleToggleIconButton(
                                icon = Icons.Filled.RotateLeft,
                                contentDescription = "Reset Rotasi",
                                selected = false,
                                onClick = onResetRotation
                            )
                        }
                    }
                }
            }
        }

        // Tool Tab Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            EditorToolTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Column(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) MangaPrimaryContainer else Color.Transparent)
                        .pressScaleClickable { activeTab = tab }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) MangaPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MangaPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickActionChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = MangaSurfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .pressScaleClickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
        }
    }
}

@Composable
private fun StyleToggleIconButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MangaPrimaryContainer else MangaSurfaceVariant)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (selected) MangaPrimary else MaterialTheme.colorScheme.onSurface
        )
    }
}
