@file:Suppress("unused", "UNUSED_PARAMETER")

package nz.mega.sdk

import android.os.Handler
import android.os.Looper
import java.util.ArrayList

interface MegaRequestListenerInterface {
    fun onRequestStart(api: MegaApiJava, request: MegaRequest)
    fun onRequestUpdate(api: MegaApiJava, request: MegaRequest)
    fun onRequestFinish(api: MegaApiJava, request: MegaRequest, e: MegaError)
    fun onRequestTemporaryError(api: MegaApiJava, request: MegaRequest, e: MegaError)
}

interface MegaTransferListenerInterface {
    fun onTransferStart(api: MegaApiJava, transfer: MegaTransfer)
    fun onTransferFinish(api: MegaApiJava, transfer: MegaTransfer, e: MegaError)
    fun onTransferUpdate(api: MegaApiJava, transfer: MegaTransfer)
    fun onTransferTemporaryError(api: MegaApiJava, transfer: MegaTransfer, e: MegaError)
    fun onTransferData(api: MegaApiJava, transfer: MegaTransfer, buffer: ByteArray): Boolean
    fun onFolderTransferUpdate(
        api: MegaApiJava,
        transfer: MegaTransfer,
        stage: Int,
        folderCount: Long,
        createdFolderCount: Long,
        fileCount: Long,
        currentFolder: String?,
        currentFileLeafName: String?
    )
}

interface MegaLoggerInterface {
    fun log(time: String, logLevel: Int, source: String, message: String)
}

open class MegaError {
    open fun getErrorCode(): Int = API_EINTERNAL
    open fun getErrorString(): String? = "MEGA native SDK stub"

    companion object {
        const val API_OK = 0
        const val API_EINTERNAL = -1
        const val API_EARGS = -2
        const val API_EAGAIN = -3
        const val API_ERATELIMIT = -4
        const val API_EEXPIRED = -8
        const val API_ENOENT = -9
        const val API_EACCESS = -11
        const val API_ESID = -15
        const val API_EBLOCKED = -16
        const val API_EMFAREQUIRED = -26
    }
}

open class MegaAccountDetails {
    open fun getStorageMax(): Long = 0L
    open fun getStorageUsed(): Long = 0L
    open fun getProLevel(): Int = 0
}

open class MegaCancelToken

open class MegaNode {
    open fun getName(): String? = null
    open fun getHandle(): Long = -1L
    open fun getParentHandle(): Long = -1L
    open fun getSize(): Long = 0L
    open fun getCreationTime(): Long = 0L
    open fun getModificationTime(): Long = 0L
    open fun isFile(): Boolean = false
    open fun isFolder(): Boolean = false
    open fun hasThumbnail(): Boolean = false
    open fun hasPreview(): Boolean = false
    open fun getWidth(): Int = 0
    open fun getHeight(): Int = 0
    open fun getDuration(): Int = 0
}

open class MegaRequest {
    open fun getType(): Int = 0
    open fun getNodeHandle(): Long = -1L
    open fun getMegaAccountDetails(): MegaAccountDetails? = null
    open fun getTotalBytes(): Long = 0L
    open fun getTransferredBytes(): Long = 0L

    companion object {
        const val TYPE_CREATE_FOLDER = 1
        const val TYPE_MOVE = 2
        const val TYPE_LOGIN = 3
        const val TYPE_FETCH_NODES = 4
        const val TYPE_ACCOUNT_DETAILS = 10
    }
}

open class MegaTransfer {
    open fun getType(): Int = TYPE_DOWNLOAD
    open fun getTotalBytes(): Long = 0L
    open fun getTransferredBytes(): Long = 0L
    open fun getFileName(): String? = null
    open fun getNodeHandle(): Long = -1L

    companion object {
        const val TYPE_DOWNLOAD = 0
        const val TYPE_UPLOAD = 1
        const val COLLISION_CHECK_ASSUMEDIFFERENT = 5
        const val COLLISION_RESOLUTION_OVERWRITE = 1
    }
}

open class MegaApiJava(
    appKey: String?,
    userAgent: String?,
    path: String?
) {
    private fun failRequest(listener: MegaRequestListenerInterface?) {
        listener?.onRequestFinish(this, MegaRequest(), MegaError())
    }

    private fun failTransfer(listener: MegaTransferListenerInterface?) {
        listener?.onTransferFinish(this, MegaTransfer(), MegaError())
    }

    open fun login(email: String?, password: String?, listener: MegaRequestListenerInterface?) = failRequest(listener)
    open fun multiFactorAuthLogin(email: String?, password: String?, pin: String?, listener: MegaRequestListenerInterface?) = failRequest(listener)
    open fun fastLogin(session: String?, listener: MegaRequestListenerInterface?) = failRequest(listener)
    open fun dumpSession(): String? = null
    open fun fetchNodes(listener: MegaRequestListenerInterface?) = failRequest(listener)
    open fun getRootNode(): MegaNode? = null
    open fun getChildren(parent: MegaNode?): ArrayList<MegaNode>? = ArrayList()
    open fun getNodeByHandle(h: Long): MegaNode? = null
    open fun getMyEmail(): String? = null
    open fun getSpecificAccountDetails(storage: Boolean, transfer: Boolean, pro: Boolean, listener: MegaRequestListenerInterface?) = failRequest(listener)
    open fun getThumbnail(node: MegaNode?, dstFilePath: String?, listener: MegaRequestListenerInterface?) = failRequest(listener)
    open fun getPreview(node: MegaNode?, dstFilePath: String?, listener: MegaRequestListenerInterface?) = failRequest(listener)
    open fun startDownload(
        node: MegaNode?,
        localPath: String?,
        fileName: String?,
        appData: String?,
        startFirst: Boolean,
        cancelToken: MegaCancelToken?,
        collisionCheck: Int,
        collisionResolution: Int,
        listener: MegaTransferListenerInterface?
    ) = failTransfer(listener)

    open fun startUpload(
        localPath: String?,
        parent: MegaNode?,
        fileName: String?,
        mtime: Long,
        appData: String?,
        isSourceTemporary: Boolean,
        startFirst: Boolean,
        cancelToken: MegaCancelToken?,
        listener: MegaTransferListenerInterface?
    ) = failTransfer(listener)

    open fun moveNode(node: MegaNode?, newParent: MegaNode?, listener: MegaRequestListenerInterface?) = failRequest(listener)
    open fun remove(node: MegaNode?, listener: MegaRequestListenerInterface?) = failRequest(listener)
    open fun createFolder(name: String?, parent: MegaNode?, listener: MegaRequestListenerInterface?) = failRequest(listener)
    open fun logout(listener: MegaRequestListenerInterface?) = failRequest(listener)
    open fun cancelTransfer(transfer: MegaTransfer?) {}

    companion object {
        const val INVALID_HANDLE: Long = -1L
        const val LOG_LEVEL_ERROR = 1
        const val LOG_LEVEL_WARNING = 2

        @JvmStatic
        fun setLogLevel(logLevel: Int) {}

        @JvmStatic
        fun addLoggerObject(logger: MegaLoggerInterface?) {}
    }
}

class MegaApiAndroid(
    appKey: String?,
    userAgent: String?,
    path: String?
) : MegaApiJava(appKey, userAgent, path) {
    private val handler = Handler(Looper.getMainLooper())
    fun postCallback(runnable: Runnable) {
        handler.post(runnable)
    }
}
