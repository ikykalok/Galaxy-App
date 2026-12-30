package com.dot.gallery.cloud.dropbox

import android.content.Context
import com.dot.gallery.BuildConfig
import com.dot.gallery.cloud.core.CloudAlbum
import com.dot.gallery.cloud.core.CloudServerConfig
import com.dot.gallery.cloud.core.ConnectionState
import com.dot.gallery.cloud.core.Disconnectable
import com.dot.gallery.cloud.core.ProviderCapability
import com.dot.gallery.cloud.core.ProviderType
import com.dot.gallery.cloud.core.ThumbnailSize
import com.dot.gallery.cloud.unified.BaseUnifiedRemoteProvider
import com.dot.gallery.cloud.unified.CloudAccountDetails
import com.dot.gallery.cloud.unified.CloudCredentialStore
import com.dot.gallery.cloud.unified.CloudFolderItem
import com.dot.gallery.cloud.unified.CloudMediaFilter
import com.dot.gallery.cloud.unified.CloudMediaItem
import com.dot.gallery.cloud.unified.CloudPageResult
import com.dot.gallery.cloud.unified.DropboxSecret
import com.dot.gallery.core.Resource
import com.dropbox.core.DbxException
import com.dropbox.core.DbxRequestConfig
import com.dropbox.core.RateLimitException
import com.dropbox.core.InvalidAccessTokenException
import com.dropbox.core.android.Auth
import com.dropbox.core.oauth.DbxCredential
import com.dropbox.core.v2.DbxClientV2
import com.dropbox.core.v2.files.CommitInfo
import com.dropbox.core.v2.files.FileMetadata
import com.dropbox.core.v2.files.FolderMetadata
import com.dropbox.core.v2.files.PathOrLink
import com.dropbox.core.v2.files.PhotoMetadata
import com.dropbox.core.v2.files.ThumbnailFormat
import com.dropbox.core.v2.files.UploadSessionCursor
import com.dropbox.core.v2.files.VideoMetadata
import com.dropbox.core.v2.files.WriteMode
import com.dropbox.core.v2.files.ThumbnailSize as DbxThumbnailSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

/**
 * Dropbox cloud media provider using official `dropbox-core-sdk` + `dropbox-android-sdk` PKCE
 * (ZERO App Secret in APK or repo). Stores Keystore-encrypted [DbxCredential] refresh/access
 * tokens via [CloudCredentialStore], enforces media-only browsing, supports chunked uploads,
 * thumbnails via `getThumbnailV2Builder`, streaming downloads, move, delete, and edit save-back.
 */
class DropboxCloudProvider(
    private val context: Context,
    private val credentialStore: CloudCredentialStore
) : BaseUnifiedRemoteProvider(context), Disconnectable {

    override val providerType: ProviderType = ProviderType.DROPBOX
    override val capabilities: Set<ProviderCapability> = setOf(
        ProviderCapability.REMOTE_ALBUMS,
        ProviderCapability.REMOTE_ASSETS,
        ProviderCapability.SYNC
    )

    private val clientMutex = Mutex()
    private val tempLinks = ConcurrentHashMap<String, Pair<String, Long>>()

    @Volatile
    private var cachedCredential: DbxCredential? = null

    private fun requestConfig(): DbxRequestConfig =
        DbxRequestConfig.newBuilder("Galaxy/${BuildConfig.VERSION_NAME.ifBlank { "1.0.11" }}").build()

    private suspend fun <T> withAuthRetry(block: (DbxClientV2) -> T): T {
        val firstClient = getClient()
        return try {
            block(firstClient)
        } catch (_: InvalidAccessTokenException) {
            refreshToken()
            block(getClient())
        }
    }

    override fun configure(config: CloudServerConfig) {
        super.configure(config)
        val hasCred = runBlocking(Dispatchers.IO) {
            val s = credentialStore.getBundle(config.id).dropbox
            s != null && (s.accessToken.isNotBlank() || s.refreshToken.isNotBlank())
        }
        _connectionState.value = if (hasCred) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
    }

    private suspend fun getClient(): DbxClientV2 = clientMutex.withLock {
        val secret = credentialStore.getBundle(configId).dropbox
            ?: throw IllegalStateException("Dropbox is not connected. Please authorize Dropbox.")
        val appKey = secret.appKey.ifBlank { BuildConfig.DROPBOX_APP_KEY }
        val cred = cachedCredential ?: DbxCredential(
            secret.accessToken,
            secret.expiresAtMillis,
            secret.refreshToken.ifBlank { null },
            appKey.ifBlank { null }
        ).also { cachedCredential = it }

        if (cred.aboutToExpire() && !cred.refreshToken.isNullOrBlank()) {
            val refreshed = runCatching {
                cred.refresh(requestConfig())
            }
            if (refreshed.isSuccess && configId > 0L) {
                credentialStore.updateBundle(configId) { bundle ->
                    bundle.copy(
                        dropbox = (bundle.dropbox ?: DropboxSecret()).copy(
                            accessToken = cred.accessToken,
                            expiresAtMillis = cred.expiresAt,
                            refreshToken = cred.refreshToken.orEmpty(),
                            appKey = cred.appKey.orEmpty()
                        )
                    )
                }
            }
        }
        DbxClientV2(requestConfig(), cred)
    }

    override suspend fun authenticate(): Result<CloudAccountDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val details = getAccountInfo().getOrThrow()
            _connectionState.value = ConnectionState.CONNECTED
            details
        }.onFailure {
            _connectionState.value = ConnectionState.ERROR
        }
    }

    override suspend fun refreshToken(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val secret = credentialStore.getBundle(configId).dropbox
                ?: throw IllegalStateException("Dropbox credentials missing")
            val cred = cachedCredential ?: DbxCredential(
                secret.accessToken,
                secret.expiresAtMillis,
                secret.refreshToken.ifBlank { null },
                secret.appKey.ifBlank { BuildConfig.DROPBOX_APP_KEY }
            )
            cred.refresh(requestConfig())
            cachedCredential = cred
            if (configId > 0L) {
                credentialStore.updateBundle(configId) { bundle ->
                    bundle.copy(
                        dropbox = (bundle.dropbox ?: DropboxSecret()).copy(
                            accessToken = cred.accessToken,
                            expiresAtMillis = cred.expiresAt,
                            refreshToken = cred.refreshToken.orEmpty()
                        )
                    )
                }
            }
            _connectionState.value = ConnectionState.CONNECTED
        }.onFailure {
            _connectionState.value = ConnectionState.ERROR
        }
    }

    override suspend fun listMedia(
        folderId: String?,
        pageToken: String?,
        pageSize: Int
    ): Result<CloudPageResult<CloudMediaItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedPath = normalizeFolderPath(folderId)
            val result = withAuthRetry { client ->
                if (pageToken.isNullOrBlank()) {
                    client.files().listFolderBuilder(normalizedPath)
                        .withRecursive(folderId.isNullOrBlank())
                        .withIncludeMediaInfo(true)
                        .withLimit(pageSize.coerceIn(1, 500).toLong())
                        .start()
                } else {
                    client.files().listFolderContinue(pageToken)
                }
            }

            val items = result.entries
                .filterIsInstance<FileMetadata>()
                .mapNotNull { meta -> meta.toCloudMediaItem() }
                .sortedByDescending { maxOf(it.modifiedAtMillis, it.createdAtMillis) }

            val nextCursor = if (result.hasMore) result.cursor else null
            CloudPageResult(items = items, nextPageToken = nextCursor, hasMore = result.hasMore)
        }
    }

    override fun getRemoteAlbums(): Flow<Resource<List<CloudAlbum>>> = flow {
        try {
            val client = try {
                getClient().also { /* ensure token valid */ }
            } catch (_: InvalidAccessTokenException) {
                refreshToken()
                getClient()
            }
            val foldersByPath = LinkedHashMap<String, FolderMetadata>()
            val mediaCountByFolder = HashMap<String, Int>()
            val coverByFolder = HashMap<String, Pair<String, Long>>()

            var res = client.files().listFolderBuilder("")
                .withRecursive(true)
                .withIncludeMediaInfo(true)
                .withLimit(1000L)
                .start()
            while (true) {
                for (entry in res.entries) {
                    when (entry) {
                        is FolderMetadata -> {
                            val key = (entry.pathLower ?: entry.pathDisplay ?: "").trimEnd('/')
                            if (key.isNotEmpty()) foldersByPath[key] = entry
                        }
                        is FileMetadata -> {
                            if (CloudMediaFilter.isMediaFile(entry.name, null)) {
                                val remotePath = entry.pathLower ?: entry.pathDisplay ?: continue
                                val parent = remotePath.substringBeforeLast('/', "").trimEnd('/')
                                if (parent.isNotEmpty()) {
                                    mediaCountByFolder[parent] = (mediaCountByFolder[parent] ?: 0) + 1
                                    val ts = entry.serverModified?.time ?: entry.clientModified?.time ?: 0L
                                    val prev = coverByFolder[parent]
                                    if (prev == null || ts > prev.second) {
                                        coverByFolder[parent] = remotePath to ts
                                    }
                                }
                            }
                        }
                    }
                }
                if (!res.hasMore) break
                res = client.files().listFolderContinue(res.cursor)
            }

            val allFolderKeys = (foldersByPath.keys + mediaCountByFolder.keys).toSet()
            val albums = allFolderKeys.mapNotNull { key ->
                val count = mediaCountByFolder[key] ?: 0
                if (count <= 0) return@mapNotNull null
                val meta = foldersByPath[key]
                val cover = coverByFolder[key]
                CloudAlbum(
                    remoteId = key,
                    providerType = providerType,
                    serverConfigId = configId,
                    name = meta?.name ?: key.substringAfterLast('/'),
                    assetCount = count,
                    thumbnailAssetId = cover?.first,
                    updatedAt = cover?.second ?: 0L
                )
            }.sortedBy { it.name.lowercase() }
            emit(Resource.Success(albums))
        } catch (e: Exception) {
            emit(Resource.Error(e.message ?: "Failed to load Dropbox albums"))
        }
    }

    override suspend fun listFolders(
        parentFolderId: String?,
        pageToken: String?
    ): Result<CloudPageResult<CloudFolderItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedPath = normalizeFolderPath(parentFolderId)
            val result = withAuthRetry { client ->
                if (pageToken.isNullOrBlank()) {
                    client.files().listFolderBuilder(normalizedPath)
                        .withRecursive(false)
                        .withLimit(200L)
                        .start()
                } else {
                    client.files().listFolderContinue(pageToken)
                }
            }

            val folders = result.entries
                .filterIsInstance<FolderMetadata>()
                .sortedBy { it.name.lowercase() }
                .map { folder ->
                    val path = folder.pathLower ?: folder.pathDisplay ?: folder.id
                    CloudFolderItem(
                        folderId = path,
                        name = folder.name,
                        path = folder.pathDisplay ?: folder.name,
                        parentId = path.substringBeforeLast('/', "").ifBlank { null }
                    )
                }
            val nextCursor = if (result.hasMore) result.cursor else null
            CloudPageResult(items = folders, nextPageToken = nextCursor, hasMore = result.hasMore)
        }
    }

    override suspend fun createFolder(parentFolderId: String?, name: String): Result<CloudFolderItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val client = getClient()
                val parent = normalizeFolderPath(parentFolderId).trimEnd('/')
                val fullPath = "$parent/${name.trim()}".let { if (it.startsWith('/')) it else "/$it" }
                val folder = client.files().createFolderV2(fullPath).metadata
                val resolvedPath = folder.pathLower ?: folder.pathDisplay ?: fullPath
                CloudFolderItem(
                    folderId = resolvedPath,
                    name = folder.name,
                    path = folder.pathDisplay ?: folder.name,
                    parentId = parentFolderId
                )
            }
        }

    // Dropbox thumbnails are fetched via POST API (`getThumbnailV2Builder`) through fetchThumbnailBytes
    override fun getThumbnailUrl(remoteId: String, size: ThumbnailSize): String = ""

    override fun getOriginalUrl(remoteId: String): String {
        val now = System.currentTimeMillis()
        val cached = tempLinks[remoteId]
        if (cached != null && now < cached.second) return cached.first
        return runBlocking(Dispatchers.IO) {
            runCatching {
                val link = getClient().files().getTemporaryLink(remoteId).link
                tempLinks[remoteId] = link to (now + 30L * 60L * 1000L)
                link
            }.getOrDefault("")
        }
    }

    override fun getAuthHeaders(): Map<String, String> = emptyMap()

    override suspend fun fetchThumbnailBytes(remoteId: String, size: ThumbnailSize): ByteArray? =
        withContext(Dispatchers.IO) {
            val dbxSize = if (size == ThumbnailSize.THUMBNAIL) {
                DbxThumbnailSize.W256H256
            } else {
                DbxThumbnailSize.W640H480
            }
            for (attempt in 0..1) {
                try {
                    val client = getClient()
                    val result = client.files().getThumbnailV2Builder(PathOrLink.path(remoteId))
                        .withFormat(ThumbnailFormat.JPEG)
                        .withSize(dbxSize)
                        .start().use { downloader ->
                            ByteArrayOutputStream().use { baos ->
                                downloader.download(baos)
                                baos.toByteArray().takeIf { it.isNotEmpty() }
                            }
                        }
                    if (result != null) return@withContext result
                } catch (e: InvalidAccessTokenException) {
                    if (attempt == 0) {
                        refreshToken()
                        continue
                    }
                    return@withContext null
                } catch (e: RateLimitException) {
                    if (attempt == 0) {
                        delay(e.backoffMillis.coerceIn(200L, 2500L))
                        continue
                    }
                    return@withContext null
                } catch (_: DbxException) {
                    if (attempt == 0) {
                        delay(200L)
                        continue
                    }
                    return@withContext null
                } catch (_: Exception) {
                    return@withContext null
                }
            }
            null
        }

    override suspend fun downloadOriginalToFile(remoteId: String, target: File): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val client = getClient()
                target.parentFile?.mkdirs()
                client.files().download(remoteId).use { downloader ->
                    target.outputStream().buffered().use { out ->
                        downloader.download(out)
                    }
                }
                target.isFile && target.length() > 0L
            }.getOrDefault(false)
        }

    override suspend fun openOriginalStream(remoteId: String): InputStream? =
        downloadStream(remoteId).getOrNull()

    override suspend fun downloadStream(
        remoteId: String,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): Result<InputStream> = withContext(Dispatchers.IO) {
        runCatching {
            val client = getClient()
            val downloader = client.files().download(remoteId)
            val total = downloader.result?.size ?: 0L
            val raw = downloader.inputStream
            var readSoFar = 0L
            object : FilterInputStream(raw) {
                override fun read(): Int {
                    val b = super.read()
                    if (b >= 0) {
                        readSoFar++
                        onProgress(readSoFar, total)
                    }
                    return b
                }

                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val n = super.read(b, off, len)
                    if (n > 0) {
                        readSoFar += n
                        onProgress(readSoFar, total)
                    }
                    return n
                }

                override fun close() {
                    runCatching { super.close() }
                    runCatching { downloader.close() }
                }
            }
        }
    }

    override suspend fun uploadStream(
        folderId: String?,
        fileName: String,
        mimeType: String,
        totalBytes: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (bytesWritten: Long, totalBytes: Long) -> Unit
    ): Result<CloudMediaItem> = uploadInternal(
        destPath = buildDestPath(folderId, fileName),
        overwrite = false,
        totalBytes = totalBytes,
        inputStreamProvider = inputStreamProvider,
        onProgress = onProgress
    )

    suspend fun overwriteFile(
        remotePath: String,
        file: File,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): Result<CloudMediaItem> = uploadInternal(
        destPath = if (remotePath.startsWith('/')) remotePath else "/$remotePath",
        overwrite = true,
        totalBytes = file.length(),
        inputStreamProvider = { file.inputStream().buffered() },
        onProgress = onProgress
    )

    private suspend fun uploadInternal(
        destPath: String,
        overwrite: Boolean,
        totalBytes: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (Long, Long) -> Unit
    ): Result<CloudMediaItem> = withContext(Dispatchers.IO) {
        runCatching {
            val client = getClient()
            val mode = if (overwrite) WriteMode.OVERWRITE else WriteMode.ADD
            val meta: FileMetadata = if (totalBytes in 1L..SIMPLE_UPLOAD_THRESHOLD) {
                inputStreamProvider().use { stream ->
                    client.files().uploadBuilder(destPath)
                        .withMode(mode)
                        .withAutorename(!overwrite)
                        .withClientModified(Date())
                        .uploadAndFinish(stream) { uploaded ->
                            onProgress(uploaded, totalBytes)
                        }
                }
            } else {
                // Chunked Upload Session (4 MiB chunks) for videos and unknown-length streams
                val chunkBuf = ByteArray(CHUNK_SIZE_BYTES)
                var offset = 0L
                var sessionId: String? = null
                inputStreamProvider().use { stream ->
                    while (true) {
                        var filled = 0
                        while (filled < CHUNK_SIZE_BYTES) {
                            val r = stream.read(chunkBuf, filled, CHUNK_SIZE_BYTES - filled)
                            if (r < 0) break
                            filled += r
                        }
                        if (filled == 0 && sessionId != null) break
                        val slice = chunkBuf.copyOf(filled)
                        if (sessionId == null) {
                            sessionId = client.files().uploadSessionStart()
                                .uploadAndFinish(ByteArrayInputStream(slice))
                                .sessionId
                        } else {
                            val cursor = UploadSessionCursor(sessionId, offset)
                            client.files().uploadSessionAppendV2(cursor)
                                .uploadAndFinish(ByteArrayInputStream(slice))
                        }
                        offset += filled
                        onProgress(offset, totalBytes.coerceAtLeast(offset))
                        if (filled < CHUNK_SIZE_BYTES) break
                    }
                }
                val sid = sessionId ?: client.files().uploadSessionStart()
                    .uploadAndFinish(ByteArrayInputStream(ByteArray(0)))
                    .sessionId
                val commit = CommitInfo.newBuilder(destPath)
                    .withMode(mode)
                    .withAutorename(!overwrite)
                    .withClientModified(Date())
                    .build()
                client.files().uploadSessionFinish(UploadSessionCursor(sid, offset), commit)
                    .uploadAndFinish(ByteArrayInputStream(ByteArray(0)))
            }
            meta.toCloudMediaItem() ?: CloudMediaItem(
                remoteId = meta.pathLower ?: meta.id,
                providerType = providerType,
                configId = configId,
                name = meta.name,
                path = meta.pathDisplay ?: meta.name,
                mimeType = CloudMediaFilter.inferMimeType(meta.name) ?: "image/jpeg",
                isVideo = CloudMediaFilter.isVideoFile(meta.name),
                sizeBytes = meta.size,
                modifiedAtMillis = meta.serverModified.time
            )
        }
    }

    override suspend fun moveFile(remoteId: String, destinationFolderId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val client = getClient()
                val fileName = remoteId.substringAfterLast('/')
                val destPath = buildDestPath(destinationFolderId, fileName)
                client.files().moveV2(remoteId, destPath)
                tempLinks.remove(remoteId)
                Unit
            }
        }

    override suspend fun deleteFile(remoteId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val client = getClient()
            client.files().deleteV2(remoteId)
            tempLinks.remove(remoteId)
            Unit
        }
    }

    override suspend fun getAccountInfo(): Result<CloudAccountDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val client = getClient()
            val acct = client.users().currentAccount
            val usage = client.users().spaceUsage
            val alloc = usage.allocation
            val total = when {
                alloc.isIndividual -> alloc.individualValue.allocated
                alloc.isTeam -> alloc.teamValue.allocated
                else -> 0L
            }
            CloudAccountDetails(
                email = acct.email,
                displayName = acct.name.displayName,
                usedBytes = usage.used,
                totalBytes = total,
                isReadOnly = false
            )
        }
    }

    override suspend fun signOutAndRevoke(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            runCatching { getClient().auth().tokenRevoke() }
            cachedCredential = null
            tempLinks.clear()
            credentialStore.updateBundle(configId) { it.copy(dropbox = null) }
            _connectionState.value = ConnectionState.DISCONNECTED
        }
    }

    private fun FileMetadata.toCloudMediaItem(): CloudMediaItem? {
        if (!CloudMediaFilter.isMediaFile(name, null)) return null
        val mime = CloudMediaFilter.inferMimeType(name, null) ?: return null
        val isVideo = CloudMediaFilter.isVideoFile(name, mime)
        var width = 0
        var height = 0
        var duration: Long? = null
        var takenMs: Long = 0L

        val metaValue = mediaInfo?.let { if (it.isMetadata) it.metadataValue else null }
        when (metaValue) {
            is PhotoMetadata -> {
                width = metaValue.dimensions?.width?.toInt() ?: 0
                height = metaValue.dimensions?.height?.toInt() ?: 0
                takenMs = metaValue.timeTaken?.time ?: 0L
            }
            is VideoMetadata -> {
                width = metaValue.dimensions?.width?.toInt() ?: 0
                height = metaValue.dimensions?.height?.toInt() ?: 0
                duration = metaValue.duration?.takeIf { it > 0L }
                takenMs = metaValue.timeTaken?.time ?: 0L
            }
        }
        val remotePath = pathLower ?: pathDisplay ?: id
        return CloudMediaItem(
            remoteId = remotePath,
            providerType = providerType,
            configId = configId,
            name = name,
            path = pathDisplay ?: name,
            parentId = remotePath.substringBeforeLast('/', "").ifBlank { null },
            mimeType = mime,
            isVideo = isVideo,
            sizeBytes = size,
            createdAtMillis = takenMs.takeIf { it > 0L } ?: clientModified.time,
            modifiedAtMillis = serverModified.time,
            width = width,
            height = height,
            durationMillis = duration,
            thumbnailUrl = "",
            originalUrl = "",
            canDeleteRemote = true,
            canMoveRemote = true,
            canUpload = true,
            canEditWriteBack = true
        )
    }

    private fun normalizeFolderPath(folderId: String?): String {
        val trimmed = folderId?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "/") return ""
        return if (trimmed.startsWith('/')) trimmed.trimEnd('/') else "/$trimmed"
    }

    private fun buildDestPath(folderId: String?, fileName: String): String {
        val folder = normalizeFolderPath(folderId)
        val cleanName = fileName.trimStart('/')
        return "$folder/$cleanName"
    }

    companion object {
        private const val SIMPLE_UPLOAD_THRESHOLD = 4L * 1024L * 1024L
        private const val CHUNK_SIZE_BYTES = 4 * 1024 * 1024

        val PKCE_SCOPES = listOf(
            "account_info.read",
            "files.metadata.read",
            "files.content.read",
            "files.content.write",
            "files.permanent_delete"
        )

        fun startPkceAuth(context: Context): Result<Unit> {
            val appKey = BuildConfig.DROPBOX_APP_KEY
            if (appKey.isBlank()) {
                return Result.failure(
                    IllegalStateException("Dropbox App Key is not configured in this build.")
                )
            }
            val cfg = DbxRequestConfig.newBuilder("Galaxy/${BuildConfig.VERSION_NAME.ifBlank { "1.0.10" }}").build()
            Auth.startOAuth2PKCE(context, appKey, cfg, PKCE_SCOPES)
            return Result.success(Unit)
        }

        fun consumeAuthResult(): DropboxSecret? {
            val cred = Auth.getDbxCredential() ?: return null
            val token = cred.accessToken.orEmpty()
            val refresh = cred.refreshToken.orEmpty()
            if (token.isBlank() && refresh.isBlank()) return null
            return DropboxSecret(
                accessToken = token,
                expiresAtMillis = cred.expiresAt,
                refreshToken = refresh,
                appKey = cred.appKey ?: BuildConfig.DROPBOX_APP_KEY
            )
        }
    }
}
