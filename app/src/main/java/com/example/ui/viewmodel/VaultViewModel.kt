package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.BackupRecordEntity
import com.example.data.local.FolderCategory
import com.example.data.local.SortOption
import com.example.data.local.SyncQueueEntity
import com.example.data.local.SyncStatus
import com.example.data.local.VaultFileEntity
import com.example.data.local.VaultFolderEntity
import com.example.data.local.VaultMediaType
import com.example.data.local.VaultPreferences
import com.example.data.remote.CloudVaultBackup
import com.example.data.repository.VaultRepository
import com.example.security.EncryptedMediaDataSource
import com.example.security.VaultScope
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VaultDashboardStats(
    val photoCount: Int = 0,
    val videoCount: Int = 0,
    val documentCount: Int = 0,
    val localEncryptedBytes: Long = 0L,
    val cloudSyncedBytes: Long = 0L,
    val pendingSyncCount: Int = 0,
    val syncedCount: Int = 0,
    val storageRequiredCount: Int = 0
)

/**
 * Per-account, per-scope Vault ViewModel. Always instantiated via viewModel(key = "${uid}_${scope.name}").
 */
class VaultViewModel(
    private val repository: VaultRepository,
    private val preferences: VaultPreferences,
    val userId: String,
    val vaultScope: VaultScope,
    val displayName: String,
    val userEmail: String,
    val isEmailVerified: Boolean
) : ViewModel() {

    val isDecoyMode: Boolean get() = vaultScope == VaultScope.DECOY

    private val _isHardwareBackedKeystore = MutableStateFlow(false)
    val isHardwareBackedKeystore: StateFlow<Boolean> = _isHardwareBackedKeystore.asStateFlow()

    init {
        viewModelScope.launch {
            _isHardwareBackedKeystore.value = withContext(Dispatchers.IO) {
                runCatching { repository.keystoreManager.isHardwareBacked(vaultScope) }.getOrDefault(false)
            }
        }
    }

    val allFiles: StateFlow<List<VaultFileEntity>> =
        repository.observeFiles(userId, vaultScope)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val folders: StateFlow<List<VaultFolderEntity>> =
        repository.observeFolders(userId, vaultScope)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val pendingSync: StateFlow<List<SyncQueueEntity>> =
        if (isDecoyMode) MutableStateFlow(emptyList())
        else repository.observePendingSync(userId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val localBackups: StateFlow<List<BackupRecordEntity>> =
        if (isDecoyMode) MutableStateFlow(emptyList())
        else repository.observeLocalBackups(userId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val cloudBackups: StateFlow<List<CloudVaultBackup>> =
        if (isDecoyMode) MutableStateFlow(emptyList())
        else repository.observeCloudBackups(userId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val dashboardStats: StateFlow<VaultDashboardStats> =
        combine(allFiles, pendingSync) { files, queue ->
            VaultDashboardStats(
                photoCount = files.count { it.mediaType == VaultMediaType.PHOTO.name },
                videoCount = files.count { it.mediaType == VaultMediaType.VIDEO.name },
                documentCount = files.count { it.mediaType == VaultMediaType.DOCUMENT.name },
                localEncryptedBytes = files.sumOf { it.encryptedSizeBytes },
                cloudSyncedBytes = files.filter { it.syncStatus == SyncStatus.SYNCED.name }.sumOf { it.encryptedSizeBytes },
                pendingSyncCount = queue.size,
                syncedCount = files.count { it.syncStatus == SyncStatus.SYNCED.name },
                storageRequiredCount = files.count { it.syncStatus == SyncStatus.STORAGE_REQUIRED.name }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), VaultDashboardStats())

    private val _busyProgress = MutableStateFlow<Float?>(null)
    val busyProgress: StateFlow<Float?> = _busyProgress.asStateFlow()

    private val _busyMessage = MutableStateFlow<String?>(null)
    val busyMessage: StateFlow<String?> = _busyMessage.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun consumeMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }

    fun showError(message: String) {
        _errorMessage.value = message
    }

    fun showStatus(message: String) {
        _statusMessage.value = message
    }

    fun importMedia(
        uris: List<Uri>,
        forcedType: VaultMediaType?,
        folderId: String? = null
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _busyMessage.value = "Encrypting ${uris.size} item(s) with AES-256-GCM..."
            _busyProgress.value = 0f
            var imported = 0
            var firstError: String? = null
            uris.forEachIndexed { idx, uri ->
                val res = repository.importUri(
                    uid = userId,
                    scope = vaultScope,
                    uri = uri,
                    forcedType = forcedType,
                    folderId = folderId,
                    queueCloudUpload = !isDecoyMode,
                    onProgress = { p ->
                        _busyProgress.value = (idx + p) / uris.size.toFloat()
                    }
                )
                res.onSuccess { imported++ }
                    .onFailure { if (firstError == null) firstError = it.localizedMessage }
            }
            _busyMessage.value = null
            _busyProgress.value = null
            if (imported > 0) {
                _statusMessage.value = "Encrypted and locked $imported item(s)." +
                    (firstError?.let { " ($it)" } ?: "")
            } else {
                _errorMessage.value = firstError ?: "Import failed."
            }
        }
    }

    suspend fun loadThumbnail(entity: VaultFileEntity): Bitmap? =
        repository.loadDecryptedThumbnail(entity)

    suspend fun decryptBytes(entity: VaultFileEntity): Result<ByteArray> =
        repository.decryptFileToBytes(entity)

    fun openVideoSource(entity: VaultFileEntity): Result<EncryptedMediaDataSource> =
        repository.openEncryptedVideoDataSource(entity)

    fun exportFile(entity: VaultFileEntity, destUri: Uri) {
        viewModelScope.launch {
            _busyMessage.value = "Decrypting for export..."
            _busyProgress.value = 0.5f
            val res = repository.exportToUri(entity, destUri)
            _busyMessage.value = null
            _busyProgress.value = null
            res.onSuccess {
                _statusMessage.value = "Exported \"${entity.name}\" successfully."
            }.onFailure {
                _errorMessage.value = it.localizedMessage ?: "Export failed."
            }
        }
    }

    fun createFolder(name: String, category: FolderCategory, colorHex: String) {
        viewModelScope.launch {
            repository.createFolder(userId, vaultScope, name, category, colorHex)
                .onSuccess { _statusMessage.value = "Created folder \"${it.name}\"." }
                .onFailure { _errorMessage.value = it.localizedMessage ?: "Could not create folder." }
        }
    }

    fun renameFolder(folder: VaultFolderEntity, newName: String) {
        viewModelScope.launch {
            repository.renameFolder(folder, newName)
                .onSuccess { _statusMessage.value = "Folder renamed." }
                .onFailure { _errorMessage.value = it.localizedMessage ?: "Rename failed." }
        }
    }

    fun deleteFolder(folder: VaultFolderEntity) {
        viewModelScope.launch {
            repository.deleteFolder(folder)
                .onSuccess { _statusMessage.value = "Folder removed; items moved to root." }
                .onFailure { _errorMessage.value = it.localizedMessage ?: "Delete failed." }
        }
    }

    fun renameFile(entity: VaultFileEntity, newName: String) {
        viewModelScope.launch {
            repository.renameFile(entity, newName)
                .onSuccess { _statusMessage.value = "Renamed to \"$newName\"." }
                .onFailure { _errorMessage.value = it.localizedMessage ?: "Rename failed." }
        }
    }

    fun moveFile(entity: VaultFileEntity, folderId: String?) {
        viewModelScope.launch {
            repository.moveFileToFolder(entity, folderId)
                .onSuccess { _statusMessage.value = "Moved \"${entity.name}\"." }
                .onFailure { _errorMessage.value = it.localizedMessage ?: "Move failed." }
        }
    }

    fun moveFiles(entities: List<VaultFileEntity>, folderId: String?) {
        viewModelScope.launch {
            entities.forEach { repository.moveFileToFolder(it, folderId) }
            _statusMessage.value = "Moved ${entities.size} item(s)."
        }
    }

    fun deleteFiles(entities: List<VaultFileEntity>, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            entities.forEach { repository.deleteFile(it, alsoDeleteCloud = !isDecoyMode) }
            _statusMessage.value = "Securely deleted ${entities.size} item(s)."
            onDone()
        }
    }

    fun syncNow() {
        if (isDecoyMode) {
            _statusMessage.value = "Decoy workspace stays offline-only."
            return
        }
        viewModelScope.launch {
            _busyMessage.value = "Synchronizing encrypted vault..."
            _busyProgress.value = 0.4f
            val recoveryReady = preferences.current().recoveryConfigured
            val res = repository.syncAllNow(
                uid = userId,
                displayName = displayName,
                email = userEmail,
                emailVerified = isEmailVerified,
                recoveryConfigured = recoveryReady
            )
            _busyMessage.value = null
            _busyProgress.value = null
            res.onSuccess { summary ->
                preferences.setLastSyncMs(System.currentTimeMillis())
                _statusMessage.value = summary
            }.onFailure {
                _errorMessage.value = it.localizedMessage ?: "Cloud sync failed."
            }
        }
    }

    fun createBackup(label: String, files: List<VaultFileEntity>) {
        if (isDecoyMode) {
            _errorMessage.value = "Backups are disabled in Decoy Mode."
            return
        }
        viewModelScope.launch {
            _busyMessage.value = "Creating encrypted cloud backup..."
            _busyProgress.value = 0f
            val res = repository.createEncryptedBackup(userId, label, files) { p ->
                _busyProgress.value = p
            }
            _busyMessage.value = null
            _busyProgress.value = null
            res.onSuccess { rec ->
                preferences.setLastSyncMs(System.currentTimeMillis())
                _statusMessage.value = "Backup \"${rec.label}\" finished (${rec.status}, ${rec.itemCount} item(s))."
            }.onFailure {
                _errorMessage.value = it.localizedMessage ?: "Backup failed."
            }
        }
    }

    fun deleteBackup(backupId: String) {
        viewModelScope.launch {
            repository.deleteCloudBackup(backupId)
                .onSuccess { _statusMessage.value = "Cloud backup manifest deleted." }
                .onFailure { _errorMessage.value = it.localizedMessage ?: "Could not delete backup." }
        }
    }

    fun restoreBackup(targetIds: Set<String>? = null) {
        if (isDecoyMode) return
        viewModelScope.launch {
            _busyMessage.value = "Restoring encrypted cloud files..."
            _busyProgress.value = 0f
            val res = repository.restoreFromCloud(userId, targetIds) { p ->
                _busyProgress.value = p
            }
            _busyMessage.value = null
            _busyProgress.value = null
            res.onSuccess { count ->
                _statusMessage.value = "Restored $count encrypted file(s) to this device."
            }.onFailure {
                _errorMessage.value = it.localizedMessage ?: "Restore failed."
            }
        }
    }

    suspend fun generateAndUploadRecoveryKey(): Result<String> {
        val res = repository.setupAndUploadRecoveryKey()
        if (res.isSuccess) {
            preferences.setRecoveryConfigured(true)
            _statusMessage.value = "Recovery key generated and wrapped safely in the cloud."
        }
        return res
    }

    suspend fun restoreMasterKey(passphrase: String): Result<Unit> =
        repository.restoreMasterKeyWithRecovery(passphrase)

    suspend fun wipeAllAccountData(): Result<Unit> =
        repository.wipeCloudAndLocalAccountData(userId)

    fun filterAndSort(
        items: List<VaultFileEntity>,
        mediaType: VaultMediaType? = null,
        folderId: String? = null,
        query: String = "",
        sort: SortOption = SortOption.NEWEST
    ): List<VaultFileEntity> {
        val filtered = items.filter { item ->
            val typeOk = mediaType == null || item.mediaType == mediaType.name
            val folderOk = folderId == null || item.folderId == folderId
            val queryOk = query.isBlank() || item.name.contains(query.trim(), ignoreCase = true)
            typeOk && folderOk && queryOk
        }
        return when (sort) {
            SortOption.NEWEST -> filtered.sortedByDescending { it.createdAtMs }
            SortOption.OLDEST -> filtered.sortedBy { it.createdAtMs }
            SortOption.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
            SortOption.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
        }
    }
}
