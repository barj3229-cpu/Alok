package com.example.security

object CryptoConstants {
    val MAGIC_HEADER = byteArrayOf('V'.code.toByte(), 'L'.code.toByte(), 'T'.code.toByte(), 'X'.code.toByte())
    const val FORMAT_VERSION: Byte = 1
    const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
    const val KEY_ALGORITHM = "AES"
    const val KEY_SIZE_BITS = 256
    const val KEY_SIZE_BYTES = 32
    const val GCM_IV_LENGTH_BYTES = 12
    const val NONCE_PREFIX_BYTES = 8
    const val GCM_TAG_LENGTH_BITS = 128
    const val GCM_TAG_LENGTH_BYTES = 16

    // 64 KB plaintext chunks — safe memory footprint & instant random-access video seeking
    const val DEFAULT_CHUNK_SIZE_BYTES = 64 * 1024

    // Fixed header size: 4 (magic) + 1 (version) + 8 (noncePrefix) + 4 (chunkSize) + 4 (totalChunks) + 8 (plaintextLength)
    const val HEADER_SIZE_BYTES = 29

    // PBKDF2 parameters for PIN hashing and Recovery Key wrapping
    const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    const val PBKDF2_ITERATIONS = 120_000
    const val PBKDF2_SALT_BYTES = 16
    const val PBKDF2_KEY_BITS = 256

    // Max encrypted file size eligible for direct chunked Firestore backup (~650 KB ciphertext)
    const val MAX_FIRESTORE_BACKUP_BYTES = 650L * 1024L

    // Android Keystore alias protecting the device-wrapped Vault Master Keys
    const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    const val KEYSTORE_ALIAS_MAIN = "vaultx_hw_wrap_main_v1"
    const val KEYSTORE_ALIAS_DECOY = "vaultx_hw_wrap_decoy_v1"
}
