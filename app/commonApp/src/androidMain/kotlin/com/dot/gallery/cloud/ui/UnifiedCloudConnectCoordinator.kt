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
import com.dot.gallery.cloud.unified.CloudCredentialStore
import com.dot.gallery.cloud.unified.DropboxSecret
import com.dot.gallery.cloud.unified.GoogleOAuthSecret
import com.dot.gallery.cloud.unified.GooglePhotosPickedItem
import com.dot.gallery.cloud.unified.MegaSessionSecret
import com.dot.gallery.core.injection.Singleton
import com.dot.gallery.data.dao.CloudServerConfigDao
import com.dot.gallery.data.entity.CloudServerConfigEntity
import com.dropbox.core.DbxRequestConfig
import com.dropbox.core.oauth.DbxCredential
import com.dropbox.core.v2.DbxClientV2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface MegaConnectOutcome {
    data class Connected(val configId: Long) : MegaConnectOutcome
    data class TwoFactorRequired(val message: String) : MegaConnectOutcome
    data class Error(val message: String) : MegaConnectOutcome
}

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
            val cfg = DbxRequestConfig.newBuilder("Galaxy/${BuildConfig.VERSION_NAME.ifBlank { "1.0.10" }}").build()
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
            userAgent = "Galaxy/${BuildConfig.VERSION_NAME.ifBlank { "1.0.10" }}"
        )
        when (val res = eng.loginWithPassword(email, password, twoFactorPin)) {
            is MegaAuthResult.TwoFactorRequired -> {
                eng.logoutAndWipe()
                MegaConnectOutcome.TwoFactorRequired(res.message)
            }
            is MegaAuthResult.Error -> {
                eng.logoutAndWipe()
                MegaConnectOutcome.Error(res.message.ifBlank { "MEGA authentication failed (${res.code})" })
            }
            is MegaAuthResult.Success -> {
                eng.logoutAndWipe()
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
}
