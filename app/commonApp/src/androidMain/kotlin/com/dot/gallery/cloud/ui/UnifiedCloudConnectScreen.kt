package com.dot.gallery.cloud.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dot.gallery.cloud.core.ProviderType
import com.dot.gallery.cloud.dropbox.DropboxCloudProvider
import com.dot.gallery.cloud.google.GoogleAuthStepResult
import com.dot.gallery.cloud.google.GoogleOAuthHelper
import com.dot.gallery.cloud.google.GooglePhotosPickerSession
import com.dot.gallery.cloud.ui.descriptor.ProviderBrandIcon
import com.dot.gallery.cloud.ui.descriptor.ProviderUiDescriptors
import com.dot.gallery.cloud.unified.GoogleOAuthSecret
import com.dot.gallery.core.work.WorkComponentHolder
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedCloudConnectScreen(
    providerType: ProviderType,
    onNavigateUp: () -> Unit,
    onConnected: (configId: Long) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val coordinator = remember { WorkComponentHolder.component.unifiedCloudConnectCoordinator }
    val descriptor = remember(providerType) { ProviderUiDescriptors.forType(providerType) }

    var displayName by rememberSaveable { mutableStateOf("") }
    var isWorking by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // Dropbox PKCE waiting state
    var awaitingDropboxOAuth by rememberSaveable { mutableStateOf(false) }

    // Google Photos Picker pending session
    var pendingPhotosSecret by remember { mutableStateOf<GoogleOAuthSecret?>(null) }
    var pendingPickerSession by remember { mutableStateOf<GooglePhotosPickerSession?>(null) }

    // MEGA Email / Password / 2FA state
    var megaEmail by rememberSaveable { mutableStateOf("") }
    var megaPassword by rememberSaveable { mutableStateOf("") }
    var megaPasswordVisible by rememberSaveable { mutableStateOf(false) }
    var megaRequires2fa by rememberSaveable { mutableStateOf(false) }
    var megaPin by rememberSaveable { mutableStateOf("") }

    fun finishPhotosPick(session: GooglePhotosPickerSession, secret: GoogleOAuthSecret) {
        scope.launch {
            isWorking = true
            errorText = null
            statusText = "Importing selected Google Photos..."
            val imported = coordinator.importGooglePhotosSessionNow(session.sessionId, secret.accessToken)
            if (imported.isFailure) {
                isWorking = false
                statusText = null
                errorText = imported.exceptionOrNull()?.message
                    ?: "Could not import selected items. Tap Done in Google Photos and retry."
                return@launch
            }
            val saved = coordinator.saveGooglePhotosAccount(
                secret = secret,
                customDisplayName = displayName,
                pickedItems = imported.getOrDefault(emptyList())
            )
            isWorking = false
            statusText = null
            saved.onSuccess { newId ->
                pendingPickerSession = null
                onConnected(newId)
            }.onFailure { err ->
                errorText = err.message ?: "Failed to save Google Photos account"
            }
        }
    }

    fun startPhotosPickerFlow(secret: GoogleOAuthSecret) {
        scope.launch {
            isWorking = true
            errorText = null
            statusText = "Opening Google Photos Picker..."
            coordinator.createGooglePhotosPickerSession(secret.accessToken)
                .onSuccess { session ->
                    pendingPhotosSecret = secret
                    pendingPickerSession = session
                    CustomTabsIntent.Builder().build().launchUrl(context, session.pickerUri.toUri())
                    statusText = "Select photos in Google Photos, tap Done, then return to Galaxy."
                    // Poll in background while browser is open
                    val pollResult = coordinator.pollAndImportGooglePhotosSession(session, secret.accessToken)
                    pollResult.onSuccess { items ->
                        statusText = "Saving ${items.size} selected items..."
                        coordinator.saveGooglePhotosAccount(
                            secret = secret,
                            customDisplayName = displayName,
                            pickedItems = items
                        ).onSuccess { newId ->
                            isWorking = false
                            pendingPickerSession = null
                            onConnected(newId)
                        }.onFailure { err ->
                            isWorking = false
                            errorText = err.message
                        }
                    }.onFailure {
                        // Keep pendingPickerSession active so user can tap "Import Selected" on return
                        isWorking = false
                    }
                }
                .onFailure { err ->
                    isWorking = false
                    statusText = null
                    errorText = err.message ?: "Could not start Google Photos Picker session"
                }
        }
    }

    fun finishGoogleDriveAuth(secret: GoogleOAuthSecret) {
        scope.launch {
            isWorking = true
            errorText = null
            statusText = "Verifying Google Drive access..."
            coordinator.saveGoogleDriveAccount(secret, displayName)
                .onSuccess { newId ->
                    isWorking = false
                    onConnected(newId)
                }
                .onFailure { err ->
                    isWorking = false
                    statusText = null
                    errorText = err.message ?: "Failed to connect Google Drive"
                }
        }
    }

    val googleConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode != Activity.RESULT_OK) {
            isWorking = false
            statusText = null
            errorText = "Google authorization was cancelled."
            return@rememberLauncherForActivityResult
        }
        val targetScope = if (providerType == ProviderType.GOOGLE_PHOTOS) {
            GoogleOAuthHelper.SCOPE_PHOTOS_PICKER
        } else {
            GoogleOAuthHelper.SCOPE_DRIVE
        }
        scope.launch {
            coordinator.googleOAuthHelper.parseActivityResult(res.data, listOf(targetScope))
                .onSuccess { secret ->
                    if (providerType == ProviderType.GOOGLE_PHOTOS) {
                        startPhotosPickerFlow(secret)
                    } else {
                        finishGoogleDriveAuth(secret)
                    }
                }
                .onFailure { err ->
                    isWorking = false
                    statusText = null
                    errorText = err.message ?: "Google authorization failed"
                }
        }
    }

    DisposableEffect(lifecycleOwner, awaitingDropboxOAuth) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && awaitingDropboxOAuth) {
                val dbxSecret = DropboxCloudProvider.consumeAuthResult()
                if (dbxSecret != null) {
                    awaitingDropboxOAuth = false
                    scope.launch {
                        isWorking = true
                        errorText = null
                        statusText = "Connecting to Dropbox..."
                        coordinator.saveDropboxAccount(dbxSecret, displayName)
                            .onSuccess { newId ->
                                isWorking = false
                                onConnected(newId)
                            }
                            .onFailure { err ->
                                isWorking = false
                                statusText = null
                                errorText = err.message ?: "Dropbox verification failed"
                            }
                    }
                } else {
                    awaitingDropboxOAuth = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Connect ${providerType.displayName}") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ProviderBrandIcon(
                        providerType = providerType,
                        modifier = Modifier.size(36.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = providerType.displayName,
                            style = MaterialTheme.typography.titleMedium
                        )
                        descriptor.setupHintRes?.let { hintRes ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(hintRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Account label (optional)") },
                placeholder = { Text(providerType.displayName) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (providerType == ProviderType.MEGA) {
                OutlinedTextField(
                    value = megaEmail,
                    onValueChange = { megaEmail = it },
                    label = { Text("MEGA email") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = megaPassword,
                    onValueChange = { megaPassword = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (megaPasswordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { megaPasswordVisible = !megaPasswordVisible }) {
                            Icon(
                                if (megaPasswordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                AnimatedVisibility(visible = megaRequires2fa) {
                    OutlinedTextField(
                        value = megaPin,
                        onValueChange = { megaPin = it },
                        label = { Text("2FA authenticator code") },
                        placeholder = { Text("6-digit verification code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Passwords are never saved. Only a Keystore AES-256-GCM encrypted session token is stored.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            errorText?.let { msg ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            statusText?.let { msg ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isWorking) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            val pendingSession = pendingPickerSession
            val pendingSecret = pendingPhotosSecret
            if (providerType == ProviderType.GOOGLE_PHOTOS && pendingSession != null && pendingSecret != null) {
                OutlinedButton(
                    onClick = { finishPhotosPick(pendingSession, pendingSecret) },
                    enabled = !isWorking,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Import Selected Photos Now")
                }
            }

            Button(
                onClick = {
                    errorText = null
                    when (providerType) {
                        ProviderType.GOOGLE_DRIVE, ProviderType.GOOGLE_PHOTOS -> {
                            val scopeStr = if (providerType == ProviderType.GOOGLE_PHOTOS) {
                                GoogleOAuthHelper.SCOPE_PHOTOS_PICKER
                            } else {
                                GoogleOAuthHelper.SCOPE_DRIVE
                            }
                            scope.launch {
                                isWorking = true
                                statusText = "Requesting Google authorization..."
                                coordinator.googleOAuthHelper.authorizeOrGetConsentIntent(scopeStr)
                                    .onSuccess { step ->
                                        when (step) {
                                            is GoogleAuthStepResult.Authorized -> {
                                                if (providerType == ProviderType.GOOGLE_PHOTOS) {
                                                    startPhotosPickerFlow(step.secret)
                                                } else {
                                                    finishGoogleDriveAuth(step.secret)
                                                }
                                            }
                                            is GoogleAuthStepResult.NeedsConsent -> {
                                                googleConsentLauncher.launch(
                                                    IntentSenderRequest.Builder(step.pendingIntent).build()
                                                )
                                            }
                                        }
                                    }
                                    .onFailure { err ->
                                        isWorking = false
                                        statusText = null
                                        errorText = err.message ?: "Google Sign-In failed"
                                    }
                            }
                        }

                        ProviderType.DROPBOX -> {
                            awaitingDropboxOAuth = true
                            statusText = "Complete authorization in Dropbox..."
                            DropboxCloudProvider.startPkceAuth(context).onFailure { err ->
                                awaitingDropboxOAuth = false
                                statusText = null
                                errorText = err.message ?: "Could not launch Dropbox OAuth"
                            }
                        }

                        ProviderType.MEGA -> {
                            if (megaEmail.isBlank() || megaPassword.isBlank()) {
                                errorText = "Enter your MEGA email and password."
                                return@Button
                            }
                            scope.launch {
                                isWorking = true
                                statusText = "Signing in & initializing E2EE keys..."
                                val outcome = coordinator.connectMegaAccount(
                                    email = megaEmail,
                                    password = megaPassword,
                                    twoFactorPin = megaPin.takeIf { it.isNotBlank() },
                                    customDisplayName = displayName
                                )
                                isWorking = false
                                statusText = null
                                when (outcome) {
                                    is MegaConnectOutcome.Connected -> {
                                        megaPassword = ""
                                        megaPin = ""
                                        onConnected(outcome.configId)
                                    }
                                    is MegaConnectOutcome.TwoFactorRequired -> {
                                        megaRequires2fa = true
                                        errorText = "2FA code required. Enter the 6-digit code from your authenticator app and tap Connect again."
                                    }
                                    is MegaConnectOutcome.Error -> {
                                        errorText = outcome.message
                                    }
                                }
                            }
                        }

                        else -> Unit
                    }
                },
                enabled = !isWorking,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isWorking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    when (providerType) {
                        ProviderType.GOOGLE_PHOTOS -> "Sign in & Pick Photos"
                        ProviderType.GOOGLE_DRIVE -> "Sign in with Google"
                        ProviderType.DROPBOX -> "Authorize with Dropbox"
                        ProviderType.MEGA -> if (megaRequires2fa) "Verify 2FA & Connect" else "Connect to MEGA"
                        else -> "Connect"
                    }
                )
            }
        }
    }
}
