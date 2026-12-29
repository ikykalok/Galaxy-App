package com.dot.gallery.cloud.unified

import android.content.Context
import com.dot.gallery.cloud.core.ProviderRegistry
import com.dot.gallery.core.injection.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

enum class CloudTransferMode {
    COPY,
    MOVE
}

enum class CloudTransferStatus {
    QUEUED,
    DOWNLOADING,
    UPLOADING,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class CloudTransferProgress(
    val id: String,
    val itemName: String,
    val mode: CloudTransferMode,
    val sourceConfigId: Long,
    val destinationConfigId: Long,
    val destinationFolderId: String?,
    val status: CloudTransferStatus,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val errorMessage: String? = null
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Coordinates streaming cross-cloud COPY and MOVE transfers between any connected
 * [CloudProvider] accounts (Google Drive, Google Photos, Dropbox, MEGA, and WebDAV/NAS/Immich).
 *
 * Guarantees integrity before destructive MOVE deletion: source files are only deleted after
 * the destination upload completes and passes non-empty / size verification.
 */
@Singleton
class CrossCloudTransferManager @Inject constructor(
    private val context: Context,
    private val providerRegistry: ProviderRegistry
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _transfers = MutableStateFlow<List<CloudTransferProgress>>(emptyList())
    val transfers: StateFlow<List<CloudTransferProgress>> = _transfers.asStateFlow()

    fun enqueueTransfer(
        items: List<CloudMediaItem>,
        sourceProvider: CloudProvider,
        destinationProvider: CloudProvider,
        destinationFolderId: String?,
        mode: CloudTransferMode
    ): List<String> {
        if (mode == CloudTransferMode.MOVE && !sourceProvider.supportsDelete) {
            val blockedId = UUID.randomUUID().toString()
            updateProgress(
                CloudTransferProgress(
                    id = blockedId,
                    itemName = items.firstOrNull()?.name ?: "Transfer",
                    mode = mode,
                    sourceConfigId = sourceProvider.configId,
                    destinationConfigId = destinationProvider.configId,
                    destinationFolderId = destinationFolderId,
                    status = CloudTransferStatus.FAILED,
                    errorMessage = "${sourceProvider.providerType.displayName} is read-only and does not allow moving (deleting source) files. Use Copy instead."
                )
            )
            return listOf(blockedId)
        }
        if (!destinationProvider.supportsUpload) {
            val blockedId = UUID.randomUUID().toString()
            updateProgress(
                CloudTransferProgress(
                    id = blockedId,
                    itemName = items.firstOrNull()?.name ?: "Transfer",
                    mode = mode,
                    sourceConfigId = sourceProvider.configId,
                    destinationConfigId = destinationProvider.configId,
                    destinationFolderId = destinationFolderId,
                    status = CloudTransferStatus.FAILED,
                    errorMessage = "${destinationProvider.providerType.displayName} does not support uploads."
                )
            )
            return listOf(blockedId)
        }

        val ids = mutableListOf<String>()
        for (item in items) {
            val transferId = UUID.randomUUID().toString()
            ids.add(transferId)
            updateProgress(
                CloudTransferProgress(
                    id = transferId,
                    itemName = item.name,
                    mode = mode,
                    sourceConfigId = sourceProvider.configId,
                    destinationConfigId = destinationProvider.configId,
                    destinationFolderId = destinationFolderId,
                    status = CloudTransferStatus.QUEUED,
                    totalBytes = item.sizeBytes
                )
            )
            val job = scope.launch {
                runSingleTransfer(
                    transferId = transferId,
                    item = item,
                    source = sourceProvider,
                    destination = destinationProvider,
                    destinationFolderId = destinationFolderId,
                    mode = mode
                )
            }
            activeJobs[transferId] = job
        }
        return ids
    }

    fun resolveCloudProvider(configId: Long): CloudProvider? {
        val registered = providerRegistry.getByConfigId(configId)
        if (registered is CloudProvider) return registered
        return null
    }

    fun cancelTransfer(transferId: String) {
        activeJobs.remove(transferId)?.cancel()
        _transfers.value = _transfers.value.map {
            if (it.id == transferId && it.status !in setOf(CloudTransferStatus.COMPLETED, CloudTransferStatus.FAILED)) {
                it.copy(status = CloudTransferStatus.CANCELLED)
            } else it
        }
    }

    fun dismissTransfer(transferId: String) {
        _transfers.value = _transfers.value.filterNot { it.id == transferId }
    }

    private suspend fun runSingleTransfer(
        transferId: String,
        item: CloudMediaItem,
        source: CloudProvider,
        destination: CloudProvider,
        destinationFolderId: String?,
        mode: CloudTransferMode
    ) {
        val tempDir = File(context.cacheDir, "cross_cloud_xfer").apply { mkdirs() }
        val stagedFile = File.createTempFile("xfer_${transferId.take(8)}_", "_${item.name}", tempDir)
        var lastTickTime = System.currentTimeMillis()
        var lastTickBytes = 0L

        fun reportSpeedAndProgress(status: CloudTransferStatus, done: Long, total: Long) {
            val now = System.currentTimeMillis()
            val dt = (now - lastTickTime).coerceAtLeast(1L)
            val speed = if (dt >= 250L) {
                val rate = ((done - lastTickBytes).coerceAtLeast(0L) * 1000L) / dt
                lastTickTime = now
                lastTickBytes = done
                rate
            } else {
                _transfers.value.firstOrNull { it.id == transferId }?.speedBytesPerSec ?: 0L
            }
            updateProgress(
                CloudTransferProgress(
                    id = transferId,
                    itemName = item.name,
                    mode = mode,
                    sourceConfigId = source.configId,
                    destinationConfigId = destination.configId,
                    destinationFolderId = destinationFolderId,
                    status = status,
                    bytesTransferred = done,
                    totalBytes = total.coerceAtLeast(item.sizeBytes),
                    speedBytesPerSec = speed
                )
            )
        }

        try {
            // Stage in chunked 256 KB stream so both direct & E2EE/resumable destinations have exact Content-Length
            reportSpeedAndProgress(CloudTransferStatus.DOWNLOADING, 0L, item.sizeBytes)
            val inputStream = source.downloadStream(item.remoteId) { read, total ->
                reportSpeedAndProgress(CloudTransferStatus.DOWNLOADING, read, total)
            }.getOrThrow()

            var downloadedBytes = 0L
            inputStream.use { input ->
                stagedFile.outputStream().buffered().use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        downloadedBytes += n
                        reportSpeedAndProgress(
                            CloudTransferStatus.DOWNLOADING,
                            downloadedBytes,
                            item.sizeBytes.coerceAtLeast(downloadedBytes)
                        )
                    }
                }
            }

            check(stagedFile.isFile && stagedFile.length() > 0L) {
                "Downloaded file is empty; aborting upload."
            }
            val actualSize = stagedFile.length()
            if (item.sizeBytes > 0L && actualSize != item.sizeBytes) {
                throw IllegalStateException(
                    "Incomplete download ($actualSize of ${item.sizeBytes} bytes); transfer aborted."
                )
            }

            // Reset speed meter for upload phase
            lastTickTime = System.currentTimeMillis()
            lastTickBytes = 0L
            reportSpeedAndProgress(CloudTransferStatus.UPLOADING, 0L, actualSize)

            val uploaded = destination.uploadFile(
                folderId = destinationFolderId,
                file = stagedFile,
                fileName = item.name,
                mimeType = item.mimeType,
                onProgress = { written, total ->
                    reportSpeedAndProgress(
                        CloudTransferStatus.UPLOADING,
                        written,
                        total.coerceAtLeast(actualSize)
                    )
                }
            ).getOrThrow()

            // Verify destination integrity before optional MOVE delete
            updateProgress(
                _transfers.value.firstOrNull { it.id == transferId }?.copy(
                    status = CloudTransferStatus.VERIFYING,
                    bytesTransferred = actualSize,
                    totalBytes = actualSize
                ) ?: return
            )
            check(uploaded.remoteId.isNotBlank()) {
                "Destination did not return uploaded item ID; source kept intact."
            }
            if (uploaded.sizeBytes > 0L && uploaded.sizeBytes != actualSize) {
                throw IllegalStateException(
                    "Destination size mismatch (${uploaded.sizeBytes} vs $actualSize bytes); source kept intact."
                )
            }

            if (mode == CloudTransferMode.MOVE) {
                source.deleteFile(item.remoteId).getOrThrow()
            }

            updateProgress(
                CloudTransferProgress(
                    id = transferId,
                    itemName = item.name,
                    mode = mode,
                    sourceConfigId = source.configId,
                    destinationConfigId = destination.configId,
                    destinationFolderId = destinationFolderId,
                    status = CloudTransferStatus.COMPLETED,
                    bytesTransferred = actualSize,
                    totalBytes = actualSize
                )
            )
        } catch (ce: CancellationException) {
            updateProgress(
                _transfers.value.firstOrNull { it.id == transferId }?.copy(
                    status = CloudTransferStatus.CANCELLED
                ) ?: return
            )
            throw ce
        } catch (e: Exception) {
            updateProgress(
                CloudTransferProgress(
                    id = transferId,
                    itemName = item.name,
                    mode = mode,
                    sourceConfigId = source.configId,
                    destinationConfigId = destination.configId,
                    destinationFolderId = destinationFolderId,
                    status = CloudTransferStatus.FAILED,
                    errorMessage = e.message ?: "Transfer failed"
                )
            )
        } finally {
            activeJobs.remove(transferId)
            stagedFile.delete()
        }
    }

    private fun updateProgress(item: CloudTransferProgress) {
        val current = _transfers.value.toMutableList()
        val idx = current.indexOfFirst { it.id == item.id }
        if (idx >= 0) current[idx] = item else current.add(0, item)
        _transfers.value = current.take(30)
    }
}
