package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.security.PinHashRecord
import com.example.ui.theme.AccentPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.vaultDataStore: DataStore<Preferences> by preferencesDataStore(name = "vaultx_prefs")

enum class AutoLockTimeout(val seconds: Int, val label: String) {
    IMMEDIATE(0, "Immediately"),
    THIRTY_SECONDS(30, "30 seconds"),
    ONE_MINUTE(60, "1 minute"),
    FIVE_MINUTES(300, "5 minutes")
}

data class VaultPrefsState(
    val onboardingDone: Boolean = false,
    val pinConfigured: Boolean = false,
    val pinLength: Int = 6,
    val pinSalt: String = "",
    val pinHash: String = "",
    val decoyConfigured: Boolean = false,
    val decoySalt: String = "",
    val decoyHash: String = "",
    val failedAttempts: Int = 0,
    val lockoutUntilMs: Long = 0L,
    val biometricEnabled: Boolean = false,
    val biometricPrompted: Boolean = false,
    val autoLockSeconds: Int = AutoLockTimeout.ONE_MINUTE.seconds,
    val flagSecureEnabled: Boolean = false,
    val rememberSession: Boolean = true,
    val recoveryConfigured: Boolean = false,
    val accentPreset: AccentPreset = AccentPreset.PURPLE_BLUE,
    val lastSyncEpochMs: Long = 0L
) {
    fun mainPinRecord(): PinHashRecord? =
        if (pinConfigured && pinSalt.isNotBlank() && pinHash.isNotBlank()) {
            PinHashRecord(pinSalt, pinHash)
        } else null

    fun decoyPinRecord(): PinHashRecord? =
        if (decoyConfigured && decoySalt.isNotBlank() && decoyHash.isNotBlank()) {
            PinHashRecord(decoySalt, decoyHash)
        } else null

    fun autoLockOption(): AutoLockTimeout =
        AutoLockTimeout.entries.firstOrNull { it.seconds == autoLockSeconds } ?: AutoLockTimeout.ONE_MINUTE
}

class VaultPreferences(private val context: Context) {

    private object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val PIN_CONFIGURED = booleanPreferencesKey("pin_configured")
        val PIN_LENGTH = intPreferencesKey("pin_length")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val DECOY_CONFIGURED = booleanPreferencesKey("decoy_configured")
        val DECOY_SALT = stringPreferencesKey("decoy_salt")
        val DECOY_HASH = stringPreferencesKey("decoy_hash")
        val FAILED_ATTEMPTS = intPreferencesKey("failed_attempts")
        val LOCKOUT_UNTIL_MS = longPreferencesKey("lockout_until_ms")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val BIOMETRIC_PROMPTED = booleanPreferencesKey("biometric_prompted")
        val AUTO_LOCK_SECONDS = intPreferencesKey("auto_lock_seconds")
        val FLAG_SECURE_ENABLED = booleanPreferencesKey("flag_secure_enabled")
        val REMEMBER_SESSION = booleanPreferencesKey("remember_session")
        val RECOVERY_CONFIGURED = booleanPreferencesKey("recovery_configured")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val LAST_SYNC_MS = longPreferencesKey("last_sync_ms")
    }

    val stateFlow: Flow<VaultPrefsState> = context.vaultDataStore.data.map { p ->
        val accentRaw = p[Keys.ACCENT_PRESET]
        VaultPrefsState(
            onboardingDone = p[Keys.ONBOARDING_DONE] ?: false,
            pinConfigured = p[Keys.PIN_CONFIGURED] ?: false,
            pinLength = p[Keys.PIN_LENGTH] ?: 6,
            pinSalt = p[Keys.PIN_SALT] ?: "",
            pinHash = p[Keys.PIN_HASH] ?: "",
            decoyConfigured = p[Keys.DECOY_CONFIGURED] ?: false,
            decoySalt = p[Keys.DECOY_SALT] ?: "",
            decoyHash = p[Keys.DECOY_HASH] ?: "",
            failedAttempts = p[Keys.FAILED_ATTEMPTS] ?: 0,
            lockoutUntilMs = p[Keys.LOCKOUT_UNTIL_MS] ?: 0L,
            biometricEnabled = p[Keys.BIOMETRIC_ENABLED] ?: false,
            biometricPrompted = p[Keys.BIOMETRIC_PROMPTED] ?: false,
            autoLockSeconds = p[Keys.AUTO_LOCK_SECONDS] ?: AutoLockTimeout.ONE_MINUTE.seconds,
            flagSecureEnabled = p[Keys.FLAG_SECURE_ENABLED] ?: false,
            rememberSession = p[Keys.REMEMBER_SESSION] ?: true,
            recoveryConfigured = p[Keys.RECOVERY_CONFIGURED] ?: false,
            accentPreset = AccentPreset.entries.firstOrNull { it.name == accentRaw } ?: AccentPreset.PURPLE_BLUE,
            lastSyncEpochMs = p[Keys.LAST_SYNC_MS] ?: 0L
        )
    }

    suspend fun current(): VaultPrefsState = stateFlow.first()

    suspend fun setOnboardingDone(done: Boolean) {
        context.vaultDataStore.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    suspend fun saveMainPin(record: PinHashRecord, pinLength: Int) {
        context.vaultDataStore.edit {
            it[Keys.PIN_CONFIGURED] = true
            it[Keys.PIN_LENGTH] = pinLength
            it[Keys.PIN_SALT] = record.saltBase64
            it[Keys.PIN_HASH] = record.hashBase64
            it[Keys.FAILED_ATTEMPTS] = 0
            it[Keys.LOCKOUT_UNTIL_MS] = 0L
        }
    }

    suspend fun saveDecoyPin(record: PinHashRecord) {
        context.vaultDataStore.edit {
            it[Keys.DECOY_CONFIGURED] = true
            it[Keys.DECOY_SALT] = record.saltBase64
            it[Keys.DECOY_HASH] = record.hashBase64
        }
    }

    suspend fun disableDecoyPin() {
        context.vaultDataStore.edit {
            it[Keys.DECOY_CONFIGURED] = false
            it[Keys.DECOY_SALT] = ""
            it[Keys.DECOY_HASH] = ""
        }
    }

    suspend fun recordFailedAttempt(failedCount: Int, lockoutUntilMs: Long) {
        context.vaultDataStore.edit {
            it[Keys.FAILED_ATTEMPTS] = failedCount
            it[Keys.LOCKOUT_UNTIL_MS] = lockoutUntilMs
        }
    }

    suspend fun resetFailures() {
        context.vaultDataStore.edit {
            it[Keys.FAILED_ATTEMPTS] = 0
            it[Keys.LOCKOUT_UNTIL_MS] = 0L
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.vaultDataStore.edit {
            it[Keys.BIOMETRIC_ENABLED] = enabled
            it[Keys.BIOMETRIC_PROMPTED] = true
        }
    }

    suspend fun setBiometricPrompted() {
        context.vaultDataStore.edit { it[Keys.BIOMETRIC_PROMPTED] = true }
    }

    suspend fun setAutoLockSeconds(seconds: Int) {
        context.vaultDataStore.edit { it[Keys.AUTO_LOCK_SECONDS] = seconds }
    }

    suspend fun setFlagSecureEnabled(enabled: Boolean) {
        context.vaultDataStore.edit { it[Keys.FLAG_SECURE_ENABLED] = enabled }
    }

    suspend fun setRememberSession(enabled: Boolean) {
        context.vaultDataStore.edit { it[Keys.REMEMBER_SESSION] = enabled }
    }

    suspend fun setRecoveryConfigured(configured: Boolean) {
        context.vaultDataStore.edit { it[Keys.RECOVERY_CONFIGURED] = configured }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.vaultDataStore.edit { it[Keys.ACCENT_PRESET] = preset.name }
    }

    suspend fun setLastSyncMs(epochMs: Long) {
        context.vaultDataStore.edit { it[Keys.LAST_SYNC_MS] = epochMs }
    }

    suspend fun clearAll() {
        context.vaultDataStore.edit { it.clear() }
    }
}
