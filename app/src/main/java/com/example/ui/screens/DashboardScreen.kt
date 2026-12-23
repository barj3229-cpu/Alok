package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.VaultFileEntity
import com.example.data.local.VaultMediaType
import com.example.ui.components.DecryptedThumbnailImage
import com.example.ui.components.GlassCard
import com.example.ui.components.SecurityBadge
import com.example.ui.components.SyncStatusBadge
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.SecureEmerald
import com.example.ui.theme.VaultBgElevated
import com.example.ui.theme.VaultBorderSubtle
import com.example.ui.theme.WarningAmber
import com.example.ui.util.FormattingUtils
import com.example.ui.viewmodel.VaultDashboardStats

@Composable
fun DashboardScreen(
    displayName: String,
    isDecoyMode: Boolean,
    isHardwareBacked: Boolean,
    stats: VaultDashboardStats,
    recentFiles: List<VaultFileEntity>,
    lastSyncMs: Long,
    loadThumbnail: suspend (VaultFileEntity) -> android.graphics.Bitmap?,
    onAddPhotos: () -> Unit,
    onAddVideos: () -> Unit,
    onAddDocuments: () -> Unit,
    onCreateFolder: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenFolders: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenFile: (VaultFileEntity) -> Unit,
    onSyncNow: () -> Unit,
    onLockNow: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header Welcome + Profile / Lock Controls
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isDecoyMode) "Workspace" else "Welcome back,",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (isDecoyMode) "Personal Notes" else displayName.ifBlank { "Vault Owner" },
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onSyncNow, modifier = Modifier.testTag("dashboard_sync_btn")) {
                        Icon(Icons.Default.Sync, contentDescription = "Sync now", tint = NeonBlue)
                    }
                    IconButton(onClick = onLockNow, modifier = Modifier.testTag("dashboard_lock_btn")) {
                        Icon(Icons.Default.Lock, contentDescription = "Lock vault", tint = MaterialTheme.colorScheme.primary)
                    }
                    Surface(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenProfile)
                            .testTag("dashboard_profile_btn"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = (displayName.firstOrNull()?.uppercaseChar() ?: 'V').toString(),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        // Hero Banner Card with Encryption & Storage Telemetry
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_dashboard_banner_1798026790360),
                        contentDescription = null,
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color(0xEE080910), Color(0xAA0D1020), Color(0x660D1020))
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            SecurityBadge(
                                label = if (isHardwareBacked) "HARDWARE KEYSTORE" else "AES-256-GCM ACTIVE",
                                accent = if (isDecoyMode) WarningAmber else SecureEmerald
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = FormattingUtils.formatBytes(stats.localEncryptedBytes),
                                style = MaterialTheme.typography.displaySmall,
                                color = Color.White
                            )
                            Text(
                                text = "Encrypted local vault storage",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                MiniMetricDot(NeonBlue, "Cloud: ${FormattingUtils.formatBytes(stats.cloudSyncedBytes)}")
                                if (stats.pendingSyncCount > 0) {
                                    MiniMetricDot(WarningAmber, "${stats.pendingSyncCount} pending")
                                }
                            }
                            if (!isDecoyMode) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Last sync: ${FormattingUtils.formatDateTime(lastSyncMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Storage Sync Ring
                        val ratio = if (stats.localEncryptedBytes > 0L) {
                            (stats.cloudSyncedBytes.toFloat() / stats.localEncryptedBytes.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        Box(modifier = Modifier.size(80.dp), contentAlignment = Alignment.Center) {
                            val ringTrack = Color.White.copy(alpha = 0.14f)
                            val ringColor = if (isDecoyMode) WarningAmber else NeonBlue
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawArc(
                                    color = ringTrack,
                                    startAngle = -90f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
                                )
                                drawArc(
                                    color = ringColor,
                                    startAngle = -90f,
                                    sweepAngle = 360f * ratio,
                                    useCenter = false,
                                    style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                            Text(
                                text = "${(ratio * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        // Category Counts Strip
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCounterCard("Photos", stats.photoCount, Icons.Default.PhotoLibrary, ElectricPurple, Modifier.weight(1f))
                StatCounterCard("Videos", stats.videoCount, Icons.Default.VideoLibrary, NeonBlue, Modifier.weight(1f))
                StatCounterCard("Files", stats.documentCount, Icons.Default.Description, SecureEmerald, Modifier.weight(1f))
            }
        }

        // 5 Quick Action Buttons
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Quick Actions", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onOpenFolders, modifier = Modifier.testTag("dashboard_folders_btn")) {
                        Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Folders")
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile("Add Photos", Icons.Default.AddPhotoAlternate, ElectricPurple, "qa_add_photos", Modifier.weight(1f), onAddPhotos)
                    QuickActionTile("Add Videos", Icons.Default.VideoCall, NeonBlue, "qa_add_videos", Modifier.weight(1f), onAddVideos)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile("Add Docs", Icons.Default.UploadFile, SecureEmerald, "qa_add_docs", Modifier.weight(1f), onAddDocuments)
                    QuickActionTile("New Folder", Icons.Default.CreateNewFolder, WarningAmber, "qa_create_folder", Modifier.weight(1f), onCreateFolder)
                    QuickActionTile("Backup", Icons.Default.Backup, ElectricPurple, "qa_secure_backup", Modifier.weight(1f), onOpenBackup)
                }
            }
        }

        // Sync Notice for large files needing Firebase Cloud Storage
        if (!isDecoyMode && stats.storageRequiredCount > 0) {
            item {
                GlassCard(
                    borderColor = WarningAmber.copy(alpha = 0.45f),
                    onClick = onOpenBackup
                ) {
                    Text(
                        text = "${stats.storageRequiredCount} large encrypted file(s) stored locally",
                        style = MaterialTheme.typography.titleSmall,
                        color = WarningAmber
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Files over 650 KB require Firebase Cloud Storage to upload encrypted binaries. Tap Backup to view setup details.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Recently Added Encrypted Files
        item {
            Text("Recently Locked", style = MaterialTheme.typography.titleLarge)
        }
        if (recentFiles.isEmpty()) {
            item {
                GlassCard(borderColor = VaultBorderSubtle) {
                    Text(
                        "No encrypted items yet. Tap Add Photos, Add Videos, or Add Docs to lock your first file privately on-device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recentFiles.take(10), key = { it.id }) { file ->
                        val fallbackIcon = when (file.mediaType) {
                            VaultMediaType.PHOTO.name -> Icons.Default.PhotoLibrary
                            VaultMediaType.VIDEO.name -> Icons.Default.VideoLibrary
                            else -> Icons.Default.Description
                        }
                        GlassCard(
                            modifier = Modifier.width(154.dp),
                            contentPadding = PaddingValues(10.dp),
                            onClick = { onOpenFile(file) }
                        ) {
                            DecryptedThumbnailImage(
                                entity = file,
                                loadThumbnail = loadThumbnail,
                                fallbackIcon = fallbackIcon,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(92.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(FormattingUtils.formatBytes(file.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            SyncStatusBadge(file.syncStatus)
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun StatCounterCard(
    label: String,
    count: Int,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        contentPadding = PaddingValues(12.dp),
        borderColor = accent.copy(alpha = 0.25f)
    ) {
        Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(8.dp))
        Text(count.toString(), style = MaterialTheme.typography.headlineMedium, color = Color.White)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(82.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(18.dp),
        color = VaultBgElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MiniMetricDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}
