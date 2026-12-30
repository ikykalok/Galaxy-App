package com.dot.gallery.cloud.tele2drive

import android.content.Context
import android.os.Build
import com.dot.gallery.BuildConfig
import com.dot.gallery.cloud.unified.CloudMediaFilter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

sealed interface Tele2DriveAuthStage {
    data object Uninitialized : Tele2DriveAuthStage
    data object WaitParameters : Tele2DriveAuthStage
    data object WaitPhoneOrQr : Tele2DriveAuthStage
    data class WaitQrConfirmation(val qrLink: String) : Tele2DriveAuthStage
    data object WaitOtpCode : Tele2DriveAuthStage
    data class WaitPassword(val hint: String) : Tele2DriveAuthStage
    data object Ready : Tele2DriveAuthStage
    data object LoggingOut : Tele2DriveAuthStage
    data object Closed : Tele2DriveAuthStage
    data class Error(val message: String) : Tele2DriveAuthStage
}

data class Tele2DriveUserInfo(
    val userId: Long,
    val displayName: String,
    val username: String,
    val phoneNumber: String
)

/**
 * Isolated native Android TDLib client engine for `Tele2Drive`.
 * Handles encrypted local DB initialization, QR Code + Phone/OTP + 2FA login, private
 * `"Tele2Drive"` channel management, pinned `teledisco-indice.json` sync, FLOOD_WAIT
 * backoff, document upload/download, and media/thumbnail extraction.
 */
class Tele2DriveClient(
    private val context: Context,
    private val storageDirKey: String,
    private val apiId: Int,
    private val apiHash: String,
    private val dbEncryptionKey: ByteArray
) {
    private val floodWait = Tele2DriveFloodWaitGate()

    private val _authStage = MutableStateFlow<Tele2DriveAuthStage>(Tele2DriveAuthStage.Uninitialized)
    val authStage: StateFlow<Tele2DriveAuthStage> = _authStage.asStateFlow()

    private val fileUpdates = MutableSharedFlow<TdApi.File>(extraBufferCapacity = 128)
    private val pendingSendMessages = ConcurrentHashMap<Long, CompletableDeferred<TdApi.Message>>()
    private val pendingFiles = ConcurrentHashMap<Int, CompletableDeferred<TdApi.File>>()
    private val cachedMessages = ConcurrentHashMap<String, TdApi.Message>()

    @Volatile
    private var client: Client? = null

    @Volatile
    private var closed = false

    @Volatile
    private var rawAuthState: TdApi.AuthorizationState? = null

    private val authStateLock = Any()
    private val paramsSentForCurrentClient = AtomicBoolean(false)

    private val tdlibDir: File by lazy {
        File(context.filesDir, "tele2drive_tdlib/${storageDirKey.ifBlank { "default" }}").apply { mkdirs() }
    }

    @Synchronized
    fun start() {
        if (client != null && !closed) return
        closed = false
        rawAuthState = null
        paramsSentForCurrentClient.set(false)
        runCatching {
            Client.execute(TdApi.SetLogVerbosityLevel(1))
        }
        val created = Client.create(
            { obj -> handleUpdate(obj) },
            { /* update exception */ },
            { /* default exception */ }
        )
        client = created
        // TDLib automatically emits UpdateAuthorizationState right after Client.create().
        // Only query GetAuthorizationState if no initial state has arrived synchronously.
        if (rawAuthState == null) {
            runCatching {
                created.send(TdApi.GetAuthorizationState()) { obj ->
                    if (obj is TdApi.AuthorizationState) {
                        applyAuthorizationState(obj)
                    }
                }
            }
        }
    }

    private fun handleUpdate(obj: TdApi.Object) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> applyAuthorizationState(obj.authorizationState)
            is TdApi.UpdateFile -> {
                val file = obj.file
                fileUpdates.tryEmit(file)
                val wait = pendingFiles[file.id]
                if (wait != null && !wait.isCompleted) {
                    val local = file.local
                    if (local != null && local.isDownloadingCompleted && local.path.isNotBlank()) {
                        wait.complete(file)
                    }
                }
            }
            is TdApi.UpdateMessageSendSucceeded -> {
                pendingSendMessages.remove(obj.oldMessageId)?.complete(obj.message)
            }
            is TdApi.UpdateMessageSendFailed -> {
                pendingSendMessages.remove(obj.oldMessageId)?.completeExceptionally(
                    IllegalStateException("Telegram message send failed (${obj.error.code}): ${obj.error.message}")
                )
            }
        }
    }

    private fun applyAuthorizationState(state: TdApi.AuthorizationState) {
        synchronized(authStateLock) {
            rawAuthState = state
            when (state) {
                is TdApi.AuthorizationStateWaitTdlibParameters -> {
                    _authStage.value = Tele2DriveAuthStage.WaitParameters
                    sendTdlibParametersLocked()
                }
                is TdApi.AuthorizationStateWaitPhoneNumber -> {
                    _authStage.value = Tele2DriveAuthStage.WaitPhoneOrQr
                }
                is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> {
                    _authStage.value = Tele2DriveAuthStage.WaitQrConfirmation(state.link)
                }
                is TdApi.AuthorizationStateWaitCode -> {
                    _authStage.value = Tele2DriveAuthStage.WaitOtpCode
                }
                is TdApi.AuthorizationStateWaitPassword -> {
                    _authStage.value = Tele2DriveAuthStage.WaitPassword(state.passwordHint.orEmpty())
                }
                is TdApi.AuthorizationStateReady -> {
                    _authStage.value = Tele2DriveAuthStage.Ready
                }
                is TdApi.AuthorizationStateLoggingOut -> {
                    _authStage.value = Tele2DriveAuthStage.LoggingOut
                }
                is TdApi.AuthorizationStateClosing,
                is TdApi.AuthorizationStateClosed -> {
                    paramsSentForCurrentClient.set(false)
                    _authStage.value = Tele2DriveAuthStage.Closed
                }
            }
        }
    }

    private fun sendTdlibParametersLocked() {
        val c = client ?: return
        if (rawAuthState !is TdApi.AuthorizationStateWaitTdlibParameters) return
        if (!paramsSentForCurrentClient.compareAndSet(false, true)) return
        val dbDir = File(tdlibDir, "db").apply { mkdirs() }.absolutePath
        val filesDir = File(tdlibDir, "files").apply { mkdirs() }.absolutePath
        val params = TdApi.SetTdlibParameters(
            false,
            dbDir,
            filesDir,
            dbEncryptionKey,
            true,
            true,
            true,
            false,
            apiId,
            apiHash,
            "en",
            Build.MODEL ?: "Android",
            "Android ${Build.VERSION.RELEASE ?: "14"}",
            BuildConfig.VERSION_NAME.ifBlank { "1.0.12" }
        )
        c.send(params) { res ->
            if (res is TdApi.Error) {
                val msg = res.message.orEmpty()
                if (res.code == 400 && msg.contains("Unexpected setTdlibParameters", ignoreCase = true)) {
                    // Benign race: TDLib had already advanced past WaitTdlibParameters; resync cleanly.
                    runCatching {
                        c.send(TdApi.GetAuthorizationState()) { obj ->
                            if (obj is TdApi.AuthorizationState) {
                                applyAuthorizationState(obj)
                            }
                        }
                    }
                } else {
                    paramsSentForCurrentClient.set(false)
                    _authStage.value = Tele2DriveAuthStage.Error("Telegram rejected API credentials (${res.code}): $msg")
                }
            }
        }
    }

    suspend fun awaitAuthReadyOrInput(timeoutMs: Long = 30_000L): Tele2DriveAuthStage =
        withContext(Dispatchers.IO) {
            start()
            val cur = _authStage.value
            if (cur is Tele2DriveAuthStage.Ready ||
                cur is Tele2DriveAuthStage.WaitPhoneOrQr ||
                cur is Tele2DriveAuthStage.WaitQrConfirmation ||
                cur is Tele2DriveAuthStage.WaitOtpCode ||
                cur is Tele2DriveAuthStage.WaitPassword
            ) {
                return@withContext cur
            }
            try {
                withTimeout(timeoutMs) {
                    _authStage.first {
                        it is Tele2DriveAuthStage.Ready ||
                            it is Tele2DriveAuthStage.WaitPhoneOrQr ||
                            it is Tele2DriveAuthStage.WaitQrConfirmation ||
                            it is Tele2DriveAuthStage.WaitOtpCode ||
                            it is Tele2DriveAuthStage.WaitPassword ||
                            it is Tele2DriveAuthStage.Error
                    }
                }
            } catch (_: TimeoutCancellationException) {
                Tele2DriveAuthStage.Error("Timed out initializing Telegram client.")
            }
        }

    suspend fun requestQrCode(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            start()
            val readyOrInput = awaitAuthReadyOrInput()
            when (readyOrInput) {
                is Tele2DriveAuthStage.Error -> throw IllegalStateException(readyOrInput.message)
                is Tele2DriveAuthStage.Ready -> return@runCatching ""
                is Tele2DriveAuthStage.WaitPassword -> return@runCatching ""
                else -> Unit
            }
            sendVoid(TdApi.RequestQrCodeAuthentication(longArrayOf()))
            val stage = withTimeout(20_000L) {
                _authStage.first {
                    it is Tele2DriveAuthStage.WaitQrConfirmation ||
                        it is Tele2DriveAuthStage.Ready ||
                        it is Tele2DriveAuthStage.WaitPassword ||
                        it is Tele2DriveAuthStage.Error
                }
            }
            when (stage) {
                is Tele2DriveAuthStage.WaitQrConfirmation -> stage.qrLink
                is Tele2DriveAuthStage.Error -> throw IllegalStateException(stage.message)
                else -> ""
            }
        }
    }

    suspend fun sendPhoneNumber(phone: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = normalizePhone(phone)
            start()
            awaitAuthReadyOrInput()
            val settings = TdApi.PhoneNumberAuthenticationSettings(
                false, false, false, false, false, null, null
            )
            sendVoid(TdApi.SetAuthenticationPhoneNumber(normalized, settings))
        }
    }

    suspend fun submitOtpCode(code: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            sendVoid(TdApi.CheckAuthenticationCode(code.trim()))
        }
    }

    suspend fun submitPassword(password: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            sendVoid(TdApi.CheckAuthenticationPassword(password))
        }
    }

    suspend fun getMe(): Result<Tele2DriveUserInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val user = sendTyped<TdApi.User>("GetMe", TdApi.GetMe())
            val fullName = listOf(user.firstName, user.lastName)
                .filter { !it.isNullOrBlank() }
                .joinToString(" ")
                .ifBlank { "Telegram User" }
            val username = user.usernames?.editableUsername
                ?: user.usernames?.activeUsernames?.firstOrNull()
                ?: ""
            Tele2DriveUserInfo(
                userId = user.id,
                displayName = fullName,
                username = username,
                phoneNumber = user.phoneNumber.orEmpty()
            )
        }
    }

    suspend fun ensureDriveChannel(savedChatId: Long): Pair<Long, Boolean> = withContext(Dispatchers.IO) {
        if (savedChatId != 0L) {
            val ok = runCatching {
                val chat = sendTyped<TdApi.Chat>("GetChat", TdApi.GetChat(savedChatId))
                chat.id == savedChatId
            }.getOrDefault(false)
            if (ok) return@withContext savedChatId to false
        }

        // Load chats cleanly and look for existing private "Tele2Drive" creator broadcast channel
        runCatching { sendVoid(TdApi.LoadChats(TdApi.ChatListMain(), 200)) }
        val chats = runCatching {
            sendTyped<TdApi.Chats>("GetChats", TdApi.GetChats(TdApi.ChatListMain(), 200))
        }.getOrNull()

        if (chats != null) {
            for (cid in chats.chatIds) {
                val chat = runCatching { sendTyped<TdApi.Chat>("GetChat", TdApi.GetChat(cid)) }.getOrNull() ?: continue
                val sgType = chat.type as? TdApi.ChatTypeSupergroup ?: continue
                if (!sgType.isChannel) continue
                if (chat.title.equals(CHANNEL_TITLE, ignoreCase = false)) {
                    val sg = runCatching { sendTyped<TdApi.Supergroup>("GetSupergroup", TdApi.GetSupergroup(sgType.supergroupId)) }.getOrNull()
                    if (sg?.status is TdApi.ChatMemberStatusCreator) {
                        return@withContext chat.id to false
                    }
                }
            }
        }

        val created = sendTyped<TdApi.Chat>(
            "CreateNewSupergroupChat",
            TdApi.CreateNewSupergroupChat(
                CHANNEL_TITLE,
                false,
                true,
                "Tele2Drive storage. Do not delete the messages here. $CHANNEL_MARK",
                null,
                0,
                false
            )
        )
        created.id to true
    }

    suspend fun createFolderChannel(title: String): Tele2DriveChatRef = withContext(Dispatchers.IO) {
        val clean = title.trim().take(128).ifBlank { "Folder" }
        val chat = sendTyped<TdApi.Chat>(
            "CreateNewSupergroupChat",
            TdApi.CreateNewSupergroupChat(
                clean,
                false,
                true,
                "Tele2Drive folder. Whatever you send here shows up in Galaxy. $FOLDER_MARK",
                null,
                0,
                false
            )
        )
        val sgId = (chat.type as? TdApi.ChatTypeSupergroup)?.supergroupId ?: chatIdToSupergroupId(chat.id)
        Tele2DriveChatRef(type = "channel", id = sgId.toString(), hash = "0")
    }

    suspend fun renameChannel(ref: Tele2DriveChatRef, newTitle: String) = withContext(Dispatchers.IO) {
        val chatId = resolveChatId(ref, 0L)
        if (chatId != 0L) {
            runCatching {
                sendVoid(TdApi.SetChatTitle(chatId, newTitle.trim().take(128)))
            }
        }
    }

    suspend fun listCreatorPrivateChannels(excludeChatId: Long): List<Pair<Tele2DriveChatRef, String>> =
        withContext(Dispatchers.IO) {
            runCatching { sendVoid(TdApi.LoadChats(TdApi.ChatListMain(), 250)) }
            val chats = runCatching {
                sendTyped<TdApi.Chats>("GetChats", TdApi.GetChats(TdApi.ChatListMain(), 250))
            }.getOrNull() ?: return@withContext emptyList()

            val out = mutableListOf<Pair<Tele2DriveChatRef, String>>()
            for (cid in chats.chatIds) {
                if (cid == excludeChatId) continue
                val chat = runCatching { sendTyped<TdApi.Chat>("GetChat", TdApi.GetChat(cid)) }.getOrNull() ?: continue
                val sgType = chat.type as? TdApi.ChatTypeSupergroup ?: continue
                if (!sgType.isChannel) continue
                val sg = runCatching {
                    sendTyped<TdApi.Supergroup>("GetSupergroup", TdApi.GetSupergroup(sgType.supergroupId))
                }.getOrNull() ?: continue
                val isPublic = !(sg.usernames?.editableUsername.isNullOrBlank()) ||
                    (sg.usernames?.activeUsernames?.isNotEmpty() == true)
                if (!isPublic && sg.status is TdApi.ChatMemberStatusCreator) {
                    out.add(
                        Tele2DriveChatRef(type = "channel", id = sg.id.toString(), hash = "0") to
                            chat.title.ifBlank { "Channel" }
                    )
                }
            }
            out
        }

    suspend fun findLatestIndex(driveChatId: Long, knownRemoteMsgId: Long): Pair<Long, Tele2DriveIndexDocument>? =
        withContext(Dispatchers.IO) {
            var best: TdApi.Message? = null
            fun scan(messages: Array<TdApi.Message>?) {
                for (m in messages.orEmpty()) {
                    val doc = (m.content as? TdApi.MessageDocument)?.document ?: continue
                    if (doc.fileName == INDEX_FILE_NAME) {
                        val normalizedId = toPortableMsgId(m.id)
                        val curBestId = best?.let { toPortableMsgId(it.id) } ?: -1L
                        if (normalizedId > curBestId) best = m
                    }
                }
            }

            // 1. Check pinned message first (fast & authoritative)
            runCatching {
                val pinned = sendTyped<TdApi.Message>("GetChatPinnedMessage", TdApi.GetChatPinnedMessage(driveChatId))
                scan(arrayOf(pinned))
            }

            // 2. Check recent channel history (handles recent edits before search index updates)
            runCatching {
                val hist = sendTyped<TdApi.Messages>(
                    "GetChatHistory",
                    TdApi.GetChatHistory(driveChatId, 0L, 0, 30, false)
                )
                scan(hist.messages)
            }

            // 3. Fallback search
            if (best == null) {
                runCatching {
                    val found = sendTyped<TdApi.FoundChatMessages>(
                        "SearchChatMessages",
                        TdApi.SearchChatMessages(
                            driveChatId,
                            null,
                            INDEX_FILE_NAME,
                            null,
                            0L,
                            0,
                            20,
                            TdApi.SearchMessagesFilterDocument()
                        )
                    )
                    scan(found.messages)
                }
            }

            val winner = best ?: return@withContext null
            val portableId = toPortableMsgId(winner.id)
            if (knownRemoteMsgId > 0L && portableId <= knownRemoteMsgId) {
                return@withContext null
            }
            val file = (winner.content as TdApi.MessageDocument).document.document
            val localFile = downloadFile(file, priority = 32).getOrThrow()
            val doc = Tele2DriveIndexStore.json.decodeFromString<Tele2DriveIndexDocument>(localFile.readText())
            portableId to doc
        }

    suspend fun uploadIndexDocument(driveChatId: Long, document: Tele2DriveIndexDocument): Long =
        withContext(Dispatchers.IO) {
            val tmpDir = File(context.cacheDir, "t2d_index").apply { mkdirs() }
            val indexTemp = File(tmpDir, INDEX_FILE_NAME)
            indexTemp.writeText(Tele2DriveIndexStore.json.encodeToString(Tele2DriveIndexDocument.serializer(), document))
            try {
                val sent = sendDocumentFile(
                    chatId = driveChatId,
                    localFile = indexTemp,
                    caption = "$CHANNEL_MARK index rev ${document.rev}"
                )
                runCatching {
                    sendVoid(TdApi.PinChatMessage(driveChatId, sent.id, true, false))
                }
                toPortableMsgId(sent.id)
            } finally {
                indexTemp.delete()
            }
        }

    suspend fun sendDocumentFile(
        chatId: Long,
        localFile: File,
        caption: String = "",
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): TdApi.Message = withContext(Dispatchers.IO) {
        val total = localFile.length().coerceAtLeast(1L)
        onProgress(0L, total)
        val inputMsg = TdApi.InputMessageDocument(
            TdApi.InputDocument(TdApi.InputFileLocal(localFile.absolutePath), null, true),
            TdApi.FormattedText(caption.take(1000), emptyArray())
        )
        val opts = TdApi.MessageSendOptions(null, true, true, false, false, 0L, false, null, 0L, 0, false)
        val sentPending = sendTyped<TdApi.Message>(
            "SendMessage",
            TdApi.SendMessage(chatId, null, null, opts, null, inputMsg)
        )
        if (sentPending.sendingState !is TdApi.MessageSendingStatePending) {
            onProgress(total, total)
            return@withContext sentPending
        }
        val deferred = CompletableDeferred<TdApi.Message>()
        pendingSendMessages[sentPending.id] = deferred
        try {
            val finalMsg = withTimeout(UPLOAD_TIMEOUT_MS) { deferred.await() }
            onProgress(total, total)
            finalMsg
        } finally {
            pendingSendMessages.remove(sentPending.id)
        }
    }

    suspend fun resolveMessage(
        driveChatId: Long,
        part: Tele2DrivePart,
        myUserId: Long
    ): TdApi.Message? = withContext(Dispatchers.IO) {
        val chatId = resolveChatId(part.chat, driveChatId, myUserId)
        val ck = "$chatId:${part.msgId}"
        cachedMessages[ck]?.let { return@withContext it }

        val candidates = if (part.msgId in 1L until 1_048_576L) {
            listOf(part.msgId shl 20, part.msgId)
        } else {
            listOf(part.msgId, part.msgId shl 20)
        }
        for (candidate in candidates) {
            val msg = runCatching {
                sendTyped<TdApi.Message>("GetMessage", TdApi.GetMessage(chatId, candidate))
            }.getOrNull()
            if (msg != null) {
                cachedMessages[ck] = msg
                return@withContext msg
            }
        }
        null
    }

    fun extractFileFromMessage(msg: TdApi.Message, preferredThumbType: String? = null): TdApi.File? {
        return when (val c = msg.content) {
            is TdApi.MessageDocument -> c.document.document
            is TdApi.MessageVideo -> c.video.video
            is TdApi.MessagePhoto -> {
                val sizes = c.photo.sizes
                val best = sizes.firstOrNull { !preferredThumbType.isNullOrBlank() && it.type == preferredThumbType }
                    ?: sizes.maxByOrNull { it.width.toLong() * it.height.toLong() }
                best?.photo
            }
            else -> null
        }
    }

    fun extractThumbnailFromMessage(msg: TdApi.Message): TdApi.File? {
        return when (val c = msg.content) {
            is TdApi.MessageDocument -> c.document.thumbnail?.file
            is TdApi.MessageVideo -> c.video.thumbnail?.file
            is TdApi.MessagePhoto -> {
                val sizes = c.photo.sizes
                sizes.firstOrNull { it.type == "m" || it.type == "x" }?.photo
                    ?: sizes.minByOrNull { it.width.coerceAtLeast(1) }?.photo
            }
            else -> null
        }
    }

    suspend fun downloadFile(
        file: TdApi.File,
        priority: Int = 16,
        offset: Long = 0L,
        limit: Long = 0L,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = file.local
            if (limit == 0L && offset == 0L && local != null && local.isDownloadingCompleted && local.path.isNotBlank()) {
                val existing = File(local.path)
                if (existing.isFile && existing.length() > 0L) {
                    onProgress(existing.length(), existing.length())
                    return@runCatching existing
                }
            }
            val deferred = CompletableDeferred<TdApi.File>()
            pendingFiles[file.id] = deferred
            try {
                val initial = sendTyped<TdApi.File>(
                    "DownloadFile",
                    TdApi.DownloadFile(file.id, priority.coerceIn(1, 32), offset, limit, false)
                )
                if (limit > 0L) {
                    // Prefix / range download: wait until downloadedPrefixSize covers limit or file completes
                    val done = withTimeout(DOWNLOAD_TIMEOUT_MS) {
                        var cur = initial
                        while (!(cur.local?.isDownloadingCompleted == true) &&
                            (cur.local?.downloadedPrefixSize ?: 0L) < limit
                        ) {
                            cur = fileUpdates.first { it.id == file.id }
                            onProgress(cur.local?.downloadedPrefixSize ?: 0L, limit)
                        }
                        cur
                    }
                    return@runCatching File(done.local.path)
                }

                if (initial.local?.isDownloadingCompleted == true && !initial.local.path.isNullOrBlank()) {
                    val f = File(initial.local.path)
                    onProgress(f.length(), f.length())
                    return@runCatching f
                }

                val finished = withTimeout(DOWNLOAD_TIMEOUT_MS) {
                    deferred.await()
                }
                val path = finished.local?.path.orEmpty()
                val out = File(path)
                check(out.isFile) { "Downloaded Telegram file missing at $path" }
                onProgress(out.length(), out.length())
                out
            } finally {
                pendingFiles.remove(file.id)
            }
        }
    }

    suspend fun deleteMessages(chatId: Long, portableMsgIds: List<Long>) = withContext(Dispatchers.IO) {
        if (chatId == 0L || portableMsgIds.isEmpty()) return@withContext
        val tdIds = portableMsgIds.flatMap { id ->
            if (id in 1L until 1_048_576L) listOf(id shl 20) else listOf(id)
        }.distinct().toLongArray()
        if (tdIds.isNotEmpty()) {
            sendVoid(TdApi.DeleteMessages(chatId, tdIds, true))
        }
    }

    /** Scans Saved Messages + user chats/channels for existing images & videos without duplicating storage. */
    suspend fun scanMediaInChat(chatId: Long, ref: Tele2DriveChatRef, minMsgId: Long): List<ScannedTelegramMedia> =
        withContext(Dispatchers.IO) {
            val out = mutableListOf<ScannedTelegramMedia>()
            val seen = HashSet<Long>()
            for (filter in listOf(TdApi.SearchMessagesFilterPhotoAndVideo(), TdApi.SearchMessagesFilterDocument())) {
                var fromId = 0L
                var pages = 0
                while (pages < 10) {
                    val found = runCatching {
                        sendTyped<TdApi.FoundChatMessages>(
                            "SearchChatMessages",
                            TdApi.SearchChatMessages(chatId, null, "", null, fromId, 0, 100, filter)
                        )
                    }.getOrNull() ?: break
                    val msgs = found.messages
                    if (msgs.isEmpty()) break
                    for (m in msgs) {
                        val portableId = toPortableMsgId(m.id)
                        if (portableId <= minMsgId || !seen.add(portableId)) continue
                        val info = extractMediaMeta(m, ref) ?: continue
                        out.add(info)
                    }
                    fromId = found.nextFromMessageId
                    if (fromId == 0L) break
                    pages++
                }
            }
            out
        }

    data class ScannedTelegramMedia(
        val portableMsgId: Long,
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val isVideo: Boolean,
        val dateSec: Long,
        val ref: Tele2DriveChatRef,
        val thumbType: String? = null
    )

    private fun extractMediaMeta(m: TdApi.Message, ref: Tele2DriveChatRef): ScannedTelegramMedia? {
        return when (val c = m.content) {
            is TdApi.MessagePhoto -> {
                val best = c.photo.sizes.maxByOrNull { it.width.toLong() * it.height.toLong() } ?: return null
                ScannedTelegramMedia(
                    portableMsgId = toPortableMsgId(m.id),
                    fileName = "photo_${m.date}_${toPortableMsgId(m.id)}.jpg",
                    mimeType = "image/jpeg",
                    sizeBytes = best.photo.expectedSize.coerceAtLeast(best.photo.size),
                    isVideo = false,
                    dateSec = m.date.toLong(),
                    ref = ref,
                    thumbType = best.type
                )
            }
            is TdApi.MessageVideo -> {
                val name = c.video.fileName?.ifBlank { null } ?: "video_${m.date}_${toPortableMsgId(m.id)}.mp4"
                val mime = c.video.mimeType?.ifBlank { null } ?: "video/mp4"
                ScannedTelegramMedia(
                    portableMsgId = toPortableMsgId(m.id),
                    fileName = name,
                    mimeType = mime,
                    sizeBytes = c.video.video.expectedSize.coerceAtLeast(c.video.video.size),
                    isVideo = true,
                    dateSec = m.date.toLong(),
                    ref = ref
                )
            }
            is TdApi.MessageDocument -> {
                val doc = c.document
                val name = doc.fileName.orEmpty().ifBlank { "media_${toPortableMsgId(m.id)}" }
                if (!CloudMediaFilter.isMediaFile(name, doc.mimeType)) return null
                val mime = CloudMediaFilter.inferMimeType(name, doc.mimeType) ?: return null
                ScannedTelegramMedia(
                    portableMsgId = toPortableMsgId(m.id),
                    fileName = name,
                    mimeType = mime,
                    sizeBytes = doc.document.expectedSize.coerceAtLeast(doc.document.size),
                    isVideo = CloudMediaFilter.isVideoFile(name, mime),
                    dateSec = m.date.toLong(),
                    ref = ref
                )
            }
            else -> null
        }
    }

    suspend fun getSavedMessagesChatId(myUserId: Long): Long = withContext(Dispatchers.IO) {
        sendTyped<TdApi.Chat>("CreatePrivateChat", TdApi.CreatePrivateChat(myUserId, false)).id
    }

    suspend fun logOutAndWipe() = withContext(Dispatchers.IO) {
        runCatching { sendVoid(TdApi.LogOut()) }
        runCatching { client?.send(TdApi.Close()) {} }
        closed = true
        client = null
        runCatching { tdlibDir.deleteRecursively() }
    }

    fun closeLocal() {
        runCatching { client?.send(TdApi.Close()) {} }
        closed = true
        client = null
    }

    suspend fun closeAndWait(timeoutMs: Long = 8_000L) = withContext(Dispatchers.IO) {
        val c = client ?: run {
            closed = true
            return@withContext
        }
        val done = CompletableDeferred<Unit>()
        runCatching {
            c.send(TdApi.Close()) { done.complete(Unit) }
            withTimeout(timeoutMs) { done.await() }
        }
        closed = true
        client = null
    }

    fun resolveChatId(ref: Tele2DriveChatRef?, defaultDriveChatId: Long, myUserId: Long = 0L): Long {
        if (ref == null) return defaultDriveChatId
        return when (ref.type) {
            "channel" -> {
                val raw = ref.id.toLongOrNull() ?: return defaultDriveChatId
                if (raw < 0L) raw else (-1_000_000_000_000L - raw)
            }
            "chat" -> {
                val raw = ref.id.toLongOrNull() ?: return defaultDriveChatId
                if (raw < 0L) raw else -raw
            }
            "user" -> ref.id.toLongOrNull() ?: defaultDriveChatId
            "self" -> if (myUserId != 0L) myUserId else defaultDriveChatId
            else -> defaultDriveChatId
        }
    }

    private suspend fun sendVoid(function: TdApi.Function<TdApi.Ok>) {
        sendTyped<TdApi.Ok>(function.javaClass.simpleName, function)
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : TdApi.Object> sendTyped(
        op: String,
        function: TdApi.Function<T>
    ): T = floodWait.run(op) {
        val c = client ?: throw IllegalStateException("Tele2Drive client is not initialized")
        val deferred = CompletableDeferred<T>()
        c.send(function) { obj ->
            when (obj) {
                is TdApi.Error -> {
                    deferred.completeExceptionally(
                        IllegalStateException("Telegram error ${obj.code}: ${obj.message}")
                    )
                }
                else -> deferred.complete(obj as T)
            }
        }
        deferred.await()
    }

    companion object {
        const val CHANNEL_TITLE = "Tele2Drive"
        const val CHANNEL_MARK = "#teledisco-v1"
        const val FOLDER_MARK = "#teledisco-pasta"
        const val INDEX_FILE_NAME = "teledisco-indice.json"
        const val MAX_PART_BYTES = 1900L * 1024L * 1024L // 1900 MiB safe margin below Telegram 2 GiB cap
        private const val UPLOAD_TIMEOUT_MS = 20 * 60_000L
        private const val DOWNLOAD_TIMEOUT_MS = 20 * 60_000L

        fun toPortableMsgId(tdlibMsgId: Long): Long =
            if (tdlibMsgId >= 1_048_576L && (tdlibMsgId and 0xFFFFFL) == 0L) tdlibMsgId ushr 20 else tdlibMsgId

        fun chatIdToSupergroupId(chatId: Long): Long =
            if (chatId <= -1_000_000_000_000L) -(chatId + 1_000_000_000_000L) else kotlin.math.abs(chatId)

        fun normalizePhone(raw: String): String {
            val trimmed = raw.trim()
            var digits = trimmed.replace(Regex("[^0-9]"), "")
            if (trimmed.startsWith("00") && digits.length > 2) digits = digits.substring(2)
            require(digits.length >= 8) { "Enter a valid phone number with country code (e.g. +1 555 000 0000)." }
            return "+$digits"
        }
    }
}
