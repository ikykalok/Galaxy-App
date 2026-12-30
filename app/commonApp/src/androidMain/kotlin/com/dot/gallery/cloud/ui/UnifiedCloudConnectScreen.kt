package com.dot.gallery.cloud.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import com.dot.gallery.cloud.tele2drive.Tele2DriveAuthStage
import com.dot.gallery.cloud.ui.descriptor.ProviderBrandIcon
import com.dot.gallery.cloud.ui.descriptor.ProviderUiDescriptors
import com.dot.gallery.cloud.unified.GoogleOAuthSecret
import com.dot.gallery.core.work.WorkComponentHolder
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    // Tele2Drive (Telegram) setup state
    var tele2driveApiId by rememberSaveable { mutableStateOf("") }
    var tele2driveApiHash by rememberSaveable { mutableStateOf("") }
    var tele2driveSession by remember { mutableStateOf<Tele2DriveSetupSession?>(null) }
    var tele2driveCompleted by remember { mutableStateOf(false) }
    var tele2driveUsePhone by rememberSaveable { mutableStateOf(false) }
    var tele2drivePhone by rememberSaveable { mutableStateOf("") }
    var tele2driveOtp by rememberSaveable { mutableStateOf("") }
    var tele2drivePassword by rememberSaveable { mutableStateOf("") }
    var tele2drivePasswordVisible by rememberSaveable { mutableStateOf(false) }
    var tele2driveFinalizing by remember { mutableStateOf(false) }

    val tele2driveStage by (tele2driveSession?.client?.authStage?.collectAsState()
        ?: remember { mutableStateOf(Tele2DriveAuthStage.Uninitialized) })

    val tele2driveQrBitmap by produceState<ImageBitmap?>(initialValue = null, tele2driveStage) {
        val link = (tele2driveStage as? Tele2DriveAuthStage.WaitQrConfirmation)?.qrLink
        value = if (link.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.Default) { generateQrImageBitmap(link) }
        }
    }

    LaunchedEffect(tele2driveStage, tele2driveSession, tele2driveUsePhone) {
        val session = tele2driveSession ?: return@LaunchedEffect
        when (val st = tele2driveStage) {
            is Tele2DriveAuthStage.WaitPhoneOrQr -> {
                if (!tele2driveUsePhone) {
                    isWorking = true
                    errorText = null
                    statusText = "Generating Telegram QR login code..."
                    session.client.requestQrCode()
                        .onSuccess {
                            isWorking = false
                            statusText = null
                        }
                        .onFailure { err ->
                            isWorking = false
                            statusText = null
                            errorText = err.message ?: "Failed to generate QR code"
                        }
                } else {
                    isWorking = false
                    statusText = null
                }
            }
            is Tele2DriveAuthStage.WaitQrConfirmation -> {
                isWorking = false
                errorText = null
                statusText = null
            }
            is Tele2DriveAuthStage.WaitOtpCode -> {
                isWorking = false
                errorText = null
                statusText = "Enter the verification code sent to your Telegram app or SMS."
            }
            is Tele2DriveAuthStage.WaitPassword -> {
                isWorking = false
                errorText = null
                statusText = if (st.hint.isNotBlank()) "Two-step verification required (hint: ${st.hint})" else "Two-step verification password required."
            }
            is Tele2DriveAuthStage.Ready -> {
                if (!tele2driveFinalizing && !tele2driveCompleted) {
                    tele2driveFinalizing = true
                    isWorking = true
                    errorText = null
                    statusText = "Setting up your private Tele2Drive channel..."
                    coordinator.finalizeTele2DriveAccount(session, displayName)
                        .onSuccess { newId ->
                            tele2driveCompleted = true
                            tele2driveSession = null
                            isWorking = false
                            statusText = null
                            onConnected(newId)
                        }
                        .onFailure { err ->
                            tele2driveFinalizing = false
                            isWorking = false
                            statusText = null
                            errorText = err.message ?: "Failed to finish Tele2Drive setup"
                        }
                }
            }
            is Tele2DriveAuthStage.Error -> {
                isWorking = false
                statusText = null
                errorText = st.message
            }
            else -> Unit
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val active = tele2driveSession
            if (active != null && !tele2driveCompleted) {
                CoroutineScope(Dispatchers.IO).launch {
                    coordinator.cancelTele2DriveSetup(active)
                }
            }
        }
    }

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

            if (providerType == ProviderType.TELE2DRIVE) {
                val activeSession = tele2driveSession
                if (activeSession == null) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                CustomTabsIntent.Builder().build().launchUrl(context, "https://my.telegram.org/auth".toUri())
                            }.onFailure { err ->
                                errorText = err.message ?: "Could not open my.telegram.org/auth"
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Get API ID & Hash (my.telegram.org/auth)")
                    }
                    OutlinedTextField(
                        value = tele2driveApiId,
                        onValueChange = { tele2driveApiId = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Telegram API ID") },
                        placeholder = { Text("e.g. 12345678") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tele2driveApiHash,
                        onValueChange = { tele2driveApiHash = it.trim() },
                        label = { Text("Telegram API Hash") },
                        placeholder = { Text("32-character hex string") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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
                            text = "API credentials & session DB key are encrypted locally using Android Keystore AES-256-GCM.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !tele2driveUsePhone,
                                onClick = {
                                    tele2driveUsePhone = false
                                    errorText = null
                                    if (tele2driveStage is Tele2DriveAuthStage.WaitPhoneOrQr) {
                                        scope.launch {
                                            isWorking = true
                                            activeSession.client.requestQrCode()
                                                .onFailure { err -> errorText = err.message }
                                            isWorking = false
                                        }
                                    }
                                },
                                label = { Text("QR Code") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            )
                            FilterChip(
                                selected = tele2driveUsePhone,
                                onClick = {
                                    tele2driveUsePhone = true
                                    errorText = null
                                    statusText = null
                                    isWorking = false
                                },
                                label = { Text("Phone & OTP") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            )
                        }
                        TextButton(
                            onClick = {
                                val s = tele2driveSession
                                tele2driveSession = null
                                tele2driveOtp = ""
                                tele2drivePassword = ""
                                errorText = null
                                statusText = null
                                isWorking = false
                                if (s != null) {
                                    scope.launch { coordinator.cancelTele2DriveSetup(s) }
                                }
                            }
                        ) {
                            Text("Reset")
                        }
                    }

                    if (tele2driveStage is Tele2DriveAuthStage.WaitPassword) {
                        val hint = (tele2driveStage as Tele2DriveAuthStage.WaitPassword).hint
                        OutlinedTextField(
                            value = tele2drivePassword,
                            onValueChange = { tele2drivePassword = it },
                            label = { Text("Telegram 2FA Password") },
                            placeholder = { if (hint.isNotBlank()) Text("Hint: $hint") },
                            singleLine = true,
                            visualTransformation = if (tele2drivePasswordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { tele2drivePasswordVisible = !tele2drivePasswordVisible }) {
                                    Icon(
                                        if (tele2drivePasswordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = null
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else if (!tele2driveUsePhone) {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val qrBitmap = tele2driveQrBitmap
                                if (qrBitmap != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(224.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(Color.White)
                                            .padding(12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            bitmap = qrBitmap,
                                            contentDescription = "Telegram login QR code",
                                            modifier = Modifier.size(200.dp)
                                        )
                                    }
                                    Text(
                                        text = "Open Telegram -> Settings -> Devices -> Link Desktop Device, then scan this QR code.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                isWorking = true
                                                errorText = null
                                                activeSession.client.requestQrCode()
                                                    .onFailure { err -> errorText = err.message }
                                                isWorking = false
                                            }
                                        },
                                        enabled = !isWorking
                                    ) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Refresh QR Code")
                                    }
                                } else {
                                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                                    Text(
                                        text = "Waiting for Telegram QR code...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else if (tele2driveStage is Tele2DriveAuthStage.WaitOtpCode) {
                        OutlinedTextField(
                            value = tele2driveOtp,
                            onValueChange = { tele2driveOtp = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Verification Code (OTP)") },
                            placeholder = { Text("5-digit Telegram code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        OutlinedTextField(
                            value = tele2drivePhone,
                            onValueChange = { tele2drivePhone = it },
                            label = { Text("Phone Number (with country code)") },
                            placeholder = { Text("+1 555 000 0000") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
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

                        ProviderType.TELE2DRIVE -> {
                            val activeSession = tele2driveSession
                            if (activeSession == null) {
                                val parsedId = tele2driveApiId.trim().toIntOrNull()
                                if (parsedId == null || parsedId <= 0 || tele2driveApiHash.trim().length < 16) {
                                    errorText = "Enter a valid Telegram numeric API ID and 32-char API Hash from my.telegram.org/auth."
                                    return@Button
                                }
                                scope.launch {
                                    isWorking = true
                                    errorText = null
                                    statusText = "Initializing Telegram client..."
                                    tele2driveSession = withContext(Dispatchers.IO) {
                                        coordinator.startTele2DriveSetup(
                                            apiId = parsedId,
                                            apiHash = tele2driveApiHash.trim()
                                        )
                                    }
                                }
                            } else {
                                when (tele2driveStage) {
                                    is Tele2DriveAuthStage.WaitPassword -> {
                                        if (tele2drivePassword.isBlank()) {
                                            errorText = "Enter your Telegram 2FA cloud password."
                                            return@Button
                                        }
                                        scope.launch {
                                            isWorking = true
                                            statusText = "Verifying 2FA password..."
                                            activeSession.client.submitPassword(tele2drivePassword)
                                                .onFailure { err ->
                                                    isWorking = false
                                                    statusText = null
                                                    errorText = err.message ?: "Incorrect 2FA password"
                                                }
                                        }
                                    }
                                    is Tele2DriveAuthStage.WaitOtpCode -> {
                                        if (tele2driveOtp.trim().length < 4) {
                                            errorText = "Enter the verification code sent by Telegram."
                                            return@Button
                                        }
                                        scope.launch {
                                            isWorking = true
                                            statusText = "Verifying login code..."
                                            activeSession.client.submitOtpCode(tele2driveOtp)
                                                .onFailure { err ->
                                                    isWorking = false
                                                    statusText = null
                                                    errorText = err.message ?: "Invalid OTP code"
                                                }
                                        }
                                    }
                                    else -> {
                                        if (tele2driveUsePhone) {
                                            if (tele2drivePhone.trim().length < 6) {
                                                errorText = "Enter your phone number with country code (e.g. +1 555 000 0000)."
                                                return@Button
                                            }
                                            scope.launch {
                                                isWorking = true
                                                statusText = "Sending Telegram login code..."
                                                activeSession.client.sendPhoneNumber(tele2drivePhone)
                                                    .onFailure { err ->
                                                        isWorking = false
                                                        statusText = null
                                                        errorText = err.message ?: "Could not send verification code"
                                                    }
                                            }
                                        } else {
                                            scope.launch {
                                                isWorking = true
                                                statusText = "Refreshing QR code..."
                                                activeSession.client.requestQrCode()
                                                    .onFailure { err -> errorText = err.message }
                                                isWorking = false
                                                statusText = null
                                            }
                                        }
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
                        ProviderType.TELE2DRIVE -> when {
                            tele2driveSession == null -> "Continue to Sign In"
                            tele2driveStage is Tele2DriveAuthStage.WaitPassword -> "Verify 2FA Password"
                            tele2driveStage is Tele2DriveAuthStage.WaitOtpCode -> "Verify Login Code"
                            tele2driveUsePhone -> "Send Login Code"
                            else -> "Refresh QR Code"
                        }
                        else -> "Connect"
                    }
                )
            }
        }
    }
}

private fun generateQrImageBitmap(content: String, sizePx: Int = 512): ImageBitmap? {
    return runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 2
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
            }
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }.asImageBitmap()
    }.getOrNull()
}
