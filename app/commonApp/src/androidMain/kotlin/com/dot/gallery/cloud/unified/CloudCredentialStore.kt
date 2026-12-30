package com.dot.gallery.cloud.unified

import android.content.Context
import com.dot.gallery.cloud.core.CredentialEncryptor
import com.dot.gallery.core.injection.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject

@Serializable
data class GoogleOAuthSecret(
    val accessToken: String,
    val expiresAtMillis: Long = 0L,
    val accountEmail: String = "",
    val displayName: String = "",
    val scopes: List<String> = emptyList()
)

@Serializable
data class GooglePhotosPickedItem(
    val id: String,
    val baseUrl: String,
    val mimeType: String,
    val filename: String,
    val width: Int = 0,
    val height: Int = 0,
    val creationTimeMillis: Long = 0L,
    val isVideo: Boolean = false,
    val durationMillis: Long? = null
)

@Serializable
data class DropboxSecret(
    val accessToken: String = "",
    val expiresAtMillis: Long? = null,
    val refreshToken: String = "",
    val appKey: String = "",
    val accountId: String = "",
    val email: String = "",
    val displayName: String = ""
)

@Serializable
data class MegaSessionSecret(
    val sessionToken: String,
    val email: String = "",
    val displayName: String = ""
)

@Serializable
data class Tele2DriveSecret(
    val apiId: Int = 0,
    val apiHash: String = "",
    val phoneNumber: String = "",
    val userId: Long = 0L,
    val displayName: String = "",
    val username: String = "",
    val driveChannelId: Long = 0L,
    val dbEncryptionKeyBase64: String = "",
    val encryptionPassphraseHash: String = "",
    val encryptionEnabled: Boolean = false
)

@Serializable
data class CloudAccountSecretBundle(
    val googleDrive: GoogleOAuthSecret? = null,
    val googlePhotos: GoogleOAuthSecret? = null,
    val googlePhotosPickedItems: List<GooglePhotosPickedItem> = emptyList(),
    val dropbox: DropboxSecret? = null,
    val mega: MegaSessionSecret? = null,
    val tele2drive: Tele2DriveSecret? = null
)

/**
 * Android Keystore (AES-256-GCM via [CredentialEncryptor]) backed credential store for
 * OAuth2 tokens, Dropbox PKCE credentials, Google Photos picked index, and MEGA E2EE
 * session tokens. Plaintext secrets and passwords are never written unencrypted to disk.
 */
@Singleton
class CloudCredentialStore @Inject constructor(
    private val context: Context,
    private val encryptor: CredentialEncryptor
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()
    private val cache = HashMap<Long, CloudAccountSecretBundle>()

    private fun vaultDir(): File = File(context.filesDir, "cloud_vault").apply {
        if (!exists()) mkdirs()
    }

    private fun fileFor(configId: Long): File = File(vaultDir(), "acct_${configId}.enc")

    suspend fun getBundle(configId: Long): CloudAccountSecretBundle = mutex.withLock {
        if (configId <= 0L) return@withLock CloudAccountSecretBundle()
        cache[configId]?.let { return@withLock it }
        val loaded = withContext(Dispatchers.IO) {
            val file = fileFor(configId)
            if (!file.isFile) return@withContext CloudAccountSecretBundle()
            val encoded = runCatching { file.readText() }.getOrNull().orEmpty()
            val plain = encryptor.decryptOrNull(encoded) ?: return@withContext CloudAccountSecretBundle()
            runCatching { json.decodeFromString<CloudAccountSecretBundle>(plain) }
                .getOrElse { CloudAccountSecretBundle() }
        }
        cache[configId] = loaded
        loaded
    }

    suspend fun updateBundle(
        configId: Long,
        transform: (CloudAccountSecretBundle) -> CloudAccountSecretBundle
    ): CloudAccountSecretBundle = mutex.withLock {
        val current = if (configId > 0L) {
            cache[configId] ?: withContext(Dispatchers.IO) {
                val file = fileFor(configId)
                if (!file.isFile) CloudAccountSecretBundle()
                else {
                    val plain = encryptor.decryptOrNull(runCatching { file.readText() }.getOrNull().orEmpty())
                    plain?.let { runCatching { json.decodeFromString<CloudAccountSecretBundle>(it) }.getOrNull() }
                        ?: CloudAccountSecretBundle()
                }
            }
        } else {
            CloudAccountSecretBundle()
        }
        val next = transform(current)
        if (configId > 0L) {
            cache[configId] = next
            withContext(Dispatchers.IO) {
                val encoded = encryptor.encrypt(json.encodeToString(next))
                val target = fileFor(configId)
                val tmp = File(vaultDir(), "acct_${configId}.tmp")
                tmp.writeText(encoded)
                if (!tmp.renameTo(target)) {
                    target.writeText(encoded)
                    tmp.delete()
                }
            }
        }
        next
    }

    suspend fun wipe(configId: Long) = mutex.withLock {
        cache.remove(configId)
        withContext(Dispatchers.IO) {
            val file = fileFor(configId)
            if (file.exists()) {
                runCatching {
                    // Overwrite bytes before unlinking sensitive token blobs
                    val len = file.length().toInt().coerceIn(0, 64 * 1024)
                    if (len > 0) file.writeBytes(ByteArray(len))
                }
                file.delete()
            }
        }
    }
}
