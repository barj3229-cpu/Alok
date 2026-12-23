package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val emailVerified: Boolean = false,
    val cloudUsedBytes: Long = 0L,
    val photoCount: Long = 0L,
    val videoCount: Long = 0L,
    val fileCount: Long = 0L,
    val recoveryConfigured: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudVaultFolder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val category: String = "ALL",
    val colorHex: String = "#8B5CF6",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudVaultFile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val mediaType: String = "DOCUMENT",
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val folderId: String = "",
    val sha256Hex: String = "",
    val encryptedDekBase64: String = "",
    val chunkCount: Long = 0L,
    val storageBackend: String = "LOCAL_ONLY",
    val cloudStoragePath: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudVaultBackup(
    @DocumentId val id: String = "",
    val userId: String = "",
    val label: String = "",
    val fileIds: List<String> = emptyList(),
    val totalBytes: Long = 0L,
    val itemCount: Long = 0L,
    val status: String = "COMPLETED",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudVaultChunk(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fileId: String = "",
    val chunkIndex: Long = 0L,
    val totalChunks: Long = 1L,
    val ciphertextBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudUserRecovery(
    @DocumentId val id: String = "",
    val userId: String = "",
    val wrappedMasterKeyBase64: String = "",
    val saltBase64: String = "",
    val ivBase64: String = "",
    val iterations: Long = 120_000L,
    val kdfAlgorithm: String = "PBKDF2WithHmacSHA256",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
