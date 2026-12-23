package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.VaultPrefsState
import com.example.ui.components.GlassCard
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.SecureEmerald
import com.example.ui.theme.ThreatRed
import com.example.ui.theme.VaultBgSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.util.FormattingUtils
import com.example.ui.viewmodel.VaultDashboardStats

@Composable
fun AppSettingsScreen(
    prefs: VaultPrefsState,
    stats: VaultDashboardStats,
    isDecoyMode: Boolean,
    onOpenProfile: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenRestore: () -> Unit,
    onOpenFolders: () -> Unit,
    onSelectAccent: (AccentPreset) -> Unit,
    onLockNow: () -> Unit,
    onSignOut: () -> Unit
) {
    var infoDialogTitle by remember { mutableStateOf<String?>(null) }
    var infoDialogBody by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineLarge)
            Text(
                if (isDecoyMode) "Decoy workspace preferences" else "Security, backup, storage, and privacy controls",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
        }

        item {
            SettingsRow(Icons.Default.AccountCircle, ElectricPurple, "Profile & Account", "Manage session, identity & deletion", "settings_profile_row", onOpenProfile)
        }
        item {
            SettingsRow(Icons.Default.Security, SecureEmerald, "Security & Lock", "PIN, biometrics, auto-lock, recovery key, decoy", "settings_security_row", onOpenSecurity)
        }
        item {
            SettingsRow(Icons.Default.Folder, WarningAmber, "Folder Manager", "Create, rename, and organize encrypted folders", "settings_folders_row", onOpenFolders)
        }
        if (!isDecoyMode) {
            item {
                SettingsRow(Icons.Default.Backup, NeonBlue, "Cloud Backup", "Encrypted snapshots & storage info", "settings_backup_row", onOpenBackup)
            }
            item {
                SettingsRow(Icons.Default.CloudDownload, NeonBlue, "Restore & Recovery", "Restore cloud files & master key", "settings_restore_row", onOpenRestore)
            }
        }

        // Theme Accent Switcher
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text("Accent Theme", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccentPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = prefs.accentPreset == preset,
                            onClick = { onSelectAccent(preset) },
                            label = { Text(preset.label.split(" ").last(), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        // Storage Summary Card
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Storage, contentDescription = null, tint = NeonBlue)
                    Spacer(Modifier.width(10.dp))
                    Text("Storage Overview", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                Text("Local encrypted: ${FormattingUtils.formatBytes(stats.localEncryptedBytes)}", style = MaterialTheme.typography.bodySmall)
                Text("Cloud synced: ${FormattingUtils.formatBytes(stats.cloudSyncedBytes)}", style = MaterialTheme.typography.bodySmall, color = NeonBlue)
                Text("Pending queue: ${stats.pendingSyncCount} item(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Legal & Honest Security Documentation
        item {
            SettingsRow(Icons.Default.PrivacyTip, SecureEmerald, "Security Architecture & Limits", "Threat model, encryption & decoy notes", "settings_security_info") {
                infoDialogTitle = "Security Model & Limitations"
                infoDialogBody = "• Encryption: AES-256-GCM streaming chunks (64 KB) with per-file random 256-bit DEKs, unique nonce prefixes + chunk counters, and AAD integrity checks.\n\n" +
                    "• Keystore: Master keys are wrapped by Android Keystore (hardware TEE/StrongBox preferred when available).\n\n" +
                    "• PIN: Salted PBKDF2-HMAC-SHA256 (120,000 iterations) with exponential cooldown delays.\n\n" +
                    "• Limitations: VaultX cannot protect against rooted devices, compromised operating systems, physical hardware key extraction, or lost recovery keys."
            }
        }
        item {
            SettingsRow(Icons.Default.Description, MaterialTheme.colorScheme.onSurfaceVariant, "Privacy Policy & Terms", "Zero-tracking guarantee & data handling", "settings_privacy_row") {
                infoDialogTitle = "Privacy Policy"
                infoDialogBody = "VaultX requests zero broad storage permissions and relies strictly on Android Photo Picker and Storage Access Framework.\n\n" +
                    "Original gallery photos are never deleted automatically. Private media, thumbnails, and raw encryption keys are never sent to analytics services or uploaded unencrypted.\n\n" +
                    "Terms: You are responsible for keeping a copy of your Recovery Key. If both your device keys and recovery key are lost, encrypted files cannot be recovered."
            }
        }

        item {
            SettingsRow(Icons.Default.Lock, ElectricPurple, "Lock Vault Now", "Clear thumbnail cache and lock session", "settings_lock_now", onLockNow)
        }
        item {
            SettingsRow(Icons.AutoMirrored.Filled.Logout, ThreatRed, "Sign Out", "End current Google session cleanly", "settings_sign_out", onSignOut)
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    infoDialogTitle?.let { title ->
        AlertDialog(
            onDismissRequest = { infoDialogTitle = null },
            containerColor = VaultBgSecondary,
            title = { Text(title) },
            text = { Text(infoDialogBody, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
            confirmButton = { TextButton(onClick = { infoDialogTitle = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    GlassCard(
        contentPadding = PaddingValues(14.dp),
        onClick = onClick,
        modifier = Modifier.testTag(testTag)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
