package com.dot.gallery.cloud.mega

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.system.Os
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import nz.mega.sdk.MegaAccountDetails
import nz.mega.sdk.MegaApiAndroid
import nz.mega.sdk.MegaApiJava
import nz.mega.sdk.MegaError
import nz.mega.sdk.MegaLoggerInterface
import nz.mega.sdk.MegaNode
import nz.mega.sdk.MegaRequest
import nz.mega.sdk.MegaRequestListenerInterface
import nz.mega.sdk.MegaTransfer
import nz.mega.sdk.MegaTransferListenerInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class MegaNodeSummary(
    val handle: Long,
    val parentHandle: Long,
    val name: String,
    val isFolder: Boolean,
    val isFile: Boolean,
    val sizeBytes: Long,
    val creationTimeSec: Long,
    val modificationTimeSec: Long,
    val width: Int,
    val height: Int,
    val durationSec: Int,
    val hasThumbnail: Boolean,
    val hasPreview: Boolean
)

data class MegaQuotaInfo(
    val usedBytes: Long,
    val totalBytes: Long
)

sealed interface MegaAuthResult {
    data class Success(
        val sessionToken: String,
        val email: String
    ) : MegaAuthResult

    data class TwoFactorRequired(
        val message: String
    ) : MegaAuthResult

    data class Error(
        val code: Int,
        val message: String
    ) : MegaAuthResult
}

class MegaEngine(
    private val context: Context,
    private val accountKey: String,
    private val appKey: String,
    private val userAgent: String = "Galaxy-Android"
) {
    private val cacheDir: File by lazy {
        File(context.filesDir, "mega_sdk_cache/${accountKey.ifBlank { "default" }}").apply {
            mkdirs()
        }
    }

    // Hold strong references to active JNI listeners until callbacks finish so ART cannot GC them mid-RPC
    private val activeListeners = ConcurrentHashMap.newKeySet<Any>()

    @Volatile
    private var api: MegaApiAndroid? = null

    fun ensureNativeLoaded(): Boolean = Companion.ensureNativeLoaded(context)

    @Synchronized
    private fun requireApi(): MegaApiAndroid {
        check(ensureNativeLoaded()) {
            "MEGA native library (libmega.so) is not packaged in this build."
        }
        return api ?: MegaApiAndroid(
            appKey.ifBlank { DEFAULT_PUBLIC_APP_KEY },
            userAgent,
            cacheDir.absolutePath + "/"
        ).also {
            ensureSdkLoggerRegistered()
            MegaApiJava.setLogLevel(MegaApiJava.LOG_LEVEL_WARNING)
            api = it
        }
    }

    suspend fun loginWithPassword(
        email: String,
        password: String,
        twoFactorPin: String? = null
    ): MegaAuthResult = withContext(Dispatchers.IO) {
        val mega = try {
            requireApi()
        } catch (t: Throwable) {
            return@withContext MegaAuthResult.Error(-1, t.message ?: "MEGA SDK unavailable")
        }

        val cleanEmail = email.trim()
        val loginError = withTimeoutOrNull(RPC_TIMEOUT_MS) {
            awaitRequestError { listener ->
                if (!twoFactorPin.isNullOrBlank()) {
                    mega.multiFactorAuthLogin(cleanEmail, password, twoFactorPin.trim(), listener)
                } else {
                    mega.login(cleanEmail, password, listener)
                }
            }
        } ?: return@withContext MegaAuthResult.Error(-3, "MEGA sign-in timed out. Check your internet connection.")

        if (loginError.code == MegaError.API_EMFAREQUIRED) {
            return@withContext MegaAuthResult.TwoFactorRequired(
                loginError.message.ifBlank { "Two-factor authentication code required" }
            )
        }
        if (loginError.code != MegaError.API_OK) {
            return@withContext MegaAuthResult.Error(loginError.code, humanReadableError(loginError.code, loginError.message))
        }

        val fetchError = withTimeoutOrNull(FETCH_NODES_TIMEOUT_MS) {
            awaitRequestError { listener ->
                mega.fetchNodes(listener)
            }
        } ?: return@withContext MegaAuthResult.Error(-3, "MEGA node sync timed out. Please try again.")

        if (fetchError.code != MegaError.API_OK) {
            return@withContext MegaAuthResult.Error(fetchError.code, humanReadableError(fetchError.code, fetchError.message))
        }

        val dumpedSession = mega.dumpSession()?.takeIf { it.isNotBlank() }
            ?: return@withContext MegaAuthResult.Error(-1, "MEGA SDK did not return a session key")
        val resolvedEmail = mega.getMyEmail()?.takeIf { it.isNotBlank() } ?: cleanEmail
        MegaAuthResult.Success(sessionToken = dumpedSession, email = resolvedEmail)
    }

    suspend fun loginWithSession(sessionToken: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val mega = requireApi()
            val loginError = withTimeoutOrNull(RPC_TIMEOUT_MS) {
                awaitRequestError { listener ->
                    mega.fastLogin(sessionToken, listener)
                }
            } ?: throw IllegalStateException("MEGA session login timed out. Check your network connection.")
            check(loginError.code == MegaError.API_OK) {
                humanReadableError(loginError.code, loginError.message)
            }
            val fetchError = withTimeoutOrNull(FETCH_NODES_TIMEOUT_MS) {
                awaitRequestError { listener ->
                    mega.fetchNodes(listener)
                }
            } ?: throw IllegalStateException("MEGA drive tree sync timed out.")
            check(fetchError.code == MegaError.API_OK) {
                humanReadableError(fetchError.code, fetchError.message)
            }
            if (mega.getRootNode() == null) {
                // Retry once if the SDK reported OK before root node materialized
                withTimeoutOrNull(FETCH_NODES_TIMEOUT_MS) {
                    awaitRequestError { listener -> mega.fetchNodes(listener) }
                }
            }
            mega.getMyEmail()?.takeIf { it.isNotBlank() } ?: "MEGA"
        }
    }

    suspend fun refreshNodes(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val mega = requireApi()
            val err = awaitRequestError { listener -> mega.fetchNodes(listener) }
            check(err.code == MegaError.API_OK) {
                "MEGA refresh failed (${err.code}): ${err.message}"
            }
        }
    }

    suspend fun getRootHandle(): Long = withContext(Dispatchers.IO) {
        requireApi().getRootNode()?.getHandle() ?: MegaApiJava.INVALID_HANDLE
    }

    suspend fun getExcludedSystemHandles(): Set<Long> = withContext(Dispatchers.IO) {
        val mega = runCatching { requireApi() }.getOrNull() ?: return@withContext emptySet()
        buildSet {
            mega.getRubbishNode()?.getHandle()?.takeIf { it != MegaApiJava.INVALID_HANDLE }?.let(::add)
            mega.getInboxNode()?.getHandle()?.takeIf { it != MegaApiJava.INVALID_HANDLE }?.let(::add)
        }
    }

    suspend fun listChildren(parentHandle: Long?): List<MegaNodeSummary> = withContext(Dispatchers.IO) {
        val mega = requireApi()
        val parent = if (parentHandle == null || parentHandle == MegaApiJava.INVALID_HANDLE) {
            mega.getRootNode()
        } else {
            mega.getNodeByHandle(parentHandle) ?: mega.getRootNode()
        } ?: return@withContext emptyList()

        val children = mega.getChildren(parent) ?: return@withContext emptyList()
        children.mapNotNull { it?.toSummary() }
    }

    suspend fun getNode(handle: Long): MegaNodeSummary? = withContext(Dispatchers.IO) {
        requireApi().getNodeByHandle(handle)?.toSummary()
    }

    suspend fun getQuota(): Result<MegaQuotaInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val mega = requireApi()
            val details = awaitRequestValue<MegaAccountDetails>(
                start = { listener -> mega.getSpecificAccountDetails(true, false, false, listener) },
                extract = { req -> req.getMegaAccountDetails() }
            )
            MegaQuotaInfo(
                usedBytes = details.getStorageUsed().coerceAtLeast(0L),
                totalBytes = details.getStorageMax().coerceAtLeast(0L)
            )
        }
    }

    suspend fun getEmail(): String? = withContext(Dispatchers.IO) {
        runCatching { requireApi().getMyEmail() }.getOrNull()
    }

    suspend fun fetchThumbnailBytes(
        nodeHandle: Long,
        preferPreview: Boolean = false
    ): ByteArray? = withContext(Dispatchers.IO) {
        val mega = runCatching { requireApi() }.getOrNull() ?: return@withContext null
        val node = mega.getNodeByHandle(nodeHandle) ?: return@withContext null
        val wantPreview = preferPreview && node.hasPreview()
        val wantThumb = node.hasThumbnail()

        val tmpDir = File(context.cacheDir, "mega_thumbs").apply { mkdirs() }
        val target = File(tmpDir, "m_${nodeHandle}_${if (wantPreview) "p" else "t"}.jpg")
        if (target.isFile && target.length() > 0L) {
            return@withContext runCatching { target.readBytes() }.getOrNull()
        }

        if (wantPreview || wantThumb) {
            val err = awaitRequestError { listener ->
                if (wantPreview) {
                    mega.getPreview(node, target.absolutePath, listener)
                } else {
                    mega.getThumbnail(node, target.absolutePath, listener)
                }
            }
            if (err.code == MegaError.API_OK && target.isFile && target.length() > 0L) {
                trimThumbCacheIfNeeded(tmpDir)
                return@withContext runCatching { target.readBytes() }.getOrNull()
            }
            target.delete()
        }

        // Fallback: if MEGA has no pre-generated thumbnail/preview attribute for an image
        // (common on web/CLI/rclone uploads), download & downsample up to 25 MB once and cache it.
        val name = node.getName().orEmpty()
        val sizeBytes = node.getSize().coerceAtLeast(0L)
        if (node.isFile() && sizeBytes in 1L..MAX_THUMB_FALLBACK_IMAGE_BYTES && isImageFilename(name)) {
            val rawTmp = File(tmpDir, "m_raw_${nodeHandle}.bin")
            try {
                if (downloadNodeToFile(nodeHandle, rawTmp).isSuccess && rawTmp.isFile && rawTmp.length() > 0L) {
                    val maxDim = if (preferPreview) 1080 else 480
                    val jpeg = decodeDownsampledJpeg(rawTmp, maxDim)
                    if (jpeg != null && jpeg.isNotEmpty()) {
                        runCatching { target.writeBytes(jpeg) }
                        trimThumbCacheIfNeeded(tmpDir)
                        return@withContext jpeg
                    }
                }
            } finally {
                rawTmp.delete()
            }
        }
        null
    }

    private fun isImageFilename(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "bmp", "gif")
    }

    private fun decodeDownsampledJpeg(file: File, maxDim: Int): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
        try {
            ByteArrayOutputStream().use { baos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                baos.toByteArray()
            }
        } finally {
            bmp.recycle()
        }
    }.getOrNull()

    private fun trimThumbCacheIfNeeded(dir: File) {
        runCatching {
            val files = dir.listFiles()?.toList() ?: return@runCatching
            var total = files.sumOf { it.length() }
            if (total <= 96L * 1024 * 1024) return@runCatching
            files.sortedBy { it.lastModified() }.forEach { f ->
                if (total <= 64L * 1024 * 1024) return@runCatching
                val len = f.length()
                if (f.delete()) total -= len
            }
        }
    }

    suspend fun downloadNodeToFile(
        nodeHandle: Long,
        destFile: File,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val mega = requireApi()
            val node = mega.getNodeByHandle(nodeHandle)
                ?: throw IllegalStateException("MEGA node $nodeHandle not found")
            destFile.parentFile?.mkdirs()
            if (destFile.exists()) destFile.delete()

            awaitTransfer(
                start = { listener ->
                    mega.startDownload(
                        node,
                        destFile.absolutePath,
                        null,
                        null,
                        false,
                        null,
                        MegaTransfer.COLLISION_CHECK_ASSUMEDIFFERENT,
                        MegaTransfer.COLLISION_RESOLUTION_OVERWRITE,
                        listener
                    )
                },
                onProgress = onProgress,
                onCancelTransfer = { transfer -> runCatching { mega.cancelTransfer(transfer) } }
            )
            check(destFile.isFile) { "MEGA download completed without creating output file" }
            destFile
        }
    }

    suspend fun uploadFileToFolder(
        localFile: File,
        parentHandle: Long?,
        remoteFileName: String,
        mtimeSec: Long = System.currentTimeMillis() / 1000L,
        isSourceTemporary: Boolean = false,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<MegaNodeSummary> = withContext(Dispatchers.IO) {
        runCatching {
            require(localFile.isFile) { "Upload source file does not exist: ${localFile.absolutePath}" }
            val mega = requireApi()
            val parent = if (parentHandle == null || parentHandle == MegaApiJava.INVALID_HANDLE) {
                mega.getRootNode()
            } else {
                mega.getNodeByHandle(parentHandle) ?: mega.getRootNode()
            } ?: throw IllegalStateException("MEGA target folder unavailable")

            val uploadedHandle = awaitTransfer(
                start = { listener ->
                    mega.startUpload(
                        localFile.absolutePath,
                        parent,
                        remoteFileName,
                        mtimeSec,
                        null,
                        isSourceTemporary,
                        false,
                        null,
                        listener
                    )
                },
                onProgress = onProgress,
                onCancelTransfer = { transfer -> runCatching { mega.cancelTransfer(transfer) } }
            )
            val node = if (uploadedHandle != MegaApiJava.INVALID_HANDLE) {
                mega.getNodeByHandle(uploadedHandle)
            } else null
            node?.toSummary()
                ?: MegaNodeSummary(
                    handle = uploadedHandle,
                    parentHandle = parent.getHandle(),
                    name = remoteFileName,
                    isFolder = false,
                    isFile = true,
                    sizeBytes = localFile.length(),
                    creationTimeSec = mtimeSec,
                    modificationTimeSec = mtimeSec,
                    width = 0,
                    height = 0,
                    durationSec = 0,
                    hasThumbnail = false,
                    hasPreview = false
                )
        }
    }

    suspend fun moveNode(nodeHandle: Long, destinationParentHandle: Long?): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val mega = requireApi()
                val node = mega.getNodeByHandle(nodeHandle)
                    ?: throw IllegalStateException("MEGA file not found")
                val destParent = if (destinationParentHandle == null || destinationParentHandle == MegaApiJava.INVALID_HANDLE) {
                    mega.getRootNode()
                } else {
                    mega.getNodeByHandle(destinationParentHandle) ?: mega.getRootNode()
                } ?: throw IllegalStateException("MEGA destination folder not found")
                val err = awaitRequestError { listener ->
                    mega.moveNode(node, destParent, listener)
                }
                check(err.code == MegaError.API_OK) {
                    "MEGA move failed (${err.code}): ${err.message}"
                }
            }
        }

    suspend fun deleteNode(nodeHandle: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val mega = requireApi()
            val node = mega.getNodeByHandle(nodeHandle)
                ?: throw IllegalStateException("MEGA file not found")
            val err = awaitRequestError { listener ->
                mega.remove(node, listener)
            }
            check(err.code == MegaError.API_OK) {
                "MEGA delete failed (${err.code}): ${err.message}"
            }
        }
    }

    suspend fun createFolder(name: String, parentHandle: Long?): Result<MegaNodeSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val mega = requireApi()
                val parent = if (parentHandle == null || parentHandle == MegaApiJava.INVALID_HANDLE) {
                    mega.getRootNode()
                } else {
                    mega.getNodeByHandle(parentHandle) ?: mega.getRootNode()
                } ?: throw IllegalStateException("MEGA parent folder not found")
                val createdHandle = awaitRequestValue<Long>(
                    start = { listener -> mega.createFolder(name, parent, listener) },
                    extract = { req -> req.getNodeHandle() }
                )
                mega.getNodeByHandle(createdHandle)?.toSummary()
                    ?: MegaNodeSummary(
                        handle = createdHandle,
                        parentHandle = parent.getHandle(),
                        name = name,
                        isFolder = true,
                        isFile = false,
                        sizeBytes = 0L,
                        creationTimeSec = System.currentTimeMillis() / 1000L,
                        modificationTimeSec = System.currentTimeMillis() / 1000L,
                        width = 0,
                        height = 0,
                        durationSec = 0,
                        hasThumbnail = false,
                        hasPreview = false
                    )
            }
        }

    /** Releases local SDK handle/cache WITHOUT revoking the remote session on MEGA servers. */
    suspend fun releaseLocalInstance() = withContext(Dispatchers.IO) {
        api = null
        activeListeners.clear()
        runCatching { cacheDir.deleteRecursively() }
    }

    suspend fun logoutAndWipe() = withContext(Dispatchers.IO) {
        runCatching {
            val mega = api
            if (mega != null && ensureNativeLoaded()) {
                withTimeoutOrNull(10_000L) {
                    awaitRequestError { listener -> mega.logout(listener) }
                }
            }
        }
        api = null
        activeListeners.clear()
        runCatching { cacheDir.deleteRecursively() }
    }

    private data class RequestStatus(val code: Int, val message: String)

    private suspend fun awaitRequestError(
        start: (MegaRequestListenerInterface) -> Unit
    ): RequestStatus = suspendCancellableCoroutine { cont ->
        val listener = object : MegaRequestListenerInterface {
            override fun onRequestStart(api: MegaApiJava, request: MegaRequest) {}
            override fun onRequestUpdate(api: MegaApiJava, request: MegaRequest) {}
            override fun onRequestTemporaryError(api: MegaApiJava, request: MegaRequest, e: MegaError) {}
            override fun onRequestFinish(api: MegaApiJava, request: MegaRequest, e: MegaError) {
                activeListeners.remove(this)
                if (cont.isActive) {
                    cont.resume(RequestStatus(e.getErrorCode(), e.getErrorString().orEmpty()))
                }
            }
        }
        activeListeners.add(listener)
        cont.invokeOnCancellation { activeListeners.remove(listener) }
        try {
            start(listener)
        } catch (t: Throwable) {
            activeListeners.remove(listener)
            if (cont.isActive) {
                cont.resume(RequestStatus(-1, t.message ?: "MEGA request failed"))
            }
        }
    }

    private suspend fun <T> awaitRequestValue(
        start: (MegaRequestListenerInterface) -> Unit,
        extract: (MegaRequest) -> T?
    ): T = suspendCancellableCoroutine { cont ->
        val listener = object : MegaRequestListenerInterface {
            override fun onRequestStart(api: MegaApiJava, request: MegaRequest) {}
            override fun onRequestUpdate(api: MegaApiJava, request: MegaRequest) {}
            override fun onRequestTemporaryError(api: MegaApiJava, request: MegaRequest, e: MegaError) {}
            override fun onRequestFinish(api: MegaApiJava, request: MegaRequest, e: MegaError) {
                activeListeners.remove(this)
                if (!cont.isActive) return
                if (e.getErrorCode() != MegaError.API_OK) {
                    cont.resumeWithException(
                        IllegalStateException(humanReadableError(e.getErrorCode(), e.getErrorString()))
                    )
                    return
                }
                val value = extract(request)
                if (value == null) {
                    cont.resumeWithException(IllegalStateException("MEGA request returned null payload"))
                } else {
                    cont.resume(value)
                }
            }
        }
        activeListeners.add(listener)
        cont.invokeOnCancellation { activeListeners.remove(listener) }
        try {
            start(listener)
        } catch (t: Throwable) {
            activeListeners.remove(listener)
            if (cont.isActive) cont.resumeWithException(t)
        }
    }

    private suspend fun awaitTransfer(
        start: (MegaTransferListenerInterface) -> Unit,
        onProgress: (Long, Long) -> Unit,
        onCancelTransfer: (MegaTransfer) -> Unit
    ): Long = suspendCancellableCoroutine { cont ->
        val latestTransfer = arrayOfNulls<MegaTransfer>(1)
        val listener = object : MegaTransferListenerInterface {
            override fun onTransferStart(api: MegaApiJava, transfer: MegaTransfer) {
                latestTransfer[0] = transfer
                onProgress(0L, transfer.getTotalBytes().coerceAtLeast(0L))
            }

            override fun onTransferUpdate(api: MegaApiJava, transfer: MegaTransfer) {
                latestTransfer[0] = transfer
                onProgress(
                    transfer.getTransferredBytes().coerceAtLeast(0L),
                    transfer.getTotalBytes().coerceAtLeast(0L)
                )
            }

            override fun onTransferTemporaryError(api: MegaApiJava, transfer: MegaTransfer, e: MegaError) {}

            override fun onTransferData(api: MegaApiJava, transfer: MegaTransfer, buffer: ByteArray): Boolean = false

            override fun onFolderTransferUpdate(
                api: MegaApiJava,
                transfer: MegaTransfer,
                stage: Int,
                folderCount: Long,
                createdFolderCount: Long,
                fileCount: Long,
                currentFolder: String?,
                currentFileLeafName: String?
            ) {}

            override fun onTransferFinish(api: MegaApiJava, transfer: MegaTransfer, e: MegaError) {
                activeListeners.remove(this)
                if (!cont.isActive) return
                if (e.getErrorCode() == MegaError.API_OK) {
                    cont.resume(transfer.getNodeHandle())
                } else {
                    cont.resumeWithException(
                        IllegalStateException("MEGA transfer failed (${e.getErrorCode()}): ${e.getErrorString()}")
                    )
                }
            }
        }
        activeListeners.add(listener)
        cont.invokeOnCancellation {
            activeListeners.remove(listener)
            latestTransfer[0]?.let(onCancelTransfer)
        }
        try {
            start(listener)
        } catch (t: Throwable) {
            activeListeners.remove(listener)
            if (cont.isActive) cont.resumeWithException(t)
        }
    }

    private fun MegaNode.toSummary(): MegaNodeSummary = MegaNodeSummary(
        handle = getHandle(),
        parentHandle = getParentHandle(),
        name = getName().orEmpty(),
        isFolder = isFolder(),
        isFile = isFile(),
        sizeBytes = getSize().coerceAtLeast(0L),
        creationTimeSec = getCreationTime(),
        modificationTimeSec = getModificationTime(),
        width = getWidth().coerceAtLeast(0),
        height = getHeight().coerceAtLeast(0),
        durationSec = getDuration().coerceAtLeast(0),
        hasThumbnail = hasThumbnail(),
        hasPreview = hasPreview()
    )

    companion object {
        // Default SDK public example key from official meganz/sdk ExampleApp (overridable via BuildConfig)
        private const val DEFAULT_PUBLIC_APP_KEY = "l4cmkI7B"
        private const val RPC_TIMEOUT_MS = 45_000L
        private const val FETCH_NODES_TIMEOUT_MS = 90_000L
        private const val MAX_THUMB_FALLBACK_IMAGE_BYTES = 25L * 1024 * 1024
        private val loadAttempted = AtomicBoolean(false)
        private val loggerRegistered = AtomicBoolean(false)
        private val recentSdkWarnings: MutableList<String> = Collections.synchronizedList(ArrayList())
        private val sdkLogger = object : MegaLoggerInterface {
            override fun log(time: String, logLevel: Int, source: String, message: String) {
                if (logLevel <= MegaApiJava.LOG_LEVEL_WARNING && message.isNotBlank()) {
                    val sanitized = message.replace(Regex("[\\w._%+-]+@[\\w.-]+\\.[A-Za-z]{2,}"), "<email>")
                    synchronized(recentSdkWarnings) {
                        if (recentSdkWarnings.size >= 12) recentSdkWarnings.removeAt(0)
                        recentSdkWarnings.add("${source}: $sanitized")
                    }
                }
            }
        }
        @Volatile
        private var nativeAvailable = false

        private fun ensureSdkLoggerRegistered() {
            if (loggerRegistered.compareAndSet(false, true)) {
                runCatching { MegaApiJava.addLoggerObject(sdkLogger) }
            }
        }

        private fun lastDiagnosticHint(): String? = synchronized(recentSdkWarnings) {
            recentSdkWarnings.lastOrNull()?.take(160)
        }

        private fun humanReadableError(code: Int, raw: String?): String = when (code) {
            MegaError.API_ENOENT, MegaError.API_EACCESS -> "Incorrect MEGA email or password."
            MegaError.API_EBLOCKED -> "This MEGA account is temporarily blocked or suspended."
            MegaError.API_EEXPIRED, MegaError.API_ESID -> "MEGA session expired. Please sign in again."
            MegaError.API_EMFAREQUIRED -> "Two-factor authentication code required."
            MegaError.API_ERATELIMIT -> "Too many login attempts. Please wait a few minutes and try again."
            MegaError.API_EAGAIN, -5 -> {
                val hint = lastDiagnosticHint()
                if (hint != null) "Network error communicating with MEGA servers ($hint)."
                else "Network error communicating with MEGA servers. Check your connection."
            }
            else -> raw?.takeIf { it.isNotBlank() } ?: "MEGA error ($code)"
        }

        private fun configureAndroidSslEnv(context: Context? = null) {
            val certDirs = listOf("/apex/com.android.conscrypt/cacerts", "/system/etc/security/cacerts")
            certDirs.firstOrNull { File(it).isDirectory }?.let { dir ->
                runCatching { Os.setenv("SSL_CERT_DIR", dir, false) }
            }
            if (context != null) {
                runCatching {
                    val pemFile = File(context.filesDir, "mega_cacert.pem")
                    if (!pemFile.isFile || pemFile.length() < 1024L) {
                        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                        tmf.init(null as KeyStore?)
                        val x509 = tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
                        val certs = x509?.acceptedIssuers.orEmpty()
                        if (certs.isNotEmpty()) {
                            val enc = Base64.getMimeEncoder(64, byteArrayOf('\n'.code.toByte()))
                            val sb = StringBuilder(certs.size * 1200)
                            for (cert: X509Certificate in certs) {
                                sb.append("-----BEGIN CERTIFICATE-----\n")
                                sb.append(enc.encodeToString(cert.encoded))
                                sb.append("\n-----END CERTIFICATE-----\n")
                            }
                            pemFile.writeText(sb.toString())
                        }
                    }
                    if (pemFile.isFile && pemFile.length() > 0L) {
                        Os.setenv("SSL_CERT_FILE", pemFile.absolutePath, false)
                    }
                }
            }
        }

        fun ensureNativeLoaded(context: Context? = null): Boolean {
            if (nativeAvailable) return true
            if (loadAttempted.compareAndSet(false, true)) {
                configureAndroidSslEnv(context)
                nativeAvailable = try {
                    System.loadLibrary("mega")
                    true
                } catch (_: UnsatisfiedLinkError) {
                    false
                }
            }
            return nativeAvailable
        }
    }
}
