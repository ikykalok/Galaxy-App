package com.dot.gallery.cloud.unified

import android.content.Context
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
import com.dot.gallery.cloud.core.capabilities.SyncCapableProvider
import com.dot.gallery.cloud.core.capabilities.SyncDelta
import com.dot.gallery.core.Resource
import com.dot.gallery.data.entity.CloudMediaEntity
import com.dot.gallery.domain.model.Media
import com.dot.gallery.domain.uri.Uri
import com.dot.gallery.domain.util.getUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared adapter bridging the unified [CloudProvider] contract with Galaxy's existing
 * [RemoteMediaProvider] registry and media pipelines (Sketch, ExoPlayer, ZoomImage,
 * CloudAccountsScreen, and CloudProviderSettingsScreen).
 */
abstract class BaseUnifiedRemoteProvider(
    protected val appContext: Context
) : CloudProvider, RemoteMediaProvider, SyncCapableProvider, CloudBinaryContentProvider, Disconnectable {

    protected val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    @Volatile
    protected var boundConfig: CloudServerConfig? = null

    override var configId: Long = 0L
        protected set

    // Sequential cursor cache for O(N) paging in fetchAllCloudIndexPages without re-fetching earlier pages
    private val indexPageCursors = ConcurrentHashMap<Int, String?>()

    override val displayName: String
        get() = providerType.displayName

    override val isAvailable: Boolean
        get() = _connectionState.value == ConnectionState.CONNECTED

    override fun configure(config: CloudServerConfig) {
        boundConfig = config
        configId = config.id
        indexPageCursors.clear()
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
            val unlimited = info.totalBytes < 0L
            val pct = if (info.totalBytes > 0L) {
                (info.usedBytes.toDouble() / info.totalBytes.toDouble() * 100.0).coerceIn(0.0, 100.0)
            } else 0.0
            CloudStorageInfo(
                usedBytes = info.usedBytes.coerceAtLeast(0L),
                totalBytes = info.totalBytes,
                usedPercentage = pct,
                usedFormatted = android.text.format.Formatter.formatShortFileSize(
                    appContext,
                    info.usedBytes.coerceAtLeast(0L)
                ),
                totalFormatted = when {
                    unlimited -> "Unlimited"
                    info.totalBytes > 0L -> android.text.format.Formatter.formatShortFileSize(
                        appContext,
                        info.totalBytes
                    )
                    providerType == com.dot.gallery.cloud.core.ProviderType.GOOGLE_PHOTOS -> "Selected photos"
                    else -> "Unknown"
                }
            )
        }

    override fun getRemoteAssets(page: Int, pageSize: Int): Flow<Resource<List<CloudMediaEntity>>> = flow {
        val targetSize = pageSize.coerceAtLeast(1)
        if (page == 0) {
            indexPageCursors.clear()
        }
        var token: String? = if (page == 0) null else indexPageCursors[page]
        if (page > 0 && token == null) {
            // Either previous page hit the end cleanly, or an out-of-order page was requested
            var walk = 0
            var cursor: String? = null
            while (walk < page) {
                val step = listMedia(folderId = null, pageToken = cursor, pageSize = targetSize)
                if (step.isFailure) {
                    emit(Resource.Error(step.exceptionOrNull()?.message ?: "Failed to list media"))
                    return@flow
                }
                cursor = step.getOrThrow().nextPageToken ?: run {
                    emit(Resource.Success(emptyList()))
                    return@flow
                }
                walk++
                indexPageCursors[walk] = cursor
            }
            token = cursor
        }

        val items = mutableListOf<CloudMediaEntity>()
        var cursor: String? = token
        // Fill at least targetSize items while the server still has next pages so fetchAllCloudIndexPages
        // never terminates early on a short partial page (e.g. Drive/Dropbox filtered pages).
        do {
            val res = listMedia(folderId = null, pageToken = cursor, pageSize = targetSize)
            if (res.isFailure) {
                if (items.isNotEmpty()) break
                emit(Resource.Error(res.exceptionOrNull()?.message ?: "Failed to list media"))
                return@flow
            }
            val pageData = res.getOrThrow()
            items.addAll(pageData.items.map { it.toEntity() })
            cursor = pageData.nextPageToken
        } while (cursor != null && items.size < targetSize)

        if (cursor != null) {
            indexPageCursors[page + 1] = cursor
        } else {
            indexPageCursors.remove(page + 1)
        }
        emit(Resource.Success(items))
    }

    override suspend fun getSyncDelta(timestamp: Long, reconcileIndex: Boolean): Result<SyncDelta> {
        return runCatching {
            val all = ArrayList<CloudMediaEntity>()
            var cursor: String? = null
            var pages = 0
            val maxPages = if (reconcileIndex || timestamp <= 0L) 200 else 5
            do {
                val pageRes = listMedia(folderId = null, pageToken = cursor, pageSize = 200).getOrThrow()
                all.addAll(pageRes.items.map { it.toEntity() })
                cursor = pageRes.nextPageToken
                pages++
            } while (cursor != null && pages < maxPages)
            val distinct = all.distinctBy { it.remoteId }
            SyncDelta(
                items = distinct,
                deletedRemoteIds = emptyList(),
                completeRemoteIds = if (cursor == null && (reconcileIndex || timestamp <= 0L)) {
                    distinct.map { it.remoteId }
                } else {
                    null
                }
            )
        }
    }

    override suspend fun uploadAsset(
        localMedia: Media,
        targetPath: String?
    ): Result<CloudMediaEntity> = withContext(Dispatchers.IO) {
        if (!supportsUpload) {
            return@withContext Result.failure(UnsupportedOperationException("$providerType does not support uploads"))
        }
        runCatching {
            val uri = localMedia.getUri()
            val resolver = appContext.contentResolver
            val folderId = targetPath?.trim('/')?.ifBlank { null }
            val fileSize = localMedia.size.takeIf { it > 0L } ?: run {
                resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            }.coerceAtLeast(0L)
            uploadStream(
                folderId = folderId,
                fileName = localMedia.label,
                mimeType = localMedia.mimeType.ifBlank { "application/octet-stream" },
                totalBytes = fileSize,
                inputStreamProvider = {
                    resolver.openInputStream(uri)
                        ?: throw IllegalStateException("Cannot open local media URI: $uri")
                }
            ).getOrThrow().toEntity()
        }
    }

    override suspend fun downloadAsset(remoteId: String): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheDir = File(appContext.cacheDir, "cloud_sync_downloads").apply { mkdirs() }
            val safeName = remoteId.substringAfterLast('/')
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { "cloud_media" }
            val target = File(cacheDir, "${System.currentTimeMillis()}_$safeName")
            if (!downloadOriginalToFile(remoteId, target) || !target.isFile || target.length() <= 0L) {
                downloadStream(remoteId).getOrThrow().use { input ->
                    target.outputStream().buffered().use { out -> input.copyTo(out) }
                }
            }
            Uri.fromFile(target)
        }
    }

    override suspend fun bulkUploadCheck(hashes: List<String>): Result<Map<String, Boolean>> =
        Result.success(hashes.associateWith { false })

    override fun getRemoteAlbums(): Flow<Resource<List<CloudAlbum>>> = flow {
        if (!supportsFolders) {
            emit(Resource.Success(emptyList()))
            return@flow
        }
        val collected = mutableListOf<CloudAlbum>()
        var cursor: String? = null
        var pages = 0
        do {
            val res = listFolders(parentFolderId = null, pageToken = cursor)
            if (res.isFailure) {
                if (collected.isEmpty()) {
                    emit(Resource.Error(res.exceptionOrNull()?.message ?: "Failed to load folders"))
                    return@flow
                }
                break
            }
            val page = res.getOrThrow()
            page.items.forEach { folder ->
                collected.add(
                    CloudAlbum(
                        remoteId = folder.folderId,
                        providerType = providerType,
                        serverConfigId = configId,
                        name = folder.name,
                        assetCount = 0
                    )
                )
            }
            cursor = page.nextPageToken
            pages++
        } while (cursor != null && pages < 20)
        emit(Resource.Success(collected))
    }

    override fun getRemoteAlbumMedia(albumId: String): Flow<Resource<List<CloudMediaEntity>>> = flow {
        val collected = mutableListOf<CloudMediaEntity>()
        var cursor: String? = null
        var pages = 0
        do {
            val res = listMedia(folderId = albumId, pageToken = cursor, pageSize = 200)
            if (res.isFailure) {
                if (collected.isEmpty()) {
                    emit(Resource.Error(res.exceptionOrNull()?.message ?: "Failed to list folder media"))
                    return@flow
                }
                break
            }
            val page = res.getOrThrow()
            collected.addAll(page.items.map { it.toEntity() })
            cursor = page.nextPageToken
            pages++
        } while (cursor != null && pages < 50)
        emit(Resource.Success(collected.distinctBy { it.remoteId }))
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
