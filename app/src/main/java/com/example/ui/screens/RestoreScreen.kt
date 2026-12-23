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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.remote.CloudVaultBackup
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.SecureEmerald
import com.example.ui.theme.ThreatRed
import com.example.ui.util.FormattingUtils
import kotlinx.coroutines.launch

@Composable
fun RestoreScreen(
    cloudBackups: List<CloudVaultBackup>,
    onBack: () -> Unit,
    onRestoreFiles: (Set<String>?) -> Unit,
    onRestoreMasterKey: suspend (String) -> Result<Unit>
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    var recoveryInput by remember { mutableStateOf("") }
    var recoveryStatus by remember { mutableStateOf<String?>(null) }
    var recoveryError by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Restore Vault", style = MaterialTheme.typography.headlineMedium)
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Cross-device Master Key Recovery
            item {
                GlassCard(borderColor = NeonBlue.copy(alpha = 0.4f)) {
                    Text("1. Restore Master Key (New Device)", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Enter your 24-character recovery key to unwrap your Vault Master Key on this device. Without either this device's Keystore or your recovery key, encrypted files cannot be decrypted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = recoveryInput,
                        onValueChange = { recoveryInput = it },
                        label = { Text("Recovery Key (XXXX-XXXX-...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    GradientPrimaryButton(
                        text = "Unlock & Install Master Key",
                        icon = Icons.Default.Key,
                        enabled = recoveryInput.trim().length >= 12,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                val res = onRestoreMasterKey(recoveryInput)
                                res.onSuccess {
                                    recoveryError = false
                                    recoveryStatus = "Master key restored into Android Keystore!"
                                    recoveryInput = ""
                                }.onFailure {
                                    recoveryError = true
                                    recoveryStatus = it.localizedMessage ?: "Invalid recovery key."
                                }
                            }
                        }
                    )
                    recoveryStatus?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = if (recoveryError) ThreatRed else SecureEmerald)
                    }
                }
            }

            // Restore All Encrypted Cloud Files
            item {
                GlassCard {
                    Text("2. Restore Encrypted Files", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Downloads all encrypted ciphertext chunks backed up to your private Firestore account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { onRestoreFiles(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null)
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Text("Restore All Cloud Files")
                    }
                }
            }

            if (cloudBackups.isNotEmpty()) {
                item { Text("Or Restore a Snapshot", style = MaterialTheme.typography.titleMedium) }
                items(cloudBackups, key = { it.id }) { bk ->
                    GlassCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bk.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${bk.itemCount} items • ${FormattingUtils.formatBytes(bk.totalBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { onRestoreFiles(bk.fileIds.toSet()) },
                                enabled = bk.fileIds.isNotEmpty()
                            ) {
                                Text("Restore")
                            }
                        }
                    }
                }
            }
        }
    }
}
