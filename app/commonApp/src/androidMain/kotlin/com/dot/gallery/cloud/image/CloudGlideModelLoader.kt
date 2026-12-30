/*
 * SPDX-FileCopyrightText: 2023-2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.cloud.image

import android.net.Uri
import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.bumptech.glide.signature.ObjectKey
import com.dot.gallery.cloud.core.CloudTrace
import com.dot.gallery.cloud.core.CloudUri
import com.dot.gallery.cloud.core.ConnectionState
import com.dot.gallery.cloud.core.ProviderRegistry
import com.dot.gallery.cloud.core.ProviderType
import com.dot.gallery.cloud.core.ThumbnailSize
import com.dot.gallery.cloud.core.capabilities.PeopleCapableProvider
import com.dot.gallery.cloud.core.capabilities.RemoteMediaProvider
import com.dot.gallery.cloud.core.resolveRemote
import com.dot.gallery.cloud.offline.CloudMediaCache
import com.dot.gallery.cloud.unified.CloudBinaryContentProvider
import com.dot.gallery.cloud.unified.CloudProvider
import com.dot.gallery.core.logging.printWarn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/**
 * Glide ModelLoader that resolves cloud:// URIs to authenticated HTTP requests
 * using the shared [CloudFetcherRegistryHolder.okHttpClient] (which supports
 * insecure TLS on debug/staging builds).
 */
class CloudGlideModelLoader : ModelLoader<Uri, InputStream> {

    override fun buildLoadData(
        model: Uri,
        width: Int,
        height: Int,
        options: Options
    ): ModelLoader.LoadData<InputStream>? {
        if (model.scheme != CloudMediaFetcher.SCHEME) return null

        val registry = CloudFetcherRegistryHolder.registry ?: return null

        // Shared slash-tolerant parse (remoteId may contain '/', e.g. WebDAV "Photos/IMG.jpg").
        val parsed = CloudUri.parse(model.toString()) ?: return null

        // Glide only renders grid/album thumbnails for cloud media (the media viewer uses Sketch).
        // When Glide requests a small target (a grid cell), fetch the small THUMBNAIL instead of
        // the larger PREVIEW — much less to download and, on WebDAV-family `core/preview`
        // endpoints, much cheaper for the server to generate. `original` and person thumbnails are
        // left untouched. A non-positive size (Target.SIZE_ORIGINAL) keeps the requested size.
        val effectiveSize = parsed.effectiveSize(maxOf(width, height))
        val acct = if (parsed.configId > 0L) "${parsed.configId}/" else ""
        val cacheKey = if (parsed.typeParam != null) {
            "${parsed.providerType.name}/$acct${parsed.typeParam}/${parsed.remoteId}"
        } else {
            "${parsed.providerType.name}/$acct${parsed.remoteId}/$effectiveSize"
        }
        return ModelLoader.LoadData(
            ObjectKey("v$CLOUD_GLIDE_SOURCE_VERSION/$cacheKey"),
            CloudProviderResolvingFetcher(registry, parsed, effectiveSize)
        )
    }

    override fun handles(model: Uri): Boolean = model.scheme == CloudMediaFetcher.SCHEME

    class Factory : ModelLoaderFactory<Uri, InputStream> {
        override fun build(multiFactory: MultiModelLoaderFactory): ModelLoader<Uri, InputStream> =
            CloudGlideModelLoader()

        override fun teardown() {}
    }
}

private const val CLOUD_PROVIDER_INIT_TIMEOUT_MILLIS = 35_000L
private const val CLOUD_GLIDE_SOURCE_VERSION = 2

private fun createCloudDataFetcher(
    provider: RemoteMediaProvider,
    parsed: CloudUri,
    effectiveSize: String
): DataFetcher<InputStream>? {
    val url = when (parsed.typeParam) {
        "person" -> (provider as? PeopleCapableProvider)?.getPersonThumbnailUrl(parsed.remoteId)
            ?: return null
        else -> when (effectiveSize) {
            "thumbnail" -> provider.getThumbnailUrl(parsed.remoteId, ThumbnailSize.THUMBNAIL, parsed.fileId)
            "preview" -> provider.getThumbnailUrl(parsed.remoteId, ThumbnailSize.PREVIEW, parsed.fileId)
            "original" -> provider.getOriginalUrl(parsed.remoteId)
            else -> provider.getThumbnailUrl(parsed.remoteId, ThumbnailSize.PREVIEW, parsed.fileId)
        }
    }
    if (url.isBlank()) {
        if (parsed.typeParam == null && effectiveSize != "original") {
            val size = if (effectiveSize == "thumbnail") ThumbnailSize.THUMBNAIL else ThumbnailSize.PREVIEW
            return CloudBinaryOrVideoFrameFetcher(provider, parsed.remoteId, size)
        }
        return null
    }
    val thumbSize = if (effectiveSize == "thumbnail") ThumbnailSize.THUMBNAIL else ThumbnailSize.PREVIEW
    return CloudOkHttpFetcher(
        url = url,
        authHeaders = provider.getAuthHeaders(),
        offlineKey = CloudMediaCache.keyFor(
            parsed.providerType,
            parsed.configId,
            parsed.remoteId,
            cloudCacheSizeFor(url, provider.getOriginalUrl(parsed.remoteId), effectiveSize),
            parsed.typeParam
        ),
        refreshAuthAndUrl = if (provider is CloudProvider) {
            {
                if (provider.refreshToken().isSuccess) {
                    val updatedUrl = when (parsed.typeParam) {
                        "person" -> (provider as? PeopleCapableProvider)?.getPersonThumbnailUrl(parsed.remoteId) ?: url
                        else -> when (effectiveSize) {
                            "thumbnail" -> provider.getThumbnailUrl(parsed.remoteId, ThumbnailSize.THUMBNAIL, parsed.fileId)
                            "preview" -> provider.getThumbnailUrl(parsed.remoteId, ThumbnailSize.PREVIEW, parsed.fileId)
                            "original" -> provider.getOriginalUrl(parsed.remoteId)
                            else -> provider.getThumbnailUrl(parsed.remoteId, ThumbnailSize.PREVIEW, parsed.fileId)
                        }
                    }.ifBlank { url }
                    updatedUrl to provider.getAuthHeaders()
                } else null
            }
        } else null,
        binaryFallback = if (parsed.typeParam == null && effectiveSize != "original") {
            {
                (provider as? CloudBinaryContentProvider)?.fetchThumbnailBytes(parsed.remoteId, thumbSize)
                    ?: provider.getVideoThumbnailBytes(parsed.remoteId, thumbSize)
            }
        } else null
    )
}

private class CloudProviderResolvingFetcher(
    private val registry: ProviderRegistry,
    private val parsed: CloudUri,
    private val effectiveSize: String
) : DataFetcher<InputStream> {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var delegate: DataFetcher<InputStream>? = null

    override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
        scope.launch {
            val provider = awaitInitializedRemoteProvider(
                registry,
                parsed.providerType,
                parsed.configId
            )
            if (provider == null) {
                printWarn(
                    "cloud.thumbnail",
                    "cloud provider did not initialize",
                    mapOf(
                        "provider" to parsed.providerType.name,
                        "configId" to parsed.configId.toString()
                    )
                )
                if (isActive) callback.onLoadFailed(
                    IllegalStateException("Cloud provider did not initialize for ${parsed.providerType}/${parsed.configId}")
                )
                return@launch
            }
            val fetcher = createCloudDataFetcher(provider, parsed, effectiveSize)
            if (fetcher == null) {
                if (isActive) callback.onLoadFailed(NoPreviewAvailableException(parsed.remoteId))
                return@launch
            }
            delegate = fetcher
            if (isActive) fetcher.loadData(priority, callback) else fetcher.cancel()
        }
    }

    override fun cleanup() {
        scope.cancel()
        delegate?.cleanup()
    }

    override fun cancel() {
        scope.cancel()
        delegate?.cancel()
    }

    override fun getDataClass(): Class<InputStream> = InputStream::class.java
    override fun getDataSource(): DataSource = DataSource.REMOTE
}

/**
 * Glide DataFetcher that uses the shared OkHttpClient from [CloudFetcherRegistryHolder],
 * inheriting its TLS configuration (insecure on debug/staging).
 */
internal class CloudOkHttpFetcher(
    private val url: String,
    private val authHeaders: Map<String, String>,
    private val offlineKey: String,
    private val logDebug: (String) -> Unit = CloudTrace::d,
    private val logWarning: (String) -> Unit = { CloudTrace.w(it) },
    private val refreshAuthAndUrl: (suspend () -> Pair<String, Map<String, String>>?)? = null,
    private val binaryFallback: (suspend () -> ByteArray?)? = null
) : DataFetcher<InputStream> {

    private var call: Call? = null
    private val fallbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
        enqueueRequest(url, authHeaders, allowAuthRetry = true, callback = callback)
    }

    private fun enqueueRequest(
        targetUrl: String,
        targetHeaders: Map<String, String>,
        allowAuthRetry: Boolean,
        callback: DataFetcher.DataCallback<in InputStream>
    ) {
        val client = CloudFetcherRegistryHolder.okHttpClient ?: OkHttpClient()
        val requestBuilder = Request.Builder().url(targetUrl)
        targetHeaders.forEach { (key, value) -> requestBuilder.addHeader(key, value) }
        requestBuilder.addHeader(CloudMediaCache.HEADER_KEY, offlineKey)

        call = client.newCall(requestBuilder.build())
        try {
            logDebug("Glide.fetch -> GET $targetUrl")
            val start = System.nanoTime()
            call!!.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!call.isCanceled()) {
                        printWarn(
                            "cloud.thumbnail",
                            "thumbnail fetch failed",
                            mapOf(
                                "url" to targetUrl,
                                "error" to (e.message ?: e.javaClass.simpleName)
                            )
                        )
                        tryFallbackOrFail(e, callback)
                    } else {
                        callback.onLoadFailed(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use {
                            if (!response.isSuccessful) {
                                logWarning("Glide.fetch -> HTTP ${response.code} for $targetUrl")
                                if (allowAuthRetry && (response.code == 401 || response.code == 403) && refreshAuthAndUrl != null) {
                                    fallbackScope.launch {
                                        val refreshed = runCatching { refreshAuthAndUrl.invoke() }.getOrNull()
                                        if (refreshed != null && isActive) {
                                            enqueueRequest(refreshed.first, refreshed.second, allowAuthRetry = false, callback = callback)
                                        } else if (isActive) {
                                            tryFallbackOrFail(Exception("HTTP ${response.code}: ${response.message}"), callback)
                                        }
                                    }
                                    return
                                }
                                tryFallbackOrFail(Exception("HTTP ${response.code}: ${response.message}"), callback)
                                return
                            }
                            val contentType = response.body.contentType()?.toString()
                                ?: response.header("Content-Type")
                            val bytes = response.body.bytes()
                            if (bytes.isEmpty()) {
                                tryFallbackOrFail(Exception("Empty response body (Content-Type=$contentType)"), callback)
                                return
                            }
                            if (isClearlyTruncatedJpeg(contentType, bytes)) {
                                tryFallbackOrFail(Exception("Truncated JPEG response"), callback)
                                return
                            }
                            logDebug("Glide.fetch <- ${CloudTrace.bytes(bytes.size.toLong())} ($contentType) in ${(System.nanoTime() - start) / 1_000_000}ms for $targetUrl")
                            if (resolveImageMimeType(contentType, bytes) == null) {
                                val snippet = String(bytes.copyOf(minOf(bytes.size, 180)))
                                    .replace('\n', ' ').replace('\r', ' ').trim()
                                printWarn(
                                    "cloud.fetch",
                                    "Non-image preview response: url=$targetUrl contentType=$contentType " +
                                        "bytes=${bytes.size} snippet=\"$snippet\""
                                )
                                tryFallbackOrFail(
                                    Exception("Server returned non-image content (Content-Type=$contentType)"),
                                    callback
                                )
                                return
                            }
                            callback.onDataReady(ByteArrayInputStream(bytes))
                        }
                    } catch (e: Exception) {
                        tryFallbackOrFail(e, callback)
                    }
                }
            })
        } catch (e: Exception) {
            tryFallbackOrFail(e, callback)
        }
    }

    private fun tryFallbackOrFail(error: Exception, callback: DataFetcher.DataCallback<in InputStream>) {
        val fb = binaryFallback
        if (fb == null) {
            callback.onLoadFailed(error)
            return
        }
        fallbackScope.launch {
            val bytes = runCatching { fb.invoke() }.getOrNull()
            if (!isActive) return@launch
            if (bytes != null && bytes.isNotEmpty()) {
                callback.onDataReady(ByteArrayInputStream(bytes))
            } else {
                callback.onLoadFailed(error)
            }
        }
    }

    override fun cleanup() { fallbackScope.cancel() }
    override fun cancel() {
        fallbackScope.cancel()
        call?.cancel()
    }
    override fun getDataClass(): Class<InputStream> = InputStream::class.java
    override fun getDataSource(): DataSource = DataSource.REMOTE
}

/**
 * Glide DataFetcher for providers serving encrypted/API-backed binary thumbnails (Google Drive
 * fallback, Dropbox `getThumbnailV2`, MEGA E2EE, Tele2Drive TDLib) as well as video poster frames.
 */
private class CloudBinaryOrVideoFrameFetcher(
    private val provider: RemoteMediaProvider,
    private val remoteId: String,
    private val size: ThumbnailSize
) : DataFetcher<InputStream> {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
        scope.launch {
            try {
                val binary = (provider as? CloudBinaryContentProvider)?.fetchThumbnailBytes(remoteId, size)
                if (!isActive) return@launch
                if (binary != null && binary.isNotEmpty()) {
                    callback.onDataReady(ByteArrayInputStream(binary))
                    return@launch
                }
                val bytes = provider.getVideoThumbnailBytes(remoteId, size)
                if (!isActive) return@launch
                if (bytes != null && bytes.isNotEmpty()) {
                    callback.onDataReady(ByteArrayInputStream(bytes))
                } else {
                    callback.onLoadFailed(NoPreviewAvailableException(remoteId))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isActive) callback.onLoadFailed(e)
            }
        }
    }

    override fun cleanup() {
        scope.cancel()
    }

    override fun cancel() {
        scope.cancel()
    }

    override fun getDataClass(): Class<InputStream> = InputStream::class.java
    override fun getDataSource(): DataSource = DataSource.REMOTE
}
