package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.example.data.local.SortOption
import com.example.data.local.VaultFileEntity
import com.example.data.local.VaultFolderEntity
import com.example.ui.components.GlassCard
import com.example.ui.components.MoveToFolderDialog
import com.example.ui.components.SyncStatusBadge
import com.example.ui.components.VaultEmptyState
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.SecureEmerald
import com.example.ui.theme.ThreatRed
import com.example.ui.theme.VaultBorderSubtle
import com.example.ui.theme.WarningAmber
import com.example.ui.util.FormattingUtils

@Composable
fun DocumentManagerScreen(
    documents: List<VaultFileEntity>,
    folders: List<VaultFolderEntity>,
    onImportDocuments: () -> Unit,
    onOpenFolders: () -> Unit,
    onOpenDocument: (VaultFileEntity) -> Unit,
    onMoveSelected: (List<VaultFileEntity>, String?) -> Unit,
    onDeleteSelected: (List<VaultFileEntity>) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var sortOption by remember { mutableStateOf(SortOption.NEWEST) }
    var sortOpen by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var showMoveDialog by remember { mutableStateOf(false) }

    val displayed = remember(documents, search, selectedFolderId, sortOption) {
        val f = documents.filter {
            (selectedFolderId == null || it.folderId == selectedFolderId) &&
                (search.isBlank() || it.name.contains(search.trim(), ignoreCase = true))
        }
        when (sortOption) {
            SortOption.NEWEST -> f.sortedByDescending { it.createdAtMs }
            SortOption.OLDEST -> f.sortedBy { it.createdAtMs }
            SortOption.NAME_ASC -> f.sortedBy { it.name.lowercase() }
            SortOption.SIZE_DESC -> f.sortedByDescending { it.sizeBytes }
        }
    }

    val selecting = selectedIds.isNotEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selecting) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selectedIds = emptySet() }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear selection")
                    }
                    Text("${selectedIds.size} selected", style = MaterialTheme.typography.titleLarge)
                }
                Row {
                    IconButton(onClick = { showMoveDialog = true }) {
                        Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Move selected")
                    }
                    IconButton(onClick = {
                        onDeleteSelected(documents.filter { it.id in selectedIds })
                        selectedIds = emptySet()
                    }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete selected", tint = ThreatRed)
                    }
                }
            } else {
                Column {
                    Text("Private Files", style = MaterialTheme.typography.headlineLarge)
                    Text("${documents.size} encrypted document(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row {
                    IconButton(onClick = onOpenFolders, modifier = Modifier.testTag("docs_folders_btn")) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = "Manage folders", tint = WarningAmber)
                    }
                    Box {
                        IconButton(onClick = { sortOpen = true }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort files")
                        }
                        DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                            SortOption.entries.forEach { opt ->
                                DropdownMenuItem(text = { Text(opt.label) }, onClick = { sortOption = opt; sortOpen = false })
                            }
                        }
                    }
                    IconButton(onClick = onImportDocuments, modifier = Modifier.testTag("docs_import_btn")) {
                        Icon(Icons.Default.UploadFile, contentDescription = "Import documents", tint = SecureEmerald)
                    }
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search PDFs, Docs, Audio, ZIP...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        if (folders.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedFolderId == null,
                        onClick = { selectedFolderId = null },
                        label = { Text("All Files") }
                    )
                }
                items(folders, key = { it.id }) { folder ->
                    FilterChip(
                        selected = selectedFolderId == folder.id,
                        onClick = { selectedFolderId = folder.id },
                        leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(folder.name, maxLines = 1) }
                    )
                }
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }

        if (displayed.isEmpty()) {
            VaultEmptyState(
                title = "No Encrypted Documents",
                subtitle = "Import PDFs, Word, Excel, text, audio, or ZIP archives using the Storage Access Framework.",
                actionLabel = "Add Documents",
                onAction = onImportDocuments
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(displayed, key = { it.id }) { doc ->
                    val isSelected = doc.id in selectedIds
                    val (icon, tint) = iconForMime(doc.mimeType, doc.name)
                    GlassCard(
                        borderColor = if (isSelected) MaterialTheme.colorScheme.primary else VaultBorderSubtle,
                        contentPadding = PaddingValues(14.dp),
                        onClick = {
                            if (selecting) {
                                selectedIds = if (isSelected) selectedIds - doc.id else selectedIds + doc.id
                            } else onOpenDocument(doc)
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(tint.copy(alpha = 0.14f))
                                    .clickable {
                                        selectedIds = if (isSelected) selectedIds - doc.id else selectedIds + doc.id
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isSelected) Icons.Default.CheckCircle else icon,
                                    contentDescription = doc.mimeType,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else tint,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "${FormattingUtils.formatBytes(doc.sizeBytes)} • ${FormattingUtils.formatShortDate(doc.createdAtMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SyncStatusBadge(doc.syncStatus)
                        }
                    }
                }
            }
        }
    }

    if (showMoveDialog) {
        MoveToFolderDialog(
            folders = folders,
            onSelectFolder = { fid ->
                onMoveSelected(documents.filter { it.id in selectedIds }, fid)
                selectedIds = emptySet()
                showMoveDialog = false
            },
            onDismiss = { showMoveDialog = false }
        )
    }
}

private fun iconForMime(mime: String, name: String): Pair<ImageVector, Color> {
    val lower = name.lowercase()
    return when {
        mime.contains("pdf") || lower.endsWith(".pdf") -> Icons.Default.PictureAsPdf to ThreatRed
        mime.contains("word") || lower.endsWith(".doc") || lower.endsWith(".docx") -> Icons.Default.Description to NeonBlue
        mime.contains("sheet") || mime.contains("excel") || lower.endsWith(".xls") || lower.endsWith(".xlsx") -> Icons.Default.TableChart to SecureEmerald
        mime.startsWith("audio/") || lower.endsWith(".mp3") || lower.endsWith(".m4a") -> Icons.Default.AudioFile to ElectricPurple
        mime.contains("zip") || lower.endsWith(".zip") || lower.endsWith(".7z") -> Icons.Default.FolderZip to WarningAmber
        else -> Icons.AutoMirrored.Filled.InsertDriveFile to NeonBlue
    }
}
