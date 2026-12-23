package com.example.security

import android.media.MediaDataSource
import java.io.File
import java.io.RandomAccessFile
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Streams decrypted video bytes directly from AES-256-GCM encrypted chunks into Android's
 * MediaPlayer without ever writing unencrypted video data to disk.
 */
class EncryptedMediaDataSource(
    encryptedFile: File,
    masterKey: ByteArray,
    private val fileId: String,
    wrappedDekBase64: String
) : MediaDataSource() {

    private val raf = RandomAccessFile(encryptedFile, "r")
    private val header: VaultFileHeader
    private val chunkOffsets: LongArray
    private val dekKey: SecretKey
    private var cachedChunkIndex: Int = -1
    private var cachedChunkBytes: ByteArray = ByteArray(0)
    private val rawDek: ByteArray

    init {
        val (hdr, offsets) = AesGcmChunkedCrypto.buildChunkOffsetIndex(encryptedFile)
        header = hdr
        chunkOffsets = offsets
        rawDek = AesGcmChunkedCrypto.unwrapKey(masterKey, wrappedDekBase64, aad = "dek:$fileId")
        dekKey = SecretKeySpec(rawDek, CryptoConstants.KEY_ALGORITHM)
    }

    override fun getSize(): Long = header.plaintextLength

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= header.plaintextLength) return -1
        if (size == 0) return 0

        val bytesToRead = minOf(size.toLong(), header.plaintextLength - position).toInt()
        var remaining = bytesToRead
        var currentPos = position
        var destOffset = offset

        while (remaining > 0) {
            val chunkIndex = (currentPos / header.chunkSize).toInt()
            if (chunkIndex >= header.totalChunks) break
            val inChunkOffset = (currentPos % header.chunkSize).toInt()

            val chunkPlain = getOrDecryptChunk(chunkIndex)
            val available = chunkPlain.size - inChunkOffset
            if (available <= 0) break

            val copyCount = minOf(remaining, available)
            System.arraycopy(chunkPlain, inChunkOffset, buffer, destOffset, copyCount)
            currentPos += copyCount
            destOffset += copyCount
            remaining -= copyCount
        }

        val totalRead = bytesToRead - remaining
        return if (totalRead == 0) -1 else totalRead
    }

    private fun getOrDecryptChunk(chunkIndex: Int): ByteArray {
        if (chunkIndex == cachedChunkIndex) return cachedChunkBytes
        val decrypted = AesGcmChunkedCrypto.decryptSingleChunkAt(
            raf = raf,
            header = header,
            chunkOffsets = chunkOffsets,
            dekKey = dekKey,
            fileId = fileId,
            chunkIndex = chunkIndex
        )
        cachedChunkBytes.fill(0)
        cachedChunkBytes = decrypted
        cachedChunkIndex = chunkIndex
        return decrypted
    }

    override fun close() {
        cachedChunkBytes.fill(0)
        rawDek.fill(0)
        runCatching { raf.close() }
    }
}
