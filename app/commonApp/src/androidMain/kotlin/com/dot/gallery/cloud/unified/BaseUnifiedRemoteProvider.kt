package com.dot.gallery.cloud.unified

import com.dot.gallery.cloud.core.CloudAlbum
import com.dot.gallery.cloud.core.CloudAuthToken
import com.dot.gallery.cloud.core.CloudServerConfig
import com.dot.gallery.cloud.core.CloudServerInfo
import com.dot.gallery.cloud.core.CloudStorageInfo
import com.dot.gallery.cloud.core.ConnectionState
import com.dot.gallery.cloud.core.Disconnectable
import com.dot.gallery.cloud.core.ProviderCapability
import com.dot.gallery.cloud.core.ThumbnailSize
import com.dot.gallery.cloud.core.capabilities.RemoteMediaProvider
import com.dot.gallery.core.Resource
import com.dot.gallery.data.entity.CloudMediaEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow

/**
 * Shared adapter bridging the unified [CloudProvider] contract with Galaxy's existing
 * [RemoteMediaProvider] registry and media pipelines (Sketch, ExoPlayer, ZoomImage,
 * CloudAccountsScreen, and CloudProviderSettingsScreen).
 */
abstract class BaseUnifiedRemoteProvider : CloudProvider, RemoteMediaProvider, CloudBinaryContentProvider, Disconnectable {

    protected val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    @Volatile
    protected var boundConfig: CloudServerConfig? = null

    override var configId: Long = 0L
        protected set

    override val displayName: String
        get() = providerType.displayName

    override val isAvailable: Boolean
        get() = true

    override fun configure(config: CloudServerConfig) {
        boundConfig = config
        configId = config.id
    }

    override suspend fun testConnection(config: CloudServerConfig): Result<CloudServerInfo> {
        configure(config)
        return getAccountInfo().map { info ->
            CloudServerInfo(
                version = providerType.displayName,
                serverName = info.displayName.ifBlank { info.email },
                storageUsed = info.usedBytes,
                storageTotal = info.totalBytes
            )
        }
    }

    override suspend fun authenticate(config: CloudServerConfig): Result<CloudAuthToken> {
        configure(config)
        return authenticate().map { details ->
            CloudAuthToken(
                accessToken = config.id.toString(),
                userEmail = details.email
            )
        }
    }

    override fun disconnect() {
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            signOutAndRevoke()
        }
    }

    override suspend fun getStorageInfo(): Result<CloudStorageInfo> =
        getAccountInfo().map { info ->
            CloudStorageInfo(usedBytes = info.usedBytes, totalBytes = info.totalBytes)
        }

    override fun getRemoteAssets(page: Int, pageSize: Int): Flow<Resource<List<CloudMediaEntity>>> = flow {
        val items = mutableListOf<CloudMediaEntity>()
        var token: String? = null
        var currentPage = 0
        do {
            val res = listMedia(folderId = null, pageToken = token, pageSize = pageSize)
            if (res.isFailure) {
                emit(Resource.Error(res.exceptionOrNull()?.message ?: "Failed to list media"))
                return@flow
            }
            val pageData = res.getOrThrow()
            if (currentPage == page || page == 0) {
                items.addAll(pageData.items.map { it.toEntity() })
            }
            token = pageData.nextPageToken
            currentPage++
        } while (token != null && currentPage <= page)
        emit(Resource.Success(items))
    }

    override fun getRemoteAlbums(): Flow<Resource<List<CloudAlbum>>> = flow {
        if (!supportsFolders) {
            emit(Resource.Success(emptyList()))
            return@flow
        }
        val res = listFolders(parentFolderId = null, pageToken = null)
        if (res.isSuccess) {
            val albums = res.getOrThrow().items.map { folder ->
                CloudAlbum(
                    remoteId = folder.folderId,
                    providerType = providerType,
                    serverConfigId = configId,
                    name = folder.name,
                    assetCount = 0
                )
            }
            emit(Resource.Success(albums))
        } else {
            emit(Resource.Error(res.exceptionOrNull()?.message ?: "Failed to load folders"))
        }
    }

    override fun getRemoteAlbumMedia(albumId: String): Flow<Resource<List<CloudMediaEntity>>> = flow {
        val res = listMedia(folderId = albumId, pageToken = null, pageSize = 200)
        if (res.isSuccess) {
            emit(Resource.Success(res.getOrThrow().items.map { it.toEntity() }))
        } else {
            emit(Resource.Error(res.exceptionOrNull()?.message ?: "Failed to list folder media"))
        }
    }

    override fun getRemoteFavorites(): Flow<Resource<List<CloudMediaEntity>>> = flow {
        emit(Resource.Success(emptyList()))
    }

    override fun getRemoteTrashed(): Flow<Resource<List<CloudMediaEntity>>> = flow {
        emit(Resource.Success(emptyList()))
    }

    override fun getRemoteArchived(): Flow<Resource<List<CloudMediaEntity>>> = flow {
        emit(Resource.Success(emptyList()))
    }

    override suspend fun toggleFavorite(remoteId: String, favorite: Boolean): Result<Unit> =
        Result.failure(UnsupportedOperationException("Favorites not supported by $providerType"))

    override suspend fun toggleArchive(remoteId: String, archived: Boolean): Result<Unit> =
        Result.failure(UnsupportedOperationException("Archive not supported by $providerType"))

    override suspend fun trashAsset(remoteId: String): Result<Unit> = deleteAsset(remoteId)

    override suspend fun restoreAsset(remoteId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Restore not supported by $providerType"))

    override suspend fun deleteAsset(remoteId: String): Result<Unit> = deleteFile(remoteId)

    override suspend fun emptyTrash(): Result<Unit> =
        Result.failure(UnsupportedOperationException("Empty trash not supported by $providerType"))

    override suspend fun restoreAllTrash(): Result<Unit> =
        Result.failure(UnsupportedOperationException("Restore trash not supported by $providerType"))

    override suspend fun createAlbum(name: String): Result<CloudAlbum> =
        createFolder(parentFolderId = null, name = name).map {
            CloudAlbum(
                remoteId = it.folderId,
                providerType = providerType,
                serverConfigId = configId,
                name = it.name,
                assetCount = 0
            )
        }

    override suspend fun addToAlbum(albumId: String, assetIds: List<String>): Result<Unit> {
        for (id in assetIds) {
            val res = moveFile(id, albumId)
            if (res.isFailure) return res
        }
        return Result.success(Unit)
    }

    override suspend fun search(query: String): Result<List<CloudMediaEntity>> {
        val needle = query.trim().lowercase()
        val listed = listMedia(folderId = null, pageToken = null, pageSize = 200)
        return listed.map { page ->
            page.items
                .filter { needle.isBlank() || it.name.lowercase().contains(needle) }
                .map { it.toEntity() }
        }
    }

    override suspend fun getThumbnailUrl(remoteId: String): String =
        getThumbnailUrl(remoteId, ThumbnailSize.PREVIEW)

    protected fun CloudMediaItem.toEntity(): CloudMediaEntity = CloudMediaEntity(
        remoteId = remoteId,
        providerType = providerType,
        serverConfigId = configId,
        label = name,
        path = path,
        relativePath = parentId.orEmpty(),
        mimeType = mimeType,
        timestamp = modifiedAtMillis.takeIf { it > 0L } ?: createdAtMillis,
        takenTimestamp = createdAtMillis.takeIf { it > 0L },
        size = sizeBytes,
        width = width,
        height = height,
        duration = durationMillis?.toString() ?: if (isVideo) "" else null,
        thumbnailUrl = thumbnailUrl,
        originalUrl = originalUrl
    )
}
