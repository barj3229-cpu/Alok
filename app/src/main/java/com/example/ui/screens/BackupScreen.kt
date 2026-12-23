package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.VaultFileEntity
import com.example.data.remote.CloudVaultBackup
import com.example.security.CryptoConstants
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.SecurityBadge
import com.example.ui.components.SmallIconAction
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.SecureEmerald
import com.example.ui.theme.ThreatRed
import com.example.ui.theme.WarningAmber
import com.example.ui.util.FormattingUtils

@Composable
fun BackupScreen(
    isDecoyMode: Boolean,
    files: List<VaultFileEntity>,
    cloudBackups: List<CloudVaultBackup>,
    onBack: () -> Unit,
    onCreateBackup: (String, List<VaultFileEntity>) -> Unit,
    onDeleteBackup: (String) -> Unit,
    onOpenRestore: () -> Unit
) {
    BackHandler(onBack = onBack)
    var label by remember { mutableStateOf("Vault Backup") }
    var selectedIds by remember { mutableStateOf(files.map { it.id }.toSet()) }

    val eligibleCount = files.count { it.encryptedSizeBytes <= CryptoConstants.MAX_FIRESTORE_BACKUP_BYTES }
    val largeCount = files.size - eligibleCount

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Encrypted Backup", style = MaterialTheme.typography.headlineMedium)
            }
            OutlinedButton(onClick = onOpenRestore, modifier = Modifier.padding(end = 8.dp)) {
                Icon(Icons.Default.CloudDownload, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Restore")
            }
        }

        if (isDecoyMode) {
            GlassCard(modifier = Modifier.padding(16.dp), borderColor = WarningAmber.copy(alpha = 0.45f)) {
                Text("Offline Decoy Workspace", style = MaterialTheme.typography.titleMedium, color = WarningAmber)
                Spacer(Modifier.height(4.dp))
                Text("Cloud backup is disabled inside Decoy Mode to avoid exposing decoy activity to your cloud account.", style = MaterialTheme.typography.bodySmall)
            }
            return@Column
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                GlassCard(borderColor = NeonBlue.copy(alpha = 0.35f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecurityBadge(label = "END-TO-END ENCRYPTED", accent = SecureEmerald)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Only AES-256-GCM ciphertext chunks are uploaded. Raw encryption keys and unencrypted files never leave your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (largeCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = WarningAmber)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "$largeCount file(s) exceed 650 KB. Enable Firebase Cloud Storage (see FIREBASE_SETUP.md) for large video/binary backups.",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarningAmber
                            )
                        }
                    }
                }
            }

            item {
                GlassCard {
                    OutlinedTextField(
                        value = label,
                        onValueChange = { if (it.length <= 100) label = it },
                        label = { Text("Backup label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Selected: ${selectedIds.size} of ${files.size}", style = MaterialTheme.typography.bodySmall)
                        Text("Eligible: $eligibleCount (≤650 KB)", style = MaterialTheme.typography.labelSmall, color = NeonBlue)
                    }
                    Spacer(Modifier.height(12.dp))
                    GradientPrimaryButton(
                        text = "Back Up Selected Files",
                        icon = Icons.Default.Backup,
                        enabled = selectedIds.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            onCreateBackup(label.trim(), files.filter { it.id in selectedIds })
                        }
                    )
                }
            }

            if (files.isNotEmpty()) {
                item { Text("Choose Files", style = MaterialTheme.typography.titleMedium) }
                items(files.take(25), key = { it.id }) { file ->
                    val checked = file.id in selectedIds
                    GlassCard(
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        onClick = {
                            selectedIds = if (checked) selectedIds - file.id else selectedIds + file.id
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selectedIds = if (it) selectedIds + file.id else selectedIds - file.id
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val tooLarge = file.encryptedSizeBytes > CryptoConstants.MAX_FIRESTORE_BACKUP_BYTES
                                Text(
                                    FormattingUtils.formatBytes(file.encryptedSizeBytes) +
                                        if (tooLarge) " • Needs Cloud Storage" else " • Ready",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (tooLarge) WarningAmber else SecureEmerald
                                )
                            }
                        }
                    }
                }
            }

            item { Text("Cloud Backup History", style = MaterialTheme.typography.titleLarge) }
            if (cloudBackups.isEmpty()) {
                item {
                    Text(
                        "No cloud backup manifests created yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(cloudBackups, key = { it.id }) { bk ->
                    GlassCard(contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bk.label, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text(
                                    "${bk.itemCount} item(s) • ${FormattingUtils.formatBytes(bk.totalBytes)} • ${bk.status}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    FormattingUtils.formatDateTime((bk.createdAt?.toDate()?.time) ?: 0L),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonBlue
                                )
                            }
                            SmallIconAction(
                                icon = Icons.Default.Delete,
                                contentDescription = "Delete backup",
                                tint = ThreatRed,
                                onClick = { onDeleteBackup(bk.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}
