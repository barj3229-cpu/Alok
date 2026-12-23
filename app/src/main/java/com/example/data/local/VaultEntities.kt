package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class VaultMediaType(val label: String) {
    PHOTO("Photo"),
    VIDEO("Video"),
    DOCUMENT("Document")
}

enum class FolderCategory(val label: String) {
    ALL("All"),
    PHOTO("Photos"),
    VIDEO("Videos"),
    DOCUMENT("Documents")
}

enum class SyncStatus(val label: String) {
    LOCAL_ONLY("Local Only"),
    PENDING_UPLOAD("Pending Sync"),
    UPLOADING("Uploading"),
    SYNCED("Synced"),
    STORAGE_REQUIRED("Needs Storage"),
    ERROR("Sync Error")
}

enum class StorageBackend {
    LOCAL_ONLY,
    FIRESTORE_CHUNKS,
    CLOUD_STORAGE
}

enum class SortOption(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    NAME_ASC("Name A–Z"),
    SIZE_DESC("Largest")
}

@Entity(tableName = "vault_files")
data class VaultFileEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val vaultScope: String, // "MAIN" or "DECOY"
    val name: String,
    val mediaType: String, // VaultMediaType.name
    val mimeType: String,
    val sizeBytes: Long,
    val encryptedSizeBytes: Long,
    val durationMs: Long = 0L,
    val folderId: String? = null,
    val localEncryptedPath: String,
    val localThumbPath: String? = null,
    val wrappedDekBase64: String,
    val chunkCount: Int,
    val sha256Hex: String,
    val syncStatus: String = SyncStatus.LOCAL_ONLY.name,
    val storageBackend: String = StorageBackend.LOCAL_ONLY.name,
    val cloudStoragePath: String? = null,
    val syncError: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "vault_folders")
data class VaultFolderEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val vaultScope: String,
    val name: String,
    val category: String = FolderCategory.ALL.name,
    val colorHex: String = "#8B5CF6",
    val syncedToCloud: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_queue")
data class SyncQueueEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val fileId: String,
    val operation: String, // "UPLOAD_FILE", "UPLOAD_META", "DELETE_REMOTE"
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "backup_records")
data class BackupRecordEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val label: String,
    val itemCount: Int,
    val totalBytes: Long,
    val status: String, // "COMPLETED", "PARTIAL", "FAILED"
    val fileIdsCsv: String,
    val createdAtMs: Long = System.currentTimeMillis()
)
