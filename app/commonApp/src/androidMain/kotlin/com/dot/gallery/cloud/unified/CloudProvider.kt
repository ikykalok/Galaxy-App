package com.dot.gallery.cloud.unified

import com.dot.gallery.cloud.core.ProviderType
import com.dot.gallery.cloud.core.ThumbnailSize
import java.io.File
import java.io.InputStream
import java.util.Locale

data class CloudMediaItem(
    val remoteId: String,
    val providerType: ProviderType,
    val configId: Long,
    val name: String,
    val path: String,
    val parentId: String? = null,
    val mimeType: String,
    val isVideo: Boolean,
    val sizeBytes: Long = 0L,
    val createdAtMillis: Long = 0L,
    val modifiedAtMillis: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMillis: Long? = null,
    val thumbnailUrl: String = "",
    val originalUrl: String = "",
    val canDeleteRemote: Boolean = true,
    val canMoveRemote: Boolean = true,
    val canUpload: Boolean = true,
    val canEditWriteBack: Boolean = true
)

data class CloudFolderItem(
    val folderId: String,
    val name: String,
    val path: String,
    val parentId: String? = null
)

data class CloudPageResult<T>(
    val items: List<T>,
    val nextPageToken: String? = null,
    val hasMore: Boolean = nextPageToken != null
)

data class CloudAccountDetails(
    val email: String = "",
    val displayName: String = "",
    val usedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val isReadOnly: Boolean = false
)

/**
 * Unified contract implemented by cloud media providers (Google Photos, Google Drive,
 * Dropbox, MEGA, and adapters over existing WebDAV/Immich/SMB/NFS backends).
 */
interface CloudProvider {
    val providerType: ProviderType
    val configId: Long

    val supportsFolders: Boolean get() = true
    val supportsUpload: Boolean get() = true
    val supportsDelete: Boolean get() = true
    val supportsMove: Boolean get() = true
    val supportsEditSaveBack: Boolean get() = true

    suspend fun authenticate(): Result<CloudAccountDetails>
    suspend fun refreshToken(): Result<Unit>
    suspend fun listMedia(
        folderId: String? = null,
        pageToken: String? = null,
        pageSize: Int = 60
    ): Result<CloudPageResult<CloudMediaItem>>

    suspend fun listFolders(
        parentFolderId: String? = null,
        pageToken: String? = null
    ): Result<CloudPageResult<CloudFolderItem>>

    suspend fun getThumbnailUrl(remoteId: String): String
    suspend fun downloadStream(
        remoteId: String,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<InputStream>

    suspend fun uploadStream(
        folderId: String?,
        fileName: String,
        mimeType: String,
        totalBytes: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (bytesWritten: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<CloudMediaItem>

    suspend fun uploadFile(
        folderId: String?,
        file: File,
        fileName: String,
        mimeType: String,
        onProgress: (bytesWritten: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<CloudMediaItem> = uploadStream(
        folderId = folderId,
        fileName = fileName,
        mimeType = mimeType,
        totalBytes = file.length(),
        inputStreamProvider = { file.inputStream().buffered() },
        onProgress = onProgress
    )

    suspend fun moveFile(remoteId: String, destinationFolderId: String): Result<Unit>
    suspend fun deleteFile(remoteId: String): Result<Unit>
    suspend fun getAccountInfo(): Result<CloudAccountDetails>
    suspend fun signOutAndRevoke(): Result<Unit>

    suspend fun createFolder(parentFolderId: String?, name: String): Result<CloudFolderItem> =
        Result.failure(UnsupportedOperationException("Folder creation not supported by $providerType"))
}

/**
 * Optional hook for providers whose thumbnails or originals cannot be retrieved via plain
 * HTTP GET with headers (e.g. Dropbox POST `get_thumbnail_v2`, MEGA E2EE SDK decryption).
 * Checked directly by `CloudMediaFetcher`, `CloudImageSource`, and `CloudMediaDownloader`.
 */
interface CloudBinaryContentProvider {
    suspend fun fetchThumbnailBytes(
        remoteId: String,
        size: ThumbnailSize = ThumbnailSize.PREVIEW
    ): ByteArray? = null

    suspend fun downloadOriginalToFile(remoteId: String, target: File): Boolean = false

    suspend fun openOriginalStream(remoteId: String): InputStream? = null
}

/**
 * Strict media-only gate shared across Google Drive, Google Photos, Dropbox, and MEGA.
 * Ensures non-media files (PDFs, documents, ZIPs, APKs, spreadsheets) are never surfaced
 * inside Galaxy's cloud gallery views.
 */
object CloudMediaFilter {
    private val imageExtensions = setOf(
        "jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "gif",
        "bmp", "tiff", "tif", "jxl", "jp2", "j2k", "dng", "raw",
        "cr2", "cr3", "nef", "arw", "orf", "rw2", "srw", "raf", "pef"
    )
    private val videoExtensions = setOf(
        "mp4", "mov", "mkv", "webm", "avi", "3gp", "3g2", "m4v",
        "mts", "m2ts", "ts", "wmv", "flv"
    )

    fun extensionOf(fileName: String): String =
        fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun inferMimeType(fileName: String, declaredMime: String? = null): String? {
        val normalized = declaredMime?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalized.startsWith("image/") || normalized.startsWith("video/")) {
            return normalized
        }
        val ext = extensionOf(fileName)
        return when {
            ext in setOf("jpg", "jpeg") -> "image/jpeg"
            ext == "png" -> "image/png"
            ext == "webp" -> "image/webp"
            ext == "heic" -> "image/heic"
            ext == "heif" -> "image/heif"
            ext == "avif" -> "image/avif"
            ext == "gif" -> "image/gif"
            ext == "jxl" -> "image/jxl"
            ext in setOf("tif", "tiff") -> "image/tiff"
            ext in imageExtensions -> "image/jpeg"
            ext in setOf("mp4", "m4v") -> "video/mp4"
            ext == "mov" -> "video/quicktime"
            ext == "mkv" -> "video/x-matroska"
            ext == "webm" -> "video/webm"
            ext in videoExtensions -> "video/mp4"
            else -> null
        }
    }

    fun isMediaFile(fileName: String, mimeType: String? = null): Boolean {
        val normalized = mimeType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalized.startsWith("image/") || normalized.startsWith("video/")) return true
        if (normalized.isNotBlank() &&
            normalized != "application/octet-stream" &&
            !normalized.startsWith("binary/")
        ) {
            return false
        }
        val ext = extensionOf(fileName)
        return ext in imageExtensions || ext in videoExtensions
    }

    fun isVideoFile(fileName: String, mimeType: String? = null): Boolean {
        val normalized = mimeType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalized.startsWith("video/")) return true
        if (normalized.startsWith("image/")) return false
        return extensionOf(fileName) in videoExtensions
    }
}
