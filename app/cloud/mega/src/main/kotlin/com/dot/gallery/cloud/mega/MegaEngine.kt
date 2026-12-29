package com.dot.gallery.cloud.mega

import android.content.Context
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import nz.mega.sdk.MegaAccountDetails
import nz.mega.sdk.MegaApiAndroid
import nz.mega.sdk.MegaApiJava
import nz.mega.sdk.MegaError
import nz.mega.sdk.MegaNode
import nz.mega.sdk.MegaRequest
import nz.mega.sdk.MegaRequestListenerInterface
import nz.mega.sdk.MegaTransfer
import nz.mega.sdk.MegaTransferListenerInterface
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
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

    @Volatile
    private var api: MegaApiAndroid? = null

    fun ensureNativeLoaded(): Boolean = Companion.ensureNativeLoaded()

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
            MegaApiJava.setLogLevel(MegaApiJava.LOG_LEVEL_ERROR)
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

        val loginError = awaitRequestError { listener ->
            if (!twoFactorPin.isNullOrBlank()) {
                mega.multiFactorAuthLogin(email.trim(), password, twoFactorPin.trim(), listener)
            } else {
                mega.login(email.trim(), password, listener)
            }
        }

        if (loginError.code == MegaError.API_EMFAREQUIRED) {
            return@withContext MegaAuthResult.TwoFactorRequired(
                loginError.message.ifBlank { "Two-factor authentication code required" }
            )
        }
        if (loginError.code != MegaError.API_OK) {
            return@withContext MegaAuthResult.Error(loginError.code, loginError.message)
        }

        val fetchError = awaitRequestError { listener ->
            mega.fetchNodes(listener)
        }
        if (fetchError.code != MegaError.API_OK) {
            return@withContext MegaAuthResult.Error(fetchError.code, fetchError.message)
        }

        val dumpedSession = mega.dumpSession()?.takeIf { it.isNotBlank() }
            ?: return@withContext MegaAuthResult.Error(-1, "MEGA SDK did not return a session key")
        val resolvedEmail = mega.getMyEmail()?.takeIf { it.isNotBlank() } ?: email.trim()
        MegaAuthResult.Success(sessionToken = dumpedSession, email = resolvedEmail)
    }

    suspend fun loginWithSession(sessionToken: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val mega = requireApi()
            val loginError = awaitRequestError { listener ->
                mega.fastLogin(sessionToken, listener)
            }
            check(loginError.code == MegaError.API_OK) {
                "MEGA session resume failed (${loginError.code}): ${loginError.message}"
            }
            val fetchError = awaitRequestError { listener ->
                mega.fetchNodes(listener)
            }
            check(fetchError.code == MegaError.API_OK) {
                "MEGA node sync failed (${fetchError.code}): ${fetchError.message}"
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
        if (!wantPreview && !wantThumb) return@withContext null

        val tmpDir = File(context.cacheDir, "mega_thumbs").apply { mkdirs() }
        val target = File(tmpDir, "m_${nodeHandle}_${if (wantPreview) "p" else "t"}.jpg")
        if (target.exists()) target.delete()

        val err = awaitRequestError { listener ->
            if (wantPreview) {
                mega.getPreview(node, target.absolutePath, listener)
            } else {
                mega.getThumbnail(node, target.absolutePath, listener)
            }
        }
        try {
            if (err.code == MegaError.API_OK && target.isFile && target.length() > 0L) {
                target.readBytes()
            } else {
                null
            }
        } finally {
            target.delete()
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

    suspend fun logoutAndWipe() = withContext(Dispatchers.IO) {
        runCatching {
            val mega = api
            if (mega != null && ensureNativeLoaded()) {
                awaitRequestError { listener -> mega.logout(listener) }
            }
        }
        api = null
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
                if (cont.isActive) {
                    cont.resume(RequestStatus(e.getErrorCode(), e.getErrorString().orEmpty()))
                }
            }
        }
        start(listener)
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
                if (!cont.isActive) return
                if (e.getErrorCode() != MegaError.API_OK) {
                    cont.resumeWithException(
                        IllegalStateException("MEGA error ${e.getErrorCode()}: ${e.getErrorString()}")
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
        start(listener)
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
        cont.invokeOnCancellation {
            latestTransfer[0]?.let(onCancelTransfer)
        }
        start(listener)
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
        private val loadAttempted = AtomicBoolean(false)
        @Volatile
        private var nativeAvailable = false

        fun ensureNativeLoaded(): Boolean {
            if (nativeAvailable) return true
            if (loadAttempted.compareAndSet(false, true)) {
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
