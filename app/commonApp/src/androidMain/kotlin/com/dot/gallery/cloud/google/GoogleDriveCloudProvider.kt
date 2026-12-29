package com.dot.gallery.cloud.google

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.dot.gallery.cloud.core.CloudServerConfig
import com.dot.gallery.cloud.core.ConnectionState
import com.dot.gallery.cloud.core.Disconnectable
import com.dot.gallery.cloud.core.ProviderCapability
import com.dot.gallery.cloud.core.ProviderType
import com.dot.gallery.cloud.core.ThumbnailSize
import com.dot.gallery.cloud.image.CloudFetcherRegistryHolder
import com.dot.gallery.cloud.unified.BaseUnifiedRemoteProvider
import com.dot.gallery.cloud.unified.CloudAccountDetails
import com.dot.gallery.cloud.unified.CloudCredentialStore
import com.dot.gallery.cloud.unified.CloudFolderItem
import com.dot.gallery.cloud.unified.CloudMediaFilter
import com.dot.gallery.cloud.unified.CloudMediaItem
import com.dot.gallery.cloud.unified.CloudPageResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Full-featured Google Drive media provider (Drive API v3, scope `auth/drive`).
 * Filters strictly to image and video files + folders for navigation, supports
 * resumable chunked uploads, streaming downloads, server move/delete, and editor save-back.
 */
class GoogleDriveCloudProvider(
    private val context: Context,
    private val oauthHelper: GoogleOAuthHelper,
    private val credentialStore: CloudCredentialStore
) : BaseUnifiedRemoteProvider(), Disconnectable {

    override val providerType: ProviderType = ProviderType.GOOGLE_DRIVE

    override val capabilities: Set<ProviderCapability> = setOf(
        ProviderCapability.REMOTE_ALBUMS,
        ProviderCapability.REMOTE_ASSETS,
        ProviderCapability.SYNC
    )

    private val thumbnailLinks = ConcurrentHashMap<String, String>()
    private val cachedMimeTypes = ConcurrentHashMap<String, String>()
    private val cachedFileNames = ConcurrentHashMap<String, String>()

    @Volatile
    private var latestAccessToken: String = ""

    private fun okHttp(): OkHttpClient =
        CloudFetcherRegistryHolder.okHttpClient ?: OkHttpClient()

    override fun configure(config: CloudServerConfig) {
        super.configure(config)
        val hasSecret = runBlocking(Dispatchers.IO) {
            val bundle = credentialStore.getBundle(config.id)
            val token = bundle.googleDrive?.accessToken.orEmpty()
            if (token.isNotBlank()) latestAccessToken = token
            token.isNotBlank()
        }
        _connectionState.value = if (hasSecret) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
    }

    override suspend fun authenticate(): Result<CloudAccountDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val token = oauthHelper.getValidDriveToken(configId, forceRefresh = false)
                ?: throw IllegalStateException("Google Drive is not signed in. Please authorize with Google.")
            latestAccessToken = token
            _connectionState.value = ConnectionState.CONNECTED
            getAccountInfo().getOrThrow()
        }.onFailure {
            _connectionState.value = ConnectionState.ERROR
        }
    }

    override suspend fun refreshToken(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val refreshed = oauthHelper.getValidDriveToken(configId, forceRefresh = true)
                ?: throw IllegalStateException("Failed to refresh Google Drive token")
            latestAccessToken = refreshed
            _connectionState.value = ConnectionState.CONNECTED
        }.onFailure {
            _connectionState.value = ConnectionState.ERROR
        }
    }

    private suspend fun requireToken(): String {
        val t = oauthHelper.getValidDriveToken(configId)
            ?: throw IllegalStateException("Google Drive session expired. Reconnect account.")
        latestAccessToken = t
        return t
    }

    private suspend fun executeWithAuthRetry(buildRequest: (String) -> Request): okhttp3.Response {
        val token1 = requireToken()
        val resp1 = okHttp().newCall(buildRequest(token1)).execute()
        if (resp1.code != 401) return resp1
        resp1.close()
        val token2 = oauthHelper.getValidDriveToken(configId, forceRefresh = true)
            ?: throw IllegalStateException("Google Drive authorization expired")
        latestAccessToken = token2
        return okHttp().newCall(buildRequest(token2)).execute()
    }

    override suspend fun listMedia(
        folderId: String?,
        pageToken: String?,
        pageSize: Int
    ): Result<CloudPageResult<CloudMediaItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val parentFilter = if (!folderId.isNullOrBlank() && folderId != ROOT_FOLDER_ID) {
                " and '${folderId.replace("'", "\\'")}' in parents"
            } else {
                ""
            }
            val query = "trashed = false and (mimeType contains 'image/' or mimeType contains 'video/')$parentFilter"
            val urlBuilder = Uri.parse(DRIVE_FILES_URL).buildUpon()
                .appendQueryParameter("q", query)
                .appendQueryParameter("spaces", "drive")
                .appendQueryParameter("orderBy", "modifiedTime desc")
                .appendQueryParameter("pageSize", pageSize.coerceIn(1, 200).toString())
                .appendQueryParameter("supportsAllDrives", "true")
                .appendQueryParameter("includeItemsFromAllDrives", "true")
                .appendQueryParameter(
                    "fields",
                    "nextPageToken,files(id,name,mimeType,size,createdTime,modifiedTime,thumbnailLink,parents,imageMediaMetadata(width,height,time),videoMediaMetadata(width,height,durationMillis))"
                )
            if (!pageToken.isNullOrBlank()) {
                urlBuilder.appendQueryParameter("pageToken", pageToken)
            }

            executeWithAuthRetry { token ->
                Request.Builder()
                    .url(urlBuilder.build().toString())
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }.use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Google Drive API HTTP ${resp.code}: ${resp.message}")
                }
                val root = JSONObject(resp.body.string())
                val nextToken = root.optString("nextPageToken", "").ifBlank { null }
                val files = root.optJSONArray("files") ?: JSONArray()
                val items = buildList {
                    for (i in 0 until files.length()) {
                        val obj = files.getJSONObject(i)
                        val id = obj.optString("id")
                        val name = obj.optString("name")
                        val mime = obj.optString("mimeType")
                        if (id.isBlank() || !CloudMediaFilter.isMediaFile(name, mime)) continue

                        val resolvedMime = CloudMediaFilter.inferMimeType(name, mime) ?: mime
                        val isVideo = CloudMediaFilter.isVideoFile(name, resolvedMime)
                        val thumbLink = obj.optString("thumbnailLink", "")
                        if (thumbLink.isNotBlank()) thumbnailLinks[id] = thumbLink
                        cachedMimeTypes[id] = resolvedMime
                        cachedFileNames[id] = name

                        val parentsArr = obj.optJSONArray("parents")
                        val firstParent = if (parentsArr != null && parentsArr.length() > 0) {
                            parentsArr.optString(0)
                        } else null

                        val imgMeta = obj.optJSONObject("imageMediaMetadata")
                        val vidMeta = obj.optJSONObject("videoMediaMetadata")
                        val width = imgMeta?.optInt("width", 0)
                            ?.takeIf { it > 0 }
                            ?: vidMeta?.optInt("width", 0)
                            ?: 0
                        val height = imgMeta?.optInt("height", 0)
                            ?.takeIf { it > 0 }
                            ?: vidMeta?.optInt("height", 0)
                            ?: 0
                        val duration = vidMeta?.optLong("durationMillis", 0L)?.takeIf { it > 0L }

                        val createdMs = parseIsoTime(obj.optString("createdTime", ""))
                        val modifiedMs = parseIsoTime(obj.optString("modifiedTime", ""))

                        add(
                            CloudMediaItem(
                                remoteId = id,
                                providerType = providerType,
                                configId = configId,
                                name = name,
                                path = name,
                                parentId = firstParent,
                                mimeType = resolvedMime,
                                isVideo = isVideo,
                                sizeBytes = obj.optString("size", "0").toLongOrNull() ?: 0L,
                                createdAtMillis = createdMs,
                                modifiedAtMillis = modifiedMs,
                                width = width,
                                height = height,
                                durationMillis = duration,
                                thumbnailUrl = getThumbnailUrl(id, ThumbnailSize.PREVIEW),
                                originalUrl = getOriginalUrl(id),
                                canDeleteRemote = true,
                                canMoveRemote = true,
                                canUpload = true,
                                canEditWriteBack = true
                            )
                        )
                    }
                }
                CloudPageResult(items = items, nextPageToken = nextToken)
            }
        }
    }

    override suspend fun listFolders(
        parentFolderId: String?,
        pageToken: String?
    ): Result<CloudPageResult<CloudFolderItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val targetParent = parentFolderId?.takeIf { it.isNotBlank() } ?: ROOT_FOLDER_ID
            val query = "trashed = false and mimeType = 'application/vnd.google-apps.folder' and '${targetParent.replace("'", "\\'")}' in parents"
            val urlBuilder = Uri.parse(DRIVE_FILES_URL).buildUpon()
                .appendQueryParameter("q", query)
                .appendQueryParameter("spaces", "drive")
                .appendQueryParameter("orderBy", "name")
                .appendQueryParameter("pageSize", "100")
                .appendQueryParameter("supportsAllDrives", "true")
                .appendQueryParameter("includeItemsFromAllDrives", "true")
                .appendQueryParameter("fields", "nextPageToken,files(id,name,parents)")
            if (!pageToken.isNullOrBlank()) {
                urlBuilder.appendQueryParameter("pageToken", pageToken)
            }

            executeWithAuthRetry { token ->
                Request.Builder()
                    .url(urlBuilder.build().toString())
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }.use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Google Drive folder list HTTP ${resp.code}")
                }
                val root = JSONObject(resp.body.string())
                val nextToken = root.optString("nextPageToken", "").ifBlank { null }
                val files = root.optJSONArray("files") ?: JSONArray()
                val folders = buildList {
                    for (i in 0 until files.length()) {
                        val obj = files.getJSONObject(i)
                        val id = obj.optString("id")
                        val name = obj.optString("name")
                        if (id.isNotBlank() && name.isNotBlank()) {
                            add(
                                CloudFolderItem(
                                    folderId = id,
                                    name = name,
                                    path = name,
                                    parentId = targetParent
                                )
                            )
                        }
                    }
                }
                CloudPageResult(items = folders, nextPageToken = nextToken)
            }
        }
    }

    override suspend fun createFolder(parentFolderId: String?, name: String): Result<CloudFolderItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    put("name", name.trim())
                    put("mimeType", "application/vnd.google-apps.folder")
                    if (!parentFolderId.isNullOrBlank() && parentFolderId != ROOT_FOLDER_ID) {
                        put("parents", JSONArray().put(parentFolderId))
                    }
                }
                executeWithAuthRetry { token ->
                    Request.Builder()
                        .url("$DRIVE_FILES_URL?fields=id,name,parents")
                        .header("Authorization", "Bearer $token")
                        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                }.use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Create Drive folder failed HTTP ${resp.code}")
                    }
                    val obj = JSONObject(resp.body.string())
                    CloudFolderItem(
                        folderId = obj.getString("id"),
                        name = obj.optString("name", name),
                        path = name,
                        parentId = parentFolderId
                    )
                }
            }
        }

    override fun getThumbnailUrl(remoteId: String, size: ThumbnailSize): String {
        val raw = thumbnailLinks[remoteId].orEmpty()
        if (raw.isNotBlank()) {
            val targetPx = if (size == ThumbnailSize.THUMBNAIL) "=s384" else "=s960"
            return raw.replace(Regex("=s\\d+(-[a-z]+)?$"), targetPx)
        }
        val isVid = cachedMimeTypes[remoteId]?.startsWith("video/") == true
        return if (isVid) "" else getOriginalUrl(remoteId)
    }

    override fun getOriginalUrl(remoteId: String): String =
        "$DRIVE_FILES_URL/${Uri.encode(remoteId)}?alt=media"

    override fun getAuthHeaders(): Map<String, String> {
        val token = latestAccessToken.ifBlank {
            runBlocking(Dispatchers.IO) { oauthHelper.getValidDriveToken(configId) }.orEmpty()
        }
        return if (token.isNotBlank()) {
            mapOf("Authorization" to "Bearer $token")
        } else emptyMap()
    }

    override suspend fun fetchThumbnailBytes(remoteId: String, size: ThumbnailSize): ByteArray? =
        withContext(Dispatchers.IO) {
            val token = runCatching { requireToken() }.getOrNull() ?: return@withContext null
            var thumbUrl = thumbnailLinks[remoteId]
            if (thumbUrl.isNullOrBlank()) {
                thumbUrl = fetchThumbnailLink(remoteId, token)
            }
            if (!thumbUrl.isNullOrBlank()) {
                val targetPx = if (size == ThumbnailSize.THUMBNAIL) "=s384" else "=s960"
                val sizedUrl = thumbUrl.replace(Regex("=s\\d+(-[a-z]+)?$"), targetPx)
                val req = Request.Builder()
                    .url(sizedUrl)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                runCatching {
                    okHttp().newCall(req).execute().use { r ->
                        if (r.isSuccessful) {
                            val bytes = r.body.bytes()
                            if (bytes.isNotEmpty()) return@withContext bytes
                        }
                    }
                }
            }
            // If Drive didn't serve a thumbnail link (or it expired), fetch fresh or decode video frame
            val isVideo = cachedMimeTypes[remoteId]?.startsWith("video/") == true
            if (isVideo) {
                return@withContext getVideoThumbnailBytes(remoteId, size)
            }
            null
        }

    override suspend fun getVideoThumbnailBytes(remoteId: String, size: ThumbnailSize): ByteArray? =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = requireToken()
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(
                        getOriginalUrl(remoteId),
                        mapOf("Authorization" to "Bearer $token")
                    )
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
            }.getOrNull()
        }

    private fun fetchThumbnailLink(remoteId: String, token: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url("$DRIVE_FILES_URL/${Uri.encode(remoteId)}?fields=thumbnailLink,mimeType&supportsAllDrives=true")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            okHttp().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val obj = JSONObject(resp.body.string())
                val mime = obj.optString("mimeType", "")
                if (mime.isNotBlank()) cachedMimeTypes[remoteId] = mime
                val link = obj.optString("thumbnailLink", "")
                if (link.isNotBlank()) thumbnailLinks[remoteId] = link
                link.ifBlank { null }
            }
        }.getOrNull()
    }

    override suspend fun downloadStream(
        remoteId: String,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): Result<InputStream> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = executeWithAuthRetry { token ->
                Request.Builder()
                    .url(getOriginalUrl(remoteId))
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }
            if (!resp.isSuccessful) {
                resp.close()
                throw IllegalStateException("Google Drive download failed HTTP ${resp.code}")
            }
            val total = resp.body.contentLength().coerceAtLeast(0L)
            val raw = resp.body.byteStream()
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
                    runCatching { resp.close() }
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
            val metadata = JSONObject().apply {
                put("name", fileName)
                if (!folderId.isNullOrBlank() && folderId != ROOT_FOLDER_ID) {
                    put("parents", JSONArray().put(folderId))
                }
            }
            val uploadSessionUrl = startResumableSession(
                url = "$DRIVE_UPLOAD_URL?uploadType=resumable&fields=id,name,mimeType,size,modifiedTime,createdTime,thumbnailLink,parents",
                method = "POST",
                metadata = metadata,
                mimeType = mimeType,
                totalBytes = totalBytes
            )
            uploadChunksToSession(uploadSessionUrl, mimeType, totalBytes, inputStreamProvider, onProgress, folderId)
        }
    }

    /** Updates an existing Drive file's binary content in-place (used when saving edited media back). */
    suspend fun updateFileContent(
        remoteId: String,
        file: File,
        mimeType: String,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): Result<CloudMediaItem> = withContext(Dispatchers.IO) {
        runCatching {
            val totalBytes = file.length()
            val uploadSessionUrl = startResumableSession(
                url = "$DRIVE_UPLOAD_URL/${Uri.encode(remoteId)}?uploadType=resumable&fields=id,name,mimeType,size,modifiedTime,createdTime,thumbnailLink,parents",
                method = "PATCH",
                metadata = JSONObject(),
                mimeType = mimeType,
                totalBytes = totalBytes
            )
            uploadChunksToSession(
                sessionUrl = uploadSessionUrl,
                mimeType = mimeType,
                totalBytes = totalBytes,
                inputStreamProvider = { file.inputStream().buffered() },
                onProgress = onProgress,
                fallbackParentId = null
            )
        }
    }

    private suspend fun startResumableSession(
        url: String,
        method: String,
        metadata: JSONObject,
        mimeType: String,
        totalBytes: Long
    ): String {
        executeWithAuthRetry { token ->
            val builder = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("X-Upload-Content-Type", mimeType)
            if (totalBytes > 0L) {
                builder.header("X-Upload-Content-Length", totalBytes.toString())
            }
            val body = metadata.toString().toRequestBody(JSON_MEDIA_TYPE)
            if (method == "PATCH") builder.patch(body) else builder.post(body)
            builder.build()
        }.use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Google Drive upload init failed HTTP ${resp.code}")
            }
            return resp.header("Location")
                ?: throw IllegalStateException("Google Drive upload missing Location header")
        }
    }

    private suspend fun uploadChunksToSession(
        sessionUrl: String,
        mimeType: String,
        totalBytes: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (Long, Long) -> Unit,
        fallbackParentId: String?
    ): CloudMediaItem {
        val chunkSize = 2 * 1024 * 1024 // Multiple of 256 KiB required by Drive Resumable API
        val buffer = ByteArray(chunkSize)
        var offset = 0L
        val mediaType = mimeType.toMediaType()
        var finalJson: JSONObject? = null

        inputStreamProvider().use { stream ->
            while (true) {
                var filled = 0
                while (filled < chunkSize) {
                    val r = stream.read(buffer, filled, chunkSize - filled)
                    if (r < 0) break
                    filled += r
                }
                val isEof = filled < chunkSize || (totalBytes > 0L && offset + filled >= totalBytes)
                if (filled == 0 && offset > 0L) break

                val knownTotal = when {
                    totalBytes > 0L -> totalBytes.toString()
                    isEof -> offset.toString()
                    else -> "*"
                }
                val rangeHeader = if (filled > 0) {
                    "bytes $offset-${offset + filled - 1}/$knownTotal"
                } else {
                    "bytes */0"
                }
                val chunkBody = buffer.copyOf(filled).toRequestBody(mediaType)
                val req = Request.Builder()
                    .url(sessionUrl)
                    .header("Content-Range", rangeHeader)
                    .put(chunkBody)
                    .build()

                okHttp().newCall(req).execute().use { resp ->
                    offset += filled
                    onProgress(offset, totalBytes.coerceAtLeast(offset))
                    when (resp.code) {
                        308 -> Unit // Resume Incomplete -> continue next chunk
                        in 200..299 -> {
                            finalJson = JSONObject(resp.body.string())
                        }
                        else -> {
                            throw IllegalStateException("Google Drive chunk upload failed HTTP ${resp.code}: ${resp.message}")
                        }
                    }
                }
                if (isEof || finalJson != null) break
            }
        }

        val obj = finalJson ?: throw IllegalStateException("Google Drive upload finished without file metadata")
        val id = obj.getString("id")
        val name = obj.optString("name", cachedFileNames[id] ?: "media")
        val resolvedMime = obj.optString("mimeType", mimeType)
        val thumb = obj.optString("thumbnailLink", "")
        if (thumb.isNotBlank()) thumbnailLinks[id] = thumb
        cachedMimeTypes[id] = resolvedMime
        val now = System.currentTimeMillis()
        return CloudMediaItem(
            remoteId = id,
            providerType = providerType,
            configId = configId,
            name = name,
            path = name,
            parentId = fallbackParentId,
            mimeType = resolvedMime,
            isVideo = resolvedMime.startsWith("video/"),
            sizeBytes = obj.optString("size", totalBytes.toString()).toLongOrNull() ?: totalBytes,
            createdAtMillis = parseIsoTime(obj.optString("createdTime", "")).takeIf { it > 0 } ?: now,
            modifiedAtMillis = parseIsoTime(obj.optString("modifiedTime", "")).takeIf { it > 0 } ?: now,
            thumbnailUrl = getThumbnailUrl(id, ThumbnailSize.PREVIEW),
            originalUrl = getOriginalUrl(id)
        )
    }

    override suspend fun moveFile(remoteId: String, destinationFolderId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val previousParents = executeWithAuthRetry { token ->
                    Request.Builder()
                        .url("$DRIVE_FILES_URL/${Uri.encode(remoteId)}?fields=parents&supportsAllDrives=true")
                        .header("Authorization", "Bearer $token")
                        .get()
                        .build()
                }.use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Failed to fetch Drive parents HTTP ${resp.code}")
                    }
                    val parents = JSONObject(resp.body.string()).optJSONArray("parents")
                    buildList {
                        if (parents != null) {
                            for (i in 0 until parents.length()) add(parents.getString(i))
                        }
                    }.joinToString(",")
                }

                val dest = destinationFolderId.ifBlank { ROOT_FOLDER_ID }
                val patchUrl = Uri.parse("$DRIVE_FILES_URL/${Uri.encode(remoteId)}").buildUpon()
                    .appendQueryParameter("addParents", dest)
                    .apply {
                        if (previousParents.isNotBlank()) {
                            appendQueryParameter("removeParents", previousParents)
                        }
                    }
                    .appendQueryParameter("supportsAllDrives", "true")
                    .build()
                    .toString()

                executeWithAuthRetry { token ->
                    Request.Builder()
                        .url(patchUrl)
                        .header("Authorization", "Bearer $token")
                        .patch("{}".toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                }.use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Google Drive move failed HTTP ${resp.code}")
                    }
                }
            }
        }

    override suspend fun deleteFile(remoteId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            executeWithAuthRetry { token ->
                Request.Builder()
                    .url("$DRIVE_FILES_URL/${Uri.encode(remoteId)}?supportsAllDrives=true")
                    .header("Authorization", "Bearer $token")
                    .delete()
                    .build()
            }.use { resp ->
                if (!resp.isSuccessful && resp.code != 404) {
                    throw IllegalStateException("Google Drive delete failed HTTP ${resp.code}")
                }
            }
        }
    }

    override suspend fun getAccountInfo(): Result<CloudAccountDetails> = withContext(Dispatchers.IO) {
        runCatching {
            executeWithAuthRetry { token ->
                Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/about?fields=user(displayName,emailAddress),storageQuota(limit,usage)")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }.use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Google Drive about failed HTTP ${resp.code}")
                }
                val root = JSONObject(resp.body.string())
                val user = root.optJSONObject("user")
                val quota = root.optJSONObject("storageQuota")
                CloudAccountDetails(
                    email = user?.optString("emailAddress", "").orEmpty(),
                    displayName = user?.optString("displayName", "").orEmpty(),
                    usedBytes = quota?.optString("usage", "0")?.toLongOrNull() ?: 0L,
                    totalBytes = quota?.optString("limit", "0")?.toLongOrNull() ?: 0L,
                    isReadOnly = false
                )
            }
        }
    }

    override suspend fun signOutAndRevoke(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val token = credentialStore.getBundle(configId).googleDrive?.accessToken.orEmpty()
            oauthHelper.clearToken(token)
            credentialStore.updateBundle(configId) { it.copy(googleDrive = null) }
            thumbnailLinks.clear()
            cachedMimeTypes.clear()
            _connectionState.value = ConnectionState.DISCONNECTED
        }
    }

    private fun parseIsoTime(iso: String): Long {
        if (iso.isBlank()) return 0L
        return runCatching { Instant.parse(iso).toEpochMilli() }.getOrDefault(0L)
    }

    companion object {
        const val ROOT_FOLDER_ID = "root"
        private const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
        private const val DRIVE_UPLOAD_URL = "https://upload.googleapis.com/upload/drive/v3/files"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
