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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.SortOption
import com.example.data.local.VaultFileEntity
import com.example.data.local.VaultFolderEntity
import com.example.ui.components.DecryptedThumbnailImage
import com.example.ui.components.GlassCard
import com.example.ui.components.MoveToFolderDialog
import com.example.ui.components.RenameDialog
import com.example.ui.components.SmallIconAction
import com.example.ui.components.SyncStatusBadge
import com.example.ui.components.VaultEmptyState
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.ThreatRed
import com.example.ui.util.FormattingUtils

@Composable
fun VideoGalleryScreen(
    videos: List<VaultFileEntity>,
    folders: List<VaultFolderEntity>,
    loadThumbnail: suspend (VaultFileEntity) -> Bitmap?,
    onImportVideos: () -> Unit,
    onPlayVideo: (VaultFileEntity) -> Unit,
    onRenameVideo: (VaultFileEntity, String) -> Unit,
    onMoveVideo: (VaultFileEntity, String?) -> Unit,
    onDeleteVideo: (VaultFileEntity) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var sortOption by remember { mutableStateOf(SortOption.NEWEST) }
    var sortOpen by remember { mutableStateOf(false) }
    var activeRename by remember { mutableStateOf<VaultFileEntity?>(null) }
    var activeMove by remember { mutableStateOf<VaultFileEntity?>(null) }

    val displayed = remember(videos, search, sortOption) {
        val f = videos.filter { search.isBlank() || it.name.contains(search.trim(), ignoreCase = true) }
        when (sortOption) {
            SortOption.NEWEST -> f.sortedByDescending { it.createdAtMs }
            SortOption.OLDEST -> f.sortedBy { it.createdAtMs }
            SortOption.NAME_ASC -> f.sortedBy { it.name.lowercase() }
            SortOption.SIZE_DESC -> f.sortedByDescending { it.sizeBytes }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Video Locker", style = MaterialTheme.typography.headlineLarge)
                Text("${videos.size} encrypted video(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row {
                Box {
                    IconButton(onClick = { sortOpen = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort videos")
                    }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        SortOption.entries.forEach { opt ->
                            DropdownMenuItem(text = { Text(opt.label) }, onClick = { sortOption = opt; sortOpen = false })
                        }
                    }
                }
                IconButton(onClick = onImportVideos, modifier = Modifier.testTag("video_import_btn")) {
                    Icon(Icons.Default.VideoCall, contentDescription = "Import videos", tint = NeonBlue)
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search encrypted videos...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        Spacer(Modifier.height(10.dp))

        if (displayed.isEmpty()) {
            VaultEmptyState(
                title = "No Encrypted Videos",
                subtitle = "Import MP4 or MOV videos. VaultX streams decrypted playback in memory without ever writing plaintext video to disk.",
                actionLabel = "Add Videos",
                onAction = onImportVideos
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(displayed, key = { it.id }) { video ->
                    GlassCard(
                        contentPadding = PaddingValues(12.dp),
                        onClick = { onPlayVideo(video) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(78.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            ) {
                                DecryptedThumbnailImage(
                                    entity = video,
                                    loadThumbnail = loadThumbnail,
                                    fallbackIcon = Icons.Default.VideoLibrary,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .align(Alignment.Center)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.6f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.White)
                                }
                                if (video.durationMs > 0L) {
                                    Surface(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color.Black.copy(alpha = 0.78f)
                                    ) {
                                        Text(
                                            FormattingUtils.formatDuration(video.durationMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(video.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "${FormattingUtils.formatBytes(video.sizeBytes)} • ${FormattingUtils.formatShortDate(video.createdAtMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(6.dp))
                                SyncStatusBadge(video.syncStatus)
                            }
                            Column {
                                SmallIconAction(
                                    icon = Icons.AutoMirrored.Filled.DriveFileMove,
                                    contentDescription = "Move video",
                                    onClick = { activeMove = video }
                                )
                                SmallIconAction(
                                    icon = Icons.Default.Delete,
                                    contentDescription = "Delete video",
                                    tint = ThreatRed,
                                    onClick = { onDeleteVideo(video) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    activeRename?.let { target ->
        RenameDialog(
            currentName = target.name,
            title = "Rename Video",
            onConfirm = { newName -> onRenameVideo(target, newName); activeRename = null },
            onDismiss = { activeRename = null }
        )
    }

    activeMove?.let { target ->
        MoveToFolderDialog(
            folders = folders,
            onSelectFolder = { fid -> onMoveVideo(target, fid); activeMove = null },
            onDismiss = { activeMove = null }
        )
    }
}
