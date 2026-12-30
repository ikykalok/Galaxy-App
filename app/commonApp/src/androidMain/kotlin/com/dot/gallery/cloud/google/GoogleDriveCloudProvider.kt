package com.dot.gallery.cloud.google

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.dot.gallery.cloud.core.CloudAlbum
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
import com.dot.gallery.core.Resource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
) : BaseUnifiedRemoteProvider(context), Disconnectable {

    override val providerType: ProviderType = ProviderType.GOOGLE_DRIVE

    override val capabilities: Set<ProviderCapability> = setOf(
        ProviderCapability.REMOTE_ALBUMS,
        ProviderCapability.REMOTE_ASSETS,
        ProviderCapability.SYNC
    )

    private val thumbnailLinks = ConcurrentHashMap<String, String>()
    private val cachedMimeTypes = ConcurrentHashMap<String, String>()
    private val cachedFileNames = ConcurrentHashMap<String, String>()
    private val folderNamesById = ConcurrentHashMap<String, String>()
    private val folderParentById = ConcurrentHashMap<String, String?>()
    private val thumbnailPermits = Semaphore(6)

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
        var token = requireToken()
        var refreshed = false
        for (attempt in 0 until 4) {
            val resp = okHttp().newCall(buildRequest(token)).execute()
            when {
                resp.code == 401 && !refreshed -> {
                    resp.close()
                    refreshed = true
                    token = oauthHelper.getValidDriveToken(configId, forceRefresh = true)
                        ?: throw IllegalStateException("Google Drive authorization expired")
                    latestAccessToken = token
                }
                (resp.code == 429 || resp.code == 503) && attempt < 3 -> {
                    val retryAfter = resp.header("Retry-After")?.toLongOrNull()?.coerceIn(1L, 10L)
                    resp.close()
                    delay(retryAfter?.times(1000L) ?: (500L shl attempt))
                }
                else -> return resp
            }
        }
        return okHttp().newCall(buildRequest(token)).execute()
    }

    override suspend fun listMedia(
        folderId: String?,
        pageToken: String?,
        pageSize: Int
    ): Result<CloudPageResult<CloudMediaItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val targetCount = pageSize.coerceIn(20, 500)
            val parentFilter = if (!folderId.isNullOrBlank() && folderId != ROOT_FOLDER_ID) {
                " and '${folderId.replace("'", "\\'")}' in parents"
            } else {
                ""
            }
            val query = "trashed = false and (mimeType contains 'image/' or mimeType contains 'video/')$parentFilter"
            val items = ArrayList<CloudMediaItem>(targetCount)
            var cursor = pageToken
            var pagesFetched = 0

            // Prime folder ancestry map once so every item records its full top-level path
            // ("Folder/Sub/file.jpg" or "file.jpg" for My Drive root).
            if (resolvedRootFolderId == null || folderParentById.isEmpty()) {
                runCatching { fetchAllFoldersMap() }
            }

            do {
                val urlBuilder = Uri.parse(DRIVE_FILES_URL).buildUpon()
                    .appendQueryParameter("q", query)
                    .appendQueryParameter("spaces", "drive")
                    .appendQueryParameter("orderBy", "modifiedTime desc")
                    .appendQueryParameter("pageSize", targetCount.coerceIn(50, 200).toString())
                    .appendQueryParameter("supportsAllDrives", "true")
                    .appendQueryParameter("includeItemsFromAllDrives", "true")
                    .appendQueryParameter(
                        "fields",
                        "nextPageToken,files(id,name,mimeType,size,createdTime,modifiedTime,thumbnailLink,parents,imageMediaMetadata(width,height,time),videoMediaMetadata(width,height,durationMillis))"
                    )
                if (!cursor.isNullOrBlank()) {
                    urlBuilder.appendQueryParameter("pageToken", cursor)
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
                    cursor = root.optString("nextPageToken", "").ifBlank { null }
                    val files = root.optJSONArray("files") ?: JSONArray()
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
                        val displayPath = buildDriveDisplayPath(firstParent, name)

                        items.add(
                            CloudMediaItem(
                                remoteId = id,
                                providerType = providerType,
                                configId = configId,
                                name = name,
                                path = displayPath,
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
                pagesFetched++
            } while (cursor != null && items.size < targetCount && pagesFetched < 5)

            CloudPageResult(items = items, nextPageToken = cursor, hasMore = cursor != null)
        }
    }

    @Volatile
    private var resolvedRootFolderId: String? = null

    private fun buildDriveDisplayPath(firstParentId: String?, fileName: String): String {
        val rootId = resolvedRootFolderId
        if (firstParentId.isNullOrBlank() || firstParentId == rootId || firstParentId == ROOT_FOLDER_ID) {
            return fileName
        }
        val segments = ArrayList<String>(4)
        var cursor: String? = firstParentId
        val visited = HashSet<String>()
        while (!cursor.isNullOrBlank() && cursor != rootId && cursor != ROOT_FOLDER_ID && visited.add(cursor)) {
            val folderName = folderNamesById[cursor]?.takeIf { it.isNotBlank() } ?: break
            segments.add(folderName)
            cursor = folderParentById[cursor]
        }
        if (segments.isEmpty()) return fileName
        segments.reverse()
        segments.add(fileName)
        return segments.joinToString("/")
    }

    private suspend fun getActualRootFolderId(): String? {
        resolvedRootFolderId?.let { return it }
        return runCatching {
            executeWithAuthRetry { token ->
                Request.Builder()
                    .url("$DRIVE_FILES_URL/root?fields=id,name&supportsAllDrives=true")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }.use { resp ->
                if (!resp.isSuccessful) return@use null
                val obj = JSONObject(resp.body.string())
                val id = obj.optString("id", "").ifBlank { null }
                if (id != null) {
                    resolvedRootFolderId = id
                    folderNamesById.putIfAbsent(id, obj.optString("name", "My Drive").ifBlank { "My Drive" })
                }
                id
            }
        }.getOrNull()
    }

    private suspend fun resolveFolderNameFallback(folderId: String): String {
        folderNamesById[folderId]?.let { return it }
        if (folderId == ROOT_FOLDER_ID || folderId == resolvedRootFolderId) return "My Drive"
        return runCatching {
            executeWithAuthRetry { token ->
                Request.Builder()
                    .url("$DRIVE_FILES_URL/${Uri.encode(folderId)}?fields=id,name&supportsAllDrives=true")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }.use { resp ->
                if (!resp.isSuccessful) return@use null
                val name = JSONObject(resp.body.string()).optString("name", "").ifBlank { null }
                if (name != null) folderNamesById[folderId] = name
                name
            }
        }.getOrNull() ?: "Google Drive"
    }

    private suspend fun fetchAllFoldersMap(): Map<String, CloudFolderItem> {
        val all = LinkedHashMap<String, CloudFolderItem>()
        getActualRootFolderId()?.let { rootId ->
            val rootName = folderNamesById[rootId] ?: "My Drive"
            all[rootId] = CloudFolderItem(folderId = rootId, name = rootName, path = rootName, parentId = null)
        }
        var cursor: String? = null
        var pages = 0
        do {
            val urlBuilder = Uri.parse(DRIVE_FILES_URL).buildUpon()
                .appendQueryParameter("q", "trashed = false and mimeType = 'application/vnd.google-apps.folder'")
                .appendQueryParameter("spaces", "drive")
                .appendQueryParameter("orderBy", "name")
                .appendQueryParameter("pageSize", "200")
                .appendQueryParameter("supportsAllDrives", "true")
                .appendQueryParameter("includeItemsFromAllDrives", "true")
                .appendQueryParameter("fields", "nextPageToken,files(id,name,parents)")
            if (!cursor.isNullOrBlank()) {
                urlBuilder.appendQueryParameter("pageToken", cursor)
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
                cursor = root.optString("nextPageToken", "").ifBlank { null }
                val files = root.optJSONArray("files") ?: JSONArray()
                for (i in 0 until files.length()) {
                    val obj = files.getJSONObject(i)
                    val id = obj.optString("id")
                    val name = obj.optString("name")
                    if (id.isNotBlank() && name.isNotBlank()) {
                        val parentsArr = obj.optJSONArray("parents")
                        val pId = if (parentsArr != null && parentsArr.length() > 0) parentsArr.optString(0) else null
                        folderNamesById[id] = name
                        folderParentById[id] = pId
                        all[id] = CloudFolderItem(
                            folderId = id,
                            name = name,
                            path = name,
                            parentId = pId
                        )
                    }
                }
            }
            pages++
        } while (cursor != null && pages < 100)
        return all
    }

    override fun getRemoteAlbums(): Flow<Resource<List<CloudAlbum>>> = flow {
        val result = runCatching {
            val folders = fetchAllFoldersMap()
            val statsByFolder = HashMap<String, Pair<String, Int>>() // folderId -> (newestRemoteId, count)
            val newestTimeByFolder = HashMap<String, Long>()

            // Scan media metadata pages once to discover every folder containing images/videos
            // (including My Drive root, nested folders & Shared Drives) without issuing N+1 queries.
            var cursor: String? = null
            var pages = 0
            // Prime folder ancestry map once so every item records its full top-level path
            // ("Folder/Sub/file.jpg" or "file.jpg" for My Drive root).
            if (resolvedRootFolderId == null || folderParentById.isEmpty()) {
                runCatching { fetchAllFoldersMap() }
            }

            do {
                val page = listMedia(folderId = null, pageToken = cursor, pageSize = 200).getOrThrow()
                for (item in page.items) {
                    val parentId = item.parentId?.takeIf { it.isNotBlank() } ?: ROOT_FOLDER_ID
                    val prev = statsByFolder[parentId]
                    val itemTime = maxOf(item.modifiedAtMillis, item.createdAtMillis)
                    val prevBestTime = newestTimeByFolder[parentId] ?: Long.MIN_VALUE
                    val coverId = if (itemTime >= prevBestTime) {
                        newestTimeByFolder[parentId] = itemTime
                        item.remoteId
                    } else {
                        prev?.first ?: item.remoteId
                    }
                    statsByFolder[parentId] = coverId to ((prev?.second ?: 0) + 1)
                }
                cursor = page.nextPageToken
                pages++
            } while (cursor != null && pages < 200)

            statsByFolder.entries.map { (folderId, stat) ->
                val folderName = folders[folderId]?.name ?: resolveFolderNameFallback(folderId)
                CloudAlbum(
                    remoteId = folderId,
                    providerType = providerType,
                    serverConfigId = configId,
                    name = folderName,
                    thumbnailAssetId = stat.first,
                    assetCount = stat.second
                )
            }.sortedBy { it.name.lowercase() }
        }
        result.onSuccess { emit(Resource.Success(it)) }
            .onFailure { emit(Resource.Error(it.message ?: "Failed to load Google Drive albums")) }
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
                            folderNamesById[id] = name
                            folderParentById[id] = targetParent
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

    // Route all Drive grid/album thumbnails through fetchThumbnailBytes (concurrency-capped Semaphore(6),
    // clean lh3 no-auth-first fetch + 429 backoff + auto link refresh + video/downsample fallback).
    override fun getThumbnailUrl(remoteId: String, size: ThumbnailSize): String = ""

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
            thumbnailPermits.withPermit {
                val targetPx = if (size == ThumbnailSize.THUMBNAIL) "=s384" else "=s960"
                val maxDim = if (size == ThumbnailSize.THUMBNAIL) 384 else 960

                var thumbUrl = thumbnailLinks[remoteId]
                if (!thumbUrl.isNullOrBlank()) {
                    fetchDriveThumbUrlBytes(thumbUrl.replace(Regex("=s\\d+(-[a-z]+)?$"), targetPx))
                        ?.let { return@withPermit it }
                    // Cached link may have expired; clear and re-fetch fresh thumbnailLink below
                    thumbnailLinks.remove(remoteId)
                }

                thumbUrl = fetchThumbnailLink(remoteId)
                if (!thumbUrl.isNullOrBlank()) {
                    fetchDriveThumbUrlBytes(thumbUrl.replace(Regex("=s\\d+(-[a-z]+)?$"), targetPx))
                        ?.let { return@withPermit it }
                }

                val isVideo = cachedMimeTypes[remoteId]?.startsWith("video/") == true
                if (isVideo) {
                    return@withPermit getVideoThumbnailBytes(remoteId, size)
                }

                // Final image fallback: download alt=media with auth retry and downsample cleanly
                runCatching {
                    executeWithAuthRetry { token ->
                        Request.Builder()
                            .url(getOriginalUrl(remoteId))
                            .header("Authorization", "Bearer $token")
                            .get()
                            .build()
                    }.use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val bytes = resp.body.bytes()
                        if (bytes.isEmpty()) return@use null
                        downsampleImageBytes(bytes, maxDim) ?: bytes
                    }
                }.getOrNull()
            }
        }

    private suspend fun fetchDriveThumbUrlBytes(url: String): ByteArray? {
        for (attempt in 0 until 3) {
            val token = runCatching { requireToken() }.getOrNull()
            // Drive thumbnailLinks (lh3.googleusercontent.com) typically work directly or with Bearer auth.
            // Try direct GET first, then Bearer if unauthorized; retry cleanly on 429/503.
            val req1 = Request.Builder().url(url).get().build()
            val code = runCatching {
                okHttp().newCall(req1).execute().use { r ->
                    if (r.isSuccessful) {
                        val b = r.body.bytes()
                        if (b.isNotEmpty()) return b
                    }
                    r.code
                }
            }.getOrDefault(0)

            if ((code == 401 || code == 403 || code == 0) && !token.isNullOrBlank()) {
                val reqAuth = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
                val authCode = runCatching {
                    okHttp().newCall(reqAuth).execute().use { r ->
                        if (r.isSuccessful) {
                            val b = r.body.bytes()
                            if (b.isNotEmpty()) return b
                        }
                        r.code
                    }
                }.getOrDefault(0)
                if (authCode == 401) {
                    oauthHelper.getValidDriveToken(configId, forceRefresh = true)
                } else if (authCode == 429 || authCode == 503) {
                    delay(400L shl attempt)
                    continue
                }
            }
            if (code == 429 || code == 503) {
                delay(400L shl attempt)
                continue
            }
            break
        }
        return null
    }

    private fun downsampleImageBytes(raw: ByteArray, maxDim: Int): ByteArray? {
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

    override suspend fun getVideoThumbnailBytes(remoteId: String, size: ThumbnailSize): ByteArray? =
        withContext(Dispatchers.IO) {
            runCatching {
                suspend fun extractWith(token: String): ByteArray? {
                    val retriever = MediaMetadataRetriever()
                    return try {
                        retriever.setDataSource(
                            getOriginalUrl(remoteId),
                            mapOf("Authorization" to "Bearer $token")
                        )
                        val frame = retriever.getFrameAtTime(1_000_000L)
                            ?: retriever.getFrameAtTime(0L)
                            ?: return null
                        ByteArrayOutputStream().use { baos ->
                            frame.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                            frame.recycle()
                            baos.toByteArray()
                        }
                    } finally {
                        runCatching { retriever.release() }
                    }
                }
                val token1 = requireToken()
                extractWith(token1) ?: run {
                    val refreshed = oauthHelper.getValidDriveToken(configId, forceRefresh = true)
                    if (!refreshed.isNullOrBlank() && refreshed != token1) extractWith(refreshed) else null
                }
            }.getOrNull()
        }

    private suspend fun fetchThumbnailLink(remoteId: String): String? {
        return runCatching {
            executeWithAuthRetry { token ->
                Request.Builder()
                    .url("$DRIVE_FILES_URL/${Uri.encode(remoteId)}?fields=thumbnailLink,mimeType&supportsAllDrives=true")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }.use { resp ->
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
