package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.local.StorageBackend
import com.example.data.local.VaultFileEntity
import com.example.data.local.VaultFolderEntity
import com.example.security.CryptoConstants
import com.example.security.PureBase64
import com.example.security.WrappedRecoveryBundle
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.io.File

/**
 * Cloud sync & end-to-end encrypted backup repository backed by the provisioned
 * Firestore Enterprise database (NEVER `(default)`).
 *
 * Only encrypted metadata and encrypted ciphertext chunks (for files <= 650 KB)
 * are ever uploaded to Firestore. Raw encryption keys and plaintext media never leave the device.
 */
class VaultCloudRepository(
    private val dbProvider: () -> FirebaseFirestore?,
    private val authProvider: () -> FirebaseAuth? = {
        runCatching { Firebase.auth }.getOrNull()
    }
) {
    constructor(
        db: FirebaseFirestore,
        auth: FirebaseAuth = Firebase.auth
    ) : this(
        dbProvider = { db },
        authProvider = { auth }
    )

    constructor(context: Context) : this(
        dbProvider = {
            val appCtx = context.applicationContext
            runCatching {
                FirebaseFirestore.getInstance(appCtx.getString(R.string.firestore_database_id))
            }.getOrNull()
        },
        authProvider = {
            runCatching { Firebase.auth }.getOrNull()
        }
    )

    private val db: FirebaseFirestore
        get() = dbProvider()
            ?: throw IllegalStateException("Cloud database is not initialized on this device.")

    private val auth: FirebaseAuth
        get() = authProvider()
            ?: throw IllegalStateException("Authentication service is not initialized on this device.")

    private fun requireUserId(): String =
        authProvider()?.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before accessing cloud sync.")

    fun observeCloudFiles(userId: String): Flow<List<CloudVaultFile>> = flow {
        val path = "users/$userId/files"
        emitAll(
            db.collection("users").document(userId).collection("files")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudVaultFile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeBackups(userId: String): Flow<List<CloudVaultBackup>> = flow {
        val path = "users/$userId/backups"
        emitAll(
            db.collection("users").document(userId).collection("backups")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudVaultBackup::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertProfile(
        displayName: String,
        email: String,
        emailVerified: Boolean,
        cloudUsedBytes: Long,
        photoCount: Int,
        videoCount: Int,
        fileCount: Int,
        recoveryConfigured: Boolean
    ): Result<Unit> {
        var path = "users/unknown/profile/main"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("profile").document("main")
            path = docRef.path
            val existing = docRef.get().await()
            val safeName = displayName.trim().ifBlank { "VaultX User" }.take(120)
            if (existing.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "displayName" to safeName,
                    "emailVerified" to emailVerified,
                    "cloudUsedBytes" to cloudUsedBytes,
                    "photoCount" to photoCount.toLong(),
                    "videoCount" to videoCount.toLong(),
                    "fileCount" to fileCount.toLong(),
                    "recoveryConfigured" to recoveryConfigured,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (email.isNotBlank()) updates["email"] = email.take(254)
                docRef.update(updates).await()
            } else {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "emailVerified" to emailVerified,
                    "cloudUsedBytes" to cloudUsedBytes,
                    "photoCount" to photoCount.toLong(),
                    "videoCount" to videoCount.toLong(),
                    "fileCount" to fileCount.toLong(),
                    "recoveryConfigured" to recoveryConfigured,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (email.isNotBlank()) payload["email"] = email.take(254)
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertFolder(folder: VaultFolderEntity): Result<Unit> {
        var path = "users/unknown/folders/${folder.id}"
        return try {
            val uid = requireUserId()
            check(uid == folder.ownerUid) { "Cross-user write refused" }
            val docRef = db.collection("users").document(uid).collection("folders").document(folder.id)
            path = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "name" to folder.name.take(80),
                        "category" to folder.category,
                        "colorHex" to folder.colorHex.take(16),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to folder.name.take(80),
                        "category" to folder.category,
                        "colorHex" to folder.colorHex.take(16),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteFolder(folderId: String): Result<Unit> {
        var path = "users/unknown/folders/$folderId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("folders").document(folderId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /**
     * Uploads encrypted metadata + ciphertext chunks (for files <= 650 KB) into Firestore.
     * Returns the backend actually used (`FIRESTORE_CHUNKS` or `LOCAL_ONLY`).
     */
    suspend fun uploadEncryptedFile(
        entity: VaultFileEntity,
        onProgress: (Float) -> Unit = {}
    ): Result<StorageBackend> {
        var path = "users/unknown/files/${entity.id}"
        return try {
            val uid = requireUserId()
            check(uid == entity.ownerUid) { "Cross-user upload refused" }
            val encFile = File(entity.localEncryptedPath)
            val canUploadChunks = encFile.exists() && encFile.length() <= CryptoConstants.MAX_FIRESTORE_BACKUP_BYTES
            val backend = if (canUploadChunks) StorageBackend.FIRESTORE_CHUNKS else StorageBackend.LOCAL_ONLY

            // Step 1: Upload encrypted ciphertext chunks if within Firestore document budget
            if (canUploadChunks) {
                val rawCiphertext = encFile.readBytes()
                val sliceSize = 400 * 1024 // ~533 KB Base64 safely under 1 MB Firestore limit
                val totalChunks = ((rawCiphertext.size + sliceSize - 1) / sliceSize).coerceAtLeast(1)
                for (index in 0 until totalChunks) {
                    val start = index * sliceSize
                    val end = minOf(start + sliceSize, rawCiphertext.size)
                    val chunkBytes = rawCiphertext.copyOfRange(start, end)
                    val chunkId = "${entity.id}_c$index"
                    val chunkRef = db.collection("users").document(uid)
                        .collection("vault_chunks").document(chunkId)
                    path = chunkRef.path
                    val existingChunk = chunkRef.get().await()
                    if (!existingChunk.exists()) {
                        chunkRef.set(
                            mapOf(
                                "userId" to uid,
                                "fileId" to entity.id,
                                "chunkIndex" to index.toLong(),
                                "totalChunks" to totalChunks.toLong(),
                                "ciphertextBase64" to PureBase64.encode(chunkBytes),
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                    onProgress((index + 1).toFloat() / (totalChunks + 1).toFloat())
                }
            }

            // Step 2: Upsert encrypted metadata (never includes @DocumentId "id" key or plaintext media!)
            val fileRef = db.collection("users").document(uid).collection("files").document(entity.id)
            path = fileRef.path
            val existing = fileRef.get().await()
            if (existing.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "name" to entity.name.take(255),
                    "encryptedDekBase64" to entity.wrappedDekBase64.take(1024),
                    "chunkCount" to entity.chunkCount.toLong(),
                    "storageBackend" to backend.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                entity.folderId?.takeIf { it.isNotBlank() }?.let { updates["folderId"] = it }
                entity.cloudStoragePath?.takeIf { it.isNotBlank() }?.let { updates["cloudStoragePath"] = it }
                fileRef.update(updates).await()
            } else {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "name" to entity.name.take(255),
                    "mediaType" to entity.mediaType,
                    "mimeType" to entity.mimeType.take(128),
                    "sizeBytes" to entity.sizeBytes,
                    "durationMs" to entity.durationMs,
                    "sha256Hex" to entity.sha256Hex,
                    "encryptedDekBase64" to entity.wrappedDekBase64.take(1024),
                    "chunkCount" to entity.chunkCount.toLong(),
                    "storageBackend" to backend.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                entity.folderId?.takeIf { it.isNotBlank() }?.let { payload["folderId"] = it }
                entity.cloudStoragePath?.takeIf { it.isNotBlank() }?.let { payload["cloudStoragePath"] = it }
                fileRef.set(payload).await()
            }
            onProgress(1f)
            Result.success(backend)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun downloadEncryptedFileBytes(fileId: String): Result<ByteArray> {
        var path = "users/unknown/vault_chunks"
        return try {
            val uid = requireUserId()
            val query = db.collection("users").document(uid)
                .collection("vault_chunks")
                .whereEqualTo("fileId", fileId)
            path = "users/$uid/vault_chunks?fileId=$fileId"
            val snap = query.get().await()
            val chunks = snap.toObjects(
                CloudVaultChunk::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedBy { it.chunkIndex }
            if (chunks.isEmpty()) {
                return Result.failure(IllegalStateException("No encrypted cloud chunks found for this file."))
            }
            val expectedTotal = chunks.first().totalChunks.toInt()
            if (chunks.size != expectedTotal) {
                return Result.failure(IllegalStateException("Incomplete cloud backup: expected $expectedTotal chunks, found ${chunks.size}."))
            }
            val parts = chunks.map { PureBase64.decode(it.ciphertextBase64) }
            val combined = ByteArray(parts.sumOf { it.size })
            var offset = 0
            parts.forEach { part ->
                System.arraycopy(part, 0, combined, offset, part.size)
                offset += part.size
            }
            Result.success(combined)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRemoteFile(fileId: String): Result<Unit> {
        var path = "users/unknown/files/$fileId"
        return try {
            val uid = requireUserId()
            path = "users/$uid/files/$fileId"
            db.collection("users").document(uid).collection("files").document(fileId).delete().await()
            val chunks = db.collection("users").document(uid)
                .collection("vault_chunks")
                .whereEqualTo("fileId", fileId)
                .get()
                .await()
            for (doc in chunks.documents) {
                doc.reference.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun createBackupManifest(
        backupId: String,
        label: String,
        fileIds: List<String>,
        totalBytes: Long,
        itemCount: Int,
        status: String
    ): Result<Unit> {
        var path = "users/unknown/backups/$backupId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("backups").document(backupId)
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "label" to label.take(120),
                    "fileIds" to fileIds.take(500),
                    "totalBytes" to totalBytes,
                    "itemCount" to itemCount.toLong(),
                    "status" to status,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBackupManifest(backupId: String): Result<Unit> {
        var path = "users/unknown/backups/$backupId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("backups").document(backupId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveWrappedRecoveryBundle(bundle: WrappedRecoveryBundle): Result<Unit> {
        var path = "users/unknown/recovery/master"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("recovery").document("master")
            path = ref.path
            val existing = ref.get().await()
            if (existing.exists()) {
                ref.update(
                    mapOf(
                        "wrappedMasterKeyBase64" to bundle.wrappedMasterKeyBase64,
                        "saltBase64" to bundle.saltBase64,
                        "ivBase64" to bundle.ivBase64,
                        "iterations" to bundle.iterations.toLong(),
                        "kdfAlgorithm" to bundle.kdfAlgorithm,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "wrappedMasterKeyBase64" to bundle.wrappedMasterKeyBase64,
                        "saltBase64" to bundle.saltBase64,
                        "ivBase64" to bundle.ivBase64,
                        "iterations" to bundle.iterations.toLong(),
                        "kdfAlgorithm" to bundle.kdfAlgorithm,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchWrappedRecoveryBundle(): Result<WrappedRecoveryBundle?> {
        var path = "users/unknown/recovery/master"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("recovery").document("master")
            path = ref.path
            val snap = ref.get().await()
            if (!snap.exists()) return Result.success(null)
            val model = snap.toObject(
                CloudUserRecovery::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.success(null)
            Result.success(
                WrappedRecoveryBundle(
                    wrappedMasterKeyBase64 = model.wrappedMasterKeyBase64,
                    saltBase64 = model.saltBase64,
                    ivBase64 = model.ivBase64,
                    iterations = model.iterations.toInt(),
                    kdfAlgorithm = model.kdfAlgorithm
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun listAllCloudFilesOnce(userId: String): Result<List<CloudVaultFile>> {
        val path = "users/$userId/files"
        return try {
            val snap = db.collection("users").document(userId).collection("files").get().await()
            Result.success(
                snap.toObjects(
                    CloudVaultFile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun wipeAllUserCloudData(userId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user deletion" }
            val userDoc = db.collection("users").document(uid)
            listOf("vault_chunks", "files", "folders", "backups", "recovery", "profile").forEach { col ->
                val docs = userDoc.collection(col).get().await()
                for (doc in docs.documents) {
                    doc.reference.delete().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$userId")
            Result.failure(e)
        }
    }
}
