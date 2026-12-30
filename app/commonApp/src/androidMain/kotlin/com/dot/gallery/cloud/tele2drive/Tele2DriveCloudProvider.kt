package com.dot.gallery.cloud.tele2drive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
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
import java.io.SequenceInputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.Collections

/**
 * Full native Android port of `Tele2Drive-main` (Unlimited Telegram Cloud Drive):
 * - Private Telegram channel `"Tele2Drive"` + pinned `teledisco-indice.json` index
 * - Multi-device compatibility (three-way merge, tombstones, folder channels `meta.pastas`)
 * - Strictly media-only browsing in Galaxy (images & videos only, preserving non-media index entries)
 * - Automatic 1900 MiB multi-part splitting & streaming concatenation
 * - Optional AES-256-CTR file encryption (interoperable with desktop `cifra.js` scrypt+GCM vault)
 */
class Tele2DriveCloudProvider(
    private val context: Context,
    private val credentialStore: CloudCredentialStore
) : BaseUnifiedRemoteProvider(context), Disconnectable {

    override val providerType: ProviderType = ProviderType.TELE2DRIVE
    override val capabilities: Set<ProviderCapability> = setOf(
        ProviderCapability.REMOTE_ALBUMS,
        ProviderCapability.REMOTE_ASSETS,
        ProviderCapability.SYNC
    )

    private val lock = Mutex()

    @Volatile
    private var client: Tele2DriveClient? = null

    @Volatile
    private var indexStore: Tele2DriveIndexStore? = null

    @Volatile
    private var driveChatId: Long = 0L

    @Volatile
    private var myUserId: Long = 0L

    @Volatile
    private var cachedMasterKey: ByteArray? = null

    override fun configure(config: CloudServerConfig) {
        super.configure(config)
        val hasCreds = runBlocking(Dispatchers.IO) {
            val s = credentialStore.getBundle(config.id).tele2drive
            s != null && s.apiId > 0 && s.apiHash.isNotBlank()
        }
        _connectionState.value = if (hasCreds) ConnectionState.AUTHENTICATING else ConnectionState.DISCONNECTED
    }

    private fun requireIndexStore(): Tele2DriveIndexStore {
        return indexStore ?: Tele2DriveIndexStore(
            File(context.filesDir, "tele2drive_index/cfg_${configId.coerceAtLeast(0L)}")
        ).also { indexStore = it }
    }

    private suspend fun ensureConnected(): Tele2DriveClient = lock.withLock {
        val secret = credentialStore.getBundle(configId).tele2drive
            ?: throw IllegalStateException("Tele2Drive is not connected.")
        require(secret.apiId > 0 && secret.apiHash.isNotBlank()) {
            "Telegram api_id / api_hash missing. Reconnect Tele2Drive."
        }
        val dbKey = if (secret.dbEncryptionKeyBase64.isNotBlank()) {
            Base64.getDecoder().decode(secret.dbEncryptionKeyBase64)
        } else {
            ByteArray(32).also { SecureRandom().nextBytes(it) }.also { generated ->
                if (configId > 0L) {
                    val enc = Base64.getEncoder().encodeToString(generated)
                    credentialStore.updateBundle(configId) {
                        it.copy(tele2drive = (it.tele2drive ?: secret).copy(dbEncryptionKeyBase64 = enc))
                    }
                }
            }
        }
        val eng = client ?: Tele2DriveClient(
            context = context,
            storageDirKey = "cfg_${configId.coerceAtLeast(0L)}",
            apiId = secret.apiId,
            apiHash = secret.apiHash,
            dbEncryptionKey = dbKey
        ).also { client = it }

        val stage = eng.awaitAuthReadyOrInput()
        if (stage !is Tele2DriveAuthStage.Ready) {
            _connectionState.value = ConnectionState.ERROR
            throw IllegalStateException("Telegram session is not authorized ($stage). Reconnect Tele2Drive.")
        }

        if (myUserId == 0L) {
            val me = eng.getMe().getOrNull()
            if (me != null) {
                myUserId = me.userId
                if (configId > 0L && (secret.userId != me.userId || secret.displayName != me.displayName)) {
                    credentialStore.updateBundle(configId) {
                        it.copy(
                            tele2drive = (it.tele2drive ?: secret).copy(
                                userId = me.userId,
                                displayName = me.displayName,
                                username = me.username,
                                phoneNumber = me.phoneNumber
                            )
                        )
                    }
                }
            }
        }

        if (driveChatId == 0L) {
            val (resolvedId, _) = eng.ensureDriveChannel(secret.driveChannelId)
            driveChatId = resolvedId
            if (configId > 0L && secret.driveChannelId != resolvedId) {
                credentialStore.updateBundle(configId) {
                    it.copy(tele2drive = (it.tele2drive ?: secret).copy(driveChannelId = resolvedId))
                }
            }
        }
        if (cachedMasterKey == null && secret.encryptionPassphraseHash.isNotBlank()) {
            runCatching { cachedMasterKey = Base64.getDecoder().decode(secret.encryptionPassphraseHash) }
        }
        _connectionState.value = ConnectionState.CONNECTED
        eng
    }

    override suspend fun authenticate(): Result<CloudAccountDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureConnected()
            syncIndexLocked(eng)
            getAccountInfo().getOrThrow()
        }.onFailure {
            _connectionState.value = ConnectionState.ERROR
        }
    }

    override suspend fun refreshToken(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureConnected()
            syncIndexLocked(eng)
        }
    }

    private suspend fun syncIndexLocked(eng: Tele2DriveClient) {
        val store = requireIndexStore()
        // Sync private user-created channels into folder channels before merging remote index
        runCatching { detectPrivateChannelsIntoIndex(eng, store) }

        val remote = runCatching { eng.findLatestIndex(driveChatId, store.lastRemoteMsgId) }.getOrNull()
        if (remote != null) {
            val (remoteMsgId, remoteDoc) = remote
            val needUpload = store.mergeWithRemote(remoteDoc, remoteMsgId)
            if (needUpload) {
                val uploadedMsgId = eng.uploadIndexDocument(driveChatId, store.toDocument())
                store.lastRemoteMsgId = uploadedMsgId
                store.saveLocalNow(saveAsBaseToo = true)
            }
        } else if (store.dirty || store.lastRemoteMsgId == 0L) {
            val uploadedMsgId = eng.uploadIndexDocument(driveChatId, store.toDocument())
            store.lastRemoteMsgId = uploadedMsgId
            store.saveLocalNow(saveAsBaseToo = true)
        }
    }

    private suspend fun pushIndexUpdate(eng: Tele2DriveClient, store: Tele2DriveIndexStore) {
        runCatching {
            val msgId = eng.uploadIndexDocument(driveChatId, store.toDocument())
            store.lastRemoteMsgId = msgId
            store.saveLocalNow(saveAsBaseToo = true)
        }
    }

    private suspend fun detectPrivateChannelsIntoIndex(eng: Tele2DriveClient, store: Tele2DriveIndexStore) {
        val channels = eng.listCreatorPrivateChannels(driveChatId)
        for ((ref, title) in channels) {
            val existing = store.meta.pastas.values.firstOrNull { it.ref.id == ref.id }
            if (existing != null) continue
            val safeName = title.replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1F]"), "_").trim().ifBlank { "Channel" }
            val folderPath = "/$safeName"
            if (store.get(folderPath)?.type == "file") continue
            store.mkdirp(folderPath, silent = true)
            store.registerFolderChannel(
                Tele2DriveFolderChannelEntry(
                    path = folderPath,
                    title = title,
                    ref = ref,
                    at = System.currentTimeMillis()
                )
            )
        }
    }

    override suspend fun listMedia(
        folderId: String?,
        pageToken: String?,
        pageSize: Int
    ): Result<CloudPageResult<CloudMediaItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureConnected()
            val store = requireIndexStore()
            if (pageToken == null) {
                syncIndexLocked(eng)
            }
            val targetPrefix = folderId?.let { Tele2DriveIndexStore.norm(it) }?.takeIf { it != "/" }
            val allFiles = store.allNodes()
                .filter { node ->
                    if (node.type != "file" || node.parts.isEmpty()) return@filter false
                    val name = Tele2DriveIndexStore.baseOf(node.path)
                    if (!CloudMediaFilter.isMediaFile(name, null)) return@filter false
                    if (targetPrefix == null) true
                    else {
                        val parent = Tele2DriveIndexStore.parentOf(node.path)
                        Tele2DriveIndexStore.keyOf(parent) == Tele2DriveIndexStore.keyOf(targetPrefix)
                    }
                }
                .sortedByDescending { maxOf(it.mtime, it.ctime) }

            val offset = pageToken?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            val slice = allFiles.drop(offset).take(pageSize)
            val nextToken = if (offset + slice.size < allFiles.size) (offset + slice.size).toString() else null

            val items = slice.map { node -> nodeToCloudMediaItem(node) }
            CloudPageResult(items = items, nextPageToken = nextToken)
        }
    }

    private fun nodeToCloudMediaItem(node: Tele2DriveNode): CloudMediaItem {
        val name = Tele2DriveIndexStore.baseOf(node.path)
        val mime = CloudMediaFilter.inferMimeType(name, null) ?: "application/octet-stream"
        val isVideo = CloudMediaFilter.isVideoFile(name, mime)
        val parent = Tele2DriveIndexStore.parentOf(node.path).takeIf { it != "/" }
        return CloudMediaItem(
            remoteId = node.path,
            providerType = providerType,
            configId = configId,
            name = name,
            path = node.path.removePrefix("/"),
            parentId = parent,
            mimeType = mime,
            isVideo = isVideo,
            sizeBytes = node.size,
            createdAtMillis = node.ctime,
            modifiedAtMillis = node.mtime,
            thumbnailUrl = "",
            originalUrl = "",
            canDeleteRemote = true,
            canMoveRemote = true,
            canUpload = true,
            canEditWriteBack = true
        )
    }

    override fun getRemoteAlbums(): Flow<Resource<List<CloudAlbum>>> = flow {
        try {
            val eng = ensureConnected()
            val store = requireIndexStore()
            syncIndexLocked(eng)

            val folders = store.allNodes().filter { it.type == "dir" && it.path != "/" }
            val mediaByFolder = HashMap<String, MutableList<Tele2DriveNode>>()
            for (node in store.allNodes()) {
                if (node.type != "file" || node.parts.isEmpty()) continue
                val name = Tele2DriveIndexStore.baseOf(node.path)
                if (!CloudMediaFilter.isMediaFile(name, null)) continue
                val parent = Tele2DriveIndexStore.parentOf(node.path)
                if (parent != "/") {
                    mediaByFolder.getOrPut(Tele2DriveIndexStore.keyOf(parent)) { mutableListOf() }.add(node)
                }
            }

            val albums = folders.mapNotNull { dir ->
                val members = mediaByFolder[Tele2DriveIndexStore.keyOf(dir.path)].orEmpty()
                if (members.isEmpty()) return@mapNotNull null
                val newest = members.maxByOrNull { maxOf(it.mtime, it.ctime) }
                CloudAlbum(
                    remoteId = dir.path,
                    providerType = providerType,
                    serverConfigId = configId,
                    name = Tele2DriveIndexStore.baseOf(dir.path),
                    assetCount = members.size,
                    thumbnailAssetId = newest?.path,
                    createdAt = dir.ctime,
                    updatedAt = newest?.mtime ?: dir.mtime
                )
            }.sortedBy { it.name.lowercase() }
            emit(Resource.Success(albums))
        } catch (e: Exception) {
            emit(Resource.Error(e.message ?: "Failed to load Tele2Drive albums"))
        }
    }

    override suspend fun listFolders(
        parentFolderId: String?,
        pageToken: String?
    ): Result<CloudPageResult<CloudFolderItem>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected()
            val store = requireIndexStore()
            val parent = parentFolderId?.let { Tele2DriveIndexStore.norm(it) } ?: "/"
            val folders = store.list(parent)
                .filter { it.type == "dir" }
                .sortedBy { Tele2DriveIndexStore.baseOf(it.path).lowercase() }
                .map { dir ->
                    CloudFolderItem(
                        folderId = dir.path,
                        name = Tele2DriveIndexStore.baseOf(dir.path),
                        path = dir.path.removePrefix("/"),
                        parentId = parent.takeIf { it != "/" }
                    )
                }
            CloudPageResult(items = folders, nextPageToken = null)
        }
    }

    override suspend fun createFolder(parentFolderId: String?, name: String): Result<CloudFolderItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val eng = ensureConnected()
                val store = requireIndexStore()
                val parent = parentFolderId?.let { Tele2DriveIndexStore.norm(it) } ?: "/"
                val clean = name.trim().replace('/', '_')
                val fullPath = if (parent == "/") "/$clean" else "$parent/$clean"
                val created = store.mkdirp(fullPath)
                if (parent == "/" && !clean.equals("Telegram", ignoreCase = true)) {
                    val ref = eng.createFolderChannel(clean)
                    store.registerFolderChannel(
                        Tele2DriveFolderChannelEntry(path = created.path, title = clean, ref = ref)
                    )
                }
                pushIndexUpdate(eng, store)
                CloudFolderItem(
                    folderId = created.path,
                    name = clean,
                    path = created.path.removePrefix("/"),
                    parentId = parentFolderId
                )
            }
        }

    // Tele2Drive serves all media & thumbnails through TDLib via CloudBinaryContentProvider
    override fun getThumbnailUrl(remoteId: String, size: ThumbnailSize): String = ""
    override fun getOriginalUrl(remoteId: String): String = ""
    override fun getAuthHeaders(): Map<String, String> = emptyMap()

    override suspend fun fetchThumbnailBytes(remoteId: String, size: ThumbnailSize): ByteArray? =
        withContext(Dispatchers.IO) {
            runCatching {
                val eng = ensureConnected()
                val store = requireIndexStore()
                val node = store.get(remoteId) ?: return@withContext null
                val firstPart = node.parts.firstOrNull() ?: return@withContext null
                val msg = eng.resolveMessage(driveChatId, firstPart, myUserId) ?: return@withContext null

                // Fast path: Telegram-provided thumbnail (when unencrypted)
                if (firstPart.cx.isNullOrBlank()) {
                    val thumbFile = eng.extractThumbnailFromMessage(msg)
                    if (thumbFile != null) {
                        val downloaded = eng.downloadFile(thumbFile, priority = 28).getOrNull()
                        if (downloaded != null && downloaded.isFile && downloaded.length() > 0L) {
                            return@withContext downloaded.readBytes()
                        }
                    }
                }

                // Fallback for document-stored images/encrypted items: download file & decode sample
                val mainFile = eng.extractFileFromMessage(msg, firstPart.thumb) ?: return@withContext null
                if (!CloudMediaFilter.isVideoFile(node.path) && firstPart.size <= 25L * 1024L * 1024L) {
                    val file = eng.downloadFile(mainFile, priority = 24).getOrNull() ?: return@withContext null
                    val bytes = readMaybeDecrypted(file, firstPart)
                    val maxDim = if (size == ThumbnailSize.THUMBNAIL) 320 else 960
                    return@withContext downsampleImage(bytes, maxDim) ?: bytes
                }
                null
            }.getOrNull()
        }

    override suspend fun getVideoThumbnailBytes(remoteId: String, size: ThumbnailSize): ByteArray? =
        withContext(Dispatchers.IO) {
            runCatching {
                val eng = ensureConnected()
                val store = requireIndexStore()
                val node = store.get(remoteId) ?: return@withContext null
                val firstPart = node.parts.firstOrNull() ?: return@withContext null
                val msg = eng.resolveMessage(driveChatId, firstPart, myUserId) ?: return@withContext null

                if (firstPart.cx.isNullOrBlank()) {
                    val thumbFile = eng.extractThumbnailFromMessage(msg)
                    if (thumbFile != null) {
                        val dl = eng.downloadFile(thumbFile, priority = 28).getOrNull()
                        if (dl != null && dl.isFile && dl.length() > 0L) return@withContext dl.readBytes()
                    }
                }

                // Only download full video for frame extraction if compact (< 40 MiB) to stay snappy
                if (firstPart.size > 40L * 1024L * 1024L) return@withContext null
                val tmp = File(context.cacheDir, "t2d_vthumb_${remoteId.hashCode()}.mp4")
                try {
                    if (!downloadOriginalToFile(remoteId, tmp)) return@withContext null
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(tmp.absolutePath)
                        val frame = retriever.getFrameAtTime(1_000_000L)
                            ?: retriever.getFrameAtTime(0L)
                            ?: return@withContext null
                        ByteArrayOutputStream().use { baos ->
                            frame.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                            frame.recycle()
                            baos.toByteArray()
                        }
                    } finally {
                        runCatching { retriever.release() }
                    }
                } finally {
                    tmp.delete()
                }
            }.getOrNull()
        }

    override suspend fun downloadOriginalToFile(remoteId: String, target: File): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                downloadStream(remoteId).getOrThrow().use { input ->
                    target.parentFile?.mkdirs()
                    target.outputStream().buffered().use { out -> input.copyTo(out) }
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
            val eng = ensureConnected()
            val store = requireIndexStore()
            val node = store.get(remoteId)
                ?: throw IllegalStateException("File not found in Tele2Drive index: $remoteId")
            val parts = node.parts
            check(parts.isNotEmpty()) { "File has no Telegram parts" }

            val totalBytes = node.size.takeIf { it > 0L } ?: parts.sumOf { it.size }
            var readOffset = 0L
            val partStreams = mutableListOf<InputStream>()

            for (part in parts) {
                val msg = eng.resolveMessage(driveChatId, part, myUserId)
                    ?: throw IllegalStateException("Telegram message ${part.msgId} missing or deleted")
                val tdFile = eng.extractFileFromMessage(msg, part.thumb)
                    ?: throw IllegalStateException("Telegram message ${part.msgId} contains no file")
                val downloaded = eng.downloadFile(tdFile, priority = 32) { done, _ ->
                    onProgress(readOffset + done, totalBytes)
                }.getOrThrow()
                readOffset += downloaded.length()

                val rawStream: InputStream = downloaded.inputStream().buffered()
                val iv = part.cx
                if (!iv.isNullOrBlank()) {
                    val master = requireMasterKey(store)
                    partStreams.add(CtrDecryptInputStream(rawStream, master, iv))
                } else {
                    partStreams.add(rawStream)
                }
            }
            if (partStreams.size == 1) partStreams.first()
            else SequenceInputStream(Collections.enumeration(partStreams))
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
            val eng = ensureConnected()
            val store = requireIndexStore()
            val targetFolder = folderId?.let { Tele2DriveIndexStore.norm(it) } ?: "/"
            val destPath = if (targetFolder == "/") "/$fileName" else "$targetFolder/$fileName"
            val folderChannel = store.folderChannelFor(destPath)
            val targetChatId = eng.resolveChatId(folderChannel?.ref, driveChatId, myUserId)

            val secret = credentialStore.getBundle(configId).tele2drive
            val encryptUploads = secret?.encryptionEnabled == true && cachedMasterKey != null
            val master = if (encryptUploads) cachedMasterKey else null

            val tempDir = File(context.cacheDir, "t2d_upload").apply { mkdirs() }
            val parts = mutableListOf<Tele2DrivePart>()
            var writtenTotal = 0L
            var partIndex = 1

            inputStreamProvider().use { rawInput ->
                val buffer = ByteArray(256 * 1024)
                var hasNext = true
                while (hasNext) {
                    val partFile = File.createTempFile("t2d_part_${partIndex}_", ".bin", tempDir)
                    var partPlainLen = 0L
                    var ivForPart: String? = null
                    val cipherPair = master?.let { Tele2DriveCrypto.newStreamEncryptor(it) }
                    if (cipherPair != null) ivForPart = cipherPair.first

                    try {
                        partFile.outputStream().buffered().use { out ->
                            while (partPlainLen < Tele2DriveClient.MAX_PART_BYTES) {
                                val toRead = minOf(
                                    buffer.size.toLong(),
                                    Tele2DriveClient.MAX_PART_BYTES - partPlainLen
                                ).toInt()
                                val read = rawInput.read(buffer, 0, toRead)
                                if (read < 0) {
                                    hasNext = false
                                    break
                                }
                                if (read == 0) continue
                                if (cipherPair != null) {
                                    val enc = cipherPair.second.update(buffer, 0, read)
                                    if (enc != null && enc.isNotEmpty()) out.write(enc)
                                } else {
                                    out.write(buffer, 0, read)
                                }
                                partPlainLen += read
                            }
                            if (cipherPair != null) {
                                val tail = cipherPair.second.doFinal()
                                if (tail != null && tail.isNotEmpty()) out.write(tail)
                            }
                        }

                        if (partPlainLen == 0L && parts.isNotEmpty()) {
                            partFile.delete()
                            break
                        }
                        if (partPlainLen == 0L && parts.isEmpty()) {
                            throw IllegalStateException("Cannot upload empty file to Tele2Drive")
                        }

                        val displayPartName = if (!hasNext && partIndex == 1) {
                            fileName
                        } else {
                            "$fileName.part$partIndex"
                        }
                        val namedPartFile = File(tempDir, displayPartName)
                        if (namedPartFile.exists()) namedPartFile.delete()
                        val uploadFile = if (partFile.renameTo(namedPartFile)) namedPartFile else partFile

                        val baseDone = writtenTotal
                        val sent = eng.sendDocumentFile(
                            chatId = targetChatId,
                            localFile = uploadFile,
                            caption = "${Tele2DriveClient.CHANNEL_MARK} $fileName"
                        ) { done, _ ->
                            onProgress(baseDone + done.coerceAtMost(partPlainLen), totalBytes.coerceAtLeast(baseDone + partPlainLen))
                        }
                        uploadFile.delete()
                        writtenTotal += partPlainLen
                        onProgress(writtenTotal, totalBytes.coerceAtLeast(writtenTotal))
                        parts.add(
                            Tele2DrivePart(
                                msgId = Tele2DriveClient.toPortableMsgId(sent.id),
                                size = partPlainLen,
                                chat = folderChannel?.ref,
                                cx = ivForPart,
                                dono = true
                            )
                        )
                        partIndex++
                    } finally {
                        partFile.delete()
                    }
                }
            }

            val oldParts = store.putFile(destPath, size = writtenTotal, parts = parts)
            pushIndexUpdate(eng, store)
            deleteOrphanParts(eng, store, oldParts)

            val savedNode = store.get(destPath) ?: Tele2DriveNode(destPath, "file", writtenTotal, parts)
            nodeToCloudMediaItem(savedNode)
        }
    }

    override suspend fun moveFile(remoteId: String, destinationFolderId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val eng = ensureConnected()
                val store = requireIndexStore()
                val destDir = destinationFolderId.let { Tele2DriveIndexStore.norm(it) }
                val fileName = Tele2DriveIndexStore.baseOf(remoteId)
                val destPath = if (destDir == "/") "/$fileName" else "$destDir/$fileName"
                val removed = store.move(remoteId, destPath, overwrite = true)
                pushIndexUpdate(eng, store)
                deleteOrphanParts(eng, store, removed)
            }
        }

    override suspend fun deleteFile(remoteId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureConnected()
            val store = requireIndexStore()
            val removed = store.remove(remoteId)
            pushIndexUpdate(eng, store)
            deleteOrphanParts(eng, store, removed)
        }
    }

    private suspend fun deleteOrphanParts(
        eng: Tele2DriveClient,
        store: Tele2DriveIndexStore,
        candidates: List<Tele2DrivePart>
    ) {
        if (candidates.isEmpty()) return
        val stillUsed = store.usedPartTags()
        val byChat = HashMap<Long, MutableList<Long>>()
        for (part in candidates) {
            if (Tele2DriveIndexStore.partTag(part) in stillUsed) continue
            if (part.chat != null && part.chat.type != "channel") continue // never delete imported non-channel chat msgs
            val cid = eng.resolveChatId(part.chat, driveChatId, myUserId)
            byChat.getOrPut(cid) { mutableListOf() }.add(part.msgId)
        }
        byChat.forEach { (cid, ids) ->
            runCatching { eng.deleteMessages(cid, ids) }
        }
    }

    suspend fun importExistingTelegramMedia(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureConnected()
            val store = requireIndexStore()
            val knownTags = store.usedPartTags().toMutableSet()
            val sources = mutableListOf<Triple<Long, String, Tele2DriveChatRef>>()

            if (myUserId != 0L) {
                runCatching {
                    val savedId = eng.getSavedMessagesChatId(myUserId)
                    sources.add(Triple(savedId, "Saved Messages", Tele2DriveChatRef(type = "self", id = savedId.toString())))
                }
            }
            eng.listCreatorPrivateChannels(driveChatId).forEach { (ref, title) ->
                val cid = eng.resolveChatId(ref, driveChatId, myUserId)
                sources.add(Triple(cid, title, ref))
            }

            var imported = 0
            for ((cid, title, ref) in sources) {
                val safeTitle = title.replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1F]"), "_").trim().ifBlank { "Telegram" }
                val baseDir = "/Telegram/$safeTitle"
                val scanned = eng.scanMediaInChat(cid, ref, 0L)
                for (item in scanned) {
                    val part = Tele2DrivePart(
                        msgId = item.portableMsgId,
                        size = item.sizeBytes,
                        chat = item.ref,
                        thumb = item.thumbType
                    )
                    val tag = Tele2DriveIndexStore.partTag(part)
                    if (!knownTags.add(tag)) continue
                    val sub = if (item.isVideo) "Videos" else "Photos"
                    val dir = "$baseDir/$sub"
                    store.mkdirp(dir, silent = true)
                    var path = "$dir/${item.fileName}"
                    var suffix = 2
                    while (store.get(path) != null) {
                        val dot = item.fileName.lastIndexOf('.')
                        path = if (dot > 0) {
                            "$dir/${item.fileName.substring(0, dot)} ($suffix)${item.fileName.substring(dot)}"
                        } else {
                            "$dir/${item.fileName} ($suffix)"
                        }
                        suffix++
                    }
                    store.putFile(path, item.sizeBytes, listOf(part), mtime = item.dateSec * 1000L)
                    imported++
                }
            }
            if (imported > 0) pushIndexUpdate(eng, store)
            imported
        }
    }

    fun hasRemoteEncryption(): Boolean = indexStore?.meta?.cifra != null

    fun isEncryptionUnlocked(): Boolean = cachedMasterKey != null || indexStore?.meta?.cifra == null

    suspend fun unlockEncryption(passphrase: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureConnected()
            val store = requireIndexStore()
            syncIndexLocked(eng)
            val vault = store.meta.cifra
                ?: throw IllegalStateException("This Tele2Drive account does not use file encryption yet.")
            val master = Tele2DriveCrypto.openVault(vault, passphrase)
            cachedMasterKey = master
            if (configId > 0L) {
                val b64 = Base64.getEncoder().encodeToString(master)
                credentialStore.updateBundle(configId) {
                    it.copy(tele2drive = (it.tele2drive ?: return@updateBundle it).copy(encryptionPassphraseHash = b64))
                }
            }
        }
    }

    suspend fun enableEncryption(passphrase: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val eng = ensureConnected()
            val store = requireIndexStore()
            syncIndexLocked(eng)
            val master = store.meta.cifra?.let { Tele2DriveCrypto.openVault(it, passphrase) }
                ?: run {
                    val (createdKey, vault) = Tele2DriveCrypto.createVault(passphrase)
                    store.updateVault(vault)
                    pushIndexUpdate(eng, store)
                    createdKey
                }
            cachedMasterKey = master
            if (configId > 0L) {
                val b64 = Base64.getEncoder().encodeToString(master)
                credentialStore.updateBundle(configId) {
                    it.copy(
                        tele2drive = (it.tele2drive ?: return@updateBundle it).copy(
                            encryptionEnabled = true,
                            encryptionPassphraseHash = b64
                        )
                    )
                }
            }
        }
    }

    private fun requireMasterKey(store: Tele2DriveIndexStore): ByteArray {
        return cachedMasterKey
            ?: throw SecurityException(
                "Encrypted Tele2Drive file. Enter your encryption password in Tele2Drive account settings."
            )
    }

    private fun readMaybeDecrypted(file: File, part: Tele2DrivePart): ByteArray {
        val raw = file.readBytes()
        val iv = part.cx ?: return raw
        val master = requireMasterKey(requireIndexStore())
        return Tele2DriveCrypto.applyCtr(master, iv, 0L, raw)
    }

    private fun downsampleImage(raw: ByteArray, maxDim: Int): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxDim && bounds.outHeight / (sample * 2) >= maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, opts) ?: return null
        return try {
            ByteArrayOutputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
                out.toByteArray()
            }
        } finally {
            bmp.recycle()
        }
    }

    override suspend fun getAccountInfo(): Result<CloudAccountDetails> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected()
            val secret = credentialStore.getBundle(configId).tele2drive
            val used = requireIndexStore().allNodes()
                .filter { it.type == "file" }
                .sumOf { it.size }
            CloudAccountDetails(
                email = secret?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
                    ?: secret?.phoneNumber.orEmpty(),
                displayName = secret?.displayName.orEmpty().ifBlank { "Tele2Drive" },
                usedBytes = used,
                totalBytes = -1L, // Telegram unlimited cloud storage
                isReadOnly = false
            )
        }
    }

    override suspend fun signOutAndRevoke(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            client?.logOutAndWipe()
            client = null
            driveChatId = 0L
            myUserId = 0L
            cachedMasterKey = null
            runCatching {
                File(context.filesDir, "tele2drive_index/cfg_${configId.coerceAtLeast(0L)}").deleteRecursively()
            }
            if (configId > 0L) {
                credentialStore.updateBundle(configId) { it.copy(tele2drive = null) }
            }
            _connectionState.value = ConnectionState.DISCONNECTED
        }
    }

    private class CtrDecryptInputStream(
        private val upstream: InputStream,
        private val masterKey: ByteArray,
        private val ivB64: String
    ) : FilterInputStream(upstream) {
        private var offset: Long = 0L

        override fun read(): Int {
            val single = ByteArray(1)
            val n = read(single, 0, 1)
            return if (n <= 0) -1 else (single[0].toInt() and 0xFF)
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = upstream.read(b, off, len)
            if (n <= 0) return n
            val slice = if (off == 0 && n == b.size) b else b.copyOfRange(off, off + n)
            val plain = Tele2DriveCrypto.applyCtr(masterKey, ivB64, offset, slice, n)
            System.arraycopy(plain, 0, b, off, n)
            offset += n
            return n
        }
    }
}
