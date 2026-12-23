package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultFileDao {
    @Query("SELECT * FROM vault_files WHERE ownerUid = :uid AND vaultScope = :scope ORDER BY createdAtMs DESC")
    fun observeAll(uid: String, scope: String): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM vault_files WHERE ownerUid = :uid AND vaultScope = :scope AND mediaType = :mediaType ORDER BY createdAtMs DESC")
    fun observeByType(uid: String, scope: String, mediaType: String): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM vault_files WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VaultFileEntity?

    @Query("SELECT * FROM vault_files WHERE ownerUid = :uid AND vaultScope = :scope AND sha256Hex = :sha256 LIMIT 1")
    suspend fun findByHash(uid: String, scope: String, sha256: String): VaultFileEntity?

    @Query("SELECT * FROM vault_files WHERE ownerUid = :uid AND vaultScope = 'MAIN'")
    suspend fun listMainFiles(uid: String): List<VaultFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: VaultFileEntity)

    @Update
    suspend fun update(file: VaultFileEntity)

    @Query("UPDATE vault_files SET name = :name, updatedAtMs = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, name: String, updatedAt: Long)

    @Query("UPDATE vault_files SET folderId = :folderId, updatedAtMs = :updatedAt WHERE id = :id")
    suspend fun moveToFolder(id: String, folderId: String?, updatedAt: Long)

    @Query("UPDATE vault_files SET syncStatus = :status, storageBackend = :backend, syncError = :error, updatedAtMs = :updatedAt WHERE id = :id")
    suspend fun updateSyncState(id: String, status: String, backend: String, error: String?, updatedAt: Long)

    @Query("DELETE FROM vault_files WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM vault_files WHERE ownerUid = :uid")
    suspend fun deleteAllForUser(uid: String)

    @Query("UPDATE vault_files SET folderId = NULL WHERE folderId = :folderId")
    suspend fun detachFolder(folderId: String)
}

@Dao
interface VaultFolderDao {
    @Query("SELECT * FROM vault_folders WHERE ownerUid = :uid AND vaultScope = :scope ORDER BY name ASC")
    fun observeAll(uid: String, scope: String): Flow<List<VaultFolderEntity>>

    @Query("SELECT * FROM vault_folders WHERE ownerUid = :uid AND vaultScope = 'MAIN'")
    suspend fun listMainFolders(uid: String): List<VaultFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: VaultFolderEntity)

    @Query("UPDATE vault_folders SET name = :name, updatedAtMs = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, name: String, updatedAt: Long)

    @Query("DELETE FROM vault_folders WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM vault_folders WHERE ownerUid = :uid")
    suspend fun deleteAllForUser(uid: String)
}

@Dao
interface SyncQueueDao {
    @Query("SELECT * FROM sync_queue WHERE ownerUid = :uid ORDER BY createdAtMs ASC")
    fun observePending(uid: String): Flow<List<SyncQueueEntity>>

    @Query("SELECT * FROM sync_queue WHERE ownerUid = :uid ORDER BY createdAtMs ASC")
    suspend fun getPending(uid: String): List<SyncQueueEntity>

    @Query("SELECT * FROM sync_queue ORDER BY createdAtMs ASC")
    suspend fun getAllPending(): List<SyncQueueEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(item: SyncQueueEntity)

    @Query("UPDATE sync_queue SET retryCount = retryCount + 1, lastError = :error WHERE id = :id")
    suspend fun markRetry(id: String, error: String)

    @Query("DELETE FROM sync_queue WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM sync_queue WHERE fileId = :fileId")
    suspend fun deleteByFileId(fileId: String)

    @Query("DELETE FROM sync_queue WHERE ownerUid = :uid")
    suspend fun deleteAllForUser(uid: String)
}

@Dao
interface BackupRecordDao {
    @Query("SELECT * FROM backup_records WHERE ownerUid = :uid ORDER BY createdAtMs DESC")
    fun observeAll(uid: String): Flow<List<BackupRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: BackupRecordEntity)

    @Query("DELETE FROM backup_records WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM backup_records WHERE ownerUid = :uid")
    suspend fun deleteAllForUser(uid: String)
}
