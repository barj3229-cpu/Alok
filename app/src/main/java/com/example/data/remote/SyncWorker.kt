package com.example.data.remote

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.StorageBackend
import com.example.data.local.SyncStatus
import com.example.data.local.VaultDatabase
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

/**
 * Background WorkManager worker that drains pending encrypted upload/delete queue items
 * whenever network connectivity is available. Retries transient failures safely.
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return Result.success()
        val db = VaultDatabase.getInstance(applicationContext)
        val cloudRepo = VaultCloudRepository(applicationContext)
        val pending = db.syncQueueDao().getPending(currentUser.uid)

        var anyTransientFailure = false
        for (item in pending) {
            when (item.operation) {
                "UPLOAD_FILE" -> {
                    val entity = db.fileDao().getById(item.fileId)
                    if (entity == null) {
                        db.syncQueueDao().deleteById(item.id)
                        continue
                    }
                    db.fileDao().updateSyncState(
                        id = entity.id,
                        status = SyncStatus.UPLOADING.name,
                        backend = entity.storageBackend,
                        error = null,
                        updatedAt = System.currentTimeMillis()
                    )
                    val uploadRes = cloudRepo.uploadEncryptedFile(entity)
                    uploadRes.onSuccess { backend ->
                        val status = if (backend == StorageBackend.FIRESTORE_CHUNKS) {
                            SyncStatus.SYNCED
                        } else {
                            SyncStatus.STORAGE_REQUIRED
                        }
                        val note = if (backend == StorageBackend.LOCAL_ONLY) {
                            "Encrypted locally (>650 KB requires Firebase Cloud Storage)"
                        } else null
                        db.fileDao().updateSyncState(
                            id = entity.id,
                            status = status.name,
                            backend = backend.name,
                            error = note,
                            updatedAt = System.currentTimeMillis()
                        )
                        db.syncQueueDao().deleteById(item.id)
                    }.onFailure { err ->
                        db.fileDao().updateSyncState(
                            id = entity.id,
                            status = SyncStatus.ERROR.name,
                            backend = entity.storageBackend,
                            error = err.localizedMessage ?: "Upload failed",
                            updatedAt = System.currentTimeMillis()
                        )
                        db.syncQueueDao().markRetry(item.id, err.localizedMessage ?: "Retry scheduled")
                        anyTransientFailure = true
                    }
                }

                "DELETE_REMOTE" -> {
                    val delRes = cloudRepo.deleteRemoteFile(item.fileId)
                    if (delRes.isSuccess) {
                        db.syncQueueDao().deleteById(item.id)
                    } else {
                        db.syncQueueDao().markRetry(item.id, "Delete pending")
                        anyTransientFailure = true
                    }
                }

                else -> db.syncQueueDao().deleteById(item.id)
            }
        }
        return if (anyTransientFailure && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "vaultx_background_sync"

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
