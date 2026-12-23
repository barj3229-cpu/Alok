package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.core.graphics.scale
import com.example.data.local.BackupRecordEntity
import com.example.data.local.FolderCategory
import com.example.data.local.StorageBackend
import com.example.data.local.SyncQueueEntity
import com.example.data.local.SyncStatus
import com.example.data.local.VaultDatabase
import com.example.data.local.VaultFileEntity
import com.example.data.local.VaultFolderEntity
import com.example.data.local.VaultMediaType
import com.example.data.remote.CloudVaultBackup
import com.example.data.remote.SyncWorker
import com.example.data.remote.VaultCloudRepository
import com.example.security.AesGcmChunkedCrypto
import com.example.security.CryptoConstants
import com.example.security.EncryptedMediaDataSource
import com.example.security.KeystoreManager
import com.example.security.RecoveryKeyManager
import com.example.security.VaultScope
import com.example.security.WrappedRecoveryBundle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Core VaultX repository coordinating on-device AES-256-GCM encryption, Android Keystore keys,
 * Room offline metadata, RAM-only decrypted thumbnail caching, and Firestore encrypted sync.
 *
 * Security invariants:
 * - Never deletes original gallery media automatically after import.
 * - Stores ciphertext strictly inside private app internal storage (`filesDir/vault_encrypted/`).
 * - Decoy vault uses a separate Master Key, directory, and Room scope.
 * - Clears in-memory thumbnail cache immediately whenever the vault locks or switches scope.
 */
class VaultRepository(
    private val context: Context,
    private val db: VaultDatabase,
    private val cloudRepo: VaultCloudRepository,
    val keystoreManager: KeystoreManager
) {
    private val appContext = context.applicationContext
    private val thumbnailCache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun observeFiles(uid: String, scope: VaultScope): Flow<List<VaultFileEntity>> =
        db.fileDao().observeAll(uid, scope.name)

    fun observeFolders(uid: String, scope: VaultScope): Flow<List<VaultFolderEntity>> =
        db.folderDao().observeAll(uid, scope.name)

    fun observePendingSync(uid: String): Flow<List<SyncQueueEntity>> =
        db.syncQueueDao().observePending(uid)

    fun observeLocalBackups(uid: String): Flow<List<BackupRecordEntity>> =
        db.backupRecordDao().observeAll(uid)

    fun observeCloudBackups(uid: String): Flow<List<CloudVaultBackup>> =
        cloudRepo.observeBackups(uid)

    fun clearMemoryCaches() {
        thumbnailCache.evictAll()
    }

    private fun encryptedDirFor(scope: VaultScope): File =
        File(appContext.filesDir, "vault_encrypted/${scope.dirName}").apply { mkdirs() }

    private fun thumbsDirFor(scope: VaultScope): File =
        File(appContext.filesDir, "vault_thumbs/${scope.dirName}").apply { mkdirs() }

    /**
     * Imports a user-selected Photo/Video/Document from Android Photo Picker or SAF into VaultX.
     * Streams directly through AES-256-GCM chunked encryption without copying plaintext to disk.
     */
    suspend fun importUri(
        uid: String,
        scope: VaultScope,
        uri: Uri,
        forcedType: VaultMediaType? = null,
        folderId: String? = null,
        queueCloudUpload: Boolean = true,
        onProgress: (Float) -> Unit = {}
    ): Result<VaultFileEntity> = withContext(Dispatchers.IO) {
        val masterKey = keystoreManager.getOrCreateMasterKey(scope)
        val fileId = "vx_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val encFile = File(encryptedDirFor(scope), "$fileId.enc")
        try {
            val resolver = appContext.contentResolver
            val (displayName, reportedSize) = queryDisplayNameAndSize(uri)
            val mimeType = resolver.getType(uri) ?: guessMimeType(displayName, forcedType)
            val mediaType = forcedType ?: inferMediaType(mimeType)

            val encResult = resolver.openInputStream(uri)?.use { input ->
                AesGcmChunkedCrypto.encryptStreamToFile(
                    input = input,
                    outputFile = encFile,
                    masterKey = masterKey,
                    fileId = fileId,
                    onProgress = { processed ->
                        if (reportedSize > 0L) {
                            onProgress((processed.toFloat() / reportedSize.toFloat()).coerceIn(0f, 0.9f))
                        }
                    }
                )
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected file."))

            // Duplicate check inside same vault scope
            val duplicate = db.fileDao().findByHash(uid, scope.name, encResult.sha256Hex)
            if (duplicate != null) {
                encFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("\"$displayName\" is already stored in your vault.")
                )
            }

            // Generate encrypted thumbnail + duration without exposing media outside private storage
            var durationMs = 0L
            var thumbPath: String? = null
            if (mediaType == VaultMediaType.PHOTO || mediaType == VaultMediaType.VIDEO) {
                val (thumbBytes, vidDuration) = extractThumbnailAndDuration(uri, mediaType)
                durationMs = vidDuration
                if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                    val encThumb = AesGcmChunkedCrypto.encryptBytes(masterKey, thumbBytes, aad = "thumb:$fileId")
                    val tf = File(thumbsDirFor(scope), "$fileId.tenc")
                    tf.writeBytes(encThumb)
                    thumbPath = tf.absolutePath
                }
            }

            val initialSync = when {
                scope == VaultScope.DECOY -> SyncStatus.LOCAL_ONLY
                !queueCloudUpload -> SyncStatus.LOCAL_ONLY
                encResult.encryptedSizeBytes > CryptoConstants.MAX_FIRESTORE_BACKUP_BYTES -> SyncStatus.STORAGE_REQUIRED
                else -> SyncStatus.PENDING_UPLOAD
            }
            val syncError = if (initialSync == SyncStatus.STORAGE_REQUIRED) {
                "Saved encrypted locally. Enable Firebase Cloud Storage for files over 650 KB."
            } else null

            val entity = VaultFileEntity(
                id = fileId,
                ownerUid = uid,
                vaultScope = scope.name,
                name = displayName.take(255),
                mediaType = mediaType.name,
                mimeType = mimeType.take(128),
                sizeBytes = encResult.plaintextSizeBytes,
                encryptedSizeBytes = encResult.encryptedSizeBytes,
                durationMs = durationMs,
                folderId = folderId,
                localEncryptedPath = encFile.absolutePath,
                localThumbPath = thumbPath,
                wrappedDekBase64 = encResult.wrappedDekBase64,
                chunkCount = encResult.chunkCount,
                sha256Hex = encResult.sha256Hex,
                syncStatus = initialSync.name,
                storageBackend = StorageBackend.LOCAL_ONLY.name,
                syncError = syncError
            )

            db.fileDao().upsert(entity)
            if (scope == VaultScope.MAIN && queueCloudUpload) {
                db.syncQueueDao().enqueue(
                    SyncQueueEntity(
                        id = "q_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                        ownerUid = uid,
                        fileId = fileId,
                        operation = "UPLOAD_FILE"
                    )
                )
                SyncWorker.enqueue(appContext)
            }
            onProgress(1f)
            Result.success(entity)
        } catch (e: CancellationException) {
            encFile.delete()
            throw e
        } catch (e: Exception) {
            encFile.delete()
            Result.failure(e)
        } finally {
            masterKey.fill(0)
        }
    }

    suspend fun loadDecryptedThumbnail(entity: VaultFileEntity): Bitmap? = withContext(Dispatchers.IO) {
        thumbnailCache.get(entity.id)?.let { return@withContext it }
        val thumbFile = entity.localThumbPath?.let { File(it) } ?: return@withContext null
        if (!thumbFile.exists()) return@withContext null
        val scope = if (entity.vaultScope == VaultScope.DECOY.name) VaultScope.DECOY else VaultScope.MAIN
        val masterKey = keystoreManager.getOrCreateMasterKey(scope)
        try {
            val encrypted = thumbFile.readBytes()
            val plain = AesGcmChunkedCrypto.decryptBytes(masterKey, encrypted, aad = "thumb:${entity.id}")
            val bmp = BitmapFactory.decodeByteArray(plain, 0, plain.size)
            if (bmp != null) thumbnailCache.put(entity.id, bmp)
            bmp
        } catch (_: Exception) {
            null
        } finally {
            masterKey.fill(0)
        }
    }

    suspend fun decryptFileToBytes(entity: VaultFileEntity): Result<ByteArray> = withContext(Dispatchers.IO) {
        val encFile = File(entity.localEncryptedPath)
        if (!encFile.exists()) {
            return@withContext Result.failure(IllegalStateException("Encrypted file is missing on this device."))
        }
        val scope = if (entity.vaultScope == VaultScope.DECOY.name) VaultScope.DECOY else VaultScope.MAIN
        val masterKey = keystoreManager.getOrCreateMasterKey(scope)
        try {
            val bytes = AesGcmChunkedCrypto.decryptFileToBytes(
                encryptedFile = encFile,
                masterKey = masterKey,
                fileId = entity.id,
                wrappedDekBase64 = entity.wrappedDekBase64
            )
            Result.success(bytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            masterKey.fill(0)
        }
    }

    fun openEncryptedVideoDataSource(entity: VaultFileEntity): Result<EncryptedMediaDataSource> {
        val encFile = File(entity.localEncryptedPath)
        if (!encFile.exists()) {
            return Result.failure(IllegalStateException("Encrypted video file not found locally."))
        }
        val scope = if (entity.vaultScope == VaultScope.DECOY.name) VaultScope.DECOY else VaultScope.MAIN
        val masterKey = keystoreManager.getOrCreateMasterKey(scope)
        return try {
            val source = EncryptedMediaDataSource(
                encryptedFile = encFile,
                masterKey = masterKey,
                fileId = entity.id,
                wrappedDekBase64 = entity.wrappedDekBase64
            )
            Result.success(source)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            masterKey.fill(0)
        }
    }

    suspend fun exportToUri(entity: VaultFileEntity, destinationUri: Uri): Result<Long> =
        withContext(Dispatchers.IO) {
            val encFile = File(entity.localEncryptedPath)
            if (!encFile.exists()) {
                return@withContext Result.failure(IllegalStateException("Encrypted file not found on device."))
            }
            val scope = if (entity.vaultScope == VaultScope.DECOY.name) VaultScope.DECOY else VaultScope.MAIN
            val masterKey = keystoreManager.getOrCreateMasterKey(scope)
            try {
                val written = appContext.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    AesGcmChunkedCrypto.decryptFileToStream(
                        encryptedFile = encFile,
                        output = out,
                        masterKey = masterKey,
                        fileId = entity.id,
                        wrappedDekBase64 = entity.wrappedDekBase64
                    )
                } ?: return@withContext Result.failure(IllegalStateException("Cannot write to destination."))
                Result.success(written)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                masterKey.fill(0)
            }
        }

    suspend fun createFolder(
        uid: String,
        scope: VaultScope,
        name: String,
        category: FolderCategory,
        colorHex: String
    ): Result<VaultFolderEntity> = withContext(Dispatchers.IO) {
        val clean = name.trim().take(80)
        if (clean.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Folder name cannot be empty."))
        val folder = VaultFolderEntity(
            id = "fld_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            ownerUid = uid,
            vaultScope = scope.name,
            name = clean,
            category = category.name,
            colorHex = colorHex
        )
        db.folderDao().upsert(folder)
        if (scope == VaultScope.MAIN) {
            cloudRepo.upsertFolder(folder).onSuccess {
                db.folderDao().upsert(folder.copy(syncedToCloud = true))
            }
        }
        Result.success(folder)
    }

    suspend fun renameFolder(folder: VaultFolderEntity, newName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val clean = newName.trim().take(80)
            if (clean.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Name cannot be empty."))
            db.folderDao().rename(folder.id, clean, System.currentTimeMillis())
            if (folder.vaultScope == VaultScope.MAIN.name) {
                cloudRepo.upsertFolder(folder.copy(name = clean))
            }
            Result.success(Unit)
        }

    suspend fun deleteFolder(folder: VaultFolderEntity): Result<Unit> = withContext(Dispatchers.IO) {
        db.fileDao().detachFolder(folder.id)
        db.folderDao().deleteById(folder.id)
        if (folder.vaultScope == VaultScope.MAIN.name) {
            cloudRepo.deleteFolder(folder.id)
        }
        Result.success(Unit)
    }

    suspend fun renameFile(entity: VaultFileEntity, newName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val clean = newName.trim().take(255)
            if (clean.isEmpty()) return@withContext Result.failure(IllegalArgumentException("File name cannot be empty."))
            db.fileDao().rename(entity.id, clean, System.currentTimeMillis())
            if (entity.vaultScope == VaultScope.MAIN.name) {
                db.syncQueueDao().enqueue(
                    SyncQueueEntity(
                        id = "q_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                        ownerUid = entity.ownerUid,
                        fileId = entity.id,
                        operation = "UPLOAD_FILE"
                    )
                )
                SyncWorker.enqueue(appContext)
            }
            Result.success(Unit)
        }

    suspend fun moveFileToFolder(entity: VaultFileEntity, folderId: String?): Result<Unit> =
        withContext(Dispatchers.IO) {
            db.fileDao().moveToFolder(entity.id, folderId, System.currentTimeMillis())
            if (entity.vaultScope == VaultScope.MAIN.name) {
                db.syncQueueDao().enqueue(
                    SyncQueueEntity(
                        id = "q_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                        ownerUid = entity.ownerUid,
                        fileId = entity.id,
                        operation = "UPLOAD_FILE"
                    )
                )
                SyncWorker.enqueue(appContext)
            }
            Result.success(Unit)
        }

    suspend fun deleteFile(entity: VaultFileEntity, alsoDeleteCloud: Boolean = true): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching { File(entity.localEncryptedPath).delete() }
            entity.localThumbPath?.let { runCatching { File(it).delete() } }
            thumbnailCache.remove(entity.id)
            db.syncQueueDao().deleteByFileId(entity.id)
            db.fileDao().deleteById(entity.id)
            if (alsoDeleteCloud && entity.vaultScope == VaultScope.MAIN.name) {
                val res = cloudRepo.deleteRemoteFile(entity.id)
                if (res.isFailure) {
                    db.syncQueueDao().enqueue(
                        SyncQueueEntity(
                            id = "q_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                            ownerUid = entity.ownerUid,
                            fileId = entity.id,
                            operation = "DELETE_REMOTE"
                        )
                    )
                    SyncWorker.enqueue(appContext)
                }
            }
            Result.success(Unit)
        }

    suspend fun syncAllNow(
        uid: String,
        displayName: String,
        email: String,
        emailVerified: Boolean,
        recoveryConfigured: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        val mainFiles = db.fileDao().listMainFiles(uid)
        val mainFolders = db.folderDao().listMainFolders(uid)

        mainFolders.forEach { folder ->
            cloudRepo.upsertFolder(folder).onSuccess {
                db.folderDao().upsert(folder.copy(syncedToCloud = true))
            }
        }

        var syncedCount = 0
        var storageNeeded = 0
        var failedCount = 0
        var cloudBytes = 0L

        for (file in mainFiles) {
            val res = cloudRepo.uploadEncryptedFile(file)
            res.onSuccess { backend ->
                if (backend == StorageBackend.FIRESTORE_CHUNKS) {
                    syncedCount++
                    cloudBytes += file.encryptedSizeBytes
                    db.fileDao().updateSyncState(
                        file.id, SyncStatus.SYNCED.name, backend.name, null, System.currentTimeMillis()
                    )
                } else {
                    storageNeeded++
                    db.fileDao().updateSyncState(
                        file.id,
                        SyncStatus.STORAGE_REQUIRED.name,
                        StorageBackend.LOCAL_ONLY.name,
                        "Exceeds 650 KB Firestore limit; enable Firebase Storage for large binary sync.",
                        System.currentTimeMillis()
                    )
                }
                db.syncQueueDao().deleteByFileId(file.id)
            }.onFailure { err ->
                failedCount++
                db.fileDao().updateSyncState(
                    file.id,
                    SyncStatus.ERROR.name,
                    file.storageBackend,
                    err.localizedMessage ?: "Sync error",
                    System.currentTimeMillis()
                )
            }
        }

        val photoCount = mainFiles.count { it.mediaType == VaultMediaType.PHOTO.name }
        val videoCount = mainFiles.count { it.mediaType == VaultMediaType.VIDEO.name }
        val docCount = mainFiles.count { it.mediaType == VaultMediaType.DOCUMENT.name }

        cloudRepo.upsertProfile(
            displayName = displayName,
            email = email,
            emailVerified = emailVerified,
            cloudUsedBytes = cloudBytes,
            photoCount = photoCount,
            videoCount = videoCount,
            fileCount = docCount,
            recoveryConfigured = recoveryConfigured
        )

        val summary = buildString {
            append("$syncedCount encrypted file(s) synced")
            if (storageNeeded > 0) append(", $storageNeeded need Cloud Storage (>650 KB)")
            if (failedCount > 0) append(", $failedCount failed")
        }
        Result.success(summary)
    }

    suspend fun createEncryptedBackup(
        uid: String,
        label: String,
        files: List<VaultFileEntity>,
        onProgress: (Float) -> Unit
    ): Result<BackupRecordEntity> = withContext(Dispatchers.IO) {
        if (files.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Select at least one file to back up."))
        val backupId = "bk_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val backedUpIds = mutableListOf<String>()
        var totalBytes = 0L
        var hadPartial = false

        files.forEachIndexed { idx, file ->
            val res = cloudRepo.uploadEncryptedFile(file)
            res.onSuccess { backend ->
                if (backend == StorageBackend.FIRESTORE_CHUNKS) {
                    backedUpIds.add(file.id)
                    totalBytes += file.encryptedSizeBytes
                    db.fileDao().updateSyncState(
                        file.id, SyncStatus.SYNCED.name, backend.name, null, System.currentTimeMillis()
                    )
                } else {
                    hadPartial = true
                    db.fileDao().updateSyncState(
                        file.id,
                        SyncStatus.STORAGE_REQUIRED.name,
                        StorageBackend.LOCAL_ONLY.name,
                        "Exceeds 650 KB Firestore chunk limit; enable Firebase Cloud Storage.",
                        System.currentTimeMillis()
                    )
                }
            }.onFailure { hadPartial = true }
            onProgress((idx + 1).toFloat() / files.size.toFloat())
        }

        val status = when {
            backedUpIds.isEmpty() -> "FAILED"
            hadPartial -> "PARTIAL"
            else -> "COMPLETED"
        }
        cloudRepo.createBackupManifest(
            backupId = backupId,
            label = label.ifBlank { "VaultX Backup" },
            fileIds = backedUpIds,
            totalBytes = totalBytes,
            itemCount = backedUpIds.size,
            status = status
        ).onFailure { return@withContext Result.failure(it) }

        val record = BackupRecordEntity(
            id = backupId,
            ownerUid = uid,
            label = label.ifBlank { "VaultX Backup" },
            itemCount = backedUpIds.size,
            totalBytes = totalBytes,
            status = status,
            fileIdsCsv = backedUpIds.joinToString(",")
        )
        db.backupRecordDao().upsert(record)
        Result.success(record)
    }

    suspend fun deleteCloudBackup(backupId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val res = cloudRepo.deleteBackupManifest(backupId)
        if (res.isSuccess) db.backupRecordDao().deleteById(backupId)
        res
    }

    suspend fun restoreFromCloud(
        uid: String,
        targetFileIds: Set<String>? = null,
        onProgress: (Float) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        val cloudFiles = cloudRepo.listAllCloudFilesOnce(uid).getOrElse { return@withContext Result.failure(it) }
        val candidates = cloudFiles.filter {
            it.storageBackend == StorageBackend.FIRESTORE_CHUNKS.name &&
                (targetFileIds == null || it.id in targetFileIds)
        }
        if (candidates.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No downloadable encrypted cloud files found."))
        }
        var restored = 0
        candidates.forEachIndexed { idx, cloudFile ->
            val targetEnc = File(encryptedDirFor(VaultScope.MAIN), "${cloudFile.id}.enc")
            val bytes = cloudRepo.downloadEncryptedFileBytes(cloudFile.id).getOrNull()
            if (bytes != null) {
                targetEnc.writeBytes(bytes)
                val entity = VaultFileEntity(
                    id = cloudFile.id,
                    ownerUid = uid,
                    vaultScope = VaultScope.MAIN.name,
                    name = cloudFile.name,
                    mediaType = cloudFile.mediaType,
                    mimeType = cloudFile.mimeType,
                    sizeBytes = cloudFile.sizeBytes,
                    encryptedSizeBytes = targetEnc.length(),
                    durationMs = cloudFile.durationMs,
                    folderId = cloudFile.folderId.ifBlank { null },
                    localEncryptedPath = targetEnc.absolutePath,
                    localThumbPath = null,
                    wrappedDekBase64 = cloudFile.encryptedDekBase64,
                    chunkCount = cloudFile.chunkCount.toInt(),
                    sha256Hex = cloudFile.sha256Hex,
                    syncStatus = SyncStatus.SYNCED.name,
                    storageBackend = StorageBackend.FIRESTORE_CHUNKS.name
                )
                db.fileDao().upsert(entity)
                restored++
            }
            onProgress((idx + 1).toFloat() / candidates.size.toFloat())
        }
        Result.success(restored)
    }

    suspend fun setupAndUploadRecoveryKey(): Result<String> = withContext(Dispatchers.IO) {
        val masterKey = keystoreManager.getOrCreateMasterKey(VaultScope.MAIN)
        val keyString = RecoveryKeyManager.generateRecoveryKey()
        try {
            val bundle = RecoveryKeyManager.wrapMasterKey(masterKey, keyString)
            val saveRes = cloudRepo.saveWrappedRecoveryBundle(bundle)
            if (saveRes.isFailure) return@withContext Result.failure(saveRes.exceptionOrNull()!!)
            Result.success(keyString)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            masterKey.fill(0)
        }
    }

    suspend fun restoreMasterKeyWithRecovery(passphrase: String): Result<Unit> = withContext(Dispatchers.IO) {
        val bundle = cloudRepo.fetchWrappedRecoveryBundle().getOrElse { return@withContext Result.failure(it) }
            ?: return@withContext Result.failure(IllegalStateException("No recovery key bundle is saved on your account."))
        return@withContext try {
            val recoveredMaster = RecoveryKeyManager.unwrapMasterKey(bundle, passphrase)
            keystoreManager.installRecoveredMasterKey(VaultScope.MAIN, recoveredMaster)
            recoveredMaster.fill(0)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Incorrect recovery key. Master key could not be decrypted."))
        }
    }

    suspend fun wipeLocalUserData(uid: String) = withContext(Dispatchers.IO) {
        clearMemoryCaches()
        db.syncQueueDao().deleteAllForUser(uid)
        db.fileDao().deleteAllForUser(uid)
        db.folderDao().deleteAllForUser(uid)
        db.backupRecordDao().deleteAllForUser(uid)
        File(appContext.filesDir, "vault_encrypted").deleteRecursively()
        File(appContext.filesDir, "vault_thumbs").deleteRecursively()
        keystoreManager.wipeAllKeys()
    }

    suspend fun wipeCloudAndLocalAccountData(uid: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cloudRes = cloudRepo.wipeAllUserCloudData(uid)
        wipeLocalUserData(uid)
        cloudRes
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String, Long> {
        var name = "Vault_Item_${System.currentTimeMillis()}"
        var size = -1L
        runCatching {
            appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.let { if (it.isNotBlank()) name = it }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun inferMediaType(mimeType: String): VaultMediaType = when {
        mimeType.startsWith("image/") -> VaultMediaType.PHOTO
        mimeType.startsWith("video/") -> VaultMediaType.VIDEO
        else -> VaultMediaType.DOCUMENT
    }

    private fun guessMimeType(name: String, forcedType: VaultMediaType?): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".mp4") -> "video/mp4"
            lower.endsWith(".mov") -> "video/quicktime"
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".txt") -> "text/plain"
            lower.endsWith(".zip") -> "application/zip"
            lower.endsWith(".mp3") || lower.endsWith(".m4a") -> "audio/mpeg"
            forcedType == VaultMediaType.PHOTO -> "image/jpeg"
            forcedType == VaultMediaType.VIDEO -> "video/mp4"
            else -> "application/octet-stream"
        }
    }

    private fun extractThumbnailAndDuration(uri: Uri, type: VaultMediaType): Pair<ByteArray?, Long> {
        return try {
            if (type == VaultMediaType.PHOTO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                appContext.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                val sample = calculateSampleSize(bounds.outWidth, bounds.outHeight, 360)
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = appContext.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
                val bytes = bmp?.let {
                    ByteArrayOutputStream().also { out ->
                        it.compress(Bitmap.CompressFormat.JPEG, 76, out)
                        it.recycle()
                    }.toByteArray()
                }
                bytes to 0L
            } else {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(appContext, uri)
                    val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                    val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    val scaled = frame?.let {
                        val maxSide = 360
                        val ratio = minOf(maxSide.toFloat() / it.width.coerceAtLeast(1), maxSide.toFloat() / it.height.coerceAtLeast(1), 1f)
                        it.scale((it.width * ratio).toInt().coerceAtLeast(1), (it.height * ratio).toInt().coerceAtLeast(1))
                    }
                    val bytes = scaled?.let {
                        ByteArrayOutputStream().also { out ->
                            it.compress(Bitmap.CompressFormat.JPEG, 76, out)
                        }.toByteArray()
                    }
                    if (scaled != frame) scaled?.recycle()
                    frame?.recycle()
                    bytes to dur
                } finally {
                    retriever.release()
                }
            }
        } catch (_: Exception) {
            null to 0L
        }
    }

    private fun calculateSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        while (width / sample > maxDim * 2 || height / sample > maxDim * 2) {
            sample *= 2
        }
        return sample
    }
}
