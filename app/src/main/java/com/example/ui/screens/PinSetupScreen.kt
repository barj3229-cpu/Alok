package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.security.PinSecurityManager
import com.example.ui.components.NumericPinPad
import com.example.ui.components.PinDotsRow
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.ThreatRed
import com.example.ui.theme.VaultBgPrimary

@Composable
fun PinSetupScreen(
    title: String = "Create Vault PIN",
    subtitle: String = "Hashed with salted PBKDF2-HMAC-SHA256 (120,000 iterations)",
    isDecoySetup: Boolean = false,
    allowBack: Boolean = false,
    onBack: () -> Unit = {},
    onPinConfirmed: (String) -> Unit
) {
    if (allowBack) {
        BackHandler(onBack = onBack)
    }

    var pinLengthMode by remember { mutableIntStateOf(6) } // 4, 6, or 0 for custom (4-12)
    var firstPin by remember { mutableStateOf("") }
    var confirmStep by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val targetLength = if (pinLengthMode == 0) {
        if (confirmStep) firstPin.length else entered.length.coerceAtLeast(4)
    } else pinLengthMode

    fun submitCurrent() {
        if (!confirmStep) {
            if (!PinSecurityManager.validatePinFormat(entered)) {
                error = "PIN must be 4–12 digits."
                return
            }
            firstPin = entered
            entered = ""
            confirmStep = true
            error = null
        } else {
            if (entered == firstPin) {
                onPinConfirmed(entered)
            } else {
                error = "PINs did not match. Try again."
                firstPin = ""
                entered = ""
                confirmStep = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ElectricPurple.copy(alpha = 0.14f), VaultBgPrimary)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (allowBack) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(if (allowBack) 42.dp else 16.dp))
                Icon(
                    Icons.Default.Lock,
                    contentDescription = null,
                    tint = if (isDecoySetup) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp)
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = if (confirmStep) "Confirm Your PIN" else title,
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (confirmStep) "Re-enter the same PIN to verify" else subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (!confirmStep) {
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(4 to "4 Digits", 6 to "6 Digits", 0 to "Custom").forEach { (mode, label) ->
                            FilterChip(
                                selected = pinLengthMode == mode,
                                onClick = {
                                    pinLengthMode = mode
                                    entered = ""
                                    error = null
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PinDotsRow(
                    enteredLength = entered.length,
                    targetLength = targetLength,
                    isError = error != null
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = error ?: if (pinLengthMode == 0) "Enter 4–12 digits and tap OK" else " ",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null) ThreatRed else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            NumericPinPad(
                onDigit = { d ->
                    error = null
                    val maxLen = if (pinLengthMode == 0) 12 else pinLengthMode
                    if (entered.length < maxLen) {
                        entered += d
                        if (pinLengthMode > 0 && entered.length == pinLengthMode) {
                            submitCurrent()
                        }
                    }
                },
                onBackspace = {
                    if (entered.isNotEmpty()) {
                        entered = entered.dropLast(1)
                        error = null
                    }
                },
                onConfirmClick = if (pinLengthMode == 0 || entered.length >= 4) {
                    { submitCurrent() }
                } else null,
                confirmEnabled = entered.length >= 4
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}
