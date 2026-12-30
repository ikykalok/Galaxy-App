package com.dot.gallery.cloud.ui

import android.content.Context
import com.dot.gallery.BuildConfig
import com.dot.gallery.cloud.core.ProviderType
import com.dot.gallery.cloud.di.CloudProviderInitializer
import com.dot.gallery.cloud.google.GoogleOAuthHelper
import com.dot.gallery.cloud.google.GooglePhotosCloudProvider
import com.dot.gallery.cloud.google.GooglePhotosPickerSession
import com.dot.gallery.cloud.mega.MegaAuthResult
import com.dot.gallery.cloud.mega.MegaEngine
import com.dot.gallery.cloud.tele2drive.Tele2DriveClient
import com.dot.gallery.cloud.unified.CloudCredentialStore
import com.dot.gallery.cloud.unified.DropboxSecret
import com.dot.gallery.cloud.unified.GoogleOAuthSecret
import com.dot.gallery.cloud.unified.GooglePhotosPickedItem
import com.dot.gallery.cloud.unified.MegaSessionSecret
import com.dot.gallery.cloud.unified.Tele2DriveSecret
import com.dot.gallery.core.injection.Singleton
import com.dot.gallery.data.dao.CloudServerConfigDao
import com.dot.gallery.data.entity.CloudServerConfigEntity
import com.dropbox.core.DbxRequestConfig
import com.dropbox.core.oauth.DbxCredential
import com.dropbox.core.v2.DbxClientV2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject

sealed interface MegaConnectOutcome {
    data class Connected(val configId: Long) : MegaConnectOutcome
    data class TwoFactorRequired(val message: String) : MegaConnectOutcome
    data class Error(val message: String) : MegaConnectOutcome
}

class Tele2DriveSetupSession(
    val client: Tele2DriveClient,
    val apiId: Int,
    val apiHash: String,
    val dbKey: ByteArray,
    val storageDirKey: String
)

@Singleton
class UnifiedCloudConnectCoordinator @Inject constructor(
    private val context: Context,
    private val configDao: CloudServerConfigDao,
    private val credentialStore: CloudCredentialStore,
    private val providerInitializer: CloudProviderInitializer,
    val googleOAuthHelper: GoogleOAuthHelper
) {
    suspend fun saveGoogleDriveAccount(
        secret: GoogleOAuthSecret,
        customDisplayName: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedName = customDisplayName.trim().ifBlank {
                secret.displayName.ifBlank { secret.accountEmail.ifBlank { "Google Drive" } }
            }
            val entity = CloudServerConfigEntity(
                providerType = ProviderType.GOOGLE_DRIVE,
                serverUrl = "https://www.googleapis.com/drive/v3",
                username = secret.accountEmail.ifBlank { null },
                displayName = resolvedName,
                isActive = true,
                lastConnected = System.currentTimeMillis()
            )
            val newId = configDao.insert(entity)
            credentialStore.updateBundle(newId) { it.copy(googleDrive = secret) }
            val reg = providerInitializer.registerAccount(newId)
            if (reg.isFailure) {
                configDao.deleteById(newId)
                credentialStore.wipe(newId)
                throw reg.exceptionOrNull() ?: IllegalStateException("Failed to register Google Drive account")
            }
            newId
        }
    }

    suspend fun createGooglePhotosPickerSession(
        accessToken: String
    ): Result<GooglePhotosPickerSession> = withContext(Dispatchers.IO) {
        GooglePhotosCloudProvider(context, googleOAuthHelper, credentialStore)
            .createPickerSession(explicitToken = accessToken)
    }

    suspend fun pollAndImportGooglePhotosSession(
        session: GooglePhotosPickerSession,
        accessToken: String
    ): Result<List<GooglePhotosPickedItem>> = withContext(Dispatchers.IO) {
        GooglePhotosCloudProvider(context, googleOAuthHelper, credentialStore)
            .waitAndImportPickedItems(session = session, explicitToken = accessToken)
    }

    suspend fun importGooglePhotosSessionNow(
        sessionId: String,
        accessToken: String
    ): Result<List<GooglePhotosPickedItem>> = withContext(Dispatchers.IO) {
        val provider = GooglePhotosCloudProvider(context, googleOAuthHelper, credentialStore)
        val ready = provider.isSessionMediaReady(sessionId, accessToken).getOrThrow()
        if (!ready) {
            return@withContext Result.failure(
                IllegalStateException("Finish selecting photos in Google Photos and tap Done first.")
            )
        }
        provider.importSessionItems(sessionId, accessToken)
    }

    suspend fun saveGooglePhotosAccount(
        secret: GoogleOAuthSecret,
        customDisplayName: String,
        pickedItems: List<GooglePhotosPickedItem>
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedName = customDisplayName.trim().ifBlank {
                secret.displayName.ifBlank { secret.accountEmail.ifBlank { "Google Photos" } }
            }
            val entity = CloudServerConfigEntity(
                providerType = ProviderType.GOOGLE_PHOTOS,
                serverUrl = "https://photospicker.googleapis.com/v1",
                username = secret.accountEmail.ifBlank { null },
                displayName = resolvedName,
                isActive = true,
                readOnlyMode = true,
                lastConnected = System.currentTimeMillis()
            )
            val newId = configDao.insert(entity)
            credentialStore.updateBundle(newId) {
                it.copy(googlePhotos = secret, googlePhotosPickedItems = pickedItems)
            }
            val reg = providerInitializer.registerAccount(newId)
            if (reg.isFailure) {
                configDao.deleteById(newId)
                credentialStore.wipe(newId)
                throw reg.exceptionOrNull() ?: IllegalStateException("Failed to register Google Photos account")
            }
            newId
        }
    }

    suspend fun saveDropboxAccount(
        rawSecret: DropboxSecret,
        customDisplayName: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val cfg = DbxRequestConfig.newBuilder("Galaxy/${BuildConfig.VERSION_NAME.ifBlank { "1.0.11" }}").build()
            val cred = DbxCredential(
                rawSecret.accessToken,
                rawSecret.expiresAtMillis,
                rawSecret.refreshToken.ifBlank { null },
                rawSecret.appKey.ifBlank { BuildConfig.DROPBOX_APP_KEY }
            )
            val acct = DbxClientV2(cfg, cred).users().currentAccount
            val enriched = rawSecret.copy(
                accountId = acct.accountId,
                email = acct.email,
                displayName = acct.name.displayName
            )
            val resolvedName = customDisplayName.trim().ifBlank {
                enriched.displayName.ifBlank { enriched.email.ifBlank { "Dropbox" } }
            }
            val entity = CloudServerConfigEntity(
                providerType = ProviderType.DROPBOX,
                serverUrl = "https://api.dropboxapi.com/2",
                username = enriched.email.ifBlank { null },
                displayName = resolvedName,
                isActive = true,
                lastConnected = System.currentTimeMillis()
            )
            val newId = configDao.insert(entity)
            credentialStore.updateBundle(newId) { it.copy(dropbox = enriched) }
            val reg = providerInitializer.registerAccount(newId)
            if (reg.isFailure) {
                configDao.deleteById(newId)
                credentialStore.wipe(newId)
                throw reg.exceptionOrNull() ?: IllegalStateException("Failed to register Dropbox account")
            }
            newId
        }
    }

    suspend fun connectMegaAccount(
        email: String,
        password: String,
        twoFactorPin: String?,
        customDisplayName: String
    ): MegaConnectOutcome = withContext(Dispatchers.IO) {
        val transientKey = "setup_${System.currentTimeMillis()}"
        val eng = MegaEngine(
            context = context,
            accountKey = transientKey,
            appKey = BuildConfig.MEGA_APP_KEY,
            userAgent = "Galaxy/${BuildConfig.VERSION_NAME.ifBlank { "1.0.11" }}"
        )
        when (val res = eng.loginWithPassword(email, password, twoFactorPin)) {
            is MegaAuthResult.TwoFactorRequired -> {
                eng.releaseLocalInstance()
                MegaConnectOutcome.TwoFactorRequired(res.message)
            }
            is MegaAuthResult.Error -> {
                eng.releaseLocalInstance()
                MegaConnectOutcome.Error(res.message.ifBlank { "MEGA authentication failed (${res.code})" })
            }
            is MegaAuthResult.Success -> {
                // Keep server session valid for fastLogin in MegaCloudProvider; never call logout() here!
                eng.releaseLocalInstance()
                val resolvedName = customDisplayName.trim().ifBlank {
                    res.email.ifBlank { email.trim() }
                }
                val entity = CloudServerConfigEntity(
                    providerType = ProviderType.MEGA,
                    serverUrl = "mega://cloud",
                    username = res.email.ifBlank { email.trim() },
                    displayName = resolvedName,
                    isActive = true,
                    lastConnected = System.currentTimeMillis()
                )
                val newId = configDao.insert(entity)
                credentialStore.updateBundle(newId) {
                    it.copy(
                        mega = MegaSessionSecret(
                            sessionToken = res.sessionToken,
                            email = res.email.ifBlank { email.trim() },
                            displayName = resolvedName
                        )
                    )
                }
                val reg = providerInitializer.registerAccount(newId)
                if (reg.isFailure) {
                    configDao.deleteById(newId)
                    credentialStore.wipe(newId)
                    MegaConnectOutcome.Error(
                        reg.exceptionOrNull()?.message ?: "Failed to verify MEGA session"
                    )
                } else {
                    MegaConnectOutcome.Connected(newId)
                }
            }
        }
    }

    fun startTele2DriveSetup(
        apiId: Int,
        apiHash: String
    ): Tele2DriveSetupSession {
        val dbKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val storageDirKey = "setup_${System.currentTimeMillis()}"
        val client = Tele2DriveClient(
            context = context,
            storageDirKey = storageDirKey,
            apiId = apiId,
            apiHash = apiHash.trim(),
            dbEncryptionKey = dbKey
        )
        client.start()
        return Tele2DriveSetupSession(
            client = client,
            apiId = apiId,
            apiHash = apiHash.trim(),
            dbKey = dbKey,
            storageDirKey = storageDirKey
        )
    }

    suspend fun cancelTele2DriveSetup(session: Tele2DriveSetupSession) = withContext(Dispatchers.IO) {
        runCatching { session.client.closeAndWait() }
        runCatching {
            File(context.filesDir, "tele2drive_tdlib/${session.storageDirKey}").deleteRecursively()
        }
        Unit
    }

    suspend fun finalizeTele2DriveAccount(
        session: Tele2DriveSetupSession,
        customDisplayName: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val me = session.client.getMe().getOrNull()
            val (driveChannelId, _) = runCatching {
                session.client.ensureDriveChannel(0L)
            }.getOrDefault(0L to false)
            session.client.closeAndWait()

            val resolvedName = customDisplayName.trim().ifBlank {
                me?.displayName?.takeIf { it.isNotBlank() }
                    ?: me?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
                    ?: me?.phoneNumber?.takeIf { it.isNotBlank() }
                    ?: "Tele2Drive"
            }
            val entity = CloudServerConfigEntity(
                providerType = ProviderType.TELE2DRIVE,
                serverUrl = "tg://tele2drive",
                username = me?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
                    ?: me?.phoneNumber?.takeIf { it.isNotBlank() },
                displayName = resolvedName,
                isActive = true,
                lastConnected = System.currentTimeMillis()
            )
            val newId = configDao.insert(entity)

            val srcDir = File(context.filesDir, "tele2drive_tdlib/${session.storageDirKey}")
            val dstDir = File(context.filesDir, "tele2drive_tdlib/cfg_$newId")
            runCatching {
                if (dstDir.exists()) dstDir.deleteRecursively()
                dstDir.parentFile?.mkdirs()
                if (srcDir.exists() && !srcDir.renameTo(dstDir)) {
                    srcDir.copyRecursively(dstDir, overwrite = true)
                    srcDir.deleteRecursively()
                }
            }

            credentialStore.updateBundle(newId) {
                it.copy(
                    tele2drive = Tele2DriveSecret(
                        apiId = session.apiId,
                        apiHash = session.apiHash,
                        phoneNumber = me?.phoneNumber.orEmpty(),
                        userId = me?.userId ?: 0L,
                        displayName = me?.displayName.orEmpty(),
                        username = me?.username.orEmpty(),
                        driveChannelId = driveChannelId,
                        dbEncryptionKeyBase64 = Base64.getEncoder().encodeToString(session.dbKey)
                    )
                )
            }

            val reg = providerInitializer.registerAccount(newId)
            if (reg.isFailure) {
                configDao.deleteById(newId)
                credentialStore.wipe(newId)
                runCatching { dstDir.deleteRecursively() }
                throw reg.exceptionOrNull() ?: IllegalStateException("Failed to register Tele2Drive account")
            }
            newId
        }
    }
}
