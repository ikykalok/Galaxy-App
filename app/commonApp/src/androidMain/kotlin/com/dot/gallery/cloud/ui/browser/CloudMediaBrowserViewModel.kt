package com.dot.gallery.cloud.ui.browser

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dot.gallery.cloud.core.CloudFolderVisibility
import com.dot.gallery.cloud.core.ProviderRegistry
import com.dot.gallery.core.Settings
import com.dot.gallery.cloud.core.ProviderType
import com.dot.gallery.cloud.core.capabilities.RemoteMediaProvider
import com.dot.gallery.cloud.di.CloudProviderInitializer
import com.dot.gallery.cloud.dropbox.DropboxCloudProvider
import com.dot.gallery.cloud.google.GoogleDriveCloudProvider
import com.dot.gallery.cloud.google.GooglePhotosCloudProvider
import com.dot.gallery.cloud.google.GooglePhotosPickerSession
import com.dot.gallery.cloud.mega.MegaCloudProvider
import com.dot.gallery.cloud.tele2drive.Tele2DriveCloudProvider
import com.dot.gallery.cloud.unified.CloudAccountDetails
import com.dot.gallery.cloud.unified.CloudBinaryContentProvider
import com.dot.gallery.cloud.unified.CloudCredentialStore
import com.dot.gallery.cloud.unified.CloudFolderItem
import com.dot.gallery.cloud.unified.CloudMediaFilter
import com.dot.gallery.cloud.unified.CloudMediaItem
import com.dot.gallery.cloud.unified.CloudProvider
import com.dot.gallery.cloud.unified.CloudTransferMode
import com.dot.gallery.cloud.unified.CloudTransferProgress
import com.dot.gallery.cloud.unified.CrossCloudTransferManager
import com.dot.gallery.data.dao.CloudServerConfigDao
import com.dot.gallery.data.entity.CloudServerConfigEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

enum class CloudMediaTypeFilter {
    ALL, PHOTOS, VIDEOS
}

data class CloudBreadcrumb(
    val folderId: String?,
    val title: String
)

data class PendingCloudEditSession(
    val item: CloudMediaItem,
    val startedAtMillis: Long
)

data class CloudEditRoundTripReady(
    val item: CloudMediaItem,
    val editedLocalUri: Uri,
    val editedDisplayName: String,
    val editedMimeType: String
)

data class CloudMediaBrowserUiState(
    val configId: Long = -1L,
    val accountTitle: String = "",
    val providerType: ProviderType = ProviderType.GOOGLE_DRIVE,
    val accountDetails: CloudAccountDetails? = null,
    val breadcrumbs: List<CloudBreadcrumb> = listOf(CloudBreadcrumb(null, "All Media")),
    val folders: List<CloudFolderItem> = emptyList(),
    val mediaItems: List<CloudMediaItem> = emptyList(),
    val nextPageToken: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isBusyAction: Boolean = false,
    val busyMessage: String? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val filter: CloudMediaTypeFilter = CloudMediaTypeFilter.ALL,
    val selectedIds: Set<String> = emptySet(),
    val availableTransferTargets: List<CloudServerConfigEntity> = emptyList(),
    val destinationFolders: List<CloudFolderItem> = emptyList(),
    val isLoadingDestFolders: Boolean = false,
    val pendingEdit: PendingCloudEditSession? = null,
    val editRoundTripReady: CloudEditRoundTripReady? = null,
    val pendingPickerSession: GooglePhotosPickerSession? = null,
    val canCreateFolder: Boolean = false,
    val canUpload: Boolean = false,
    val canDeleteRemote: Boolean = false,
    val canMoveRemote: Boolean = false,
    val isGooglePhotos: Boolean = false,
    val isTele2Drive: Boolean = false,
    val tele2driveEncrypted: Boolean = false,
    val tele2driveUnlocked: Boolean = true
) {
    val currentFolderId: String? get() = breadcrumbs.lastOrNull()?.folderId

    val filteredMedia: List<CloudMediaItem>
        get() = when (filter) {
            CloudMediaTypeFilter.ALL -> mediaItems
            CloudMediaTypeFilter.PHOTOS -> mediaItems.filter { !it.isVideo }
            CloudMediaTypeFilter.VIDEOS -> mediaItems.filter { it.isVideo }
        }
}

class CloudMediaBrowserViewModel @Inject constructor(
    private val context: Context,
    private val configDao: CloudServerConfigDao,
    private val providerRegistry: ProviderRegistry,
    private val providerInitializer: CloudProviderInitializer,
    private val credentialStore: CloudCredentialStore,
    private val transferManager: CrossCloudTransferManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(CloudMediaBrowserUiState())
    val uiState: StateFlow<CloudMediaBrowserUiState> = _uiState.asStateFlow()

    val transfers: StateFlow<List<CloudTransferProgress>> = transferManager.transfers

    fun loadAccount(configId: Long) {
        if (configId <= 0L) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                configId = configId,
                isLoading = true,
                errorMessage = null,
                selectedIds = emptySet()
            )
            val entity = configDao.getById(configId)
            if (entity == null) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = "Cloud account not found."
                )
                return@launch
            }
            val provider = resolveOrRegisterProvider(configId)
            if (provider == null) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    accountTitle = entity.displayName.ifBlank { entity.providerType.displayName },
                    providerType = entity.providerType,
                    errorMessage = "Provider could not be initialized. Check your connection or reconnect."
                )
                return@launch
            }

            val allAccounts = configDao.getAll().first().filter { it.isActive && it.id != configId }
            val details = provider.getAccountInfo().getOrNull()

            val t2d = provider as? Tele2DriveCloudProvider
            _uiState.value = _uiState.value.copy(
                configId = configId,
                accountTitle = entity.displayName.ifBlank { entity.providerType.displayName },
                providerType = entity.providerType,
                accountDetails = details,
                breadcrumbs = listOf(CloudBreadcrumb(null, "All Media")),
                availableTransferTargets = allAccounts,
                canCreateFolder = provider.supportsFolders,
                canUpload = provider.supportsUpload,
                canDeleteRemote = provider.supportsDelete,
                canMoveRemote = provider.supportsMove,
                isGooglePhotos = entity.providerType == ProviderType.GOOGLE_PHOTOS,
                isTele2Drive = entity.providerType == ProviderType.TELE2DRIVE,
                tele2driveEncrypted = t2d?.hasRemoteEncryption() == true,
                tele2driveUnlocked = t2d?.isEncryptionUnlocked() != false
            )
            loadFolderContent(provider, folderId = null)
        }
    }

    private suspend fun resolveOrRegisterProvider(configId: Long): CloudProvider? {
        (providerRegistry.getByConfigId(configId) as? CloudProvider)?.let { return it }
        providerInitializer.registerAccount(configId)
        return providerRegistry.getByConfigId(configId) as? CloudProvider
    }

    fun refresh() {
        val state = _uiState.value
        if (state.configId <= 0L) return
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) ?: return@launch
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            provider.refreshToken()
            loadFolderContent(provider, state.currentFolderId)
        }
    }

    fun openFolder(folder: CloudFolderItem) {
        val state = _uiState.value
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) ?: return@launch
            val nextBreadcrumbs = state.breadcrumbs + CloudBreadcrumb(folder.folderId, folder.name)
            _uiState.value = _uiState.value.copy(
                breadcrumbs = nextBreadcrumbs,
                isLoading = true,
                errorMessage = null,
                selectedIds = emptySet()
            )
            loadFolderContent(provider, folder.folderId)
        }
    }

    fun navigateToBreadcrumb(index: Int) {
        val state = _uiState.value
        if (index !in state.breadcrumbs.indices) return
        val nextBreadcrumbs = state.breadcrumbs.take(index + 1)
        val folderId = nextBreadcrumbs.lastOrNull()?.folderId
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) ?: return@launch
            _uiState.value = _uiState.value.copy(
                breadcrumbs = nextBreadcrumbs,
                isLoading = true,
                errorMessage = null,
                selectedIds = emptySet()
            )
            loadFolderContent(provider, folderId)
        }
    }

    fun navigateUpFolder(): Boolean {
        val state = _uiState.value
        if (state.breadcrumbs.size <= 1) return false
        navigateToBreadcrumb(state.breadcrumbs.lastIndex - 1)
        return true
    }

    private suspend fun loadFolderContent(provider: CloudProvider, folderId: String?) {
        val excluded = if (folderId == null) {
            Settings.Cloud.excludedFolders(context).first()[_uiState.value.configId].orEmpty()
        } else {
            emptySet()
        }
        val rawFolders = if (provider.supportsFolders) {
            provider.listFolders(folderId, null).getOrNull()?.items.orEmpty()
        } else emptyList()
        val folders = if (excluded.isEmpty()) {
            rawFolders
        } else {
            val provName = _uiState.value.providerType.name
            rawFolders.filter { f ->
                CloudFolderVisibility.topLevelKeyForPath(
                    f.path.ifBlank { "/${f.name}" },
                    provName
                ) !in excluded
            }
        }

        val mediaRes = provider.listMedia(folderId = folderId, pageToken = null, pageSize = 60)
        mediaRes.onSuccess { page ->
            val filteredItems = if (excluded.isEmpty()) {
                page.items
            } else {
                val provName = _uiState.value.providerType.name
                page.items.filter { item ->
                    CloudFolderVisibility.topLevelKeyForPath(item.path, provName) !in excluded
                }
            }
            _uiState.value = _uiState.value.copy(
                folders = folders,
                mediaItems = filteredItems,
                nextPageToken = page.nextPageToken,
                isLoading = false,
                errorMessage = null
            )
        }.onFailure { err ->
            _uiState.value = _uiState.value.copy(
                folders = folders,
                isLoading = false,
                errorMessage = err.message ?: "Failed to load media"
            )
        }
    }

    fun loadMore() {
        val state = _uiState.value
        val token = state.nextPageToken ?: return
        if (state.isLoading || state.isLoadingMore) return
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) ?: return@launch
            _uiState.value = _uiState.value.copy(isLoadingMore = true)
            val excluded = if (state.currentFolderId == null) {
                Settings.Cloud.excludedFolders(context).first()[state.configId].orEmpty()
            } else {
                emptySet()
            }
            provider.listMedia(folderId = state.currentFolderId, pageToken = token, pageSize = 60)
                .onSuccess { page ->
                    val filtered = if (excluded.isEmpty()) {
                        page.items
                    } else {
                        val provName = state.providerType.name
                        page.items.filter { item ->
                            CloudFolderVisibility.topLevelKeyForPath(item.path, provName) !in excluded
                        }
                    }
                    val merged = (_uiState.value.mediaItems + filtered).distinctBy { it.remoteId }
                    _uiState.value = _uiState.value.copy(
                        mediaItems = merged,
                        nextPageToken = page.nextPageToken,
                        isLoadingMore = false
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingMore = false,
                        errorMessage = err.message ?: "Failed to load next page"
                    )
                }
        }
    }

    fun setFilter(filter: CloudMediaTypeFilter) {
        _uiState.value = _uiState.value.copy(filter = filter)
    }

    fun toggleSelection(remoteId: String) {
        val current = _uiState.value.selectedIds
        val next = if (remoteId in current) current - remoteId else current + remoteId
        _uiState.value = _uiState.value.copy(selectedIds = next)
    }

    fun clearSelection() {
        _uiState.value = _uiState.value.copy(selectedIds = emptySet())
    }

    fun createFolder(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val state = _uiState.value
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) ?: return@launch
            _uiState.value = _uiState.value.copy(isBusyAction = true, busyMessage = "Creating folder...")
            provider.createFolder(state.currentFolderId, clean)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isBusyAction = false,
                        busyMessage = null,
                        infoMessage = "Created folder \"$clean\""
                    )
                    loadFolderContent(provider, state.currentFolderId)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isBusyAction = false,
                        busyMessage = null,
                        errorMessage = err.message ?: "Folder creation failed"
                    )
                }
        }
    }

    fun uploadLocalUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val state = _uiState.value
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) ?: return@launch
            if (!provider.supportsUpload) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "${provider.providerType.displayName} does not support uploads."
                )
                return@launch
            }
            _uiState.value = _uiState.value.copy(isBusyAction = true, busyMessage = "Uploading ${uris.size} item(s)...")
            var uploadedCount = 0
            var lastError: String? = null
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    val info = queryUriFileInfo(uri) ?: continue
                    val streamProvider: () -> java.io.InputStream = {
                        context.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("Cannot open selected file")
                    }
                    val res = provider.uploadStream(
                        folderId = state.currentFolderId,
                        fileName = info.name,
                        mimeType = info.mimeType,
                        totalBytes = info.size,
                        inputStreamProvider = streamProvider
                    )
                    if (res.isSuccess) uploadedCount++
                    else lastError = res.exceptionOrNull()?.message
                }
            }
            _uiState.value = _uiState.value.copy(
                isBusyAction = false,
                busyMessage = null,
                infoMessage = if (uploadedCount > 0) "Uploaded $uploadedCount item(s)" else null,
                errorMessage = if (uploadedCount == 0) (lastError ?: "Upload failed") else lastError
            )
            if (uploadedCount > 0) {
                loadFolderContent(provider, state.currentFolderId)
            }
        }
    }

    fun downloadItemsToPhone(items: List<CloudMediaItem>) {
        if (items.isEmpty()) return
        val state = _uiState.value
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) ?: return@launch
            _uiState.value = _uiState.value.copy(
                isBusyAction = true,
                busyMessage = "Downloading ${items.size} item(s) to Galaxy..."
            )
            var savedCount = 0
            var lastError: String? = null
            withContext(Dispatchers.IO) {
                for (item in items) {
                    runCatching {
                        val stream = provider.downloadStream(item.remoteId).getOrThrow()
                        saveStreamToDeviceMediaStore(item, stream)
                    }.onSuccess { savedCount++ }
                        .onFailure { lastError = it.message }
                }
            }
            _uiState.value = _uiState.value.copy(
                isBusyAction = false,
                busyMessage = null,
                selectedIds = emptySet(),
                infoMessage = if (savedCount > 0) "Saved $savedCount item(s) to phone" else null,
                errorMessage = if (savedCount == 0) (lastError ?: "Download failed") else lastError
            )
        }
    }

    fun deleteItems(items: List<CloudMediaItem>) {
        if (items.isEmpty()) return
        val state = _uiState.value
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) ?: return@launch
            _uiState.value = _uiState.value.copy(isBusyAction = true, busyMessage = "Deleting...")
            var deleted = 0
            var lastErr: String? = null
            if (provider is GooglePhotosCloudProvider) {
                for (item in items) {
                    provider.removeFromLocalPickedList(item.remoteId)
                        .onSuccess { deleted++ }
                        .onFailure { lastErr = it.message }
                }
                _uiState.value = _uiState.value.copy(
                    isBusyAction = false,
                    busyMessage = null,
                    selectedIds = emptySet(),
                    infoMessage = "Removed $deleted item(s) from Galaxy's Google Photos list (Google Photos library untouched)."
                )
                loadFolderContent(provider, null)
                return@launch
            }
            for (item in items) {
                provider.deleteFile(item.remoteId)
                    .onSuccess { deleted++ }
                    .onFailure { lastErr = it.message }
            }
            _uiState.value = _uiState.value.copy(
                isBusyAction = false,
                busyMessage = null,
                selectedIds = emptySet(),
                infoMessage = if (deleted > 0) "Deleted $deleted item(s)" else null,
                errorMessage = lastErr
            )
            loadFolderContent(provider, state.currentFolderId)
        }
    }

    fun moveItemsWithinCloud(items: List<CloudMediaItem>, destinationFolderId: String?) {
        if (items.isEmpty()) return
        val state = _uiState.value
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) ?: return@launch
            val targetId = destinationFolderId ?: when (provider) {
                is GoogleDriveCloudProvider -> GoogleDriveCloudProvider.ROOT_FOLDER_ID
                else -> ""
            }
            _uiState.value = _uiState.value.copy(isBusyAction = true, busyMessage = "Moving ${items.size} item(s)...")
            var moved = 0
            var lastErr: String? = null
            for (item in items) {
                provider.moveFile(item.remoteId, targetId)
                    .onSuccess { moved++ }
                    .onFailure { lastErr = it.message }
            }
            _uiState.value = _uiState.value.copy(
                isBusyAction = false,
                busyMessage = null,
                selectedIds = emptySet(),
                infoMessage = if (moved > 0) "Moved $moved item(s)" else null,
                errorMessage = lastErr
            )
            loadFolderContent(provider, state.currentFolderId)
        }
    }

    fun loadDestinationFolders(targetConfigId: Long) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingDestFolders = true, destinationFolders = emptyList())
            val provider = resolveOrRegisterProvider(targetConfigId)
            val folders = if (provider != null && provider.supportsFolders) {
                provider.listFolders(null, null).getOrNull()?.items.orEmpty()
            } else emptyList()
            _uiState.value = _uiState.value.copy(
                isLoadingDestFolders = false,
                destinationFolders = folders
            )
        }
    }

    fun startCrossCloudTransfer(
        items: List<CloudMediaItem>,
        destinationConfigId: Long,
        destinationFolderId: String?,
        mode: CloudTransferMode
    ) {
        val state = _uiState.value
        viewModelScope.launch {
            val src = resolveOrRegisterProvider(state.configId) ?: return@launch
            val dst = resolveOrRegisterProvider(destinationConfigId) ?: run {
                _uiState.value = _uiState.value.copy(errorMessage = "Destination cloud account is unavailable.")
                return@launch
            }
            transferManager.enqueueTransfer(
                items = items,
                sourceProvider = src,
                destinationProvider = dst,
                destinationFolderId = destinationFolderId,
                mode = mode
            )
            _uiState.value = _uiState.value.copy(
                selectedIds = emptySet(),
                infoMessage = "Started ${mode.name.lowercase()} of ${items.size} item(s) to ${dst.providerType.displayName}"
            )
        }
    }

    fun cancelTransfer(id: String) = transferManager.cancelTransfer(id)
    fun dismissTransfer(id: String) = transferManager.dismissTransfer(id)

    suspend fun prepareTempFileForEditor(item: CloudMediaItem): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val provider = resolveOrRegisterProvider(item.configId)
                ?: throw IllegalStateException("Provider unavailable")
            val dir = File(context.cacheDir, "cloud_edit_input").apply { mkdirs() }
            val ext = CloudMediaFilter.extensionOf(item.name).ifBlank { "jpg" }
            val out = File(dir, "edit_${System.currentTimeMillis()}.${ext}")
            if (provider is CloudBinaryContentProvider && provider.downloadOriginalToFile(item.remoteId, out)) {
                out
            } else {
                provider.downloadStream(item.remoteId).getOrThrow().use { input ->
                    out.outputStream().buffered().use { output -> input.copyTo(output) }
                }
                out
            }
        }
    }

    fun markEditLaunched(item: CloudMediaItem) {
        _uiState.value = _uiState.value.copy(
            pendingEdit = PendingCloudEditSession(item = item, startedAtMillis = System.currentTimeMillis())
        )
    }

    fun handleEditorReturnedSuccess() {
        val pending = _uiState.value.pendingEdit ?: return
        _uiState.value = _uiState.value.copy(pendingEdit = null)
        viewModelScope.launch {
            val newest = withContext(Dispatchers.IO) {
                findMostRecentEditedMedia(pending.startedAtMillis - 5_000L)
            }
            if (newest == null) {
                _uiState.value = _uiState.value.copy(
                    infoMessage = "Edited image saved to your device."
                )
                return@launch
            }
            _uiState.value = _uiState.value.copy(
                editRoundTripReady = CloudEditRoundTripReady(
                    item = pending.item,
                    editedLocalUri = newest.uri,
                    editedDisplayName = newest.name,
                    editedMimeType = newest.mimeType
                )
            )
        }
    }

    fun dismissEditRoundTrip() {
        _uiState.value = _uiState.value.copy(editRoundTripReady = null)
    }

    fun uploadEditedPhotoToCloud(overwriteOriginal: Boolean) {
        val ready = _uiState.value.editRoundTripReady ?: return
        _uiState.value = _uiState.value.copy(editRoundTripReady = null)
        val state = _uiState.value
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) ?: return@launch
            if (!provider.supportsEditSaveBack) {
                _uiState.value = _uiState.value.copy(
                    infoMessage = "${provider.providerType.displayName} is read-only. Edited copy kept in your local gallery."
                )
                return@launch
            }
            _uiState.value = _uiState.value.copy(
                isBusyAction = true,
                busyMessage = "Uploading edited photo to ${provider.providerType.displayName}..."
            )
            val tmpFile = File.createTempFile("cloud_edit_up_", ".jpg", context.cacheDir)
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(ready.editedLocalUri)?.use { input ->
                        tmpFile.outputStream().buffered().use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Could not read edited photo")
                }
                val result = when {
                    overwriteOriginal && provider is GoogleDriveCloudProvider -> {
                        provider.updateFileContent(ready.item.remoteId, tmpFile, ready.editedMimeType)
                    }
                    overwriteOriginal && provider is DropboxCloudProvider -> {
                        provider.overwriteFile(ready.item.remoteId, tmpFile)
                    }
                    else -> {
                        val copyName = buildEditedCopyName(ready.item.name)
                        provider.uploadFile(
                            folderId = ready.item.parentId ?: state.currentFolderId,
                            file = tmpFile,
                            fileName = copyName,
                            mimeType = ready.editedMimeType
                        )
                    }
                }
                result.onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isBusyAction = false,
                        busyMessage = null,
                        infoMessage = if (overwriteOriginal) "Saved edits back to ${provider.providerType.displayName}" else "Saved edited copy to ${provider.providerType.displayName}"
                    )
                    loadFolderContent(provider, state.currentFolderId)
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isBusyAction = false,
                        busyMessage = null,
                        errorMessage = err.message ?: "Failed to upload edited image"
                    )
                }
            } finally {
                tmpFile.delete()
            }
        }
    }

    fun launchAdditionalGooglePhotosPick(onReadyToOpen: (GooglePhotosPickerSession) -> Unit) {
        val state = _uiState.value
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) as? GooglePhotosCloudProvider ?: return@launch
            _uiState.value = _uiState.value.copy(isBusyAction = true, busyMessage = "Starting Google Photos Picker...")
            provider.createPickerSession()
                .onSuccess { session ->
                    _uiState.value = _uiState.value.copy(
                        isBusyAction = false,
                        busyMessage = null,
                        pendingPickerSession = session
                    )
                    onReadyToOpen(session)
                    // Background poll while picker tab is open
                    provider.waitAndImportPickedItems(session)
                        .onSuccess { items ->
                            _uiState.value = _uiState.value.copy(
                                pendingPickerSession = null,
                                infoMessage = "Added ${items.size} item(s) from Google Photos Picker"
                            )
                            loadFolderContent(provider, null)
                        }
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isBusyAction = false,
                        busyMessage = null,
                        errorMessage = err.message ?: "Could not start Google Photos Picker"
                    )
                }
        }
    }

    fun importPendingGooglePhotosPick() {
        val session = _uiState.value.pendingPickerSession ?: return
        val state = _uiState.value
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) as? GooglePhotosCloudProvider ?: return@launch
            _uiState.value = _uiState.value.copy(isBusyAction = true, busyMessage = "Importing picked photos...")
            val ready = provider.isSessionMediaReady(session.sessionId).getOrDefault(false)
            if (!ready) {
                _uiState.value = _uiState.value.copy(
                    isBusyAction = false,
                    busyMessage = null,
                    errorMessage = "Tap Done in Google Photos Picker first."
                )
                return@launch
            }
            provider.importSessionItems(session.sessionId)
                .onSuccess { items ->
                    _uiState.value = _uiState.value.copy(
                        isBusyAction = false,
                        busyMessage = null,
                        pendingPickerSession = null,
                        infoMessage = "Added ${items.size} item(s) from Google Photos Picker"
                    )
                    loadFolderContent(provider, null)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isBusyAction = false,
                        busyMessage = null,
                        errorMessage = err.message ?: "Import failed"
                    )
                }
        }
    }

    fun importTele2DriveMedia() {
        val state = _uiState.value
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) as? Tele2DriveCloudProvider ?: return@launch
            _uiState.value = _uiState.value.copy(
                isBusyAction = true,
                busyMessage = "Scanning Saved Messages & Telegram channels for media..."
            )
            provider.importExistingTelegramMedia()
                .onSuccess { count ->
                    _uiState.value = _uiState.value.copy(
                        isBusyAction = false,
                        busyMessage = null,
                        tele2driveEncrypted = provider.hasRemoteEncryption(),
                        tele2driveUnlocked = provider.isEncryptionUnlocked(),
                        infoMessage = if (count > 0) {
                            "Imported $count new media item(s) from Telegram"
                        } else {
                            "Telegram media index is already up to date"
                        }
                    )
                    loadFolderContent(provider, state.currentFolderId)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isBusyAction = false,
                        busyMessage = null,
                        errorMessage = err.message ?: "Telegram media import failed"
                    )
                }
        }
    }

    fun applyTele2DriveEncryptionPassphrase(passphrase: String) {
        val state = _uiState.value
        if (passphrase.isBlank()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Enter an encryption password.")
            return
        }
        viewModelScope.launch {
            val provider = resolveOrRegisterProvider(state.configId) as? Tele2DriveCloudProvider ?: return@launch
            val unlockingExisting = provider.hasRemoteEncryption()
            _uiState.value = _uiState.value.copy(
                isBusyAction = true,
                busyMessage = if (unlockingExisting) "Unlocking Tele2Drive encryption..." else "Enabling Tele2Drive AES-256-CTR encryption..."
            )
            val res = if (unlockingExisting) {
                provider.unlockEncryption(passphrase)
            } else {
                provider.enableEncryption(passphrase)
            }
            res.onSuccess {
                _uiState.value = _uiState.value.copy(
                    isBusyAction = false,
                    busyMessage = null,
                    tele2driveEncrypted = provider.hasRemoteEncryption(),
                    tele2driveUnlocked = provider.isEncryptionUnlocked(),
                    infoMessage = if (unlockingExisting) {
                        "Tele2Drive encrypted files unlocked"
                    } else {
                        "Tele2Drive AES-256-CTR encryption enabled for future uploads"
                    }
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isBusyAction = false,
                    busyMessage = null,
                    errorMessage = err.message ?: "Failed to verify Tele2Drive encryption password"
                )
            }
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(errorMessage = null, infoMessage = null)
    }

    private fun buildEditedCopyName(original: String): String {
        val dot = original.lastIndexOf('.')
        return if (dot > 0) {
            original.substring(0, dot) + "_edited" + original.substring(dot)
        } else {
            "${original}_edited.jpg"
        }
    }

    private data class UriFileInfo(val name: String, val mimeType: String, val size: Long)
    private data class EditedMediaResult(val uri: Uri, val name: String, val mimeType: String)

    private fun queryUriFileInfo(uri: Uri): UriFileInfo? {
        var name = "upload_${System.currentTimeMillis()}.jpg"
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (nIdx >= 0 && !c.isNull(nIdx)) name = c.getString(nIdx)
                if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx)
            }
        }
        val rawMime = context.contentResolver.getType(uri)
        val mime = CloudMediaFilter.inferMimeType(name, rawMime) ?: return null
        if (!CloudMediaFilter.isMediaFile(name, mime)) return null
        return UriFileInfo(name = name, mimeType = mime, size = size.coerceAtLeast(0L))
    }

    private fun saveStreamToDeviceMediaStore(item: CloudMediaItem, stream: java.io.InputStream) {
        val resolver = context.contentResolver
        val isVideo = item.isVideo
        val collection = if (isVideo) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val relDir = if (isVideo) "${Environment.DIRECTORY_MOVIES}/Galaxy Cloud" else "${Environment.DIRECTORY_PICTURES}/Galaxy Cloud"
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
            put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val insertedUri = resolver.insert(collection, cv)
            ?: throw IllegalStateException("Failed to create MediaStore entry for ${item.name}")
        stream.use { input ->
            resolver.openOutputStream(insertedUri)?.buffered()?.use { output ->
                input.copyTo(output)
            } ?: throw IllegalStateException("Failed to write MediaStore output")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(insertedUri, done, null, null)
        }
    }

    private fun findMostRecentEditedMedia(minAddedMillis: Long): EditedMediaResult? {
        val minSec = minAddedMillis / 1000L
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.DATE_ADDED
        )
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            "${MediaStore.Images.Media.DATE_ADDED} >= ?",
            arrayOf(minSec.toString()),
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(c.getColumnIndexOrThrow(MediaStore.Images.Media._ID))
                val name = c.getString(c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)) ?: "edited.jpg"
                val mime = c.getString(c.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)) ?: "image/jpeg"
                val uri = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id.toString())
                return EditedMediaResult(uri, name, mime)
            }
        }
        return null
    }
}
