package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AutoLockTimeout
import com.example.data.local.VaultPreferences
import com.example.data.local.VaultPrefsState
import com.example.security.PinCheckResult
import com.example.security.PinSecurityManager
import com.example.security.VaultScope
import com.example.ui.theme.AccentPreset
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface LockGateState {
    data object Splash : LockGateState
    data object Onboarding : LockGateState
    data object NeedsAuth : LockGateState
    data object NeedsPinSetup : LockGateState
    data object NeedsBiometricSetup : LockGateState
    data object Locked : LockGateState
    data class Unlocked(val scope: VaultScope) : LockGateState
}

/**
 * Manages global session lock state, splash timing, onboarding, PBKDF2 PIN verification,
 * Decoy Vault switching, and background auto-lock timeouts.
 */
class AppLockViewModel(
    private val preferences: VaultPreferences,
    private val onLockClearCaches: () -> Unit
) : ViewModel() {

    val prefs: StateFlow<VaultPrefsState> = preferences.stateFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, VaultPrefsState())

    private val _splashFinished = MutableStateFlow(false)
    val splashFinished: StateFlow<Boolean> = _splashFinished.asStateFlow()

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _activeScope = MutableStateFlow(VaultScope.MAIN)
    val activeScope: StateFlow<VaultScope> = _activeScope.asStateFlow()

    private val _pinFeedback = MutableStateFlow<String?>(null)
    val pinFeedback: StateFlow<String?> = _pinFeedback.asStateFlow()

    private val _lockoutRemainingMs = MutableStateFlow(0L)
    val lockoutRemainingMs: StateFlow<Long> = _lockoutRemainingMs.asStateFlow()

    private var backgroundedAtMs: Long? = null

    init {
        viewModelScope.launch {
            delay(1300L)
            _splashFinished.value = true
        }
    }

    fun resolveGate(isSignedIn: Boolean, prefsState: VaultPrefsState, splashDone: Boolean): LockGateState {
        if (!splashDone) return LockGateState.Splash
        if (!prefsState.onboardingDone) return LockGateState.Onboarding
        if (!isSignedIn) return LockGateState.NeedsAuth
        if (!prefsState.pinConfigured) return LockGateState.NeedsPinSetup
        if (!prefsState.biometricPrompted) return LockGateState.NeedsBiometricSetup
        return if (_isUnlocked.value) LockGateState.Unlocked(_activeScope.value) else LockGateState.Locked
    }

    fun completeOnboarding() {
        viewModelScope.launch { preferences.setOnboardingDone(true) }
    }

    fun setupMainPin(pin: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val hashed = PinSecurityManager.hashPin(pin)
            preferences.saveMainPin(hashed, pin.length)
            _activeScope.value = VaultScope.MAIN
            _isUnlocked.value = true
            _pinFeedback.value = null
            onComplete()
        }
    }

    fun changeMainPin(newPin: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val hashed = PinSecurityManager.hashPin(newPin)
            preferences.saveMainPin(hashed, newPin.length)
            _pinFeedback.value = null
            onComplete()
        }
    }

    fun setupDecoyPin(decoyPin: String, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            val current = preferences.current()
            if (PinSecurityManager.verifyPin(decoyPin, current.mainPinRecord())) {
                onResult(Result.failure(IllegalArgumentException("Decoy PIN must be different from your primary PIN.")))
                return@launch
            }
            val hashed = PinSecurityManager.hashPin(decoyPin)
            preferences.saveDecoyPin(hashed)
            onResult(Result.success(Unit))
        }
    }

    fun disableDecoyPin() {
        viewModelScope.launch {
            preferences.disableDecoyPin()
            if (_activeScope.value == VaultScope.DECOY) {
                lockNow()
            }
        }
    }

    fun verifyUnlockPin(enteredPin: String) {
        viewModelScope.launch {
            val state = preferences.current()
            val now = System.currentTimeMillis()
            when (
                val res = PinSecurityManager.evaluateAttempt(
                    enteredPin = enteredPin,
                    mainRecord = state.mainPinRecord(),
                    decoyRecord = state.decoyPinRecord(),
                    currentFailedAttempts = state.failedAttempts,
                    lockoutUntilMs = state.lockoutUntilMs,
                    nowMs = now
                )
            ) {
                is PinCheckResult.MatchMain -> {
                    preferences.resetFailures()
                    _activeScope.value = VaultScope.MAIN
                    _isUnlocked.value = true
                    _pinFeedback.value = null
                    _lockoutRemainingMs.value = 0L
                }
                is PinCheckResult.MatchDecoy -> {
                    preferences.resetFailures()
                    onLockClearCaches()
                    _activeScope.value = VaultScope.DECOY
                    _isUnlocked.value = true
                    _pinFeedback.value = null
                    _lockoutRemainingMs.value = 0L
                }
                is PinCheckResult.LockedOut -> {
                    _lockoutRemainingMs.value = res.remainingMs
                    _pinFeedback.value = "Too many attempts. Try again in ${(res.remainingMs / 1000L).coerceAtLeast(1)}s."
                }
                is PinCheckResult.Mismatch -> {
                    val lockoutUntil = if (res.lockoutMs > 0L) now + res.lockoutMs else 0L
                    preferences.recordFailedAttempt(res.failedAttempts, lockoutUntil)
                    _lockoutRemainingMs.value = res.lockoutMs
                    _pinFeedback.value = if (res.lockoutMs > 0L) {
                        "Incorrect PIN. Locked for ${res.lockoutMs / 1000L}s."
                    } else {
                        "Incorrect PIN (${res.failedAttempts}/5 before cooldown)."
                    }
                }
            }
        }
    }

    /** Standalone verification for sensitive actions (export/delete/change PIN). */
    suspend fun verifyPinOnce(enteredPin: String): Boolean {
        val state = preferences.current()
        return PinSecurityManager.verifyPin(enteredPin, state.mainPinRecord()) ||
            (_activeScope.value == VaultScope.DECOY && PinSecurityManager.verifyPin(enteredPin, state.decoyPinRecord()))
    }

    fun unlockWithBiometric() {
        _activeScope.value = VaultScope.MAIN
        _isUnlocked.value = true
        _pinFeedback.value = null
        viewModelScope.launch { preferences.resetFailures() }
    }

    fun clearPinFeedback() {
        _pinFeedback.value = null
    }

    fun finishBiometricSetup(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setBiometricEnabled(enabled)
            _isUnlocked.value = true
        }
    }

    fun skipBiometricSetup() {
        viewModelScope.launch {
            preferences.setBiometricPrompted()
            _isUnlocked.value = true
        }
    }

    fun lockNow() {
        onLockClearCaches()
        _isUnlocked.value = false
        _activeScope.value = VaultScope.MAIN
    }

    private var suppressNextBackgroundLock: Boolean = false

    fun suppressAutoLockForExternalFlow() {
        suppressNextBackgroundLock = true
    }

    fun onAppBackgrounded() {
        if (!_isUnlocked.value) return
        if (suppressNextBackgroundLock) {
            return
        }
        backgroundedAtMs = System.currentTimeMillis()
        if (prefs.value.autoLockSeconds == AutoLockTimeout.IMMEDIATE.seconds) {
            lockNow()
        }
    }

    fun onAppResumed() {
        if (suppressNextBackgroundLock) {
            suppressNextBackgroundLock = false
            backgroundedAtMs = null
            return
        }
        val bg = backgroundedAtMs ?: return
        backgroundedAtMs = null
        if (!_isUnlocked.value) return
        val timeoutMs = prefs.value.autoLockSeconds * 1000L
        if (System.currentTimeMillis() - bg >= timeoutMs) {
            lockNow()
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setBiometricEnabled(enabled) }
    }

    fun setAutoLock(timeout: AutoLockTimeout) {
        viewModelScope.launch { preferences.setAutoLockSeconds(timeout.seconds) }
    }

    fun setFlagSecure(enabled: Boolean) {
        viewModelScope.launch { preferences.setFlagSecureEnabled(enabled) }
    }

    fun setRememberSession(enabled: Boolean) {
        viewModelScope.launch { preferences.setRememberSession(enabled) }
    }

    fun setAccentPreset(preset: AccentPreset) {
        viewModelScope.launch { preferences.setAccentPreset(preset) }
    }

    fun setRecoveryConfigured(configured: Boolean) {
        viewModelScope.launch { preferences.setRecoveryConfigured(configured) }
    }

    fun resetAllPreferences() {
        viewModelScope.launch {
            onLockClearCaches()
            _isUnlocked.value = false
            preferences.clearAll()
        }
    }
}
