package com.example.security

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class WrappedRecoveryBundle(
    val wrappedMasterKeyBase64: String,
    val saltBase64: String,
    val ivBase64: String,
    val iterations: Int = CryptoConstants.PBKDF2_ITERATIONS,
    val kdfAlgorithm: String = CryptoConstants.PBKDF2_ALGORITHM
)

/**
 * Zero-knowledge recovery key manager.
 * Wraps the Vault Master Key with a KEK derived from the user's recovery key/passphrase
 * using PBKDF2-HMAC-SHA256 (120,000 iterations). Neither the raw Master Key nor the
 * recovery passphrase is ever transmitted to Firebase.
 */
object RecoveryKeyManager {

    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    /** Generates a high-entropy 24-character recovery key formatted in 6 readable blocks. */
    fun generateRecoveryKey(): String {
        val chars = CharArray(24) { ALPHABET[random.nextInt(ALPHABET.length)] }
        return chars.concatToString().chunked(4).joinToString("-")
    }

    fun normalizePassphrase(raw: String): String =
        raw.trim().replace("-", "").replace(" ", "").uppercase()

    fun wrapMasterKey(masterKey: ByteArray, passphrase: String): WrappedRecoveryBundle {
        val normalized = normalizePassphrase(passphrase)
        require(normalized.length >= 12) { "Recovery passphrase must contain at least 12 characters." }
        val salt = AesGcmChunkedCrypto.generateRandomBytes(CryptoConstants.PBKDF2_SALT_BYTES)
        val iv = AesGcmChunkedCrypto.generateRandomBytes(CryptoConstants.GCM_IV_LENGTH_BYTES)
        val kek = deriveKey(normalized, salt, CryptoConstants.PBKDF2_ITERATIONS)
        return try {
            val cipher = Cipher.getInstance(CryptoConstants.AES_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(kek, CryptoConstants.KEY_ALGORITHM),
                GCMParameterSpec(CryptoConstants.GCM_TAG_LENGTH_BITS, iv)
            )
            val wrapped = cipher.doFinal(masterKey)
            WrappedRecoveryBundle(
                wrappedMasterKeyBase64 = PureBase64.encode(wrapped),
                saltBase64 = PureBase64.encode(salt),
                ivBase64 = PureBase64.encode(iv),
                iterations = CryptoConstants.PBKDF2_ITERATIONS,
                kdfAlgorithm = CryptoConstants.PBKDF2_ALGORITHM
            )
        } finally {
            kek.fill(0)
        }
    }

    fun unwrapMasterKey(bundle: WrappedRecoveryBundle, passphrase: String): ByteArray {
        val normalized = normalizePassphrase(passphrase)
        require(normalized.length >= 12) { "Recovery passphrase must contain at least 12 characters." }
        val salt = PureBase64.decode(bundle.saltBase64)
        val iv = PureBase64.decode(bundle.ivBase64)
        val wrapped = PureBase64.decode(bundle.wrappedMasterKeyBase64)
        val kek = deriveKey(normalized, salt, bundle.iterations)
        return try {
            val cipher = Cipher.getInstance(CryptoConstants.AES_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(kek, CryptoConstants.KEY_ALGORITHM),
                GCMParameterSpec(CryptoConstants.GCM_TAG_LENGTH_BITS, iv)
            )
            cipher.doFinal(wrapped)
        } finally {
            kek.fill(0)
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, CryptoConstants.PBKDF2_KEY_BITS)
        val factory = SecretKeyFactory.getInstance(CryptoConstants.PBKDF2_ALGORITHM)
        return try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
