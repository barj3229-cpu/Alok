package com.example.security

import java.security.MessageDigest
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class PinHashRecord(
    val saltBase64: String,
    val hashBase64: String
)

sealed interface PinCheckResult {
    data object MatchMain : PinCheckResult
    data object MatchDecoy : PinCheckResult
    data class LockedOut(val remainingMs: Long) : PinCheckResult
    data class Mismatch(val failedAttempts: Int, val lockoutMs: Long) : PinCheckResult
}

/**
 * Salted PBKDF2-HMAC-SHA256 PIN hashing with constant-time comparison and exponential rate limiting.
 * Supports 4-digit, 6-digit, custom length PINs, and an isolated Decoy Vault PIN.
 */
object PinSecurityManager {

    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 12

    fun validatePinFormat(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it.isDigit() }

    fun hashPin(pin: String, salt: ByteArray = AesGcmChunkedCrypto.generateRandomBytes(CryptoConstants.PBKDF2_SALT_BYTES)): PinHashRecord {
        require(validatePinFormat(pin)) { "PIN must be $MIN_PIN_LENGTH-$MAX_PIN_LENGTH digits." }
        val spec = PBEKeySpec(
            pin.toCharArray(),
            salt,
            CryptoConstants.PBKDF2_ITERATIONS,
            CryptoConstants.PBKDF2_KEY_BITS
        )
        val factory = SecretKeyFactory.getInstance(CryptoConstants.PBKDF2_ALGORITHM)
        val hash = try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return PinHashRecord(
            saltBase64 = PureBase64.encode(salt),
            hashBase64 = PureBase64.encode(hash)
        )
    }

    fun verifyPin(pin: String, stored: PinHashRecord?): Boolean {
        if (stored == null || stored.saltBase64.isBlank() || stored.hashBase64.isBlank()) return false
        if (!validatePinFormat(pin)) return false
        val salt = PureBase64.decode(stored.saltBase64)
        val expected = PureBase64.decode(stored.hashBase64)
        val computed = PureBase64.decode(hashPin(pin, salt).hashBase64)
        return MessageDigest.isEqual(expected, computed)
    }

    /** Exponential backoff delay in milliseconds after repeated failed PIN attempts. */
    fun computeLockoutDelayMs(failedAttempts: Int): Long = when {
        failedAttempts < 5 -> 0L
        failedAttempts == 5 -> 5_000L
        failedAttempts == 6 -> 15_000L
        failedAttempts == 7 -> 30_000L
        failedAttempts == 8 -> 60_000L
        else -> 300_000L
    }

    fun evaluateAttempt(
        enteredPin: String,
        mainRecord: PinHashRecord?,
        decoyRecord: PinHashRecord?,
        currentFailedAttempts: Int,
        lockoutUntilMs: Long,
        nowMs: Long
    ): PinCheckResult {
        if (nowMs < lockoutUntilMs) {
            return PinCheckResult.LockedOut(lockoutUntilMs - nowMs)
        }
        if (verifyPin(enteredPin, mainRecord)) {
            return PinCheckResult.MatchMain
        }
        if (decoyRecord != null && verifyPin(enteredPin, decoyRecord)) {
            return PinCheckResult.MatchDecoy
        }
        val nextFailures = currentFailedAttempts + 1
        val delay = computeLockoutDelayMs(nextFailures)
        return PinCheckResult.Mismatch(failedAttempts = nextFailures, lockoutMs = delay)
    }
}
