package com.example.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

enum class VaultScope(val dirName: String, val label: String) {
    MAIN("main", "Primary Vault"),
    DECOY("decoy", "Decoy Vault")
}

/**
 * Protects randomly generated 256-bit Vault Master Keys using Android Keystore.
 * Hardware-backed protection (TEE / StrongBox) is requested whenever available.
 * Raw Master Keys are never persisted to disk or uploaded to Firebase.
 */
class KeystoreManager(private val context: Context) {

    private val keyDir: File = File(context.filesDir, "vault_keys").apply { mkdirs() }

    /** Returns the unlocked 256-bit Master Key for [scope], generating & wrapping one on first run. */
    fun getOrCreateMasterKey(scope: VaultScope): ByteArray {
        val wrappedFile = wrappedKeyFile(scope)
        val alias = aliasFor(scope)
        return if (wrappedFile.exists()) {
            val wrapped = wrappedFile.readBytes()
            decryptWithKeystore(alias, wrapped)
        } else {
            val newMasterKey = AesGcmChunkedCrypto.generateRandomKey()
            val wrapped = encryptWithKeystore(alias, newMasterKey)
            wrappedFile.writeBytes(wrapped)
            newMasterKey
        }
    }

    /** Replaces the device's wrapped Master Key after a successful cross-device recovery key unlock. */
    fun installRecoveredMasterKey(scope: VaultScope, masterKey: ByteArray) {
        require(masterKey.size == CryptoConstants.KEY_SIZE_BYTES) { "Invalid master key length" }
        val alias = aliasFor(scope)
        val wrapped = encryptWithKeystore(alias, masterKey)
        wrappedKeyFile(scope).writeBytes(wrapped)
    }

    /** Reports whether the Keystore wrapping key is backed by dedicated secure hardware (TEE/StrongBox). */
    fun isHardwareBacked(scope: VaultScope = VaultScope.MAIN): Boolean {
        return try {
            val key = getOrCreateKeystoreKey(aliasFor(scope))
            val factory = SecretKeyFactory.getInstance(key.algorithm, CryptoConstants.KEYSTORE_PROVIDER)
            val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                info.securityLevel == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT ||
                    info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
            } else {
                @Suppress("DEPRECATION")
                info.isInsideSecureHardware
            }
        } catch (_: Exception) {
            false
        }
    }

    fun wipeAllKeys() {
        listOf(VaultScope.MAIN, VaultScope.DECOY).forEach { scope ->
            wrappedKeyFile(scope).delete()
            runCatching {
                val ks = KeyStore.getInstance(CryptoConstants.KEYSTORE_PROVIDER).apply { load(null) }
                val alias = aliasFor(scope)
                if (ks.containsAlias(alias)) ks.deleteEntry(alias)
            }
        }
    }

    private fun wrappedKeyFile(scope: VaultScope): File = File(keyDir, "${scope.dirName}_mk.wrap")

    private fun aliasFor(scope: VaultScope): String = when (scope) {
        VaultScope.MAIN -> CryptoConstants.KEYSTORE_ALIAS_MAIN
        VaultScope.DECOY -> CryptoConstants.KEYSTORE_ALIAS_DECOY
    }

    private fun getOrCreateKeystoreKey(alias: String): SecretKey {
        val ks = KeyStore.getInstance(CryptoConstants.KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, CryptoConstants.KEYSTORE_PROVIDER)
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(CryptoConstants.KEY_SIZE_BITS)
            .setRandomizedEncryptionRequired(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Try StrongBox hardware when available, fall back transparently to TEE/software
            runCatching {
                builder.setIsStrongBoxBacked(true)
                generator.init(builder.build())
                return generator.generateKey()
            }
            builder.setIsStrongBoxBacked(false)
        }
        generator.init(builder.build())
        return generator.generateKey()
    }

    private fun encryptWithKeystore(alias: String, plaintext: ByteArray): ByteArray {
        val key = getOrCreateKeystoreKey(alias)
        val cipher = Cipher.getInstance(CryptoConstants.AES_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return byteArrayOf(iv.size.toByte()) + iv + ciphertext
    }

    private fun decryptWithKeystore(alias: String, blob: ByteArray): ByteArray {
        require(blob.size > 2) { "Corrupted wrapped master key" }
        val ivLen = blob[0].toInt() and 0xFF
        val iv = blob.copyOfRange(1, 1 + ivLen)
        val ciphertext = blob.copyOfRange(1 + ivLen, blob.size)
        val key = getOrCreateKeystoreKey(alias)
        val cipher = Cipher.getInstance(CryptoConstants.AES_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(CryptoConstants.GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(ciphertext)
    }
}
