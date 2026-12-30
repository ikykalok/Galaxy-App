package com.dot.gallery.cloud.mega

import android.content.Context
import android.media.MediaMetadataRetriever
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
import com.dot.gallery.cloud.unified.MegaSessionSecret
import com.dot.gallery.core.Resource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * End-to-end encrypted MEGA cloud provider backed by the official `meganz/sdk` C++ engine
 * via [MegaEngine]. Stores ONLY Keystore-encrypted session tokens (`dumpSession`), never
 * plaintext passwords, and filters all node listings strictly to image/video media & folders.
 */
class MegaCloudProvider(
    private val context: Context,
    private val credentialStore: CloudCredentialStore
) : BaseUnifiedRemoteProvider(context), Disconnectable {

    override val providerType: ProviderType = ProviderType.MEGA
    override val capabilities: Set<ProviderCapability> = setOf(
        ProviderCapability.REMOTE_ALBUMS,
        ProviderCapability.REMOTE_ASSETS,
        ProviderCapability.SYNC
    )

    private val authMutex = Mutex()
    private val nodeNames = ConcurrentHashMap<Long, String>()

    @Volatile
    private var rootHandleCache: Long = -1L

    @Volatile
    private var engine: MegaEngine? = null

    @Volatile
    private var sessionActive = false

    private fun getOrCreateEngine(): MegaEngine {
        val current = engine
        if (current != null) return current
        val created = MegaEngine(
            context = context,
            accountKey = "cfg_${configId.coerceAtLeast(0L)}",
            appKey = BuildConfig.MEGA_APP_KEY,
            userAgent = "Galaxy/${BuildConfig.VERSION_NAME.ifBlank { "1.0.12" }}"
        )
        engine = created
        return created
    }

    override fun configure(config: CloudServerConfig) {
        super.configure(config)
        val hasSession = runBlocking(Dispatchers.IO) {
            credentialStore.getBundle(config.id).mega?.sessionToken?.isNotBlank() == true
        }
        sessionActive = false
        _connectionState.value = if (hasSession) ConnectionState.AUTHENTICATING else ConnectionState.DISCONNECTED
    }

    private suspend fun ensureSession(): MegaEngine = authMutex.withLock {
        val eng = getOrCreateEngine()
        if (sessionActive) return@withLock eng
        val secret = credentialStore.getBundle(configId).mega
            ?: throw IllegalStateException("MEGA account not connected")
        if (secret.sessionToken.isBlank()) {
            throw IllegalStateException("MEGA session missing; please sign in again")
        }
        _connectionState.value = ConnectionState.AUTHENTICATING
        val email = eng.loginWithSession(secret.sessionToken).getOrElse { err ->
            _connectionState.value = ConnectionState.ERROR
            throw err
        }
        sessionActive = true
        _connectionState.value = ConnectionState.CONNECTED
        if (email.isNotBlank() && secret.email.isBlank()) {
            credentialStore.updateBundle(configId) {
                it.copy(mega = secret.copy(email = email))
            }
        }
        eng
    }

    override suspend fun authenticate(): Result<CloudAccountDetails> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSession()
            getAccountInfo().getOrThrow()
        }.onFailure {
            _connectionState.value = ConnectionState.ERROR
        }
    }

    override suspend fun refreshToken(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSession().refreshNodes().getOrThrow()
        }
    }

    /** Signs in with email + password (+ optional 2FA code), returning [MegaAuthResult] for UI handling. */
    suspend fun loginInteractive(
        email: String,
        password: String,
        twoFactorPin: String? = null
    ): MegaAuthResult = withContext(Dispatchers.IO) {
        val eng = getOrCreateEngine()
        val result = eng.loginWithPassword(email, password, twoFactorPin)
        if (result is MegaAuthResult.Success) {
            sessionActive = true
            _connectionState.value = ConnectionState.CONNECTED
            if (configId > 0L) {
                credentialStore.updateBundle(configId) {
                    it.copy(
                        mega = MegaSessionSecret(
                            sessionToken = result.sessionToken,
                            email = result.email,
                            displayName = result.email
                        )
                    )
                }
            }
        }
        result
    }

    override suspend fun listMedia(
        folderId: String?,
        pageToken: String?,
        pageSize: Int
    ): Result<CloudPageResult<CloudMediaItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureSession()
            val rootHandle = eng.getRootHandle().also { if (it != -1L) rootHandleCache = it }
            val (allNodes, pathByHandle) = collectNodesWithPaths(eng, folderId, rootHandle)
            val mediaNodes = allNodes
                .filter { it.isFile && CloudMediaFilter.isMediaFile(it.name, null) }
                .sortedByDescending { maxOf(it.modificationTimeSec, it.creationTimeSec) }

            val offset = pageToken?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            val slice = mediaNodes.drop(offset).take(pageSize)
            val nextToken = if (offset + slice.size < mediaNodes.size) (offset + slice.size).toString() else null

            val items = slice.map { node ->
                nodeNames[node.handle] = node.name
                val mime = CloudMediaFilter.inferMimeType(node.name, null) ?: "application/octet-stream"
                val isVideo = CloudMediaFilter.isVideoFile(node.name, mime)
                val fullPath = pathByHandle[node.handle] ?: "/${node.name}"
                val isDirectRoot = node.parentHandle == rootHandle || rootHandle <= 0L && fullPath.count { it == '/' } <= 1
                CloudMediaItem(
                    remoteId = node.handle.toString(),
                    providerType = providerType,
                    configId = configId,
                    name = node.name,
                    path = fullPath,
                    parentId = if (isDirectRoot) "" else node.parentHandle.toString(),
                    mimeType = mime,
                    isVideo = isVideo,
                    sizeBytes = node.sizeBytes,
                    createdAtMillis = node.creationTimeSec * 1000L,
                    modifiedAtMillis = node.modificationTimeSec * 1000L,
                    width = node.width,
                    height = node.height,
                    durationMillis = node.durationSec.takeIf { it > 0 }?.let { it * 1000L },
                    thumbnailUrl = "",
                    originalUrl = "",
                    canDeleteRemote = true,
                    canMoveRemote = true,
                    canUpload = true,
                    canEditWriteBack = true
                )
            }
            CloudPageResult(items = items, nextPageToken = nextToken)
        }
    }

    private suspend fun collectNodes(eng: MegaEngine, folderId: String?): List<MegaNodeSummary> {
        val rootHandle = eng.getRootHandle().also { if (it != -1L) rootHandleCache = it }
        return collectNodesWithPaths(eng, folderId, rootHandle).first
    }

    private suspend fun collectNodesWithPaths(
        eng: MegaEngine,
        folderId: String?,
        rootHandle: Long
    ): Pair<List<MegaNodeSummary>, Map<Long, String>> {
        val targetHandle = folderId?.toLongOrNull()
        val excludedSystem = eng.getExcludedSystemHandles()
        val result = mutableListOf<MegaNodeSummary>()
        val pathByHandle = HashMap<Long, String>()

        if (targetHandle != null) {
            val children = eng.listChildren(targetHandle)
            for (child in children) {
                if (child.handle in excludedSystem) continue
                result.add(child)
                pathByHandle[child.handle] = "/${child.name}"
            }
            return result to pathByHandle
        }

        // Root view traverses the in-memory decrypted MEGA node tree across all depths
        val queue = ArrayDeque<Pair<Long?, String>>()
        queue.add(null to "")
        val visited = HashSet<Long>()
        while (queue.isNotEmpty()) {
            val (parentHandle, parentPath) = queue.removeFirst()
            val children = eng.listChildren(parentHandle)
            for (child in children) {
                if (child.handle in excludedSystem || child.handle == rootHandle) continue
                val childPath = if (parentPath.isEmpty()) "/${child.name}" else "$parentPath/${child.name}"
                result.add(child)
                pathByHandle[child.handle] = childPath
                if (child.isFolder && visited.add(child.handle)) {
                    queue.add(child.handle to childPath)
                }
            }
        }
        return result to pathByHandle
    }

    override fun getRemoteAlbums(): Flow<Resource<List<CloudAlbum>>> = flow {
        try {
            val eng = ensureSession()
            val allNodes = collectNodes(eng, null)
            val foldersByHandle = HashMap<Long, MegaNodeSummary>()
            val mediaByParent = HashMap<Long, MutableList<MegaNodeSummary>>()
            for (node in allNodes) {
                if (node.isFolder) {
                    foldersByHandle[node.handle] = node
                } else if (node.isFile && CloudMediaFilter.isMediaFile(node.name, null)) {
                    mediaByParent.getOrPut(node.parentHandle) { mutableListOf() }.add(node)
                }
            }
            val albums = foldersByHandle.values
                .mapNotNull { folder ->
                    val members = mediaByParent[folder.handle].orEmpty()
                    if (members.isEmpty()) return@mapNotNull null
                    val newest = members.maxByOrNull { maxOf(it.modificationTimeSec, it.creationTimeSec) }
                    CloudAlbum(
                        remoteId = folder.handle.toString(),
                        providerType = providerType,
                        serverConfigId = configId,
                        name = folder.name,
                        assetCount = members.size,
                        thumbnailAssetId = newest?.handle?.toString(),
                        createdAt = folder.creationTimeSec * 1000L,
                        updatedAt = (newest?.modificationTimeSec ?: folder.modificationTimeSec) * 1000L
                    )
                }
                .sortedBy { it.name.lowercase() }
            emit(Resource.Success(albums))
        } catch (e: Exception) {
            emit(Resource.Error(e.message ?: "Failed to load MEGA albums"))
        }
    }

    override suspend fun listFolders(
        parentFolderId: String?,
        pageToken: String?
    ): Result<CloudPageResult<CloudFolderItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureSession()
            val parentHandle = parentFolderId?.toLongOrNull()
            val folders = eng.listChildren(parentHandle)
                .filter { it.isFolder }
                .sortedBy { it.name.lowercase() }
                .map {
                    CloudFolderItem(
                        folderId = it.handle.toString(),
                        name = it.name,
                        path = it.name,
                        parentId = it.parentHandle.toString()
                    )
                }
            CloudPageResult(items = folders, nextPageToken = null)
        }
    }

    override suspend fun createFolder(parentFolderId: String?, name: String): Result<CloudFolderItem> =
        withContext(Dispatchers.IO) {
            val eng = ensureSession()
            eng.createFolder(name.trim(), parentFolderId?.toLongOrNull()).map {
                CloudFolderItem(
                    folderId = it.handle.toString(),
                    name = it.name,
                    path = it.name,
                    parentId = it.parentHandle.toString()
                )
            }
        }

    // MEGA serves thumbnails & originals E2EE via CloudBinaryContentProvider rather than unencrypted HTTP URLs.
    override fun getThumbnailUrl(remoteId: String, size: ThumbnailSize): String = ""
    override fun getOriginalUrl(remoteId: String): String = ""
    override fun getAuthHeaders(): Map<String, String> = emptyMap()

    override suspend fun fetchThumbnailBytes(remoteId: String, size: ThumbnailSize): ByteArray? =
        withContext(Dispatchers.IO) {
            val handle = remoteId.toLongOrNull() ?: return@withContext null
            val eng = runCatching { ensureSession() }.getOrNull() ?: return@withContext null
            val preferPreview = size == ThumbnailSize.PREVIEW
            val bytes = eng.fetchThumbnailBytes(handle, preferPreview)
            if (bytes != null && bytes.isNotEmpty()) return@withContext bytes
            // If node has no stored MEGA thumbnail/preview yet, try thumbnail fallback on small images
            if (preferPreview) {
                return@withContext eng.fetchThumbnailBytes(handle, preferPreview = false)
            }
            null
        }

    override suspend fun getVideoThumbnailBytes(remoteId: String, size: ThumbnailSize): ByteArray? =
        withContext(Dispatchers.IO) {
            val handle = remoteId.toLongOrNull() ?: return@withContext null
            val eng = runCatching { ensureSession() }.getOrNull() ?: return@withContext null
            val thumb = eng.fetchThumbnailBytes(handle, preferPreview = true)
            if (thumb != null && thumb.isNotEmpty()) return@withContext thumb
            val tmp = File(context.cacheDir, "mega_vthumb_$handle.mp4")
            try {
                if (eng.downloadNodeToFile(handle, tmp).isSuccess && tmp.isFile) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(tmp.absolutePath)
                        val frame = retriever.getFrameAtTime(1_000_000L)
                            ?: retriever.getFrameAtTime(0L)
                            ?: return@withContext null
                        ByteArrayOutputStream().use { baos ->
                            frame.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, baos)
                            frame.recycle()
                            baos.toByteArray()
                        }
                    } finally {
                        runCatching { retriever.release() }
                    }
                } else null
            } finally {
                tmp.delete()
            }
        }

    override suspend fun downloadOriginalToFile(remoteId: String, target: File): Boolean =
        withContext(Dispatchers.IO) {
            val handle = remoteId.toLongOrNull() ?: return@withContext false
            val eng = ensureSession()
            eng.downloadNodeToFile(handle, target).isSuccess
        }

    override suspend fun openOriginalStream(remoteId: String): InputStream? =
        withContext(Dispatchers.IO) {
            downloadStream(remoteId).getOrNull()
        }

    override suspend fun downloadStream(
        remoteId: String,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): Result<InputStream> = withContext(Dispatchers.IO) {
        runCatching {
            val handle = remoteId.toLongOrNull()
                ?: throw IllegalArgumentException("Invalid MEGA handle: $remoteId")
            val eng = ensureSession()
            val dir = File(context.cacheDir, "mega_stream").apply { mkdirs() }
            val tempFile = File.createTempFile("mega_dl_${handle}_", ".bin", dir)
            eng.downloadNodeToFile(handle, tempFile, onProgress).getOrThrow()
            val raw = tempFile.inputStream().buffered()
            object : FilterInputStream(raw) {
                override fun close() {
                    runCatching { super.close() }
                    runCatching { tempFile.delete() }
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
    ): Result<CloudMediaItem> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureSession()
            val dir = File(context.cacheDir, "mega_upload").apply { mkdirs() }
            val staged = File.createTempFile("mega_ul_", "_$fileName", dir)
            try {
                inputStreamProvider().use { input ->
                    staged.outputStream().buffered().use { output ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            val r = input.read(buf)
                            if (r < 0) break
                            output.write(buf, 0, r)
                        }
                    }
                }
                val summary = eng.uploadFileToFolder(
                    localFile = staged,
                    parentHandle = folderId?.toLongOrNull(),
                    remoteFileName = fileName,
                    isSourceTemporary = false,
                    onProgress = onProgress
                ).getOrThrow()
                val mime = CloudMediaFilter.inferMimeType(fileName, mimeType) ?: mimeType
                CloudMediaItem(
                    remoteId = summary.handle.toString(),
                    providerType = providerType,
                    configId = configId,
                    name = summary.name.ifBlank { fileName },
                    path = "MEGA/${summary.name.ifBlank { fileName }}",
                    parentId = summary.parentHandle.toString(),
                    mimeType = mime,
                    isVideo = CloudMediaFilter.isVideoFile(fileName, mime),
                    sizeBytes = summary.sizeBytes,
                    createdAtMillis = summary.creationTimeSec * 1000L,
                    modifiedAtMillis = summary.modificationTimeSec * 1000L
                )
            } finally {
                staged.delete()
            }
        }
    }

    override suspend fun uploadFile(
        folderId: String?,
        file: File,
        fileName: String,
        mimeType: String,
        onProgress: (bytesWritten: Long, totalBytes: Long) -> Unit
    ): Result<CloudMediaItem> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureSession()
            val summary = eng.uploadFileToFolder(
                localFile = file,
                parentHandle = folderId?.toLongOrNull(),
                remoteFileName = fileName,
                isSourceTemporary = false,
                onProgress = onProgress
            ).getOrThrow()
            val mime = CloudMediaFilter.inferMimeType(fileName, mimeType) ?: mimeType
            CloudMediaItem(
                remoteId = summary.handle.toString(),
                providerType = providerType,
                configId = configId,
                name = summary.name.ifBlank { fileName },
                path = "MEGA/${summary.name.ifBlank { fileName }}",
                parentId = summary.parentHandle.toString(),
                mimeType = mime,
                isVideo = CloudMediaFilter.isVideoFile(fileName, mime),
                sizeBytes = summary.sizeBytes,
                createdAtMillis = summary.creationTimeSec * 1000L,
                modifiedAtMillis = summary.modificationTimeSec * 1000L
            )
        }
    }

    override suspend fun moveFile(remoteId: String, destinationFolderId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val handle = remoteId.toLongOrNull() ?: throw IllegalArgumentException("Invalid MEGA handle")
                val dest = destinationFolderId.toLongOrNull()
                ensureSession().moveNode(handle, dest).getOrThrow()
            }
        }

    override suspend fun deleteFile(remoteId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val handle = remoteId.toLongOrNull() ?: throw IllegalArgumentException("Invalid MEGA handle")
            ensureSession().deleteNode(handle).getOrThrow()
        }
    }

    override suspend fun getAccountInfo(): Result<CloudAccountDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureSession()
            val quota = eng.getQuota().getOrNull()
            val email = eng.getEmail()
                ?: credentialStore.getBundle(configId).mega?.email
                ?: boundConfig?.username
                ?: "MEGA"
            CloudAccountDetails(
                email = email,
                displayName = email,
                usedBytes = quota?.usedBytes ?: 0L,
                totalBytes = quota?.totalBytes ?: 0L,
                isReadOnly = false
            )
        }
    }

    override suspend fun signOutAndRevoke(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            engine?.logoutAndWipe()
            sessionActive = false
            credentialStore.updateBundle(configId) { it.copy(mega = null) }
            _connectionState.value = ConnectionState.DISCONNECTED
        }
    }
}
