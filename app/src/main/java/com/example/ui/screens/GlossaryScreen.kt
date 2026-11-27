package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.GlossaryEntry
import com.example.data.model.ProposedGlossaryTerm
import com.example.ui.components.EmptyStatePanel
import com.example.ui.theme.MangaBackground
import com.example.ui.theme.MangaError
import com.example.ui.theme.MangaPrimary
import com.example.ui.theme.MangaPrimaryContainer
import com.example.ui.theme.MangaSurface
import com.example.ui.theme.MangaSurfaceVariant

@Composable
fun GlossaryScreen(
    jobId: Long,
    entries: List<GlossaryEntry>,
    proposedTerms: List<ProposedGlossaryTerm>,
    isExtracting: Boolean,
    onAddTerm: (sourceTerm: String, targetTerm: String, note: String) -> Unit,
    onUpdateTerm: (GlossaryEntry) -> Unit,
    onDeleteTerm: (Long) -> Unit,
    onExtractTerms: () -> Unit,
    onConfirmProposal: (ProposedGlossaryTerm) -> Unit,
    onDismissProposal: (ProposedGlossaryTerm) -> Unit,
    onClearProposals: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var showAddDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<GlossaryEntry?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MangaBackground)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MangaSurface)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("glossary_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Kembali",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Column {
                    Text(
                        text = "Glosarium Istilah",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${entries.size} istilah tersimpan • Pekerjaan #$jobId",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            IconButton(
                onClick = { showAddDialog = true },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("glossary_add_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Tambah istilah",
                    tint = MangaPrimary
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Action header card
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MangaSurface)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Nama karakter, jurus, atau istilah penting akan selalu dijaga konsisten saat menerjemahkan dengan AI.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { showAddDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("glossary_add_primary_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Tambah Istilah")
                            }
                            FilledTonalButton(
                                onClick = onExtractTerms,
                                enabled = !isExtracting,
                                modifier = Modifier
                                    .weight(1.15f)
                                    .height(48.dp)
                                    .testTag("glossary_extract_auto_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (isExtracting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MangaPrimary
                                    )
                                } else {
                                    Icon(
                                        Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("Ekstrak nama otomatis")
                            }
                        }
                    }
                }

                // AI proposed glossary confirmation section
                if (proposedTerms.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Usulan Ekstraksi AI (${proposedTerms.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MangaPrimary
                            )
                            TextButton(
                                onClick = onClearProposals,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Tutup Semua")
                            }
                        }
                    }

                    items(proposedTerms, key = { "${it.sourceTerm}_${it.targetTerm}" }) { proposal ->
                        ProposedGlossaryCard(
                            proposal = proposal,
                            onConfirm = { onConfirmProposal(proposal) },
                            onDismiss = { onDismissProposal(proposal) }
                        )
                    }
                }

                // Saved entries list
                if (entries.isEmpty()) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        EmptyStatePanel(
                            icon = Icons.Filled.Book,
                            title = "Glosarium masih kosong",
                            subtitle = "Tambahkan nama tokoh/istilah manual atau tekan 'Ekstrak nama otomatis' dari halaman awal."
                        )
                    }
                } else {
                    items(entries, key = { it.id }) { entry ->
                        GlossaryEntryCard(
                            entry = entry,
                            onEdit = { editingEntry = entry },
                            onDelete = { onDeleteTerm(entry.id) }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        GlossaryTermDialog(
            title = "Tambah Istilah Glosarium",
            initialSource = "",
            initialTarget = "",
            initialNote = "",
            onDismiss = { showAddDialog = false },
            onConfirm = { source, target, note ->
                onAddTerm(source, target, note)
                showAddDialog = false
            }
        )
    }

    editingEntry?.let { entry ->
        GlossaryTermDialog(
            title = "Edit Istilah Glosarium",
            initialSource = entry.sourceTerm,
            initialTarget = entry.targetTerm,
            initialNote = entry.note,
            onDismiss = { editingEntry = null },
            onConfirm = { source, target, note ->
                onUpdateTerm(
                    entry.copy(
                        sourceTerm = source,
                        targetTerm = target,
                        note = note
                    )
                )
                editingEntry = null
            }
        )
    }
}

@Composable
private fun ProposedGlossaryCard(
    proposal: ProposedGlossaryTerm,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MangaPrimaryContainer.copy(alpha = 0.45f))
            .border(1.5.dp, MangaPrimary, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${proposal.sourceTerm}  →  ${proposal.targetTerm}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (proposal.note.isNotBlank()) {
                    Text(
                        text = proposal.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Surface(
                color = MangaPrimaryContainer,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = "Usulan AI",
                    style = MaterialTheme.typography.labelSmall,
                    color = MangaPrimary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Tolak")
            }
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Simpan ke Glosarium")
            }
        }
    }
}

@Composable
private fun GlossaryEntryCard(
    entry: GlossaryEntry,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MangaSurface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "${entry.sourceTerm}  →  ${entry.targetTerm}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (entry.note.isNotBlank()) {
                Text(
                    text = entry.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onEdit,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "Edit istilah",
                    tint = MangaPrimary
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Hapus istilah",
                    tint = MangaError
                )
            }
        }
    }
}

@Composable
private fun GlossaryTermDialog(
    title: String,
    initialSource: String,
    initialTarget: String,
    initialNote: String,
    onDismiss: () -> Unit,
    onConfirm: (source: String, target: String, note: String) -> Unit
) {
    var source by remember(initialSource) { mutableStateOf(initialSource) }
    var target by remember(initialTarget) { mutableStateOf(initialTarget) }
    var note by remember(initialNote) { mutableStateOf(initialNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MangaSurface,
        title = { Text(title, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = source,
                    onValueChange = { source = it },
                    label = { Text("Istilah Sumber (Asli)") },
                    placeholder = { Text("Mis. 先輩 / Sung Jin-Woo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text("Terjemahan Target") },
                    placeholder = { Text("Mis. Senpai / Sung Jin-Woo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Catatan (Opsional)") },
                    placeholder = { Text("Mis. Nama tokoh utama, panggil santai") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(source.trim(), target.trim(), note.trim()) },
                enabled = source.isNotBlank() && target.isNotBlank(),
                modifier = Modifier.height(48.dp)
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}
