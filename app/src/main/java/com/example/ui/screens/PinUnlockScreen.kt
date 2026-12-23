package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.data.repository.findActivity
import com.example.security.BiometricAuthHelper
import com.example.ui.components.NumericPinPad
import com.example.ui.components.PinDotsRow
import com.example.ui.components.SecurityBadge
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.ThreatRed
import com.example.ui.theme.VaultBgPrimary
import kotlinx.coroutines.delay

@Composable
fun PinUnlockScreen(
    expectedPinLength: Int,
    biometricEnabled: Boolean,
    feedback: String?,
    lockoutRemainingMs: Long,
    onSubmitPin: (String) -> Unit,
    onBiometricUnlocked: () -> Unit,
    onClearFeedback: () -> Unit
) {
    val context = LocalContext.current
    var entered by remember { mutableStateOf("") }
    var remainingMs by remember(lockoutRemainingMs) { mutableLongStateOf(lockoutRemainingMs) }
    var bioError by remember { mutableStateOf<String?>(null) }

    val canUseBiometric = remember(biometricEnabled) {
        biometricEnabled && BiometricAuthHelper.checkAvailability(context).available
    }

    fun triggerBiometric() {
        val activity = context.findActivity() as? FragmentActivity ?: return
        BiometricAuthHelper.authenticate(
            activity = activity,
            onSuccess = onBiometricUnlocked,
            onFallbackToPin = {},
            onError = { bioError = it }
        )
    }

    LaunchedEffect(canUseBiometric) {
        if (canUseBiometric && remainingMs <= 0L) {
            triggerBiometric()
        }
    }

    LaunchedEffect(remainingMs) {
        if (remainingMs > 0L) {
            delay(1000L)
            remainingMs = (remainingMs - 1000L).coerceAtLeast(0L)
        }
    }

    LaunchedEffect(feedback) {
        if (feedback != null) entered = ""
    }

    val isLockedOut = remainingMs > 0L

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ElectricPurple.copy(alpha = 0.16f), VaultBgPrimary)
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
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painter = painterResource(id = R.drawable.ic_vaultx_logo_fg_1798026787431),
                    contentDescription = "VaultX",
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(20.dp)),
                    contentScale = ContentScale.Crop
                )
                Spacer(Modifier.height(14.dp))
                Text("Vault Locked", style = MaterialTheme.typography.displaySmall, color = Color.White)
                Spacer(Modifier.height(6.dp))
                SecurityBadge(label = "ENCRYPTED SESSION")
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PinDotsRow(
                    enteredLength = entered.length,
                    targetLength = expectedPinLength.coerceIn(4, 12),
                    isError = feedback != null || isLockedOut
                )
                Spacer(Modifier.height(14.dp))
                val msg = when {
                    isLockedOut -> "Cooldown active: ${(remainingMs / 1000L).coerceAtLeast(1)}s remaining"
                    feedback != null -> feedback
                    bioError != null -> bioError!!
                    else -> "Enter your PIN to decrypt your vault"
                }
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (feedback != null || isLockedOut || bioError != null) ThreatRed
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            NumericPinPad(
                enabled = !isLockedOut,
                onDigit = { digit ->
                    onClearFeedback()
                    bioError = null
                    if (entered.length < 12) {
                        entered += digit
                        if (entered.length == expectedPinLength) {
                            onSubmitPin(entered)
                        }
                    }
                },
                onBackspace = {
                    if (entered.isNotEmpty()) {
                        entered = entered.dropLast(1)
                        onClearFeedback()
                    }
                },
                onBiometricClick = if (canUseBiometric) ({ triggerBiometric() }) else null,
                onConfirmClick = if (!canUseBiometric && entered.length >= 4) ({ onSubmitPin(entered) }) else null,
                confirmEnabled = entered.length >= 4
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}
