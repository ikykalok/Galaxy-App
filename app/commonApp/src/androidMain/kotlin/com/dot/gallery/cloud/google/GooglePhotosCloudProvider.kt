package com.dot.gallery.cloud.google

import android.content.Context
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
import com.dot.gallery.cloud.unified.GooglePhotosPickedItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.FilterInputStream
import java.io.InputStream
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

data class GooglePhotosPickerSession(
    val sessionId: String,
    val pickerUri: String,
    val pollIntervalSeconds: Int
)

/**
 * Google Photos provider powered by the official privacy-first Google Photos Picker API
 * (`photospicker.mediaitems.readonly`). Items selected in the Google Photos Picker are
 * persisted encrypted via [CloudCredentialStore] and browsed strictly read-only.
 */
class GooglePhotosCloudProvider(
    private val context: Context,
    private val oauthHelper: GoogleOAuthHelper,
    private val credentialStore: CloudCredentialStore
) : BaseUnifiedRemoteProvider(context), Disconnectable {

    override val providerType: ProviderType = ProviderType.GOOGLE_PHOTOS
    override val supportsFolders: Boolean = false
    override val supportsUpload: Boolean = false
    override val supportsDelete: Boolean = false
    override val supportsMove: Boolean = false
    override val supportsEditSaveBack: Boolean = false

    override val capabilities: Set<ProviderCapability> = setOf(
        ProviderCapability.REMOTE_ASSETS
    )

    private val itemsById = ConcurrentHashMap<String, GooglePhotosPickedItem>()

    @Volatile
    private var latestAccessToken: String = ""

    private fun okHttp(): OkHttpClient =
        CloudFetcherRegistryHolder.okHttpClient ?: OkHttpClient()

    override fun configure(config: CloudServerConfig) {
        super.configure(config)
        val hasSecret = runBlocking(Dispatchers.IO) {
            val bundle = credentialStore.getBundle(config.id)
            bundle.googlePhotosPickedItems.forEach { itemsById[it.id] = it }
            val token = bundle.googlePhotos?.accessToken.orEmpty()
            if (token.isNotBlank()) latestAccessToken = token
            token.isNotBlank()
        }
        _connectionState.value = if (hasSecret) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
    }

    override suspend fun authenticate(): Result<CloudAccountDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val token = oauthHelper.getValidPhotosToken(configId, forceRefresh = false)
                ?: throw IllegalStateException("Google Photos is not signed in. Tap Sign in & Pick Photos.")
            latestAccessToken = token
            _connectionState.value = ConnectionState.CONNECTED
            getAccountInfo().getOrThrow()
        }.onFailure {
            _connectionState.value = ConnectionState.ERROR
        }
    }

    override suspend fun refreshToken(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val refreshed = oauthHelper.getValidPhotosToken(configId, forceRefresh = true)
                ?: throw IllegalStateException("Failed to refresh Google Photos token")
            latestAccessToken = refreshed
            _connectionState.value = ConnectionState.CONNECTED
        }.onFailure {
            _connectionState.value = ConnectionState.ERROR
        }
    }

    private suspend fun requireToken(): String {
        val t = oauthHelper.getValidPhotosToken(configId)
            ?: throw IllegalStateException("Google Photos session expired. Reconnect your Google account.")
        latestAccessToken = t
        return t
    }

    private suspend fun executeWithAuthRetry(buildRequest: (String) -> Request): okhttp3.Response {
        val token1 = requireToken()
        val resp1 = okHttp().newCall(buildRequest(token1)).execute()
        if (resp1.code != 401) return resp1
        resp1.close()
        val token2 = oauthHelper.getValidPhotosToken(configId, forceRefresh = true)
            ?: throw IllegalStateException("Google Photos authorization expired")
        latestAccessToken = token2
        return okHttp().newCall(buildRequest(token2)).execute()
    }

    suspend fun createPickerSession(explicitToken: String? = null): Result<GooglePhotosPickerSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = explicitToken?.takeIf { it.isNotBlank() } ?: requireToken()
                val req = Request.Builder()
                    .url("$PICKER_BASE_URL/sessions")
                    .header("Authorization", "Bearer $token")
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                okHttp().newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val body = runCatching { resp.body.string() }.getOrDefault("")
                        throw IllegalStateException("Google Photos Picker session error HTTP ${resp.code}: $body")
                    }
                    val json = JSONObject(resp.body.string())
                    val id = json.getString("id")
                    val rawUri = json.getString("pickerUri")
                    val autoCloseUri = if (rawUri.endsWith("/autoclose")) rawUri else "$rawUri/autoclose"
                    val pollStr = json.optJSONObject("pollingConfig")?.optString("pollInterval", "3s") ?: "3s"
                    val pollSec = pollStr.removeSuffix("s").toDoubleOrNull()?.toInt()?.coerceIn(2, 15) ?: 3
                    GooglePhotosPickerSession(
                        sessionId = id,
                        pickerUri = autoCloseUri,
                        pollIntervalSeconds = pollSec
                    )
                }
            }
        }

    suspend fun isSessionMediaReady(
        sessionId: String,
        explicitToken: String? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val token = explicitToken?.takeIf { it.isNotBlank() } ?: requireToken()
            val req = Request.Builder()
                .url("$PICKER_BASE_URL/sessions/${Uri.encode(sessionId)}")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            okHttp().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Picker poll failed HTTP ${resp.code}")
                }
                val json = JSONObject(resp.body.string())
                json.optBoolean("mediaItemsSet", false)
            }
        }
    }

    suspend fun waitAndImportPickedItems(
        session: GooglePhotosPickerSession,
        explicitToken: String? = null,
        maxWaitMillis: Long = 180_000L
    ): Result<List<GooglePhotosPickedItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val deadline = System.currentTimeMillis() + maxWaitMillis
            while (System.currentTimeMillis() < deadline) {
                val ready = isSessionMediaReady(session.sessionId, explicitToken).getOrDefault(false)
                if (ready) break
                delay(session.pollIntervalSeconds * 1000L)
            }
            val readyFinal = isSessionMediaReady(session.sessionId, explicitToken).getOrThrow()
            if (!readyFinal) {
                throw IllegalStateException("Google Photos selection did not finish yet.")
            }
            importSessionItems(session.sessionId, explicitToken).getOrThrow()
        }
    }

    suspend fun importSessionItems(
        sessionId: String,
        explicitToken: String? = null
    ): Result<List<GooglePhotosPickedItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val token = explicitToken?.takeIf { it.isNotBlank() } ?: requireToken()
            val collected = mutableListOf<GooglePhotosPickedItem>()
            var pageToken: String? = null

            do {
                val url = Uri.parse("$PICKER_BASE_URL/mediaItems").buildUpon()
                    .appendQueryParameter("sessionId", sessionId)
                    .appendQueryParameter("pageSize", "100")
                    .apply { if (!pageToken.isNullOrBlank()) appendQueryParameter("pageToken", pageToken) }
                    .build()
                    .toString()

                val req = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                okHttp().newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Picker mediaItems failed HTTP ${resp.code}")
                    }
                    val root = JSONObject(resp.body.string())
                    pageToken = root.optString("nextPageToken", "").ifBlank { null }
                    val arr = root.optJSONArray("mediaItems") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val type = obj.optString("type", "")
                        if (type != "PHOTO" && type != "VIDEO") continue
                        val file = obj.optJSONObject("mediaFile") ?: continue
                        val baseUrl = file.optString("baseUrl", "")
                        val filename = file.optString("filename", "media_${obj.optString("id")}")
                        val mime = file.optString("mimeType", "")
                        if (baseUrl.isBlank() || !CloudMediaFilter.isMediaFile(filename, mime)) continue
                        val meta = file.optJSONObject("mediaFileMetadata")
                        val vidMeta = meta?.optJSONObject("videoMetadata")
                        collected.add(
                            GooglePhotosPickedItem(
                                id = obj.getString("id"),
                                baseUrl = baseUrl,
                                mimeType = CloudMediaFilter.inferMimeType(filename, mime) ?: mime,
                                filename = filename,
                                width = meta?.optInt("width", 0) ?: 0,
                                height = meta?.optInt("height", 0) ?: 0,
                                creationTimeMillis = parseIsoTime(obj.optString("createTime", "")),
                                isVideo = type == "VIDEO" || mime.startsWith("video/"),
                                durationMillis = vidMeta?.optString("duration", "")
                                    ?.removeSuffix("s")
                                    ?.toDoubleOrNull()
                                    ?.let { (it * 1000.0).toLong() }
                            )
                        )
                    }
                }
            } while (!pageToken.isNullOrBlank())

            // Merge into encrypted persistent picked library for this account
            if (collected.isNotEmpty()) {
                collected.forEach { itemsById[it.id] = it }
                if (configId > 0L) {
                    credentialStore.updateBundle(configId) { bundle ->
                        val merged = LinkedHashMap<String, GooglePhotosPickedItem>()
                        bundle.googlePhotosPickedItems.forEach { merged[it.id] = it }
                        collected.forEach { merged[it.id] = it }
                        bundle.copy(googlePhotosPickedItems = merged.values.toList())
                    }
                }
            }

            // Close session cleanly as recommended by Picker API
            runCatching {
                okHttp().newCall(
                    Request.Builder()
                        .url("$PICKER_BASE_URL/sessions/${Uri.encode(sessionId)}")
                        .header("Authorization", "Bearer $token")
                        .delete()
                        .build()
                ).execute().close()
            }
            collected
        }
    }

    suspend fun removeFromLocalPickedList(remoteId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            itemsById.remove(remoteId)
            if (configId > 0L) {
                credentialStore.updateBundle(configId) { bundle ->
                    bundle.copy(
                        googlePhotosPickedItems = bundle.googlePhotosPickedItems.filterNot { it.id == remoteId }
                    )
                }
            }
        }
    }

    override suspend fun listMedia(
        folderId: String?,
        pageToken: String?,
        pageSize: Int
    ): Result<CloudPageResult<CloudMediaItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val allStored = if (configId > 0L) {
                credentialStore.getBundle(configId).googlePhotosPickedItems
                    .also { list -> list.forEach { itemsById[it.id] = it } }
            } else {
                itemsById.values.toList()
            }
            val offset = pageToken?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            val slice = allStored
                .sortedByDescending { it.creationTimeMillis }
                .drop(offset)
                .take(pageSize)
            val nextOffset = if (offset + slice.size < allStored.size) (offset + slice.size).toString() else null

            val items = slice.map { item ->
                CloudMediaItem(
                    remoteId = item.id,
                    providerType = providerType,
                    configId = configId,
                    name = item.filename,
                    path = "Google Photos/${item.filename}",
                    parentId = null,
                    mimeType = item.mimeType,
                    isVideo = item.isVideo,
                    sizeBytes = 0L,
                    createdAtMillis = item.creationTimeMillis,
                    modifiedAtMillis = item.creationTimeMillis,
                    width = item.width,
                    height = item.height,
                    durationMillis = item.durationMillis,
                    thumbnailUrl = getThumbnailUrl(item.id, ThumbnailSize.PREVIEW),
                    originalUrl = getOriginalUrl(item.id),
                    canDeleteRemote = false,
                    canMoveRemote = false,
                    canUpload = false,
                    canEditWriteBack = false
                )
            }
            CloudPageResult(items = items, nextPageToken = nextOffset)
        }
    }

    override suspend fun listFolders(
        parentFolderId: String?,
        pageToken: String?
    ): Result<CloudPageResult<CloudFolderItem>> =
        Result.success(CloudPageResult(emptyList(), null))

    override fun getThumbnailUrl(remoteId: String, size: ThumbnailSize): String {
        val item = itemsById[remoteId] ?: return ""
        val dim = if (size == ThumbnailSize.THUMBNAIL) 320 else 960
        return "${item.baseUrl}=w$dim-h$dim"
    }

    override fun getOriginalUrl(remoteId: String): String {
        val item = itemsById[remoteId] ?: return ""
        return if (item.isVideo) "${item.baseUrl}=dv" else "${item.baseUrl}=d"
    }

    override fun getAuthHeaders(): Map<String, String> {
        val token = latestAccessToken.ifBlank {
            runBlocking(Dispatchers.IO) { oauthHelper.getValidPhotosToken(configId) }.orEmpty()
        }
        return if (token.isNotBlank()) {
            mapOf("Authorization" to "Bearer $token")
        } else emptyMap()
    }

    override suspend fun downloadStream(
        remoteId: String,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): Result<InputStream> = withContext(Dispatchers.IO) {
        runCatching {
            val url = getOriginalUrl(remoteId).takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Picked photo link unavailable. Please pick again from Google Photos.")
            val resp = executeWithAuthRetry { token ->
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }
            if (!resp.isSuccessful) {
                resp.close()
                throw IllegalStateException("Google Photos download failed HTTP ${resp.code}. Picked links expire after 60 minutes — use 'Pick more photos' to refresh.")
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
        onProgress: (Long, Long) -> Unit
    ): Result<CloudMediaItem> =
        Result.failure(UnsupportedOperationException("Google Photos Picker API is read-only. Upload to Google Drive, Dropbox, or MEGA instead."))

    override suspend fun moveFile(remoteId: String, destinationFolderId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Google Photos Picker API is read-only."))

    override suspend fun deleteFile(remoteId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Google Photos Picker API cannot delete photos from Google Photos servers. You can remove items from Galaxy's picked list only."))

    override suspend fun getAccountInfo(): Result<CloudAccountDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val secret = credentialStore.getBundle(configId).googlePhotos
            CloudAccountDetails(
                email = secret?.accountEmail.orEmpty(),
                displayName = secret?.displayName.orEmpty().ifBlank { "Google Photos" },
                usedBytes = 0L,
                totalBytes = 0L,
                isReadOnly = true
            )
        }
    }

    override suspend fun signOutAndRevoke(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val token = credentialStore.getBundle(configId).googlePhotos?.accessToken.orEmpty()
            oauthHelper.clearToken(token)
            credentialStore.updateBundle(configId) {
                it.copy(googlePhotos = null, googlePhotosPickedItems = emptyList())
            }
            itemsById.clear()
            _connectionState.value = ConnectionState.DISCONNECTED
        }
    }

    private fun parseIsoTime(iso: String): Long {
        if (iso.isBlank()) return 0L
        return runCatching { Instant.parse(iso).toEpochMilli() }.getOrDefault(0L)
    }

    companion object {
        private const val PICKER_BASE_URL = "https://photospicker.googleapis.com/v1"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
