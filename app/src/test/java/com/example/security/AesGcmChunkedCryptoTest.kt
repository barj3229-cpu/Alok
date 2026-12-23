package com.example.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.spec.SecretKeySpec

class AesGcmChunkedCryptoTest {

    @Test
    fun encryptAndDecryptMultiChunkStreamRoundTrip() {
        val masterKey = AesGcmChunkedCrypto.generateRandomKey()
        val plaintext = ByteArray(150_000).also { SecureRandom().nextBytes(it) } // > 2 chunks at 64 KB
        val tempFile = File.createTempFile("vx_test_enc", ".enc")
        try {
            val enc = AesGcmChunkedCrypto.encryptStreamToFile(
                input = ByteArrayInputStream(plaintext),
                outputFile = tempFile,
                masterKey = masterKey,
                fileId = "file_multi_1",
                chunkSize = 64 * 1024
            )
            assertEquals(3, enc.chunkCount)
            assertEquals(plaintext.size.toLong(), enc.plaintextSizeBytes)
            assertEquals(64, enc.sha256Hex.length)

            val out = ByteArrayOutputStream()
            val decryptedLen = AesGcmChunkedCrypto.decryptFileToStream(
                encryptedFile = tempFile,
                output = out,
                masterKey = masterKey,
                fileId = "file_multi_1",
                wrappedDekBase64 = enc.wrappedDekBase64
            )
            assertEquals(plaintext.size.toLong(), decryptedLen)
            assertArrayEquals(plaintext, out.toByteArray())
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun encryptEmptyFileRoundTrip() {
        val masterKey = AesGcmChunkedCrypto.generateRandomKey()
        val tempFile = File.createTempFile("vx_test_empty", ".enc")
        try {
            val enc = AesGcmChunkedCrypto.encryptStreamToFile(
                input = ByteArrayInputStream(ByteArray(0)),
                outputFile = tempFile,
                masterKey = masterKey,
                fileId = "file_empty"
            )
            assertEquals(1, enc.chunkCount)
            val plain = AesGcmChunkedCrypto.decryptFileToBytes(
                tempFile, masterKey, "file_empty", enc.wrappedDekBase64
            )
            assertEquals(0, plain.size)
        } finally {
            tempFile.delete()
        }
    }

    @Test(expected = GeneralSecurityException::class)
    fun tamperedCiphertextFailsAuthentication() {
        val masterKey = AesGcmChunkedCrypto.generateRandomKey()
        val plaintext = "Top secret VaultX payload".toByteArray()
        val tempFile = File.createTempFile("vx_test_tamper", ".enc")
        try {
            val enc = AesGcmChunkedCrypto.encryptStreamToFile(
                input = ByteArrayInputStream(plaintext),
                outputFile = tempFile,
                masterKey = masterKey,
                fileId = "file_tamper"
            )
            val bytes = tempFile.readBytes()
            bytes[bytes.lastIndex - 4] = (bytes[bytes.lastIndex - 4].toInt() xor 0xFF).toByte()
            tempFile.writeBytes(bytes)

            AesGcmChunkedCrypto.decryptFileToBytes(
                tempFile, masterKey, "file_tamper", enc.wrappedDekBase64
            )
        } finally {
            tempFile.delete()
        }
    }

    @Test(expected = GeneralSecurityException::class)
    fun wrongFileIdAadFailsAuthentication() {
        val masterKey = AesGcmChunkedCrypto.generateRandomKey()
        val plaintext = "Bound to file_alpha".toByteArray()
        val tempFile = File.createTempFile("vx_test_aad", ".enc")
        try {
            val enc = AesGcmChunkedCrypto.encryptStreamToFile(
                input = ByteArrayInputStream(plaintext),
                outputFile = tempFile,
                masterKey = masterKey,
                fileId = "file_alpha"
            )
            AesGcmChunkedCrypto.decryptFileToBytes(
                tempFile, masterKey, "file_beta", enc.wrappedDekBase64
            )
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun recoveryKeyWrapsAndUnwrapsMasterKey() {
        val masterKey = AesGcmChunkedCrypto.generateRandomKey()
        val recoveryKey = RecoveryKeyManager.generateRecoveryKey()
        assertTrue(recoveryKey.length >= 24)

        val bundle = RecoveryKeyManager.wrapMasterKey(masterKey, recoveryKey)
        val recovered = RecoveryKeyManager.unwrapMasterKey(bundle, recoveryKey.lowercase())
        assertArrayEquals(masterKey, recovered)

        var failed = false
        try {
            RecoveryKeyManager.unwrapMasterKey(bundle, "AAAA-BBBB-CCCC-DDDD-EEEE-FFFF")
        } catch (_: GeneralSecurityException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun randomAccessChunkDecryptionMatchesOriginal() {
        val masterKey = AesGcmChunkedCrypto.generateRandomKey()
        val plaintext = ByteArray(10_000).also { SecureRandom().nextBytes(it) }
        val tempFile = File.createTempFile("vx_test_chunk_idx", ".enc")
        try {
            val enc = AesGcmChunkedCrypto.encryptStreamToFile(
                input = ByteArrayInputStream(plaintext),
                outputFile = tempFile,
                masterKey = masterKey,
                fileId = "file_vid",
                chunkSize = 4096
            )
            val (header, offsets) = AesGcmChunkedCrypto.buildChunkOffsetIndex(tempFile)
            val rawDek = AesGcmChunkedCrypto.unwrapKey(masterKey, enc.wrappedDekBase64, "dek:file_vid")
            val dekKey = SecretKeySpec(rawDek, CryptoConstants.KEY_ALGORITHM)
            java.io.RandomAccessFile(tempFile, "r").use { raf ->
                val chunk1 = AesGcmChunkedCrypto.decryptSingleChunkAt(raf, header, offsets, dekKey, "file_vid", 1)
                assertArrayEquals(plaintext.copyOfRange(4096, 8192), chunk1)
            }
            assertNotEquals(0, header.noncePrefix.count { it.toInt() != 0 })
        } finally {
            tempFile.delete()
        }
    }
}
