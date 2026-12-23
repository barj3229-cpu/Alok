package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.SortOption
import com.example.data.local.VaultFileEntity
import com.example.data.local.VaultFolderEntity
import com.example.ui.components.DecryptedThumbnailImage
import com.example.ui.components.MoveToFolderDialog
import com.example.ui.components.SyncStatusBadge
import com.example.ui.components.VaultEmptyState
import com.example.ui.theme.ThreatRed
import com.example.ui.theme.VaultBgElevated
import com.example.ui.theme.VaultBorderSubtle

@Composable
fun PhotoGalleryScreen(
    photos: List<VaultFileEntity>,
    folders: List<VaultFolderEntity>,
    loadThumbnail: suspend (VaultFileEntity) -> Bitmap?,
    onImportPhotos: () -> Unit,
    onOpenPhoto: (VaultFileEntity) -> Unit,
    onMoveSelected: (List<VaultFileEntity>, String?) -> Unit,
    onDeleteSelected: (List<VaultFileEntity>) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var sortOption by remember { mutableStateOf(SortOption.NEWEST) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var showMoveDialog by remember { mutableStateOf(false) }

    val displayed = remember(photos, searchQuery, selectedFolderId, sortOption) {
        val f = photos.filter {
            (selectedFolderId == null || it.folderId == selectedFolderId) &&
                (searchQuery.isBlank() || it.name.contains(searchQuery.trim(), ignoreCase = true))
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
        // Header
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
                        val targets = photos.filter { it.id in selectedIds }
                        onDeleteSelected(targets)
                        selectedIds = emptySet()
                    }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete selected", tint = ThreatRed)
                    }
                }
            } else {
                Column {
                    Text("Photo Locker", style = MaterialTheme.typography.headlineLarge)
                    Text("${photos.size} encrypted photo(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row {
                    Box {
                        IconButton(onClick = { sortMenuOpen = true }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort photos")
                        }
                        DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                            SortOption.entries.forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text(opt.label) },
                                    onClick = { sortOption = opt; sortMenuOpen = false }
                                )
                            }
                        }
                    }
                    IconButton(onClick = onImportPhotos, modifier = Modifier.testTag("photo_import_btn")) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = "Import photos", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Search
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search encrypted photos...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("photo_search_input")
        )

        // Folder Chips
        if (folders.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedFolderId == null,
                        onClick = { selectedFolderId = null },
                        label = { Text("All Photos") }
                    )
                }
                items(folders, key = { it.id }) { folder ->
                    FilterChip(
                        selected = selectedFolderId == folder.id,
                        onClick = { selectedFolderId = folder.id },
                        label = { Text(folder.name, maxLines = 1) }
                    )
                }
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }

        if (displayed.isEmpty()) {
            VaultEmptyState(
                title = "No Encrypted Photos",
                subtitle = "Import JPG, PNG, or WEBP photos using the Android Photo Picker. Originals stay safely untouched in your gallery.",
                actionLabel = "Add Photos",
                onAction = onImportPhotos
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(displayed, key = { it.id }) { photo ->
                    val isSelected = photo.id in selectedIds
                    Surface(
                        modifier = Modifier
                            .aspectRatio(0.88f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                if (selecting) {
                                    selectedIds = if (isSelected) selectedIds - photo.id else selectedIds + photo.id
                                } else onOpenPhoto(photo)
                            },
                        shape = RoundedCornerShape(16.dp),
                        color = VaultBgElevated,
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else VaultBorderSubtle
                        )
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            DecryptedThumbnailImage(
                                entity = photo,
                                loadThumbnail = loadThumbnail,
                                fallbackIcon = Icons.Default.PhotoLibrary,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                                        )
                                    )
                                    .padding(8.dp)
                            ) {
                                Column {
                                    Text(photo.name, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(2.dp))
                                    SyncStatusBadge(photo.syncStatus)
                                }
                            }
                            if (isSelected) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(22.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                )
                            }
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
                val targets = photos.filter { it.id in selectedIds }
                onMoveSelected(targets, fid)
                selectedIds = emptySet()
                showMoveDialog = false
            },
            onDismiss = { showMoveDialog = false }
        )
    }
}
