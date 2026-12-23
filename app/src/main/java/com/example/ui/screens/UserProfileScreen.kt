package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.ui.components.GlassCard
import com.example.ui.components.ReAuthPinDialog
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.SecureEmerald
import com.example.ui.theme.ThreatRed
import com.example.ui.theme.VaultBgSecondary
import com.example.ui.util.FormattingUtils
import com.example.ui.viewmodel.VaultDashboardStats

@Composable
fun UserProfileScreen(
    displayName: String,
    email: String,
    userId: String,
    emailVerified: Boolean,
    stats: VaultDashboardStats,
    verifyPinOnce: suspend (String) -> Boolean,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccountConfirmed: () -> Unit
) {
    BackHandler(onBack = onBack)
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showReAuthDelete by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Account Profile", style = MaterialTheme.typography.headlineMedium)
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            modifier = Modifier.size(84.dp).clip(CircleShape),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                            border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    (displayName.firstOrNull()?.uppercaseChar() ?: 'V').toString(),
                                    style = MaterialTheme.typography.displaySmall,
                                    color = Color.White
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(displayName.ifBlank { "VaultX User" }, style = MaterialTheme.typography.headlineMedium)
                        Text(email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        if (emailVerified) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SecureEmerald, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Email Verified via Google", style = MaterialTheme.typography.labelSmall, color = SecureEmerald)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("UID: ${userId.take(16)}…", style = MaterialTheme.typography.labelSmall, color = NeonBlue)
                    }
                }
            }

            item {
                GlassCard {
                    Text("Vault Summary", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    ProfileStatRow("Photos", stats.photoCount.toString())
                    ProfileStatRow("Videos", stats.videoCount.toString())
                    ProfileStatRow("Documents", stats.documentCount.toString())
                    ProfileStatRow("Local Encrypted", FormattingUtils.formatBytes(stats.localEncryptedBytes))
                    ProfileStatRow("Cloud Synced", FormattingUtils.formatBytes(stats.cloudSyncedBytes))
                }
            }

            item {
                OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Sign Out")
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.buttonColors(containerColor = ThreatRed.copy(alpha = 0.2f), contentColor = ThreatRed),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Delete Account & Wipe Vault")
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = VaultBgSecondary,
            title = { Text("Delete Account Permanently?", color = ThreatRed) },
            text = { Text("This deletes your Firebase profile, cloud encrypted backups, local encrypted vault files, and Android Keystore keys. This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = { showDeleteConfirm = false; showReAuthDelete = true },
                    colors = ButtonDefaults.buttonColors(containerColor = ThreatRed)
                ) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }

    if (showReAuthDelete) {
        ReAuthPinDialog(
            title = "Re-Authenticate Deletion",
            subtitle = "Enter your primary Vault PIN to confirm permanent account deletion.",
            onVerifyPin = verifyPinOnce,
            onAuthenticated = { showReAuthDelete = false; onDeleteAccountConfirmed() },
            onDismiss = { showReAuthDelete = false }
        )
    }
}

@Composable
private fun ProfileStatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}
