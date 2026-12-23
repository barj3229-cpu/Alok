package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.data.repository.findActivity
import com.example.security.BiometricAuthHelper
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.SecureEmerald
import com.example.ui.theme.ThreatRed
import com.example.ui.theme.VaultBgPrimary

@Composable
fun BiometricSetupScreen(
    onEnable: () -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    val status = remember { BiometricAuthHelper.checkAvailability(context) }
    var feedback by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(NeonBlue.copy(alpha = 0.14f), VaultBgPrimary)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.height(12.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .clip(CircleShape)
                        .background(NeonBlue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Fingerprint,
                        contentDescription = "Biometric setup",
                        tint = NeonBlue,
                        modifier = Modifier.size(64.dp)
                    )
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    "Enable Biometric Unlock",
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Unlock VaultX quickly with fingerprint or face recognition while keeping your PBKDF2 PIN as backup.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                GlassCard(borderColor = (if (status.available) SecureEmerald else ThreatRed).copy(alpha = 0.45f)) {
                    Text(
                        text = status.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (status.available) SecureEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (feedback != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(feedback!!, style = MaterialTheme.typography.bodySmall, color = ThreatRed)
                }
            }

            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (status.available) {
                    GradientPrimaryButton(
                        text = "Verify & Enable Biometrics",
                        icon = Icons.Default.Fingerprint,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "enable_biometric_btn",
                        onClick = {
                            val activity = context.findActivity() as? FragmentActivity
                            if (activity == null) {
                                feedback = "Activity unavailable for biometric prompt."
                            } else {
                                BiometricAuthHelper.authenticate(
                                    activity = activity,
                                    title = "Confirm Biometric Unlock",
                                    subtitle = "Touch sensor or use face unlock to enable",
                                    negativeButtonText = "Cancel",
                                    onSuccess = onEnable,
                                    onFallbackToPin = {},
                                    onError = { feedback = it }
                                )
                            }
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                }
                TextButton(onClick = onSkip, modifier = Modifier.testTag("skip_biometric_btn")) {
                    Text(if (status.available) "Use PIN only for now" else "Continue with PIN")
                }
            }
        }
    }
}
