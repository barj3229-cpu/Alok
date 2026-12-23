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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import android.content.ClipData
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.local.AutoLockTimeout
import com.example.data.local.VaultPrefsState
import com.example.security.BiometricAuthHelper
import com.example.ui.components.GlassCard
import com.example.ui.components.ReAuthPinDialog
import com.example.ui.components.SecurityBadge
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.SecureEmerald
import com.example.ui.theme.ThreatRed
import com.example.ui.theme.VaultBgSecondary
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.launch

@Composable
fun SecuritySettingsScreen(
    prefs: VaultPrefsState,
    isHardwareBacked: Boolean,
    onBack: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onChangeAutoLock: (AutoLockTimeout) -> Unit,
    onToggleFlagSecure: (Boolean) -> Unit,
    onOpenChangePin: () -> Unit,
    onOpenDecoyPinSetup: () -> Unit,
    onDisableDecoy: () -> Unit,
    verifyPinOnce: suspend (String) -> Boolean,
    onGenerateRecoveryKey: suspend () -> Result<String>
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val bioStatus = remember { BiometricAuthHelper.checkAvailability(context) }

    var showReAuthForRecovery by remember { mutableStateOf(false) }
    var generatedRecoveryKey by remember { mutableStateOf<String?>(null) }
    var recoveryError by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Security Settings", style = MaterialTheme.typography.headlineMedium)
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                GlassCard(borderColor = SecureEmerald.copy(alpha = 0.4f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = SecureEmerald)
                        SecurityBadge(
                            label = if (isHardwareBacked) "TEE / STRONGBOX KEYSTORE" else "ANDROID KEYSTORE",
                            accent = SecureEmerald
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Files are encrypted using AES-256-GCM with unique random DEKs per file, deterministic chunk nonces, and PBKDF2-HMAC-SHA256 PIN hashing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // PIN & Biometrics
            item {
                GlassCard {
                    Text("Authentication", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = onOpenChangePin, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Lock, contentDescription = null)
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Text("Change Vault PIN")
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric Unlock", style = MaterialTheme.typography.titleSmall)
                            Text(bioStatus.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = prefs.biometricEnabled,
                            enabled = bioStatus.available,
                            onCheckedChange = onToggleBiometric
                        )
                    }
                }
            }

            // Auto-lock & FLAG_SECURE
            item {
                GlassCard {
                    Text("Auto-Lock Timeout", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        AutoLockTimeout.entries.forEach { timeout ->
                            FilterChip(
                                selected = prefs.autoLockSeconds == timeout.seconds,
                                onClick = { onChangeAutoLock(timeout) },
                                label = { Text(timeout.label.replace(" seconds", "s").replace(" minute", "m"), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Block Screenshots (FLAG_SECURE)", style = MaterialTheme.typography.titleSmall)
                            Text("Prevents screenshots, screen recording, recents previews, and remote streaming previews", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = prefs.flagSecureEnabled, onCheckedChange = onToggleFlagSecure)
                    }
                }
            }

            // Zero-Knowledge Recovery Key
            item {
                GlassCard(borderColor = NeonBlue.copy(alpha = 0.35f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Key, contentDescription = null, tint = NeonBlue)
                        Text("Recovery Key", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (prefs.recoveryConfigured)
                            "Configured. You can rotate your recovery key anytime to re-wrap your Master Key."
                        else
                            "Not configured yet. Generate a recovery key so you can restore encrypted files if you switch devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { showReAuthForRecovery = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (prefs.recoveryConfigured) "Rotate Recovery Key" else "Generate Recovery Key")
                    }
                    recoveryError?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = ThreatRed)
                    }
                }
            }

            // Decoy Vault
            item {
                GlassCard(borderColor = WarningAmber.copy(alpha = 0.35f)) {
                    Text("Decoy Vault", style = MaterialTheme.typography.titleMedium, color = WarningAmber)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Entering the Decoy PIN opens a completely separate workspace, folder tree, and encryption key without exposing your primary vault.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Limitation: Decoy mode does not hide app installation, storage size changes, or protect against forensic inspection on rooted/compromised devices.",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarningAmber
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onOpenDecoyPinSetup, modifier = Modifier.weight(1f)) {
                            Text(if (prefs.decoyConfigured) "Change Decoy PIN" else "Set Decoy PIN")
                        }
                        if (prefs.decoyConfigured) {
                            OutlinedButton(onClick = onDisableDecoy) {
                                Text("Disable", color = ThreatRed)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showReAuthForRecovery) {
        ReAuthPinDialog(
            title = "Authorize Recovery Key",
            subtitle = "Confirm your Vault PIN before wrapping a new recovery key.",
            onVerifyPin = verifyPinOnce,
            onAuthenticated = {
                showReAuthForRecovery = false
                scope.launch {
                    onGenerateRecoveryKey()
                        .onSuccess { key -> generatedRecoveryKey = key; recoveryError = null }
                        .onFailure { recoveryError = it.localizedMessage }
                }
            },
            onDismiss = { showReAuthForRecovery = false }
        )
    }

    generatedRecoveryKey?.let { key ->
        AlertDialog(
            onDismissRequest = { generatedRecoveryKey = null },
            containerColor = VaultBgSecondary,
            title = { Text("Save Your Recovery Key") },
            text = {
                Column {
                    Text(
                        "Write this down offline. VaultX NEVER stores this plaintext key in the cloud. If you lose both your device keys and this recovery key, your encrypted files cannot be recovered.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningAmber
                    )
                    Spacer(Modifier.height(14.dp))
                    GlassCard(borderColor = NeonBlue) {
                        Text(key, style = MaterialTheme.typography.titleMedium, color = NeonBlue)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("VaultX Recovery Key", key)))
                        generatedRecoveryKey = null
                    }
                }) {
                    Text("Copy & Done")
                }
            },
            dismissButton = {
                TextButton(onClick = { generatedRecoveryKey = null }) { Text("I Wrote It Down") }
            }
        )
    }
}
