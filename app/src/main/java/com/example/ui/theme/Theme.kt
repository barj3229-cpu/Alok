package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

enum class AccentPreset(val label: String) {
    PURPLE_BLUE("Cyber Purple"),
    CYAN_PULSE("Neon Cyan"),
    EMERALD_SHIELD("Emerald Shield")
}

private fun colorSchemeFor(preset: AccentPreset) = when (preset) {
    AccentPreset.PURPLE_BLUE -> darkColorScheme(
        primary = ElectricPurple,
        onPrimary = VaultTextPrimary,
        primaryContainer = ElectricPurpleDark,
        onPrimaryContainer = VaultTextPrimary,
        secondary = NeonBlue,
        onSecondary = VaultOnAccent,
        secondaryContainer = NeonBlueDeep,
        onSecondaryContainer = VaultTextPrimary,
        tertiary = SecureEmerald,
        onTertiary = VaultOnAccent,
        background = VaultBgPrimary,
        onBackground = VaultTextPrimary,
        surface = VaultBgSecondary,
        onSurface = VaultTextPrimary,
        surfaceVariant = VaultBgElevated,
        onSurfaceVariant = VaultTextSecondary,
        outline = VaultBorderSubtle,
        outlineVariant = VaultBorderGlow,
        error = ThreatRed,
        onError = VaultTextPrimary,
        errorContainer = ThreatRedContainer,
        onErrorContainer = ThreatRed
    )

    AccentPreset.CYAN_PULSE -> darkColorScheme(
        primary = NeonBlue,
        onPrimary = VaultOnAccent,
        primaryContainer = NeonBlueDeep,
        onPrimaryContainer = VaultTextPrimary,
        secondary = ElectricPurple,
        onSecondary = VaultTextPrimary,
        secondaryContainer = ElectricPurpleDark,
        onSecondaryContainer = VaultTextPrimary,
        tertiary = SecureEmerald,
        onTertiary = VaultOnAccent,
        background = VaultBgPrimary,
        onBackground = VaultTextPrimary,
        surface = VaultBgSecondary,
        onSurface = VaultTextPrimary,
        surfaceVariant = VaultBgElevated,
        onSurfaceVariant = VaultTextSecondary,
        outline = VaultBorderSubtle,
        outlineVariant = NeonBlue.copy(alpha = 0.45f),
        error = ThreatRed,
        onError = VaultTextPrimary,
        errorContainer = ThreatRedContainer,
        onErrorContainer = ThreatRed
    )

    AccentPreset.EMERALD_SHIELD -> darkColorScheme(
        primary = SecureEmerald,
        onPrimary = VaultOnAccent,
        primaryContainer = SecureEmeraldContainer,
        onPrimaryContainer = SecureEmerald,
        secondary = NeonBlue,
        onSecondary = VaultOnAccent,
        secondaryContainer = NeonBlueDeep,
        onSecondaryContainer = VaultTextPrimary,
        tertiary = ElectricPurple,
        onTertiary = VaultTextPrimary,
        background = VaultBgPrimary,
        onBackground = VaultTextPrimary,
        surface = VaultBgSecondary,
        onSurface = VaultTextPrimary,
        surfaceVariant = VaultBgElevated,
        onSurfaceVariant = VaultTextSecondary,
        outline = VaultBorderSubtle,
        outlineVariant = SecureEmerald.copy(alpha = 0.45f),
        error = ThreatRed,
        onError = VaultTextPrimary,
        errorContainer = ThreatRedContainer,
        onErrorContainer = ThreatRed
    )
}

val VaultShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VaultXTheme(
    accentPreset: AccentPreset = AccentPreset.PURPLE_BLUE,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = colorSchemeFor(accentPreset),
        typography = VaultTypography,
        shapes = VaultShapes,
        content = content
    )
}
