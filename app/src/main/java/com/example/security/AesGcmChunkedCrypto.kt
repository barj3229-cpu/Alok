package com.example.security

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptionResult(
    val fileId: String,
    val plaintextSizeBytes: Long,
    val encryptedSizeBytes: Long,
    val chunkCount: Int,
    val sha256Hex: String,
    val wrappedDekBase64: String
)

data class VaultFileHeader(
    val version: Byte,
    val noncePrefix: ByteArray,
    val chunkSize: Int,
    val totalChunks: Int,
    val plaintextLength: Long
)

/**
 * Pure JVM + Android-compatible AES-256-GCM streaming chunked encryption engine.
 *
 * Security invariants:
 * - Every file uses a fresh random 256-bit Data Encryption Key (DEK).
 * - The DEK is wrapped (AES-256-GCM) with the Vault Master Key and stored strictly in metadata,
 *   never appended in plaintext to the encrypted file.
 * - Each chunk uses a unique 12-byte IV = random 8-byte file noncePrefix || 4-byte chunkIndex.
 * - Each chunk authenticates Associated Data (AAD) = fileId || chunkIndex || isFinalChunk,
 *   preventing reordering, truncation, extension, or cross-file chunk swapping.
 */
object AesGcmChunkedCrypto {

    private val secureRandom = SecureRandom()

    fun generateRandomKey(): ByteArray {
        val key = ByteArray(CryptoConstants.KEY_SIZE_BYTES)
        secureRandom.nextBytes(key)
        return key
    }

    fun generateRandomBytes(length: Int): ByteArray {
        val bytes = ByteArray(length)
        secureRandom.nextBytes(bytes)
        return bytes
    }

    /** Wraps a raw DEK using the Vault Master Key (AES-256-GCM). Output format: 12B IV || ciphertext+tag. */
    fun wrapKey(masterKey: ByteArray, dataKey: ByteArray, aad: String): String {
        val iv = generateRandomBytes(CryptoConstants.GCM_IV_LENGTH_BYTES)
        val cipher = Cipher.getInstance(CryptoConstants.AES_TRANSFORMATION)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(masterKey, CryptoConstants.KEY_ALGORITHM),
            GCMParameterSpec(CryptoConstants.GCM_TAG_LENGTH_BITS, iv)
        )
        cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
        val encrypted = cipher.doFinal(dataKey)
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return PureBase64.encode(combined)
    }

    /** Unwraps a previously wrapped DEK using the Vault Master Key. Throws GeneralSecurityException if tampered. */
    fun unwrapKey(masterKey: ByteArray, wrappedBase64: String, aad: String): ByteArray {
        val combined = PureBase64.decode(wrappedBase64)
        if (combined.size <= CryptoConstants.GCM_IV_LENGTH_BYTES + CryptoConstants.GCM_TAG_LENGTH_BYTES) {
            throw GeneralSecurityException("Wrapped key payload is truncated or corrupted")
        }
        val iv = combined.copyOfRange(0, CryptoConstants.GCM_IV_LENGTH_BYTES)
        val ciphertext = combined.copyOfRange(CryptoConstants.GCM_IV_LENGTH_BYTES, combined.size)
        val cipher = Cipher.getInstance(CryptoConstants.AES_TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(masterKey, CryptoConstants.KEY_ALGORITHM),
            GCMParameterSpec(CryptoConstants.GCM_TAG_LENGTH_BITS, iv)
        )
        cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
        return cipher.doFinal(ciphertext)
    }

    /** Encrypts small in-memory payloads (e.g., thumbnails) with a single AES-256-GCM operation. */
    fun encryptBytes(keyBytes: ByteArray, plaintext: ByteArray, aad: String): ByteArray {
        val iv = generateRandomBytes(CryptoConstants.GCM_IV_LENGTH_BYTES)
        val cipher = Cipher.getInstance(CryptoConstants.AES_TRANSFORMATION)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keyBytes, CryptoConstants.KEY_ALGORITHM),
            GCMParameterSpec(CryptoConstants.GCM_TAG_LENGTH_BITS, iv)
        )
        cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
        val ciphertext = cipher.doFinal(plaintext)
        return iv + ciphertext
    }

    /** Decrypts a payload produced by [encryptBytes], verifying tag and AAD before returning plaintext. */
    fun decryptBytes(keyBytes: ByteArray, blob: ByteArray, aad: String): ByteArray {
        if (blob.size <= CryptoConstants.GCM_IV_LENGTH_BYTES + CryptoConstants.GCM_TAG_LENGTH_BYTES) {
            throw GeneralSecurityException("Encrypted blob is truncated or corrupted")
        }
        val iv = blob.copyOfRange(0, CryptoConstants.GCM_IV_LENGTH_BYTES)
        val ciphertext = blob.copyOfRange(CryptoConstants.GCM_IV_LENGTH_BYTES, blob.size)
        val cipher = Cipher.getInstance(CryptoConstants.AES_TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(keyBytes, CryptoConstants.KEY_ALGORITHM),
            GCMParameterSpec(CryptoConstants.GCM_TAG_LENGTH_BITS, iv)
        )
        cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
        return cipher.doFinal(ciphertext)
    }

    /**
     * Streams plaintext from [input] into AES-256-GCM authenticated chunks written to [outputFile].
     * Computes SHA-256 of the plaintext simultaneously so duplicate detection works without extra reads.
     */
    fun encryptStreamToFile(
        input: InputStream,
        outputFile: File,
        masterKey: ByteArray,
        fileId: String,
        chunkSize: Int = CryptoConstants.DEFAULT_CHUNK_SIZE_BYTES,
        onProgress: (bytesProcessed: Long) -> Unit = {}
    ): EncryptionResult {
        require(chunkSize in 1024..(4 * 1024 * 1024)) { "Invalid chunk size: $chunkSize" }
        val dek = generateRandomKey()
        val secretKey: SecretKey = SecretKeySpec(dek, CryptoConstants.KEY_ALGORITHM)
        val noncePrefix = generateRandomBytes(CryptoConstants.NONCE_PREFIX_BYTES)
        val digest = MessageDigest.getInstance("SHA-256")

        outputFile.parentFile?.mkdirs()
        var plaintextTotal = 0L
        var chunkIndex = 0

        try {
            RandomAccessFile(outputFile, "rw").use { raf ->
                raf.setLength(0L)
                // Reserve fixed header bytes; rewrite with exact chunkCount & plaintextLength on completion
                raf.write(ByteArray(CryptoConstants.HEADER_SIZE_BYTES))

                val buffer = ByteArray(chunkSize)
                val nextBuffer = ByteArray(chunkSize)

                var currentLen = readFully(input, buffer)
                if (currentLen == 0) {
                    // Empty file still gets 1 authenticated empty final chunk
                    val encryptedChunk = encryptChunk(secretKey, noncePrefix, fileId, 0, true, ByteArray(0))
                    raf.writeInt(encryptedChunk.size)
                    raf.write(encryptedChunk)
                    chunkIndex = 1
                } else {
                    while (currentLen > 0) {
                        val nextLen = readFully(input, nextBuffer)
                        val isFinal = nextLen == 0
                        val chunkPlain = if (currentLen == buffer.size) buffer else buffer.copyOf(currentLen)
                        digest.update(chunkPlain)
                        plaintextTotal += currentLen

                        val encryptedChunk = encryptChunk(
                            secretKey = secretKey,
                            noncePrefix = noncePrefix,
                            fileId = fileId,
                            chunkIndex = chunkIndex,
                            isFinal = isFinal,
                            plaintextChunk = chunkPlain
                        )
                        raf.writeInt(encryptedChunk.size)
                        raf.write(encryptedChunk)
                        chunkIndex++
                        onProgress(plaintextTotal)

                        if (!isFinal) {
                            System.arraycopy(nextBuffer, 0, buffer, 0, nextLen)
                        }
                        currentLen = nextLen
                    }
                }

                // Write authenticated header fields at offset 0
                val headerBytes = encodeHeader(
                    VaultFileHeader(
                        version = CryptoConstants.FORMAT_VERSION,
                        noncePrefix = noncePrefix,
                        chunkSize = chunkSize,
                        totalChunks = chunkIndex,
                        plaintextLength = plaintextTotal
                    )
                )
                raf.seek(0L)
                raf.write(headerBytes)
            }

            val wrappedDek = wrapKey(masterKey, dek, aad = "dek:$fileId")
            return EncryptionResult(
                fileId = fileId,
                plaintextSizeBytes = plaintextTotal,
                encryptedSizeBytes = outputFile.length(),
                chunkCount = chunkIndex,
                sha256Hex = digest.digest().toHex(),
                wrappedDekBase64 = wrappedDek
            )
        } finally {
            dek.fill(0)
        }
    }

    /** Decrypts an entire encrypted file to [output] while verifying every chunk's GCM tag and AAD. */
    fun decryptFileToStream(
        encryptedFile: File,
        output: OutputStream,
        masterKey: ByteArray,
        fileId: String,
        wrappedDekBase64: String,
        onProgress: (bytesProcessed: Long) -> Unit = {}
    ): Long {
        val dek = unwrapKey(masterKey, wrappedDekBase64, aad = "dek:$fileId")
        val secretKey: SecretKey = SecretKeySpec(dek, CryptoConstants.KEY_ALGORITHM)
        var writtenTotal = 0L

        try {
            RandomAccessFile(encryptedFile, "r").use { raf ->
                val header = readHeader(raf)
                for (index in 0 until header.totalChunks) {
                    val cipherLen = raf.readInt()
                    if (cipherLen < CryptoConstants.GCM_TAG_LENGTH_BYTES || cipherLen > header.chunkSize + CryptoConstants.GCM_TAG_LENGTH_BYTES + 16) {
                        throw GeneralSecurityException("Corrupted chunk length at index $index")
                    }
                    val encryptedChunk = ByteArray(cipherLen)
                    raf.readFully(encryptedChunk)
                    val isFinal = (index == header.totalChunks - 1)
                    val plaintextChunk = decryptChunk(
                        secretKey = secretKey,
                        noncePrefix = header.noncePrefix,
                        fileId = fileId,
                        chunkIndex = index,
                        isFinal = isFinal,
                        encryptedChunk = encryptedChunk
                    )
                    output.write(plaintextChunk)
                    writtenTotal += plaintextChunk.size
                    onProgress(writtenTotal)
                }
                if (raf.filePointer != raf.length()) {
                    throw GeneralSecurityException("Unexpected trailing bytes detected in encrypted file")
                }
            }
            if (writtenTotal != readPlaintextLength(encryptedFile)) {
                throw GeneralSecurityException("Decrypted length mismatch; file may be tampered")
            }
            return writtenTotal
        } finally {
            dek.fill(0)
        }
    }

    /** Convenience helper for decrypting small images/text files into memory. */
    fun decryptFileToBytes(
        encryptedFile: File,
        masterKey: ByteArray,
        fileId: String,
        wrappedDekBase64: String
    ): ByteArray {
        val out = ByteArrayOutputStream()
        decryptFileToStream(encryptedFile, out, masterKey, fileId, wrappedDekBase64)
        return out.toByteArray()
    }

    /** Reads only the header to get plaintext length (safe before decryption). */
    fun readPlaintextLength(encryptedFile: File): Long {
        RandomAccessFile(encryptedFile, "r").use { raf ->
            return readHeader(raf).plaintextLength
        }
    }

    /**
     * Random-access chunk decryption used by [EncryptedMediaDataSource] for zero-plaintext-on-disk video playback.
     */
    fun buildChunkOffsetIndex(encryptedFile: File): Pair<VaultFileHeader, LongArray> {
        RandomAccessFile(encryptedFile, "r").use { raf ->
            val header = readHeader(raf)
            val offsets = LongArray(header.totalChunks)
            for (i in 0 until header.totalChunks) {
                offsets[i] = raf.filePointer
                val len = raf.readInt()
                if (len < CryptoConstants.GCM_TAG_LENGTH_BYTES || raf.filePointer + len > raf.length()) {
                    throw GeneralSecurityException("Corrupted encrypted chunk index at $i")
                }
                raf.seek(raf.filePointer + len)
            }
            return header to offsets
        }
    }

    fun decryptSingleChunkAt(
        raf: RandomAccessFile,
        header: VaultFileHeader,
        chunkOffsets: LongArray,
        dekKey: SecretKey,
        fileId: String,
        chunkIndex: Int
    ): ByteArray {
        synchronized(raf) {
            raf.seek(chunkOffsets[chunkIndex])
            val len = raf.readInt()
            val ciphertext = ByteArray(len)
            raf.readFully(ciphertext)
            return decryptChunk(
                secretKey = dekKey,
                noncePrefix = header.noncePrefix,
                fileId = fileId,
                chunkIndex = chunkIndex,
                isFinal = (chunkIndex == header.totalChunks - 1),
                encryptedChunk = ciphertext
            )
        }
    }

    private fun encryptChunk(
        secretKey: SecretKey,
        noncePrefix: ByteArray,
        fileId: String,
        chunkIndex: Int,
        isFinal: Boolean,
        plaintextChunk: ByteArray
    ): ByteArray {
        val iv = deriveChunkIv(noncePrefix, chunkIndex)
        val aad = buildChunkAad(fileId, chunkIndex, isFinal)
        val cipher = Cipher.getInstance(CryptoConstants.AES_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(CryptoConstants.GCM_TAG_LENGTH_BITS, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(plaintextChunk)
    }

    private fun decryptChunk(
        secretKey: SecretKey,
        noncePrefix: ByteArray,
        fileId: String,
        chunkIndex: Int,
        isFinal: Boolean,
        encryptedChunk: ByteArray
    ): ByteArray {
        val iv = deriveChunkIv(noncePrefix, chunkIndex)
        val aad = buildChunkAad(fileId, chunkIndex, isFinal)
        val cipher = Cipher.getInstance(CryptoConstants.AES_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(CryptoConstants.GCM_TAG_LENGTH_BITS, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(encryptedChunk)
    }

    private fun deriveChunkIv(noncePrefix: ByteArray, chunkIndex: Int): ByteArray =
        ByteBuffer.allocate(CryptoConstants.GCM_IV_LENGTH_BYTES)
            .put(noncePrefix)
            .putInt(chunkIndex)
            .array()

    private fun buildChunkAad(fileId: String, chunkIndex: Int, isFinal: Boolean): ByteArray {
        val idBytes = fileId.toByteArray(StandardCharsets.UTF_8)
        return ByteBuffer.allocate(idBytes.size + 5)
            .put(idBytes)
            .putInt(chunkIndex)
            .put(if (isFinal) 1.toByte() else 0.toByte())
            .array()
    }

    private fun encodeHeader(header: VaultFileHeader): ByteArray =
        ByteBuffer.allocate(CryptoConstants.HEADER_SIZE_BYTES)
            .put(CryptoConstants.MAGIC_HEADER)
            .put(header.version)
            .put(header.noncePrefix)
            .putInt(header.chunkSize)
            .putInt(header.totalChunks)
            .putLong(header.plaintextLength)
            .array()

    private fun readHeader(raf: RandomAccessFile): VaultFileHeader {
        if (raf.length() < CryptoConstants.HEADER_SIZE_BYTES) {
            throw GeneralSecurityException("Encrypted file is smaller than VaultX header")
        }
        val bytes = ByteArray(CryptoConstants.HEADER_SIZE_BYTES)
        raf.seek(0L)
        raf.readFully(bytes)
        val buf = ByteBuffer.wrap(bytes)
        val magic = ByteArray(4)
        buf.get(magic)
        if (!magic.contentEquals(CryptoConstants.MAGIC_HEADER)) {
            throw GeneralSecurityException("Invalid VaultX file signature")
        }
        val version = buf.get()
        if (version != CryptoConstants.FORMAT_VERSION) {
            throw GeneralSecurityException("Unsupported VaultX format version: $version")
        }
        val noncePrefix = ByteArray(CryptoConstants.NONCE_PREFIX_BYTES)
        buf.get(noncePrefix)
        val chunkSize = buf.int
        val totalChunks = buf.int
        val plaintextLength = buf.long
        if (chunkSize <= 0 || totalChunks <= 0 || plaintextLength < 0L) {
            throw GeneralSecurityException("Corrupted VaultX header values")
        }
        return VaultFileHeader(version, noncePrefix, chunkSize, totalChunks, plaintextLength)
    }

    private fun readFully(input: InputStream, target: ByteArray): Int {
        var total = 0
        while (total < target.size) {
            val read = input.read(target, total, target.size - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}

/**
 * Minimal pure-Kotlin RFC-4648 Base64 codec so cryptographic helpers work identically
 * on Android API 24+ and in local JVM unit tests without android.util.Base64 stubs.
 */
object PureBase64 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val DECODE_TABLE = IntArray(128) { -1 }.apply {
        ALPHABET.forEachIndexed { idx, ch -> this[ch.code] = idx }
        this['='.code] = 0
    }

    fun encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(ALPHABET[(triple ushr 18) and 0x3F])
            sb.append(ALPHABET[(triple ushr 12) and 0x3F])
            sb.append(if (i + 1 < data.size) ALPHABET[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (i + 2 < data.size) ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    fun decode(input: String): ByteArray {
        val clean = input.filterNot { it == '\n' || it == '\r' || it == ' ' }
        if (clean.isEmpty()) return ByteArray(0)
        require(clean.length % 4 == 0) { "Invalid Base64 length" }
        val padding = when {
            clean.endsWith("==") -> 2
            clean.endsWith("=") -> 1
            else -> 0
        }
        val outLen = (clean.length / 4) * 3 - padding
        val out = ByteArray(outLen)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = DECODE_TABLE.getOrElse(clean[i].code) { -1 }
            val c1 = DECODE_TABLE.getOrElse(clean[i + 1].code) { -1 }
            val c2 = DECODE_TABLE.getOrElse(clean[i + 2].code) { -1 }
            val c3 = DECODE_TABLE.getOrElse(clean[i + 3].code) { -1 }
            require(c0 >= 0 && c1 >= 0 && c2 >= 0 && c3 >= 0) { "Invalid Base64 character" }
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            if (outIdx < outLen) out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (outIdx < outLen) out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            if (outIdx < outLen) out[outIdx++] = (triple and 0xFF).toByte()
            i += 4
        }
        return out
    }
}
