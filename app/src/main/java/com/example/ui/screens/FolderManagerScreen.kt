package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.example.data.local.FolderCategory
import com.example.data.local.VaultFileEntity
import com.example.data.local.VaultFolderEntity
import com.example.ui.components.CreateFolderDialog
import com.example.ui.components.GlassCard
import com.example.ui.components.RenameDialog
import com.example.ui.components.SmallIconAction
import com.example.ui.components.VaultEmptyState
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.ThreatRed

@Composable
fun FolderManagerScreen(
    folders: List<VaultFolderEntity>,
    allFiles: List<VaultFileEntity>,
    onBack: () -> Unit,
    onCreateFolder: (String, FolderCategory, String) -> Unit,
    onRenameFolder: (VaultFolderEntity, String) -> Unit,
    onDeleteFolder: (VaultFolderEntity) -> Unit
) {
    BackHandler(onBack = onBack)
    var showCreate by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<VaultFolderEntity?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Vault Folders", style = MaterialTheme.typography.headlineMedium)
            }
            IconButton(onClick = { showCreate = true }) {
                Icon(Icons.Default.CreateNewFolder, contentDescription = "Create folder", tint = MaterialTheme.colorScheme.primary)
            }
        }

        if (folders.isEmpty()) {
            VaultEmptyState(
                title = "Organize Your Vault",
                subtitle = "Create encrypted folders for passports, receipts, private albums, or work files. Works offline and syncs automatically.",
                actionLabel = "Create Folder",
                onAction = { showCreate = true }
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(folders, key = { it.id }) { folder ->
                    val count = allFiles.count { it.folderId == folder.id }
                    val accent = runCatching { Color(folder.colorHex.toColorInt()) }.getOrDefault(ElectricPurple)
                    GlassCard(contentPadding = PaddingValues(14.dp), borderColor = accent.copy(alpha = 0.3f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(folder.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${folder.category} • $count item(s)" + if (folder.syncedToCloud) " • Synced" else " • Local",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SmallIconAction(Icons.Default.Edit, "Rename folder", onClick = { renameTarget = folder })
                            SmallIconAction(Icons.Default.Delete, "Delete folder", tint = ThreatRed, onClick = { onDeleteFolder(folder) })
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateFolderDialog(
            onCreate = { name, cat, hex -> onCreateFolder(name, cat, hex); showCreate = false },
            onDismiss = { showCreate = false }
        )
    }
    renameTarget?.let { folder ->
        RenameDialog(
            currentName = folder.name,
            title = "Rename Folder",
            onConfirm = { name -> onRenameFolder(folder, name); renameTarget = null },
            onDismiss = { renameTarget = null }
        )
    }
}
