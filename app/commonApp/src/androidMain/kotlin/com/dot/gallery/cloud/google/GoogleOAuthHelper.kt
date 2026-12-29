package com.dot.gallery.cloud.google

import android.accounts.Account
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.dot.gallery.BuildConfig
import com.dot.gallery.cloud.image.CloudFetcherRegistryHolder
import com.dot.gallery.cloud.unified.CloudCredentialStore
import com.dot.gallery.cloud.unified.GoogleOAuthSecret
import com.dot.gallery.core.injection.Singleton
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface GoogleAuthStepResult {
    data class Authorized(val secret: GoogleOAuthSecret) : GoogleAuthStepResult
    data class NeedsConsent(val pendingIntent: PendingIntent) : GoogleAuthStepResult
}

/**
 * Shared Google OAuth2 helper powered by Google Play Services Identity [AuthorizationClient].
 * Handles Drive & Photos Picker scopes, silent token refresh, userinfo lookup, and revocation.
 */
@Singleton
class GoogleOAuthHelper @Inject constructor(
    private val context: Context,
    private val credentialStore: CloudCredentialStore
) {
    private fun client(): com.google.android.gms.auth.api.identity.AuthorizationClient =
        Identity.getAuthorizationClient(context)

    private fun okHttp(): OkHttpClient =
        CloudFetcherRegistryHolder.okHttpClient ?: OkHttpClient()

    suspend fun authorizeOrGetConsentIntent(
        scope: String,
        accountEmail: String? = null
    ): Result<GoogleAuthStepResult> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildAuthRequest(
                scopes = listOf(scope, SCOPE_EMAIL, SCOPE_PROFILE),
                accountEmail = accountEmail
            )
            val result = awaitTask(client().authorize(req))
            if (result.hasResolution()) {
                val pending = result.pendingIntent
                    ?: throw IllegalStateException("Google Authorization requires consent but returned no PendingIntent")
                GoogleAuthStepResult.NeedsConsent(pending)
            } else {
                val token = result.accessToken?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Google Authorization did not return an access token")
                GoogleAuthStepResult.Authorized(buildSecret(token, result, listOf(scope)))
            }
        }
    }

    suspend fun parseActivityResult(
        data: Intent?,
        scopes: List<String>
    ): Result<GoogleOAuthSecret> = withContext(Dispatchers.IO) {
        runCatching {
            val result = client().getAuthorizationResultFromIntent(data)
            val token = result.accessToken?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Google sign-in did not yield an access token")
            buildSecret(token, result, scopes)
        }
    }

    suspend fun refreshTokenSilently(
        scope: String,
        accountEmail: String?
    ): Result<GoogleOAuthSecret> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildAuthRequest(
                scopes = listOf(scope, SCOPE_EMAIL, SCOPE_PROFILE),
                accountEmail = accountEmail
            )
            val result = awaitTask(client().authorize(req))
            if (result.hasResolution()) {
                throw IllegalStateException("Google token expired; please reconnect your account")
            }
            val token = result.accessToken?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Silent token refresh returned empty token")
            buildSecret(token, result, listOf(scope))
        }
    }

    suspend fun clearToken(accessToken: String) = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext
        runCatching {
            awaitTask(
                client().clearToken(
                    ClearTokenRequest.builder().setToken(accessToken).build()
                )
            )
        }
    }

    private fun buildAuthRequest(
        scopes: List<String>,
        accountEmail: String?
    ): AuthorizationRequest {
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(scopes.distinct().map { Scope(it) })
        if (!accountEmail.isNullOrBlank()) {
            builder.setAccount(Account(accountEmail.trim(), "com.google"))
        }
        return builder.build()
    }

    private fun buildSecret(
        token: String,
        result: AuthorizationResult,
        scopes: List<String>
    ): GoogleOAuthSecret {
        val gsa = runCatching { result.toGoogleSignInAccount() }.getOrNull()
        var email = gsa?.email.orEmpty()
        var displayName = gsa?.displayName.orEmpty()
        if (email.isBlank() || displayName.isBlank()) {
            val info = fetchUserInfo(token)
            if (email.isBlank()) email = info.first
            if (displayName.isBlank()) displayName = info.second
        }
        return GoogleOAuthSecret(
            accessToken = token,
            // Google Play Services OAuth2 access tokens live ~55-60 min; refresh proactively at 50 min
            expiresAtMillis = System.currentTimeMillis() + 50L * 60L * 1000L,
            accountEmail = email,
            displayName = displayName.ifBlank { email },
            scopes = scopes
        )
    }

    fun fetchUserInfo(accessToken: String): Pair<String, String> {
        return try {
            val req = Request.Builder()
                .url("https://www.googleapis.com/oauth2/v3/userinfo")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            okHttp().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return "" to ""
                val json = JSONObject(resp.body.string())
                val email = json.optString("email", "")
                val name = json.optString("name", "")
                email to name
            }
        } catch (_: Exception) {
            "" to ""
        }
    }

    suspend fun getValidDriveToken(configId: Long, forceRefresh: Boolean = false): String? {
        val secret = credentialStore.getBundle(configId).googleDrive ?: return null
        val isNearExpiry = System.currentTimeMillis() >= secret.expiresAtMillis
        if (!forceRefresh && !isNearExpiry && secret.accessToken.isNotBlank()) {
            return secret.accessToken
        }
        val refreshed = refreshTokenSilently(SCOPE_DRIVE, secret.accountEmail).getOrNull()
            ?: return secret.accessToken.takeIf { !forceRefresh && it.isNotBlank() }
        val merged = refreshed.copy(
            accountEmail = refreshed.accountEmail.ifBlank { secret.accountEmail },
            displayName = refreshed.displayName.ifBlank { secret.displayName }
        )
        credentialStore.updateBundle(configId) { it.copy(googleDrive = merged) }
        return merged.accessToken
    }

    suspend fun getValidPhotosToken(configId: Long, forceRefresh: Boolean = false): String? {
        val secret = credentialStore.getBundle(configId).googlePhotos ?: return null
        val isNearExpiry = System.currentTimeMillis() >= secret.expiresAtMillis
        if (!forceRefresh && !isNearExpiry && secret.accessToken.isNotBlank()) {
            return secret.accessToken
        }
        val refreshed = refreshTokenSilently(SCOPE_PHOTOS_PICKER, secret.accountEmail).getOrNull()
            ?: return secret.accessToken.takeIf { !forceRefresh && it.isNotBlank() }
        val merged = refreshed.copy(
            accountEmail = refreshed.accountEmail.ifBlank { secret.accountEmail },
            displayName = refreshed.displayName.ifBlank { secret.displayName }
        )
        credentialStore.updateBundle(configId) { it.copy(googlePhotos = merged) }
        return merged.accessToken
    }

    fun isConfiguredClientIdPresent(): Boolean =
        BuildConfig.GOOGLE_ANDROID_CLIENT_ID.isNotBlank()

    private suspend fun <T> awaitTask(task: com.google.android.gms.tasks.Task<T>): T =
        suspendCancellableCoroutine { cont ->
            task.addOnSuccessListener { res ->
                if (cont.isActive) cont.resume(res)
            }.addOnFailureListener { err ->
                if (cont.isActive) cont.resumeWithException(err)
            }.addOnCanceledListener {
                if (cont.isActive) cont.cancel()
            }
        }

    companion object {
        const val SCOPE_DRIVE = "https://www.googleapis.com/auth/drive"
        const val SCOPE_PHOTOS_PICKER = "https://www.googleapis.com/auth/photospicker.mediaitems.readonly"
        private const val SCOPE_EMAIL = "email"
        private const val SCOPE_PROFILE = "profile"
    }
}
